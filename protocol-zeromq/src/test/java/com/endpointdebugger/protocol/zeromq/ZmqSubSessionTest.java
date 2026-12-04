package com.endpointdebugger.protocol.zeromq;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.protocol.Session;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.zeromq.SocketType;
import org.zeromq.ZContext;
import org.zeromq.ZMQ;

class ZmqSubSessionTest {
    private ZContext pubCtx;
    private ZMQ.Socket pub;
    private int port;
    private final List<RawMessage> got = new CopyOnWriteArrayList<>();
    private Session session;

    @BeforeEach
    void setUp() {
        pubCtx = new ZContext();
        pub = pubCtx.createSocket(SocketType.PUB);
        port = pub.bindToRandomPort("tcp://127.0.0.1");
    }

    @AfterEach
    void tearDown() {
        if (session != null) {
            session.close();
        }
        pubCtx.close();
    }

    private Session open(List<TopicBinding> bindings, Map<String, String> options) {
        ConnectionConfig cfg = new ConnectionConfig("t", "zeromq-sub", "127.0.0.1", port, bindings, options);
        session = new ZmqSubPlugin().open(cfg, got::add);
        session.start();
        return session;
    }

    /** Polls until the condition holds (max 5 s), running {@code each} between polls. */
    private static boolean await(BooleanSupplier c, Runnable each) {
        long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < end) {
            if (c.getAsBoolean()) {
                return true;
            }
            each.run();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return c.getAsBoolean();
    }

    /** Re-sends a probe until the first message arrives (slow joiner), then drains and clears. */
    private void sync(String topic) {
        assertThat(await(() -> !got.isEmpty(), () -> {
            pub.sendMore(topic);
            pub.send(new byte[] {0});
        })).as("subscription established").isTrue();
        // drain probes still in flight: wait until nothing new arrives for a short quiet period
        int[] last = {-1};
        long[] quietSince = {System.nanoTime()};
        await(() -> {
            if (got.size() != last[0]) {
                last[0] = got.size();
                quietSince[0] = System.nanoTime();
            }
            return System.nanoTime() - quietSince[0] > Duration.ofMillis(150).toNanos();
        }, () -> { });
        got.clear();
    }

    private static List<TopicBinding> all() {
        return List.of(new TopicBinding("", null));
    }

    @Test
    void receivesTwoFrameMessageWithTopicKey() {
        open(all(), Map.of());
        sync("probe");
        pub.sendMore("prices.EUR");
        pub.send(new byte[] {1, 2, 3});
        assertThat(await(() -> !got.isEmpty(), () -> { })).isTrue();
        RawMessage m = got.get(0);
        assertThat(m.key()).isEqualTo("prices.EUR");
        assertThat(m.payload()).containsExactly(1, 2, 3);
        assertThat(m.framingError()).isNull();
        assertThat(session.framesReceived()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void wrongFrameCountIsFlaggedNotDropped() {
        open(all(), Map.of());
        sync("probe");
        pub.sendMore("prices.EUR");
        pub.sendMore(new byte[] {1});
        pub.send(new byte[] {2});
        assertThat(await(() -> !got.isEmpty(), () -> { })).isTrue();
        assertThat(got.get(0).framingError()).isEqualTo("expected 2 frames, got 3");
        assertThat(got.get(0).frames()).hasSize(3);
    }

    @Test
    void onlySubscribedTopicsArrive() {
        open(List.of(new TopicBinding("prices.", null), new TopicBinding("prices.", null)), Map.of());
        sync("prices.probe");
        pub.sendMore("trades.x");
        pub.send(new byte[] {1});
        pub.sendMore("prices.y");
        pub.send(new byte[] {2});
        assertThat(await(() -> !got.isEmpty(), () -> { })).isTrue();
        // give a wrongly delivered trades message a chance to show up
        assertThat(await(() -> got.size() > 1, () -> { })).as("no other message").isFalse();
        assertThat(got).extracting(RawMessage::key).containsExactly("prices.y");
    }

    @Test
    void infoReportsEndpointAndHwm() {
        open(all(), Map.of("rcvHwm", "5000"));
        assertThat(session.info()).containsEntry("RCVHWM", "5000")
                .containsEntry("endpoint", "tcp://127.0.0.1:" + port);
    }

    @Test
    void closeUnderLoadStopsQuickly() throws Exception {
        open(all(), Map.of());
        AtomicBoolean stop = new AtomicBoolean();
        Thread publisher = new Thread(() -> {
            byte[] p = new byte[64];
            while (!stop.get()) {
                pub.sendMore("load");
                pub.send(p);
            }
        });
        publisher.start();
        try {
            assertThat(await(() -> session.framesReceived() > 0, () -> { })).isTrue();
            Thread.sleep(500);
            long t0 = System.nanoTime();
            session.close();
            assertThat(Duration.ofNanos(System.nanoTime() - t0)).isLessThan(Duration.ofSeconds(1));
            assertThat(Thread.getAllStackTraces().keySet())
                    .noneMatch(t -> t.getName().startsWith("zmq-sub-") && t.isAlive());
            session.close(); // idempotent
        } finally {
            stop.set(true);
            publisher.join();
        }
    }

    @Test
    void closeBeforeStartAndDoubleStartAreSafe() {
        ConnectionConfig cfg = new ConnectionConfig("t2", "zeromq-sub", "127.0.0.1", port, all(), Map.of());
        Session s = new ZmqSubPlugin().open(cfg, got::add);
        s.close();
        s.start();
        s.close();
        Session s2 = new ZmqSubPlugin().open(cfg, got::add);
        s2.start();
        s2.start();
        s2.close();
    }

    @Test
    void registeredViaServiceLoader() {
        assertThat(ProtocolRegistry.loadFromServiceLoader().get("zeromq-sub")).isInstanceOf(ZmqSubPlugin.class);
    }
}
