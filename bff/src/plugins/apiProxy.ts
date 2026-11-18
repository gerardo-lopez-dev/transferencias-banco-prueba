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
