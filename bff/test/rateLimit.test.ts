import Fastify, { type FastifyInstance } from 'fastify';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import type { BankingApiClient } from '../src/clients/bankingApi.js';
import { loadConfig } from '../src/config/env.js';

const JSON_HEADERS = { 'content-type': 'application/json' };

function env(upstream: string) {
  return {
    BFF_PORT: '3000',
    API_BASE_URL: upstream,
    BFF_SESSION_KEY: 'f'.repeat(64),
    BFF_COOKIE_SECURE: 'false',
  };
}

describe('login rate limit (POST /bff/session)', () => {
  let app: FastifyInstance;
  let calls: number;
  beforeEach(async () => {
    calls = 0;
    const bankingApi: BankingApiClient = {
      async login() {
        calls += 1;
        return { kind: 'invalid-credentials' };
      },
    };
    app = await buildApp(loadConfig(env('http://127.0.0.1:1')), { logger: false, bankingApi });
  });
  afterEach(async () => {
    await app.close();
  });

  const login = (remoteAddress: string, headers: Record<string, string> = {}) =>
    app.inject({
      method: 'POST',
      url: '/bff/session',
      remoteAddress,
      headers: { ...JSON_HEADERS, ...headers },
      payload: { username: 'cliente1', password: 'x' },
    });

  it('lets 10 through and answers 429 problem+json from the 11th, without calling the API', async () => {
    for (let i = 0; i < 10; i++) {
      expect((await login('10.0.0.1')).statusCode).toBe(401);
    }
    expect(calls).toBe(10);
    const res = await login('10.0.0.1', { 'x-correlation-id': 'cid-429' });
    expect(res.statusCode).toBe(429);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(Number(res.headers['retry-after'])).toBeGreaterThan(0);
    const body = res.json<{ code: string; correlationId: string; detail: string; status: number }>();
    expect(body.code).toBe('RATE_LIMITED');
    expect(body.status).toBe(429);
    expect(body.correlationId).toBe('cid-429');
    expect(body.detail).toContain('Demasiados intentos');
    expect(calls).toBe(10);
  });

  it('ignores X-Forwarded-For: a forged address does not reset the limit', async () => {
    for (let i = 0; i < 10; i++) await login('10.0.0.1');
    const res = await login('10.0.0.1', { 'x-forwarded-for': '203.0.113.9' });
    expect(res.statusCode).toBe(429);
  });

  it('counts each connection address separately', async () => {
    for (let i = 0; i < 10; i++) await login('10.0.0.1');
    expect((await login('10.0.0.1')).statusCode).toBe(429);
    expect((await login('10.0.0.2')).statusCode).toBe(401);
  });
});

describe('mutation rate limit (/api proxy)', () => {
  let upstream: FastifyInstance;
  let app: FastifyInstance;
  let reached: number;

  beforeEach(async () => {
    reached = 0;
    upstream = Fastify();
    upstream.post('/api/v1/transfers', async () => {
      reached += 1;
      return { ok: true };
    });
    upstream.get('/api/v1/accounts', async () => ({ ok: true }));
    await upstream.listen({ port: 0, host: '127.0.0.1' });
    const address = upstream.server.address();
    const port = typeof address === 'object' && address !== null ? address.port : 0;
    app = await buildApp(loadConfig(env(`http://127.0.0.1:${port}`)), { logger: false });
    app.post<{ Body: { username: string } }>('/test/session', async (request) => {
      request.session.set('accessToken', 'tok');
      request.session.set('username', request.body.username);
      request.session.set('role', 'CLIENTE');
      request.session.set('expiresAt', Date.now() + 60_000);
      return { ok: true };
    });
  });
  afterEach(async () => {
    await app.close();
    await upstream.close();
  });

  async function cookieFor(username: string): Promise<string> {
    const res = await app.inject({ method: 'POST', url: '/test/session', headers: JSON_HEADERS, payload: { username } });
    return (String(res.headers['set-cookie']).split(';')[0]) ?? '';
  }

  const post = (cookie: string) =>
    app.inject({ method: 'POST', url: '/api/v1/transfers', headers: { ...JSON_HEADERS, cookie }, payload: {} });

  it('lets 60 POST through and answers 429 from the 61st, without reaching the upstream', async () => {
    const cookie = await cookieFor('cliente1');
    for (let i = 0; i < 60; i++) {
      expect((await post(cookie)).statusCode).toBe(200);
    }
    const res = await post(cookie);
    expect(res.statusCode).toBe(429);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(Number(res.headers['retry-after'])).toBeGreaterThan(0);
    const body = res.json<{ code: string; correlationId: string }>();
    expect(body.code).toBe('RATE_LIMITED');
    expect(body.correlationId).toBeTruthy();
    expect(reached).toBe(60);
  });

  it('does not count GET requests, even after the mutation limit is exceeded', async () => {
    const cookie = await cookieFor('cliente1');
    for (let i = 0; i < 61; i++) await post(cookie);
    const res = await app.inject({ method: 'GET', url: '/api/v1/accounts', headers: { cookie } });
    expect(res.statusCode).toBe(200);
    for (let i = 0; i < 70; i++) {
      expect((await app.inject({ method: 'GET', url: '/api/v1/accounts', headers: { cookie } })).statusCode).toBe(200);
    }
  });

  it('does not affect another user', async () => {
    const one = await cookieFor('cliente1');
    const two = await cookieFor('cliente2');
    for (let i = 0; i < 61; i++) await post(one);
    expect((await post(one)).statusCode).toBe(429);
    expect((await post(two)).statusCode).toBe(200);
  });
});

