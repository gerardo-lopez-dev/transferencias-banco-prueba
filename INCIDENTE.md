# Análisis de incidente: doble débito del cliente C-1042

**Fecha del incidente:** 14/10/2026, 09:12 (hora de Paraguay) · **Reclamo:** 09:40 por call center
**Resumen:** una transferencia de PYG 1.500.000 de `***4471` a `***9020` se ejecutó **dos veces**. El cliente quedó debitado en PYG 3.000.000 y el destinatario recibió dos créditos.

## 1. Cronología

| Hora | Componente | Qué pasó |
|---|---|---|
| 09:12:03.118 | api-gw | Llega `POST /transferencias` (`corr=7f3a21`), C-1042, `***4471` → `***9020`, PYG 1.500.000 |
| 09:12:03.140 | svc-transf | `BEGIN tx=88121`: empieza el débito de `***4471` |
| 09:12:03.141 | svc-transf | La transacción **espera el bloqueo de fila** de `***4471`, que tiene tomado `tx=88107` |
| 09:12:08.141 | api-gw | Se vence el timeout de 5000 ms del gateway → **HTTP 504 al cliente**. El backend **sigue** procesando: nadie lo cancela |
| 09:12:09.902 | svc-transf | `COMMIT tx=88121` → **COMPLETADA**. El primer débito se hizo, 1,76 s después de que el cliente recibiera el 504 |
| 09:12:10.010 | app-movil | **Reintento automático 1/3**, con el cuerpo idéntico pero **otra correlación** (`corr=91bc07`) y sin una clave que lo vincule con el primero |
| 09:12:10.033 | svc-transf | `BEGIN tx=88122`: el backend lo trata como una transferencia **nueva** |
| 09:12:10.071 | svc-transf | `COMMIT tx=88122` → **COMPLETADA**. **Segundo débito** de PYG 1.500.000 (38 ms, ya sin bloqueo) |
| 09:12:10.090 | api-gw | HTTP 201 al cliente. La app muestra «éxito» una sola vez |
| 09:40:55.500 | call-center | El cliente reclama: «me debitaron dos veces 1.500.000 y el destinatario dice que recibió dos» |

## 2. Causa raíz

**La operación de transferencia no es idempotente, y un cliente la reintenta sola cuando el resultado es incierto.**

Un 504 del gateway **no** significa «la transferencia falló»: significa «no sé qué pasó». La transferencia seguía en curso y terminó bien. La app tomó ese 504 como una falla y reenvió el mismo pedido. El backend no tenía cómo reconocer que era el mismo intento:
- no había una clave de idempotencia;
- la correlación cambió (`7f3a21` → `91bc07`);
- no se valida la huella del pedido.

Así que lo ejecutó otra vez.

**Factores que contribuyeron:**
1. **Timeouts descoordinados.** El gateway corta a los 5 s, pero el backend puede esperar un bloqueo **sin límite** y terminar después. El cliente recibe un error de algo que sí ocurrió.
2. **Reintento automático de una mutación de dinero** en la app (hasta 3 veces). Para operaciones no idempotentes, un reintento automático es inseguro por diseño.
3. **Una transacción larga (`tx=88107`)** retuvo la fila de la cuenta casi 7 s (ver la sección 8). Sin esa espera no hubiera habido timeout, pero la causa raíz sigue siendo la falta de idempotencia: cualquier lentitud vuelve a disparar el error.
4. **Sin trazabilidad entre intentos:** una correlación nueva por reintento oculta que los dos pedidos son el mismo.

## 3. Impacto

- **Cliente C-1042:** PYG 1.500.000 debitados de más. Pudo quedarse sin saldo para otros pagos, y el duplicado también consumió **PYG 3.000.000 de su límite diario** en lugar de 1.500.000.
- **Destinatario `***9020`:** acreditado dos veces. El banco tiene que recuperar ese dinero.
- **El banco:** costo de atención, riesgo reputacional y regulatorio por un débito no autorizado, y un **defecto sistémico**. Cualquier transferencia que pase el timeout del gateway con la app reintentando puede duplicarse. Hay que buscar otros casos (sección 6) antes de dar el incidente por cerrado.
- **Señal de alcance:** si `tx=88107` era un proceso que bloquea cuentas (por ejemplo, un batch), todas las cuentas que tocó en esa ventana estuvieron expuestas.

## 4. Corrección inmediata (el mismo día)

