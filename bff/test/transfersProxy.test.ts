import Fastify, { type FastifyInstance } from 'fastify';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config/env.js';

const TOKEN = 'eyJ.transfers.jwt';
const KEY = '3f2b8c1e-5a4d-4e7b-9c10-0a1b2c3d4e5f';
const REQUEST_BODY = '{"sourceAccountId":"a1","destinationAccountNumber":"12345678","amount":"1500000.00","description":"Alquiler"}';
const CREATED_BODY =
  '{"id":"t1","status":"COMPLETADA","amount":"1500000","currency":"PYG","sourceMaskedNumber":"****1234","destinationMaskedNumber":"****5678"}';
const INSUFFICIENT_BODY =
  '{"type":"about:blank","title":"Unprocessable","status":422,"code":"INSUFFICIENT_FUNDS","detail":"Saldo insuficiente","transferId":"t2"}';

const ALREADY_REVERSED_BODY =
  '{"type":"about:blank","title":"Conflict","status":409,"code":"TRANSFER_ALREADY_REVERSED","detail":"La transferencia ya estaba reversada."}';
const PAGE_BODY = '{"items":[],"page":2,"size":10,"totalItems":20,"totalPages":2}';

const NOTIFICATIONS_BODY =
  '[{"id":"n1","message":"Recibiste PYG 1.500.000 de ****1234.","createdAt":"2026-11-18T12:00:00Z"}]';

const CLAIM_BODY = '{"categoria":"FRAUDE","prioridad":"ALTA","resumen":"No reconoce un débito de su tarjeta."}';

type Seen = { authorization?: string; cookie?: string; correlationId?: string; idempotencyKey?: string; body?: string };

