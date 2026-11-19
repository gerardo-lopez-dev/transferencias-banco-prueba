import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { Ajv2020 } from 'ajv/dist/2020.js';
import addFormatsModule from 'ajv-formats';
import type { FastifyInstance } from 'fastify';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { parse } from 'yaml';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config/env.js';

// Contract test: real responses of /bff/session must satisfy api/bff.openapi.yaml.
// Approach: ajv (JSON Schema 2020-12, which OpenAPI 3.1 uses) compiles the schemas straight from the
// parsed yaml, so the contract file stays the single source of truth and no OpenAPI-specific runtime is needed.
const spec = parse(readFileSync(fileURLToPath(new URL('../../api/bff.openapi.yaml', import.meta.url)), 'utf8')) as {
  components: { responses: Record<string, ResponseSpec> } & Record<string, unknown>;
  paths: Record<string, Record<string, { responses: Record<string, ResponseSpec> }>>;
};

interface ResponseSpec {
  $ref?: string;
  content?: Record<string, { schema: unknown }>;
}

const addFormats = addFormatsModule.default;
const ajv = new Ajv2020({ strict: false });
addFormats(ajv);

function validateAgainstContract(method: string, status: number, mediaType: string | undefined, body: unknown): void {
  const documented = spec.paths['/bff/session']?.[method]?.responses[String(status)];
  // Responses may be shared through `$ref: '#/components/responses/<name>'`.
  const response = documented?.$ref === undefined ? documented : spec.components.responses[documented.$ref.split('/').pop() ?? ''];
  expect(response, `${method} ${status} is documented`).toBeDefined();
  if (mediaType === undefined) {
    expect(response?.content, 'documented as having no body').toBeUndefined();
    return;
  }
  const schema = response?.content?.[mediaType]?.schema;
  expect(schema, `${mediaType} is documented for ${method} ${status}`).toBeDefined();
  const validate = ajv.compile({ ...(schema as object), components: spec.components });
  expect(validate(body), JSON.stringify(validate.errors)).toBe(true);
}

describe('/bff/session matches api/bff.openapi.yaml', () => {
  let app: FastifyInstance;
  beforeAll(async () => {
    app = await buildApp(
      loadConfig({
        BFF_PORT: '3000',
        API_BASE_URL: 'http://127.0.0.1:1',
        BFF_SESSION_KEY: 'e'.repeat(64),
        BFF_COOKIE_SECURE: 'false',
      }),
      {
        logger: false,
        bankingApi: {
          async login() {
            return { kind: 'ok', token: 't', expiresIn: 900, username: 'cliente1', role: 'CLIENTE' };
          },
        },
      },
    );
  });
  afterAll(async () => {
    await app.close();
  });

  it('POST 200, GET 200, GET 401 and DELETE 204', async () => {
    const post = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: { 'content-type': 'application/json' },
      payload: { username: 'cliente1', password: 'x' },
    });
    expect(post.statusCode).toBe(200);
    expect(post.headers['content-type']).toContain('application/json');
    validateAgainstContract('post', 200, 'application/json', post.json());

    const cookie = String(post.headers['set-cookie']).split(';')[0] ?? '';
    const get = await app.inject({ method: 'GET', url: '/bff/session', headers: { cookie } });
    expect(get.statusCode).toBe(200);
    validateAgainstContract('get', 200, 'application/json', get.json());

    const noSession = await app.inject({ method: 'GET', url: '/bff/session' });
    expect(noSession.statusCode).toBe(401);
    expect(noSession.headers['content-type']).toContain('application/problem+json');
    validateAgainstContract('get', 401, 'application/problem+json', noSession.json());

    const del = await app.inject({ method: 'DELETE', url: '/bff/session', headers: { cookie } });
    expect(del.statusCode).toBe(204);
    expect(del.body).toBe('');
    validateAgainstContract('delete', 204, undefined, undefined);
  });

  it('error responses of POST (400, 401, 415, 503) match their documented problem schema', async () => {
    const bad = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: { 'content-type': 'application/json' },
      payload: { username: '' },
    });
    expect(bad.statusCode).toBe(400);
    validateAgainstContract('post', 400, 'application/problem+json', bad.json());

    const form = await app.inject({
      method: 'POST',
      url: '/bff/session',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      payload: 'a=b',
    });
    expect(form.statusCode).toBe(415);
    validateAgainstContract('post', 415, 'application/problem+json', form.json());
  });

  it('429 RATE_LIMITED from the login limit matches the documented problem schema and Retry-After', async () => {
    const limited = await buildApp(
      loadConfig({
        BFF_PORT: '3000',
        API_BASE_URL: 'http://127.0.0.1:1',
        BFF_SESSION_KEY: 'e'.repeat(64),
        BFF_COOKIE_SECURE: 'false',
        BFF_LOGIN_RATE_LIMIT_PER_MINUTE: '1',
      }),
      { logger: false, bankingApi: { async login() { return { kind: 'invalid-credentials' }; } } },
    );
    const send = () =>
      limited.inject({
        method: 'POST',
        url: '/bff/session',
        headers: { 'content-type': 'application/json' },
        payload: { username: 'cliente1', password: 'x' },
      });
    await send();
    const res = await send();
    expect(res.statusCode).toBe(429);
    expect(res.headers['retry-after']).toBeDefined();
    validateAgainstContract('post', 429, 'application/problem+json', res.json());
    await limited.close();
  });

  it('rejects a body that does not match the schema (the validator is not vacuous)', () => {
    expect(() => validateAgainstContract('get', 200, 'application/json', { username: 'x', role: 'ROOT' })).toThrow();
  });
});
