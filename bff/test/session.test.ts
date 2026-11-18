import type { FastifyInstance } from 'fastify';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { BankingApiClient, LoginResult } from '../src/clients/bankingApi.js';
import { loadConfig } from '../src/config/env.js';
import { buildApp } from '../src/app.js';

const TOKEN = 'eyJ.super-secret.jwt';
const JSON_HEADERS = { 'content-type': 'application/json' };

function fakeClient(result: LoginResult): BankingApiClient & { calls: number } {
  const client = {
    calls: 0,
    async login() {
      client.calls += 1;
      return result;
    },
  };
  return client;
}

async function appWith(result: LoginResult) {
  const client = fakeClient(result);
  const app = await buildApp(
    loadConfig({
      BFF_PORT: '3000',
      API_BASE_URL: 'http://127.0.0.1:1',
      BFF_SESSION_KEY: 'd'.repeat(64),
      BFF_COOKIE_SECURE: 'false',
    }),
    { logger: false, bankingApi: client },
  );
  return { app, client };
}

const ok: LoginResult = { kind: 'ok', token: TOKEN, expiresIn: 900, username: 'cliente1', role: 'CLIENTE' };

describe('POST /bff/session', () => {
  let app: FastifyInstance;
  afterEach(async () => {
    await app.close();
  });

  it('logs in: 200, secure cookie, no token anywhere', async () => {
    ({ app } = await appWith(ok));
    const res = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: JSON_HEADERS,
      payload: { username: 'cliente1', password: 'x' },
    });
    expect(res.statusCode).toBe(200);
    const body = res.json<{ username: string; role: string; expiresAt: string }>();
    expect(body.username).toBe('cliente1');
    expect(body.role).toBe('CLIENTE');
    expect(Number.isNaN(Date.parse(body.expiresAt))).toBe(false);
    const cookie = String(res.headers['set-cookie']);
    expect(cookie).toContain('HttpOnly');
    expect(cookie).toContain('SameSite=Strict');
    expect(cookie).toMatch(/Max-Age=900/i);
    expect(res.body).not.toContain(TOKEN);
    expect(JSON.stringify(res.headers)).not.toContain(TOKEN);
  });

  it('returns 401 INVALID_CREDENTIALS and creates no session', async () => {
    ({ app } = await appWith({ kind: 'invalid-credentials' }));
    const res = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: JSON_HEADERS,
      payload: { username: 'cliente1', password: 'bad' },
    });
    expect(res.statusCode).toBe(401);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.json<{ code: string; detail: string }>()).toMatchObject({
      code: 'INVALID_CREDENTIALS',
      detail: 'Usuario o contraseña inválidos.',
    });
    expect(res.headers['set-cookie']).toBeUndefined();
  });

  it('returns 503 UPSTREAM_UNAVAILABLE when the API is down', async () => {
    ({ app } = await appWith({ kind: 'unavailable', reason: 'timeout' }));
    const res = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: JSON_HEADERS,
      payload: { username: 'cliente1', password: 'x' },
    });
    expect(res.statusCode).toBe(503);
    expect(res.json<{ code: string }>().code).toBe('UPSTREAM_UNAVAILABLE');
    expect(res.headers['set-cookie']).toBeUndefined();
  });

  it.each([
    ['missing password', { username: 'cliente1' }],
    ['empty username', { username: '', password: 'x' }],
    ['username too long', { username: 'a'.repeat(51), password: 'x' }],
    ['password too long', { username: 'a', password: 'p'.repeat(129) }],
  ])('returns 400 INVALID_REQUEST for %s without calling the client', async (_name, payload) => {
    let client: { calls: number };
    ({ app, client } = await appWith(ok));
    const res = await app.inject({ method: 'POST', url: '/bff/session', headers: JSON_HEADERS, payload });
    expect(res.statusCode).toBe(400);
    expect(res.json<{ code: string }>().code).toBe('INVALID_REQUEST');
    expect(client.calls).toBe(0);
  });

  it('returns 415 for a form post without calling the client', async () => {
    let client: { calls: number };
    ({ app, client } = await appWith(ok));
    const res = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      payload: 'username=cliente1&password=x',
    });
    expect(res.statusCode).toBe(415);
    expect(client.calls).toBe(0);
  });
});

function cookieOf(res: { headers: Record<string, unknown> }): string {
  const raw = res.headers['set-cookie'];
  return (Array.isArray(raw) ? String(raw[0]) : String(raw)).split(';')[0] ?? '';
}

async function loginCookie(app: FastifyInstance): Promise<string> {
  const res = await app.inject({
    method: 'POST',
    url: '/bff/session',
    headers: JSON_HEADERS,
    payload: { username: 'cliente1', password: 'x' },
  });
  return cookieOf(res);
}

const EXPIRED_COOKIE = /Max-Age=0|Expires=Thu, 01 Jan 1970/i;

describe('GET /bff/session', () => {
  let app: FastifyInstance;
  afterEach(async () => {
    vi.useRealTimers();
    await app.close();
  });

  it('returns the current session without the token', async () => {
    ({ app } = await appWith(ok));
    const cookie = await loginCookie(app);
    const res = await app.inject({ method: 'GET', url: '/bff/session', headers: { cookie } });
    expect(res.statusCode).toBe(200);
    expect(res.json()).toMatchObject({ username: 'cliente1', role: 'CLIENTE' });
    expect(res.body).not.toContain(TOKEN);
  });

  it('returns 401 NO_SESSION without a cookie', async () => {
    ({ app } = await appWith(ok));
    const res = await app.inject({ method: 'GET', url: '/bff/session' });
    expect(res.statusCode).toBe(401);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.json<{ code: string }>().code).toBe('NO_SESSION');
  });

  it('returns 401 NO_SESSION and clears the cookie when the session expired', async () => {
    ({ app } = await appWith(ok));
    const cookie = await loginCookie(app);
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(Date.now() + 901_000);
    const res = await app.inject({ method: 'GET', url: '/bff/session', headers: { cookie } });
    expect(res.statusCode).toBe(401);
    expect(res.json<{ code: string }>().code).toBe('NO_SESSION');
    expect(String(res.headers['set-cookie'])).toMatch(EXPIRED_COOKIE);
  });
});

describe('DELETE /bff/session', () => {
  let app: FastifyInstance;
  afterEach(async () => {
    await app.close();
  });

  it('returns 204 and expires the cookie', async () => {
    ({ app } = await appWith(ok));
    const cookie = await loginCookie(app);
    const res = await app.inject({ method: 'DELETE', url: '/bff/session', headers: { cookie } });
    expect(res.statusCode).toBe(204);
    expect(String(res.headers['set-cookie'])).toMatch(EXPIRED_COOKIE);
  });

  it('returns 204 even without a session', async () => {
    ({ app } = await appWith(ok));
    const res = await app.inject({ method: 'DELETE', url: '/bff/session' });
    expect(res.statusCode).toBe(204);
  });
});
