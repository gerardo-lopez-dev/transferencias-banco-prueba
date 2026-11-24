# Decisiones de diseño (ADR)

Resumen de las decisiones de arquitectura de la solución. Cada una tiene un contexto, lo que se decidió, las alternativas descartadas y el porqué. Se conserva la numeración original del registro de trabajo, así que las citas «ADR-0xx» del README y del código apuntan a esta lista. Las decisiones que solo afectaban la organización del trabajo no se incluyen.

## Arquitectura

### ADR-003 · Hexagonal por módulos, verificada con ArchUnit
- **Decisión:** un solo backend, con paquetes por contexto (`authentication`, `accounts`, `audit`, `transfers`, `claims`, `notifications`). Cada contexto se divide en `domain` → `application` (casos de uso y puertos) → `framework` (adaptadores). Un contexto usa a otro **solo por sus casos de uso**. ArchUnit lo hace cumplir en cada build.
- **Por qué:** el dinero y las reglas quedan en Java puro y testeable, y la tecnología (JPA, HTTP, LLM) se cambia sin tocar el negocio.
- **Alternativa:** capas clásicas (controller/service/repository): más simples, pero mezclan reglas y tecnología.

### ADR-025 · Un solo backend y una sola base
- **Decisión:** un monolito modular con una sola base SQL Server. El débito, el crédito, los movimientos, la auditoría y el evento del outbox se confirman en **una transacción local**.
- **Alternativa descartada:** microservicios (cuentas y transferencias separadas). Exigirían sagas o 2PC para mover dinero, que es justo lo que el PDF evalúa primero.

### ADR-018 · API first
- **Decisión:** el contrato `api/openapi.yaml` se escribe antes del código. Pruebas de contrato validan cada respuesta, y el frontend genera sus tipos del contrato.

### ADR-019 · BFF: el navegador nunca ve el JWT
- **Decisión:** un BFF en Fastify guarda el JWT en una cookie cifrada `HttpOnly; SameSite=Strict` y lo traduce a `Authorization: Bearer` hacia la API. El SPA habla solo con el BFF, en el mismo origen.
- **Por qué:** un XSS no puede robar el token, porque JavaScript nunca lo ve. El BFF no tiene lógica de negocio.

### ADR-021 · Flyway por módulo
- **Decisión:** cada módulo tiene su schema en SQL Server y su propio historial de migraciones. Las FK solo apuntan a módulos anteriores.

### ADR-017 · Datos semilla separados de las migraciones
- **Decisión:** las migraciones viven en `db/<módulo>/migration` y la semilla ficticia en `db/<módulo>/seed`. **La semilla no corre en `prod`** (`banking.flyway.seed-enabled: false`). Se carga en local solo porque es una prueba técnica.

## Seguridad

### ADR-005 · JWT de 15 minutos con validación estricta
- HS256 con el algoritmo fijado, y `iss`, `aud` y `exp` validados. El secreto solo viene por variable de entorno, y si falta la app no arranca.

### ADR-006 · Contraseñas con Argon2id
- Con los parámetros de OWASP (19 MiB, t = 2, p = 1).

### ADR-008 · Propiedad por token; un recurso ajeno es 404
- El cliente sale del token, nunca del request. Una cuenta o transferencia ajena responde **igual** que una inexistente (404) y el intento queda auditado.

### ADR-009 · Auditoría inmutable
- `audit.tbq_audit_log` es solo de inserción: un trigger rechaza UPDATE y DELETE. Las columnas son tipadas, así que no hay un campo libre donde se cuele un secreto.

### ADR-010 · Errores en Problem Details (RFC 9457)
- Todas las respuestas de error son `application/problem+json`, con un `code` estable y el `correlationId`, sin trazas internas.

### ADR-027 · Un `.env` por componente
- `backend/.env`, `bff/.env` y `frontend/.env`, cada uno con su `.env.example` sin valores reales y con su `.gitignore`. `scripts/init-env.sh` los genera con claves aleatorias.

### ADR-036 · Defensa contra fuerza bruta y abuso, en dos capas
- **Backend, espera creciente por cuenta:** los primeros 5 fallos seguidos no tienen penalidad; desde el 6.º, la cuenta espera 30 s, el doble en cada fallo siguiente y como máximo 1 h. Durante la espera el login responde la **misma 401 genérica**, aunque la contraseña sea correcta, y los intentos no alargan la espera. El contador vive en la base.
- **BFF, rate limit:** 10 logins por minuto por IP de la conexión y 60 mutaciones por minuto por usuario; responde 429 con `Retry-After`.
- **Alternativas:** solo límite por IP (se esquiva repartiendo los intentos y castiga a quienes comparten IP) y bloqueo fijo (cualquiera bloquea a cualquiera con 5 intentos).
- **Límite conocido:** el rate limit cuenta en memoria, por instancia; con varias haría falta un *store* compartido (Redis).
- Fuentes: NIST SP 800-63B-4 §3.2.2, OWASP ASVS 5.0.0 y OWASP *Authentication Cheat Sheet*.

### ADR-038 · Timeouts escalonados
- **Decisión:** el del BFF (`API_TIMEOUT_MS`, 10 s en local) es el que se configura y corta primero, con un 504 claro y su `correlationId`. El del navegador (15 s, fijo) es la red de seguridad. Sin red, una transferencia **falla enseguida** (`networkMode: 'always'`) en lugar de quedar en pausa y mandarse sola después; el usuario decide si reintenta, con la misma `Idempotency-Key`.
- **Alternativas:** una variable `VITE_*` (queda incrustada en el bundle y obliga a recompilar por entorno) y un navegador más corto que el BFF (abandonaría mientras el servidor todavía puede debitar, como en el incidente de la Parte B).
- **Deuda conocida:** falta un `LOCK_TIMEOUT` en la base, el eslabón de más adentro.

