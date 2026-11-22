'use strict';

jest.mock('homey', () => ({ Driver: class {} }));

// Replace the real client so no socket is opened. `behaviour.connect` decides the outcome.
const mockBehaviour = { connect: async () => ({ deviceName: 'Test Board' }) };
const mockInstances = [];
jest.mock('../lib/WebSocketClient', () => class {
  constructor(opts) {
    this.opts = opts;
    this.disconnected = false;
    mockInstances.push(this);
  }
  connect() { return mockBehaviour.connect(); }
  async disconnect() { this.disconnected = true; }
});

const SoundboardDriver = require('../drivers/soundboard/driver');

function makeSession() {
  const handlers = {};
  return {
    handlers,
    setHandler: (name, fn) => { handlers[name] = fn; },
  };
}

beforeEach(() => {
  mockInstances.length = 0;
  mockBehaviour.connect = async () => ({ deviceName: 'Test Board' });
});

describe('SoundboardDriver', () => {
  describe('onPair', () => {
    it('probes the address and returns the device name', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onPair(session);

      const result = await session.handlers.connect({ ip: '10.0.0.5', port: 8765 });

      expect(result).toEqual({ deviceName: 'Test Board' });
      expect(mockInstances[0].opts).toMatchObject({ ip: '10.0.0.5', port: 8765 });
      expect(mockInstances[0].disconnected).toBe(true);
    });

    it('probe client does not retry (one-shot)', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onPair(session);
      await session.handlers.connect({ ip: '10.0.0.5', port: 8765 });
      expect(mockInstances[0].opts.retryInitial).toBeUndefined();
    });

    it('defaults the port when none is given', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onPair(session);
      await session.handlers.connect({ ip: '10.0.0.5' });
      expect(mockInstances[0].opts.port).toBe(8765);
    });

    it('rejects an invalid address without opening a connection', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onPair(session);
      await expect(session.handlers.connect({ ip: '', port: 8765 })).rejects.toThrow('Enter the IP address');
      expect(mockInstances).toHaveLength(0);
    });

    it('closes the probe client and rethrows when the connection fails', async () => {
      mockBehaviour.connect = async () => { throw new Error('ECONNREFUSED'); };
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onPair(session);
      await expect(session.handlers.connect({ ip: '10.0.0.5', port: 8765 })).rejects.toThrow('ECONNREFUSED');
      expect(mockInstances[0].disconnected).toBe(true);
    });
  });

  describe('onRepair', () => {
    function makeDevice() {
      return {
        getSettings: () => ({ ip: '10.0.0.5', port: 8765 }),
        updateAddress: jest.fn(async () => {}),
      };
    }

    it('getAddress returns the address currently in the settings', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      await driver.onRepair(session, makeDevice());
      expect(await session.handlers.getAddress()).toEqual({ ip: '10.0.0.5', port: 8765 });
    });

    it('saves the new address only after the Android app answered', async () => {
      const driver = new SoundboardDriver();
      const session = makeSession();
      const device = makeDevice();
      await driver.onRepair(session, device);

      const result = await session.handlers.connect({ ip: '10.0.0.9', port: 8800 });

      expect(result).toEqual({ deviceName: 'Test Board' });
      expect(device.updateAddress).toHaveBeenCalledWith('10.0.0.9', 8800);
    });

    it('keeps the old address when the new one is unreachable', async () => {
      mockBehaviour.connect = async () => { throw new Error('hello_ack timeout'); };
      const driver = new SoundboardDriver();
      const session = makeSession();
      const device = makeDevice();
      await driver.onRepair(session, device);

      await expect(session.handlers.connect({ ip: '10.0.0.9', port: 8800 })).rejects.toThrow('hello_ack timeout');
      expect(device.updateAddress).not.toHaveBeenCalled();
    });
  });
});
