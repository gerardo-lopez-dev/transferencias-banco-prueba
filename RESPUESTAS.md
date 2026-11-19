# Respuestas cortas (Parte C)

## 1. ¿Por qué no usar float o double para montos? ¿Qué tipo usé y cómo redondeo?

`float` y `double` son binarios: no representan exacto 0,1 (`0.1 + 0.2` da `0.30000000000000004`) y el error se acumula. Uso **`BigDecimal`** en Java y **`DECIMAL(19,4)`** en SQL Server. Recorrido del monto, **siempre como texto**:
- **Frontend → API:** `normalizeAmount` limpia lo que escribe el usuario (`1.500.000` → `"1500000"`, `10,5` → `"10.50"`) y lo manda como **string** en el JSON. El **BFF** lo reenvía sin tocarlo (es un proxy).
- **Backend:** `TransferRequest` lo recibe como `String`; el value object `Money` lo convierte a `BigDecimal` con `setScale(escala, RoundingMode.UNNECESSARY)` (PYG 0 decimales, USD 2).
- **No redondeo en silencio:** `100.50` en PYG se **rechaza** con 400; adivinar con dinero es peor que avisar. Un `CHECK` en la base impide guardar escalas inválidas.
- **API → frontend:** las respuestas usan `toPlainString()` (`"1500000"`, `"10.50"`), sin notación científica. El contrato OpenAPI declara `type: string` con patrón, nunca `number`.
- **Quién formatea:** solo el **frontend**, al mostrar. `formatMoney` le pasa el texto directo a `Intl.NumberFormat('es-PY')` → `PYG 1.500.000` / `USD 10,50`. Nunca pasa por un `number` de JavaScript, que pierde dígitos por encima de 2^53.
- Si hiciera falta redondear (por ejemplo, un tipo de cambio), usaría `RoundingMode.HALF_EVEN` (redondeo bancario), declarado en el código.

Fuente: Bloch, *Effective Java* (2.ª ed.), ítem 48 «Avoid float and double if exact answers are required»; Fowler, *PoEAA*, patrón *Money*.

## 2. ¿Cómo garantizo que dos transferencias simultáneas no dejen saldo negativo? ¿Qué bloqueo o aislamiento usé y qué costo tiene?

Uso aislamiento **READ COMMITTED** con un **bloqueo pesimista de fila**: `PESSIMISTIC_WRITE`, que en SQL Server es `UPDLOCK, HOLDLOCK, ROWLOCK`. Se bloquea la cuenta **antes** de leer el saldo, y el saldo se vuelve a leer bajo el bloqueo.
La segunda transferencia **espera**, ve el saldo ya descontado y, si no alcanza, queda `RECHAZADA` por `INSUFFICIENT_FUNDS`.
Para evitar *deadlocks* bloqueo **siempre en el mismo orden**: primero la fila del límite diario y después las dos cuentas, ordenadas por id.
Como red de seguridad, `CHECK (balance >= 0)` en la tabla: aunque el código fallara, la base no acepta un saldo negativo.
**Costo:** las transferencias sobre **la misma** cuenta se serializan, así que bajo carga hacen fila y suben la latencia (la Parte B muestra qué pasa si una transacción retiene el bloqueo mucho tiempo). A cambio, no hay que reintentar, como pasaría con bloqueo optimista, ni se bloquean rangos enteros, como con SERIALIZABLE.
**Evidencia (RA6):** 50 transferencias simultáneas desde una cuenta con saldo para 37 dieron 37 completadas, 13 rechazadas, el saldo final exacto y ningún negativo (`docs/evidencia/ra6-2026-11-18-121703.txt`, y la prueba `TransferConcurrencyTest`).

Fuente: Kleppmann, *Designing Data-Intensive Applications* (2.ª ed.), cap. 8, ejemplo 8-1 «Explicitly locking rows to prevent lost updates».

## 3. Si el LLM devuelve un JSON inválido o tarda 20 segundos, ¿qué pasa en mi sistema?