## Dinero

### Montos exactos
- `BigDecimal` en Java, `DECIMAL(19,4)` en SQL Server y texto en JSON y en el frontend. PYG va con 0 decimales y USD con 2. Un monto con decimales de más **se rechaza**, nunca se redondea en silencio (`RoundingMode.UNNECESSARY`). La base tiene `CHECK` de saldo ≥ 0 y de escala por moneda.

### ADR-029 · Los movimientos son inmutables y viven en `accounts`
- `accounts.tbq_ledger_entries`: un trigger rechaza UPDATE y DELETE. Cada movimiento guarda el tipo (DEBIT/CREDIT), el monto y `balance_after`. Las correcciones son contra-asientos.
- **Paginación por offset** con desempate por id. *Alternativa:* paginación por cursor, que escala mejor pero no permite saltar a una página. Queda como mejora.

### ADR-030 · Idempotencia de las transferencias
- La cabecera `Idempotency-Key` es obligatoria y única **por cliente**, con una huella SHA-256 del cuerpo. Un reintento devuelve el mismo resultado sin debitar, y la misma clave con otro cuerpo da 422. Un pedido simultáneo con la misma clave **espera** y recibe el resultado del primero.
- Fuentes: el borrador IETF *Idempotency-Key*, y Stripe.

### ADR-031 · Concurrencia: bloqueo de fila en orden fijo
- READ COMMITTED con `UPDLOCK, HOLDLOCK, ROWLOCK` sobre las filas que se modifican, el saldo vuelto a leer bajo el bloqueo, y siempre **el mismo orden** (límite diario → cuentas por id) para evitar *deadlocks*. `CHECK (balance >= 0)` como red de seguridad.
- **Costo:** las transferencias sobre la misma cuenta hacen fila. RA6 lo mide con 50 simultáneas.

### ADR-032 · Límite diario con una fila de acumulado
- `transfers.tbq_daily_usage` (cliente, moneda, día de Paraguay), que se bloquea **primero**. Así dos transferencias de cuentas distintas del mismo cliente no pueden pasar el límite juntas.

### ADR-033 · Reversa como contra-asiento
- La transferencia queda `REVERSADA`, con dos movimientos nuevos que devuelven el dinero. La reversa es **idempotente por estado**: el bloqueo de la transferencia hace que una segunda reversa reciba 409. Si el destino no tiene saldo, se rechaza. El límite diario se devuelve.

### ADR-037 · Transferencias entre monedas (RA1)
- `transfers.tbq_exchange_rates` (PYG por USD, compra, venta y vigencia en UTC). Rige la tasa más reciente ya vigente, sin vencimiento. Una tasa se corrige solo mientras ninguna transferencia la usó (trigger). La semilla trae una tasa ficticia (7.300 / 7.400) y no corre en `prod`.
- PYG → USD usa la **venta**; USD → PYG, la **compra**. `ExchangeRate.convert` (el «conversor» de Fowler) redondea **una sola vez** a la escala del destino con `HALF_EVEN`. Un resultado en cero es `AMOUNT_TOO_SMALL`; sin tasa, `EXCHANGE_RATE_UNAVAILABLE`.
- La transferencia guarda la copia de la tasa, su id, el lado y el monto acreditado. El límite diario se mide en la moneda de origen y la reversa devuelve los montos guardados, sin recotizar. `POST /transfers/quote` aplica la misma regla (`TransferQuoter`) sin escribir nada.
- **Alternativas:** tasas en `application.yml` (sin historial ni vigencia), una sola tasa media (el enunciado pide compra y venta), calcular en el frontend (duplica la regla), `HALF_UP` (válido, pero con sesgo) y recotizar en la reversa (el cliente o el banco ganarían o perderían por la diferencia de tasa).

### ADR-026 · Outbox transaccional (RA2)
- El evento va a `transfers.tbq_outbox` en la misma transacción que el dinero. Un relay (*polling publisher* con `UPDLOCK, READPAST`) lo publica con reintentos y espera exponencial, y después de 8 intentos lo marca `FAILED`. El consumidor (`notifications`) es idempotente gracias a `tbq_processed_events`.
- **Alternativas:** CDC con Debezium (infraestructura de más), Spring Modulith (oculta el mecanismo y no cumple `tbq_`), y publicar después del commit (pierde eventos si la app cae).

## IA y frontend

### ADR-034 · Asistente de reclamos con LLM
- Claude con el **SDK oficial** y salida estructurada, con un timeout de 6 s y sin reintentos. El **enmascarado ocurre en el dominio** y lo garantiza el tipo: los clasificadores solo aceptan `MaskedClaimText`. El dominio vuelve a validar la respuesta. Ante cualquier falla responde un **clasificador por reglas**, y sin clave funciona en **modo simulado**.

### ADR-028 · UI con shadcn/ui y la paleta del enunciado
- shadcn/ui con Tailwind, el primario `#523178` tomado del PDF, y el rojo reservado para errores. Los montos se formatean desde el texto con `Intl.NumberFormat`, nunca con `number`.

### ADR-035 · Frontend adaptable a celular
- **Decisión:** menú ☰ debajo de 768 px y listados como tarjetas («Operaciones», debajo de 1024 px). `scripts/responsive-check.sh` abre cada pantalla en un **Chrome real** a 375 y 768 px, y falla si algo se desplaza de costado o queda escondido.
- **Por qué:** un primer arreglo pasaba las pruebas y seguía roto en pantalla, porque jsdom no aplica CSS.

### ADR-016 · Idioma
- El código va en inglés. Los valores que fija el PDF se respetan textualmente (roles, estados, prefijo `tbq_`, `LedgerSentinel`, el JSON de RF9). Los textos para el usuario van en español.
