# Endpoint Debugger

A Postman-like desktop tool (JavaFX) for debugging ZeroMQ endpoints. It subscribes to a SUB endpoint, decodes each message with a schema you load at runtime (SBE `.xml`, Protobuf `.proto`/`.desc`/`.pb`) and shows the decoded tree plus a hex dump. No compile step is needed to inspect a new message type, and no installed `protoc` is required.

Requirements: JDK 17 and the bundled Gradle wrapper. The first build needs network access to services.gradle.org, Maven Central and the Gradle Plugin Portal.

Running outside Gradle (from an IDE or plain `java`) needs `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, or SBE decoding fails.

## Run the app

```
./gradlew :app:run
```

Saved connections and the schema library are stored in `~/.endpoint-debugger/` (`connections.json`, `schemas.json`). The library stores schema paths, not copies.

## Run the demo publisher

```
./gradlew :demo-publisher:run --args="--port 5556 --rate 1000"
```

It publishes `MarketData` (SBE) on `prices.EUR` and `Trade` (Protobuf) on `trades.EUR`. Every 1000th message is a malformed 3-frame message, which the app shows with a warning sign and its frames in hex. It prints `sent/s` once a second. Stop it with Ctrl-C.

For a manual end-to-end check with a standalone publisher that encodes with generated codecs, see [`manual-test/`](manual-test/README.md).

## Using the app

1. In the sidebar press `+ Add` and add `samples/market-data.xml` and `samples/proto/trade.proto` to the schema library.
2. Press `+ New connection`, enter `127.0.0.1` and `5556`, and add two topic rows:
   - `prices.` with format `sbe` and schema `market-data.xml` (type is chosen by templateId);
   - `trades.` with format `protobuf`, schema `trade.proto`, type `sample.Trade`.
3. Press `Connect`. Select a row to see the decoded tree and the hex dump of all frames.
4. Filter, for example `symbol = EURUSD`. An invalid expression turns the field red (hover for the message) and keeps the previous rows.
5. `Save` stores the connection; double-click it in the sidebar to reopen it.

## Throughput probe

`ThroughputProbe` drives the same `CaptureController` as the UI, without JavaFX, against a running publisher. It prints received, dropped, msg/s and buffer rows each second:

```
./gradlew :app:throughputProbe --args="5556 30"
```

(arguments: port, seconds; the bindings are the two above and it must run from the repository root, which Gradle does.)

## Measured throughput

Measured on one machine (publisher and probe on localhost), 30 s per rate, ring buffer 10,000, default RCVHWM 100,000. The publisher was started before the probe, so the "sent/s" column is what the publisher printed per second during the window (steady, about the target). "Received" is the count seen by the capture pipeline over 30 s.

| Target rate | Publisher sent/s | Received msg/s (steady) | Received in 30 s | Dropped | Buffer Ok / Failed |
|---|---|---|---|---|---|
| 20,000 | 19,999-20,000 | ~20,000 | 600,233 | 0 | 9,990 / 10 |
| 50,000 | 49,999-50,000 | ~50,000 | 1,500,438 | 0 | 9,990 / 10 |
| 100,000 | 99,999-100,000 | ~100,000 | 3,002,303 | 0 | 9,990 / 10 |

At every rate the publisher reached its target, nothing was dropped at the decode queue, and received matched sent. The buffer held both decoded types (`MarketData` 5,000 and `sample.Trade` 4,990 at each rate) and the malformed 3-frame messages appeared as Failed rows ("expected 2 frames, got 3").

What was not measured: UI responsiveness (clicking rows, typing in the filter under load). The probe polls `view()` once a second and does not run the JavaFX table, so these numbers cover the capture and decode path only. Check responsiveness by hand with the list below.

## Manual check

Run the publisher (`--rate 1000`) and the app, add the two schemas, connect as described above, then verify:

- MarketData and Trade rows arrive.
- A malformed row appears with the warning sign about every 1000 messages, and its hex shows 3 frames.
- Filter `symbol = EURUSD` works, and `symbol =` turns the field red without changing the rows.
- Pause freezes the rows while msg/s keeps updating.
- Save, restart the app, double-click the saved connection: the same bindings come back.
- Closing the tab leaves no `zmq-sub-*` threads (`jcmd <pid> Thread.print | grep zmq-sub` is empty).
- Restart the publisher with `--rate 20000`, `50000`, then `100000`. For 30 s at each rate, click rows and type in the filter: the UI should stay responsive, and received should be about the publisher's sent count (dropped is a subset of received).

## Layout

`core` (model, registries, buffer, pipeline, filter, stores), `decoder-sbe`, `decoder-protobuf`, `protocol-zeromq`, `app` (JavaFX), `demo-publisher`, `samples`.
