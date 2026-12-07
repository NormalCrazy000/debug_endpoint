# Manual end-to-end test

This guide lets you check by hand, on your own machine, that the Endpoint Debugger works end to end: a ZeroMQ publisher sends SBE and Protobuf messages, the app receives and decodes them, and you compare the values with the expected ones.

This test needs **only the files in this folder**. The project's `demo-publisher` and `samples/` folder are development tools: do not use them here, and do not mix their schemas or topics with the ones in this guide.

## At a glance

| What | Value |
|---|---|
| Publisher | `manual-test/`, started with `./gradlew run` |
| Address | `127.0.0.1`, port **`5557`** |
| SBE schema | `manual-test/schemas/quote.xml` |
| Protobuf schema | `manual-test/schemas/order.proto` |
| Row 1 | topic `md.quote.`, format `sbe`, schema `quote.xml`, type: none (`(by templateId)`) |
| Row 2 | topic `orders.`, format `protobuf`, schema `order.proto`, type `manualtest.Order` |

## Steps

### 1. Start the publisher

In a terminal, from the project root:

```
cd manual-test
./gradlew run
```

The first run downloads dependencies and generates the classes from the schemas, which takes a while. Then you should see:

```
publishing on tcp://*:5557 at 10 msg/s (format both: md.quote.<SYMBOL> = SBE Quote, orders.<SYMBOL> = Protobuf manualtest.Order). Ctrl-C to stop
sent 10 | last quote: quoteId=8 GBPUSD bid=1.085 ask=1.0852 side=BUY | last order: orderId=9 GBPUSD side=BUY qty=500000
```

It prints one `sent …` line per second. Leave it running for the whole test.

Options, passed with `--args="…"`:

| Option | Default | What it does |
|---|---|---|
| `--port <n>` | `5557` | port to publish on |
| `--rate <n>` | `10` | messages per second, evenly spaced |
| `--format sbe\|protobuf\|both` | `both` | `sbe`: SBE Quotes only; `protobuf`: Protobuf Orders only; `both`: alternates the two |

