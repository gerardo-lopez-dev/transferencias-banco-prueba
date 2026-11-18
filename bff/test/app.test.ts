import type { FastifyInstance } from 'fastify';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config/env.js';

const config = loadConfig({
  BFF_PORT: '3000',
  API_BASE_URL: 'http://localhost:8080',
  BFF_SESSION_KEY: 'b'.repeat(64),
  BFF_COOKIE_SECURE: 'false',
});

describe('BFF cross-cutting plugins', () => {
  let app: FastifyInstance;
  beforeEach(async () => {
    app = await buildApp(config, { logger: false });
  });
  afterEach(async () => {
    await app.close();
  });

  it('GET /bff/health returns UP with a correlation header', async () => {
    const res = await app.inject({ method: 'GET', url: '/bff/health' });
    expect(res.statusCode).toBe(200);
    expect(res.json()).toEqual({ status: 'UP' });
    expect(res.headers['x-correlation-id']).toMatch(/^[0-9a-f-]{36}$/);
  });

  it('respects a valid inbound correlation id', async () => {
    const res = await app.inject({ method: 'GET', url: '/bff/health', headers: { 'x-correlation-id': 'abc-123' } });
    expect(res.headers['x-correlation-id']).toBe('abc-123');
  });

  it('replaces a malicious correlation id', async () => {
    const res = await app.inject({
      method: 'GET',
      url: '/bff/health',
      headers: { 'x-correlation-id': 'x"; <script>alert(1)</script>' },
    });
    expect(res.headers['x-correlation-id']).toMatch(/^[0-9a-f-]{36}$/);
  });

  it('replaces an over-long correlation id', async () => {
    const res = await app.inject({ method: 'GET', url: '/bff/health', headers: { 'x-correlation-id': 'a'.repeat(65) } });
    expect(res.headers['x-correlation-id']).not.toBe('a'.repeat(65));
  });

  it('sets helmet security headers', async () => {
    const res = await app.inject({ method: 'GET', url: '/bff/health' });
    expect(res.headers['content-security-policy']).toContain("default-src 'self'");
    expect(res.headers['x-content-type-options']).toBe('nosniff');
    expect(res.headers['strict-transport-security']).toBeDefined();
  });

  it('rejects a non-JSON POST with 415 problem+json', async () => {
    const res = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: { 'content-type': 'text/plain', 'x-correlation-id': 'cid-1' },
      payload: 'hi',
    });
    expect(res.statusCode).toBe(415);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.json()).toMatchObject({ code: 'UNSUPPORTED_MEDIA_TYPE', correlationId: 'cid-1', status: 415 });
  });

  it('rejects a form POST under /api and allows DELETE without body', async () => {
    const form = await app.inject({
      method: 'POST',
      url: '/api/v1/x',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      payload: 'a=1',
    });
    expect(form.statusCode).toBe(415);
    const del = await app.inject({ method: 'DELETE', url: '/bff/unknown' });
    expect(del.statusCode).toBe(404); // passed CSRF, no such route
    expect(del.headers['content-type']).toContain('application/problem+json');
  });
});
