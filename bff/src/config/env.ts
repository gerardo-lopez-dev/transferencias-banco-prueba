import { z } from 'zod';

const envSchema = z.object({
  BFF_PORT: z.coerce.number().int().min(1).max(65535),
  API_BASE_URL: z.url(),
  // 32 bytes encoded as hex (secure-session key).
  BFF_SESSION_KEY: z.string().regex(/^[0-9a-fA-F]{64}$/),
  // No default on purpose: the cookie flag must be an explicit decision per environment.
  BFF_COOKIE_SECURE: z.enum(['true', 'false']),
  FRONTEND_DIST: z.string().min(1).optional(),
  // Upstream timeout. Default (10000) is applied in loadConfig only outside production (CONSTITUTION §V-ter).
  API_TIMEOUT_MS: z.coerce.number().int().positive(),
  // Rate limits per minute. Defaults (10 and 60) are applied in loadConfig only outside production.
  BFF_LOGIN_RATE_LIMIT_PER_MINUTE: z.coerce.number().int().positive(),
  BFF_API_RATE_LIMIT_PER_MINUTE: z.coerce.number().int().positive(),
});

const LOCAL_DEFAULT_API_TIMEOUT_MS = '10000';
const LOCAL_DEFAULT_LOGIN_RATE_LIMIT = '10';
const LOCAL_DEFAULT_API_RATE_LIMIT = '60';

export interface Config {
  port: number;
  apiBaseUrl: string;
  sessionKey: Buffer;
  cookieSecure: boolean;
  frontendDist: string | undefined;
  apiTimeoutMs: number;
  loginRateLimitPerMinute: number;
  apiRateLimitPerMinute: number;
}

export class ConfigError extends Error {
  constructor(readonly variables: string[]) {
    super(`Missing or invalid environment variables: ${variables.join(', ')}`);
    this.name = 'ConfigError';
  }
}

/** Pure: validates the given env and returns typed config, or throws ConfigError (names only, never values). */
export function loadConfig(env: Record<string, string | undefined>): Config {
  // Treat empty strings as missing (e.g. `FRONTEND_DIST=` in a .env file).
  const cleaned = Object.fromEntries(Object.entries(env).filter(([, v]) => v !== ''));
  // Defaults only outside production; in production a missing API_TIMEOUT_MS fails fast.
  if (cleaned['NODE_ENV'] !== 'production' && cleaned['API_TIMEOUT_MS'] === undefined) {
    cleaned['API_TIMEOUT_MS'] = LOCAL_DEFAULT_API_TIMEOUT_MS;
  }
  if (cleaned['NODE_ENV'] !== 'production') {
    cleaned['BFF_LOGIN_RATE_LIMIT_PER_MINUTE'] ??= LOCAL_DEFAULT_LOGIN_RATE_LIMIT;
    cleaned['BFF_API_RATE_LIMIT_PER_MINUTE'] ??= LOCAL_DEFAULT_API_RATE_LIMIT;
  }
  const result = envSchema.safeParse(cleaned);
  if (!result.success) {
    const names = new Set(result.error.issues.map((i) => String(i.path[0])));
    throw new ConfigError([...names].sort());
  }
  const e = result.data;
  return {
    port: e.BFF_PORT,
    apiBaseUrl: e.API_BASE_URL,
    sessionKey: Buffer.from(e.BFF_SESSION_KEY, 'hex'),
    cookieSecure: e.BFF_COOKIE_SECURE === 'true',
    frontendDist: e.FRONTEND_DIST,
    apiTimeoutMs: e.API_TIMEOUT_MS,
    loginRateLimitPerMinute: e.BFF_LOGIN_RATE_LIMIT_PER_MINUTE,
    apiRateLimitPerMinute: e.BFF_API_RATE_LIMIT_PER_MINUTE,
  };
}

/** Fail fast: prints the offending variable names and exits with code 1. */
export function loadConfigOrExit(env: Record<string, string | undefined> = process.env): Config {
  try {
    return loadConfig(env);
  } catch (err) {
    if (err instanceof ConfigError) {
      console.error(err.message);
      process.exit(1);
    }
    throw err;
  }
}
