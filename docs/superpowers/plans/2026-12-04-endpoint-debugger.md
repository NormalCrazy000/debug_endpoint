# Endpoint Debugger Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Postman-like JavaFX desktop app that subscribes to a ZeroMQ PUB and shows SBE/Protobuf messages decoded live, built so gRPC/HTTP can be added later as new modules.

**Architecture:** Gradle multi-module project. `core` holds the protocol-neutral model: decoded tree, the capture pipeline (receive → bounded queue → decode pool → ordered ring buffer), the filter and JSON persistence. Decoders (`decoder-sbe`, `decoder-protobuf`) and protocols (`protocol-zeromq`) are plugins found via `ServiceLoader`. `app` is the JavaFX UI and only knows `core` interfaces.

**Tech Stack:** Java 17, Gradle 9.9.3 (wrapper), JavaFX 21.0.13 (`org.openjfx.javafxplugin` 0.1.0), JeroMQ 0.6.0, sbe-tool 1.42.1 (OTF decoder), protobuf-java 4.36.2 + bundled `com.google.protobuf:protoc` 4.36.2, Jackson 2.23.0, JUnit 6.1.3, AssertJ 3.27.7.

**Spec:** `docs/superpowers/specs/2026-12-04-endpoint-debugger-design.md`

## Global Constraints

- Target and toolchain: **Java 17** (`options.release = 17`). No feature that needs Java 21.
- The project builds with `./gradlew` only. No installed `mvn`, `gradle` or `protoc` may be required, for the build or at runtime.
- Base package: `com.endpointdebugger`. Non-modular jars (no `module-info.java`). Plugins are registered via `META-INF/services`.
- ZeroMQ via JeroMQ only (no native libzmq).
- Every ZeroMQ message is two frames: topic, then bare payload. Any other frame count is shown with ⚠ and the raw frames in hex. It never drops the connection.
- The receive thread must never block on decoding or on the UI. When the decode queue is full, messages are dropped and counted.
- Ring buffer default: **10,000** messages, configurable. UI refresh every **100 ms**.
- Persistence: JSON in `~/.endpoint-debugger/` (`connections.json`, `schemas.json`). The schema library stores paths, not copies.
- Schemas are loaded at runtime. Inspecting a new message type never needs a compilation step.
- gRPC/HTTP are not implemented, but no `core` interface may assume "SUB only".

## Review Focus

1. **Registered schema file later moved or deleted.** Connect must show "schema file not found: <path>", not throw an unhandled exception. Test: Task 3, `DecoderRegistryTest.missingSchemaFileFailsWithPath`.
2. **Truncated or garbage SBE payload** (shorter than the header, or than the block length). Must become a ⚠ message with an error, not an exception that kills a decode worker. Test: Task 5, `SbeDecoderTest.truncatedPayloadFails`, `SbeDecoderTest.unknownTemplateIdFails`.
3. **`.proto` with imports** from the same directory, plus precompiled `.desc` sets. Users' real schemas always import things. Test: Task 6, `ProtobufDecoderTest.resolvesImportsFromSameDirectory`, `ProtobufDecoderTest.loadsDescriptorSet`.
4. **Half-typed filter** while the user is typing (e.g. `symbol =`). Must not crash, and must keep the previous filter active. Test: Task 2, `MessageFilterTest.incompleteExpressionThrowsSyntaxError`; Task 9, `CaptureControllerTest.invalidFilterKeepsPreviousFilter`.
5. **Closing a tab while messages are flooding in.** All threads stop and the socket closes within 1 s. Test: Task 7, `ZmqSubSessionTest.closeUnderLoadStopsQuickly`.

Also covered: corrupt `connections.json` (Task 4, `ConnectionStoreTest.corruptFileIsSetAsideAndStoreStartsEmpty`) and empty-topic subscription routing (Task 3, `DecoderRouterTest.emptyTopicMatchesEverythingButLongestPrefixWins`).

---

## File Structure

```
settings.gradle.kts, build.gradle.kts, gradle/ (wrapper), gradlew, gradlew.bat, .gitignore
samples/market-data.xml                 # SBE sample schema (tests + demo)
samples/proto/common.proto, trade.proto # Protobuf sample schemas (trade imports common)
core/src/main/java/com/endpointdebugger/core/
  model/   DecodedNode, DecodeResult, RawMessage, CapturedMessage, DecoderConfig, TopicBinding, ConnectionConfig
  decode/  PayloadDecoder, DecoderFactory, DecoderRegistry, DecoderRouter, SchemaException
  protocol/ProtocolPlugin, Session, ProtocolRegistry
  capture/ MessageBuffer, CapturePipeline
  filter/  MessageFilter, FilterSyntaxException
  store/   AppPaths, JsonFiles, SchemaEntry, SchemaLibrary, ConnectionStore
decoder-sbe/      SbeDecoderFactory, SbeDecoder, TreeBuildingTokenListener
decoder-protobuf/ ProtobufDecoderFactory, ProtobufDecoder, DescriptorLoader, ProtocRunner
protocol-zeromq/  ZmqSubPlugin, ZmqSubSession
demo-publisher/   DemoPublisher (main), SamplePayloads
app/              EndpointDebuggerApp, CaptureController, ViewSnapshot, HexDump, ui/MainView, ui/ConnectionTab, ui/BindingsEditor, ui/Sidebar
```

Each module's tests live in `<module>/src/test/java/<same package>`.

---

### Task 1: Gradle scaffold and core model

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `.gitignore`, the Gradle wrapper files, `core/build.gradle.kts`
- Create: `core/src/main/java/com/endpointdebugger/core/model/{DecodedNode,DecodeResult,RawMessage,CapturedMessage,DecoderConfig,TopicBinding,ConnectionConfig}.java`
- Test: `core/src/test/java/com/endpointdebugger/core/model/DecodedNodeTest.java`

