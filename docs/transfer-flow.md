# Cómo se comunican las piezas en una transferencia

Tres vistas, de lejos a cerca: los componentes, los módulos del backend y el recorrido de una transferencia paso a paso. El detalle de la arquitectura hexagonal está en [architecture.md](architecture.md).

## 1. Componentes

El navegador nunca ve el JWT: lo guarda el BFF en una cookie cifrada y lo agrega en cada llamada a la API.

```mermaid
flowchart LR
    nav["Navegador<br/>React 19"]
    bff["BFF<br/>Node + Fastify"]
    api["API<br/>Java 21 + Spring Boot 4.1"]
    db[("SQL Server<br/>un schema por módulo")]

    nav -- "HTTP + cookie HttpOnly cifrada" --> bff
    bff -- "HTTP + JWT (Authorization)" --> api
    api -- "JPA + Flyway" --> db
```

## 2. Módulos del backend

Un solo despliegue (**monolito modular**). Un módulo habla con otro solo por sus `usecases`; nunca toca su `framework` ni su schema. ArchUnit lo comprueba en cada build.

```mermaid
flowchart LR
    subgraph api["API (un despliegue)"]
        transfers["transfers<br/>transferencias, reversas,<br/>idempotencia, outbox"]
        accounts["accounts<br/>cuentas, saldos, movimientos"]
        audit["audit<br/>quién hizo qué y cuándo"]
        notifications["notifications<br/>avisos al cliente"]
    end

    transfers -- "GetCustomerAccountUseCase<br/>PostTransferUseCase" --> accounts
    transfers -- "RecordAuditEventUseCase" --> audit
    transfers -. "evento TransferCompleted<br/>(outbox, asíncrono)" .-> notifications
```

- Línea llena: llamada directa, dentro de la misma transacción.
- Línea punteada: evento. `transfers` no sabe quién lo escucha.

## 3. Una transferencia, paso a paso

La parte de arriba es una sola transacción: o queda todo (débito, crédito, estado, evento y auditoría) o no queda nada. El aviso al cliente va después, fuera de la transacción.

```mermaid
sequenceDiagram
    autonumber
    actor C as Cliente
    participant B as BFF
    participant T as transfers<br/>(TransferExecution)
    participant A as accounts
    participant D as SQL Server

    C->>B: POST /api/v1/transfers + Idempotency-Key
    B->>T: misma llamada + JWT

    rect rgb(235, 242, 250)
    note over T,D: una transacción
    T->>D: ¿la clave ya se usó?
    alt clave ya usada
        D-->>T: sí
        T-->>B: la misma respuesta de la primera vez
    else clave nueva
        T->>D: transferencia PENDIENTE + registro de la clave
        note right of T: si llega otra con la misma clave,<br/>espera acá y recibe la primera respuesta
        T->>D: bloquea el uso diario del cliente
        note right of T: serializa las transferencias<br/>de un mismo cliente
        T->>A: PostTransferUseCase
        A->>D: bloquea las dos cuentas (por id ascendente),<br/>debita y acredita
        T->>D: transferencia COMPLETADA
        T->>D: evento en el outbox + auditoría
        T-->>B: 201 Created
    end
    end
    B-->>C: comprobante
```

Si una regla falla (saldo insuficiente, límite diario), la transferencia queda **RECHAZADA** con su motivo: es una respuesta, no un error que deshace todo.

## 4. El aviso al cliente (outbox)

Cada cierto tiempo, un relay toma los eventos pendientes y los publica. Si la publicación falla, reintenta. Si un evento llega dos veces, `notifications` lo ignora, porque guarda el id de cada evento procesado.

```mermaid
sequenceDiagram
    participant S as OutboxScheduler
    participant R as OutboxRelay
    participant D as SQL Server
    participant N as notifications

    loop cada poll-interval
        S->>R: runOnce()
        R->>D: toma los eventos PENDING (bloqueados:<br/>otro relay los saltea)
        R->>N: publica TransferCompleted
        N->>D: ¿el id del evento ya se procesó?
        alt nuevo
            N->>D: guarda el aviso y el id del evento
        else repetido
            N-->>R: lo ignora
        end
        R->>D: evento PUBLISHED (o reintento después)
    end
```

## Por qué así

| Decisión | Qué evita |
|---|---|
| BFF con cookie cifrada | Que el JWT quede en el navegador, al alcance de un script |
| `Idempotency-Key` | Que un reintento (doble clic, red lenta) debite dos veces |
| Bloqueo del uso diario, y de las cuentas en orden de id | Saldos mal con transferencias simultáneas, y bloqueos cruzados (*deadlocks*) |
| Outbox en la misma transacción | Un débito sin su aviso, o un aviso de algo que no pasó |
| Consumidor que recuerda los eventos procesados | Avisos repetidos cuando el relay reintenta |
