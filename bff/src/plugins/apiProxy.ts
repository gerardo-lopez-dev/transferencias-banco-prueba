import httpProxy from '@fastify/http-proxy';
import fp from 'fastify-plugin';
import type { Config } from '../config/env.js';
import { sendProblem } from '../shared/problem.js';
import { CORRELATION_HEADER } from './correlation.js';

/**
 * Paths a proxy and the backend could read differently: repeated slashes, `;` matrix parameters, encoded
 * slashes or backslashes, and dot segments. Rejected outright (like Spring's StrictHttpFirewall) instead of
 * normalised, so no variant can slip past the checks below.
 */
function isAmbiguousPath(url: string): boolean {
  const raw = url.split('?')[0] ?? '';
  return /\/\/|;|\\|%2f|%5c|(^|\/)(\.|%2e){1,2}(\/|$)/i.test(raw);
}

/** True for /api/v1/auth and everything below it, whatever the case or percent-encoding. */
function isBackendAuthPath(url: string): boolean {
  const raw = url.split('?')[0] ?? '';
  let path: string;
  try {
    path = decodeURIComponent(raw);
  } catch {
    path = raw;
  }
  return /^\/api\/v1\/auth(\/|$)/i.test(path);
}

/**
 * /api/* -> backend. The JWT lives only in the encrypted session cookie: it is attached here as
 * Authorization and never copied to a response. The session cookie itself is not forwarded.
 */
export default fp<{ config: Config }>(async (app, { config }) => {
  const mutationLimit = app.rateLimit({
    max: config.apiRateLimitPerMinute,
    timeWindow: '1 minute',
    keyGenerator: (request) => request.session.get('username') ?? request.socket.remoteAddress ?? 'unknown',
    allowList: (request) => ['GET', 'HEAD', 'OPTIONS'].includes(request.method),
  });
  await app.register(httpProxy, {
    upstream: config.apiBaseUrl,
    prefix: '/api',
    rewritePrefix: '/api',
    // Mutations only: per session user, or per connection address without a session. Reads are not counted.
    preHandler: (request, reply, done) => {
      if (isAmbiguousPath(request.url)) {
        sendProblem(request, reply, 400, 'INVALID_REQUEST', 'Solicitud inválida', 'La solicitud no es válida.');
        return;
      }
      if (isBackendAuthPath(request.url)) {
        // The browser logs in only through POST /bff/session: forwarding the backend login would hand it the
        // JWT and skip the login rate limit.
        sendProblem(request, reply, 404, 'NOT_FOUND', 'No encontrado', 'El recurso solicitado no existe.');
        return;
      }
      mutationLimit.call(app, request, reply).then(() => done(), done);
    },
    replyOptions: {
      // Per-request upstream timeout (overrides undici headersTimeout/bodyTimeout). On expiry
      // reply-from raises a 504 error that the errors plugin maps to UPSTREAM_TIMEOUT (T6).
      timeout: config.apiTimeoutMs,
      // The API rejected the token (expired or revoked): drop the session so the cookie expires,
      // and pass the 401 through to the browser.
      onResponse: (request, reply, res) => {
        if (res.statusCode === 401 && request.session.get('accessToken') !== undefined) {
          request.session.delete();
        }
        reply.send(res.stream);
      },
      rewriteRequestHeaders: (request, headers) => {
        const { cookie: _cookie, authorization: _authorization, ...rest } = headers;
        const out: Record<string, string | string[] | undefined> = {
          ...rest,
          [CORRELATION_HEADER]: request.correlationId,
        };
        const session = request.session;
        const token = session.get('accessToken');
        const expiresAt = session.get('expiresAt');
        if (token !== undefined && expiresAt !== undefined && expiresAt <= Date.now()) {
          session.delete();
        } else if (token !== undefined) {
          out.authorization = `Bearer ${token}`;
        }
        return out;
      },
    },
  });
});
