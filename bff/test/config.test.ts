import { describe, expect, it } from 'vitest';
import { ConfigError, loadConfig } from '../src/config/env.js';

const valid = {
  BFF_PORT: '3000',
  API_BASE_URL: 'http://localhost:8080',
  BFF_SESSION_KEY: 'a'.repeat(64),
  BFF_COOKIE_SECURE: 'false',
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

  it('returns typed config for a valid env', () => {
    const cfg = loadConfig({ ...valid, FRONTEND_DIST: '../frontend/dist' });
    expect(cfg.port).toBe(3000);
    expect(cfg.apiBaseUrl).toBe('http://localhost:8080');
    expect(cfg.sessionKey).toHaveLength(32);
    expect(cfg.cookieSecure).toBe(false);
    expect(cfg.frontendDist).toBe('../frontend/dist');
  });
});
