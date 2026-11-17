import fp from 'fastify-plugin';
import { sendProblem } from '../problem.js';

/** Every BFF-originated error leaves as problem+json with `code` and `correlationId`. */
export default fp(async (app) => {
  app.setNotFoundHandler((request, reply) =>
    sendProblem(request, reply, 404, 'NOT_FOUND', 'No encontrado', 'El recurso solicitado no existe.'),
  );
  app.setErrorHandler((error, request, reply) => {
    const status =
      typeof error === 'object' && error !== null && 'statusCode' in error && typeof error.statusCode === 'number'
        ? error.statusCode
        : 500;
    if (status >= 500) {
      request.log.error({ err: error }, 'unhandled error');
      return sendProblem(request, reply, 500, 'INTERNAL_ERROR', 'Error interno', 'Ocurrió un error inesperado.');
    }
    return sendProblem(request, reply, status, 'INVALID_REQUEST', 'Solicitud inválida', 'La solicitud no es válida.');
  });
});
