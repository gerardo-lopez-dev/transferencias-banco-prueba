# Respuestas cortas (Parte C)

## 1. ¿Por qué no usar float o double para montos? ¿Qué tipo usé y cómo redondeo?

`float` y `double` son binarios: no representan exacto 0,1 (`0.1 + 0.2` da `0.30000000000000004`) y el error se acumula. Uso **`BigDecimal`** en Java y **`DECIMAL(19,4)`** en SQL Server, y el monto **nunca** es un número de punto flotante en ninguna capa:
- **Frontend → API:** `normalizeAmount` limpia lo que escribe el usuario (`1.500.000` → `"1500000"`, `10,5` → `"10.50"`) y lo manda como **string** en el JSON; como `number`, JavaScript lo convertiría en double. El **BFF** lo reenvía sin tocarlo (es un proxy).
- **Backend:** `TransferRequest` lo recibe como `String`; el value object `Money` lo convierte a `BigDecimal` con la escala de la moneda (PYG 0 decimales, USD 2) y `RoundingMode.UNNECESSARY`.
- **No redondeo en silencio:** `100.50` en PYG es un error del cliente, no un monto para «arreglar»: se **rechaza** con 400. Un `CHECK` en la base impide guardar escalas inválidas.
- **API → frontend:** las respuestas usan `toPlainString()` (`"1500000"`, `"10.50"`) y el contrato OpenAPI declara `type: string`, nunca `number`.
- **Quién formatea:** solo el **frontend**, y solo para mostrar: `formatMoney` le pasa el texto directo a `Intl.NumberFormat('es-PY')` → `PYG 1.500.000` / `USD 10,50`.
- Si hubiera que redondear (un tipo de cambio), usaría `RoundingMode.HALF_EVEN` (redondeo bancario), declarado en el código. Prefiero `BigDecimal` a centavos en un `long` porque PYG y USD tienen escalas distintas y `Money` deja la regla en un solo lugar.

Fuente: Bloch, *Effective Java* (2.ª ed.), ítem 48 «Avoid float and double if exact answers are required»; Fowler, *PoEAA*, patrón *Money*.

## 2. ¿Cómo garantizo que dos transferencias simultáneas no dejen saldo negativo? ¿Qué bloqueo o aislamiento usé y qué costo tiene?

Aislamiento **READ COMMITTED** con **bloqueo pesimista de fila**: `PESSIMISTIC_WRITE`, que en SQL Server es `UPDLOCK, HOLDLOCK, ROWLOCK` (el equivalente a `SELECT … FOR UPDATE`). Se bloquea la cuenta **antes** de leer el saldo, y el saldo se lee bajo el bloqueo.
La segunda transferencia **espera**, ve el saldo ya descontado y, si no alcanza, queda `RECHAZADA` por `INSUFFICIENT_FUNDS`.
**Sin *deadlocks*:** bloqueo siempre en el mismo orden (primero la fila del límite diario, después las dos cuentas ordenadas por id). Sin orden fijo, A bloquea la cuenta 1 y espera la 2 mientras B bloquea la 2 y espera la 1.
Red de seguridad: `CHECK (balance >= 0)` en la tabla; aunque el código fallara, la base no acepta un saldo negativo.
**Costo:** las transferencias sobre **la misma** cuenta se serializan; bajo carga hacen fila y sube la latencia (la Parte B muestra qué pasa si una transacción retiene el bloqueo). A cambio, no se bloquean rangos enteros, como con SERIALIZABLE.
**Por qué no optimista:** con mucha contención sobre una cuenta falla seguido y obliga a reintentar una operación de dinero, y las mutaciones de dinero no se reintentan solas.
**Evidencia (RA6):** 50 transferencias simultáneas desde una cuenta con saldo para 37 dieron 37 completadas, 13 rechazadas, el saldo final exacto y ningún negativo (`docs/evidencia/ra6-2026-11-18-121703.txt`, y la prueba `TransferConcurrencyTest`).

Fuente: Kleppmann, *Designing Data-Intensive Applications* (2.ª ed.), cap. 8, ejemplo 8-1 «Explicitly locking rows to prevent lost updates».

## 3. Si el LLM devuelve un JSON inválido o tarda 20 segundos, ¿qué pasa en mi sistema?

