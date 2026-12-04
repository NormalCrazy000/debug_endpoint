package com.endpointdebugger.core.capture;

import com.endpointdebugger.core.decode.DecoderRouter;
import com.endpointdebugger.core.model.CapturedMessage;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.RawMessage;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Decodes messages on a pool while preserving arrival order. Submitting never blocks: when the
 * pending queue is full the message is dropped and counted.
 */
public final class CapturePipeline implements AutoCloseable {
    public static final int DEFAULT_QUEUE_CAPACITY = 50_000;
    private static final long DRAIN_INTERVAL_MS = 20;

    private final DecoderRouter router;
    private final ExecutorService decodePool;
    private final MessageBuffer buffer;
    private final ArrayBlockingQueue<Future<CapturedMessage>> pending;
    private final AtomicLong received = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();
    private ScheduledExecutorService scheduler;
    private boolean closed;

    public CapturePipeline(DecoderRouter router, ExecutorService decodePool, int queueCapacity, MessageBuffer buffer) {
        this.router = router;
        this.decodePool = decodePool;
        this.buffer = buffer;
        this.pending = new ArrayBlockingQueue<>(queueCapacity);
    }

    /**
     * Must be called from exactly one (receive) thread: the check of remaining capacity followed by
     * the add is not atomic and relies on there being a single producer.
     */
    public void submit(RawMessage raw) {
        received.incrementAndGet();
        if (pending.remainingCapacity() == 0) {
            dropped.incrementAndGet();
            return;
        }
        pending.add(decodePool.submit(() -> decode(raw)));
    }

    /** Decodes on the pool; any Throwable (even an Error) becomes Failed so the message keeps its identity. */
    private CapturedMessage decode(RawMessage raw) {
        DecodeResult result;
        try {
            result = router.decode(raw);
        } catch (Throwable t) {
            result = new DecodeResult.Failed(t.toString());
        }
        return new CapturedMessage(raw.seq(), raw.receivedAt(), raw.key(), raw.frames(), result);
    }

    /**
     * Moves completed decodes, in arrival order, into the buffer and returns how many were moved.
     * Synchronized so that a direct call while the scheduler runs is still safe.
     */
    public synchronized int drain() {
        int n = 0;
        Future<CapturedMessage> head;
        while ((head = pending.peek()) != null && head.isDone()) {
            pending.poll();
            buffer.add(resultOf(head));
            n++;
        }
        return n;
    }

    private static CapturedMessage resultOf(Future<CapturedMessage> done) {
        try {
            return done.get();
        } catch (ExecutionException e) {
            // decode() catches Throwable, so this is a last resort; never stall draining.
            return failed(e.getCause() == null ? e : e.getCause());
        } catch (InterruptedException | RuntimeException e) {
            // RuntimeException covers CancellationException (pool shut down).
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return failed(e);
        }
    }

    private static CapturedMessage failed(Throwable t) {
        return new CapturedMessage(0, null, null, null, new DecodeResult.Failed(t.toString()));
    }

    /** Schedules {@link #drain()} every 20 ms on a daemon thread. */
    public synchronized void start() {
        if (scheduler != null || closed) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "capture-drain");
            t.setDaemon(true);
            return t;
        });
        scheduler.scheduleWithFixedDelay(this::drain, DRAIN_INTERVAL_MS, DRAIN_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    public long received() {
        return received.get();
    }

    public long dropped() {
        return dropped.get();
    }

    /** Idempotent; stops the scheduler and the pool, waiting at most about one second in total. */
    @Override
    public void close() {
        ScheduledExecutorService s;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            s = scheduler;
        }
        if (s != null) {
            s.shutdownNow();
        }
        decodePool.shutdownNow();
        try {
            if (s != null) {
                s.awaitTermination(500, TimeUnit.MILLISECONDS);
            }
            decodePool.awaitTermination(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
