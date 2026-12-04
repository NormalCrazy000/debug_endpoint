# Endpoint Debugger: design

Date: 2026-12-04
Status: draft, pending approval

## Why

To debug a ZeroMQ (JeroMQ) channel today, the user writes a small Java program each time. It connects as SUB to a PUB, receives messages, and deserializes them so they can be read. The work is repetitive and slow.

The goal is a Postman-like desktop app. You enter host, port and connection type, and you immediately see what is flowing on the channel, already decoded. ZeroMQ is the first protocol. gRPC, HTTP and possibly others will follow, so the architecture must allow adding protocols without rewriting the rest.

The user is a Java developer and is also the person who will extend the tool.

## Goals (first version)

1. Connect as **SUB** to an existing ZeroMQ **PUB** (`tcp://host:port`) with one or more topics. An empty topic means everything.
2. Decode payloads as **SBE** (XML schema) or **Protobuf** (`.proto` files, with the message type chosen up front by the user).
3. Show messages live in a list (time, topic, size, type), with a detail pane that shows the decoded field tree and a hex view of the raw bytes.
4. **Pause / resume** and **clear** the list.
5. **Filter** on decoded fields (e.g. `symbol = EURUSD`).
6. **Saved connections**, like Postman collections: host, port, topics, and for each topic the format, schema and message type. Reopened with one click.
7. **Schema library**: SBE `.xml` and `.proto` files are registered once and reused across connections.

## Non-goals (first version)

- Recording messages to a file and replaying them.
- Exporting to JSON/CSV.
- Publishing messages (PUB side) or other ZeroMQ patterns (REQ/REP, PUSH/PULL, DEALER/ROUTER).
- gRPC and HTTP. These are **not** implemented now, but the architecture must allow for them (see "Extensibility").
- Statistics, sequence checking, comparing messages.
- Detecting the Protobuf type at runtime. The user always chooses the type.

## Anti-goals (things that would make it a failure even if it "works")

- Still having to write Java code or regenerate classes to inspect a new message type. Schemas are loaded at runtime, with no compilation step.
- A UI that freezes, or memory that grows without bound, when the PUB sends many messages per second.
- A message that fails to decode and makes everything disappear or drops the connection. It must stay visible, in hex, with the error.
- Adding gRPC or HTTP requires rewriting the core or the existing UI.

## Constraints

- Language: **Java**. The user's machine has OpenJDK 17, so the target is **Java 17**. This is my call, so the app runs right away; it can move to 21 without changing the design.
- UI: **JavaFX**, the approach the user chose.
- ZeroMQ via **JeroMQ** (pure Java, no native libzmq).
- The machine has no `mvn`, `gradle` or `protoc`. The project must build with a wrapper committed to the repo, and Protobuf decoding must not depend on a `protoc` installed by the user.
- Personal use, desktop, Linux first. Packaging with `jpackage` is nice to have but not required in the first version.

## Approaches considered

| | Approach | Pros | Cons |
|---|---|---|---|
| **A (chosen)** | All-Java desktop app with JavaFX | One language, the user's own. JeroMQ, sbe-tool OTF and protobuf-java are used directly. gRPC (grpc-java) and HTTP (java.net.http) are added the same way. | The UI looks less "modern" than a web UI. |
| B | Web UI (Tauri/Electron) plus a separate Java engine | Nicer UI | Two stacks and two processes, plus an internal protocol between them to maintain. Too much for a personal tool. |
| C | Another language (Rust/Go/TS) | — | Rejected. Outside Java, dynamic SBE decoding from an XML schema is poorly supported, and the user could not easily extend the app. |

The user chose **A**: they want a reliable tool they can extend themselves, and every library needed is Java.

## Decided by the user

- Main use case: SUB to a PUB, observation only.
- Formats: **topic + SBE** or **topic + Protobuf**.
- The message type is **known up front**. The user picks it when configuring the subscription.
- **Framing**: every message is always **two frames**. The first is the topic, the second is the bare payload (SBE or Protobuf). The SBE payload starts directly with the standard message header. The Protobuf payload has no length prefix and no wrapper.
- **High message rates** are expected, so receiving and decoding run on separate threads (details below).
- First-version features are exactly those under "Goals", nothing more.
- Approach A (JavaFX).

## My calls (to be checked)

