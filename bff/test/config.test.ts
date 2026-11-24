import { describe, expect, it } from 'vitest';
import { ConfigError, loadConfig } from '../src/config/env.js';

const valid = {
  BFF_PORT: '3000',
  API_BASE_URL: 'http://localhost:8080',
  BFF_SESSION_KEY: 'a'.repeat(64),
  BFF_COOKIE_SECURE: 'false',
};

const prod = {
  ...valid,
  NODE_ENV: 'production',
  API_TIMEOUT_MS: '5000',
  BFF_LOGIN_RATE_LIMIT_PER_MINUTE: '10',
  BFF_API_RATE_LIMIT_PER_MINUTE: '60',
};

describe('loadConfig', () => {
  it('lists every missing variable, sorted and without values', () => {
    expect(() => loadConfig({})).toThrow(ConfigError);
    expect(() => loadConfig({})).toThrow(
      'Missing or invalid environment variables: API_BASE_URL, BFF_COOKIE_SECURE, BFF_PORT, BFF_SESSION_KEY',
    );
  });

  it('does not leak invalid values in the message', () => {
    try {
      loadConfig({ ...valid, BFF_SESSION_KEY: 'secret-too-short' });
      expect.unreachable();
    } catch (e) {
      expect((e as Error).message).toBe('Missing or invalid environment variables: BFF_SESSION_KEY');
    }
  });

  it('requires BFF_COOKIE_SECURE explicitly', () => {
    const { BFF_COOKIE_SECURE: _omit, ...rest } = valid;
    expect(() => loadConfig(rest)).toThrow('BFF_COOKIE_SECURE');
  });

  it('defaults API_TIMEOUT_MS to 10000 outside production', () => {
    expect(loadConfig(valid).apiTimeoutMs).toBe(10000);
    expect(loadConfig({ ...valid, API_TIMEOUT_MS: '250' }).apiTimeoutMs).toBe(250);
  });

  it('requires API_TIMEOUT_MS in production and rejects non-positive values', () => {
    expect(() => loadConfig({ ...valid, NODE_ENV: 'production' })).toThrow('API_TIMEOUT_MS');
    expect(() => loadConfig({ ...valid, API_TIMEOUT_MS: '0' })).toThrow('API_TIMEOUT_MS');
    expect(loadConfig({ ...prod, API_TIMEOUT_MS: '5000' }).apiTimeoutMs).toBe(5000);
  });

  it('defaults the rate limits to 10 and 60 outside production', () => {
    const cfg = loadConfig(valid);
    expect(cfg.loginRateLimitPerMinute).toBe(10);
    expect(cfg.apiRateLimitPerMinute).toBe(60);
    const custom = loadConfig({ ...valid, BFF_LOGIN_RATE_LIMIT_PER_MINUTE: '3', BFF_API_RATE_LIMIT_PER_MINUTE: '7' });
    expect(custom.loginRateLimitPerMinute).toBe(3);
    expect(custom.apiRateLimitPerMinute).toBe(7);
  });

  it('requires both rate limits in production, naming the missing one', () => {
    const { BFF_LOGIN_RATE_LIMIT_PER_MINUTE: _login, BFF_API_RATE_LIMIT_PER_MINUTE: _api, ...noLimits } = prod;
    expect(() => loadConfig(noLimits)).toThrow('BFF_API_RATE_LIMIT_PER_MINUTE, BFF_LOGIN_RATE_LIMIT_PER_MINUTE');
    expect(() => loadConfig({ ...noLimits, BFF_LOGIN_RATE_LIMIT_PER_MINUTE: '10' })).toThrow(
      'Missing or invalid environment variables: BFF_API_RATE_LIMIT_PER_MINUTE',
    );
  });

  it('rejects a zero or non-numeric rate limit', () => {
    expect(() => loadConfig({ ...valid, BFF_LOGIN_RATE_LIMIT_PER_MINUTE: '0' })).toThrow('BFF_LOGIN_RATE_LIMIT_PER_MINUTE');
    expect(() => loadConfig({ ...valid, BFF_API_RATE_LIMIT_PER_MINUTE: 'many' })).toThrow('BFF_API_RATE_LIMIT_PER_MINUTE');
  });

  it('returns typed config for a valid env', () => {
    const cfg = loadConfig({ ...valid, FRONTEND_DIST: '../frontend/dist' });
    expect(cfg.port).toBe(3000);
    expect(cfg.apiBaseUrl).toBe('http://localhost:8080');
    expect(cfg.sessionKey).toHaveLength(32);
    expect(cfg.cookieSecure).toBe(false);
    expect(cfg.frontendDist).toBe('../frontend/dist');
  });
});
