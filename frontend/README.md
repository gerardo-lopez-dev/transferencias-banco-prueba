# Frontend · Banca digital

SPA en **React 19 + TypeScript + Vite + shadcn/ui + Tailwind CSS 4** (ADR-028). Solo habla con el **BFF**, por rutas relativas (`/bff/*`, `/api/*`). **Nunca ve el JWT**: la sesión vive en una cookie `HttpOnly` que administra el BFF.

- Contrato del BFF: [`../api/bff.openapi.yaml`](../api/bff.openapi.yaml)
- Contrato de la API: [`../api/openapi.yaml`](../api/openapi.yaml)
- Los tipos de los dos contratos se generan con `npm run gen:api` (API first).

## Pantallas
| Ruta | Quién | Qué |
|---|---|---|
| `/login` | Todos | Inicio de sesión, con validación y mensajes claros |
| `/cuentas` | CLIENTE | «Mis cuentas»: una tarjeta por cuenta (número enmascarado, moneda, saldo con `formatMoney`, «Inactiva» si corresponde) con estados de carga, vacío y error |
| `/cuentas/:accountId` | CLIENTE | Detalle de la cuenta (se llega desde la tarjeta): número enmascarado, moneda, saldo y tabla de movimientos con fecha en hora de Paraguay, monto con signo y saldo posterior. Filtro por **selector de rango de fechas** (shadcn `Popover` + `Calendar`, en español, semana desde el lunes, atajos «Últimos 7 días», «Últimos 30 días», «Este mes» y «Limpiar»), paginación «Anterior» / «Siguiente» y estado en la URL (`?from&to&page`) |
| `/transferir` | CLIENTE | «Transferir» (`?from=<accountId>` preselecciona el origen): formulario, confirmación y resultado. Se llega con el botón «Transferir» de «Mis cuentas» y del detalle de la cuenta. Ver «Transferencias» abajo |
| `/transferencias` | CLIENTE | «Mis transferencias»: tabla de a 10 (página en la URL `?page`) con fecha en hora de Paraguay, `****1234 → ****4321`, monto, estado (badge) y, debajo, el motivo del rechazo o «Reversada el …». Cada fila lleva al detalle. Estados de carga, vacío y error con «Código de seguimiento» |
| `/transferencias/:id` | CLIENTE | Detalle de una transferencia: monto, cuentas enmascaradas, descripción, fechas (creada, completada, reversada), quién la reversó y el motivo del rechazo. Un 404 muestra «No encontramos la transferencia.» |
| `/avisos` | CLIENTE | «Avisos»: los últimos 20 avisos del cliente (`GET /api/v1/notifications?size=20`), del más nuevo al más viejo, cada uno con su fecha en hora de Paraguay y el mensaje (por ejemplo «Recibiste PYG 1.500.000 de ****1234.»). Se vuelve a pedir cada vez que se entra a la pantalla y después de una transferencia (el aviso nace unos segundos después, cuando el relay del outbox lo publica). Estados de carga, vacío («No tenés avisos.») y error con «Código de seguimiento» |
| `/operaciones` | OPERADOR | «Operaciones»: transferencias de las últimas 24 horas de todos los clientes (de a 10). El botón **Reversar** aparece solo si la API marca `reversible`; abre un `AlertDialog` con el resumen y un motivo opcional (hasta 140). Éxito → aviso «Transferencia reversada.»; 409 → aviso «Esta transferencia ya estaba reversada.» (la lista se refresca); 422 → el mensaje dentro del diálogo |
| `/reclamos` | CLIENTE | «Reclamos»: asistente que clasifica un reclamo. Ver «Reclamos» abajo |
| `/` | Con sesión | Redirige a la pantalla del rol |

Las rutas por rol son **experiencia de usuario**: la autorización real la hace la API.

## Estructura
```
src/
├── app/                  composición: App, router, layout, QueryClient, vencimiento de sesión
├── api/                  ÚNICO cliente HTTP (client.ts) + tipos generados de los contratos
├── features/             una carpeta por funcionalidad, como los módulos del backend
│   ├── authentication/   LoginPage, RequireRole, useSession / useLogin / useLogout
│   ├── accounts/         Mis cuentas y detalle: useAccounts, useAccount, useAccountEntries, AccountCard, AccountDetailPage, DateRangePicker
│   ├── transfers/        TransferPage (formulario, confirmación, resultado) y useTransfer (`api.ts`)
│   ├── notifications/    Avisos: useNotifications (`api.ts`) y NotificationsPage
│   ├── claims/           Reclamos: ClaimAssistantPage y useClassifyClaim
│   └── operations/       Operaciones
├── components/ui/        componentes de shadcn/ui (los genera su CLI y quedan en el repo: código propio)
├── lib/                  utils.ts: `cn()` para combinar clases de Tailwind
├── shared/               errors.ts (mensajes por `code`, nunca por texto), money.ts (`formatMoney`) y dates.ts (días en hora de Paraguay)
└── test/                 MSW (handlers según los contratos) y helpers de render
```

**Reglas:**
- Sin `any`: lo que llega del BFF se valida con **Zod**.
- Los mensajes de error se eligen por `code` con un `switch` exhaustivo.
- Las mutaciones **nunca se reintentan solas**.
- Ante un **401 de la API**, la app muestra «Tu sesión expiró. Volvé a ingresar.» y vuelve al login.
- **Sin configuración por entorno:** el mismo build sirve en todos los entornos.

