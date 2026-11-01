---
name: homey-sdk
description: Homey SDK v3 gotchas and run workflow — Flow trigger cards, device-scoped triggers, capabilities, and `homey app run --remote`. Use when editing flow cards, drivers/device code, capabilities, or running the Homey app.
---

# Homey SDK notes

## Architecture reminders
- `lib/` has **no Homey SDK imports**; only `drivers/` touches the SDK. Keep `device.js` thin.
- Message type strings, error codes and numeric defaults live only in `constants.js` (keep `Constants.kt` in sync in the same commit).

## Running the app
- Use `homey app run --remote` for rapid iteration — **not** `homey app install`.
- Smoke test with timestamps: `timeout 10 homey app run --remote | ts`
- `console.log()` output appears in Homey web UI → More → Logs.
- **Always ask the user to verify UI behaviour** — Flow cards, capabilities and pairing views can't be tested headlessly.

## Flow triggers (SDK v3)
- `getTriggerCard(id)` → `FlowCardTrigger`: call `.trigger(tokens)` (no device arg).
- `getDeviceTriggerCard(id)` → `FlowCardTriggerDevice`: call `.trigger(device, tokens)`.
- Never pass a device to `getTriggerCard().trigger()` — it silently fires on the wrong scope.
- Device-scoped trigger cards: do **not** use `"device": true` (`.trigger()` resolves without error but flows never run). Use an explicit arg:
  ```json
  "args": [{ "type": "device", "name": "device", "filter": "driver_id=<id>" }]
  ```

## Capabilities
- Re-pair the device after adding/removing capabilities — the Homey UI doesn't update live.
- Changing capability order also requires re-pairing.
