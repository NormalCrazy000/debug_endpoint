package com.endpointdebugger.core.model;

import java.time.Instant;
import java.util.List;

/** A message as received from the wire. {@code framingError} is null when well formed. */
public record RawMessage(long seq, Instant receivedAt, String key, List<byte[]> frames, String framingError) {

    public RawMessage {
        frames = frames == null ? List.of() : List.copyOf(frames);
    }

    /** The last frame, or null if the message is malformed or has no frames. */
    public byte[] payload() {
        if (framingError != null || frames.isEmpty()) {
            return null;
        }
        return frames.get(frames.size() - 1);
    }
}