describe('backend auth routes are not proxied', () => {
  let upstream: FastifyInstance;
  let app: FastifyInstance;
  let received: string[];

  beforeEach(async () => {
    received = [];
    upstream = Fastify();
    upstream.addHook('onRequest', async (request) => {
      received.push(`${request.method} ${request.url}`);
    });
    upstream.post('/api/v1/auth/login', async () => ({ accessToken: 'secret-jwt' }));
    upstream.get('/api/v1/accounts', async () => ({ ok: true }));
    upstream.post('/api/v1/transfers', async () => ({ ok: true }));
    await upstream.listen({ port: 0, host: '127.0.0.1' });
    const address = upstream.server.address();
    const port = typeof address === 'object' && address !== null ? address.port : 0;
    app = await buildApp(loadConfig(env(`http://127.0.0.1:${port}`)), { logger: false });
  });
  afterEach(async () => {
    await app.close();
    await upstream.close();
  });

  it.each(['/api/v1/auth/login', '/api/v1/AUTH/login', '/api/v1/%61uth/login', '/api/v1/auth'])(
    'POST %s answers 404 NOT_FOUND without reaching the upstream',
    async (url) => {
      const res = await app.inject({ method: 'POST', url, headers: JSON_HEADERS, payload: { username: 'a', password: 'b' } });
      expect(res.statusCode).toBe(404);
      expect(res.headers['content-type']).toContain('application/problem+json');
      expect(res.json<{ code: string }>().code).toBe('NOT_FOUND');
      expect(res.body).not.toContain('secret-jwt');
      expect(received).toEqual([]);
    },
  );

  it.each([
    '/api//v1/auth/login',
    '/api/v1//auth/login',
    '/api/v1/auth;x/login',
    '/api/v1/auth%2flogin',
    '/api/v1/auth%5clogin',
  ])('POST %s is rejected with 400 INVALID_REQUEST without reaching the upstream', async (url) => {
    const res = await app.inject({ method: 'POST', url, headers: JSON_HEADERS, payload: { username: 'a', password: 'b' } });
    expect(res.statusCode).toBe(400);
    expect(res.json<{ code: string }>().code).toBe('INVALID_REQUEST');
    expect(res.body).not.toContain('secret-jwt');
    expect(received).toEqual([]);
  });

  // light-my-request resolves dot segments before routing, so these arrive as /api/v1/auth/login (404).
  it.each(['/api/v1/x/../auth/login', '/api/v1/x/%2e%2e/auth/login'])('POST %s never reaches the upstream', async (url) => {
    const res = await app.inject({ method: 'POST', url, headers: JSON_HEADERS, payload: { username: 'a', password: 'b' } });
    expect([400, 404]).toContain(res.statusCode);
    expect(res.body).not.toContain('secret-jwt');
    expect(received).toEqual([]);
  });

  it('still forwards other /api/v1 routes', async () => {
    expect((await app.inject({ method: 'GET', url: '/api/v1/accounts' })).statusCode).toBe(200);
    const post = await app.inject({ method: 'POST', url: '/api/v1/transfers', headers: JSON_HEADERS, payload: {} });
    expect(post.statusCode).toBe(200);
    expect(received).toEqual(['GET /api/v1/accounts', 'POST /api/v1/transfers']);
  });
});
