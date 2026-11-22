'use strict';

const { Device } = require('homey');
const { randomUUID } = require('crypto');
const WebSocketClient = require('../../lib/WebSocketClient');
const PlaybackHandleStore = require('../../lib/PlaybackHandleStore');
const { MSG } = require('../../lib/constants');
const { normalizeAddress, resolveAddress } = require('../../lib/ConnectionSettings');

class SoundboardDevice extends Device {

  async onInit() {
    this._handles = new PlaybackHandleStore();

    // Settings hold the address. Devices paired before the settings existed only
    // have it in the store: seed the settings from there so it becomes editable.
    const address = resolveAddress(this.getSettings(), this.getStore());
    if (address.seed) {
      await this.setSettings({ ip: address.ip, port: address.port }).catch(this.error);
    }

    // Devices paired while the driver declared different capabilities lack
    // volume_mute and Homey rejects every write to it. Add it in place, so the
    // device (and the Flows that use it) does not have to be re-paired.
    if (!this.hasCapability('volume_mute')) {
      this.log('Adding missing capability volume_mute');
      await this.addCapability('volume_mute').catch(this.error);
    }

    this.registerCapabilityListener('volume_mute', async (value) => {
      await this._client.send({ type: value ? MSG.MUTE : MSG.UNMUTE });
    });

    await this._startClient(address);
  }

  /**
   * Called by Homey when the user saves Advanced settings. Throwing here makes
   * Homey show the message and refuse to save.
   */
  async onSettings({ newSettings, changedKeys }) {
    if (!changedKeys.includes('ip') && !changedKeys.includes('port')) return;
    const address = normalizeAddress(newSettings.ip, newSettings.port);
    // Do not await: the connection attempt can take seconds, and an unreachable
    // address must not stop the user from saving it.
    this._startClient(address).catch(this.error);
  }

  /**
   * Point the device at a new address (used by the repair flow). Keeps the Homey
   * device, so Flows that use it are untouched.
   */
  async updateAddress(ip, port) {
    const address = normalizeAddress(ip, port);
    await this.setSettings({ ip: address.ip, port: address.port });
    this._startClient(address).catch(this.error);
  }

  /**
   * (Re)create the WebSocket client for the given address and connect. Replaces
   * any previous client. Never rejects on connection failure: the client keeps
   * retrying in the background and the device stays unavailable meanwhile.
   */
  async _startClient({ ip, port }) {
    this.log(`Connecting to ${ip}:${port}`);
    const previous = this._client;
    const wasConnected = Boolean(previous && previous.isConnected());

    // Callbacks from a replaced client must not touch the device any more.
    const client = this._createClient({
      ip,
      port,
      retryInitial: true,
      onMessage: (msg) => { if (client === this._client) this._handleMessage(msg); },
      onConnect: (helloAck) => {
        if (client !== this._client) return;
        this.log('Connected:', helloAck.deviceName);
        if (helloAck.sounds) this.setStoreValue('sounds', helloAck.sounds).catch(this.error);
        if (typeof helloAck.muted === 'boolean') {
          this.setCapabilityValue('volume_mute', helloAck.muted).catch(this.error);
        }
        this.setAvailable().catch(this.error);
      },
      onDisconnect: () => {
        if (client !== this._client) return;
        this.log('Disconnected');
        this._onDisconnect();
      },
    });
    this._client = client;

    if (previous) {
      await previous.disconnect().catch(this.error);
      // The old session is gone, so its in-flight handles are invalid.
      if (wasConnected) this._onDisconnect();
    }

    await client.connect().catch((err) => {
      this.log('Connect failed:', err.message);
      if (client === this._client) {
        this.setUnavailable(`Cannot reach ${ip}:${port} (${err.message})`).catch(this.error);
      }
    });
  }

  _createClient(opts) {
    return new WebSocketClient(opts);
  }

  async onDeleted() {
    if (this._client) await this._client.disconnect();
  }

  async playSound(soundId, volume, { loop = false } = {}) {
    const effectiveVolume = volume ?? (this.getStore().globalVolume ?? 100);
    const handle = randomUUID();
    const msg = { type: MSG.PLAY, soundId, volume: effectiveVolume, handle };
    if (loop) msg.loop = true;
    await this._client.send(msg);
    this._lastPlayed = { soundId, volume: effectiveVolume };
    return handle;
  }

  async stopSound(handle) {
    await this._client.send({ type: MSG.STOP, handle });
  }

  async stopAll() {
    await this._client.send({ type: MSG.STOP_ALL });
  }

  async setGlobalVolume(volume) {
    await this.setStoreValue('globalVolume', volume);
  }

  isAnySoundPlaying() {
    return this._handles.getAll().length > 0;
  }

  isSoundPlaying(soundName) {
    return this._handles.isPlaying(soundName);
  }

  _handleMessage(msg) {
    switch (msg.type) {
      case MSG.STARTED:
        this._handles.add(msg.handle, {
          soundId: msg.soundId,
          soundName: msg.soundName,
          startedAt: Date.now(),
          durationMs: msg.durationMs,
        });
        this.homey.flow.getDeviceTriggerCard('sound_started')
          .trigger(this, { sound_name: msg.soundName, handle: msg.handle, duration_ms: msg.durationMs })
          .catch(this.error);
        break;

      case MSG.DONE:
        this._handles.remove(msg.handle);
        this.homey.flow.getDeviceTriggerCard('sound_done')
          .trigger(this, { sound_name: msg.soundName, handle: msg.handle, reason: msg.reason })
          .catch(this.error);
        break;

      case MSG.LIBRARY_UPDATE:
        this.setStoreValue('sounds', msg.sounds).catch(this.error);
        break;

      case MSG.HELLO_ACK:
        if (msg.sounds) this.setStoreValue('sounds', msg.sounds).catch(this.error);
        if (typeof msg.muted === 'boolean') {
          this.setCapabilityValue('volume_mute', msg.muted).catch(this.error);
        }
        break;

      case MSG.MUTE_STATE:
        this.setCapabilityValue('volume_mute', msg.muted).catch(this.error);
        break;
    }
  }

  _onDisconnect() {
    const removed = this._handles.clear();
    this.setUnavailable('Connection lost').catch(this.error);
    for (const entry of removed) {
      this.homey.flow.getDeviceTriggerCard('sound_done')
        .trigger(this, { sound_name: entry.soundName, handle: entry.handle, reason: 'connection_lost' })
        .catch(this.error);
    }
  }

}

module.exports = SoundboardDevice;
