import fp from 'fastify-plugin';
import { sendProblem } from '../shared/problem.js';

/** Every BFF-originated error leaves as problem+json with `code` and `correlationId`. */
export default fp<{ spaFallback?: boolean }>(async (app, options) => {
  app.setNotFoundHandler((request, reply) => {
    const path = request.url;
    const isBackendPath = path === '/api' || path.startsWith('/api/') || path === '/bff' || path.startsWith('/bff/');
    if (options.spaFallback === true && request.method === 'GET' && !isBackendPath) {
      return reply.sendFile('index.html');
    }
    return sendProblem(request, reply, 404, 'NOT_FOUND', 'No encontrado', 'El recurso solicitado no existe.');
  });
  app.setErrorHandler((error, request, reply) => {
    const status =
      typeof error === 'object' && error !== null && 'statusCode' in error && typeof error.statusCode === 'number'
        ? error.statusCode
        : 500;
    // A refused/reset connection arrives either wrapped by reply-from (as `cause`) or as the raw network error.
    const codeOf = (e: unknown): unknown => (typeof e === 'object' && e !== null && 'code' in e ? e.code : undefined);
    const causeCode = codeOf(typeof error === 'object' && error !== null && 'cause' in error ? error.cause : undefined) ?? codeOf(error);
    const upstreamDown = causeCode === 'ECONNREFUSED' || causeCode === 'ECONNRESET' || causeCode === 'UND_ERR_SOCKET';
    if (upstreamDown) {
      request.log.warn({ code: causeCode }, 'upstream connection failed');
      return sendProblem(request, reply, 502, 'UPSTREAM_UNAVAILABLE', 'Servicio no disponible', 'El servicio no está disponible. Intentá de nuevo en unos minutos.');
    }
    // Thrown by @fastify/rate-limit (see plugins/rateLimit.ts); Retry-After is already on the reply.
    if (status === 429) {
      return sendProblem(request, reply, 429, 'RATE_LIMITED', 'Demasiadas solicitudes', 'Demasiados intentos. Esperá un momento y volvé a probar.');
    }
    if (status >= 500 && ![502, 503, 504].includes(status)) {
      request.log.error({ err: error }, 'unhandled error');
      return sendProblem(request, reply, 500, 'INTERNAL_ERROR', 'Error interno', 'Ocurrió un error inesperado.');
    }
    // reply-from raises 504 for header/body/connect timeouts. The session is left untouched.
    if (status === 504) {
      return sendProblem(request, reply, 504, 'UPSTREAM_TIMEOUT', 'Tiempo de espera agotado', 'La operación tardó demasiado en responder.');
    }
    if (status === 502 || status === 503) {
      return sendProblem(request, reply, 502, 'UPSTREAM_UNAVAILABLE', 'Servicio no disponible', 'El servicio no está disponible. Intentá de nuevo en unos minutos.');
    }
    return sendProblem(request, reply, status, 'INVALID_REQUEST', 'Solicitud inválida', 'La solicitud no es válida.');
  });
});
