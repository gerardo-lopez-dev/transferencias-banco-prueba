import type { FastifyReply, FastifyRequest } from 'fastify';

/** Same shape as the backend's Problems helper: RFC 9457 plus `code` and `correlationId`. */
export function sendProblem(
  request: FastifyRequest,
  reply: FastifyReply,
  status: number,
  code: string,
  title: string,
  detail: string,
): FastifyReply {
  return reply
    .code(status)
    .type('application/problem+json')
    .send({
      type: `urn:bancoprueba:problem:${code.toLowerCase().replaceAll('_', '-')}`,
      title,
      status,
      detail,
      instance: request.url.split('?')[0],
      code,
      correlationId: request.correlationId,
    });
}
