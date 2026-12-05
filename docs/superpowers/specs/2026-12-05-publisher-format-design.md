# Test publisher: single-format mode, and the empty-topic test

Date: 2026-12-05
Status: approved

## Why

The user wants to subscribe to every topic by leaving the topic empty. Their assumption is that one channel carries one format: either SBE or Protobuf, never both. The test publisher currently interleaves both formats. With an empty topic bound to one schema, half of its messages would fail, so it cannot exercise that case.

## Findings

The app already supports an empty topic, end to end:
- `ConnectionForm` accepts it;
- `ZmqSubSession` subscribes to `""`;
- `DecoderRouter` matches the empty prefix against any key.

So no app change is needed. The empty-topic case is verified and documented.

## Goals

- `ManualPublisher` gets `--format sbe|protobuf|both`, with default `both`, which is today's behaviour.
  - **`sbe`:** sends only `Quote` on `md.quote.<SYMBOL>`.
  - **`protobuf`:** sends only `Order` on `orders.<SYMBOL>`.
  - **Single-format numbering:** `i` counts only that format's messages (0, 1, 2, …), and the symbol is `SYMBOLS[i % 3]`. The value formulas in terms of `i` are unchanged.
  - **Console line:** shows only the type being sent.
  - **Invalid value:** prints usage and exits with code 2.
- The empty topic is verified with the app's own `DecoderRouter`: a single binding with topic `""`, against the publisher in `--format sbe` and then in `--format protobuf`. Every message must decode.
- `manual-test/README.md` (Italian):
  - a "Test con topic vuoto" section;
  - the `--format` option;
  - the single-format numbering;
  - a troubleshooting entry: empty topic with the publisher in `both` means half the rows have ⚠.

## Non-goals

- App changes.
- Automated tests inside `manual-test/` (the same ruling as the kit's original design).
