# Build:  docker build --build-context frontend=frontend -t banking-bff bff   (from app/)
# The image also serves the compiled SPA (same origin, ADR-019). The SPA source lives outside bff/,
# so it comes in as the named build context "frontend". The frontend build does not need api/
# (the generated schema files are committed).

# --- frontend stage: builds the SPA once; only what the build needs is copied (never node_modules or .env) ---
FROM node:24-alpine AS spa
WORKDIR /frontend
COPY --from=frontend package.json package-lock.json ./
RUN npm ci
COPY --from=frontend tsconfig.json tsconfig.app.json tsconfig.node.json vite.config.ts index.html components.json ./
COPY --from=frontend public public
COPY --from=frontend src src
RUN npm run build

# --- build stage: compiles the BFF (tsc) ---
FROM node:24-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY tsconfig.json tsconfig.build.json ./
COPY src src
RUN npm run build

# --- production dependencies only ---
FROM node:24-alpine AS deps
WORKDIR /deps
COPY package.json package-lock.json ./
RUN npm ci --omit=dev

# --- runtime stage: non-root, no secrets (everything comes from environment variables, validated with Zod) ---
FROM node:24-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY --from=deps /deps/node_modules node_modules
COPY --from=build /build/dist dist
COPY package.json ./
COPY --from=spa /frontend/dist public
ENV FRONTEND_DIST=/app/public
USER node
EXPOSE 3000
CMD ["node", "dist/server.js"]
