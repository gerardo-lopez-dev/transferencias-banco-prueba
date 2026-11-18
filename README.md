# Transferencias · Banco Prueba S.A.

Módulo web de transferencias para la banca digital de Banco Prueba S.A.

| Componente | Tecnología | Carpeta |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite + Mantine | `frontend/` |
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

## Levantar en local
```bash
cp .env.example .env       # completar DB_PASSWORD, JWT_SECRET y BFF_SESSION_KEY
./run-local.sh             # SQL Server + creación de la base + API (perfil local)
```
- API: `http://localhost:8080`. Swagger UI en `http://localhost:8080/swagger-ui/index.html` (solo en `local`).
- BFF: `cd bff && npm ci && npm run dev` → `http://localhost:3000`
- Frontend: `cd frontend && npm ci && npm run dev`. Reenvía `/api` y `/bff` al BFF.

## Usuarios de prueba (datos ficticios)
| Usuario | Contraseña | Rol |
|---|---|---|
| `cliente1` | `Cliente1!2026` | CLIENTE |
| `cliente2` | `Cliente2!2026` | CLIENTE |
| `operador1` | `Operador1!2026` | OPERADOR |

## Pruebas
```bash
cd backend && ./mvnw verify     # contra SQL Server real (Testcontainers), incluye ArchUnit y pruebas de contrato
cd bff && npm test
cd frontend && npm test
```