describe('transfers through the API proxy', () => {
  let upstream: FastifyInstance;
  let app: FastifyInstance;
  let seen: Seen[];

  beforeEach(async () => {
    seen = [];
    upstream = Fastify();
    // Keep the body as the raw string so we can compare it byte-for-byte.
    upstream.addContentTypeParser('application/json', { parseAs: 'string' }, (_req, body, done) => done(null, body));
    const record = (headers: Record<string, string | string[] | undefined>, body: unknown): void => {
      seen.push({
        authorization: headers['authorization'] as string | undefined,
        cookie: headers['cookie'] as string | undefined,
        correlationId: headers['x-correlation-id'] as string | undefined,
        idempotencyKey: headers['idempotency-key'] as string | undefined,
        body: typeof body === 'string' ? body : undefined,
      });
    };
    upstream.post('/api/v1/transfers', async (request, reply) => {
      record(request.headers, request.body);
      if (request.headers['idempotency-key'] === 'insufficient') {
        return reply.code(422).type('application/problem+json').send(INSUFFICIENT_BODY);
      }
      if (request.headers['idempotency-key'] === 'slow') {
        await new Promise((resolve) => setTimeout(resolve, 1200));
      }
      return reply.code(201).type('application/json').send(CREATED_BODY);
    });
    upstream.post('/api/v1/operations/transfers/t1/reversal', async (request, reply) => {
      record(request.headers, request.body);
      return reply.code(409).type('application/problem+json').send(ALREADY_REVERSED_BODY);
    });
    upstream.get('/api/v1/transfers', async (request, reply) => {
      record(request.headers, request.url);
      return reply.code(200).type('application/json').send(PAGE_BODY);
    });
    upstream.get('/api/v1/notifications', async (request, reply) => {
      record(request.headers, request.url);
      return reply.code(200).type('application/json').send(NOTIFICATIONS_BODY);
    });
    upstream.post('/api/v1/claims/classify', async (request, reply) => {
      record(request.headers, request.body);
      return reply.code(200).header('X-Classifier-Source', 'SIMULATED').type('application/json').send(CLAIM_BODY);
    });
    await upstream.listen({ port: 0, host: '127.0.0.1' });
    const address = upstream.server.address();
    const port = typeof address === 'object' && address !== null ? address.port : 0;

    app = await buildApp(
      loadConfig({
        BFF_PORT: '3000',
        API_BASE_URL: `http://127.0.0.1:${port}`,
        BFF_SESSION_KEY: 'd'.repeat(64),
        BFF_COOKIE_SECURE: 'false',
        API_TIMEOUT_MS: '100',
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

  const post = (cookie: string, key: string) =>
    app.inject({
      method: 'POST',
      url: '/api/v1/transfers',
      headers: { cookie, 'content-type': 'application/json', 'idempotency-key': key, 'x-correlation-id': 'cid-tr-1' },
      payload: REQUEST_BODY,
    });

  it('forwards Idempotency-Key, bearer, correlation id and body unchanged; 201 comes back byte-for-byte', async () => {
    const cookie = await login();
    const res = await post(cookie, KEY);
    expect(res.statusCode).toBe(201);
    expect(res.body).toBe(CREATED_BODY);
    expect(seen).toHaveLength(1);
    expect(seen[0]?.idempotencyKey).toBe(KEY);
    expect(seen[0]?.authorization).toBe(`Bearer ${TOKEN}`);
    expect(seen[0]?.cookie).toBeUndefined();
    expect(seen[0]?.correlationId).toBe('cid-tr-1');
    expect(seen[0]?.body).toBe(REQUEST_BODY);
  });

  it('passes a 422 problem+json through unchanged and keeps the session', async () => {
    const cookie = await login();
    const res = await post(cookie, 'insufficient');
    expect(res.statusCode).toBe(422);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body).toBe(INSUFFICIENT_BODY);
    expect(res.json<{ code: string; transferId: string }>()).toMatchObject({ code: 'INSUFFICIENT_FUNDS', transferId: 't2' });
    expect(res.headers['set-cookie']).toBeUndefined();
  });

  it('answers 504 UPSTREAM_TIMEOUT when the backend is slower than API_TIMEOUT_MS, and keeps the session', async () => {
    const cookie = await login();
    const res = await post(cookie, 'slow');
    expect(res.statusCode).toBe(504);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.json<{ code: string; detail: string; correlationId: string }>()).toMatchObject({
      code: 'UPSTREAM_TIMEOUT',
      detail: 'La operación tardó demasiado en responder.',
      correlationId: 'cid-tr-1',
    });
    expect(res.headers['set-cookie']).toBeUndefined();
    // The session still works afterwards.
    const again = await post(cookie, KEY);
    expect(again.statusCode).toBe(201);
  });

  it('keeps mapping a refused connection to 502 UPSTREAM_UNAVAILABLE', async () => {
    const down = await buildApp(
      loadConfig({ BFF_PORT: '3000', API_BASE_URL: 'http://127.0.0.1:1', BFF_SESSION_KEY: 'd'.repeat(64), BFF_COOKIE_SECURE: 'false' }),
      { logger: false },
    );
    // A real socket (not inject): inject rethrows the raw network error of a streamed body.
    await down.listen({ port: 0, host: '127.0.0.1' });
    const address = down.server.address();
    const port = typeof address === 'object' && address !== null ? address.port : 0;
    const response = await fetch(`http://127.0.0.1:${port}/api/v1/transfers`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'idempotency-key': KEY },
      body: REQUEST_BODY,
    });
    const res = { statusCode: response.status, json: <T>() => response.json() as Promise<T> };
    await down.close();
    expect(res.statusCode).toBe(502);
    expect((await res.json<{ code: string }>()).code).toBe('UPSTREAM_UNAVAILABLE');
  });

  it('passes a reversal body through and returns its 409 problem+json untouched', async () => {
    const cookie = await login();
    const body = '{"reason":"Error del cliente"}';
    const res = await app.inject({
      method: 'POST',
      url: '/api/v1/operations/transfers/t1/reversal',
      headers: { cookie, 'content-type': 'application/json' },
      payload: body,
    });
    expect(res.statusCode).toBe(409);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body).toBe(ALREADY_REVERSED_BODY);
    expect(res.headers['set-cookie']).toBeUndefined();
    expect(seen[0]?.body).toBe(body);
    expect(seen[0]?.authorization).toBe(`Bearer ${TOKEN}`);
  });

  it('forwards the transfers list query string as is', async () => {
    const cookie = await login();
    const res = await app.inject({ method: 'GET', url: '/api/v1/transfers?page=2&size=10', headers: { cookie } });
    expect(res.statusCode).toBe(200);
    expect(res.body).toBe(PAGE_BODY);
    expect(seen[0]?.body).toBe('/api/v1/transfers?page=2&size=10');
  });

  it('forwards the notifications query and bearer and returns the JSON array byte-for-byte', async () => {
    const cookie = await login();
    const res = await app.inject({ method: 'GET', url: '/api/v1/notifications?size=20', headers: { cookie } });
    expect(res.statusCode).toBe(200);
    expect(res.body).toBe(NOTIFICATIONS_BODY);
    expect(seen[0]?.body).toBe('/api/v1/notifications?size=20');
    expect(seen[0]?.authorization).toBe(`Bearer ${TOKEN}`);
    expect(seen[0]?.cookie).toBeUndefined();
  });

  it('passes a claim through and keeps the X-Classifier-Source header', async () => {
    const cookie = await login();
    const body = '{"text":"No reconozco un débito de mi tarjeta [TARJETA]"}';
    const res = await app.inject({
      method: 'POST',
      url: '/api/v1/claims/classify',
      headers: { cookie, 'content-type': 'application/json' },
      payload: body,
    });
    expect(res.statusCode).toBe(200);
    expect(res.body).toBe(CLAIM_BODY);
    expect(res.headers['x-classifier-source']).toBe('SIMULATED');
    expect(seen[0]?.body).toBe(body);
  });
});