**Interfaces:**
- Produces:
  - `record DecodedNode(String name, String type, String value, List<DecodedNode> children)` with `static DecodedNode leaf(String name, String type, String value)`, `static DecodedNode group(String name, String type, List<DecodedNode> children)` (value `null`), and `List<DecodedNode> findAll(String dottedPath)`.
  - `sealed interface DecodeResult` with `record Ok(String typeName, DecodedNode root)` and `record Failed(String error)`.
  - `record RawMessage(long seq, Instant receivedAt, String key, List<byte[]> frames, String framingError)` (`framingError` is `null` when well formed) and `byte[] payload()`, which returns the last frame, or `null` if `framingError != null`.
  - `record CapturedMessage(long seq, Instant receivedAt, String key, List<byte[]> frames, DecodeResult result)` and `int payloadSize()`, the byte length of the last frame.
  - `record DecoderConfig(String format, String schemaPath, String messageType, Map<String,String> options)`. `messageType` is `null` for SBE.
  - `record TopicBinding(String topic, DecoderConfig decoder)`.
  - `record ConnectionConfig(String name, String protocol, String host, int port, List<TopicBinding> bindings, Map<String,String> options)`.

- [ ] **Step 1: Bootstrap the wrapper.** Download `https://services.gradle.org/distributions/gradle-9.9.3-bin.zip` into the scratchpad, unzip it, and run `<unzipped>/bin/gradle wrapper --gradle-version 9.9.3` in the repo root. Then write `settings.gradle.kts` including `core`, `decoder-sbe`, `decoder-protobuf`, `protocol-zeromq`, `demo-publisher`, `app`. In the root `build.gradle.kts`, every subproject applies `java-library`, sets `options.release = 17`, uses `mavenCentral()`, and adds JUnit BOM 6.1.3 (`junit-jupiter` and `junit-platform-launcher` runtime) and AssertJ 3.27.7 for tests with `useJUnitPlatform()`. Put all versions in `gradle/libs.versions.toml`. `.gitignore`: `build/`, `.gradle/`, `*.iml`, `.idea/`.

- [ ] **Step 2: Write the failing test** `DecodedNodeTest`:

```java
DecodedNode root = DecodedNode.group("MarketData", "message", List.of(
    DecodedNode.leaf("symbol", "char[6]", "EURUSD"),
    DecodedNode.group("levels", "group", List.of(
        DecodedNode.group("[0]", "entry", List.of(DecodedNode.leaf("price", "double", "1.1"))),
        DecodedNode.group("[1]", "entry", List.of(DecodedNode.leaf("price", "double", "1.2")))))));

@Test void findsDirectChild()            { assertThat(root.findAll("symbol")).extracting(DecodedNode::value).containsExactly("EURUSD"); }
@Test void indexNodesAreTransparent()    { assertThat(root.findAll("levels.price")).extracting(DecodedNode::value).containsExactly("1.1", "1.2"); }
@Test void unknownPathIsEmpty()          { assertThat(root.findAll("nope.x")).isEmpty(); }
@Test void rawMessagePayloadIsLastFrame(){ assertThat(new RawMessage(1, Instant.EPOCH, "t", List.of("t".getBytes(), new byte[]{9}), null).payload()).containsExactly(9); }
@Test void malformedRawMessageHasNoPayload(){ assertThat(new RawMessage(1, Instant.EPOCH, "t", List.of(new byte[]{1}), "expected 2 frames, got 1").payload()).isNull(); }
```

- [ ] **Step 3: Run it and check that it fails.** Run: `./gradlew :core:test`. Expected: compilation failure (types missing).

- [ ] **Step 4: Implement the model records.** Path rule for `findAll`: split on `.`. Each segment matches children by exact name, and children whose name starts with `[` are descended into transparently (repeated-group entries). Records copy incoming lists with `List.copyOf` and maps with `Map.copyOf`, treating `null` as empty.

- [ ] **Step 5: Run the tests and check that they pass.** Run: `./gradlew :core:test`. Expected: `BUILD SUCCESSFUL`, 5 tests passed.

- [ ] **Step 6: Commit.** `git add -A && git commit -m "build: gradle scaffold and core model"`

---

### Task 2: Message filter

**Files:**
- Create: `core/src/main/java/com/endpointdebugger/core/filter/{MessageFilter,FilterSyntaxException}.java`
- Test: `core/src/test/java/com/endpointdebugger/core/filter/MessageFilterTest.java`

**Interfaces:**
- Consumes: `CapturedMessage`, `DecodeResult`, `DecodedNode.findAll` (Task 1).
- Produces: `static MessageFilter MessageFilter.parse(String expr) throws FilterSyntaxException`, `boolean test(CapturedMessage m)`, `static final MessageFilter MATCH_ALL`. `FilterSyntaxException extends Exception` (checked).

Grammar: `cond (AND cond)*`. `AND` is case-insensitive. `cond := path op value`, with `op ∈ {=, !=, contains, >, <}` (`contains` is case-insensitive as a word). `value` is a bare token or `"double quoted"`. A blank expression means `MATCH_ALL`. Semantics: a condition holds if **any** node from `root.findAll(path)` satisfies it. `=`/`!=` compare numerically when both sides parse as `double`, otherwise as exact strings. `>`/`<` are numeric only; a non-numeric value means false. `contains` is a substring test. A `Failed` message matches only `MATCH_ALL`.

- [ ] **Step 1: Write the failing tests** (build messages with a small helper `ok(DecodedNode...)` and `failed()`):

