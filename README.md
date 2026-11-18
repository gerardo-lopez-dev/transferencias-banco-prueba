# Transferencias · Banco Prueba S.A.

![CI](https://github.com/gerardo-lopez-dev/transferencias-banco-prueba/actions/workflows/ci.yml/badge.svg)

Módulo web de transferencias para la banca digital de Banco Prueba S.A.

| Componente | Tecnología | Carpeta |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite + shadcn/ui + Tailwind | `frontend/` |
| BFF (*Backend for Frontend*) | Node.js + TypeScript + Fastify | `bff/` |
| API | Java 21 + Spring Boot 4.1 (arquitectura hexagonal) | `backend/` |
| Base de datos | SQL Server 2022 (Docker), migraciones Flyway por módulo | `backend/src/main/resources/db/` |
| Contratos | OpenAPI 3.1 (API first) | `api/` |

> 🚧 En construcción: el README completo (decisiones, supuestos, pendientes y declaración de uso de IA) se completa al final.

## Integración continua (RA5)
El pipeline `.github/workflows/ci.yml` corre en cada push y pull request a `main` (y en las ramas `feat/**`). Cinco jobs en paralelo:

| Job | Qué hace |
|---|---|
| `backend` | `./mvnw verify` con Java 21: compila y corre todas las pruebas, incluidas las de integración contra SQL Server real (Testcontainers). Si falla, sube los reportes de Surefire/Failsafe. |
| `bff` | Node 24: `npm ci`, `typecheck`, pruebas y `build`. |
| `frontend` | Node 24: `npm ci`, `lint`, `typecheck`, pruebas y `build`. |
| `sast` | **Semgrep** (CLI en su imagen oficial, sin cuenta ni token) con las reglas `p/java`, `p/typescript` y `p/secrets`. Falla ante cualquier hallazgo de severidad `ERROR`. |
| `dependencies` | **Trivy** sobre `backend/pom.xml` y los dos `package-lock.json`. Falla ante vulnerabilidades `CRITICAL` que ya tengan arreglo; además guarda el reporte `HIGH` y `CRITICAL` como artefacto `trivy-report`. |

**Por qué no CodeQL:** el repositorio es privado y CodeQL (code scanning) en repos privados requiere GitHub Advanced Security, que es de pago. Semgrep CLI y Trivy son gratuitos y corren en el propio runner.

**Dependabot** (`.github/dependabot.yml`) abre cada semana PR de actualización para Maven (`/backend`), npm (`/bff` y `/frontend`) y las GitHub Actions, con un máximo de 5 PR abiertos por ecosistema.

**Dónde ver los resultados:** pestaña *Actions* del repositorio (cada job muestra su log) y, al final de cada corrida, la sección *Artifacts* (`trivy-report`, `backend-test-reports` si hubo fallas). La insignia de arriba requiere sesión en GitHub porque el repositorio es privado.

## Arquitectura
El backend usa **arquitectura hexagonal** (puertos y adaptadores, Alistair Cockburn). La organización en carpetas sigue el libro **Davi Vieira, *Designing Hexagonal Architecture with Java* (2.ª ed., Packt, 2023)**: cada módulo se divide en tres hexágonos, `domain`, `application` y `framework`.

> **Es una forma de implementarla, no la única.** La arquitectura hexagonal define un principio (el negocio en el centro, la tecnología conectada por puertos y adaptadores), no una estructura de carpetas obligatoria. Otras formas válidas:
> - **Tom Hombergs, *Get Your Hands Dirty on Clean Architecture*:** `adapter/in`, `adapter/out`, `application/port/in`, `application/port/out`.
> - **Onion y Clean Architecture** (Jeffrey Palermo, Robert C. Martin): capas concéntricas, `entities`, `use cases`, `interface adapters` y `frameworks`.
> - **Multi-módulo Maven o JPMS por hexágono** (como el propio Vieira en el cap. 9): el compilador hace cumplir las fronteras, pero con más ceremonia.
> - **Spring Modulith:** módulos de negocio verificados por la herramienta, con estructura interna libre.
>
> Elegimos la de Vieira por su separación explícita entre casos de uso, puertos de entrada y puertos de salida, y porque las reglas se verifican igual con ArchUnit dentro de un solo módulo Maven.

- **Guía de carpetas del backend** (qué va y qué no va en cada una): **[backend/docs/hexagonal-structure.md](backend/docs/hexagonal-structure.md)**
- **README del backend** (módulos, configuración, cómo correrlo): [backend/README.md](backend/README.md)
- **README del BFF** (por qué existe, endpoints, estructura, configuración): [bff/README.md](bff/README.md)
- **README del frontend** (pantallas, estructura, pruebas): [frontend/README.md](frontend/README.md)

**[docs/architecture.md](docs/architecture.md)** explica:
- cómo se conectan los componentes;
- qué es la **arquitectura hexagonal** y cómo está organizado cada módulo del backend (`domain`, `application`, `framework`);
- qué significa cada carpeta;
- qué reglas se verifican en cada build.

## Levantar en local (desarrollo, 3 terminales)

### Variables de entorno (un `.env` por componente)
Cada componente es autocontenido: tiene su propio `.env.example` (versionado, sin valores reales) y su propio `.env` (nunca se commitea: lo ignora el `.gitignore` de cada componente). En producción no hay `.env`: la plataforma inyecta las variables.

| Componente | Archivo | Variables | Quién lo lee |
|---|---|---|---|
| backend | `backend/.env` | `SPRING_PROFILES_ACTIVE`, `SERVER_PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_TTL` | el perfil `local` de Spring y `docker-compose.yml` (`--env-file backend/.env`) |
| bff | `bff/.env` | `BFF_PORT`, `API_BASE_URL`, `BFF_SESSION_KEY`, `BFF_COOKIE_SECURE`, `FRONTEND_DIST` | `node --env-file=.env` |
| frontend | `frontend/.env` | `BFF_URL` | solo el proxy del servidor de desarrollo de Vite (nunca entra al bundle) |

**Opción A (recomendada): los archivos enviados por correo.** Se reciben `.env.backend`, `.env.bff` y `.env.frontend`. Copiar cada uno en la raíz de su componente y renombrarlo a `.env` (la ruta de origen depende de dónde se hayan guardado):
```bash
cp ~/Descargas/.env.backend  backend/.env
cp ~/Descargas/.env.bff      bff/.env
cp ~/Descargas/.env.frontend frontend/.env
```
Son claves ficticias, solo para correr en local.

**Opción B: generarlos.** Desde `app/`:
```bash
./scripts/init-env.sh
```
Crea `backend/.env`, `bff/.env` y `frontend/.env` a partir de cada `.env.example`, con claves aleatorias. **Nunca pisa un `.env` que ya existe** (avisa `kept ...`). A mano también se puede: copiar cada `.env.example` a `.env` y completar `DB_PASSWORD` (con mayúsculas, minúsculas, números y símbolos), `JWT_SECRET` (`openssl rand -base64 48`) y `BFF_SESSION_KEY` (`openssl rand -hex 32`), y poner `BFF_COOKIE_SECURE=false`.

### Arrancar
```bash
./run-local.sh             # SQL Server + creación de la base + API (perfil local)
```
- API: `http://localhost:8080`. Swagger UI en `http://localhost:8080/swagger-ui/index.html` (solo en `local`).
- BFF: `cd bff && npm ci && npm run dev` → `http://localhost:3000`
- Frontend: `cd frontend && npm ci && npm run dev`. Reenvía `/api` y `/bff` al BFF.

## Levantar todo con Docker (un comando)
Levanta SQL Server, el backend y el BFF (que también sirve la SPA) en contenedores, sin instalar Java ni Node.

1. **Prerrequisitos:** Docker con Compose y los tres `.env` creados (ver «Variables de entorno»; `./scripts/init-env.sh` los genera).
2. Desde `app/`:
   ```bash
   docker compose --env-file backend/.env up --build
   ```
3. Abrir `http://localhost:3000` e ingresar con un usuario de «Datos de prueba».
4. Para detener: `docker compose --env-file backend/.env down` (los datos quedan en el volumen). Para borrarlos también: `docker compose --env-file backend/.env down -v`.

> Dentro del compose el backend corre con el perfil `local` **solo para que se carguen los datos de prueba**. Un despliegue real usaría `prod` (logs en JSON, sin datos semilla y sin valores por defecto).

## Iniciar sesión (probar de punta a punta)

### Levantar las 3 piezas a mano
Con los tres `.env` (`backend/.env`, `bff/.env` y `frontend/.env`) ya completos, en tres terminales:
```bash
./run-local.sh                          # 1. SQL Server + API (http://localhost:8080)
cd bff && npm ci && npm run dev         # 2. BFF (http://localhost:3000)
cd frontend && npm ci && npm run dev    # 3. Frontend (Vite)
```
Abrí la URL que imprime Vite, normalmente `http://localhost:5173`.

### Qué probar en el navegador
- Entrá con `cliente1` / `Cliente1!2026`: debería llevarte a **Mis cuentas**.
- Entrá con `operador1` / `Operador1!2026`: debería llevarte a **Operaciones**.
- Probá una contraseña incorrecta: aparece un mensaje de credenciales inválidas y no se crea sesión.
- Usá **Cerrar sesión**: volvés al login y, al recargar, ya no hay sesión.

### Prueba automática (e2e)
```bash
./scripts/e2e-login.sh           # levanta todo, ejecuta los pasos y termina con exit 0 si todo pasa
./scripts/e2e-login.sh --clean   # igual, pero al salir borra también el volumen de la base (down -v)
```
Levanta SQL Server, API y BFF reales, recorre login, sesión, rechazo 403 al operador, cuentas, movimientos, transferencias (completada, misma clave repetida, saldo insuficiente, clave faltante), la reversa de una transferencia por el operador (saldos de vuelta, segunda reversa 409), logout y revisa la auditoría (incluye `TRANSFER_COMPLETED` y `TRANSFER_REVERSED`). Al salir detiene lo que lanzó.

### Probar con `curl` contra el BFF
```bash
# Login (guarda la cookie en cookies.txt)
curl -i -c cookies.txt -H 'Content-Type: application/json' \
  -d '{"username":"cliente1","password":"Cliente1!2026"}' http://localhost:3000/bff/session

# Quién soy
curl -i -b cookies.txt http://localhost:3000/bff/session

# Logout (204); luego GET /bff/session responde 401 NO_SESSION
curl -i -b cookies.txt -c cookies.txt -X DELETE http://localhost:3000/bff/session
```

Movimientos de una cuenta (con la sesión de `cliente1` en `cookies.txt`, antes del logout). `from` y `to` son días inclusivos en hora de Paraguay (`YYYY-MM-DD`), `page` empieza en 0 y `size` va de 1 a 100:
```bash
# Cuenta PYG ****1234 de cliente1: 10 por página, la segunda página, desde el 1/11/2026
curl -s -b cookies.txt \
  'http://localhost:3000/api/v1/accounts/cccccccc-0000-0000-0000-000000000001/entries?from=2026-11-01&to=2026-11-30&page=1&size=10'
# Una cuenta ajena responde 404 ACCOUNT_NOT_FOUND; un `from` posterior a `to`, 400 INVALID_REQUEST
```

### Ver la auditoría
La contraseña de `sa` se lee dentro del contenedor, no va en el comando:
```bash
docker compose exec -T sqlserver bash -c '/opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P "$MSSQL_SA_PASSWORD" -d banking -W -Q "SELECT TOP 20 occurred_at, actor, role, action, result FROM audit.tbq_audit_log ORDER BY id DESC"'
```
(Con Compose v1, usá `docker-compose` en lugar de `docker compose`.)

### Cómo funciona el flujo
```
Navegador --cookie cifrada (HttpOnly, SameSite=Strict)--> BFF --JWT (Bearer)--> API --> SQL Server
```
El navegador nunca ve el JWT. El BFF valida las credenciales contra la API, guarda el token dentro de una cookie de sesión cifrada y lo adjunta a cada llamada `/api/*`. La API verifica el JWT y el rol, y registra cada evento (`LOGIN_SUCCEEDED`, `LOGIN_FAILED`, `ACCESS_DENIED`) en `audit.tbq_audit_log`.

### Decisiones de diseño
- **Movimientos con paginación por offset** (`page` + `size`, orden `occurredAt` desc e `id` desc): es simple, permite «Página X de Y» y alcanza para este volumen. Si entra un movimiento mientras el cliente pasa de página, una fila puede repetirse; se acepta. La alternativa (keyset) y el detalle están en el ADR-029 de `DECISIONES.md`.

## Transferir

### Cómo hacerlo
- **Desde la pantalla:** entrá como `cliente1`, en «Mis cuentas» presioná **Transferir** (o el botón del detalle de una cuenta, que ya elige el origen). Completá el número de destino (por ejemplo `2000004321`, la cuenta `****4321` de `cliente2`), el monto y una descripción opcional, presioná **Continuar**, revisá el resumen y **Confirmar**.
- **Con `curl`** (con la sesión de `cliente1` en `cookies.txt`; la clave de idempotencia es obligatoria):
  ```bash
  curl -i -b cookies.txt -H 'Content-Type: application/json' \
    -H "Idempotency-Key: $(uuidgen)" \
    -d '{"sourceAccountId":"cccccccc-0000-0000-0000-000000000001","destinationAccountNumber":"2000004321","amount":"1500000","description":"Alquiler"}' \
    http://localhost:3000/api/v1/transfers
  ```
  Responde `201` con la transferencia `COMPLETADA`. Un rechazo de negocio responde `422` con el `code` (`INSUFFICIENT_FUNDS`, `DAILY_LIMIT_EXCEEDED`, `DESTINATION_NOT_FOUND`, `DESTINATION_INACTIVE`, `SAME_ACCOUNT`, `CURRENCY_MISMATCH`, `SOURCE_INACTIVE`) y el `transferId` de la transferencia `RECHAZADA`.

### Reglas
- **Misma moneda:** el origen y el destino deben tener la misma moneda (no hay conversión). El destino puede ser de otro cliente.
- **Monto:** texto, mayor que cero, con la escala de la moneda (PYG sin decimales, USD con 2).
- **Límite diario** por **cliente y moneda**: 20.000.000 PYG o 3.000,00 USD, sumando todas sus cuentas, contado por **día calendario de Paraguay** (UTC-3). Una transferencia rechazada no consume el límite.
- La cuenta de origen tiene que ser del cliente del token (si no, 404) y estar activa.

### Idempotencia (en 4 líneas)
1. El cliente genera una clave (UUID) por intento y la manda en `Idempotency-Key`.
2. El backend guarda la clave junto con una huella del pedido: la **misma clave y el mismo pedido** devuelven el resultado original, sin volver a mover dinero.
3. La **misma clave con otro pedido** es un `422 IDEMPOTENCY_KEY_REUSED`.
4. Si dos pedidos con la misma clave llegan a la vez, el segundo espera al primero (clave única por cliente) y devuelve su resultado: un solo débito. Detalle en el ADR-030.

**Relación con la Parte B (el gateway corta, el backend termina):** si el BFF o el navegador vencen por timeout (`504 UPSTREAM_TIMEOUT`), el cliente no sabe si el débito se aplicó. La pantalla ofrece «Reintentar» y reenvía **la misma clave**: el backend devuelve el resultado original y **no debita dos veces**.

### Concurrencia
Cada transferencia toma un bloqueo de escritura de fila **en un orden fijo** (primero el acumulado diario y después las dos cuentas, ordenadas por id), así que dos transferencias cruzadas no se traban entre sí (ADR-031). Además la tabla de cuentas tiene un `CHECK (balance >= 0)` como red de seguridad: el saldo nunca queda negativo. El límite diario se controla con una fila de acumulado por cliente y moneda (ADR-032).

### RA6: 50 transferencias simultáneas (evidencia)
Con el stack levantado (`docker compose --env-file backend/.env up --build -d`, o las 3 piezas en desarrollo) y la base recién creada:
```bash
./scripts/ra6-concurrency.sh 400000 50    # monto y cantidad (por defecto 100000 y 50)
```
Lanza 50 `POST` en paralelo desde `cliente1` (****1234, saldo 15.000.000) hacia `cliente2` (****4321), cada uno con su clave, y verifica: saldo final = inicial − completadas × monto, el destino acreditado con lo mismo, ningún saldo negativo y un movimiento nuevo por transferencia completada. Con 400.000 por transferencia se completan 37 y 13 se rechazan por `INSUFFICIENT_FUNDS`. La salida queda en `docs/evidencia/`. Evidencia de la corrida: [`docs/evidencia/ra6-2026-11-18-121703.txt`](docs/evidencia/ra6-2026-11-18-121703.txt). Cada corrida cambia los saldos: para repetirla con la semilla limpia, `docker compose --env-file backend/.env down -v` y volver a levantar.

### Qué haría con más tiempo
- **Vencimiento de las claves de idempotencia** (por ejemplo, purgar las de más de 24 h con un job): hoy la tabla solo crece.
- **Límite de intentos (rate limit) en las transferencias** (RA3), también para frenar la enumeración de cuentas por `DESTINATION_NOT_FOUND`.

## Mis transferencias (cliente)
- **Desde la pantalla:** entrá como `cliente1` y abrí **Mis transferencias** en el menú de arriba. Lista de a 10, la más reciente primero: fecha (hora de Paraguay), `****1234 → ****4321`, monto y estado (Completada, Rechazada, Reversada). Una rechazada muestra el motivo; una reversada, cuándo se reversó. Al tocar una fila se ve el detalle.
- **Con `curl`** (sesión de `cliente1` en `cookies.txt`): `GET /api/v1/transfers?page=0&size=10` y `GET /api/v1/transfers/{id}`. Una transferencia ajena responde `404 TRANSFER_NOT_FOUND`.

## Reversar una transferencia (operador)

### Cómo hacerlo
- **Desde la pantalla:** entrá como `operador1` (`Operador1!2026`) y en **Operaciones** buscá la transferencia (se listan las de las últimas 24 horas de todos los clientes, con el usuario del cliente). Presioná **Reversar**, escribí un motivo si querés (hasta 140 caracteres) y **Confirmar reversa**. «Volver» no envía nada.
- **Con `curl`** (sesión de `operador1` en `cookies-op.txt`; el motivo es opcional):
  ```bash
  curl -s -b cookies-op.txt 'http://localhost:3000/api/v1/operations/transfers?page=0&size=10'
  curl -i -b cookies-op.txt -H 'Content-Type: application/json' \
    -d '{"reason":"Pedido del cliente"}' \
    http://localhost:3000/api/v1/operations/transfers/<id>/reversal
  ```
  Responde `200` con la transferencia en estado `REVERSADA` (`reversedAt` y `reversedBy`).

### Reglas
- Solo se reversa una transferencia `COMPLETADA`, dentro de las **24 horas desde que quedó completada** (si no, `422 REVERSAL_WINDOW_EXPIRED`; una rechazada o pendiente, `422 TRANSFER_NOT_REVERSIBLE`).
- La reversa se hace con **contra-asientos**: se debita el destino y se acredita el origen. **Nunca se borra ni se modifica un movimiento** (ADR-033).
- Una transferencia **ya reversada** responde `409 TRANSFER_ALREADY_REVERSED` y no mueve dinero (repetir la reversa es seguro).
- Si la cuenta de destino **no tiene saldo** para devolver el dinero: `422 REVERSAL_INSUFFICIENT_FUNDS` y no cambia nada.
- **El límite diario se devuelve:** una transferencia reversada deja de contar para el límite del cliente.
- Un cliente que intenta reversar recibe `403`. La reversa queda en la auditoría (`TRANSFER_REVERSED`).

## Asistente de reclamos (IA)

### Cómo usarlo
- **Desde la pantalla:** entrá como `cliente1` y abrí **Reclamos** en el menú. Escribí qué pasó en «Contanos qué pasó» (de 10 a 2000 caracteres) y presioná **Clasificar**. Se muestra la categoría, la prioridad, un resumen y quién clasificó. **Nuevo reclamo** limpia la pantalla.
- **Con `curl`** (sesión de `cliente1` en `cookies.txt`):
  ```bash
  curl -i -b cookies.txt -H 'Content-Type: application/json' \
    -d '{"text":"Me cobraron dos veces con mi tarjeta 4111 1111 1111 1111"}' \
    http://localhost:3000/api/v1/claims/classify
  ```
  Responde `200` con **exactamente** `{"categoria":"TARJETA","prioridad":"ALTA","resumen":"..."}` (valores del enunciado: categoría `FRAUDE`, `TRANSFERENCIA`, `TARJETA`, `CUENTA` u `OTRO`; prioridad `ALTA`, `MEDIA` o `BAJA`). El operador recibe `403`.

### Modo simulado y LLM real
- **Sin `ANTHROPIC_API_KEY` funciona igual, en modo simulado** (`CLAIMS_CLASSIFIER_MODE=simulated`, el valor del `backend/.env` entregado): no sale ninguna llamada a la red. La pantalla lo avisa con «Modo simulado (sin clave del LLM)».
- **Para usar el LLM real:** en `backend/.env` poné `ANTHROPIC_API_KEY=<tu clave>` y `CLAIMS_CLASSIFIER_MODE=llm`, y reiniciá el backend. El modelo por defecto es `claude-opus-5-5`; se cambia con `CLAIMS_LLM_MODEL`.

### Cómo se protege
- **Enmascarado antes del LLM:** el texto se limpia primero (documentos de identidad, números de cuenta y de tarjeta, correos y teléfonos). El modelo solo ve el texto enmascarado. El texto del reclamo **no se guarda ni se loguea**; en la auditoría (`CLAIM_CLASSIFIED`) quedan quién y cuándo, y el resultado como `FUENTE:CATEGORIA:PRIORIDAD` (por ejemplo, `SIMULATED:FRAUDE:ALTA`), nunca el texto.
- **La respuesta del modelo se valida contra el esquema** (las 3 claves, valores del enunciado, resumen de hasta 200 caracteres). Si no cumple, no se usa.
- **Timeout de 6 s** (`CLAIMS_LLM_TIMEOUT`) y **respaldo por reglas:** si el modelo no responde, tarda, rechaza o contesta algo inválido, clasifica un conjunto de reglas locales y la respuesta es igualmente `200`.
- **Quién clasificó** va en la cabecera `X-Classifier-Source`: `LLM`, `SIMULATED` o `RULES`.

### Qué haría con más tiempo
- **Un conjunto de evaluación del prompt** (reclamos etiquetados a mano) para medir la precisión del modelo y de las reglas al cambiar el prompt o el modelo.
- **Límite de intentos (rate limit) en el endpoint**, porque cada llamada al LLM tiene costo.

## Observabilidad (RA4)

### Correlación de punta a punta
Cada pedido del navegador lleva un `X-Correlation-Id` (UUID) generado por el frontend. El BFF lo valida y lo propaga, y el backend lo guarda en el MDC: aparece en **cada línea de log**, en la **auditoría** (`correlation_id`) y en el **cuerpo de cada error** (`correlationId`). El frontend lo muestra como «Código de seguimiento». Con ese código, soporte encuentra el pedido completo en los logs del BFF y del backend y en `audit.tbq_audit_log`.

### Logs estructurados
- Backend en `prod`: una línea JSON por evento (formato ECS), con el `correlationId`. En `local` los logs son texto legible.
- BFF: JSON (Pino), con `authorization`, `cookie` y `set-cookie` censurados.
- Nunca se loguean contraseñas, tokens, números de cuenta completos ni el texto de un reclamo.

### Salud y métricas
Actuator vive en un **puerto de gestión separado** (`MANAGEMENT_PORT`, 8081 en local), nunca en el puerto de la API ni a través del BFF.

```bash
curl -s localhost:8081/actuator/health                       # {"status":"UP",...}
curl -s localhost:8081/actuator/prometheus | grep '^banking_'
```

| Métrica | Qué mide |
|---|---|
| `banking_transfers_total{status,reason}` | Transferencias por estado (`COMPLETADA`, `RECHAZADA`, `REVERSADA`) y motivo de rechazo. Se cuentan después del commit; un reintento idempotente no suma |
| `banking_transfers_duration_seconds{quantile}` | Latencia de la transferencia (p50, p95, p99) |
| `banking_claims_classified_total{source}` | Reclamos clasificados por fuente (`LLM`, `SIMULATED`, `RULES`): muestra cuánto se usa el respaldo |

## Eventos y outbox (RA2)

### El flujo
1. Una transferencia completada (o su reversa) escribe, **en la misma transacción** que el débito, el crédito y los movimientos, una fila en `transfers.tbq_outbox` con estado `PENDING` y el evento en JSON (solo números enmascarados). Si algo falla, no queda ni el dinero ni el evento: nunca hay un débito sin su evento.
2. Un **relay** corre cada 2 s (`banking.outbox.poll-interval`). Toma los eventos vencidos con `UPDLOCK, READPAST` (varias instancias no se pisan) y los publica.
3. Si la publicación falla, reintenta con **espera exponencial** (2 s, 4 s, 8 s… con tope de 5 min). A los **8 intentos** el evento queda `FAILED` (dead letter) para que una persona lo mire.
4. El evento viaja con un **contrato compartido** (`shared.events`): `transfers` y `notifications` no se conocen entre sí.
5. El consumidor del módulo `notifications` abre **su propia transacción**: anota el id del evento en `notifications.tbq_processed_events` y crea los avisos («Recibiste PYG 1.500.000 de ****1234.» para el destinatario; «Enviaste…» para el emisor). Recién entonces el relay marca el evento `PUBLISHED`.

### Cómo verlo
- En la app: pantalla **«Avisos»** (`/avisos`, cliente). El aviso aparece unos segundos después de transferir.
- En la base (con la base de `docker compose` levantada):
  ```bash
  docker compose --env-file backend/.env exec -T sqlserver bash -c \
    '/opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -P "$MSSQL_SA_PASSWORD" -d banking -Q "SELECT status, attempts, event_type FROM transfers.tbq_outbox"'
  ```
- Métricas en `localhost:8081/actuator/prometheus`: `banking_outbox_published_total`, `banking_outbox_failed_total` y el gauge `banking_outbox_pending`.
- `./scripts/e2e-login.sh` (sección «Outbox») lo prueba de punta a punta.

### Por qué el consumidor es idempotente
El relay entrega **al menos una vez** (*at-least-once*): si la app cae después de que el consumidor procesó el evento pero antes de marcarlo `PUBLISHED`, el evento se reentrega. Por eso el consumidor guarda cada `event_id` procesado (clave primaria de `tbq_processed_events`) y, si ya lo vio, no hace nada. Así el efecto (los avisos) ocurre **exactamente una vez** aunque la entrega se repita.

### Qué haría con más tiempo
- Una **retención** de los eventos `PUBLISHED` de más de N días (la tabla solo crece).
- Un adaptador de un **broker real** (Kafka o RabbitMQ) detrás del mismo puerto de publicación, sin tocar los casos de uso.

## Datos de prueba para probar en local (ficticios)
Al arrancar el backend con el perfil `local`, Flyway carga automáticamente estos datos de prueba (carpetas `db/<módulo>/seed`). Todos son inventados: «Banco Prueba S.A.» no existe.

| Usuario | Contraseña | Rol | Qué ve al entrar |
|---|---|---|---|
| `cliente1` | `Cliente1!2026` | CLIENTE | Mis cuentas |
| `cliente2` | `Cliente2!2026` | CLIENTE | Mis cuentas |
| `operador1` | `Operador1!2026` | OPERADOR | Operaciones |

Cuentas de prueba (el número completo nunca se muestra: la API lo envía enmascarado):

| Titular | Número | Moneda | Saldo | Estado |
|---|---|---|---|---|
| `cliente1` | `****1234` | PYG | 15.000.000 | Activa |
| `cliente1` | `****5678` | USD | 2.500,00 | Activa |
| `cliente2` | `****4321` | PYG | 8.000.000 | Activa |
| `cliente2` | `****8765` | USD | 1.000,00 | Activa |
| `cliente2` | `****9999` | PYG | 0 | Inactiva |

Movimientos de prueba (HU-04.1): `****1234` trae 35, `****5678` 7, `****4321` 22, `****8765` 6 y `****9999` 2. Las fechas son **relativas al momento en que se crea la base**, así que los filtros «Últimos 7 días» y «Este mes» siempre tienen datos recientes. El último movimiento de cada cuenta deja `balance_after` igual al saldo de la cuenta, y las transferencias entre `cliente1` y `cliente2` son pares de débito y crédito con la contraparte enmascarada.

> **Solo por ser una prueba técnica** la base se crea ya con usuarios y contraseñas conocidas, para que se pueda probar apenas se levanta. En un sistema real **no se cargarían datos en el primer arranque**: los usuarios se dan de alta por un proceso controlado, cada uno define su contraseña y nada de esto se publica en un README. Por eso los datos semilla están separados de las migraciones y **se desactivan en `prod`** (`banking.flyway.seed-enabled: false` en `application-prod.yml`, ADR-017).

## Pruebas
```bash
cd backend && ./mvnw verify     # contra SQL Server real (Testcontainers), incluye ArchUnit y pruebas de contrato
cd bff && npm test
cd frontend && npm test
```
