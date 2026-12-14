# Transferencias · Banco Prueba S.A.

Módulo web de transferencias para la banca digital de Banco Prueba S.A.

| Componente | Tecnología | Carpeta |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite + shadcn/ui + Tailwind | `frontend/` |
| BFF (*Backend for Frontend*) | Node.js + TypeScript + Fastify | `bff/` |
| API | Java 21 + Spring Boot 4.1 (arquitectura hexagonal) | `backend/` |
| Base de datos | SQL Server 2022 (Docker), migraciones Flyway por módulo | `backend/src/main/resources/db/` |
| Contratos | OpenAPI 3.1 (API first) | `api/` |

> **Prueba técnica** · Analista de Desarrollo Digital (Fullstack), nivel avanzado · Zeta Banco.
> Todos los datos son ficticios. En la raíz también están [`INCIDENTE.md`](INCIDENTE.md) (Parte B), [`RESPUESTAS.md`](RESPUESTAS.md) (Parte C) y las decisiones de diseño en [`docs/decisiones.md`](docs/decisiones.md).

## Índice
- [Inicio rápido](#inicio-rápido)
- [Cómo cumple el enunciado](#cómo-cumple-el-enunciado)
- [Arquitectura](#arquitectura) · [Decisiones de diseño](docs/decisiones.md)
- [Levantar en local](#levantar-en-local-desarrollo-3-terminales) · [Levantar todo con Docker](#levantar-todo-con-docker-un-comando)
- Funcionalidades: [Iniciar sesión](#iniciar-sesión-probar-de-punta-a-punta) · [Defensa contra fuerza bruta](#defensa-contra-fuerza-bruta-y-abuso) · [Transferir](#transferir) · [Entre monedas (RA1)](#transferencias-entre-monedas-ra1) · [Mis transferencias](#mis-transferencias-cliente) · [Reversar](#reversar-una-transferencia-operador) · [Asistente de reclamos](#asistente-de-reclamos-ia)
- Operación: [Observabilidad (RA4)](#observabilidad-ra4) · [Outbox (RA2)](#eventos-y-outbox-ra2) · [Integración continua (RA5)](#integración-continua-ra5)
- [Datos de prueba](#datos-de-prueba-para-probar-en-local-ficticios) · [Pruebas](#pruebas)
- [Supuestos](#supuestos) · [Qué falta y qué haría con más tiempo](#qué-falta-y-qué-haría-con-más-tiempo) · [Cómo se trabajó](#cómo-se-trabajó) · [Declaración de uso de IA](#declaración-de-uso-de-ia)

## Inicio rápido
**Requisitos:** Git, Docker con Compose, `bash`, `openssl` y `curl`, y los puertos **1433**, **8080** y **3000** libres. No hace falta instalar Java ni Node: todo se compila dentro de Docker.

**1. Clonar** (si se llega desde GitHub; si ya está clonado, pasar al paso 2):
```bash
git clone https://github.com/gerardo-lopez-dev/transferencias-banco-prueba.git
cd transferencias-banco-prueba
```

**2. Desde la raíz del repo:**
```bash
./scripts/init-env.sh                                  # crea los tres .env (backend, bff, frontend)
docker compose --env-file backend/.env up --build      # levanta SQL Server + API + BFF con el frontend
```
Cuando terminen de arrancar, abrir **http://localhost:3000** y entrar con `cliente1` / `Cliente1!2026` (cliente) u `operador1` / `Operador1!2026` (operador). El resto de los usuarios está en [Datos de prueba](#datos-de-prueba-para-probar-en-local-ficticios). Sin clave del LLM, el asistente de reclamos funciona en **modo simulado**. La interfaz se adapta a celular: debajo de 768 px el menú pasa a un botón ☰ y los listados se ven como tarjetas.

**3. Apagar:** `Ctrl+C` y `docker compose --env-file backend/.env down` (con `-v` borra también la base).

### Scripts (`scripts/`)
| Script | Para qué sirve | Cuándo correrlo |
|---|---|---|
| `init-env.sh` | Crea `backend/.env`, `bff/.env` y `frontend/.env` a partir de cada `.env.example`, con claves aleatorias. Nunca pisa un `.env` existente ni muestra secretos. Si los `.env` llegaron por correo, basta con copiarlos en su lugar | Una sola vez, después de clonar |
| `e2e-login.sh` | Prueba de punta a punta contra el sistema real: levanta SQL Server, API y BFF, recorre login, cuentas, movimientos, transferencias (completada, repetida con la misma clave, saldo insuficiente), reversa del operador, avisos, reclamos y auditoría, y termina con exit 0 si todo pasa. Con `--clean` borra la base al salir | Con el compose **apagado** (lo levanta él) |
| `ra6-concurrency.sh` | Evidencia de RA6: lanza N transferencias simultáneas desde la misma cuenta y verifica que el saldo final sea exacto y nunca negativo. Guarda el resultado en `docs/evidencia/`. Ejemplo: `./scripts/ra6-concurrency.sh 400000 50` | Con el compose **levantado** (no arranca nada) |
| `responsive-check.sh` | Abre cada pantalla en un **Chrome real sin ventana** a 375 px (celular) y 768 px (tablet), como `cliente1` y `operador1`, y falla si la página se desplaza de costado, si una tabla esconde contenido detrás de un scroll lateral o si «Reversar» queda fuera de la vista. Guarda una captura por pantalla en `docs/evidencia/responsive/` (no se versiona). Necesita Node 24 y Chrome o Chromium (`CHROME_BIN` para indicar la ruta) | Con el compose **levantado** (no arranca nada) |

El detalle de cada paso está en [Levantar todo con Docker](#levantar-todo-con-docker-un-comando) y, para desarrollar sin Docker, en [Levantar en local](#levantar-en-local-desarrollo-3-terminales).

## Cómo cumple el enunciado
| Requisito | Dónde y cómo | Prueba principal |
|---|---|---|
| **RF1** Autenticación | Login con usuario y contraseña, Argon2id, JWT HS256 de 15 min (algoritmo, `iss`, `aud` y `exp` validados). El token vive en el BFF, en una cookie `HttpOnly` | `LogInInputPort`, pruebas de rechazo de tokens, e2e |
| **RF2** Cuentas | Número enmascarado `****1234`, moneda y saldo. La propiedad sale del token; una cuenta ajena es 404 y queda auditada | `AccountControllerTest` (**acceso a cuenta ajena**) |
| **RF3** Movimientos | Paginados en el servidor, filtro por rango de fechas (días de Paraguay), orden descendente, inmutables | `AccountEntriesControllerTest` |
| **RF4** Transferencia | `LedgerSentinel`: validaciones, límite diario por moneda y **una sola transacción** para débito, crédito, movimientos, estado, auditoría y evento | `TransferRulesTest` (**saldo insuficiente**, atomicidad) |
| **RF5** Estados y reversa | `PENDIENTE` → `COMPLETADA` / `RECHAZADA` (con motivo). El operador reversa dentro de las 24 h con contra-asientos | `TransferReversalFlowTest` (**reversa**) |
| **RF6** Idempotencia | `Idempotency-Key` por cliente con huella del cuerpo; un reintento devuelve el mismo resultado sin debitar | `TransferIdempotencyTest` (**idempotencia**, también 10 pedidos simultáneos) |
| **RF7** Concurrencia | Bloqueo de fila en orden fijo + `CHECK (balance >= 0)` | `TransferConcurrencyTest` (**concurrencia**) |
| **RF8** Auditoría | `audit.tbq_audit_log` inmutable: login, transferencias, reversas, accesos denegados y reclamos, sin contraseñas, tokens ni textos sensibles | pruebas de auditoría por módulo |
| **RF9** Reclamos con IA | Enmascarado antes del LLM, validación del esquema, timeout y respaldo por reglas, clave solo por entorno, modo simulado | `ClaimControllerTest` (**enmascaramiento antes del LLM**) |
| **Frontend** | Login, cuentas, movimientos con filtros y paginación, transferencia con confirmación y errores claros, reclamos, mis transferencias, operaciones y avisos | 173 pruebas (Vitest + Testing Library + MSW) |
| **Seguridad extra** (parte de RA3) | Espera creciente por cuenta tras 5 logins fallidos (NIST SP 800-63B-4) y rate limit en el BFF: 10 logins por minuto por IP y 60 mutaciones por minuto por usuario | `LogInInputPortTest`, `AuthThrottleTest`, `rateLimit.test.ts` |
| **RA1** Moneda cruzada | Tabla `tbq_exchange_rates` con compra, venta y vigencia. La transferencia guarda la tasa aplicada y los dos montos. Un solo redondeo `HALF_EVEN`; la reversa no recotiza | `ExchangeRateTest`, `TransferCrossCurrencyTest`, `TransferQuoteControllerTest` |
| **RA2** Outbox | Evento en la misma transacción, relay con reintentos, consumidor idempotente | `OutboxRelayTest`, `NotificationsConsumerTest` |
| **RA4** Observabilidad | Logs JSON con correlación de punta a punta, salud y métricas (transferencias por estado, latencia) | `ManagementPortTest`, `TransferMetricsTest` |
| **RA5** Integración continua | GitHub Actions: build, pruebas, SAST (Semgrep) y dependencias (Trivy) | `.github/workflows/ci.yml` |
| **RA6** 50 concurrentes | 50 transferencias simultáneas con el saldo final exacto y evidencia versionada | `TransferConcurrencyTest`, `docs/evidencia/` |
| Formato | Todas las tablas con prefijo `tbq_`; la clase que ejecuta las transferencias es `LedgerSentinel` | — |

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
| backend | `backend/.env` | `SPRING_PROFILES_ACTIVE`, `SERVER_PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_TTL`, `MANAGEMENT_PORT`, `CLAIMS_*`, `ANTHROPIC_API_KEY` | el perfil `local` de Spring y `docker-compose.yml` (`--env-file backend/.env`) |
| bff | `bff/.env` | `BFF_PORT`, `API_BASE_URL`, `BFF_SESSION_KEY`, `BFF_COOKIE_SECURE`, `FRONTEND_DIST`, `API_TIMEOUT_MS`, `BFF_LOGIN_RATE_LIMIT_PER_MINUTE`, `BFF_API_RATE_LIMIT_PER_MINUTE` | `node --env-file=.env` |
| frontend | `frontend/.env` | `BFF_URL` | solo el proxy del servidor de desarrollo de Vite (nunca entra al bundle) |

**Opción A (recomendada): los archivos enviados por correo.** Se reciben `.env.backend`, `.env.bff` y `.env.frontend`. Copiar cada uno en la raíz de su componente y renombrarlo a `.env` (la ruta de origen depende de dónde se hayan guardado):
```bash
cp ~/Descargas/.env.backend  backend/.env
cp ~/Descargas/.env.bff      bff/.env
cp ~/Descargas/.env.frontend frontend/.env
```
Son claves ficticias, solo para correr en local.

**Opción B: generarlos.** Desde la raíz del repositorio:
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
2. Desde la raíz del repositorio:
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
- **Movimientos con paginación por offset** (`page` + `size`, orden `occurredAt` desc e `id` desc): es simple, permite «Página X de Y» y alcanza para este volumen. Si entra un movimiento mientras el cliente pasa de página, una fila puede repetirse; se acepta. La alternativa (keyset) y el detalle están en el ADR-029 de [`docs/decisiones.md`](docs/decisiones.md).

## Defensa contra fuerza bruta y abuso
La clave de idempotencia evita **duplicados**, no **abusos**: un script con distintas claves es, para el backend, una serie de transferencias distintas. Contra el abuso hay dos capas, más lo que ya limita el dominio (el cliente sale del token, el saldo y el límite diario). Detalle y fuentes en el ADR-036.

### Capa 1: espera creciente por cuenta (backend)
| Fallos seguidos | Espera antes del próximo intento |
|---|---|
| 1 a 5 | ninguna |
| 6 | 30 s |
| 7, 8, 9… | el doble cada vez: 1 min, 2 min, 4 min… |
| 13 o más | 1 h (tope) |

- **Por cuenta, no por IP:** el contador vive en `authentication.tbq_users` (`failed_logins`, `locked_until`), así que repartir los intentos entre muchas IP no sirve. OWASP: el contador va *«associated with the account itself, rather than the source IP address»* (Authentication Cheat Sheet, «Account Lockout»).
- **Un login correcto reinicia el contador.** Los valores son los del ejemplo de NIST: *«30 seconds up to an hour»* (SP 800-63B-4, §3.2.2). Se configuran en `banking.authentication.login-throttle`.
- **No le dice nada al atacante:** durante la espera el login responde la misma `401 INVALID_CREDENTIALS` que una contraseña incorrecta, **aunque la contraseña sea la correcta**, y hace el mismo trabajo de Argon2. No se puede saber si el usuario existe ni si está en espera. El intento queda auditado como `LOGIN_THROTTLED`.
- **Cómo se evita el bloqueo malicioso** (OWASP ASVS 5.0, 6.1.1): no hay bloqueo definitivo; la espera tiene un tope de 1 h, y los intentos que llegan durante la espera **no la alargan**. Lo peor que puede hacer alguien que conoce un usuario es mantenerlo en la espera máxima probando una vez por hora, y eso queda en la auditoría para el operador.
- **Bajo concurrencia:** el contador se suma con un `UPDATE … OUTPUT` atómico en una transacción propia, así no se pierden fallos simultáneos ni se borran con el rollback del login.

### Capa 2: rate limit (BFF)
| Ruta | Límite | Se cuenta por |
|---|---|---|
| `POST /bff/session` (login) | 10 por minuto (`BFF_LOGIN_RATE_LIMIT_PER_MINUTE`) | IP de la conexión |
| `POST`, `PUT`, `PATCH`, `DELETE` en `/api/*` | 60 por minuto (`BFF_API_RATE_LIMIT_PER_MINUTE`) | usuario de la sesión (sin sesión, la IP) |

- Al superarlo: `429` en `application/problem+json` con `code` = `RATE_LIMITED` y la cabecera `Retry-After`. La pantalla lo explica y nunca reintenta sola.
- **La IP sale de la conexión**, nunca de `X-Forwarded-For`: un cliente no la puede falsificar (OWASP ASVS 5.0, 15.3.4). El backend no ve la IP del navegador, por eso este límite vive en el BFF.
- **Es generoso a propósito en el login:** las operadoras móviles hacen salir a muchos clientes por la misma IP. La defensa fuerte del login es la capa 1; el rate limit frena bots simples y, en las mutaciones, que un script llene la base de transferencias `RECHAZADA` (OWASP ASVS 5.0, 2.4.1).
- **El navegador solo puede iniciar sesión por `POST /bff/session`:** el proxy no reenvía `/api/v1/auth/*` (404) y rechaza las rutas ambiguas (`//`, `;`, `..`, `%2f`) con 400, así que el JWT nunca llega al navegador y el límite no se esquiva.

### Probarlo
```bash
# 11 logins en el mismo minuto: el 11.º responde 429 con Retry-After
for i in $(seq 1 11); do curl -s -o /dev/null -w '%{http_code} ' -H 'Content-Type: application/json' \
  -d '{"username":"nadie","password":"x"}' http://localhost:3000/bff/session; done; echo
```
La espera por cuenta se ve en la base después de 6 fallos de un usuario: `SELECT username, failed_logins, locked_until FROM authentication.tbq_users`. (Ojo: con un usuario semilla, la cuenta queda en espera unos segundos; un login correcto después de la espera la libera.)

### Límites conocidos y qué haría con más tiempo
- **Varias instancias del BFF:** los contadores del rate limit viven en memoria, así que cada instancia cuenta aparte. Se resuelve con el *store* de Redis del mismo plugin. La capa 1 no tiene este límite porque vive en la base.
- **Deshabilitar la cuenta a los 100 fallos** (el techo de NIST) con un flujo de recuperación: hoy no hay recuperación de cuenta, y con el tope de 1 h llegar a 100 fallos lleva días.
- **MFA, CAPTCHA tras varios fallos y alertas al operador** cuando aparece `LOGIN_THROTTLED` en ráfaga.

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
  Responde `201` con la transferencia `COMPLETADA`. Un rechazo de negocio responde `422` con el `code` (`INSUFFICIENT_FUNDS`, `DAILY_LIMIT_EXCEEDED`, `DESTINATION_NOT_FOUND`, `DESTINATION_INACTIVE`, `SAME_ACCOUNT`, `SOURCE_INACTIVE` y, entre monedas, `EXCHANGE_RATE_UNAVAILABLE` o `AMOUNT_TOO_SMALL`) y el `transferId` de la transferencia `RECHAZADA`. `CURRENCY_MISMATCH` ya no se produce: sigue en el contrato solo por las transferencias rechazadas antes de RA1.

### Reglas
- **Moneda:** si el destino está en otra moneda, el monto se convierte con la tasa vigente (ver [Transferencias entre monedas](#transferencias-entre-monedas-ra1)). El destino puede ser de otro cliente.
- **Monto:** texto, mayor que cero, con la escala de la moneda (PYG sin decimales, USD con 2).
- **Límite diario** por **cliente y moneda**: 20.000.000 PYG o 3.000,00 USD, sumando todas sus cuentas, contado por **día calendario de Paraguay** (UTC-3). Se mide en la **moneda de origen**, también entre monedas. Una transferencia rechazada no consume el límite.
- La cuenta de origen tiene que ser del cliente del token (si no, 404) y estar activa.

### Idempotencia (en 4 líneas)
1. El cliente genera una clave (UUID) por intento y la manda en `Idempotency-Key`.
2. El backend guarda la clave junto con una huella del pedido: la **misma clave y el mismo pedido** devuelven el resultado original, sin volver a mover dinero.
3. La **misma clave con otro pedido** es un `422 IDEMPOTENCY_KEY_REUSED`.
4. Si dos pedidos con la misma clave llegan a la vez, el segundo espera al primero (clave única por cliente) y devuelve su resultado: un solo débito. Detalle en el ADR-030.

**Relación con la Parte B (el gateway corta, el backend termina):** si el BFF o el navegador vencen por timeout (`504 UPSTREAM_TIMEOUT`), el cliente no sabe si el débito se aplicó. La pantalla ofrece «Reintentar» y reenvía **la misma clave**: el backend devuelve el resultado original y **no debita dos veces**.

**Límites de la idempotencia (lo que no cubre):**
- **La clave vive solo en la pantalla.** Si el cliente recarga, cierra la pestaña o se le cae el navegador, la clave se pierde y un intento nuevo lleva otra clave: si el primero se aplicó, serían dos transferencias. Por eso el mensaje de resultado incierto le pide revisar «Mis transferencias» antes de cargarla de nuevo, que es la misma guía de Stripe: con el resultado sin resolver, *«don't retry with either the old key or a new one. Retrieve the relevant object»* ([Stripe, *Advanced error handling*, «Idempotency»](https://docs.stripe.com/error-low-level#idempotency)).
- **Dos dispositivos son dos operaciones.** Si el cliente carga la misma transferencia en dos navegadores, cada uno genera su clave y el backend ejecuta las dos. La idempotencia evita que un **reintento** se ejecute dos veces, no que el cliente haga **dos operaciones iguales**: el servidor no puede distinguir un error de un pago repetido legítimo. Lo acotan el bloqueo de fila (el saldo nunca queda negativo) y el límite diario.
- **Por qué la clave es aleatoria y no un hash del pedido:** un hash de monto y destino bloquearía pagos legítimos repetidos (pagarle dos veces lo mismo a la misma persona en el día). Kleppmann menciona las dos opciones, un UUID por pedido o un hash de los campos del formulario (*Designing Data-Intensive Applications*, 2.ª ed., cap. 13, «Uniquely identifying requests»).

### Concurrencia
Cada transferencia toma un bloqueo de escritura de fila **en un orden fijo** (primero el acumulado diario y después las dos cuentas, ordenadas por id), así que dos transferencias cruzadas no se traban entre sí (ADR-031). Además la tabla de cuentas tiene un `CHECK (balance >= 0)` como red de seguridad: el saldo nunca queda negativo. El límite diario se controla con una fila de acumulado por cliente y moneda (ADR-032).

### RA6: 50 transferencias simultáneas (evidencia)
Con el stack levantado (`docker compose --env-file backend/.env up --build -d`, o las 3 piezas en desarrollo) y la base recién creada:
```bash
./scripts/ra6-concurrency.sh 400000 50    # monto y cantidad (por defecto 100000 y 50)
```
Lanza 50 `POST` en paralelo desde `cliente1` (****1234, saldo 15.000.000) hacia `cliente2` (****4321), cada uno con su clave, y verifica: saldo final = inicial − completadas × monto, el destino acreditado con lo mismo, ningún saldo negativo y un movimiento nuevo por transferencia completada. Con 400.000 por transferencia se completan 37 y 13 se rechazan por `INSUFFICIENT_FUNDS`. La salida queda en `docs/evidencia/`. Evidencia de esa corrida: [`docs/evidencia/ra6-2026-11-18-121703.txt`](docs/evidencia/ra6-2026-11-18-121703.txt). Última corrida (22/11, con los saldos ya movidos: 32 completadas y 18 rechazadas): [`docs/evidencia/ra6-2026-11-22-142456.txt`](docs/evidencia/ra6-2026-11-22-142456.txt). Cada corrida cambia los saldos: para repetirla con la semilla limpia, `docker compose --env-file backend/.env down -v` y volver a levantar.

### Qué haría con más tiempo
- **Vencimiento de las claves de idempotencia** (por ejemplo, purgar las de más de 24 h con un job): hoy la tabla solo crece.
- **Un límite propio para `DESTINATION_NOT_FOUND`**, más estricto que el rate limit general de 60 por minuto, para frenar la enumeración de números de cuenta.
- **Clave que sobreviva a la pantalla:** guardar el intento pendiente (clave y pedido) para ofrecer «Reintentar» al volver, como recomienda Stripe en la misma página: *«If your application retries across […] process restarts, generate and persist a key for the operation»*. O, para cubrir también dos dispositivos, crear primero una orden de transferencia en el servidor y usar su id como clave, que es la segunda estrategia de Stripe: *«Derive the key from a user-attached object, like the ID of a shopping cart»*.

## Transferencias entre monedas (RA1)
Un cliente puede transferir de una cuenta en PYG a una en USD, o al revés. El banco convierte con su tipo de cambio de **compra y venta**, y la transferencia guarda la tasa aplicada y los dos montos. Las reglas de la [transferencia](#transferir) (saldo, límite, idempotencia, bloqueos y una sola transacción) no cambian.

### Cómo probarlo
- **Desde la pantalla:** entrá como `cliente1` y en **Transferir** elegí el origen `****1234` (PYG). Como destino poné `2000008765` (la cuenta `****8765` de `cliente2`, en USD), el monto `1500000` y **Continuar**. Antes de abrir la confirmación, la pantalla pide la cotización. La confirmación muestra «Destino: ****8765 · USD» y «Llegan aprox. USD 202,70 (tipo 7.400)». Al **Confirmar**, el resultado dice «Llegaron USD 202,70 (tipo 7.400)», y en **Mis transferencias** la fila muestra «PYG 1.500.000 → USD 202,70».
- **Con `curl`** (sesión de `cliente1` en `cookies.txt`). La cotización **no escribe nada**, así que no lleva clave de idempotencia:
  ```bash
  curl -s -b cookies.txt -H 'Content-Type: application/json' \
    -d '{"sourceAccountId":"cccccccc-0000-0000-0000-000000000001","destinationAccountNumber":"2000008765","amount":"1500000"}' \
    http://localhost:3000/api/v1/transfers/quote
  # {"destinationMaskedNumber":"****8765","destinationCurrency":"USD","amount":"1500000","currency":"PYG",
  #  "creditedAmount":"202.70","exchangeRate":"7400","rateSide":"SELL"}
  ```
  La transferencia es el mismo `POST /api/v1/transfers` de siempre, con su `Idempotency-Key`. La `201` suma `creditedAmount`, `creditedCurrency`, `exchangeRate` y `rateSide`. En una transferencia en la misma moneda, la tasa y el lado vienen en `null`.

### La tasa: compra y venta
Las tasas viven en `transfers.tbq_exchange_rates`, en guaraníes por 1 dólar, con una tasa de compra, una de venta y la fecha desde la que rigen. La semilla carga una tasa **ficticia**: compra 7.300 y venta 7.400. El lado de la tasa se elige según qué hace el cliente con los dólares:

| El cliente… | El banco… | Tasa | Ejemplo (verificado contra el stack) |
|---|---|---|---|
| manda PYG a una cuenta en USD (compra dólares) | vende USD | **venta** (7.400) | 1.500.000 ÷ 7.400 = 202,7027… → **USD 202,70** |
| manda USD a una cuenta en PYG (vende dólares) | compra USD | **compra** (7.300) | 100,00 × 7.300 → **PYG 730.000** |

- La base exige `venta >= compra > 0` (`CHECK`). La diferencia entre las dos es el margen del banco.
- **Vigencia:** rige la tasa más reciente cuya fecha de vigencia sea anterior o igual al momento de la operación. Las fechas se guardan en UTC, como todas las del sistema. La tasa «del día X» se carga con las **00:00 de X en Paraguay expresadas en UTC** (hoy, las 03:00 UTC), para que el cambio de tasa coincida con el cambio de día que ve el cliente, igual que el límite diario.
- **Una tasa se puede corregir mientras ninguna transferencia la usó.** Después es evidencia de lo que se cobró: un trigger rechaza el `UPDATE` o el `DELETE`. Si una tasa mal cargada ya se usó, se carga otra que rija desde ahora y, si hace falta, el operador reversa las transferencias afectadas.
- **En `prod` no hay tasa semilla** (los datos de prueba no corren ahí, ADR-017): hasta que tesorería cargue la primera, toda transferencia entre monedas se rechaza con `422 EXCHANGE_RATE_UNAVAILABLE`.

### El redondeo: uno solo, `HALF_EVEN`
El monto convertido se redondea **una sola vez**, al final, a la escala de la moneda de destino (USD con 2 decimales, PYG sin decimales). Redondear en dos pasos podría correr un empate.

Se usa `RoundingMode.HALF_EVEN`, el «redondeo del banquero»: ante un empate exacto, redondea hacia el dígito par. Así sube la mitad de las veces y baja la otra mitad, y en muchas conversiones no acumula un sesgo hacia un lado. Con una tasa hipotética con medio guaraní:

| Conversión | Resultado exacto | `HALF_EVEN` | `HALF_UP` |
|---|---|---|---|
| USD 1,00 × 7.300,5 | 7.300,5 | **7.300** (baja al par) | 7.301 |
| USD 1,00 × 7.301,5 | 7.301,5 | **7.302** (sube al par) | 7.302 |

Fuentes (verificadas en el texto original):
- Fowler, *Patterns of Enterprise Application Architecture*, «Money», p. 371: su `Money.multiply` usa `ROUND_HALF_EVEN` por defecto y deja elegir otro modo: *«We're providing a default rounding mode but you can set one yourself as well.»* En la p. 368 recomienda que la conversión entre monedas no sea una simple multiplicación: *«it's wise to have a convertor object to encapsulate the algorithm»*. Ese objeto es `ExchangeRate.convert`.
- Bloch, *Effective Java*, ítem 60, p. 220: `BigDecimal` da control total del redondeo, útil *«if you're performing business calculations with legally mandated rounding behavior»*. Si el regulador fijara otro modo, se cambia en un solo lugar.
- Horstmann, *Core Java*, vol. I, p. 175: `HALF_UP` es *«the rounding mode that you learned in school»*. También es válido; se eligió `HALF_EVEN` porque no tiene sesgo.

Si el monto convertido redondea a cero (por ejemplo, 1 PYG son USD 0,00), la transferencia se rechaza con `422 AMOUNT_TOO_SMALL` y no mueve dinero.

### Qué se guarda y qué pasa después
- **La transferencia guarda la conversión:** la copia de la tasa aplicada, el id de la fila de la que salió, el lado (compra o venta) y el monto acreditado. Un reintento con la misma `Idempotency-Key` devuelve exactamente la misma respuesta aunque la tasa haya cambiado.
- **Cotización y transferencia usan la misma regla** (`TransferQuoter`). El frontend nunca calcula la conversión: muestra lo que respondió el backend (CONSTITUTION VI-bis.4). Lo que muestra la cotización es «aprox.», porque la tasa podría cambiar entre la cotización y la confirmación; la transferencia usa la tasa vigente al ejecutarse.
- **Límite diario en la moneda de origen:** transferir 1.500.000 PYG a una cuenta en USD suma 1.500.000 al acumulado de PYG y nada al de USD.
- **La reversa no recotiza.** Debita del destino exactamente lo que se le acreditó y devuelve al origen exactamente lo que se debitó, con la tasa original. Ni el cliente ni el banco ganan o pierden por un cambio de tasa entre la transferencia y la reversa. Verificado contra el stack: después de la reversa, `****1234` recupera los 1.500.000 PYG y `****8765` vuelve a USD 1.000,00. Si el destino ya no tiene los dólares, `422 REVERSAL_INSUFFICIENT_FUNDS`, no se mueve dinero y el rechazo queda en la auditoría (`REVERSAL_REJECTED`).
- **Avisos (outbox):** cada titular ve el monto en la moneda de su cuenta: «Enviaste PYG 1.500.000 a ****8765.» y «Recibiste USD 202,70 de ****1234.».

### Simplificaciones y límites conocidos
- **Sin posición de cambio.** Un banco real registra la compra y la venta de divisas contra cuentas propias, y el margen como ganancia. Acá el débito en PYG y el crédito en USD van directo entre las cuentas de los clientes, así que la suma de saldos de cada moneda no se mantiene constante.
- **La tasa no vence:** rige hasta que se carga otra, sin antigüedad máxima. La mejora sería rechazar una tasa más vieja que un máximo configurable, para no operar con una tasa olvidada.
- **Un solo par (USD/PYG).** Un `CHECK` evita cargar otro par que el código no entiende. Sumar monedas sería sumar pares y una regla para elegir el lado.

Decisión completa: ADR-037 en [`docs/decisiones.md`](docs/decisiones.md).

## Mis transferencias (cliente)
- **Desde la pantalla:** entrá como `cliente1` y abrí **Mis transferencias** en el menú de arriba. Lista de a 10, la más reciente primero: fecha (hora de Paraguay), `****1234 → ****4321`, monto y estado (Completada, Rechazada, Reversada). Una rechazada muestra el motivo; una reversada, cuándo se reversó. Una transferencia entre monedas muestra los dos montos («PYG 1.500.000 → USD 202,70»). Al tocar una fila se ve el detalle, que entre monedas suma el monto acreditado y el tipo de cambio («7.400 (venta)»).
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
- **Entre monedas**, la reversa usa los montos guardados, sin recotizar: debita del destino lo acreditado y devuelve al origen lo debitado. La confirmación de la pantalla dice los dos montos.
- Si la cuenta de destino **no tiene saldo** para devolver el dinero: `422 REVERSAL_INSUFFICIENT_FUNDS`, no se mueve dinero y el rechazo queda en la auditoría (`REVERSAL_REJECTED`).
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

**Dónde ver los resultados:** pestaña *Actions* del repositorio (cada job muestra su log) y, al final de cada corrida, la sección *Artifacts* (`trivy-report`, `backend-test-reports` si hubo fallas).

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

Tipo de cambio de prueba (RA1, ficticio): compra 7.300 y venta 7.400 PYG por USD, vigente desde el 01/01/2026 a las 00:00 de Paraguay.

Movimientos de prueba (HU-04.1): `****1234` trae 35, `****5678` 7, `****4321` 22, `****8765` 6 y `****9999` 2. Las fechas son **relativas al momento en que se crea la base**, así que los filtros «Últimos 7 días» y «Este mes» siempre tienen datos recientes. El último movimiento de cada cuenta deja `balance_after` igual al saldo de la cuenta, y las transferencias entre `cliente1` y `cliente2` son pares de débito y crédito con la contraparte enmascarada.

> **Solo por ser una prueba técnica** la base se crea ya con usuarios y contraseñas conocidas, para que se pueda probar apenas se levanta. En un sistema real **no se cargarían datos en el primer arranque**: los usuarios se dan de alta por un proceso controlado, cada uno define su contraseña y nada de esto se publica en un README. Por eso los datos semilla están separados de las migraciones y **se desactivan en `prod`** (`banking.flyway.seed-enabled: false` en `application-prod.yml`, ADR-017).

## Pruebas
```bash
cd backend && ./mvnw verify     # 793 pruebas contra SQL Server real (Testcontainers), incluye ArchUnit y pruebas de contrato
cd bff && npm test              # 78 pruebas
cd frontend && npm test         # 173 pruebas
./scripts/e2e-login.sh          # 115 chequeos de punta a punta contra el sistema real
```
Las **pruebas mínimas del enunciado** están en la tabla [Cómo cumple el enunciado](#cómo-cumple-el-enunciado): saldo insuficiente, idempotencia, concurrencia, reversa, acceso a cuenta ajena, enmascaramiento antes del LLM y pruebas del frontend. Las de integración nunca usan H2: corren contra SQL Server 2022 en Docker.

## Supuestos
El enunciado deja algunos puntos abiertos. Las dudas se enviaron por correo y **el evaluador respondió el 19/11/2026**. Con esa respuesta:
- **Confirmados:** el 4, el 5 (toda solicitud bien formada que no cumple una regla se registra), el 6 y el 7, y del 3, los dos límites independientes por moneda de la cuenta debitada y que incluyen las cuentas propias.
- **A criterio del autor, documentados acá:** del 3, que una transferencia reversada deja de contar para el límite.
- **Más de lo pedido:** el 1 y el 2. Alcanzaba con la reversa por API; la pantalla y el listado son opcionales y están disponibles solo para el rol OPERADOR.
- **Decisiones propias:** el 8, el 9 y el 10, y del 3, el día calendario de Paraguay.

| # | Supuesto | Por qué |
|---|---|---|
| 1 | El operador reversa desde la pantalla **«Operaciones»** y también por API | RF5 no fija dónde; el frontend no lista una pantalla para el operador |
| 2 | El operador **no tiene cuentas**: ve las transferencias de todos los clientes de las últimas 24 h | Es un rol del banco, no un cliente |
| 3 | El límite diario es **por moneda** (20.000.000 PYG y 3.000 USD, independientes), por **día calendario de Paraguay**, **incluye** transferencias entre cuentas propias, y una transferencia **reversada deja de contar** | Lectura más estricta y segura de RF4 |
| 4 | Solo hay transferencias **dentro de Banco Prueba** (sin interbancarias) | RF4 valida que el destino exista y esté activo, así que tiene que estar en nuestra base |
| 5 | Los rechazos por regla de negocio (saldo, límite, destino, misma cuenta, origen inactivo, falta de tipo de cambio o monto convertido en cero) **se registran como `RECHAZADA` con su motivo**; los errores de formato (400) no | RF5 pide el estado `RECHAZADA` «con motivo», y así un reintento con la misma clave devuelve el mismo rechazo |
| 6 | Una reversa se **rechaza** si la cuenta de destino no tiene saldo para devolver el dinero | Ningún saldo puede quedar negativo |
| 7 | Las 24 h de la reversa se cuentan **desde que la transferencia quedó COMPLETADA** | Es el momento en que el dinero se movió |
| 8 | **Un solo backend y una sola base** (monolito modular, sin microservicios ni broker) | Permite que el débito, el crédito y el evento sean una transacción local (ver ADR-025 en [`docs/decisiones.md`](docs/decisiones.md)) |
| 9 | La sesión dura **15 minutos** sin refresh token | RF1 pide un JWT de 15 minutos o menos; el refresh token es parte de RA3, no elegido |
| 10 | La base se crea **con datos de prueba** (usuarios, cuentas y movimientos) | Solo porque es una prueba técnica; la semilla está separada y **no corre en `prod`** |

## Qué falta y qué haría con más tiempo
**Requerimientos avanzados elegidos:** RA1 (moneda cruzada), RA2 (outbox), RA4 (observabilidad), RA5 (integración continua) y RA6 (50 transferencias concurrentes). **No se hizo** RA7 (modelo de amenazas STRIDE). De RA3 (seguridad reforzada) se hizo una parte: la espera por cuenta tras logins fallidos y el rate limit (ver [Defensa contra fuerza bruta y abuso](#defensa-contra-fuerza-bruta-y-abuso)); falta el refresh token.

Con más tiempo:
- **Seguridad (resto de RA3):** refresh token con rotación. Hoy `DESTINATION_NOT_FOUND` permite averiguar si un número de cuenta existe; el rate limit de 60 mutaciones por minuto lo mitiga, y un límite propio para ese error lo cerraría.
- **Timeouts coordinados:** un `LOCK_TIMEOUT` en la transacción de la transferencia, menor que el timeout del BFF, para que una espera de bloqueo larga termine en un error limpio en vez de un éxito tardío (ver [`INCIDENTE.md`](INCIDENTE.md), sección 5).
- **Retención:** borrar las claves de idempotencia de más de 24 h y los eventos del outbox ya publicados de más de N días.
- **Claves primarias ordenadas:** los ids son UUID v4 (`UUID.randomUUID()`, aleatorios) en columnas `UNIQUEIDENTIFIER` con PK *clustered*, así que cada inserción cae en un lugar al azar del índice y lo fragmenta. Con este volumen no se nota; con millones de movimientos convendría un id ordenado por tiempo. Ojo: SQL Server ordena `UNIQUEIDENTIFIER` empezando por los últimos 6 bytes, así que un UUID v7 estándar **no** queda en orden; habría que usar un generador con el orden de SQL Server, `NEWSEQUENTIALID()`, o un `BIGINT IDENTITY` como clave *clustered* y el UUID como id público con índice aparte.
- **Paginación por cursor** en movimientos y transferencias, que no se corre cuando llegan filas nuevas.
- **Broker real** (Kafka o RabbitMQ) como otro adaptador del outbox, sin tocar los casos de uso.
- **LLM:** un conjunto de evaluación para medir y ajustar el prompt del asistente de reclamos, y probarlo con una clave real.
- **STRIDE (RA7):** documentar el modelo de amenazas del flujo de transferencia.
- **Moneda cruzada (RA1):** la posición de cambio del banco, un vencimiento configurable de la tasa y más pares de monedas (ver [sus límites](#simplificaciones-y-límites-conocidos)).
- **Frontend:** dividir el bundle (hoy ~800 kB) con carga diferida por ruta, y correr `responsive-check.sh` en el CI (necesita el stack completo levantado en el pipeline).

## Cómo se trabajó
Este repositorio es el **único que se entrega**, pero el trabajo se organizó desde un **repositorio padre aparte** (privado, **no incluido en esta entrega**), que tiene este repositorio como submódulo `app/`. El repo padre contiene el material de planificación:
- **Especificaciones con [OpenSpec](https://github.com/Fission-AI/OpenSpec):** cada historia se trabajó como un cambio de OpenSpec: propuesta (por qué y qué), specs con escenarios (qué tiene que pasar), diseño (decisiones y alternativas) y tareas. El autor leyó y aprobó cada plan **antes** de implementar. Al terminar, el cambio se archiva y sus specs pasan a la especificación vigente.
- **Registro de decisiones (ADR):** 38 decisiones con contexto, alternativas y fuentes. Las de diseño están resumidas en [`docs/decisiones.md`](docs/decisiones.md), con la misma numeración.
- **Backlog** con épicas e historias trazadas a cada commit (`(HU-xx.y)` en el asunto y `Refs:` al pie), PRD por épica y una **constitución** del proyecto: reglas no negociables sobre dinero, seguridad, arquitectura y estilo, contra las que se revisó cada cambio.
- **Fuentes verificadas** (OWASP, RFC 9457, el borrador IETF de `Idempotency-Key`, libros de arquitectura y patrones) usadas para justificar las decisiones.

En este repositorio, cada historia se entregó en **un PR por componente** (backend → BFF → frontend), integrados con *merge commit* para conservar los commits chicos.

## Declaración de uso de IA
**Herramientas usadas:** Claude Code (Anthropic), con dos modelos: **Claude Opus** para planificar (propuestas, specs, diseño y tareas de OpenSpec, los ADR), revisar cada cambio y explicarlo, y **Claude Sonnet** como subagente para implementar las tareas una por una. También se usó OpenSpec como marco de especificación.

**En qué partes:**
- **Planificación y documentación:** borradores de los PRD, specs, diseños, ADR, README, `INCIDENTE.md` y `RESPUESTAS.md`.
- **Código:** implementación de las tareas del backend, el BFF y el frontend, sus pruebas, los scripts (`e2e-login.sh`, `ra6-concurrency.sh`, `init-env.sh`) y el pipeline de CI.
- **El asistente de reclamos** usa además un LLM en tiempo de ejecución (Claude, por su SDK oficial), que en esta entrega corre en **modo simulado** porque no hay clave.

**Cómo se validó lo sugerido:**
- **Antes de implementar:** cada plan lo **leyó y aprobó el autor**, y se contrastó con el enunciado y con la constitución del proyecto. Las citas de fuentes (OWASP, RFC, libros) se verificaron contra la versión oficial.
- **Lógica y dinero:** pruebas automatizadas para cada requisito (793 en el backend, 78 en el BFF, 173 en el frontend y 115 chequeos e2e), contra **SQL Server real**, incluidas las pruebas mínimas del enunciado, concurrencia real con hilos y la evidencia de RA6 contra el sistema levantado.
- **Revisión de cada cambio:** el modelo de planificación revisó cada diff contra el diseño y la constitución, volvió a correr las pruebas y corrigió lo que encontró (por ejemplo, un problema de refresco de pantalla, un script de e2e que fallaba en silencio, o referencias a documentos que no estaban en este repositorio). El autor probó la aplicación a mano y autorizó cada commit.
- **Seguridad y datos:** reglas verificadas por código y por pruebas (ArchUnit para las dependencias, enmascarado garantizado por tipos, ningún dato sensible en logs ni auditoría), más análisis estático (Semgrep) y de dependencias (Trivy) en cada cambio.

El autor puede explicar y modificar en vivo cualquier parte de la entrega.

## Licencia

Este proyecto se publica bajo la [PolyForm Noncommercial License 1.0.0](LICENSE): se puede usar, copiar y modificar para **estudio, investigación y otros fines no comerciales**. Queda prohibido todo uso comercial sin permiso escrito del autor. No es una licencia de código abierto aprobada por la OSI.
