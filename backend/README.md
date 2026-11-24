# Backend · API de transferencias

API REST de Banco Prueba S.A. en **Java 21 + Spring Boot 4.1**, con **arquitectura hexagonal**, sobre **SQL Server 2022**.

- **Cómo está organizado el código** (qué va en cada carpeta): [`docs/hexagonal-structure.md`](docs/hexagonal-structure.md)
- **Visión general del sistema** (frontend, BFF, API): [`../docs/architecture.md`](../docs/architecture.md)
- **Contrato de la API** (OpenAPI 3.1, escrito antes que el código): [`../api/openapi.yaml`](../api/openapi.yaml)

## Módulos
| Módulo | Responsabilidad | Schema SQL Server |
|---|---|---|
| `authentication` | Login, emisión y validación del JWT, roles CLIENTE y OPERADOR | `authentication` |
| `accounts` | Cuentas, saldos y movimientos | `accounts` |
| `transfers` | Transferencias, reversas e idempotencia; incluye el outbox | `transfers` |
| `notifications` | Avisos al cliente a partir del outbox | `notifications` |
| `claims` | Asistente de reclamos: clasificación (LLM o simulada) | — |
| `audit` | Registro inmutable de logins, transferencias, reversas, reclamos y accesos denegados | `audit` |
| `shared` | Seguridad, errores problem+json, correlación, configuración, Flyway por módulo | — |

Cada módulo es dueño de su schema y de su historial de Flyway (`<schema>.flyway_schema_history`). Las migraciones se ejecutan en orden de dependencia (`banking.flyway.modules`).

## Requisitos
- Java 21 (el wrapper `./mvnw` baja Maven).
- Docker, para SQL Server y para las pruebas (Testcontainers).

## Configuración
Todo valor que cambia entre entornos se lee de una **variable de entorno**. En `prod` no hay ningún valor por defecto: si falta una variable, la app no arranca y la nombra.

| Variable | Para qué | Ejemplo |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Perfil: `local` (desarrollo) o `prod` | `local` |
| `SERVER_PORT` | Puerto HTTP | `8080` |
| `MANAGEMENT_PORT` | Puerto del actuator (salud y métricas) | `8081` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexión a SQL Server | ver `.env.example` |
| `JWT_SECRET` | Clave de firma del JWT: base64, de **al menos 32 bytes** | `openssl rand -base64 48` |
| `JWT_TTL` *(opcional)* | Duración del token; como máximo `PT15M` | `PT15M` |
| `CLAIMS_CLASSIFIER_MODE` | Clasificador de reclamos: `llm` o `simulated` | `simulated` |
| `ANTHROPIC_API_KEY` *(opcional)* | Clave para el modo `llm`; si falta, se usa el clasificador simulado | ver `.env.example` |
| `CLAIMS_LLM_MODEL`, `CLAIMS_LLM_TIMEOUT` *(opcionales)* | Modelo y timeout del LLM | `PT6S` |

El perfil `local` lee `backend/.env` automáticamente (se arranque desde la raíz del repositorio o desde `backend/`). Se crea desde `.env.example` con `../scripts/init-env.sh` o copiando el `.env.backend` recibido por correo. `.env` nunca se commitea.

## Levantar
```bash
cd ..                     # raíz del repositorio
./scripts/init-env.sh     # crea backend/.env (y los de bff y frontend); no pisa los existentes
./run-local.sh            # SQL Server (docker compose) + creación de la base + backend con perfil local
```
- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html` (solo en `local`)
- Salud: `http://localhost:8081/actuator/health` (`MANAGEMENT_PORT`)

Para probar el login:
```bash
curl -s localhost:8080/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"cliente1","password":"Cliente1!2026"}'
```

## Pruebas
```bash
./mvnw verify
```
Corre contra un **SQL Server real** (Testcontainers):
- **Unitarias** del dominio.
- **Integración** de los casos de uso y de los adaptadores.
- **Contrato:** las respuestas tienen que cumplir `api/openapi.yaml`.
- **Seguridad:** tokens vencidos, alterados o con `alg=none`, y roles.
- **Transferencias:** saldo, límite, idempotencia, concurrencia y reversa.
- **Outbox y avisos:** cada evento se publica y genera su aviso.
- **Reclamos:** enmascarado de datos y respaldo al clasificador simulado.
- **Auditoría:** inmutable y sin datos sensibles.
- **ArchUnit:** las reglas de la arquitectura hexagonal.

## Errores
Todas las respuestas de error usan `application/problem+json` (RFC 9457), con un `code` estable (por ejemplo `INVALID_CREDENTIALS` o `FORBIDDEN`) y un `correlationId`. El id de correlación viaja en la cabecera `X-Correlation-Id`.
