import Fastify, { type FastifyInstance } from 'fastify';
import type { Config } from './config.js';

export async function buildApp(config: Config): Promise<FastifyInstance> {
  const app = Fastify({ logger: true });
  app.decorate('config', config);
  return app;
}

declare module 'fastify' {
  interface FastifyInstance {
    config: Config;
  }
}
