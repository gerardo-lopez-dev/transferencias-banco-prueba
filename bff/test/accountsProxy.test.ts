import Fastify, { type FastifyInstance } from 'fastify';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config/env.js';

const TOKEN = 'eyJ.accounts.jwt';
// Raw JSON as the backend writes it: amounts are strings and must reach the browser untouched.
const ACCOUNTS_BODY =
  '[{"id":"a1","maskedNumber":"****1234","currency":"PYG","balance":"15000000"},' +
  '{"id":"a2","maskedNumber":"****5678","currency":"USD","balance":"2500.00"}]';
const NOT_FOUND_BODY =
  '{"type":"about:blank","title":"Not Found","status":404,"code":"ACCOUNT_NOT_FOUND","detail":"Cuenta no encontrada"}';

const ENTRIES_BODY =
  '{"items":[{"id":"e1","occurredAt":"2026-11-18T13:00:00Z","type":"DEBIT","amount":"3500000",' +
  '"balanceAfter":"15000000","description":"Pago de alquiler","counterpartyMaskedNumber":null}],' +
  '"page":1,"size":10,"totalItems":35,"totalPages":4}';

type Seen = { authorization?: string; cookie?: string; correlationId?: string; url?: string };

describe('accounts through the API proxy', () => {
  let upstream: FastifyInstance;
  let app: FastifyInstance;
  let seen: Seen[];

  beforeEach(async () => {
    seen = [];
    upstream = Fastify();
    const record = (headers: Record<string, string | string[] | undefined>, url?: string): void => {
      seen.push({
        authorization: headers['authorization'] as string | undefined,
        cookie: headers['cookie'] as string | undefined,
        correlationId: headers['x-correlation-id'] as string | undefined,
        url,
      });
    };
    upstream.get('/api/v1/accounts/a1/entries', async (request, reply) => {
      record(request.headers, request.url);
      return reply.code(200).type('application/json').send(ENTRIES_BODY);
    });
    upstream.get('/api/v1/accounts', async (request, reply) => {
      record(request.headers);
      return reply.code(200).type('application/json').send(ACCOUNTS_BODY);
    });
    upstream.get('/api/v1/accounts/missing', async (request, reply) => {
      record(request.headers);
      return reply.code(404).type('application/problem+json').send(NOT_FOUND_BODY);
    });
    await upstream.listen({ port: 0, host: '127.0.0.1' });
    const address = upstream.server.address();
    const port = typeof address === 'object' && address !== null ? address.port : 0;

    app = await buildApp(
      loadConfig({
        BFF_PORT: '3000',
        API_BASE_URL: `http://127.0.0.1:${port}`,
        BFF_SESSION_KEY: 'c'.repeat(64),
        BFF_COOKIE_SECURE: 'false',
      }),
      { logger: false },
    );
    app.post('/test/session', async (request) => {
      request.session.set('accessToken', TOKEN);
      request.session.set('username', 'cliente1');
      request.session.set('role', 'CLIENTE');
      request.session.set('expiresAt', Date.now() + 60_000);
      return { ok: true };
    });
  });
  afterEach(async () => {
    await app.close();
    await upstream.close();
  });

  async function login(): Promise<string> {
    const res = await app.inject({
      method: 'POST',
      url: '/test/session',
      headers: { 'content-type': 'application/json' },
      payload: {},
    });
    const setCookie = res.headers['set-cookie'];
    const raw = Array.isArray(setCookie) ? setCookie[0] : setCookie;
    return (raw ?? '').split(';')[0] ?? '';
  }

  it('forwards the bearer token and correlation id, and returns the account list byte-for-byte', async () => {
    const cookie = await login();
    const res = await app.inject({
      method: 'GET',
      url: '/api/v1/accounts',
      headers: { cookie, 'x-correlation-id': 'cid-acc-1' },
    });
    expect(res.statusCode).toBe(200);
    expect(res.headers['content-type']).toContain('application/json');
    expect(res.body).toBe(ACCOUNTS_BODY);
    const balances = res.json<{ balance: unknown }[]>().map((a) => a.balance);
    expect(balances).toEqual(['15000000', '2500.00']);
    expect(seen).toHaveLength(1);
    expect(seen[0]?.authorization).toBe(`Bearer ${TOKEN}`);
    expect(seen[0]?.cookie).toBeUndefined();
    expect(seen[0]?.correlationId).toBe('cid-acc-1');
  });

  it('passes an upstream 404 problem+json through unchanged and keeps the session', async () => {
    const cookie = await login();
    const res = await app.inject({ method: 'GET', url: '/api/v1/accounts/missing', headers: { cookie } });
    expect(res.statusCode).toBe(404);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body).toBe(NOT_FOUND_BODY);
    expect(res.json<{ code: string }>().code).toBe('ACCOUNT_NOT_FOUND');
    // Only a 401 clears the session.
    expect(res.headers['set-cookie']).toBeUndefined();
  });

  it('forwards the entries query string as is and returns the page untouched', async () => {
    const cookie = await login();
    const url = '/api/v1/accounts/a1/entries?from=2026-11-01&to=2026-11-18&page=1&size=10';
    const res = await app.inject({ method: 'GET', url, headers: { cookie, 'x-correlation-id': 'cid-ent-1' } });
    expect(res.statusCode).toBe(200);
    expect(res.body).toBe(ENTRIES_BODY);
    expect(seen).toHaveLength(1);
    expect(seen[0]?.url).toBe(url);
    expect(seen[0]?.authorization).toBe(`Bearer ${TOKEN}`);
    expect(seen[0]?.correlationId).toBe('cid-ent-1');
  });

  it('sends no authorization for accounts without a session', async () => {
    await app.inject({ method: 'GET', url: '/api/v1/accounts' });
    expect(seen[0]?.authorization).toBeUndefined();
  });
});
