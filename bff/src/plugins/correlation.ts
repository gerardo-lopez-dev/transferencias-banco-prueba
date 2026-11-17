import { randomUUID } from 'node:crypto';
import type { IncomingMessage } from 'node:http';
import fp from 'fastify-plugin';

export const CORRELATION_HEADER = 'x-correlation-id';
// Same rule as the backend: otherwise a hostile value could reach logs or headers.
const VALID = /^[A-Za-z0-9-]{1,64}$/;

/** Used as Fastify's genReqId so the id is also in every log line (`correlationId`). */
export function resolveCorrelationId(req: IncomingMessage): string {
  const header = req.headers[CORRELATION_HEADER];
  const value = Array.isArray(header) ? header[0] : header;
  return value !== undefined && VALID.test(value) ? value : randomUUID();
}

export default fp(async (app) => {
  app.decorateRequest('correlationId', '');
  app.addHook('onRequest', async (request) => {
    request.correlationId = request.id;
  });
  app.addHook('onSend', async (request, reply) => {
    reply.header(CORRELATION_HEADER, request.correlationId);
  });
});

declare module 'fastify' {
  interface FastifyRequest {
    correlationId: string;
  }
}
