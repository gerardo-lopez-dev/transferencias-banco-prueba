import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import Fastify, { type FastifyInstance } from 'fastify';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config/env.js';

const TOKEN = 'eyJ.super-secret.jwt';

async function startUpstream(): Promise<{ server: FastifyInstance; url: string }> {
  const server = Fastify();
  // Echoes the headers it received so tests can assert on them.
  server.get('/api/v1/echo', async (request) => ({ headers: request.headers }));
  server.get('/api/v1/rejected', async (_request, reply) => reply.code(401).send({ code: 'UNAUTHENTICATED' }));
  server.get('/api/v1/plain', async () => ({ ok: true }));
  await server.listen({ port: 0, host: '127.0.0.1' });
  const address = server.server.address();
  const port = typeof address === 'object' && address !== null ? address.port : 0;
  return { server, url: `http://127.0.0.1:${port}` };
}

function env(upstream: string, extra: Record<string, string> = {}) {
  return {
    BFF_PORT: '3000',
    API_BASE_URL: upstream,
    BFF_SESSION_KEY: 'c'.repeat(64),
    BFF_COOKIE_SECURE: 'false',
    ...extra,
  };
}

describe('API proxy', () => {
  let upstream: { server: FastifyInstance; url: string };
  let app: FastifyInstance;

  beforeEach(async () => {
    upstream = await startUpstream();
    app = await buildApp(loadConfig(env(upstream.url)), { logger: false });
    app.post<{ Body: { expiresAt: number } }>('/test/session', async (request) => {
      request.session.set('accessToken', TOKEN);
      request.session.set('username', 'cliente1');
      request.session.set('role', 'CLIENTE');
      request.session.set('expiresAt', request.body.expiresAt);
      return { ok: true };
    });
  });
  afterEach(async () => {
    await app.close();
    await upstream.server.close();
  });

  async function login(expiresAt: number): Promise<string> {
    const res = await app.inject({
      method: 'POST',
      url: '/test/session',
      headers: { 'content-type': 'application/json' },
      payload: { expiresAt },
    });
    const setCookie = res.headers['set-cookie'];
    const raw = Array.isArray(setCookie) ? setCookie[0] : setCookie;
    expect(raw).toContain('HttpOnly');
    expect(raw).toContain('SameSite=Strict');
    expect(raw).toContain('Path=/');
    return (raw ?? '').split(';')[0] ?? '';
  }

  type Echo = { headers: Record<string, string> };

  it('without a session sends no authorization but propagates the correlation id', async () => {
    const res = await app.inject({ method: 'GET', url: '/api/v1/echo', headers: { 'x-correlation-id': 'cid-9' } });
    expect(res.statusCode).toBe(200);
    const { headers } = res.json<Echo>();
    expect(headers['authorization']).toBeUndefined();
    expect(headers['x-correlation-id']).toBe('cid-9');
  });

  it('with a session injects the bearer token and drops the cookie', async () => {
    const cookie = await login(Date.now() + 60_000);
    const res = await app.inject({ method: 'GET', url: '/api/v1/echo', headers: { cookie } });
    const { headers } = res.json<Echo>();
    expect(headers['authorization']).toBe(`Bearer ${TOKEN}`);
    expect(headers['cookie']).toBeUndefined();
    expect(headers['x-correlation-id']).toBeDefined();
  });

  it('never returns the token to the client', async () => {
    const cookie = await login(Date.now() + 60_000);
    const res = await app.inject({ method: 'GET', url: '/api/v1/plain', headers: { cookie } });
    expect(JSON.stringify(res.headers)).not.toContain(TOKEN);
    expect(res.body).not.toContain(TOKEN);
  });

  it('does not send authorization for an expired session', async () => {
    const cookie = await login(Date.now() - 1_000);
    const res = await app.inject({ method: 'GET', url: '/api/v1/echo', headers: { cookie } });
    expect(res.json<Echo>().headers['authorization']).toBeUndefined();
  });

  it('ignores a client-supplied authorization header', async () => {
    const res = await app.inject({ method: 'GET', url: '/api/v1/echo', headers: { authorization: 'Bearer forged' } });
    expect(res.json<Echo>().headers['authorization']).toBeUndefined();
  });
  it('clears the session when the API answers 401 and passes the 401 through', async () => {
    const cookie = await login(Date.now() + 60_000);
    const res = await app.inject({ method: 'GET', url: '/api/v1/rejected', headers: { cookie } });
    expect(res.statusCode).toBe(401);
    const setCookie = String(res.headers['set-cookie']);
    expect(setCookie).toContain('banking_session=;');
    expect(setCookie).toMatch(/Max-Age=0|Expires=Thu, 01 Jan 1970/i);
  });

  it('does not touch cookies when a 401 arrives for a request without session', async () => {
    const res = await app.inject({ method: 'GET', url: '/api/v1/rejected' });
    expect(res.statusCode).toBe(401);
    expect(res.headers['set-cookie']).toBeUndefined();
  });
});

describe('SPA serving', () => {
  it('serves index.html as fallback for non-API GET routes only', async () => {
    const dist = mkdtempSync(join(tmpdir(), 'spa-'));
    writeFileSync(join(dist, 'index.html'), '<html>spa</html>');
    const app = await buildApp(loadConfig(env('http://127.0.0.1:9', { FRONTEND_DIST: dist })), { logger: false });
    const deep = await app.inject({ method: 'GET', url: '/cuentas/123' });
    expect(deep.statusCode).toBe(200);
    expect(deep.body).toContain('spa');
    const api = await app.inject({ method: 'GET', url: '/bff/nope' });
    expect(api.statusCode).toBe(404);
    expect(api.headers['content-type']).toContain('application/problem+json');
    await app.close();
  });
});
