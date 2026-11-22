'use strict';

const { normalizeAddress, resolveAddress } = require('../lib/ConnectionSettings');
const { DEFAULT_PORT } = require('../lib/constants');

describe('normalizeAddress', () => {
  it('trims the host and keeps a valid port', () => {
    expect(normalizeAddress('  192.168.1.20 ', 9000)).toEqual({ ip: '192.168.1.20', port: 9000 });
  });

  it('accepts a hostname', () => {
    expect(normalizeAddress('phone.local', 8765)).toEqual({ ip: 'phone.local', port: 8765 });
  });

  it('coerces a numeric string port', () => {
    expect(normalizeAddress('10.0.0.5', '8766').port).toBe(8766);
  });

  it.each([undefined, null, ''])('falls back to the default port for %p', (port) => {
    expect(normalizeAddress('10.0.0.5', port).port).toBe(DEFAULT_PORT);
  });

  it.each([undefined, null, '', '   ', 42])('rejects a missing host (%p)', (ip) => {
    expect(() => normalizeAddress(ip, 8765)).toThrow('Enter the IP address');
  });

  it.each(['10.0.0.5:8765', 'ws://10.0.0.5', '10.0.0.5/', 'a b', '-bad', 'bad-'])(
    'rejects a malformed host (%p)', (ip) => {
      expect(() => normalizeAddress(ip, 8765)).toThrow('not a valid IP address or hostname');
    },
  );

  it.each([0, -1, 65536, 1.5, 'abc'])('rejects an out-of-range port (%p)', (port) => {
    expect(() => normalizeAddress('10.0.0.5', port)).toThrow('Port must be');
  });
});

describe('resolveAddress', () => {
  it('prefers the settings over the store and does not seed', () => {
    const result = resolveAddress({ ip: '10.0.0.7', port: 9001 }, { ip: '10.0.0.5', port: 8765 });
    expect(result).toEqual({ ip: '10.0.0.7', port: 9001, seed: false });
  });

  it('falls back to the store for a legacy device and asks to seed the settings', () => {
    const result = resolveAddress({ ip: '', port: 8765 }, { ip: '10.0.0.5', port: 8770 });
    expect(result).toEqual({ ip: '10.0.0.5', port: 8770, seed: true });
  });

  it('treats a whitespace-only setting as empty', () => {
    expect(resolveAddress({ ip: '  ' }, { ip: '10.0.0.5' }).ip).toBe('10.0.0.5');
  });

  it('uses the default port when none is stored anywhere', () => {
    expect(resolveAddress({ ip: '10.0.0.7' }, {}).port).toBe(DEFAULT_PORT);
  });

  it('does not seed when there is no address at all', () => {
    expect(resolveAddress({}, {})).toEqual({ ip: undefined, port: DEFAULT_PORT, seed: false });
  });

  it('tolerates undefined arguments', () => {
    expect(resolveAddress()).toEqual({ ip: undefined, port: DEFAULT_PORT, seed: false });
  });
});