```java
@Test void blankMatchesEverything()           -> parse("  ").test(failed()) is true
@Test void equalsString()                     -> "symbol = EURUSD" matches symbol=EURUSD, not symbol=GBPUSD
@Test void equalsNumericIgnoresFormatting()   -> "bid = 1.0842" matches bid="1.08420"
@Test void notEquals()                        -> "symbol != EURUSD" matches GBPUSD only
@Test void greaterAndLess()                   -> "qty > 10 AND qty < 20" matches 15, not 25, not "abc"
@Test void containsAndQuotedValue()           -> "note contains \"big order\"" matches note="a big order here"
@Test void anyRepeatedEntryMatches()          -> "levels.price > 1.15" matches levels [1.1, 1.2]
@Test void failedMessageNeverMatchesFieldFilter() -> "symbol = EURUSD" on failed() is false
@Test void incompleteExpressionThrowsSyntaxError() -> assertThatThrownBy(() -> parse("symbol =")).isInstanceOf(FilterSyntaxException.class).hasMessageContaining("value")
@Test void unknownOperatorThrows()            -> parse("symbol ~ x") throws FilterSyntaxException with message containing "operator"
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :core:test --tests '*MessageFilterTest'`. Expected: compilation failure.
- [ ] **Step 3: Implement `MessageFilter`** with a small hand-written tokenizer (bare words, quoted strings, operators `!=` `=` `>` `<`). No parser library.
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 10 tests passed.
- [ ] **Step 5: Commit.** `git commit -am "feat(core): message filter"` (add new files first).

---

### Task 3: Decoder SPI, protocol SPI, router, ring buffer, capture pipeline

**Files:**
- Create: `core/.../decode/{PayloadDecoder,DecoderFactory,DecoderRegistry,DecoderRouter,SchemaException}.java`, `core/.../protocol/{ProtocolPlugin,Session,ProtocolRegistry}.java`, `core/.../capture/{MessageBuffer,CapturePipeline}.java`
- Test: `core/src/test/java/com/endpointdebugger/core/decode/{DecoderRegistryTest,DecoderRouterTest}.java`, `core/src/test/java/com/endpointdebugger/core/capture/{MessageBufferTest,CapturePipelineTest}.java`

**Interfaces:**
- Consumes: the Task 1 model.
- Produces:
  - `interface PayloadDecoder { DecodeResult decode(byte[] payload); }`. It must not throw for bad input (return `Failed`).
  - `interface DecoderFactory { String format(); PayloadDecoder create(DecoderConfig cfg) throws SchemaException; List<String> messageTypes(Path schema) throws SchemaException; }`
  - `class SchemaException extends Exception` (message plus optional cause).
  - `final class DecoderRegistry`: `DecoderRegistry(List<DecoderFactory>)`, `static DecoderRegistry loadFromServiceLoader()`, `Set<String> formats()`, `PayloadDecoder create(DecoderConfig) throws SchemaException`, `List<String> messageTypes(String format, String schemaPath) throws SchemaException`. Before delegating, `create` and `messageTypes` check `Files.isRegularFile(path)` and otherwise throw `SchemaException("schema file not found: " + path)`. An unknown format throws `SchemaException("unknown format: " + f)`.
  - `final class DecoderRouter`: `DecoderRouter(List<TopicBinding>, DecoderRegistry) throws SchemaException` builds all decoders eagerly. `DecodeResult decode(RawMessage)`: if `framingError != null` it returns `Failed(framingError)`. Otherwise the longest `topic` that is a prefix of `key` wins (`""` matches all). With no match it returns `Failed("no decoder bound for topic '" + key + "'")`. Any `RuntimeException` from a decoder becomes `Failed(e.toString())`.
  - `interface ProtocolPlugin { String id(); String displayName(); Session open(ConnectionConfig cfg, Consumer<RawMessage> sink); }`
  - `interface Session extends AutoCloseable { void start(); void close(); long framesReceived(); Map<String,String> info(); }`. `close()` declares no checked exception. `info()` holds display facts such as endpoint and RCVHWM.
  - `final class ProtocolRegistry`: `ProtocolRegistry(List<ProtocolPlugin>)`, `static loadFromServiceLoader()`, `List<ProtocolPlugin> all()`, `ProtocolPlugin get(String id)` (throws `IllegalArgumentException` if unknown).
  - `final class MessageBuffer` (thread-safe): `MessageBuffer(int capacity)`, `void add(CapturedMessage)`, `List<CapturedMessage> snapshot()` (oldest first), `void clear()`, `int size()`. When full, the oldest is evicted. `static final int DEFAULT_CAPACITY = 10_000`.
  - `final class CapturePipeline implements AutoCloseable`: `CapturePipeline(DecoderRouter router, ExecutorService decodePool, int queueCapacity, MessageBuffer buffer)`, `void submit(RawMessage)`, `int drain()`, `void start()` (schedules `drain()` every 20 ms on its own daemon thread), `long received()`, `long dropped()`, `void close()` (stops the scheduler and shuts the pool down). `static final int DEFAULT_QUEUE_CAPACITY = 50_000`.

Pipeline algorithm (the ordering is not obvious from the signatures):

```
pending: ArrayBlockingQueue<Future<CapturedMessage>>(queueCapacity)
submit(raw):   // called from ONE receive thread only, never blocks
  received++
  if pending.remainingCapacity() == 0: dropped++; return
  pending.add(decodePool.submit(() -> new CapturedMessage(raw..., router.decode(raw))))
drain():       // single drainer
  while (head = pending.peek()) != null && head.isDone(): pending.poll(); buffer.add(head.get())
```

- [ ] **Step 1: Write the failing tests.**