## Transferencias (`features/transfers`)
- **Formulario** (React Hook Form + Zod): origen (`Select`, solo cuentas **activas**), número de destino (8 a 20 dígitos), monto como **texto** y descripción opcional (hasta 140). El monto se valida según la moneda del origen con `normalizeAmount` (`shared/money.ts`): PYG solo dígitos (los puntos de miles se quitan) y USD hasta 2 decimales (coma o punto). Nunca pasa por `number`.
- **Confirmación** (`AlertDialog`): resumen con el origen y el destino enmascarados (`****` + últimos 4), el monto formateado y la descripción. «Volver» no envía nada.
- **Clave de idempotencia:** `crypto.randomUUID()` al presionar «Confirmar». El intento (`{ key, body }`) lo guarda la mutación: «Reintentar» reenvía **el mismo cuerpo con la misma clave**. Si el usuario vuelve a enviar los mismos datos después de un resultado incierto, también se conserva la clave. Un intento distinto (otros datos, o después de un rechazo definitivo) usa una clave nueva. `useTransfer` usa `retry: false` y `AbortSignal.timeout(15000)`: **nunca se reintenta solo**.
- **Resultados:** 201 → tarjeta «Transferencia realizada» (y se invalidan las cuentas y los movimientos); 422 y 400 → mensaje por `code` (definitivo); timeout, error de red, 502, 503 o 504 → «No pudimos confirmar la transferencia…» con «Reintentar» (incierto). Cualquier otro error muestra el mensaje genérico y el «Código de seguimiento».

## Reversa (`features/operations`)
- `useRecentTransfers(page)` y `useReverseTransfer()` (`retry: false`, nunca se reintenta solo). Al terminar bien o con 409 se refresca la lista. Sin motivo, el cuerpo es `{}`: el BFF rechaza con 415 un `POST` que no sea JSON (defensa CSRF).
- Los estados se muestran con `StatusBadge` (`features/transfers/parts.tsx`): Completada en verde de éxito, Rechazada en gris, Reversada con borde.

## Reclamos (`features/claims`)
- Pantalla `/reclamos` (solo `CLIENTE`, enlace «Reclamos» en el menú). `ClaimAssistantPage`: texto «Contanos qué pasó» con contador x/2000 (mínimo 10, validado con Zod y recortado) y el aviso fijo de que se ocultan datos sensibles antes del análisis.
- `useClassifyClaim()` (`retry: false`) llama a `POST /api/v1/claims/classify`. `classifyClaim` devuelve `{ classification, source }`; `source` sale de la cabecera `X-Classifier-Source` (`LLM`, `SIMULATED` o `RULES`, por defecto `RULES`) usando `requestWithHeaders` de `src/api/client.ts`.
- El resultado muestra la categoría con ícono, la prioridad (sin rojo: el rojo es solo para errores), el resumen y quién clasificó. Un error muestra el mensaje y el código de seguimiento, y se puede reintentar.

## Interfaz
- **shadcn/ui + Tailwind CSS 4** (plugin `@tailwindcss/vite`). Para agregar un componente: `npx shadcn@latest add <nombre>`; queda en `src/components/ui/` y se puede editar.
- **Paleta del PDF del enunciado** (en `src/index.css`): primario `#523178`, texto secundario `#6b6880`. Rojo solo para errores y verde solo para éxito. Solo modo claro.
- **Tipografía Inter** desde el propio bundle (`@fontsource-variable/inter`, sin CDN). **Íconos** con `lucide-react` y **avisos** con Sonner.
- **Montos:** llegan como texto y se muestran con `formatMoney(amount, currency)` (`src/shared/money.ts`), que le pasa el **string** a `Intl.NumberFormat('es-PY')`: PYG sin decimales, USD con 2, con el código de la moneda. Nunca se convierten a `number`.

## Configuración
La única variable es `BFF_URL` (por defecto `http://localhost:3000`), en `frontend/.env` (se crea desde `.env.example` con `../scripts/init-env.sh` o copiando el `.env.frontend` recibido por correo). La usa **solo** el proxy del servidor de desarrollo de Vite y **nunca entra al bundle**: no se agregan variables `VITE_*` con URLs ni secretos. `.env` nunca se commitea.

## Correr
```bash
npm ci
npm run dev        # Vite. Reenvía /api y /bff al BFF (BFF_URL, por defecto http://localhost:3000)
npm run build      # compila; el BFF puede servir dist/ desde el mismo origen (FRONTEND_DIST)
```

## Pruebas
```bash
npm test           # Vitest + Testing Library + MSW (el BFF simulado según su contrato)
```
- **Prueba del flujo de login de punta a punta contra el BFF simulado** (`LoginPage.test.tsx`: *logs in a client end to end against the mocked BFF*), que es la prueba de frontend que exige el enunciado.
- Validación sin llamar al BFF, credenciales inválidas, BFF caído, doble envío y login de operador.
- Rutas por rol, cierre de sesión y sesión vencida (401).
- Hooks de sesión y mensajes de error.
- Cuentas, transferencias (idempotencia y reintento), reversa, avisos y reclamos.
- `formatMoney`: PYG sin decimales, USD con 2 y un valor que un `double` no representa.
