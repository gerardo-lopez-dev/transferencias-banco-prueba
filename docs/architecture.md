# Arquitectura

## 1. Componentes

```
Navegador ──► BFF (Node + TypeScript, Fastify) ──► API (Java 21 + Spring Boot) ──► SQL Server
  React        cookie cifrada con la sesión          JWT, reglas de negocio          un schema por módulo
               (el JWT nunca llega al navegador)
```

| Carpeta | Qué es |
|---|---|
| `frontend/` | SPA en React 19 + TypeScript + shadcn/ui + Tailwind. Solo habla con el BFF, por rutas relativas (`/bff`, `/api`) |
| `bff/` | *Backend for Frontend*: administra la sesión en una cookie `HttpOnly` cifrada y reenvía `/api/*` al backend, agregando el JWT |
| `backend/` | API REST en Java con **arquitectura hexagonal**, la explicada abajo |
| `api/` | Contratos OpenAPI: `openapi.yaml` (API) y `bff.openapi.yaml` (BFF). Se escriben **antes** que el código (API first) |

Cómo se comunican estas piezas en una transferencia, con diagramas: [transfer-flow.md](transfer-flow.md).

## 2. Arquitectura hexagonal del backend

### 2.1 La idea en una frase
**El negocio no depende de la tecnología; la tecnología depende del negocio.** Las reglas del banco (quién puede entrar, cuánto se puede transferir) viven en el centro y no saben nada de HTTP, de SQL Server ni de Spring. La tecnología se conecta por **puertos** (interfaces) mediante **adaptadores** (implementaciones). Si mañana cambia la base de datos o el framework web, se reescribe un adaptador y el negocio no se toca.

Seguimos la estructura de **Davi Vieira, *Designing Hexagonal Architecture with Java* (2.ª ed., Packt, 2023)**, que organiza cada módulo en **tres hexágonos**.

### 2.2 Módulos
El backend es un **monolito modular**: un solo despliegue, dividido en módulos de negocio independientes. Cada uno es dueño de su código **y de su schema de SQL Server**, con su propio historial de migraciones Flyway.

| Módulo | Responsabilidad | Schema |
|---|---|---|
| `authentication` | Login, JWT, usuarios y roles | `authentication` |
| `audit` | Registro inmutable de quién hizo qué y cuándo | `audit` |
| `accounts` | Cuentas, saldos y movimientos | `accounts` |
| `transfers` | Transferencias, reversas e idempotencia; incluye el outbox | `transfers` |
| `notifications` | Avisos al cliente a partir del outbox | `notifications` |
| `claims` | Asistente de reclamos (clasificación) | — |
| `shared` | Piezas transversales: seguridad, errores, correlación, configuración | — |

### 2.3 Estructura de cada módulo (ejemplo: `authentication`)

```
authentication/
├── domain/                              ① DOMAIN HEXAGON: el negocio, en Java puro
│   ├── entity/       User               objetos con identidad
│   ├── vo/           Role, IssuedToken  value objects: se definen por su valor
│   └── exception/    InvalidCredentialsException
│
├── application/                         ② APPLICATION HEXAGON: qué puede hacer el sistema
│   ├── usecases/     LogInUseCase       la intención del usuario (interfaz)
│   └── ports/
│       ├── input/    LogInInputPort     cómo se cumple el caso de uso (implementación)
│       └── output/   UserOutputPort,    lo que la aplicación necesita del exterior
│                     PasswordVerifierOutputPort, TokenIssuerOutputPort
│                     (audit además: RequestMetadataOutputPort → IP y correlación)
│
└── framework/                           ③ FRAMEWORK HEXAGON: la tecnología
    └── adapters/
        ├── input/rest/                  adaptadores de ENTRADA: el mundo llama al sistema
        │   ├── AuthController           HTTP → LogInUseCase
        │   ├── request/LoginRequest
        │   └── response/LoginResponse
        └── output/                      adaptadores de SALIDA: el sistema llama al mundo
            ├── mssql/                   implementa UserOutputPort con SQL Server
            │   ├── UserMssqlAdapter
            │   ├── data/UserData        entidad JPA (@Entity): nunca en el dominio
            │   ├── mappers/UserMssqlMapper   UserData ↔ User
            │   └── repository/UserRepository Spring Data
            └── security/
                ├── Argon2PasswordVerifierAdapter
                └── JwtTokenIssuerAdapter
```

