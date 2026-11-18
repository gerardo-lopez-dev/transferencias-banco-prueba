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
| `/operaciones` | OPERADOR | «Operaciones» (provisoria: el contenido llega con la reversa) |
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
- `formatMoney`: PYG sin decimales, USD con 2 y un valor que un `double` no representa.