```java
// DecoderRegistryTest (with a fake DecoderFactory "fake")
@Test void missingSchemaFileFailsWithPath() -> create(new DecoderConfig("fake", "/no/such.xml", null, Map.of())) throws SchemaException with message "schema file not found: /no/such.xml"
@Test void unknownFormatFails()             -> format "zzz" on an existing temp file throws "unknown format: zzz"

// DecoderRouterTest (fake decoders return Ok(typeName = their binding topic, leaf))
@Test void emptyTopicMatchesEverythingButLongestPrefixWins() -> bindings "", "prices.", "prices.EUR": key "prices.EURUSD" -> "prices.EUR"; "prices.GBP" -> "prices."; "other" -> ""
@Test void noMatchFails()          -> only "prices.": key "trades.x" -> Failed("no decoder bound for topic 'trades.x'")
@Test void framingErrorPassesThrough() -> RawMessage with framingError "expected 2 frames, got 3" -> Failed with that text, decoder never called
@Test void decoderExceptionBecomesFailed() -> decoder throws IllegalStateException("boom") -> Failed whose error contains "boom"

// MessageBufferTest
@Test void evictsOldestWhenFull()  -> capacity 3, add seq 1..5 -> snapshot seqs [3,4,5]
@Test void clearEmpties()

// CapturePipelineTest
@Test void preservesArrivalOrderWithParallelDecoding() -> 4-thread pool, decoder sleeps random 0-3 ms; submit 500; drain until buffer has 500; seqs strictly ascending 1..500
@Test void dropsAndCountsWhenQueueFull() -> 1-thread pool, decoder blocks on a latch; queueCapacity 10; submit 25 -> dropped()==15, received()==25; release latch, drain -> buffer.size()==10
@Test void submitNeverBlocks() -> same blocked setup, 100_000 submits complete in < 1 s
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :core:test`. Expected: compilation failure.
- [ ] **Step 3: Implement the SPIs, registries, router, buffer and pipeline** with the signatures above. `MessageBuffer` uses an `ArrayDeque` guarded by `synchronized`.
- [ ] **Step 4: Run the tests and check that they pass.** `./gradlew :core:test`. Expected: all pass.
- [ ] **Step 5: Commit.** `git commit -m "feat(core): decoder/protocol SPI, router, capture pipeline"`

---

### Task 4: Persistence (schema library and saved connections)

**Files:**
- Modify: `core/build.gradle.kts` (add `com.fasterxml.jackson.core:jackson-databind:2.23.0`)
- Create: `core/.../store/{AppPaths,JsonFiles,SchemaEntry,SchemaLibrary,ConnectionStore}.java`
- Test: `core/src/test/java/com/endpointdebugger/core/store/{SchemaLibraryTest,ConnectionStoreTest}.java`

**Interfaces:**
- Consumes: `ConnectionConfig`, `TopicBinding`, `DecoderConfig` (Task 1).
- Produces:
  - `AppPaths.defaultDir()` returns `Path.of(System.getProperty("user.home"), ".endpoint-debugger")`.
  - `record SchemaEntry(String name, String format, String path)`.
  - `SchemaLibrary(Path baseDir)`: `List<SchemaEntry> list()`, `void add(SchemaEntry)` (replaces an entry with the same name), `void remove(String name)`. Persists to `baseDir/schemas.json`.
  - `ConnectionStore(Path baseDir)`: `List<ConnectionConfig> list()`, `void save(ConnectionConfig)` (replaces by name), `void delete(String name)`. Persists to `baseDir/connections.json`.
  - `JsonFiles` is a shared helper for read-list / write-list. Writes go to a temp file and then an atomic move. On a parse error on read, it renames the file to `<file>.corrupt-<epochMillis>` and returns an empty list.

- [ ] **Step 1: Write the failing tests** (using `@TempDir`):

```java
@Test void savedConnectionRoundTrips()  -> save a ConnectionConfig with 2 bindings and options {"rcvHwm":"100000"}; new ConnectionStore(dir).list() equals [that config]
@Test void saveReplacesByName()         -> save "a"(port 1) then "a"(port 2) -> list has one, port 2
@Test void deleteRemoves()
@Test void corruptFileIsSetAsideAndStoreStartsEmpty() -> write "{not json" to connections.json -> list() is empty and dir contains a file starting with "connections.json.corrupt-"
@Test void schemaLibraryAddReplaceRemove()
@Test void missingDirIsCreatedOnFirstWrite()
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :core:test --tests '*store*'`. Expected: compilation failure.
- [ ] **Step 3: Implement the store classes.** Jackson record support needs no annotations. Pretty-print the JSON so users can edit it by hand.
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 6 passed.
- [ ] **Step 5: Commit.** `git commit -m "feat(core): JSON persistence for connections and schemas"`

---

### Task 5: SBE decoder

**Files:**
- Create: `samples/market-data.xml`
- Create: `decoder-sbe/build.gradle.kts` (deps: `project(":core")`, `uk.co.real-logic:sbe-tool:1.42.1`; test resources `srcDir(rootProject.file("samples"))`)
- Create: `decoder-sbe/src/main/java/com/endpointdebugger/decoder/sbe/{SbeDecoderFactory,SbeDecoder,TreeBuildingTokenListener}.java`
- Create: `decoder-sbe/src/main/resources/META-INF/services/com.endpointdebugger.core.decode.DecoderFactory`
- Test: `decoder-sbe/src/test/java/com/endpointdebugger/decoder/sbe/SbeDecoderTest.java`

**Interfaces:**
- Consumes: `DecoderFactory`, `PayloadDecoder`, `DecodeResult`, `DecodedNode`, `SchemaException` (Tasks 1, 3).
- Produces: `SbeDecoderFactory.format()` returns `"sbe"`. `messageTypes(schema)` returns the message names, informational only. `SbeDecoder(Path schema) throws SchemaException`.

`samples/market-data.xml`: schema id 1, version 0, `byteOrder="littleEndian"`, standard `messageHeader` composite (blockLength, templateId, schemaId, version, all `uint16`). Message `MarketData` id 1 with fields `symbol` (char[6]), `bid` (double), `ask` (double), `side` (enum `Side`: BUY=0, SELL=1, uint8), and repeating group `levels` (`groupSizeEncoding`: blockLength uint16, numInGroup uint16) with fields `price` (double), `qty` (int64). Message `Heartbeat` id 2 with a single `ts` (int64).

