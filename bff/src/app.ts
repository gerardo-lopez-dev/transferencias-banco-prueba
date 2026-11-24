import helmet from '@fastify/helmet';
import Fastify, { type FastifyInstance } from 'fastify';
import { type BankingApiClient, createBankingApiClient } from './clients/bankingApi.js';
import type { Config } from './config/env.js';
import correlation, { resolveCorrelationId } from './plugins/correlation.js';
import apiProxy from './plugins/apiProxy.js';
import csrf from './plugins/csrf.js';
import errors from './plugins/errors.js';
import rateLimit from './plugins/rateLimit.js';
import session from './plugins/session.js';
import spa from './plugins/spa.js';
import health from './routes/health.js';
import sessionRoutes from './routes/session.js';

export async function buildApp(config: Config, options: { logger?: boolean; bankingApi?: BankingApiClient } = {}): Promise<FastifyInstance> {
  const app = Fastify({
    logger: (options.logger ?? true)
      ? { redact: ['req.headers.authorization', 'req.headers.cookie', 'res.headers["set-cookie"]'] }
      : false,
    genReqId: resolveCorrelationId,
  });
  app.decorate('config', config);

  await app.register(correlation);
  await app.register(helmet);
  await app.register(session, { config });
  await app.register(errors, { spaFallback: config.frontendDist !== undefined });
  await app.register(rateLimit);
  await app.register(csrf);
  await app.register(health);
  await app.register(sessionRoutes, {
    bankingApi: options.bankingApi ?? createBankingApiClient({ baseUrl: config.apiBaseUrl }),
    loginRateLimitPerMinute: config.loginRateLimitPerMinute,
  });
  await app.register(apiProxy, { config });
  if (config.frontendDist !== undefined) {
    await app.register(spa, { root: config.frontendDist });
  }
  return app;
}

declare module 'fastify' {
  interface FastifyInstance {
    config: Config;
  }
}
