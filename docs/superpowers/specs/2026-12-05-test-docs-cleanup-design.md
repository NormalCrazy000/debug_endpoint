# Test documentation cleanup: design

Date: 2026-12-05
Status: approved

## Why

Two ways to test the app are documented side by side, and it is easy to mix them up:
- the root README walks through `demo-publisher` + `samples/` on port 5556;
- `manual-test/` uses its own publisher and schemas on port 5557.

The user bound the `demo-publisher` topic `prices.EUR` to the kit's `quote.xml`, and every row failed with an `IndexOutOfBoundsException`. They also could not find where to register a schema: the `+ Add` button is at the bottom of the left column, far from the empty schema menu.

The user wants a single, clear path for the manual test.

## Goals

- **One manual test, `manual-test/`.** The root README points to it, and only to it, for testing the app.
- **The root README (English) is reorganised:**
  - a "Testing the app" section near the top that links `manual-test/README.md`;
  - "Using the app" describes the UI generically (sidebar, `+ Add`, `+ New connection`, topic rows, Connect, filter, Pause, Clear, Save), with no demo ports or files;
  - `demo-publisher`, `samples/`, the throughput probe and measurements, and the load checklist move to a final "For development" section, which states they are not needed for the manual test.
- **`manual-test/README.md` is rewritten in Italian, as a step-by-step guide:**
  1. **In breve:** one table with everything needed: port 5557, the two schema files with full paths from the repo root, topics, and the type `manualtest.Order`.
  2. **Passi numerati**, one action each:
     - start the publisher;
     - start the app;
     - `+ Add` at the bottom left, once per schema;
     - `+ New connection`;
     - change the port from 5556 to 5557;
     - fill in the two rows;
     - Connect.

     Each step says what you should see, with a small text sketch where it helps.
  3. **Valori attesi e checklist:** the same content as today.
  4. **Problemi comuni**, as symptom → cause → fix:
     - the schema menu is empty;
     - ⚠ or `IndexOutOfBounds` on every row, because the schema does not match the topic (with the `prices.EUR` example);
     - nothing arrives, because the port or topic is wrong or the publisher is not running;
     - the port is already in use.

## Non-goals

- Code changes. This rules out a `setup` command: the user chose manual configuration.
- The SBE `schemaId` check. It is a separate, pending request.

## Approaches

| | Approach | Trade-off |
|---|---|---|
| **Chosen** | Keep `demo-publisher`/`samples/` as development tools, documented apart; `manual-test/` is the only manual path | No code or test changes; the confusion is removed by the docs alone. |
| Rejected | Delete `demo-publisher` and fold its features (malformed messages, rate) into `manual-test/` | `samples/` and `demo-publisher` feed decoder tests and the throughput probe; a larger change for the same user-visible result. |
| Rejected | A `setup` command that writes the app config | The user chose manual configuration. |
