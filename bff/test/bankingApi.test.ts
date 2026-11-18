import Fastify, { type FastifyInstance, type FastifyReply, type FastifyRequest } from 'fastify';
import { afterEach, describe, expect, it } from 'vitest';
import { createBankingApiClient } from '../src/clients/bankingApi.js';

const credentials = { username: 'cliente1', password: 'secret' };
const validBody = { accessToken: 'jwt', tokenType: 'Bearer', expiresIn: 900, username: 'cliente1', role: 'CLIENTE' };

describe('banking API client (login)', () => {
  let server: FastifyInstance;
  let seenCorrelation: string | undefined;

  async function start(handler: (request: FastifyRequest, reply: FastifyReply) => Promise<unknown>): Promise<string> {
    server = Fastify();
    server.post('/api/v1/auth/login', handler);
    await server.listen({ port: 0, host: '127.0.0.1' });
    const address = server.server.address();
    return `http://127.0.0.1:${typeof address === 'object' && address !== null ? address.port : 0}`;
  }

  afterEach(async () => {
    await server.close();
  });

  it('returns ok with the validated response and sends the correlation id', async () => {
    const baseUrl = await start(async (request) => {
      seenCorrelation = request.headers['x-correlation-id'] as string | undefined;
      return validBody;
    });
    const result = await createBankingApiClient({ baseUrl }).login(credentials, 'cid-1');
    expect(result).toEqual({ kind: 'ok', token: 'jwt', expiresIn: 900, username: 'cliente1', role: 'CLIENTE' });
    expect(seenCorrelation).toBe('cid-1');
  });

  it('maps 401 to invalid-credentials', async () => {
    const baseUrl = await start(async (_req, reply) => reply.code(401).send({ code: 'INVALID_CREDENTIALS' }));
    expect(await createBankingApiClient({ baseUrl }).login(credentials, 'c')).toEqual({ kind: 'invalid-credentials' });
  });

  it('maps 500 to unavailable', async () => {
    const baseUrl = await start(async (_req, reply) => reply.code(500).send({}));
    expect((await createBankingApiClient({ baseUrl }).login(credentials, 'c')).kind).toBe('unavailable');
  });

  it('maps a timeout to unavailable', async () => {
    const baseUrl = await start(async () => {
      await new Promise((r) => setTimeout(r, 500));
      return validBody;
    });
    const result = await createBankingApiClient({ baseUrl, timeoutMs: 50 }).login(credentials, 'c');
    expect(result).toEqual({ kind: 'unavailable', reason: 'timeout' });
  });

  it('maps invalid JSON to unavailable', async () => {
    const baseUrl = await start(async (_req, reply) => reply.type('application/json').send('not json{'));
    expect((await createBankingApiClient({ baseUrl }).login(credentials, 'c')).kind).toBe('unavailable');
  });

  it('maps a response with the wrong shape to unavailable', async () => {
    const baseUrl = await start(async () => ({ ...validBody, role: 'ROOT' }));
    expect((await createBankingApiClient({ baseUrl }).login(credentials, 'c')).kind).toBe('unavailable');
  });

  it('maps a network error to unavailable', async () => {
    server = Fastify();
    const result = await createBankingApiClient({ baseUrl: 'http://127.0.0.1:1' }).login(credentials, 'c');
    expect(result.kind).toBe('unavailable');
  });
});
