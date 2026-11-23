# BFF · Backend for Frontend

Servidor **Node.js + TypeScript + Fastify 5** que se pone entre el navegador y la API Java.

**Por qué existe:** para que el **JWT nunca llegue al navegador**. El BFF guarda el token en una **cookie cifrada** (`HttpOnly; Secure; SameSite=Strict`) que JavaScript no puede leer, y lo agrega como `Authorization: Bearer` cuando reenvía las llamadas a la API. Es el patrón que recomienda OWASP (*Session Management Cheat Sheet*: *«Use HttpOnly; Secure; SameSite=Strict cookies (preferred) or a Backend-for-Frontend (BFF) pattern»*).

- Contrato que ve el navegador: [`../api/bff.openapi.yaml`](../api/bff.openapi.yaml)
- Contrato de la API que consume: [`../api/openapi.yaml`](../api/openapi.yaml). Sus tipos se generan con `npm run gen:api`.

## Endpoints
| Método y ruta | Qué hace |
|---|---|
| `POST /bff/session` | Login: llama a la API, guarda el token en la cookie y devuelve `{ username, role, expiresAt }`, **sin el token** |
| `GET /bff/session` | Quién soy: 200 con la sesión vigente, o 401 `NO_SESSION` |
| `DELETE /bff/session` | Logout: borra la cookie (204) |
| `/api/*` | Proxy a la API Java: agrega `Authorization` desde la sesión, nunca reenvía la cookie y, si la API responde 401, borra la sesión |
| `GET /bff/health` | Salud |

## Estructura (puertos y adaptadores, versión liviana)
El BFF no tiene lógica de negocio. Aplica la misma idea que el backend (ver [`../backend/docs/hexagonal-structure.md`](../backend/docs/hexagonal-structure.md)), simplificada:

```
src/
├── server.ts, app.ts   arranque y composición (las dependencias se inyectan en buildApp, así se prueban)
├── config/             variables de entorno validadas con Zod: si falta una, no arranca y la nombra
├── routes/             ENTRADA: endpoints del BFF (session.ts, health.ts)
├── clients/            SALIDA: cliente HTTP tipado hacia la API (bankingApi.ts); el login usa timeout de 5 s y el proxy `/api/*`, `API_TIMEOUT_MS`
│   └── generated/      tipos generados desde api/openapi.yaml (no se editan a mano)
├── plugins/            transversal: correlación, CSRF, errores problem+json, cookie de sesión, helmet, proxy, SPA
└── shared/             problem+json
```

**Reglas** (TypeScript Handbook):
- Sin `any`: lo que llega de afuera entra como `unknown` y se valida con **Zod**.
- Los resultados posibles son **uniones discriminadas** (`ok` | `invalid-credentials` | `unavailable`), y cada `switch` sobre ellas es **exhaustivo** (`never`).
- Toda llamada saliente tiene **timeout** y propaga `X-Correlation-Id`.

## Configuración
| Variable | Para qué |
|---|---|
| `BFF_PORT` | Puerto (por ejemplo, `3000`) |
| `API_BASE_URL` | URL de la API Java (por ejemplo, `http://localhost:8080`) |
| `API_TIMEOUT_MS` | Espera máxima por la API, en ms (entero positivo). Por defecto 10000 solo si `NODE_ENV` no es `production`; en producción es obligatoria. Si se vence, responde 504 `UPSTREAM_TIMEOUT` y no borra la sesión |
| `BFF_LOGIN_RATE_LIMIT_PER_MINUTE`, `BFF_API_RATE_LIMIT_PER_MINUTE` | Logins por IP y mutaciones por usuario, por minuto. Por defecto 10 y 60 solo si `NODE_ENV` no es `production`; en producción son obligatorias |
| `BFF_SESSION_KEY` | Clave de la cookie cifrada: 64 caracteres hex (`node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"`) |
| `BFF_COOKIE_SECURE` | `true` en producción (HTTPS); `false` solo en local |
| `FRONTEND_DIST` *(opcional)* | Carpeta del frontend compilado, para servirlo desde el mismo origen |

En desarrollo se leen de `bff/.env` (`node --env-file=.env`). Se crea desde `.env.example` con `../scripts/init-env.sh` o copiando el `.env.bff` recibido por correo. `.env` nunca se commitea.

## Correr
```bash
npm ci
npm run dev      # tsx watch, lee .env
npm run build && npm start
```

## Pruebas
```bash
npm test
```
- **Sesión:** login, quién soy y logout; cookie `HttpOnly` y `SameSite=Strict`; el token nunca sale al navegador; sesión vencida.
- **Cliente de la API:** contra un upstream falso, con éxito, 401, 5xx, timeout, JSON inválido y error de red.
- **Proxy:** inyecta `Authorization`, no reenvía la cookie y borra la sesión ante un 401. Con las cuentas: los saldos (texto) llegan sin cambios y un 404 `problem+json` pasa tal cual, sin borrar la sesión.
- **CSRF:** 415 si el cuerpo no es JSON.
- **Correlación y cabeceras de seguridad.**
- **Contrato:** las respuestas de `/bff/session` se validan contra `api/bff.openapi.yaml`.

## Imagen Docker
La imagen compila el frontend y lo sirve desde el mismo origen (`FRONTEND_DIST=/app/public`). El código del frontend está fuera de `bff/`, así que entra como contexto con nombre. Desde la raíz del repositorio:
```bash
docker build --build-context frontend=frontend -t banking-bff bff
docker run --rm -p 3000:3000 --env-file bff/.env banking-bff
```
- Multi-etapa sobre `node:24-alpine`: compila el SPA, compila el BFF con `tsc` y deja solo `dist/`, las dependencias de producción y el SPA.
- Corre como el usuario `node` (no root) y no lleva `.env` ni secretos: la configuración llega por variables de entorno y, si falta alguna, el BFF no arranca y dice cuáles.
