import httpProxy from '@fastify/http-proxy';
import fp from 'fastify-plugin';
import type { Config } from '../config/env.js';
import { CORRELATION_HEADER } from './correlation.js';

/**
 * /api/* -> backend. The JWT lives only in the encrypted session cookie: it is attached here as
 * Authorization and never copied to a response. The session cookie itself is not forwarded.
 */
export default fp<{ config: Config }>(async (app, { config }) => {
  await app.register(httpProxy, {
    upstream: config.apiBaseUrl,
    prefix: '/api',
    rewritePrefix: '/api',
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
