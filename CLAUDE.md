# CLAUDE.md — Development Rules

This file contains standing instructions for how to work on this codebase.  
Read this before making any changes. These rules apply to both the Homey (Node.js) and Android (Kotlin) sides of the project.

---

## Task Skills

Task-oriented procedures live in project skills under `.claude/skills/`. Invoke them when the task applies:

- **`issue-tracking`** — the backlog lives in GitHub Issues (milestones = groups, in order); creating, picking, and closing tasks. There is no TODO.md.
- **`write-tests`** — testing rules, mocks, naming, coverage targets (Homey > 65%, Android > 65%, `MessageProtocol`/`PlaybackHandleStore` > 80%), and test-data hygiene. Do not consider a group done until coverage targets are met.
- **`homey-sdk`** — Homey SDK v3 gotchas (Flow triggers, capabilities) and running the app with `homey app run --remote`.
- **`android-device-deploy`** — installing and relaunching on a physical device via adb.

---

## Data Hygiene

- Tests, fixtures, mocks, docs, examples and commit content must use **generic, fictional data only**. No real people, places, events, emails, addresses, or the developer's actual network details (home IPs, SSIDs, device serials).
- The only exception is the publisher identity that the Homey store manifest requires (`author` in `app.json`).

---

## Architecture Rules

### Homey side
- **`lib/` has no Homey SDK imports.** Only `drivers/` touches Homey SDK.
- **`device.js` must remain thin.** Business logic that creeps into `device.js` belongs in a `lib/` module.
- **`constants.js` is the single source of truth** for all message type strings, error codes, and numeric defaults. No magic strings or numbers outside `constants.js` and tests.
- **`MessageProtocol.js` is stateless.** It only serializes and validates — no side effects.

### Android side
- **`PlaybackService` owns the audio engine and WebSocket server.** UI components observe state via StateFlow from repositories; they do not interact with audio or network directly.
- **Repository layer is the only path to the database.** Activities, Fragments, and ViewModels never access Room DAOs directly.
- **All WebSocket message handling goes through `MessageProtocol`.** Do not parse JSON inline in service or server code.
- **`constants.kt` must stay in sync with `constants.js`.** When a message type or error code changes, update both files in the same commit.

---

## Protocol Compatibility Rules

- The `version` field in `hello` and `hello_ack` is `"1.0"` for this implementation.
- If a breaking protocol change is needed, bump the version and add a negotiation step — do not silently change message shapes.
- Unknown message types received by either side must respond with `error` type `UNKNOWN_MESSAGE` and continue running — never crash on an unknown message.

---

## SPEC.md Rules

- SPEC.md is the source of truth for interfaces, message shapes, behavior, and data models.
- If implementation reveals the SPEC is wrong or incomplete, **update SPEC.md first**, then implement.
- Do not silently deviate from SPEC — note the reason when updating it.

---

## Daily routines

- **todoist-triage**: `/todoist-triage huset, hytta o.l./surplus-soundboard` — run daily to pull new tasks from Todoist into this repo as GitHub issues (see `issue-tracking`).
