---
name: write-tests
description: Testing rules and conventions for the Homey (Node.js) and Android (Kotlin) sides — coverage targets, mocks, file naming, test style, Playwright pairing tests, and test-data hygiene. Use when writing or changing tests, or before marking a TODO group complete.
---

# Writing tests

## Every step is independently testable
- Each TODO item must add at least one test file or meaningful tests to an existing one.
- If a module can't be tested without a real device, running Homey, or real Android device, the architecture is wrong — fix that first.

## Coverage (must be met before a group is done)
| Scope | Target | Command |
|---|---|---|
| Homey overall | > 65% | `npm run coverage` (in `com.fabeljet.surplus.soundboard/`) |
| Android overall | > 65% | `./gradlew testDebugUnitTestCoverage` (in `android/`) |
| `MessageProtocol` (both sides), `PlaybackHandleStore` | > 80% | same |

## Homey side
- `MockWebSocketClient` simulates all WebSocket interactions — no real server in unit tests.
- `MockHomeyDevice` simulates all Homey SDK calls — no running Homey.
- Mocks must implement the same interface as the real thing; update the mock immediately when the interface changes.
- Assert on outgoing messages via `mock.getLastSentMessage()` / `mock.getSentMessages()`, not on internal device state.
- Naming: unit `test/<ModuleName>.test.js`, e2e `test/e2e/<feature>.spec.js`, mocks `test/mocks/<MockName>.js`.

## Android side
- Mock `AudioTrack` and `MediaExtractor` for `PlaybackService` logic; never depend on a real audio device.
- Use Ktor `testApplication` for WebSocket server integration tests — no real socket.
- Use Room's in-memory database for `SampleRepository` tests.
- Espresso tests (UI) may require an emulator/device.
- Naming: unit `app/src/test/java/…/<ClassName>Test.kt`, UI `app/src/androidTest/java/…/<ClassName>Test.kt`.

## Pairing UI (Playwright, `test/e2e/`)
- Headless, CI-safe. Cover at minimum: happy path (device found and connected), timeout/error display, retry flow.

## Style
- Descriptive names, e.g. `'fires sound_done with reason connection_lost for all in-flight handles on disconnect'`.
- Group with `describe` (JS) or `@Nested` (Kotlin).
- Protocol tests assert exact field values — no snapshot tests for message shapes.

## Test-data hygiene
- Use obviously fictional, generic data: sounds like `Doorbell`, `Laser`, `Drum`, `Bell`, `Beep`; IDs like `snd1`; loopback (`127.0.0.1`) or private-range IPs (`192.168.x.x`, `10.x.x.x`).
- **Never** put real people's names, emails, addresses, real places/venues, real events, brands' trademarked audio, or the developer's actual network details (home IPs, SSIDs, device serials) in tests, fixtures, mocks, docs or examples.
