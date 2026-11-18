import fp from 'fastify-plugin';
import { sendProblem } from '../shared/problem.js';

const MUTATING = new Set(['POST', 'PUT', 'PATCH', 'DELETE']);

/**
 * CSRF defence (ADR-019), on top of SameSite=Strict: a cross-site HTML form cannot send
 * application/json. A DELETE without body (no content-type) is allowed.
 */
export default fp(async (app) => {
  app.addHook('onRequest', async (request, reply) => {
    if (!MUTATING.has(request.method)) return;
    const path = request.url;
    if (!path.startsWith('/bff/') && !path.startsWith('/api/')) return;
    const contentType = request.headers['content-type'];
    if (contentType === undefined && request.method === 'DELETE') return;
    const mediaType = contentType?.split(';')[0]?.trim().toLowerCase();
    if (mediaType !== 'application/json') {
      return sendProblem(
        request,
        reply,
        415,
        'UNSUPPORTED_MEDIA_TYPE',
        'Tipo de contenido no soportado',
        'Las solicitudes que modifican datos deben usar Content-Type: application/json.',
      );
    }
  });
});
