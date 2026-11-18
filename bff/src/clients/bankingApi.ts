import { z } from 'zod';
import { CORRELATION_HEADER } from '../plugins/correlation.js';
import type { components } from './generated/banking-api.js';

type LoginResponse = components['schemas']['LoginResponse'];

// The upstream body is untrusted: it is parsed as `unknown` and validated against the contract shape (T1).
const loginResponseSchema = z.object({
  accessToken: z.string().min(1),
  tokenType: z.literal('Bearer'),
  expiresIn: z.number().int().positive(),
  username: z.string().min(1),
  role: z.enum(['CLIENTE', 'OPERADOR']),
}) satisfies z.ZodType<LoginResponse>;

export interface Credentials {
  readonly username: string;
  readonly password: string;
}

/** Expected outcomes are values, not exceptions (T2, T5). */
export type LoginResult =
  | {
      readonly kind: 'ok';
      readonly token: string;
      readonly expiresIn: number;
      readonly username: string;
      readonly role: LoginResponse['role'];
    }
  | { readonly kind: 'invalid-credentials' }
  | { readonly kind: 'unavailable'; readonly reason: string };

export interface BankingApiClient {
  login(credentials: Credentials, correlationId: string): Promise<LoginResult>;
}

export function createBankingApiClient(options: {
  readonly baseUrl: string;
  readonly timeoutMs?: number;
}): BankingApiClient {
  const { baseUrl, timeoutMs = 5000 } = options;

  return {
    async login(credentials, correlationId) {
      let response: Response;
      try {
        response = await fetch(new URL('/api/v1/auth/login', baseUrl), {
          method: 'POST',
          headers: { 'content-type': 'application/json', [CORRELATION_HEADER]: correlationId },
          body: JSON.stringify(credentials),
          signal: AbortSignal.timeout(timeoutMs),
        });
      } catch (err) {
        const timedOut = err instanceof Error && err.name === 'TimeoutError';
        return { kind: 'unavailable', reason: timedOut ? 'timeout' : 'network error' };
      }

      if (response.status === 401) return { kind: 'invalid-credentials' };
      if (!response.ok) return { kind: 'unavailable', reason: `upstream status ${response.status}` };

      let body: unknown;
      try {
        body = await response.json();
      } catch {
        return { kind: 'unavailable', reason: 'invalid response body' };
      }
      const parsed = loginResponseSchema.safeParse(body);
      if (!parsed.success) return { kind: 'unavailable', reason: 'unexpected response shape' };
      const { accessToken, expiresIn, username, role } = parsed.data;
      return { kind: 'ok', token: accessToken, expiresIn, username, role };
    },
  };
}
