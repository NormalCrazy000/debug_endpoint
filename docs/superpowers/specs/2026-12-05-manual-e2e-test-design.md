# Manual end-to-end test kit: design

Date: 2026-12-05
Status: approved

## Why

The user wants to check by hand, on their own machine, that the Endpoint Debugger works end to end: a real PUB sends SBE and Protobuf messages, the app subscribes, decodes them and shows the expected values.

The existing `demo-publisher` builds its Protobuf payloads with the app's own `.proto` loader (`decoder-protobuf`). That makes the check circular: a bug in the loader would show up the same way in the publisher and in the app. The kit must encode messages the way a real producer does, with classes generated at build time and no code shared with the app.

## Goals

- A folder `manual-test/` at the repo root, with its **own standalone Gradle build**. It is not included in the main `settings.gradle.kts` and depends on no app module.
- Two new test schemas in `manual-test/schemas/`:
  - `quote.xml` (SBE). Message `Quote` with:
    - numeric fields;
    - a fixed-length string;
    - an enum;
    - a repeating group;
    - a variable-length field.
  - `order.proto` (proto3). Message `Order` with:
    - an enum;
    - a nested message;
    - repeated fields;
    - a `google.protobuf.Timestamp`.
- A Java PUB publisher that encodes with code **generated at build time**:
  - SBE classes from sbe-tool;
  - Protobuf classes from the bundled protoc artifact.

  No protoc install is needed.
- Framing as in production: two frames, the topic and then the bare payload. Topics are `md.quote.<SYMBOL>` and `orders.<SYMBOL>`.
- Fixed, predictable values, so what the UI shows can be compared with the README and with the console log. The publisher prints a line every N messages with the exact values it sent.
- Options `--port` (default 5557) and `--rate` (msg/s, default 10). The defaults are low enough to read the rows by eye.
- `manual-test/README.md`:
  - how to start the publisher;
  - what to register in the app (schemas, bindings, message type);
  - a checklist of the expected values.

## Non-goals

- Automated tests or CI.
- Malformed messages and throughput. `demo-publisher` already covers both.
- Changes to the app.

## Approaches

| | Approach | Trade-off |
|---|---|---|
| **Chosen** | A standalone build with generated codecs | Independent of the app's code, just like the user's real producers. Codegen needs a little build wiring. |
| Rejected | Extend `demo-publisher` | Stays circular, because it shares the app's `.proto` loader, and it lives inside the app's build. |

## Builder's calls

- The Gradle wrapper is copied into `manual-test/`, so you can run `./gradlew run` from that folder.
- SBE codegen: a `JavaExec` task runs `uk.co.real_logic.sbe.SbeTool`.
- Protobuf codegen: an `Exec` task runs the resolved `com.google.protobuf:protoc:<ver>:<classifier>@exe`. This reuses the same pattern as `decoder-protobuf`, without the protobuf Gradle plugin.
- Versions are the same as the app's: sbe 1.42.1, protobuf 4.36.2, jeromq 0.6.0, Java 17.