- **Malformed messages**: a message whose frame count is not 2 is shown with ⚠ and its raw frames in hex.
- **SBE**: decoded with the `sbe-tool` OTF decoder (`uk.co.real_logic.sbe.otf`) from the XML schema. The `templateId` in the header selects the message automatically. The user only picks the schema, plus the byte order if it differs from the schema's.
- **Protobuf**: the user registers `.proto` files (with any imports) and picks the type by its fully qualified name. Decoding uses `DynamicMessage`. To turn `.proto` files into a `Descriptor` without an installed `protoc`, the app either bundles `protoc` (e.g. the per-platform Maven artifact `com.google.protobuf:protoc`) or uses a pure-Java `.proto` parser. A precompiled descriptor set (`.desc`/`.pb`) is also accepted. The builder picks the technique, as long as the user installs nothing.
- **Several topics on one connection**: each subscribed topic has its own row with format, schema and message type. One connection can therefore receive `prices.*` as Protobuf `PriceUpdate` and `trades.*` as another type. If a message matches several rows, the longest prefix wins. If it matches none, it is shown in hex only.
- **Build**: Gradle with the wrapper committed, multi-module project. Dependencies come from Maven Central (checked: the machine can reach it), including JavaFX via the OpenJFX artifacts.
- **Persistence**: JSON files in `~/.endpoint-debugger/` for saved connections and the schema library. The library stores file paths, not copies.
- **Performance pipeline** (the user expects many messages per second):
  - **Receive thread**, one per connection. It only reads frames from JeroMQ, timestamps them and puts them on a bounded queue. It does no decoding.
  - **Decoding** runs on a separate worker pool. Messages keep arrival order, using a local sequence number assigned on receipt.
  - **When the app can't keep up**: if the decode queue is full, new messages are dropped and a **"dropped" counter** shown in the UI goes up. The receive thread must never block. The socket's `RCVHWM` is set explicitly (configurable) and the value in use is shown.
  - **UI**: updated in batches (e.g. every 100 ms), showing msg/s and dropped. While paused, receiving continues and the buffer keeps filling, but the view is frozen.
  - **Memory**: a ring buffer of decoded messages with a configurable limit (default 10,000). The oldest messages are evicted.
  - **Target**: at tens of thousands of msg/s the UI stays responsive and the "dropped" counter is accurate. The builder measures real throughput with a test PUB and reports it.
- **Filter**: simple syntax `field.path <op> value` with operators `=`, `!=`, `contains`, `>`, `<`. Several conditions are combined with AND. A message that failed to decode never matches a field filter. Nothing more elaborate is needed.
- **Several connections open at once**, in tabs, like requests in Postman. It is cheap with this design and is what a Postman-like tool is expected to do.

## Architecture

Gradle modules:

- `core`: the protocol-neutral model.
  - `ProtocolPlugin`: name and configuration form; creates a `Session`.
  - `Session`: `start()`, `stop()`. Produces `CapturedMessage` values: timestamp, metadata such as the topic, raw `byte[]`, and the decode result or error.
  - `PayloadDecoder`: turns `byte[]` plus configuration into a `DecodedNode` (a format-neutral name/value/type tree) or an error.
  - `SchemaLibrary` and `ConnectionStore` (JSON persistence).
  - The message ring buffer and the filter.
- `decoder-sbe`: a `PayloadDecoder` built on sbe-tool OTF.
- `decoder-protobuf`: a `PayloadDecoder` built on `DynamicMessage`.
- `protocol-zeromq`: a SUB `ProtocolPlugin` built on JeroMQ (address, topics, per-topic decoder).
- `app`: the JavaFX UI. It only knows the `core` interfaces. Plugins and decoders register through `ServiceLoader`, so gRPC/HTTP later become new modules, not changes to the UI.

### Extensibility (gRPC, HTTP)

The `core` model must also work for request/response protocols, not just streams. An HTTP or unary gRPC `Session` produces one response message; a gRPC stream produces many. Decoders, Protobuf especially, are reusable by gRPC. Nothing gRPC/HTTP is implemented now, but the interfaces must not assume "SUB only".

### Screen (sketch)

```
┌─ Connections ──────┬─ [ prices-prod ✕ ] [ orders-uat ✕ ] [+] ─────────────────────┐
│ ▸ prices-prod      │ ZeroMQ SUB  tcp://[10.0.0.5]:[5556]              [Connect]   │
│ ▸ orders-uat       │ Topic         Format    Schema            Type               │
│                    │ [prices.EUR]  [SBE ▾]   [market-data.xml] (by templateId)    │
│ ─ Schemas ──────── │ [trades.]     [Proto ▾] [orders.proto]    [com.x.Trade ▾]    │
│ market-data.xml    │ [+ topic]                                                    │
│ orders.proto       │──────────────────────────────────────────────────────────────│
│ [+ Add]            │ Filter: [symbol = EURUSD           ]  ⏸  🗑  42k/s dropped: 0 │
│                    │──────────────────────────────────────────────────────────────│
│                    │ 23:11:04.120  prices.EUR  MarketData   88 B                  │
│                    │ 23:11:04.121  prices.EUR  MarketData   88 B   ◀ selected     │
│                    │ 23:11:04.125  prices.EUR  ⚠ decode err 12 B                  │
│                    │──────────────────────────────────────────────────────────────│
│                    │ ▾ MarketData            │ 00 01 02 03 a1 00 ...              │
│                    │   symbol: "EURUSD"      │ (hex dump)                         │
│                    │   bid: 1.0842           │                                    │
└────────────────────┴──────────────────────────────────────────────────────────────┘
```

## Errors and edge cases

- Unreachable host: ZeroMQ reconnects on its own and reports no error. The UI shows "waiting for messages" and must not look frozen.
- Missing or invalid schema: a clear error on save or connect, not a crash.
- Decode failure: the message stays in the list with ⚠, its raw bytes and the error message.
- Closing a tab or the app: the ZeroMQ socket and context are closed cleanly.

## Testing

- SBE and Protobuf decoders tested with sample schemas and payloads generated in the tests.
- ZeroMQ plugin tested with an in-process JeroMQ PUB on a local port: topics, two-frame framing, malformed messages, the dropped counter under load, and clean stop.
- Filter and ring buffer covered by unit tests.
- UI: at least one guided manual check. Automated UI tests are not required.

## Left to the builder

- The concrete way to turn `.proto` files into a `Descriptor` without an installed protoc (see above).
- JSON library, exact UI layout, visual style.
- Whether and how to package with `jpackage` in the first version.
