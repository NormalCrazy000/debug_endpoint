# Test Docs Cleanup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give the user one clear manual test path. The root README points only to `manual-test/`, and `manual-test/README.md` becomes a step-by-step guide in Italian with a troubleshooting section.

**Architecture:** Documentation only, two files.

**Tech Stack:** Markdown.

**Spec:** `docs/superpowers/specs/2026-12-05-test-docs-cleanup-design.md`

## Global Constraints

- No code changes.
- `manual-test/README.md` is in Italian. The root `README.md` stays in English.
- Every UI label is quoted exactly as the app shows it:
  - buttons `+ Add`, `+ New connection`, `+ topic`, `Connect`/`Disconnect`, `Save`, `Pause`, `Clear`;
  - protocol `ZeroMQ SUB`, endpoint prefix `tcp://`;
  - status `waiting for messages`/`receiving`/`paused`;
  - columns `Time`, `Topic`, `Type`, `Size`;
  - the type placeholder `(by templateId)`.
- A new connection defaults to host `127.0.0.1`, port `5556`, and one row with format `sbe`. The guide must say to change the port to `5557`.
- Every value in the guide must match the code: port, topics, type name and formulas.

## Review Focus

- The user follows only `manual-test/README.md` and gets through each step without guessing: where `+ Add` is, the port change, the `+ topic` button for the second row.
- Each troubleshooting entry names the real symptom text the app shows.
- The root README no longer lets the demo files be confused with the manual test.

---

### Task 1: Rewrite `manual-test/README.md` (Italian)

- [ ] **Step 1:** Write the guide following the spec's structure: In breve, Passi numerati, Valori attesi e checklist, Problemi comuni.
- [ ] **Step 2:** Verify by checking each value and label against the code.
  - Command: grep each quoted UI label in `app/src/main/java`.
  - Expected: every label is found.
- [ ] **Step 3:** Commit: `docs(manual-test): step-by-step guide in Italian with troubleshooting`.

### Task 2: Reorganise the root `README.md`

- [ ] **Step 1:** Add a "Testing the app" section near the top that links to `manual-test/README.md`.
- [ ] **Step 2:** Make "Using the app" generic.
- [ ] **Step 3:** Move the demo publisher, the throughput probe and measurements, and the load checklist under "For development", which states they are not needed for the manual test.
- [ ] **Step 4:** Verify that the instructions for testing the app no longer mention `5556`/`prices.`/`samples/`.
  - Command: `grep -n "5556\|prices\.\|samples/" README.md`
  - Expected: matches appear only after the "For development" heading.
- [ ] **Step 5:** Commit: `docs: one manual test path; demo tools under For development`.
