'use strict';

const { test, expect } = require('@playwright/test');
const path = require('path');
const fs = require('fs');

const repairHtml = fs.readFileSync(
  path.join(__dirname, '../../drivers/soundboard/repair/repair.html'),
  'utf8',
);

/**
 * Load the repair HTML with a mock Homey. Calls are recorded on window.__calls.
 * `connectError` makes the 'connect' event fail; `current` is what 'getAddress' returns.
 */
async function loadRepairPage(page, { current = { ip: '10.0.0.5', port: 8770 }, connectError = null } = {}) {
  await page.setContent(repairHtml);
  await page.evaluate(({ current, connectError }) => {
    window.__calls = [];
    window.__done = false;
    window.Homey = {
      emit: async (event, data) => {
        window.__calls.push({ event, data });
        if (event === 'getAddress') return current;
        if (event === 'connect') {
          if (connectError) throw new Error(connectError);
          return { deviceName: 'Test Board' };
        }
      },
      done: () => { window.__done = true; },
    };
    // The page requests the current address on load; re-run it against the mock.
    window.Homey.emit('getAddress').then((c) => {
      if (c && c.ip) document.getElementById('ip').value = c.ip;
      if (c && c.port) document.getElementById('port').value = c.port;
    });
  }, { current, connectError });
}

test.describe('Repair UI', () => {
  test('fields are visible and pre-filled with the current address', async ({ page }) => {
    await loadRepairPage(page);
    await expect(page.locator('#ip')).toHaveValue('10.0.0.5');
    await expect(page.locator('#port')).toHaveValue('8770');
    await expect(page.locator('#btn')).toBeVisible();
  });

  test('shows validation error when IP is empty and does not call connect', async ({ page }) => {
    await loadRepairPage(page, { current: {} });
    await page.fill('#ip', '');
    await page.click('#btn');
    await expect(page.locator('#status')).toContainText('Enter the IP address');
    const connects = await page.evaluate(() => window.__calls.filter((c) => c.event === 'connect'));
    expect(connects).toHaveLength(0);
  });

  test('happy path: sends the edited address and finishes the repair', async ({ page }) => {
    await loadRepairPage(page);
    await page.fill('#ip', '10.0.0.9');
    await page.fill('#port', '8800');
    await page.click('#btn');

    await page.waitForFunction(() => window.__done === true);
    const connects = await page.evaluate(() => window.__calls.filter((c) => c.event === 'connect'));
    expect(connects).toEqual([{ event: 'connect', data: { ip: '10.0.0.9', port: 8800 } }]);
  });

  test('shows the error and re-enables the button when the new address is unreachable', async ({ page }) => {
    await loadRepairPage(page, { connectError: 'hello_ack timeout' });
    await page.fill('#ip', '10.0.0.200');
    await page.click('#btn');

    await expect(page.locator('#status')).toContainText('Could not reach the Soundboard app');
    await expect(page.locator('#status')).toContainText('hello_ack timeout');
    await expect(page.locator('#btn')).toBeEnabled();
    expect(await page.evaluate(() => window.__done)).toBe(false);
  });
});