**El cliente igual recibe una clasificación válida, en pocos segundos.**
- **Si tarda:** el cliente del SDK tiene un **timeout de 6 s y `maxRetries(0)`**, así que a los 6 s se corta, sin esperar 20, y sin reintentos que multipliquen la espera. Queda por debajo de los 10 s del BFF.
- **Si el JSON es inválido** (no parsea, una categoría que no existe, un resumen de más de 200 caracteres, un campo faltante): el dominio lo valida (`ClaimClassification`) y lo **descarta**. No lo corto ni lo «arreglo».
- **Lo mismo** para un error 5xx o 429 del proveedor, o si el modelo se niega a responder (`stop_reason: refusal`).
- En todos esos casos responde el **clasificador por reglas** (palabras clave → categoría y prioridad, con el resumen tomado del texto ya enmascarado), con un **200** y la cabecera `X-Classifier-Source: RULES`. El JSON nunca cambia de forma.
- Se loguea solo el **tipo** de falla, la latencia y la correlación, nunca el texto. Sin clave del LLM, el sistema funciona en modo simulado.

Fuente: Richardson, *Microservices Patterns*, cap. 3, «Network timeouts — never block indefinitely».

## 4. ¿Qué datos nunca deben ir a un log y cómo lo garantizo en mi código?

**Nunca:** contraseñas, tokens JWT, cabeceras `Authorization` y `Cookie`, números de cuenta o de tarjeta completos, documentos, correos y teléfonos de clientes, el texto de un reclamo y las claves de idempotencia.
Cómo lo garantizo, **por diseño y no por disciplina**:
- **Tipos que se enmascaran solos:** `AccountNumber.toString()` devuelve `****1234`, y `IdempotencyKey`, `ClaimText` y `MaskedClaimText` ocultan su valor en `toString()`. Un log accidental no filtra nada.
- **El navegador nunca ve el JWT:** vive cifrado en la cookie del BFF. El logger del BFF (Pino) **censura** `authorization`, `cookie` y `set-cookie`.
- **Nunca se loguea el cuerpo** de un request. Los logs usan plantillas parametrizadas (`log.info("x {}", v)`), y en producción salen en JSON (ECS), lo que evita la inyección de saltos de línea.
- **Auditoría con columnas tipadas** (actor, acción, recurso por **id opaco**, resultado): no hay un campo libre donde se cuele un secreto.
- **Pruebas que lo verifican:** ninguna fila de auditoría contiene la contraseña; los logs de una clasificación con datos sensibles no contienen ni el texto ni esos datos (captura de logs); y ninguna respuesta contiene un número de cuenta completo.

Fuente: OWASP Logging Cheat Sheet, «Data to exclude».

## 5. ¿Cómo versionaría la API para no cortar a los clientes que usan una versión anterior de la app?

La versión **mayor va en la ruta** (`/api/v1/...`, como hoy), y el contrato **OpenAPI** es la fuente de verdad, validado por pruebas de contrato.
- **Cambios compatibles dentro de v1:** solo cosas **aditivas**, como un campo opcional nuevo, un endpoint nuevo o un valor nuevo documentado. Los clientes ignoran los campos que no conocen. Nunca se renombra, se borra ni se cambia el tipo de un campo en v1.
- **Cambio incompatible:** se publica **`/api/v2` en paralelo** a v1, con el mismo dominio y adaptadores REST distintos. Las dos versiones conviven mientras haya apps viejas en uso.
- **Retiro ordenado:** las respuestas de v1 llevan las cabeceras `Deprecation` (RFC 9745) y `Sunset` (RFC 8594) con la fecha de retiro. Se **mide el tráfico por versión** y por versión de la app, y v1 se apaga solo cuando el uso es mínimo y después de avisar.
- **Versión mínima de la app:** como último recurso, un endpoint de configuración le indica a una app muy vieja que se actualice, en vez de dejarla fallar con errores raros.
- El **BFF** también ayuda: puede adaptar respuestas para el frontend web sin que el backend mantenga variantes de más.

Fuente: Zalando RESTful API Guidelines, reglas de *deprecation* (#189–#191).
