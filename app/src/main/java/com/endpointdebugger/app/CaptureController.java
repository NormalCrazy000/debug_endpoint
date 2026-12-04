package com.endpointdebugger.app;

import com.endpointdebugger.core.capture.CapturePipeline;
import com.endpointdebugger.core.capture.MessageBuffer;
import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.DecoderRouter;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.filter.FilterSyntaxException;
import com.endpointdebugger.core.filter.MessageFilter;
import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.ConnectionConfig;
import com.endpointdebugger.core.protocol.ProtocolRegistry;
import com.endpointdebugger.core.protocol.Session;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * UI-facing capture logic without JavaFX. The control methods and {@link #view()} are meant to be
 * called from one (UI) thread; the counters read from the pipeline are thread-safe.
 */
public final class CaptureController implements AutoCloseable {
    private static final Duration RATE_WINDOW = Duration.ofSeconds(1);

    private final ConnectionConfig config;
    private final ProtocolRegistry protocols;
    private final DecoderRegistry decoders;
    private final Clock clock;

    private MessageBuffer buffer;
    private CapturePipeline pipeline;
    private Session session;

    private MessageFilter filter = MessageFilter.MATCH_ALL;
    private boolean paused;
    /** Unfiltered snapshot taken when pausing, so a filter change while paused can re-filter it. */
    private List<CapturedMessage> frozen = List.of();

    private Instant rateAt;
    private long rateReceived;
    private double rate;

    public CaptureController(ConnectionConfig config, ProtocolRegistry protocols, DecoderRegistry decoders,
                             Clock clock) {
        this.config = config;
        this.protocols = protocols;
        this.decoders = decoders;
        this.clock = clock;
    }

    /** Builds the router first so a bad schema fails before anything is opened. */
    public void connect() throws SchemaException {
        if (pipeline != null) {
            throw new IllegalStateException("already connected");
        }
        DecoderRouter router = new DecoderRouter(config.bindings(), decoders);
        MessageBuffer newBuffer = new MessageBuffer(bufferCapacity());
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "decode");
            t.setDaemon(true);
            return t;
        });
        CapturePipeline newPipeline = new CapturePipeline(router, pool, CapturePipeline.DEFAULT_QUEUE_CAPACITY,
                newBuffer);
        Session newSession = null;
        try {
            newSession = protocols.get(config.protocol()).open(config, newPipeline::submit);
            newPipeline.start();
            newSession.start();
        } catch (RuntimeException e) {
            if (newSession != null) {
                newSession.close();
            }
            newPipeline.close();
            throw e;
        }
        buffer = newBuffer;
        pipeline = newPipeline;
        session = newSession;
        paused = false;
        frozen = List.of();
        rateAt = clock.instant();
        rateReceived = 0;
        rate = 0;
    }

    private int bufferCapacity() {
        String v = config.options().get("bufferCapacity");
        if (v == null) {
            return MessageBuffer.DEFAULT_CAPACITY;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid bufferCapacity: " + v, e);
        }
    }

    /** Closes the session first so nothing submits to a closed pipeline. Idempotent. */
    public void disconnect() {
        Session s = session;
        CapturePipeline p = pipeline;
        session = null;
        pipeline = null;
        buffer = null;
        paused = false;
        frozen = List.of();
        if (s != null) {
            s.close();
        }
        if (p != null) {
            p.close();
        }
    }

    public void setPaused(boolean pause) {
        if (buffer == null || pause == paused) {
            return;
        }
        paused = pause;
        frozen = pause ? buffer.snapshot() : List.of();
    }

    public void clear() {
        if (buffer != null) {
            buffer.clear();
        }
        frozen = List.of();
    }

    /** On a syntax error the previous filter stays active. */
    public void setFilter(String expr) throws FilterSyntaxException {
        filter = MessageFilter.parse(expr);
    }

    public ViewSnapshot view() {
        if (pipeline == null) {
            return new ViewSnapshot(List.of(), 0, 0, 0, "disconnected", Map.of());
        }
        long received = pipeline.received();
        updateRate(received);
        List<CapturedMessage> source = paused ? frozen : buffer.snapshot();
        List<CapturedMessage> rows = filter == MessageFilter.MATCH_ALL
                ? source
                : source.stream().filter(filter::test).toList();
        String status = paused ? "paused" : received == 0 ? "waiting for messages" : "receiving";
        return new ViewSnapshot(rows, received, pipeline.dropped(), rate, status, session.info());
    }

    private void updateRate(long received) {
        Instant now = clock.instant();
        Duration elapsed = Duration.between(rateAt, now);
        if (elapsed.compareTo(RATE_WINDOW) >= 0) {
            rate = (received - rateReceived) / (elapsed.toNanos() / 1e9);
            rateAt = now;
            rateReceived = received;
        }
    }

    @Override
    public void close() {
        disconnect();
    }
}