### 2.4 Qué significa cada pieza

La guía detallada carpeta por carpeta, con qué va y qué no va, convenciones de nombres y una checklist para agregar un caso de uso, está en **[`backend/docs/hexagonal-structure.md`](../backend/docs/hexagonal-structure.md)**.


| Pieza | Responde a | Puede depender de |
|---|---|---|
| **Entity** (`domain/entity`) | ¿Qué *es* el negocio? Un objeto con identidad propia, por ejemplo un usuario | Solo el dominio |
| **Value object** (`domain/vo`) | Un concepto definido por su valor e inmutable, por ejemplo un rol o un monto | Solo el dominio |
| **Use case** (`application/usecases`) | ¿Qué *quiere hacer* el usuario? Por ejemplo, iniciar sesión | El dominio |
| **Input port** (`application/ports/input`) | ¿*Cómo* se cumple el caso de uso? Orquesta el dominio y los puertos de salida | El dominio y los puertos de salida |
| **Output port** (`application/ports/output`) | ¿Qué necesita la aplicación de afuera? Por ejemplo, buscar un usuario o emitir un token | El dominio |
| **Input adapter** (`framework/adapters/input`) | Traduce un protocolo (HTTP) a una llamada al caso de uso | La **interfaz** del caso de uso, nunca su implementación |
| **Output adapter** (`framework/adapters/output`) | Implementa un puerto de salida con una tecnología concreta | El puerto y la tecnología |
| **`data/`, `mappers/`, `repository/`** | El detalle de la persistencia: tabla ↔ objeto | Solo dentro de su adaptador |

**El flujo de un login:**
`AuthController` → `LogInUseCase` (interfaz) → `LogInInputPort` → `UserOutputPort` → `UserMssqlAdapter` → SQL Server.
El dominio (`User`) viaja por el medio sin saber nada de HTTP ni de JPA.

### 2.5 Reglas que se verifican en cada build (ArchUnit)
1. `domain` no depende de nada externo: ni Spring, ni JPA, ni HTTP, ni las otras capas.
2. `application` depende solo de `domain`.
3. Las entidades JPA (`@Entity`) viven solo en `framework/adapters/output/.../data`.
4. Los adaptadores de entrada usan las **interfaces** de los casos de uso.
5. Un módulo no usa el `framework` de otro, y se comunica con él **solo** por sus `usecases`. Por ejemplo, `authentication` audita mediante `RecordAuditEventUseCase`.

Si alguien rompe una regla, **el build falla**: la arquitectura no es una promesa del README, se comprueba.

### 2.6 Por qué así
- **Cambiar la tecnología sin tocar el negocio:** otra base de datos u otro proveedor de LLM es un adaptador nuevo.
- **Probar el negocio sin infraestructura:** el dominio se prueba con JUnit puro.
- **Orden y previsibilidad:** cualquier persona sabe dónde buscar cada cosa.

Las decisiones de diseño y sus alternativas se resumen en la sección «Decisiones de diseño» del README.

> *«Input ports are at the crossroads of a hexagonal system, helping translate what comes from the outside and goes in the direction of the Domain and Application hexagons.»* — Davi Vieira, *Designing Hexagonal Architecture with Java*, cap. 3.
>
> *«Source code dependencies must point only inward, toward higher-level policies.»* — Robert C. Martin, *Clean Architecture*, cap. 22.
