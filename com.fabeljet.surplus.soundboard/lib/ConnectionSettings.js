'use strict';

const { DEFAULT_PORT } = require('./constants');

const HOST_PATTERN = /^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$/;

/**
 * Validate and normalise a user-supplied address.
 * Accepts an IPv4 address or a hostname. A missing port falls back to DEFAULT_PORT.
 *
 * @param {*} ip
 * @param {*} port
 * @returns {{ ip: string, port: number }}
 * @throws {Error} with a user-readable message when the input is not usable.
 */
function normalizeAddress(ip, port) {
  const host = typeof ip === 'string' ? ip.trim() : '';
  if (!host) throw new Error('Enter the IP address of your Android device.');
  if (!HOST_PATTERN.test(host)) throw new Error(`"${host}" is not a valid IP address or hostname.`);

  const rawPort = port === undefined || port === null || port === '' ? DEFAULT_PORT : Number(port);
  if (!Number.isInteger(rawPort) || rawPort < 1 || rawPort > 65535) {
    throw new Error('Port must be a whole number between 1 and 65535.');
  }
  return { ip: host, port: rawPort };
}

/**
 * Work out which address a device should connect to.
 *
 * Settings win. Devices paired before the `ip`/`port` settings existed only have
 * the address in the store, so fall back to that and report `seed: true` so the
 * caller can copy it into the settings (making it visible and editable).
 *
 * @param {{ ip?: string, port?: number }} settings
 * @param {{ ip?: string, port?: number }} store
 * @returns {{ ip: string|undefined, port: number, seed: boolean }}
 */
function resolveAddress(settings = {}, store = {}) {
  const settingsIp = typeof settings.ip === 'string' ? settings.ip.trim() : '';
  if (settingsIp) {
    return { ip: settingsIp, port: Number(settings.port) || DEFAULT_PORT, seed: false };
  }
  return { ip: store.ip, port: Number(store.port) || DEFAULT_PORT, seed: Boolean(store.ip) };
}

module.exports = { normalizeAddress, resolveAddress };
