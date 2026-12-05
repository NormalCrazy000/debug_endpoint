# Publisher Format Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add `--format sbe|protobuf|both` to `ManualPublisher`, then verify and document the empty-topic subscription.

**Architecture:**
- Task 1 changes one class, `ManualPublisher`.
- Task 2 verifies with a scratch subscriber outside the repo that uses the app's `DecoderRouter` with a single `""` binding, then updates the README.

**Tech Stack:** Java 17, JeroMQ, the generated SBE and Protobuf codecs.

**Spec:** `docs/superpowers/specs/2026-12-05-publisher-format-design.md`

## Global Constraints

- The default stays `both`. Today's behaviour, and everything the current guide says, must not change.
- Single-format mode:
  - `i` counts only that format's messages;
  - the symbol is `SYMBOLS[i % 3]`;
  - the value formulas are unchanged.
- An invalid `--format` value prints usage and exits with code 2.
- No app changes.

## Review Focus

- `both` mode is byte-for-byte the same sequence as before: same topics, values and symbol rotation.
- In single-format mode every message decodes through a single `""` binding.

---

### Task 1: `--format` option

- [ ] **Step 1 (RED):** Run `build/install/manual-test/bin/manual-test --format sbe`. Expected: `error: unknown argument --format`, exit code 2.
- [ ] **Step 2:** Implement `--format`.
- [ ] **Step 3 (GREEN):** Check three things:
  - The scratch subscriber with a single `""` binding to `quote.xml` against `--format sbe` gives `failed=0`, with every key starting `md.quote.`.
  - The same with `order.proto`/`manualtest.Order` against `--format protobuf` gives `failed=0`, with every key starting `orders.`.
  - The existing two-row subscriber against the default `both` gives `ok=4 failed=0` and alternating topics.
- [ ] **Step 4:** Check `--format xml`. Expected: usage line, exit code 2.
- [ ] **Step 5:** Commit: `feat(manual-test): --format sbe|protobuf|both`.

### Task 2: Guide

- [ ] **Step 1:** Update `manual-test/README.md`:
  - "Test con topic vuoto";
  - the `--format` option;
  - the single-format numbering;
  - the troubleshooting entry.
- [ ] **Step 2:** Commit: `docs(manual-test): empty-topic test and --format`.