**El LLM es un servicio externo en el que no confío: le pongo tiempo límite, valido lo que devuelve y tengo un respaldo. El cliente igual recibe una clasificación válida, en pocos segundos.**
- **Si tarda:** el cliente del SDK tiene **timeout de 6 s y `maxRetries(0)`**: corta a los 6 s, sin esperar 20. Tres intentos de 6 s serían 18 s; mejor una respuesta por reglas rápida que una del LLM tardía. Los 6 s quedan **por debajo de los 10 s del BFF**: si no, el BFF cortaría primero y el usuario vería un error en lugar del respaldo.
- **Si el JSON es inválido** (no parsea, una categoría que no existe, un resumen de más de 200 caracteres, un campo faltante): el dominio lo valida (`ClaimClassification`) y lo **descarta**. No lo corto ni lo «arreglo».
- **Lo mismo** ante un 5xx o 429 del proveedor, o si el modelo se niega a responder (`stop_reason: refusal`).
- En todos esos casos responde el **clasificador por reglas** (palabras clave → categoría y prioridad, con el resumen tomado del texto ya enmascarado), con un **200** y la cabecera `X-Classifier-Source: RULES`. El JSON nunca cambia de forma.
- Al LLM solo llega texto **enmascarado**. Se loguea solo el **tipo** de falla, la latencia y la correlación, nunca el texto. Sin clave del LLM, el sistema funciona en modo simulado.
- **Circuit breaker:** todavía no; con un solo flujo, timeout + respaldo alcanzan. Sería el siguiente paso con más tráfico.

Fuente: Richardson, *Microservices Patterns*, cap. 3, «Network timeouts — never block indefinitely».

## 4. ¿Qué datos nunca deben ir a un log y cómo lo garantizo en mi código?

**Nunca:** contraseñas, tokens JWT, cabeceras `Authorization` y `Cookie`, números de cuenta o de tarjeta completos, documentos, correos y teléfonos de clientes, el texto de un reclamo y las claves de idempotencia.
Cómo lo garantizo, **por diseño y no por disciplina**:
- **Tipos que se enmascaran solos:** `AccountNumber.toString()` devuelve `****1234`, y `IdempotencyKey`, `ClaimText` y `MaskedClaimText` ocultan su valor en `toString()`. Aunque alguien los loguee por error, no se filtra nada.
- **El navegador nunca ve el JWT:** vive cifrado en la cookie del BFF. El logger del BFF (Pino) **censura** `authorization`, `cookie` y `set-cookie`.
- **Nunca se loguea el cuerpo** de un request. Los logs usan plantillas parametrizadas (`log.info("x {}", v)`), y en producción salen en JSON (ECS), lo que evita la inyección de saltos de línea.
- **Correlación sin datos:** el `X-Correlation-Id` va de punta a punta, y la auditoría usa columnas tipadas (actor, acción, recurso por **id opaco**, resultado): no hay un campo libre donde se cuele un secreto.
- **Pruebas que lo verifican:** ninguna fila de auditoría contiene la contraseña; los logs de una clasificación con datos sensibles no contienen ni el texto ni esos datos (captura de logs); y ninguna respuesta contiene un número de cuenta completo.

Fuente: OWASP Logging Cheat Sheet, «Data to exclude» (incluye tokens de acceso, contraseñas y datos de cuentas bancarias).

## 5. ¿Cómo versionaría la API para no cortar a los clientes que usan una versión anterior de la app?

La versión **mayor va en la ruta** (`/api/v1/...`, como hoy): se ve a simple vista y es fácil de rutear y de cachear. El contrato **OpenAPI** es la fuente de verdad, validado por pruebas de contrato.
- **Cambios compatibles dentro de v1:** solo cosas **aditivas**, como un campo opcional nuevo, un endpoint nuevo o un valor nuevo documentado. Los clientes ignoran los campos que no conocen. Nunca se renombra, se borra ni se cambia el tipo de un campo en v1.
- **Cambio incompatible:** se publica **`/api/v2` en paralelo** a v1. Gracias a la arquitectura hexagonal, v2 reutiliza el mismo dominio y casos de uso con adaptadores REST distintos. Las dos versiones conviven mientras haya apps viejas en uso.
- **Retiro ordenado:** las respuestas de v1 llevan las cabeceras `Deprecation` (RFC 9745) y `Sunset` (RFC 8594) con la fecha de retiro. Se **mide el tráfico por versión** y por versión de la app, y v1 se apaga solo cuando el uso es mínimo y después de avisar.
- **Versión mínima de la app:** como último recurso, un endpoint de configuración le indica a una app muy vieja que se actualice, en vez de dejarla fallar con errores raros.
- El **BFF** también ayuda: puede adaptar respuestas para el frontend web sin que el backend mantenga variantes de más.

Fuente: Zalando RESTful API Guidelines, reglas de *deprecation* (#189–#191).
