import type { FastifyPluginAsync, FastifyRequest } from 'fastify';
import { z } from 'zod';
import type { BankingApiClient } from '../clients/bankingApi.js';
import { sendProblem } from '../shared/problem.js';

const loginRequestSchema = z.object({
  username: z.string().min(1).max(50),
  password: z.string().min(1).max(128),
});

const session: FastifyPluginAsync<{ bankingApi: BankingApiClient; loginRateLimitPerMinute: number }> = async (
  app,
  { bankingApi, loginRateLimitPerMinute },
) => {
  app.get('/bff/session', async (request, reply) => {
    const { session } = request;
    const username = session.get('username');
    const role = session.get('role');
    const expiresAt = session.get('expiresAt');
    if (username === undefined || role === undefined || expiresAt === undefined || expiresAt <= Date.now()) {
      session.delete();
      return sendProblem(request, reply, 401, 'NO_SESSION', 'Sin sesión', 'No hay una sesión activa.');
    }
    return reply.code(200).send({ username, role, expiresAt: new Date(expiresAt).toISOString() });
  });

  app.delete('/bff/session', async (request, reply) => {
    request.session.delete();
    return reply.code(204).send();
  });

  // Keyed by the connection address, never by Forwarded/X-Forwarded-For (CONSTITUTION §II.7).
  const loginRateLimit = {
    max: loginRateLimitPerMinute,
    timeWindow: '1 minute',
    keyGenerator: (request: FastifyRequest) => request.socket.remoteAddress ?? 'unknown',
  };

  app.post('/bff/session', { config: { rateLimit: loginRateLimit } }, async (request, reply) => {
    const body = loginRequestSchema.safeParse(request.body);
    if (!body.success) {
      return sendProblem(request, reply, 400, 'INVALID_REQUEST', 'Solicitud inválida', 'Usuario y contraseña son obligatorios.');
    }

    const result = await bankingApi.login(body.data, request.correlationId);
    switch (result.kind) {
      case 'ok': {
        const expiresAt = Date.now() + result.expiresIn * 1000;
        request.session.set('accessToken', result.token);
        request.session.set('username', result.username);
        request.session.set('role', result.role);
        request.session.set('expiresAt', expiresAt);
        // The cookie never outlives the token (D7). secure-session takes maxAge in seconds.
        request.session.options({ maxAge: result.expiresIn });
        return reply.code(200).send({
          username: result.username,
          role: result.role,
          expiresAt: new Date(expiresAt).toISOString(),
        });
      }
      case 'invalid-credentials':
        return sendProblem(request, reply, 401, 'INVALID_CREDENTIALS', 'Credenciales inválidas', 'Usuario o contraseña inválidos.');
      case 'unavailable':
        request.log.warn({ reason: result.reason }, 'banking API login unavailable');
        return sendProblem(
          request,
          reply,
          503,
          'UPSTREAM_UNAVAILABLE',
          'Servicio no disponible',
          'No pudimos conectar con el banco. Intentá de nuevo en unos minutos.',
        );
      default: {
        const unreachable: never = result;
        return unreachable;
      }
    }
  });
};

export default session;
