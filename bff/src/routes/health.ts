import type { FastifyPluginAsync } from 'fastify';

const health: FastifyPluginAsync = async (app) => {
  app.get('/bff/health', async () => ({ status: 'UP' }));
};

export default health;