1. **Confirmar el duplicado** con datos y no solo con el reclamo: dos transferencias `COMPLETADA` con el mismo cliente, origen, destino y monto, a 6 s de distancia (consulta de la sección 6), con los movimientos correspondientes en ambas cuentas.
2. **Reversar la segunda** (`tx=88122`) **con un contra-asiento**: un crédito a `***4471` y un débito a `***9020` por PYG 1.500.000, la transferencia marcada `REVERSADA` y el límite diario devuelto. **Nunca borrar** movimientos.
   - Si `***9020` ya no tiene saldo, el banco **igual acredita al cliente** (no puede cargar con el error del banco) y gestiona el recupero con el destinatario por otro canal.
3. **Desactivar el reintento automático** de `POST /transferencias` en la app (feature flag o configuración remota) hasta desplegar la corrección definitiva. Ante un timeout, mostrar «estamos confirmando tu transferencia» y consultar el estado, no reenviar.
4. **Buscar otros duplicados** con la consulta de la sección 6 sobre el historial, y reversar y avisar a cada cliente afectado.
5. **Subir el timeout del gateway** para esta ruta (por ejemplo, a 15 s) como paliativo, mientras se corrige la causa de las esperas de bloqueo.

## 5. Corrección definitiva

1. **Idempotencia de punta a punta** (la clave del arreglo):
   - La app genera una **`Idempotency-Key` (UUID) por intento de transferencia** y la **reutiliza en cada reintento** de ese intento.
   - El backend guarda la clave con una **huella del cuerpo**, en la **misma transacción** que la transferencia, con una restricción única por cliente y clave.
   - Un reintento devuelve el **mismo resultado** sin volver a debitar, y la misma clave con otro cuerpo da 422.
   - Así funciona nuestra solución (`POST /api/v1/transfers`; ver `LedgerSentinel` y `TransferExecution` en `backend/.../transfers/application/ports/input/` y la tabla `transfers.tbq_idempotency_keys`). Con eso, el reintento de las 09:12:10 habría recibido el resultado de `tx=88121`, sin un segundo débito. Si hubiera llegado **mientras** `tx=88121` seguía en curso, habría esperado y devuelto el mismo resultado.
2. **Reintentos solo con la misma clave**, y nunca automáticos para mutaciones de dinero sin ella. En nuestro frontend (`frontend/src/features/transfers/TransferPage.tsx`), la clave se genera al confirmar, y «Reintentar» reenvía el mismo cuerpo con la misma clave.
3. **Coordinar los timeouts:** el backend tiene que **fallar antes** que el gateway, para que un error del gateway signifique de verdad «no ocurrió».
   - Por ejemplo, `SET LOCK_TIMEOUT 3000` (o `jakarta.persistence.lock.timeout`) en la transacción de la transferencia, más un timeout de transacción, ambos por debajo del timeout del gateway.
   - Así, una espera de bloqueo larga termina en un error limpio (rollback) en vez de un éxito tardío.
   - En nuestra solución, el BFF corta a los 10 s (`API_TIMEOUT_MS`) y la idempotencia cubre el caso. Agregar el `LOCK_TIMEOUT` del backend es una mejora pendiente que dejamos documentada.
4. **Consulta del resultado:** un endpoint para consultar una transferencia por su clave o su id (`GET /api/v1/transfers/{id}` ya existe), para que la app confirme el estado tras un timeout en lugar de reenviar.
5. **Trazabilidad:** propagar la misma correlación en los reintentos, o un `X-Retry-Of`, y registrar la clave de idempotencia en la auditoría de la transferencia (sin datos del cliente), para unir los intentos al investigar.
6. **Acortar las transacciones** que bloquean cuentas: sin llamadas a sistemas externos dentro de una transacción, y procesos batch en lotes chicos con commits frecuentes.

## 6. Cómo detectarlo antes

**Consulta de duplicados probables** (correrla cada 5 minutos como alerta, y una vez sobre todo el historial). Está escrita sobre nuestro esquema (`transfers.tbq_transfers`):

