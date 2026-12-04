package com.endpointdebugger.app;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Manual end-to-end probe (not a JUnit test): subscribes to a running demo publisher through
 * {@link CaptureController} and prints counters every second. Run with
 * {@code ./gradlew :app:throughputProbe --args="5556 30"} (port, seconds).
 */
public final class ThroughputProbe {
    private ThroughputProbe() {}

    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5556;
        int seconds = args.length > 1 ? Integer.parseInt(args[1]) : 30;
        ConnectionConfig cfg = new ConnectionConfig("probe", "zeromq-sub", "127.0.0.1", port, List.of(
                new TopicBinding("prices.", new DecoderConfig("sbe", "samples/market-data.xml", null, Map.of())),
                new TopicBinding("trades.",
                        new DecoderConfig("protobuf", "samples/proto/trade.proto", "sample.Trade", Map.of()))),
                Map.of());
        try (CaptureController c = new CaptureController(cfg, ProtocolRegistry.loadFromServiceLoader(),
                DecoderRegistry.loadFromServiceLoader(), Clock.systemUTC())) {
            c.connect();
            long last = 0;
            ViewSnapshot v = null;
            for (int t = 1; t <= seconds; t++) {
                Thread.sleep(1000);
                v = c.view();
                System.out.printf("t=%2ds received=%d dropped=%d msg/s=%d rows=%d status=%s%n", t, v.received(),
                        v.dropped(), v.received() - last, v.rows().size(), v.status());
                last = v.received();
            }
            long ok = 0;
            long failed = 0;
            Map<String, Long> types = new TreeMap<>();
            String sampleError = null;
            for (CapturedMessage m : v.rows()) {
                if (m.result() instanceof DecodeResult.Ok r) {
                    ok++;
                    types.merge(r.typeName(), 1L, Long::sum);
                } else if (m.result() instanceof DecodeResult.Failed f) {
                    failed++;
                    sampleError = f.error() + " (frames=" + m.frames().size() + ")";
                }
            }
            System.out.printf("FINAL received=%d dropped=%d buffer: ok=%d failed=%d types=%s%n", v.received(),
                    v.dropped(), ok, failed, types);
            System.out.println("sample failed row: " + sampleError);
        }
    }
}
