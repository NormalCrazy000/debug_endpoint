# Endpoint Debugger

A Postman-like desktop tool (JavaFX) for debugging ZeroMQ endpoints. It subscribes to a SUB endpoint, decodes each message with a schema you load at runtime (SBE `.xml`, Protobuf `.proto`/`.desc`/`.pb`) and shows the decoded tree plus a hex dump. No compile step is needed to inspect a new message type, and no installed `protoc` is required.

Requirements: JDK 17 and the bundled Gradle wrapper. The first build needs network access to services.gradle.org, Maven Central and the Gradle Plugin Portal.

Running outside Gradle (from an IDE or plain `java`) needs `--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED`, or SBE decoding fails.

## Run the app

```
./gradlew :app:run
```

Saved connections, the schema library and the settings are stored in `~/.endpoint-debugger/` (`connections.json`, `schemas.json`, `settings.json`). The library stores schema paths, not copies.

## Testing the app

To check the app end to end by hand, follow **[`manual-test/README.md`](manual-test/README.md)**. It has its own publisher, its own two schemas and a step-by-step guide with expected values, a checklist and a troubleshooting section. It is the only manual test path; nothing else in this README is needed for it.

## Using the app

The window has three columns: saved connections and schemas on the left, the open connections as tabs in the middle, and the selected connection's settings in a panel on the right. The arrow at the top right of the panel collapses it to a thin strip; the arrow on the strip brings it back.

1. **Register schemas once.** Press `+` next to `Schemas` in the left column and choose a schema file: SBE `.xml`, or Protobuf `.proto`/`.desc`/`.pb`. The format is taken from the extension. The library is shared by every connection.
2. **Open a connection.** Press `+` next to `Connections`, then set host and port in the right panel.
3. **Bind topics to schemas.** In the right panel, under `Topic → schema`, each card is a topic prefix plus a format, a schema and a message type:
   - The schema menu lists only registered schemas of the card's format.
   - For SBE the type is picked per message by its `templateId`, so the type menu shows `(by templateId)`.
   - For Protobuf, choose the fully qualified message type.
   - Add cards with `+` next to `Topic → schema`; `✕` removes one. An empty topic subscribes to everything. When several topics match, the longest prefix wins.
4. **Connect.** Press `Connect` at the bottom of the right panel. While connected, the endpoint and the topics are locked. A dot shows the state in the sidebar, on the tab and in the status line at the bottom: grey not connected, blue connecting, green connected, pink error. Rows show `Time`, `Topic`, `Type` and `Size`. Select a row to see the decoded tree and the hex dump of every frame. A message that fails to decode stays in the list with a warning sign and its error.
5. **Filter** in the search field above the table, for example `symbol = EURUSD` or `quantity > 300000 AND side = BUY`. The operators are `=`, `!=`, `contains`, `>` and `<`, joined with `AND`. An invalid expression turns the field red (hover for the message) and keeps the previous rows.
6. **Pause and Clear.** `Pause` freezes the rows while receiving continues; `Clear` empties the list.
7. **Save.** `Save` stores the connection. Click it in the sidebar to open it; if it is already open, its tab comes to the front.
8. **Language.** The UI is in Italian or English. On first start it follows the system language: Italian if the system is in Italian, English otherwise. To change it, pick `Italiano` or `English` in the selector at the bottom of the left column. The choice is saved and takes effect the next time the app starts; until then a note under the selector says so. Technical terms (topic, schema, msg/s…) and the errors reported by the decoders and the protocol stay in English.

## For development