```sql
-- Two COMPLETADA transfers with the same customer, source, destination and amount
-- less than 60 seconds apart: a probable duplicate to review.
SELECT a.id            AS first_transfer,
       b.id            AS second_transfer,
       a.customer_id,
       a.source_account_id,
       a.destination_account_id,
       a.amount,
       a.currency,
       a.created_at    AS first_at,
       b.created_at    AS second_at,
       DATEDIFF(MILLISECOND, a.created_at, b.created_at) AS gap_ms
FROM transfers.tbq_transfers a
JOIN transfers.tbq_transfers b
  ON  b.customer_id            = a.customer_id
  AND b.source_account_id      = a.source_account_id
  AND b.destination_account_id = a.destination_account_id
  AND b.amount                 = a.amount
  AND b.id                    <> a.id
  AND b.created_at >  a.created_at
  AND b.created_at <= DATEADD(SECOND, 60, a.created_at)
WHERE a.status = 'COMPLETADA'
  AND b.status = 'COMPLETADA'
ORDER BY b.created_at DESC;
```
Un par legítimo (dos pagos iguales a propósito) es posible, por eso es una **alerta para revisar** y no una reversa automática.

**Alertas que lo habrían anticipado:**
- **«504 del gateway seguido de un COMMIT» en la misma correlación:** cualquier pedido que el cliente vio como error pero el backend completó. Es la señal exacta de este incidente. Se calcula uniendo los logs del gateway y del servicio por `corr`.
- **Tasa de 504 en `POST /transferencias`** por encima de lo normal (por ejemplo, más de 3 en 5 minutos).
- **Reintentos de la app** sobre `POST /transferencias` (el log `reintento automático` de app-movil) con un 2xx en el reintento.

## 7. Qué le respondería al cliente

> Estimada/o cliente:
>
> Confirmamos que el 14/10/2026 a las 09:12 su transferencia de **Gs. 1.500.000** a la cuenta terminada en **9020** se registró **dos veces** por una falla de nuestro sistema, no por algo que usted haya hecho.
>
> Ya **reintegramos los Gs. 1.500.000 debitados de más** a su cuenta terminada en 4471. Puede verlo en sus movimientos como «Reversa». El límite diario de ese día también quedó corregido. No necesita hacer nada más; nosotros nos ocupamos de regularizar el crédito duplicado con el destinatario.
>
> Corregimos la causa para que no vuelva a ocurrir. Le pedimos disculpas por la molestia.
>
> Número de reclamo: **#…** · Ante cualquier duda, puede responder este mensaje o llamarnos al …

(Se responde **después** de reversar, nunca con una promesa: el cliente tiene que ver el dinero de vuelta cuando lee el mensaje.)

## 8. ¿Por qué la primera transacción tardó casi siete segundos?

Porque estuvo **esperando un bloqueo de fila**, no trabajando. El log de las 09:12:03.141 lo dice: `esperando bloqueo de fila cuenta=***4471 (retenido por tx=88107)`.

- `tx=88121` empezó a las 03.140 e hizo commit a las 09.902, es decir, **6,76 s**. Casi todo ese tiempo es espera.
- La segunda transacción (`tx=88122`), con la misma cuenta y ya **sin** el bloqueo, tardó **38 ms**. Esa es la duración real del trabajo.
- Otra transacción (`tx=88107`) tenía tomada la fila de `***4471` (`UPDLOCK` o un `UPDATE` sin commit) y la soltó recién cerca de las 09:12:09.9.
- **Hay que investigar `tx=88107`:** qué la ejecutó y por qué duró tanto. Puede ser otra transferencia de la misma cuenta atascada, una transacción con una llamada a un servicio externo adentro, o un proceso batch que actualiza saldos en una sola transacción larga.
- En SQL Server esto aparece como esperas `LCK_M_U` o `LCK_M_X` sobre la fila de la cuenta.

**Qué monitorearía para anticiparlo:**
- **Bloqueos:** el *blocked process report* con un umbral bajo (`sp_configure 'blocked process threshold', 2`, capturado con Extended Events), más `sys.dm_os_waiting_tasks` y `sys.dm_exec_requests` (`blocking_session_id`, `wait_type LIKE 'LCK_M_%'`, `wait_time`). Alertar si una espera de bloqueo pasa de 1 s.
- **Transacciones largas:** `sys.dm_tran_active_transactions` / `sys.dm_tran_session_transactions`, con una alerta si una transacción abierta pasa de 2 s, y el nombre de quién la abrió.
- **Latencia de las transferencias:** p95 y p99 de `POST /transferencias` y del tiempo de la transacción, separando el tiempo de espera de bloqueo (métrica propia alrededor del `SELECT … WITH (UPDLOCK)`). Alertar cuando el p99 se acerca al timeout del gateway.
- **504 del gateway por ruta**, y la alerta «504 seguido de COMMIT» de la sección 6.
- **Procesos batch:** duración y horario, para que no se crucen con la operación en línea sobre las mismas cuentas.
