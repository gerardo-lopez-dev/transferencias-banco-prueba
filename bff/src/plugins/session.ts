import secureSession from '@fastify/secure-session';
import fp from 'fastify-plugin';
import type { Config } from '../config/env.js';

export default fp<{ config: Config }>(async (app, { config }) => {
  await app.register(secureSession, {
    key: config.sessionKey,
    cookieName: 'banking_session',
    cookie: { path: '/', httpOnly: true, sameSite: 'strict', secure: config.cookieSecure },
  });
});

declare module '@fastify/secure-session' {
  interface SessionData {
    accessToken: string;
    username: string;
    role: 'CLIENTE' | 'OPERADOR';
    // Epoch milliseconds at which the access token expires.
    expiresAt: number;
  }
}
