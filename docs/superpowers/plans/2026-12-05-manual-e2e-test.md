# Manual E2E Test Kit Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a standalone `manual-test/` folder that holds an SBE schema, a `.proto` file and a Java PUB publisher. The publisher encodes with generated codecs, so the user can check the app end to end by hand.

**Architecture:** `manual-test/` is its own Gradle build, with its own `settings.gradle.kts` and a copy of the wrapper.
- Build-time codegen: a `JavaExec` task runs SbeTool, and an `Exec` task runs the bundled protoc artifact.
- Both write into `build/generated/`, which is added to the main source set.
- A single `ManualPublisher` main class sends two frames per message, topic then payload.

**Tech Stack:** Java 17, Gradle 9.9.3 wrapper, sbe-tool 1.42.1 (codegen and Agrona runtime), protobuf-java 4.36.2 with protoc 4.36.2, jeromq 0.6.0.

**Spec:** `docs/superpowers/specs/2026-12-05-manual-e2e-test-design.md`

## Global Constraints

- `manual-test/` must not be included in the root `settings.gradle.kts`, and must not depend on any app module.
- No protoc install is required; protoc comes from `com.google.protobuf:protoc:4.36.2:<classifier>@exe`.
- Framing is exactly two frames: the topic (UTF-8), then the bare payload. The SBE payload starts with the standard message header.
- Topics are `md.quote.<SYMBOL>` and `orders.<SYMBOL>`. Defaults: `--port 5557`, `--rate 10`.
- Values are deterministic: they are a function of the sequence number only, as documented in the README.
- Agrona on Java 17 needs `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, both for the SbeTool `JavaExec` task and for `run`.

## Review Focus

- Payloads must decode in the **app**, not only with the generated decoders. The SBE `templateId`/`schemaId` and the Protobuf type name `manualtest.Order` must match what the README tells the user to enter.
- `order.proto` imports `google/protobuf/timestamp.proto`. The app must resolve it with its bundled well-known-type includes.
- Ctrl-C closes the socket and the context cleanly.
- A port already in use gives a clear error message, not a stack trace.

---

### Task 1: Standalone build, schemas, codegen

**Files:**
- Create: `manual-test/settings.gradle.kts`
- Create: `manual-test/build.gradle.kts`
- Create: `manual-test/gradlew`, `manual-test/gradlew.bat` and `manual-test/gradle/wrapper/*`, all copied from the root
- Create: `manual-test/schemas/quote.xml`
- Create: `manual-test/schemas/order.proto`

**What the schemas contain:**
- `quote.xml`:
  - package `manualtest.sbe`, schema id 7, version 1, little-endian, standard `messageHeader`;
  - enum `Side` (BUY=0, SELL=1);
  - message `Quote` (id 1) with fields `quoteId` uint64, `symbol` char[6], `bid` double, `ask` double, `bidSize` int32, `askSize` int32 and `side` Side;
  - group `levels` (`price` double, `size` int32);
  - varData `venue`.
- `order.proto`:
  - proto3, `package manualtest`, `java_package = "com.manualtest.proto"`, `java_multiple_files = true`;
  - enum `OrderSide` with `ORDER_SIDE_UNSPECIFIED`, `BUY` and `SELL`;
  - message `Party` with `id` and `name`;
  - message `Order` with `order_id` uint64, `symbol`, `side`, `price` double, `quantity` int64, `trader` Party, `tags` repeated string and `created_at` google.protobuf.Timestamp.

- [ ] **Step 1:** Create the files.
- [ ] **Step 2:** Run `cd manual-test && ./gradlew compileJava`. Expected: BUILD SUCCESSFUL, with generated `manualtest/sbe/QuoteEncoder.java` and `com/manualtest/proto/Order.java` under `build/generated/`.
- [ ] **Step 3:** Commit: `feat(manual-test): standalone build, schemas, codegen`.

### Task 2: ManualPublisher

**Files:**
- Create: `manual-test/src/main/java/manualtest/ManualPublisher.java`

**Interfaces:**
- `main(String[] args)` takes `--port` and `--rate`. A bad argument prints usage and exits with code 2.
- Sending:
  - Even sequence numbers send a Quote on `md.quote.<sym>`.
  - Odd sequence numbers send an Order on `orders.<sym>`.
  - The symbol cycles through `EURUSD`, `GBPUSD`, `USDJPY`.
- Values, with i = the sequence number:
  - Quote:
    - `quoteId=i`;
    - `bid=1.0842+(i%100)*0.0001`;
    - `ask=bid+0.0002`;
    - `bidSize=1_000_000`, `askSize=2_000_000`;
    - side BUY if i%4==0, else SELL;
    - 2 levels: (bid, 500_000) and (bid−0.0001, 750_000);
    - venue `"LMAX"`.
  - Order:
    - `orderId=i`;
    - `price=1.0850`;
    - `quantity=100_000*(i%5+1)`;
    - trader `{id:"T42", name:"Mario Rossi"}`;
    - tags `["manual","e2e"]`;
    - `createdAt` = now;
    - side BUY when i%4==1, else SELL.
- Every `rate` messages (about once a second), print one line with the last Quote and the last Order sent.
- A port already in use prints `error: port <p> already in use` and exits with code 1.

- [ ] **Step 1:** Implement the publisher.
- [ ] **Step 2:** Verify end to end. Start the publisher, then run a scratch subscriber outside the repo that decodes with the app's own `SbeDecoderFactory` and `ProtobufDecoderFactory` jars.
  - Expected: Quote and Order trees with the values above.
  - Expected: Ctrl-C prints `stopped`.
- [ ] **Step 3:** Commit: `feat(manual-test): PUB publisher with generated codecs`.

### Task 3: README

**Files:**
- Create: `manual-test/README.md`
- Modify: the root `README.md` gets one line pointing to `manual-test/`.

The README covers:
- the commands;
- the schema registrations in the app (`quote.xml` as SBE; `order.proto` as Protobuf, type `manualtest.Order`);
- the bindings (`md.quote.` → SBE, `orders.` → Protobuf);
- a checklist of the expected values, filters to try (`symbol = GBPUSD`, `quantity > 300000`), pause and save/reopen.

- [ ] **Step 1:** Write the README.
- [ ] **Step 2:** Commit: `docs(manual-test): README and checklist`.