None of the following is needed to test the app by hand; for that, see [Testing the app](#testing-the-app). These tools are used by the automated tests and for throughput measurement.

### Layout

| Module | Contents |
|---|---|
| `core` | model, registries, buffer, pipeline, filter, stores |
| `decoder-sbe`, `decoder-protobuf` | the decoders |
| `protocol-zeromq` | the ZeroMQ SUB plugin |
| `app` | the JavaFX UI |
| `demo-publisher` | the load and malformed-message publisher |
| `samples` | schemas used by the decoder tests and the demo publisher |

`manual-test/` is a separate build (see above) and is not part of this one.

### Demo publisher

```
./gradlew :demo-publisher:run --args="--port 5556 --rate 1000"
```

It publishes `MarketData` (SBE, `samples/market-data.xml`) on `prices.EUR` and `Trade` (Protobuf, `samples/proto/trade.proto`, type `sample.Trade`) on `trades.EUR`. Every 1000th message is a malformed 3-frame message. It prints `sent/s` once a second. Stop it with Ctrl-C.

To watch it in the app, bind `prices.` → `sbe`/`market-data.xml` and `trades.` → `protobuf`/`trade.proto`/`sample.Trade` on port 5556. Do not mix these schemas or topics with the ones in `manual-test/`: for example, `prices.EUR` bound to `quote.xml` fails on every message.

### Throughput probe

`ThroughputProbe` drives the same `CaptureController` as the UI, without JavaFX, against a running demo publisher. It prints received, dropped, msg/s and buffer rows each second:

```
./gradlew :app:throughputProbe --args="5556 30"
```

The arguments are port and seconds. The probe uses the two demo bindings above and must run from the repository root, which Gradle does.

### Measured throughput

Measured on one machine (publisher and probe on localhost), 30 s per rate, ring buffer 10,000, default RCVHWM 100,000. The publisher was started before the probe, so the "sent/s" column is what the publisher printed per second during the window (steady, about the target). "Received" is the count seen by the capture pipeline over 30 s.

| Target rate | Publisher sent/s | Received msg/s (steady) | Received in 30 s | Dropped | Buffer Ok / Failed |
|---|---|---|---|---|---|
| 20,000 | 19,999-20,000 | ~20,000 | 600,233 | 0 | 9,990 / 10 |
| 50,000 | 49,999-50,000 | ~50,000 | 1,500,438 | 0 | 9,990 / 10 |
| 100,000 | 99,999-100,000 | ~100,000 | 3,002,303 | 0 | 9,990 / 10 |

At every rate:
- the publisher reached its target, nothing was dropped at the decode queue, and received matched sent;
- the buffer held both decoded types: `MarketData` 5,000 and `sample.Trade` 4,990;
- the malformed 3-frame messages appeared as Failed rows ("expected 2 frames, got 3").

These numbers cover the capture and decode path only. UI responsiveness was not measured: the probe polls `view()` once a second and does not run the JavaFX table. The load checks below cover it.

### Load and robustness checks

These go beyond the manual test and use the demo publisher:
- A malformed row appears with the warning sign about every 1000 messages, and its hex shows 3 frames.
- Closing the tab leaves no `zmq-sub-*` threads (`jcmd <pid> Thread.print | grep zmq-sub` is empty).
- Restart the publisher with `--rate 20000`, `50000`, then `100000`. For 30 s at each rate, click rows and type in the filter:
  - the UI should stay responsive;
  - received should be about the publisher's sent count (dropped is a subset of received).

## Vulnerability checks

[OSV-Scanner](https://google.github.io/osv-scanner/) and [Trivy](https://trivy.dev) look for known vulnerabilities in the dependencies. They only report: whether to update is your decision.

- **On every commit**, on your computer: a warning, the commit goes on. Enable it once per clone with `git config core.hooksPath .githooks`.
- **On every push and every day**, on GitHub: the check turns red for any vulnerability.
- **By hand**: `scripts/vuln_scan.sh`, or `scripts/vuln_scan.sh --gradle` for the libraries that Gradle resolves (slower).

New versions wait: Dependabot proposes them only when they are at least 7 days old. Its security updates do not wait, if they are enabled in the repository settings.

To accept a vulnerability, list it in `osv-scanner.toml` and in `.trivyignore.yaml`, with the reason and an expiry date.

## License

MIT. See [LICENSE](LICENSE).
