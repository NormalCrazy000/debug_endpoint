package com.endpointdebugger.core.model;

import java.time.Instant;
import java.util.List;

/** A received message together with its decode result. */
public record CapturedMessage(long seq, Instant receivedAt, String key, List<byte[]> frames, DecodeResult result) {

    public CapturedMessage {
        frames = frames == null ? List.of() : List.copyOf(frames);
    }

    /** Byte length of the last frame, or 0 if there are no frames. */
    public int payloadSize() {
        return frames.isEmpty() ? 0 : frames.get(frames.size() - 1).length;
    }
}
