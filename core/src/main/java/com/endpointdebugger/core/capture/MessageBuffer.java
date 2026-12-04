package com.endpointdebugger.core.capture;

import com.endpointdebugger.core.model.CapturedMessage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Thread-safe ring buffer of captured messages; the oldest is evicted when full. */
public final class MessageBuffer {
    public static final int DEFAULT_CAPACITY = 10_000;

    private final int capacity;
    private final ArrayDeque<CapturedMessage> items = new ArrayDeque<>();

    public MessageBuffer(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        this.capacity = capacity;
    }

    public synchronized void add(CapturedMessage m) {
        if (items.size() >= capacity) {
            items.pollFirst();
        }
        items.addLast(m);
    }

    /** Oldest first. */
    public synchronized List<CapturedMessage> snapshot() {
        return new ArrayList<>(items);
    }

    public synchronized void clear() {
        items.clear();
    }

    public synchronized int size() {
        return items.size();
    }
}