API to use (verified against sbe-tool 1.42.1): `uk.co.real_logic.sbe.xml.XmlSchemaParser.parse(InputStream, ParserOptions.DEFAULT)`, `new uk.co.real_logic.sbe.xml.IrGenerator().generate(schema)`, `Ir.headerStructure()`, `Ir.getMessage(long templateId)` (returns `null` if unknown), `new OtfHeaderDecoder(headerStructure)` with `encodedLength()`, `getTemplateId/getBlockLength/getSchemaVersion(DirectBuffer, int)`, and `OtfMessageDecoder.decode(buffer, offset + headerLength, actingVersion, blockLength, tokens, listener)`. Byte order comes from the schema (OTF reads it from the IR tokens), so the spec's "byte order override" option is dropped. Any `RuntimeException` during decoding becomes `Failed`.

`TreeBuildingTokenListener implements TokenListener` builds a `DecodedNode` tree with a stack:
- `onBeginMessage` → root group (name = message name, type `"message"`).
- `onEncoding` → leaf. For char arrays the value is the string with trailing NULs trimmed. The type is the primitive type name (`double`, `char[6]`…).
- `onEnum` → leaf with the matching valid-value name (or `"UNKNOWN(<raw>)"`).
- `onBitSet` → leaf listing the set choices comma-separated.
- `onBeginComposite`/`onEndComposite` → nested group.
- `onBeginGroup`/`onEndGroup` → a group node for the repeating group on the first entry, and an `[i]` entry child per entry.
- `onVarData` → leaf (UTF-8 string if the encoding's characterEncoding is set, otherwise hex).

- [ ] **Step 1: Write the failing tests.** The helper `marketDataBytes()` builds the payload with a little-endian `ByteBuffer`: header (blockLength=23, templateId=1, schemaId=1, version=0), then `EURUSD`, bid 1.0842, ask 1.0844, side 1, then the group header (blockLength=16, numInGroup=2) and entries (1.08, 100) and (1.09, 200). The test must assert the block length matches the schema's computed block length; adjust the constant if the schema adds padding.

```java
@Test void decodesFixedFieldsByTemplateId() -> Ok, typeName "MarketData", root.findAll("symbol") value "EURUSD", "bid" "1.0842", "side" "SELL"
@Test void decodesRepeatingGroup()          -> root.findAll("levels.price") values ["1.08","1.09"], "levels.qty" ["100","200"]
@Test void selectsSecondMessageByTemplateId()-> Heartbeat payload -> typeName "Heartbeat"
@Test void unknownTemplateIdFails()          -> templateId 99 -> Failed containing "unknown templateId 99"
@Test void truncatedPayloadFails()           -> first 5 bytes only, and header + 3 bytes -> both Failed, no exception
@Test void invalidSchemaFailsAtCreate()      -> temp file "<xml/>" -> new SbeDecoderFactory().create(...) throws SchemaException
@Test void registeredViaServiceLoader()      -> DecoderRegistry.loadFromServiceLoader().formats() contains "sbe"
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :decoder-sbe:test`. Expected: compilation failure.
- [ ] **Step 3: Implement `SbeDecoderFactory`, `SbeDecoder` and `TreeBuildingTokenListener`.** Before calling OTF, check `payload.length >= headerLength` and `payload.length >= headerLength + blockLength`. If either check fails, return `Failed("truncated: ...")`.
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 7 passed.
- [ ] **Step 5: Commit.** `git commit -m "feat(sbe): OTF-based SBE decoder"`

---

### Task 6: Protobuf decoder with bundled protoc

**Files:**
- Create: `samples/proto/common.proto` (`package sample.common; message Money { string currency = 1; double amount = 2; }`), `samples/proto/trade.proto` (`package sample; import "common.proto"; enum Side { SIDE_UNSPECIFIED = 0; BUY = 1; SELL = 2; } message Trade { string symbol = 1; double price = 2; int64 qty = 3; Side side = 4; repeated Fill fills = 5; sample.common.Money fee = 6; bytes raw = 7; message Fill { double price = 1; int64 qty = 2; } }`)
- Create: `decoder-protobuf/build.gradle.kts`
- Create: `decoder-protobuf/src/main/java/com/endpointdebugger/decoder/protobuf/{ProtobufDecoderFactory,ProtobufDecoder,DescriptorLoader,ProtocRunner}.java` and its `META-INF/services` entry
- Test: `decoder-protobuf/src/test/java/com/endpointdebugger/decoder/protobuf/{ProtobufDecoderTest,ProtocRunnerTest}.java`

**Interfaces:**
- Consumes: the decoder SPI (Task 3).
- Produces:
  - `ProtobufDecoderFactory.format()` returns `"protobuf"`. `messageTypes(schema)` returns all message full names, nested included (e.g. `sample.Trade`, `sample.Trade.Fill`, `sample.common.Money`).
  - `DescriptorLoader.load(Path schema) throws SchemaException` returns `Map<String, Descriptors.Descriptor>`. `.desc`/`.pb` files are parsed as a `FileDescriptorSet`. Anything else goes through `ProtocRunner`.
  - `ProtocRunner.compile(Path protoFile) throws SchemaException` returns a `FileDescriptorSet`. It runs `protoc --include_imports --descriptor_set_out=<tmp> -I<protoFile.parent> <protoFile.fileName>`. On a non-zero exit it throws `SchemaException` with stderr.
  - `ProtocRunner.locate()` returns a `Path`. Order: the `ENDPOINT_DEBUGGER_PROTOC` env var, then the `endpointdebugger.protoc` system property, then the bundled classpath resource `/protoc/protoc`. The bundled binary is extracted once to `AppPaths.defaultDir().resolve("bin/protoc-4.36.2")` and marked executable.

Gradle bundling: a `protocExe` configuration depends on `com.google.protobuf:protoc:4.36.2:<classifier>@exe`. The classifier is derived from the build host (`os.name`/`os.arch` → `linux-x86_64`, `linux-aarch_64`, `osx-x86_64`, `osx-aarch_64`, `windows-x86_64`). A `Sync` task copies it to `build/generated/protoc/protoc/protoc`, and that directory is added to `sourceSets.main.resources`.

`ProtobufDecoder(Descriptor type)`: `DynamicMessage.parseFrom(type, bytes)`, with `InvalidProtocolBufferException` mapped to `Failed`. Tree: walk `type.getFields()` in declaration order.
- Repeated fields → group with `[i]` entries.
- Message fields only when `hasField`.
- Scalars always, so proto3 defaults are visible.
- Enums by value name.
- `bytes` as hex.
- Unknown fields → one leaf `"(unknown fields)"` with `UnknownFieldSet.toString()` when non-empty.
- `typeName` = the type's full name.
- Build `FileDescriptor`s in dependency order with `FileDescriptor.buildFrom(proto, deps)`.

- [ ] **Step 1: Write the failing tests.**

```java
@Test void bundledProtocIsLocatedAndRuns()          -> ProtocRunner.compile(samples trade.proto) returns a set containing "trade.proto" and "common.proto"
@Test void resolvesImportsFromSameDirectory()       -> messageTypes(trade.proto) contains "sample.Trade", "sample.Trade.Fill", "sample.common.Money"
@Test void decodesAllFieldKinds()                   -> build a sample.Trade DynamicMessage (symbol EURUSD, price 1.5, qty 7, side SELL, 2 fills, fee EUR 0.1, raw {0x0a,0xff}); decode -> typeName "sample.Trade"; findAll("side")="SELL"; findAll("fills.qty") 2 values; findAll("fee.currency")="EUR"; findAll("raw")="0a ff"
@Test void proto3DefaultsAreShown()                 -> empty payload decodes Ok; findAll("qty") value "0"
@Test void garbagePayloadFails()                    -> bytes {(byte)0xff,(byte)0xff,(byte)0xff} -> Failed, no exception
@Test void loadsDescriptorSet()                     -> write ProtocRunner.compile(...) bytes to a temp "x.desc"; DescriptorLoader.load(x.desc) contains "sample.Trade"
@Test void syntaxErrorReportsProtocMessage()        -> temp "bad.proto" with "message {" -> SchemaException whose message contains "bad.proto"
@Test void unknownTypeFailsAtCreate()               -> messageType "sample.Nope" -> SchemaException containing "sample.Nope"
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :decoder-protobuf:test`. Expected: compilation failure.
- [ ] **Step 3: Implement the Gradle bundling, `ProtocRunner`, `DescriptorLoader`, `ProtobufDecoder` and `ProtobufDecoderFactory`.**
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 8 passed. Confirm with `which protoc` (no output) that no system protoc was used.
- [ ] **Step 5: Commit.** `git commit -m "feat(protobuf): dynamic protobuf decoder with bundled protoc"`

---

### Task 7: ZeroMQ SUB protocol plugin

**Files:**
- Create: `protocol-zeromq/build.gradle.kts` (deps: `project(":core")`, `org.zeromq:jeromq:0.6.0`)
- Create: `protocol-zeromq/src/main/java/com/endpointdebugger/protocol/zeromq/{ZmqSubPlugin,ZmqSubSession}.java` and its `META-INF/services/com.endpointdebugger.core.protocol.ProtocolPlugin` entry
- Test: `protocol-zeromq/src/test/java/com/endpointdebugger/protocol/zeromq/ZmqSubSessionTest.java`

**Interfaces:**
- Consumes: `ProtocolPlugin`, `Session`, `RawMessage`, `ConnectionConfig` (Tasks 1, 3).
- Produces: `ZmqSubPlugin` with `id()` = `"zeromq-sub"` and `displayName()` = `"ZeroMQ SUB"`. `ZmqSubSession`:
  - creates its own `ZContext` and a `SUB` socket;
  - sets `RCVHWM` from `options.rcvHwm` (default **100_000**) and a receive timeout of 100 ms;
  - connects to `tcp://host:port` and subscribes to each binding's topic as UTF-8 bytes;
  - `start()` launches a daemon thread named `zmq-sub-<name>`, which loops `ZMsg.recvMsg(socket)` until closed;
  - each message becomes a `RawMessage`: `seq` from 1, `key` = first frame as UTF-8, `frames` = all frames, `framingError` = `"expected 2 frames, got N"` when N ≠ 2;
  - `info()` returns `{"endpoint": "tcp://host:port", "RCVHWM": "<value>"}`;
  - `close()` sets a flag, joins the thread (max 1 s), and closes the context. Calling it twice is safe.

- [ ] **Step 1: Write the failing tests.** Each test runs a PUB with `bindToRandomPort("tcp://127.0.0.1")`. To handle the slow joiner, re-send until the first message arrives, then start counting.

```java
@Test void receivesTwoFrameMessageWithTopicKey()  -> PUB sends ["prices.EUR", {1,2,3}] -> sink gets key "prices.EUR", payload {1,2,3}, framingError null
@Test void wrongFrameCountIsFlaggedNotDropped()   -> PUB sends 3 frames on "prices.EUR" -> framingError "expected 2 frames, got 3"
@Test void onlySubscribedTopicsArrive()           -> bindings ["prices."], PUB sends "trades.x" and "prices.y" -> only "prices.y" received
@Test void infoReportsEndpointAndHwm()            -> options {"rcvHwm":"5000"} -> info().get("RCVHWM") = "5000"
@Test void closeUnderLoadStopsQuickly()           -> a publisher thread sends as fast as possible; after 500 ms call close(); it returns within 1 s and no thread named "zmq-sub-*" is alive afterwards
@Test void registeredViaServiceLoader()           -> ProtocolRegistry.loadFromServiceLoader().get("zeromq-sub") is a ZmqSubPlugin
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :protocol-zeromq:test`. Expected: compilation failure.
- [ ] **Step 3: Implement `ZmqSubPlugin` and `ZmqSubSession`.**
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 6 passed.
- [ ] **Step 5: Commit.** `git commit -m "feat(zeromq): SUB protocol plugin"`

---

### Task 8: Demo publisher (manual checks and throughput measurement)

**Files:**
- Create: `demo-publisher/build.gradle.kts` (plugin `application`, deps `org.zeromq:jeromq:0.6.0`, `com.google.protobuf:protobuf-java:4.36.2`, `project(":decoder-protobuf")`; main class `com.endpointdebugger.demo.DemoPublisher`)
- Create: `demo-publisher/src/main/java/com/endpointdebugger/demo/{DemoPublisher,SamplePayloads}.java`
- Test: `demo-publisher/src/test/java/com/endpointdebugger/demo/SamplePayloadsTest.java`

**Interfaces:**
- Consumes: `DescriptorLoader.load(Path)` (Task 6) to build `sample.Trade` messages dynamically from `samples/proto/trade.proto`.
- Produces: `SamplePayloads.marketData(long i)` returns `byte[]` (SBE `MarketData`, same layout as Task 5, bid = 1.08 + (i % 100) / 10000.0, symbol alternating `EURUSD`/`GBPUSD`). `SamplePayloads.trade(long i)` returns `byte[]`.
- CLI: `./gradlew :demo-publisher:run --args="--port 5556 --rate 50000"`. It binds a PUB on `tcp://*:<port>` and publishes at a steady target rate (default 1000/s), round-robin over: `prices.EUR` → MarketData, `trades.EUR` → Trade, and every 1000th message a 3-frame malformed message on `prices.EUR`. It prints the actual sent/s every second.

- [ ] **Step 1: Write the failing test.** `marketDataDecodesWithSbeDecoder()`: decoding `SamplePayloads.marketData(3)` with `new SbeDecoder(samples/market-data.xml)` gives `Ok` with symbol `GBPUSD`. This needs a test dependency on `project(":decoder-sbe")`. `tradeDecodesWithProtobufDecoder()` is the same idea for `sample.Trade`.
- [ ] **Step 2: Run the test and check that it fails.** `./gradlew :demo-publisher:test`. Expected: compilation failure.
- [ ] **Step 3: Implement `SamplePayloads` and `DemoPublisher`.** Rate control: send in 1 ms batches of `rate/1000`.
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 2 passed.
- [ ] **Step 5: Commit.** `git commit -m "feat(demo): sample publisher for manual testing"`

---

### Task 9: Capture controller and hex dump (UI logic without JavaFX)

**Files:**
- Create: `app/build.gradle.kts` (plugins `application`, `org.openjfx.javafxplugin` 0.1.0 with `javafx { version = "21.0.13"; modules("javafx.controls") }`; deps `project(":core")`, runtime `project(":decoder-sbe")`, `project(":decoder-protobuf")`, `project(":protocol-zeromq")`; main class `com.endpointdebugger.app.EndpointDebuggerApp`)
- Create: `app/src/main/java/com/endpointdebugger/app/{CaptureController,ViewSnapshot,HexDump}.java`
- Test: `app/src/test/java/com/endpointdebugger/app/{CaptureControllerTest,HexDumpTest}.java`

**Interfaces:**
- Consumes: `ProtocolRegistry`, `DecoderRegistry`, `DecoderRouter`, `CapturePipeline`, `MessageBuffer`, `MessageFilter`, `ConnectionConfig` (Tasks 1–3).
- Produces:
  - `record ViewSnapshot(List<CapturedMessage> rows, long received, long dropped, double ratePerSecond, String status, Map<String,String> sessionInfo)`. `status` is one of `"disconnected"`, `"waiting for messages"`, `"receiving"`, `"paused"`.
  - `final class CaptureController implements AutoCloseable`:
    - `CaptureController(ConnectionConfig, ProtocolRegistry, DecoderRegistry, Clock)`.
    - `void connect() throws SchemaException` builds the `DecoderRouter` first (fail fast), then the buffer (capacity from `options.bufferCapacity`, default `MessageBuffer.DEFAULT_CAPACITY`), the pipeline (pool of `max(1, availableProcessors - 1)` threads), and the session (`sink = pipeline::submit`), then starts both.
    - `void disconnect()`, `void setPaused(boolean)`, `void clear()`.
    - `void setFilter(String expr) throws FilterSyntaxException`. On error, the previous filter stays active.
    - `ViewSnapshot view()`, `void close()` (= disconnect).
  - Semantics:
    - Rows = buffer snapshot filtered, newest last.
    - While paused, rows are frozen at the moment of pausing. Counters stay live. `clear()` also clears the frozen rows.
    - Rate = (received delta) / (clock delta), recomputed when ≥ 1 s has passed since the last computation (baseline taken at `connect()`), otherwise the previous value.
  - `HexDump.format(byte[])` returns a `String`: lines of `%08x`, two spaces, 16 hex bytes separated by spaces (an extra space after the 8th), padded, two spaces, `|ascii|` with non-printables as `.`.

- [ ] **Step 1: Write the failing tests** (`CaptureControllerTest` uses a fake `ProtocolPlugin` whose session lets the test push `RawMessage`s into the sink, a fake `DecoderFactory` "fake", and a mutable test `Clock`. Poll `view()` up to 2 s until the expected rows appear):

```java
@Test void connectFailsFastOnMissingSchema()  -> binding with schemaPath "/missing.xml" -> connect() throws SchemaException "schema file not found: /missing.xml"; status stays "disconnected"
@Test void statusWaitingThenReceiving()       -> after connect: "waiting for messages"; after one pushed message: "receiving"
@Test void filterApplies()                    -> push symbol EURUSD and GBPUSD; setFilter("symbol = EURUSD") -> rows has 1
@Test void invalidFilterKeepsPreviousFilter() -> setFilter("symbol = EURUSD"); setFilter("symbol =") throws; rows still filtered to EURUSD
@Test void pauseFreezesRowsButNotCounters()   -> push 2, pause, push 3 -> rows size 2, received 5; resume -> rows 5
@Test void clearEmptiesRowsWhilePaused()
@Test void rateComputedOverOneSecond()        -> push 100, advance clock 1 s, view() -> ratePerSecond 100.0
@Test void sessionInfoExposed()               -> view().sessionInfo() equals the fake session's info()

// HexDumpTest
@Test void formatsTwentyBytes() -> input "EURUSD" + bytes 0..13 gives exactly:
"00000000  45 55 52 55 53 44 00 01  02 03 04 05 06 07 08 09  |EURUSD..........|\n" +
"00000010  " + String.format("%-48s", "0a 0b 0c 0d") + "  |....|\n"   // hex area is always 48 chars wide
@Test void emptyInputIsEmptyString()
```

- [ ] **Step 2: Run the tests and check that they fail.** `./gradlew :app:test`. Expected: compilation failure.
- [ ] **Step 3: Implement `ViewSnapshot`, `HexDump` and `CaptureController`.**
- [ ] **Step 4: Run the tests and check that they pass.** Same command. Expected: 10 passed.
- [ ] **Step 5: Commit.** `git commit -m "feat(app): capture controller and hex dump"`

---

### Task 10: JavaFX UI, manual check, throughput report

**Files:**
- Create: `app/src/main/java/com/endpointdebugger/app/EndpointDebuggerApp.java`, `app/src/main/java/com/endpointdebugger/app/ui/{MainView,Sidebar,ConnectionTab,BindingsEditor}.java`, `app/src/main/resources/com/endpointdebugger/app/app.css`
- Create: `README.md` (how to run the app and the demo publisher)

**Interfaces:**
- Consumes: `CaptureController`, `ViewSnapshot`, `HexDump` (Task 9); `SchemaLibrary`, `ConnectionStore`, `AppPaths` (Task 4); `DecoderRegistry.messageTypes` (Task 3); `ProtocolRegistry.all()`.

Layout follows the spec sketch ("Screen (sketch)"):
- **Sidebar**:
  - saved connections: double-click opens a tab; context menu Delete;
  - schema library: `[+ Add]` opens a FileChooser where `.xml` becomes `sbe` and `.proto`/`.desc`/`.pb` become `protobuf`; the entry name is the file name; context menu Remove.
- **`TabPane`** with `[+]` for a new, empty, unsaved connection. Each `ConnectionTab` has:
  - protocol combo (from `ProtocolRegistry.all()`), host, port, Connect/Disconnect toggle, Save (asks for the name, defaulting to the current one);
  - `BindingsEditor`: rows of topic text field, format combo, schema combo (library entries of that format), type combo (filled from `messageTypes`, disabled for SBE and showing "(by templateId)"), `[+ topic]`/remove;
  - filter field (red border plus a tooltip with the `FilterSyntaxException` message when invalid), pause toggle, clear, and labels for msg/s, dropped, status and RCVHWM;
  - a `TableView` of rows (time `HH:mm:ss.SSS`, topic, type or `⚠ <error>`, size `N B`), auto-scrolling to the bottom unless the user has scrolled up;
  - a detail `SplitPane`: a `TreeView` of `DecodedNode` (`name: value`, type as tooltip) or the error text, plus a monospace `TextArea` with `HexDump.format` of all frames.
- A JavaFX `Timeline` every 100 ms calls `controller.view()` and replaces the table items only when the row count or last seq changed.
- `SchemaException` on connect → an error `Alert` with the message. The tab stays usable.
- Closing a tab or the window → `controller.close()`. `Application.stop()` closes all tabs.

- [ ] **Step 1: Implement the UI classes and `README.md`.**
- [ ] **Step 2: Build.** Run: `./gradlew build`. Expected: `BUILD SUCCESSFUL`, all module tests pass.
- [ ] **Step 3: Manual check.** In terminal 1: `./gradlew :demo-publisher:run --args="--port 5556 --rate 1000"`. In terminal 2: `./gradlew :app:run`. Then:
  1. Add `samples/market-data.xml` and `samples/proto/trade.proto` to the library.
  2. New tab: `127.0.0.1:5556`, bindings `prices.` → sbe/market-data.xml, `trades.` → protobuf/trade.proto/`sample.Trade`. Connect.
  3. Check:
     - MarketData and Trade rows arrive;
     - a malformed row appears with ⚠ about every 1000 messages, and its hex shows 3 frames;
     - filter `symbol = EURUSD` works, and `symbol =` turns the field red without changing the rows;
     - pause freezes the rows while msg/s keeps updating;
     - Save, restart the app, double-click the saved connection: the same bindings come back;
     - closing the tab leaves no `zmq-sub-*` threads (`jcmd <pid> Thread.print | grep zmq-sub` is empty).
- [ ] **Step 4: Throughput measurement.** Restart the publisher with `--rate 20000`, then `--rate 50000`, then `--rate 100000`. At each rate, record received msg/s, dropped and UI responsiveness (clicking rows, typing in the filter) over 30 s. Write the results in a "Measured throughput" section of `README.md`. Success criterion from the spec: at tens of thousands msg/s the UI stays responsive and dropped is accurate (received in UI + dropped ≈ the publisher's sent count, minus anything ZeroMQ dropped at RCVHWM).
- [ ] **Step 5: Commit.** `git add -A && git commit -m "feat(app): JavaFX UI, README and throughput measurements"`
