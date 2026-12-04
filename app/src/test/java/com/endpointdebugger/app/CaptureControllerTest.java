package com.endpointdebugger.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.decode.DecoderFactory;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.filter.FilterSyntaxException;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import com.endpointdebugger.core.protocol.ProtocolPlugin;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.protocol.Session;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CaptureControllerTest {
    static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    static final class FakeSession implements Session {
        boolean closed;
        boolean failOnStart;

        @Override
        public void start() {
            if (failOnStart) {
                throw new IllegalStateException("boom");
            }
        }

        @Override
        public void close() {
            closed = true;
        }

        @Override
        public long framesReceived() {
            return 0;
        }

        @Override
        public Map<String, String> info() {
            return Map.of("endpoint", "tcp://fake:1", "rcvhwm", "1000");
        }
    }

    static final class FakePlugin implements ProtocolPlugin {
        Consumer<RawMessage> sink;
        FakeSession session = new FakeSession();

        @Override
        public String id() {
            return "fake-proto";
        }

        @Override
        public String displayName() {
            return "Fake";
        }

        @Override
        public Session open(ConnectionConfig cfg, Consumer<RawMessage> sink) {
            this.sink = sink;
            return session;
        }
    }

    static final class FakeFactory implements DecoderFactory {
        @Override
        public String format() {
            return "fake";
        }

        @Override
        public PayloadDecoder create(DecoderConfig cfg) {
            return payload -> new DecodeResult.Ok("Fake",
                    DecodedNode.group("Fake", "message",
                            List.of(DecodedNode.leaf("symbol", "string",
                                    new String(payload, StandardCharsets.UTF_8)))));
        }

        @Override
        public List<String> messageTypes(Path schema) {
            return List.of("Fake");
        }
    }

    @TempDir Path tmp;
    FakePlugin plugin;
    TestClock clock;
    CaptureController controller;
    final AtomicLong seq = new AtomicLong();

    @BeforeEach
    void setUp() throws IOException {
        plugin = new FakePlugin();
        clock = new TestClock();
        Path schema = Files.writeString(tmp.resolve("schema.txt"), "x");
        controller = newController(schema.toString());
    }

    @AfterEach
    void tearDown() {
        controller.close();
    }

    private CaptureController newController(String schemaPath) {
        ConnectionConfig cfg = new ConnectionConfig("c", "fake-proto", "h", 1,
                List.of(new TopicBinding("", new DecoderConfig("fake", schemaPath, null, Map.of()))), Map.of());
        return new CaptureController(cfg, new ProtocolRegistry(List.of(plugin)),
                new DecoderRegistry(List.of(new FakeFactory())), clock);
    }

    private void push(String symbol) {
        byte[] payload = symbol.getBytes(StandardCharsets.UTF_8);
        plugin.sink.accept(new RawMessage(seq.incrementAndGet(), Instant.now(), symbol,
                List.of(symbol.getBytes(StandardCharsets.UTF_8), payload), null));
    }

    private ViewSnapshot await(Predicate<ViewSnapshot> cond) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        ViewSnapshot v = controller.view();
        while (!cond.test(v) && System.nanoTime() < deadline) {
            Thread.sleep(10);
            v = controller.view();
        }
        assertThat(cond.test(v)).as("condition met within 2 s, last view: %s", v).isTrue();
        return v;
    }

    @Test
    void connectFailsFastOnMissingSchema() {
        CaptureController c = newController("/missing.xml");
        assertThatThrownBy(c::connect).isInstanceOf(SchemaException.class)
                .hasMessage("schema file not found: /missing.xml");
        assertThat(c.view().status()).isEqualTo("disconnected");
        assertThat(plugin.sink).isNull();
    }

    @Test
    void statusWaitingThenReceiving() throws Exception {
        assertThat(controller.view().status()).isEqualTo("disconnected");
        controller.connect();
        assertThat(controller.view().status()).isEqualTo("waiting for messages");
        push("EURUSD");
        assertThat(await(v -> v.rows().size() == 1).status()).isEqualTo("receiving");
    }

    @Test
    void filterApplies() throws Exception {
        controller.connect();
        push("EURUSD");
        push("GBPUSD");
        await(v -> v.rows().size() == 2);
        controller.setFilter("symbol = EURUSD");
        assertThat(controller.view().rows()).hasSize(1);
    }

    @Test
    void invalidFilterKeepsPreviousFilter() throws Exception {
        controller.connect();
        push("EURUSD");
        push("GBPUSD");
        controller.setFilter("symbol = EURUSD");
        await(v -> v.received() == 2 && v.rows().size() == 1);
        assertThatThrownBy(() -> controller.setFilter("symbol =")).isInstanceOf(FilterSyntaxException.class);
        assertThat(controller.view().rows()).hasSize(1);
    }

    @Test
    void pauseFreezesRowsButNotCounters() throws Exception {
        controller.connect();
        push("A");
        push("B");
        await(v -> v.rows().size() == 2);
        controller.setPaused(true);
        push("C");
        push("D");
        push("E");
        ViewSnapshot v = await(s -> s.received() == 5);
        assertThat(v.rows()).hasSize(2);
        assertThat(v.status()).isEqualTo("paused");
        controller.setPaused(false);
        await(s -> s.rows().size() == 5);
    }

    @Test
    void clearEmptiesRowsWhilePaused() throws Exception {
        controller.connect();
        push("A");
        push("B");
        await(v -> v.rows().size() == 2);
        controller.setPaused(true);
        controller.clear();
        assertThat(controller.view().rows()).isEmpty();
        controller.setPaused(false);
        assertThat(controller.view().rows()).isEmpty();
    }

    @Test
    void rateComputedOverOneSecond() throws Exception {
        controller.connect();
        for (int i = 0; i < 100; i++) {
            push("EURUSD");
        }
        clock.advance(Duration.ofSeconds(1));
        assertThat(controller.view().ratePerSecond()).isEqualTo(100.0);
        clock.advance(Duration.ofMillis(500));
        assertThat(controller.view().ratePerSecond()).isEqualTo(100.0);
    }

    @Test
    void sessionInfoExposed() throws Exception {
        controller.connect();
        assertThat(controller.view().sessionInfo()).isEqualTo(plugin.session.info());
    }

    @Test
    void lifecycle() throws Exception {
        controller.connect();
        assertThatThrownBy(controller::connect).isInstanceOf(IllegalStateException.class);
        push("A");
        await(v -> v.received() == 1);
        controller.disconnect();
        controller.disconnect();
        assertThat(plugin.session.closed).isTrue();
        assertThat(controller.view().status()).isEqualTo("disconnected");
        assertThat(controller.view().sessionInfo()).isEmpty();
        controller.connect();
        assertThat(controller.view().received()).isZero();
    }

    @Test
    void failedStartCleansUpAndStaysDisconnected() {
        plugin.session.failOnStart = true;
        assertThatThrownBy(controller::connect).isInstanceOf(IllegalStateException.class);
        assertThat(plugin.session.closed).isTrue();
        assertThat(controller.view().status()).isEqualTo("disconnected");
    }
}
