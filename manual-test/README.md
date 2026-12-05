# Manual end-to-end test kit

A standalone ZeroMQ PUB that sends SBE and Protobuf messages, so you can check the Endpoint Debugger end to end on your machine.

This folder is its own Gradle build. It is not part of the app's build and shares no code with it. Payloads are encoded with classes **generated at build time** from the schemas in `schemas/`:
- SBE uses sbe-tool codegen.
- Protobuf uses protoc, which comes as a Maven artifact, so no install is needed.

This is how a real producer would encode them, so a bug in the app's runtime decoders cannot hide behind the same bug in the publisher.

| File | What it is |
|---|---|
| `schemas/quote.xml` | SBE schema: id 7, version 1, little-endian. One message, `Quote` (templateId 1). |
| `schemas/order.proto` | proto3, package `manualtest`, message `Order`. Imports `google/protobuf/timestamp.proto`. |
| `src/main/java/manualtest/ManualPublisher.java` | The PUB. |

## 1. Start the publisher

From this folder (JDK 17; the first build downloads dependencies):

```
cd manual-test
./gradlew run
```

Options go through `--args`:

```
./gradlew run --args="--port 5557 --rate 10"
```

The defaults are port `5557` and 10 msg/s, slow enough to read rows by eye.

The publisher:
- binds `tcp://*:<port>`;
- prints a line about once a second with the last Quote and the last Order it sent;
- stops cleanly on Ctrl-C and prints `stopped`.

If the port is taken, it prints `error: port 5557 already in use` and exits.

## 2. Start the app

From the repository root, in another terminal:

```
./gradlew :app:run
```

## 3. Configure the app

1. In the sidebar press `+ Add` and add both schemas from `manual-test/schemas/`:
   - `quote.xml`;
   - `order.proto`. The `google/protobuf/timestamp.proto` import is resolved by the app; you do not add it.
2. Press `+ New connection`. Enter host `127.0.0.1` and port `5557`, then add two topic rows:

   | Topic | Format | Schema | Type |
   |---|---|---|---|
   | `md.quote.` | `sbe` | `quote.xml` | (by templateId) |
   | `orders.` | `protobuf` | `order.proto` | `manualtest.Order` |

3. Press `Connect`.

## 4. What you should see

Every message is two frames, the topic and then the payload. Messages alternate between a Quote and an Order:
- Messages with an even sequence number `i` are an SBE `Quote` on `md.quote.<SYMBOL>`.
- Odd `i` is a Protobuf `Order` on `orders.<SYMBOL>`.
- Each Quote/Order pair shares one symbol. The symbol cycles `EURUSD` → `GBPUSD` → `USDJPY`: it is `SYMBOLS[(i / 2) % 3]`.

The sequence `i` restarts from 0 each time the publisher starts. The app usually connects later, so the first row you see is not `i = 0`. Use the formulas.

**Quote** (`md.quote.<SYMBOL>`, SBE, about 83 B):

| Field | Value |
|---|---|
| `quoteId` | `i` |
| `symbol` | as above |
| `bid` | `1.0842 + (i % 100) × 0.0001`, rounded to 5 decimals |
| `ask` | `bid + 0.0002` |
| `bidSize` / `askSize` | `1000000` / `2000000` |
| `side` | `BUY` if `i % 4 == 0`, else `SELL` |
| `levels` | 2 entries: `[0]` price = bid, size `500000`; `[1]` price = bid − 0.0001, size `750000` |
| `venue` | `LMAX` (variable-length field) |

**Order** (`orders.<SYMBOL>`, Protobuf `manualtest.Order`, about 72 B):

| Field | Value |
|---|---|
| `order_id` | `i` |
| `symbol` | as above |
| `side` | `BUY` if `i % 4 == 1`, else `SELL` |
| `price` | `1.085` |
| `quantity` | `100000 × (i % 5 + 1)`, so one of 100000 … 500000 |
| `trader` | `id = T42`, `name = Mario Rossi` (nested message) |
| `tags` | `[0] = manual`, `[1] = e2e` (repeated) |
| `created_at` | `seconds` / `nanos` of the send time (`google.protobuf.Timestamp`) |

Worked example, checked against the app's decoders while this kit was built:
- `i = 53`: `orders.USDJPY`, `order_id = 53`, `side = BUY`, `quantity = 400000`.
- `i = 54`: `md.quote.EURUSD`, `quoteId = 54`, `bid = 1.0896`, `ask = 1.0898`, `side = SELL`, levels `1.0896/500000` and `1.0895/750000`.

## 5. Checklist

- [ ] Both kinds of row arrive: `Quote` on `md.quote.*` and `manualtest.Order` on `orders.*`. No row has the warning sign.
- [ ] A Quote's fields match the table for its `quoteId`, including both `levels` entries and `venue = LMAX`.
- [ ] An Order's fields match the table for its `order_id`, including the nested `trader`, both `tags` and `created_at`.
- [ ] Pick a console line (`sent N | last quote: quoteId=… | last order: orderId=…`) and find the rows with that `quoteId` and `order_id`. Symbol, bid, ask, side and quantity match the console line. Pause first, so the rows stop moving; at 10 msg/s the newest rows are usually a few messages past the last console line.
- [ ] The hex pane shows two frames: the topic text, then the payload.
- [ ] Filters:
  - `symbol = GBPUSD`: only GBPUSD rows, both kinds.
  - `quantity > 300000`: only Orders with 400000 or 500000.
  - `side = BUY AND symbol = EURUSD`.
  - `trader.name = "Mario Rossi"`: Orders only.
  - `levels.size > 600000`: Quotes only.
  - `venue contains LMA`.
- [ ] Pause freezes the rows while msg/s keeps updating. Resume continues.
- [ ] Clear empties the list, and new rows keep arriving.
- [ ] Save the connection, restart the app, then double-click it in the sidebar: the same two topic rows come back, including the `manualtest.Order` type.
- [ ] Stop the publisher (Ctrl-C): the app keeps running, with msg/s at 0. Start it again: rows resume without reconnecting.
- [ ] Optional load test: `./gradlew run --args="--rate 20000"`. The UI stays responsive and `dropped` stays at or near 0.

## Running outside Gradle

`./gradlew installDist` builds `build/install/manual-test/bin/manual-test`. The script already passes `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, which the Agrona runtime of the SBE codecs needs on Java 17. Add the same flag if you run `ManualPublisher` from an IDE.
