---
name: issue-tracking
description: Rules for tracking work as GitHub issues (replaces TODO.md) — creating, ordering, labelling, and closing issues. Use when adding a task, picking the next task, finishing a group, or when someone refers to the backlog/TODO.
---

# Issue tracking (GitHub Issues + milestones)

Work is tracked in GitHub Issues on `origin` (use the `gh` CLI). There is no TODO.md.

- **Keep issues lean.** Body is one or two sentences: *what* to build and *what to test*. Protocol details, message shapes and interface signatures live in SPEC.md — reference by section (e.g. "per SPEC §4.5"), never repeat them.
- **If an issue needs to explain how something works, that belongs in SPEC.md.** Fix SPEC first (see SPEC rules in CLAUDE.md), then reference it.
- **Groups are milestones**, named `Group N — <title>`. Milestones are completed in order; issues within a milestone are independent and may be done in parallel — no hidden dependencies between siblings. Pick the next task from the lowest-numbered open milestone.
- **Titles start with the item ID** (e.g. `9.8 Library screen UX improvements`) so SPEC/commit references stay stable. New items take the next free number in their group; create a new milestone for a new group.
- **Close by commit**: put `Fixes #N` in the commit/PR message. Don't delete issues; close with `gh issue close N --comment "<why>"` if done another way.
- **A milestone is not done** until its coverage targets are met — see the `write-tests` skill.
- **Check for duplicates first**: `gh issue list --state all --search "<keywords>"`.
- **Labels**: use `enhancement` / `bug` / `documentation`. Do **not** add `agent` or `ready` unless the user asks — those hand the issue to an automated issue worker.
- Todoist-sourced items: note the Todoist task ID in the issue body.
- No real people, places or events in issue text or examples — generic placeholders only. This repo is public.