For example `./gradlew run --args="--format sbe --rate 5"`. This guide uses the default `both`. `sbe` and `protobuf` are for the [empty-topic test](#empty-topic-test), which simulates a channel that carries a single format.

### 2. Start the app

In **another** terminal, from the project root:

```
./gradlew :app:run
```

### 3. Register the two schemas

Schemas are registered once, in the left column. The `+` button is **next to the `SCHEMAS` title**:

```
┌──────────────────────┐
│ CONNECTIONS       +  │
│                      │
│                      │
│ SCHEMAS           +  │ ◀── here
│ quote.xml    SBE     │
│ order.proto  PB      │
└──────────────────────┘
```

1. Press `+` next to `SCHEMAS` and choose `manual-test/schemas/quote.xml`.
2. Press it again and choose `manual-test/schemas/order.proto`.

The `Schemas` list should show `quote.xml` with the tag `SBE` and `order.proto` with the tag `PB`. The app remembers the library after it closes, so you do this step only once.

> **If the list holds other schemas**, for example `market-data.xml` or `trade.proto` from the development demo, they also appear in the row menus. For this test always choose only `quote.xml` and `order.proto`. To remove the others: right-click the schema in the `Schemas` list → `Remove`.
>
> The same goes for the `Connections` list. If it holds a connection saved during an earlier attempt (for example on port 5556 or with the topic `prices.`), do not reopen it for this test. Create the new one from step 4, or delete the old one with right-click → `Delete`.

### 4. Create the connection

Press `+` next to `CONNECTIONS` in the left column. A tab opens in the middle, and its settings appear in the panel on the right:

```
┌ CONNECTION              ⇥ ┐
│ [ZeroMQ SUB ▾]            │
│ tcp:// [127.0.0.1] : [5556]│
│ TOPIC → SCHEMA          + │
│ ┌ [topic prefix]      ✕ ┐ │
│ │ [sbe ▾] [schema ▾]     │ │
│ │ [(by templateId)]      │ │
│ └────────────────────────┘ │
│ [ Connect ]                │
│ [ Save ]                   │
└────────────────────────────┘
```

1. **Change the port from `5556` to `5557`.** The suggested port belongs to the development demo, not to this guide's publisher.
2. In card 1, which is already there, type `md.quote.` in the topic field. Keep the format `sbe` and choose `quote.xml` in the schema menu. The type stays `(by templateId)`, because for SBE the type is read from each message.
3. Press `+` next to `TOPIC → SCHEMA` to add card 2. Type `orders.`, then choose the format `protobuf`, the schema `order.proto` and the type `manualtest.Order`. The type menu may show `loading...` for a moment while it reads the `.proto`.

Expected result in the panel:

```
tcp:// [127.0.0.1] : [5557]
┌ [md.quote.]          ✕ ┐   ┌ [orders.]            ✕ ┐
│ [sbe ▾] [quote.xml ▾]   │   │ [protobuf ▾] [order.proto ▾] │
│ [(by templateId)]       │   │ [manualtest.Order ▾]  │
└─────────────────────────┘   └───────────────────────┘
```
(the two cards are stacked one above the other)

### 5. Connect

Press `Connect` at the bottom of the right panel; the button turns into `Disconnect`. In the status line at the bottom of the middle column, the dot turns green and the status goes from `waiting for messages` to `receiving`, and `msg/s` shows about 10. Rows arrive in the table, with the columns `Time`, `Topic`, `Type`, `Size`:

```
10:41:02.120  md.quote.EURUSD  Quote             83 B
10:41:02.221  orders.EURUSD    manualtest.Order  72 B
```

Select a row: below, the decoded field tree appears on the left and the hex dump of both frames on the right.

### 6. (Optional) Save the connection

Press `Save` and give it a name, for example `manual-test`. The connection appears in the `Connections` list; click it to open it already configured (if its tab is still open, the tab comes to the front).

## Expected values

The publisher numbers its messages `i` = 0, 1, 2, …. With the default `--format both` it alternates the two types:
- **even** `i`: an SBE `Quote` on the topic `md.quote.<SYMBOL>`;
- **odd** `i`: a Protobuf `Order` on the topic `orders.<SYMBOL>`.

Each Quote/Order pair shares one symbol, rotating `EURUSD` → `GBPUSD` → `USDJPY`. The symbol is `SYMBOLS[(i / 2) % 3]`.

With `--format sbe` or `--format protobuf`, every message is of that type instead. `i` counts only those messages, and the symbol changes with every message (`SYMBOLS[i % 3]`). The value formulas below do not change.

Numbering restarts from 0 every time the publisher starts, and the app usually connects later, so the first row you see is not `i = 0`. Use the formulas.

**Quote** (`md.quote.<SYMBOL>`, SBE, 83 B)

| Field | Value |
|---|---|
| `quoteId` | `i` |
| `symbol` | as above |
| `bid` | `1.0842 + (i % 100) × 0.0001`, rounded to 5 decimals |
| `ask` | `bid + 0.0002` |
| `bidSize` / `askSize` | `1000000` / `2000000` |
| `side` | `BUY` if `i % 4 == 0`, otherwise `SELL` |
| `levels` | 2 entries: `[0]` price = bid, size `500000`; `[1]` price = bid − 0.0001, size `750000` |
| `venue` | `LMAX` (variable-length field) |

**Order** (`orders.<SYMBOL>`, Protobuf `manualtest.Order`, about 72 B)

| Field | Value |
|---|---|
| `order_id` | `i` |
| `symbol` | as above |
| `side` | `BUY` if `i % 4 == 1`, otherwise `SELL` |
| `price` | `1.085` |
| `quantity` | `100000 × (i % 5 + 1)`, a value from 100000 to 500000 |
| `trader` | `id = T42`, `name = Mario Rossi` (nested message) |
| `tags` | `[0] = manual`, `[1] = e2e` (repeated field) |
| `created_at` | `seconds` / `nanos` of the send time (`google.protobuf.Timestamp`) |

Example with `--format both`, checked with the app's decoders:
- `i = 53`: `orders.USDJPY`, `order_id = 53`, `side = BUY`, `quantity = 400000`;
- `i = 54`: `md.quote.EURUSD`, `quoteId = 54`, `bid = 1.0896`, `ask = 1.0898`, `side = SELL`, levels `1.0896/500000` and `1.0895/750000`.

## Checklist

- [ ] Rows of both types arrive: `Quote` on `md.quote.*` and `manualtest.Order` on `orders.*`. No row has the ⚠ sign.
- [ ] A Quote's fields match the table for its `quoteId`, including both `levels` entries and `venue = LMAX`.
- [ ] An Order's fields match the table for its `order_id`, including `trader`, both `tags` and `created_at`.
- [ ] Press `Pause`, take one `sent …` line from the publisher and find the rows with that `quoteId` and `order_id`: symbol, bid, ask, side and quantity match. At 10 msg/s the newest rows are usually a few messages past the last printed line.
- [ ] The hex pane shows two frames: the topic text, then the payload.
- [ ] Filters, typed in the search field above the table:
  - `symbol = GBPUSD`: GBPUSD rows only, of both types;
  - `quantity > 300000`: only Orders with 400000 or 500000;
  - `side = BUY AND symbol = EURUSD`;
  - `trader.name = "Mario Rossi"`: Orders only;
  - `levels.size > 600000`: Quotes only;
  - `venue contains LMA`;
  - `symbol =` (incomplete): the field turns red and the rows do not change.
- [ ] `Pause` freezes the rows while `msg/s` keeps updating and the status is `paused`; pressing it again resumes.
- [ ] `Clear` empties the list, and new rows keep arriving.
- [ ] Save the connection, close and reopen the app, click the connection: the same two cards come back, including the type `manualtest.Order`.
- [ ] Stop the publisher (Ctrl-C): the app stays open and `msg/s` drops to 0. Start it again: rows resume on their own, without reconnecting.
- [ ] Optional load test: restart the publisher with `./gradlew run --args="--rate 20000"`. The UI stays responsive and `dropped:` stays at or near 0.

## Empty-topic test

An empty topic subscribes to **every** topic on the channel and decodes them all with the same schema. That makes sense when a channel carries a single format, either SBE or Protobuf. To simulate one, start the publisher with `--format sbe` or `--format protobuf`.

Topic rows can only be edited while disconnected: if you are connected, press `Disconnect` first.

**SBE channel**

1. Stop the publisher (Ctrl-C) and restart it with:
   ```
   ./gradlew run --args="--format sbe"
   ```
   The first line now says `format sbe: only md.quote.<SYMBOL> = SBE Quote`.
2. In the app, on port `5557`, keep **a single card**: **empty** topic, format `sbe`, schema `quote.xml`. Remove the other cards with `✕`.
3. Press `Connect`.

You should see only `Quote` rows, with the topics `md.quote.EURUSD`, `md.quote.GBPUSD` and `md.quote.USDJPY` in rotation (a different symbol with every message), and no ⚠. Example: `quoteId = 28` → `GBPUSD`, `side = BUY`, `bid = 1.087`.

**Protobuf channel**

1. Press `Disconnect`. Stop the publisher and restart it with:
   ```
   ./gradlew run --args="--format protobuf"
   ```
2. Change the card: topic still **empty**, format `protobuf`, schema `order.proto`, type `manualtest.Order`.
3. Press `Connect`.

You should see only `manualtest.Order` rows on `orders.EURUSD`, `orders.GBPUSD` and `orders.USDJPY` in rotation, and no ⚠. Example: `order_id = 29` → `USDJPY`, `side = BUY`, `quantity = 500000`.

**Counter-check (optional)**

With the same empty-topic card, restart the publisher **without** `--format` (that is, `both`). Half of the rows will have ⚠: a channel carrying two formats cannot be read with a single schema. See the matching entry in [Troubleshooting](#troubleshooting).

**Back to the main test**

Restart the publisher **without** `--format` and put back the two cards from step 4 (`md.quote.` and `orders.`). If you saved the `manual-test` connection, do not press `Save` while the empty-topic card is in place, or you will overwrite it. To save the empty-topic setup, use a different name, for example `manual-test-empty`.

## Troubleshooting

**The card's schema menu is empty.**
Cause: no schema of that format is registered in the library. The menu shows only schemas registered with `+` next to `SCHEMAS`, filtered by format (`sbe` → `.xml`, `protobuf` → `.proto`).
Fix: step 3, `+` next to `SCHEMAS` in the left column. Also check the card's format: with `sbe` the menu shows the registered `.xml` schemas (`quote.xml` must be there), with `protobuf` the `.proto` ones (`order.proto` must be there). If other schemas appear too, such as `market-data.xml` or `trade.proto` from the demo, ignore them.

**Every row has ⚠ and the error says `IndexOutOfBoundsException: Range [...] out of bounds`, or `unknown templateId`.**
Cause: the schema bound to the topic is not the one the publisher encodes with. A typical case is the `demo-publisher` topic `prices.EUR` (port 5556) bound to this guide's `quote.xml`. Both schemas have a message with templateId 1, so the decoder reads a `MarketData` as if it were a `Quote` and runs past the end of the message.
Fix: use only the configuration from the "At a glance" table: port `5557`, `md.quote.` → `quote.xml`, `orders.` → `order.proto`.
In the [empty-topic test](#empty-topic-test) the usual cause is different: the card's format does not match the publisher's. For example, an `sbe` card with the publisher started with `--format protobuf`; the error can then also be `invalid protobuf for manualtest.Order: …`. There, the card's format must be the same as the publisher's `--format`.

**With the empty topic, half of the rows have ⚠: `unknown templateId <number>` (`sbe` card) or `invalid protobuf for manualtest.Order: Protocol message tag had invalid wire type.` (`protobuf` card).**
Cause: the publisher sends both formats (`--format both`, the default), but an empty-topic card decodes everything with a single schema, so the other format's messages cannot be read.
Fix: restart the publisher with `--format sbe` or `--format protobuf`, matching the card's format. If the channel really carries two formats, use two cards with the topics `md.quote.` and `orders.`, as in step 4.

**The status stays at `waiting for messages` and nothing arrives.**
Cause: the publisher is not running, the port is wrong (a new connection suggests `5556`, this guide needs `5557`), or the topics do not match. ZeroMQ reports no error when nobody is on the other side; it just keeps waiting.
Fix: check that the publisher's terminal prints `sent …` and that the port is `5557`. Then check the topics: exactly `md.quote.` and `orders.`, with the trailing dot, or empty for the empty-topic test.

**Only Quotes arrive, or only Orders.**
Cause: the publisher was started with `--format sbe` or `--format protobuf`, so it sends a single type. Or one of the two cards is missing in the app, or its topic is misspelled.
Fix: for the main test, start the publisher without `--format` (its first line must say `format both`) and check that both cards from step 4 are there.

**Pressing `Connect` shows "Cannot connect" with `topic '…': choose a schema` or `choose a message type`.**
Cause: that row has no schema, or (`protobuf` row) no message type.
Fix: complete the row as in step 4. For `orders.` the type is `manualtest.Order`.

**The type menu of the `protobuf` row shows `(schema error)`.**
Cause: the app cannot read the chosen `.proto`. Hover over `(schema error)` to see why.
Fix: check that you registered `manual-test/schemas/order.proto` and that the file still exists at that path. The library stores the path, not a copy of the file.

**The publisher says `error: port 5557 already in use`.**
Cause: another publisher, or another program, already uses that port. Often it is a publisher left running in another terminal.
Fix: close it, or start this one on another port, for example `./gradlew run --args="--port 5558"`, and use the same port in the app.

## Running without Gradle

`./gradlew installDist` creates `build/install/manual-test/bin/manual-test`. The script already passes `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, which the generated SBE classes need on Java 17. If you run `ManualPublisher` from an IDE, add the same JVM option yourself.

## How the kit is built

This folder has its own Gradle build, separate from the app's, with no shared code. The publisher encodes messages with classes **generated at build time** from the schemas in `schemas/`:
- sbe-tool for SBE;
- protoc for Protobuf, downloaded as a Maven dependency, so nothing needs installing.

This is how a real producer works, so a bug in the app's decoders cannot hide behind the same bug in the publisher.

| File | What it is |
|---|---|
| `schemas/quote.xml` | SBE schema: id 7, version 1, little-endian. One message, `Quote` (templateId 1). |
| `schemas/order.proto` | proto3, package `manualtest`, message `Order`. Imports `google/protobuf/timestamp.proto`, which the app resolves on its own. |
| `src/main/java/manualtest/ManualPublisher.java` | The publisher. Options `--port` (default 5557), `--rate` (messages per second, default 10) and `--format sbe\|protobuf\|both` (default `both`). |
