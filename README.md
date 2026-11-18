# Transferencias · Banco Prueba S.A.

Módulo web de transferencias para la banca digital de Banco Prueba S.A.

| Componente | Tecnología | Carpeta |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite + shadcn/ui + Tailwind | `frontend/` |
| BFF (*Backend for Frontend*) | Node.js + TypeScript + Fastify | `bff/` |
| API | Java 21 + Spring Boot 4.1 (arquitectura hexagonal) | `backend/` |
| Base de datos | SQL Server 2022 (Docker), migraciones Flyway por módulo | `backend/src/main/resources/db/` |
| Contratos | OpenAPI 3.1 (API first) | `api/` |

> 🚧 En construcción: el README completo (decisiones, supuestos, pendientes y declaración de uso de IA) se completa al final.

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
Levanta SQL Server, API y BFF reales, recorre login, sesión, rechazo 403 al operador, logout y revisa la auditoría. Al salir detiene lo que lanzó.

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
