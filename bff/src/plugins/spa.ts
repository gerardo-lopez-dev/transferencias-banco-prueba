import { resolve } from 'node:path';
import fastifyStatic from '@fastify/static';
import fp from 'fastify-plugin';

/** Serves the compiled SPA (same origin as the API, ADR-019). Fallback is handled in errors.ts. */
export default fp<{ root: string }>(async (app, { root }) => {
  await app.register(fastifyStatic, { root: resolve(root) });
});
