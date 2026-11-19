# Guía de la estructura hexagonal del backend

Esta guía dice **qué va y qué no va en cada carpeta**. Úsala cada vez que agregues una clase. La explicación general de la arquitectura está en [`../../docs/architecture.md`](../../docs/architecture.md).

Seguimos la estructura de **Davi Vieira, *Designing Hexagonal Architecture with Java*** (2.ª ed., Packt, 2023): cada módulo de negocio se divide en **tres hexágonos**.

> **Fuente:** Davi Vieira, *Designing Hexagonal Architecture with Java*, 2.ª ed. (Packt, 2023):
> - cap. 2: Domain hexagon;
> - cap. 3 y 7: Application hexagon, *use cases* e *input/output ports*;
> - cap. 4 y 8: Framework hexagon y *adapters*;
> - cap. 13: las entidades JPA en `framework.adapters.output.<tec>.data`.
>
> Es **una** forma de implementar la arquitectura hexagonal; hay otras igual de válidas (ver el [README principal](../../README.md#arquitectura)).

```
py.bancoprueba.banking
├── authentication/          ← módulo de negocio
│   ├── domain/              ① Domain hexagon
│   ├── application/         ② Application hexagon
│   └── framework/           ③ Framework hexagon
├── audit/                   ← módulo de negocio (misma estructura)
├── accounts/, transfers/, notifications/, claims/  ← módulos de negocio (misma estructura)
└── shared/framework/        ← piezas técnicas transversales
```

**Regla de oro:** las dependencias apuntan hacia adentro.

```
framework  ──►  application  ──►  domain
```

`domain` no conoce a nadie, `application` solo conoce a `domain`, y `framework` conoce a los dos. ArchUnit (`ArchitectureTest`) lo verifica en cada build.

---

## ① `domain/`: el negocio, en Java puro

Sin Spring, sin JPA, sin HTTP y sin `java.sql`. Si una clase necesita una anotación de un framework, **no va acá**.

### `domain/entity/`
| Va | No va |
|---|---|
| Objetos del negocio **con identidad**: dos objetos con los mismos datos pero distinto id son distintos | Clases `@Entity` de JPA (van en `framework/.../data/`) |
| Reglas propias del objeto, como métodos con nombre del negocio (`account.debit(amount)`) | Setters genéricos y acceso a la base |
| Validación de invariantes en el constructor | DTO de HTTP |

Ejemplos: `User`, `AuditEvent`. Futuros: `Account`, `Transfer`.

### `domain/vo/`: value objects
| Va | No va |
|---|---|
| Conceptos **definidos por su valor**, inmutables, normalmente `record` o `enum` | Cualquier cosa con identidad propia |
| Validación en el constructor compacto (J1) | Lógica que necesita repositorios |

Ejemplos: `Role`, `IssuedToken`, `AuditAction`. Futuros: `Money`, `Currency`, `AccountNumber`.

### `domain/exception/`
| Va | No va |
|---|---|
| Excepciones **del negocio**, *unchecked*, con nombre del negocio (`InvalidCredentialsException`, en el futuro `InsufficientFundsException`) | Excepciones técnicas (`SQLException`, de HTTP) |
| | Códigos de estado HTTP: la traducción a `401`, `422`, etc. la hace `shared/framework/web/GlobalExceptionHandler` |

---

## ② `application/`: qué puede hacer el sistema

Orquesta el dominio para cumplir lo que pide un usuario. **Sin tecnología:** solo puede usar `@Service` y `@Transactional` de Spring. **Nunca** importa nada de `framework`.

### `application/usecases/`
| Va | No va |
|---|---|
| **Interfaces** que expresan la intención del usuario: `LogInUseCase`, `RecordAuditEventUseCase` | Implementaciones |
| Los `record` de entrada y salida del caso de uso (`LogInUseCase.Result`) | DTO de HTTP (van en `framework/.../request/` y `response/`) |

Los **controllers** y los **otros módulos** dependen de estas interfaces, nunca de la implementación.

### `application/ports/input/`
| Va | No va |
|---|---|
| La **implementación** de cada caso de uso: `LogInInputPort implements LogInUseCase` | Acceso directo a la base, a HTTP o a librerías externas |
| La transacción (`@Transactional`) | Reglas del negocio que pertenecen a una entidad (van en `domain`) |
| Las llamadas al dominio y a los puertos de salida | |

### `application/ports/output/`
| Va | No va |
|---|---|
| **Interfaces** de lo que la aplicación necesita del exterior: `UserOutputPort`, `PasswordVerifierOutputPort`, `TokenIssuerOutputPort`, `AuditLogOutputPort`, `RequestMetadataOutputPort` | Implementaciones |
| Se definen con tipos del dominio (`Optional<User> findByUsername(String)`) | Tipos de la tecnología (`UserData`, `HttpServletRequest`, `Jwt`) |

Si un caso de uso necesita algo técnico (la hora, la IP, un token), **lo pide por un output port**. Así se hizo `RequestMetadataOutputPort` para la IP y la correlación.

---

## ③ `framework/`: la tecnología

Acá se decide **cómo** se conecta el sistema con el mundo. Es lo único que se reescribe si cambia la tecnología.

### `framework/adapters/input/rest/`: adaptadores de entrada
| Va | No va |
|---|---|
| Controllers REST: traducen HTTP → caso de uso → HTTP (`AuthController`) | Lógica de negocio |
| Inyectan la **interfaz** `XxxUseCase` | El `XxxInputPort` (lo prohíbe ArchUnit) |
| `request/`: DTO de entrada con Bean Validation (`LoginRequest`) | Entidades de dominio expuestas directamente en la respuesta |
| `response/`: DTO de salida que coinciden con `api/openapi.yaml` (`LoginResponse`) | |

Otros adaptadores de entrada posibles: `input/cli/`, `input/messaging/`.

### `framework/adapters/output/<tecnología>/`: adaptadores de salida
Una subcarpeta **por tecnología**: `mssql/` (SQL Server), `security/` (Argon2 y JWT), `web/` (datos de la petición) y, en el futuro, `llm/`.

| Va | No va |
|---|---|
| `XxxAdapter implements XxxOutputPort` (`UserMssqlAdapter`, `JwtTokenIssuerAdapter`) | Reglas del negocio |
| Todo el detalle técnico de esa tecnología | Código de otro módulo |

Dentro de un adaptador de persistencia (`mssql/`):

| Carpeta | Va | Ejemplo |
|---|---|---|
| `data/` | Entidades JPA (`@Entity`, `@Table(schema = "<module>")`). **El único lugar con `@Entity`** (ArchUnit) | `UserData`, `AuditLogData` |
| `mappers/` | Conversión `data` ↔ `domain`, en los dos sentidos | `UserMssqlMapper` |
| `repository/` | Interfaces de Spring Data (`JpaRepository`, `Repository`) | `UserRepository`, `AuditLogRepository` |

---

## `shared/framework/`: piezas técnicas transversales
| Carpeta | Va |
|---|---|
| `config/` | Configuración técnica común: Flyway por módulo, validación de variables de entorno |
| `security/` | Cadena de Spring Security, configuración del JWT, handlers de 401 y 403, `Clock` |
| `web/` | Filtro de correlación, `GlobalExceptionHandler` (excepción → problem+json), `RequestContext` |

`shared` **no tiene** `domain` ni `application`: no contiene reglas del negocio.

---

## Recursos (`src/main/resources/`)
| Ruta | Va |
|---|---|
| `db/<module>/migration/` | Migraciones Flyway del **schema del módulo** (`V1__...sql`), en todos los entornos |
| `db/<module>/seed/` | Datos ficticios de prueba, **excluidos en `prod`** |
| `application.yml`, `application-local.yml`, `application-prod.yml` | Configuración. Los valores van por variable de entorno |

---

## Comunicación entre módulos
Un módulo usa a otro **solo** por su `application/usecases/`. Por ejemplo, `LogInInputPort` (authentication) registra la auditoría llamando a `RecordAuditEventUseCase` (audit).

**Prohibido:** usar los `ports` o el `framework` de otro módulo, o leer sus tablas.

## Convención de nombres
| Pieza | Nombre |
|---|---|
| Caso de uso | `VerboSustantivoUseCase` (`LogInUseCase`) |
| Implementación | `VerboSustantivoInputPort` |
| Puerto de salida | `SustantivoOutputPort` |
| Adaptador de salida | `SustantivoTecnologíaAdapter` (`UserMssqlAdapter`) |
| Entidad JPA | `SustantivoData` |
| Mapper | `SustantivoTecnologíaMapper` |
| Controller | `SustantivoController` |
| DTO HTTP | `SustantivoRequest` / `SustantivoResponse` |

## Checklist para agregar un caso de uso
1. ¿Hay un concepto nuevo del negocio? Crearlo en `domain/entity`, `domain/vo` o `domain/exception`.
2. Crear la interfaz en `application/usecases`.
3. Si necesita algo del exterior, crear la interfaz en `application/ports/output`.
4. Implementar el caso de uso en `application/ports/input`.
5. Implementar los adaptadores de salida en `framework/adapters/output/<tecnología>` (más `data`, `mappers` y `repository`).
6. Exponerlo en `framework/adapters/input/rest`, **después** de agregar el endpoint a `api/openapi.yaml` (API first).
7. Escribir las pruebas: dominio con JUnit puro; caso de uso y adaptadores con integración (Testcontainers); y la prueba de contrato.
8. Correr `./mvnw verify`: ArchUnit tiene que seguir en verde.
