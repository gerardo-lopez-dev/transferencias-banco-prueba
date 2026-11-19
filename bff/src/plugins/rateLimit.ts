import rateLimit from '@fastify/rate-limit';
import fp from 'fastify-plugin';

/**
 * Registers @fastify/rate-limit with no global limit: each route declares its own (login in
 * routes/session.ts, mutations in plugins/apiProxy.ts). State is in memory, so with several
 * instances each one counts separately. A 429 is thrown and rendered by the errors plugin.
 */
export default fp(async (app) => {
  await app.register(rateLimit, {
    global: false,
    // Becomes a 429 problem+json with code RATE_LIMITED in the errors plugin. `statusCode` drives the status.
    errorResponseBuilder: () => Object.assign(new Error('Rate limit exceeded'), { statusCode: 429 }),
  });
});
