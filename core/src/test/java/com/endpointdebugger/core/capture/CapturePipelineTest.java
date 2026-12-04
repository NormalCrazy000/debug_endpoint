package com.endpointdebugger.core.capture;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.decode.DecoderFactory;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.DecoderRouter;
import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CapturePipelineTest {

    static final long DEADLINE_MS = 5_000;

    final MessageBuffer buffer = new MessageBuffer(1_000);
    final CountDownLatch gate = new CountDownLatch(1);
    CapturePipeline pipeline;

    @AfterEach
    void tearDown() {
        gate.countDown();
        if (pipeline != null) {
            pipeline.close();
        }
    }

    DecoderRouter router(Path dir, PayloadDecoder decoder) throws Exception {
        Path schema = Files.writeString(dir.resolve("s.xml"), "x");
        DecoderFactory factory = new DecoderFactory() {
            @Override
            public String format() {
                return "fake";
            }

            @Override
            public PayloadDecoder create(DecoderConfig cfg) {
                return decoder;
            }

            @Override
            public List<String> messageTypes(Path s) {
                return List.of();
            }
        };
        return new DecoderRouter(
                List.of(new TopicBinding("", new DecoderConfig("fake", schema.toString(), "T", Map.of()))),
                new DecoderRegistry(List.of(factory)));
    }

    static RawMessage raw(long seq) {
        return new RawMessage(seq, Instant.EPOCH, "k", List.of("k".getBytes(), new byte[] {1}), null);
    }

    static PayloadDecoder okDecoder(Runnable beforeReturn) {
        return payload -> {
            beforeReturn.run();
            return new DecodeResult.Ok("T", DecodedNode.leaf("x", "int", "1"));
        };
    }

    static void await(BooleanSupplier condition, Runnable step) throws InterruptedException {
        long end = System.nanoTime() + DEADLINE_MS * 1_000_000;
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            step.run();
            Thread.sleep(2);
        }
    }

    @Test
    void preservesArrivalOrderWithParallelDecoding(@TempDir Path dir) throws Exception {
        PayloadDecoder slowRandom = okDecoder(() -> {
            try {
                Thread.sleep(ThreadLocalRandom.current().nextInt(4));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        pipeline = new CapturePipeline(
                router(dir, slowRandom), Executors.newFixedThreadPool(4), 1_000, buffer);
        for (long i = 1; i <= 500; i++) {
            pipeline.submit(raw(i));
        }
        await(() -> buffer.size() >= 500, pipeline::drain);

        List<CapturedMessage> got = buffer.snapshot();
        assertThat(got).hasSize(500);
        for (int i = 0; i < 500; i++) {
            assertThat(got.get(i).seq()).isEqualTo(i + 1L);
        }
        assertThat(pipeline.dropped()).isZero();
    }

    PayloadDecoder blocked() {
        return okDecoder(() -> {
            try {
                gate.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    @Test
    void dropsAndCountsWhenQueueFull(@TempDir Path dir) throws Exception {
        pipeline = new CapturePipeline(router(dir, blocked()), Executors.newFixedThreadPool(1), 10, buffer);
        for (long i = 1; i <= 25; i++) {
            pipeline.submit(raw(i));
        }
        assertThat(pipeline.dropped()).isEqualTo(15);
        assertThat(pipeline.received()).isEqualTo(25);

        gate.countDown();
        await(() -> buffer.size() >= 10, pipeline::drain);
        assertThat(buffer.size()).isEqualTo(10);
    }

    @Test
    void submitNeverBlocks(@TempDir Path dir) throws Exception {
        pipeline = new CapturePipeline(router(dir, blocked()), Executors.newFixedThreadPool(1), 10, buffer);
        long start = System.nanoTime();
        for (long i = 1; i <= 100_000; i++) {
            pipeline.submit(raw(i));
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isLessThan(1_000);
        assertThat(pipeline.received()).isEqualTo(100_000);
    }

    @Test
    void scheduledDrainFillsBufferAndCloseIsIdempotent(@TempDir Path dir) throws Exception {
        pipeline = new CapturePipeline(
                router(dir, okDecoder(() -> {})), Executors.newFixedThreadPool(2), 100, buffer);
        pipeline.start();
        for (long i = 1; i <= 20; i++) {
            pipeline.submit(raw(i));
        }
        await(() -> buffer.size() >= 20, () -> {});
        assertThat(buffer.size()).isEqualTo(20);
        pipeline.close();
        pipeline.close();
    }

    @Test
    void errorInDecoderDoesNotStallDraining(@TempDir Path dir) throws Exception {
        AtomicInteger calls = new AtomicInteger();
        PayloadDecoder erroringFirst = payload -> {
            if (calls.getAndIncrement() == 0) {
                throw new AssertionError("fatal");
            }
            return new DecodeResult.Ok("T", DecodedNode.leaf("x", "int", "1"));
        };
        pipeline = new CapturePipeline(router(dir, erroringFirst), Executors.newFixedThreadPool(1), 10, buffer);
        for (long i = 1; i <= 3; i++) {
            pipeline.submit(raw(i));
        }
        await(() -> buffer.size() >= 3, pipeline::drain);

        List<CapturedMessage> got = buffer.snapshot();
        assertThat(got).extracting(CapturedMessage::seq).containsExactly(1L, 2L, 3L);
        assertThat(got.get(0).key()).isEqualTo("k");
        assertThat(got.get(0).receivedAt()).isEqualTo(Instant.EPOCH);
        assertThat(got.get(0).frames()).hasSize(2);
        assertThat(got.get(0).result()).isInstanceOf(DecodeResult.Failed.class);
        assertThat(((DecodeResult.Failed) got.get(0).result()).error()).contains("fatal");
        assertThat(got.get(1).result()).isInstanceOf(DecodeResult.Ok.class);
    }
}
