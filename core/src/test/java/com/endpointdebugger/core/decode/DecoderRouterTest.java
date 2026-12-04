package com.endpointdebugger.core.decode;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DecoderRouterTest {

    final AtomicInteger calls = new AtomicInteger();
    RuntimeException toThrow;

    /** Decoders return Ok(typeName = the binding's topic); the topic travels in DecoderConfig.messageType. */
    final DecoderFactory factory = new DecoderFactory() {
        @Override
        public String format() {
            return "fake";
        }

        @Override
        public PayloadDecoder create(DecoderConfig cfg) {
            return payload -> {
                calls.incrementAndGet();
                if (toThrow != null) {
                    throw toThrow;
                }
                return new DecodeResult.Ok(cfg.messageType(), DecodedNode.leaf("x", "int", "1"));
            };
        }

        @Override
        public List<String> messageTypes(Path schema) {
            return List.of();
        }
    };

    Path schema;

    @BeforeEach
    void schemaFile(@TempDir Path dir) throws IOException {
        schema = Files.writeString(dir.resolve("s.xml"), "x");
    }

    TopicBinding binding(String topic) {
        return new TopicBinding(topic, new DecoderConfig("fake", schema.toString(), topic, Map.of()));
    }

    DecoderRouter router(String... topics) throws SchemaException {
        return new DecoderRouter(
                java.util.Arrays.stream(topics).map(this::binding).toList(),
                new DecoderRegistry(List.of(factory)));
    }

    static RawMessage msg(String key) {
        return new RawMessage(1, Instant.EPOCH, key, List.of(key.getBytes(), new byte[] {1}), null);
    }

    static String typeOf(DecodeResult r) {
        return ((DecodeResult.Ok) r).typeName();
    }

    @Test
    void emptyTopicMatchesEverythingButLongestPrefixWins() throws Exception {
        DecoderRouter r = router("", "prices.", "prices.EUR");
        assertThat(typeOf(r.decode(msg("prices.EURUSD")))).isEqualTo("prices.EUR");
        assertThat(typeOf(r.decode(msg("prices.GBP")))).isEqualTo("prices.");
        assertThat(typeOf(r.decode(msg("other")))).isEqualTo("");
    }

    @Test
    void noMatchFails() throws Exception {
        assertThat(router("prices.").decode(msg("trades.x")))
                .isEqualTo(new DecodeResult.Failed("no decoder bound for topic 'trades.x'"));
    }

    @Test
    void framingErrorPassesThrough() throws Exception {
        RawMessage bad = new RawMessage(1, Instant.EPOCH, "prices.x", List.of(), "expected 2 frames, got 3");
        assertThat(router("").decode(bad)).isEqualTo(new DecodeResult.Failed("expected 2 frames, got 3"));
        assertThat(calls).hasValue(0);
    }

    @Test
    void decoderExceptionBecomesFailed() throws Exception {
        toThrow = new IllegalStateException("boom");
        DecodeResult r = router("").decode(msg("k"));
        assertThat(r).isInstanceOf(DecodeResult.Failed.class);
        assertThat(((DecodeResult.Failed) r).error()).contains("boom");
    }
}
