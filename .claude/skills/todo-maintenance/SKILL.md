---
name: todo-maintenance
description: Rules for editing TODO.md — adding, rewording, or completing items. Use whenever TODO.md is touched, a group is finished, or a new task is added.
---

# TODO.md maintenance

- **Keep items lean.** One sentence: *what* to build and *what to test*. Protocol details, message shapes and interface signatures live in SPEC.md — reference by section (e.g. "per SPEC §4.5"), never repeat them.
- **If an item needs to explain how something works, that explanation belongs in SPEC.md.** Fix SPEC first (see the SPEC rules in CLAUDE.md), then reference it.
- **Preserve group structure.** Groups are completed in order. Items within a group are independent and may be implemented in parallel — do not introduce hidden dependencies between siblings.
- **Mark done** by changing `- [ ]` to `- [x]`. Never delete completed items.
- **Add new items at the bottom of the appropriate group.** Do not retrofit completed items.
- **A group is not done** until its coverage targets are met — use the `write-tests` skill for the commands and thresholds.
- **No real people, places or events** in item text or examples — use generic placeholders.
