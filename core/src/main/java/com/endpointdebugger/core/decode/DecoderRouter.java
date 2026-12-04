package com.endpointdebugger.core.decode;

import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.RawMessage;
import com.endpointdebugger.core.model.TopicBinding;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Chooses a decoder per message by longest topic-prefix match. */
public final class DecoderRouter {
    private record Route(String topic, PayloadDecoder decoder) {}

    /** Sorted by topic length, longest first, so the first prefix match is the longest. */
    private final List<Route> routes = new ArrayList<>();

    public DecoderRouter(List<TopicBinding> bindings, DecoderRegistry registry) throws SchemaException {
        for (TopicBinding b : bindings) {
            routes.add(new Route(b.topic(), registry.create(b.decoder())));
        }
        routes.sort(Comparator.comparingInt((Route r) -> r.topic().length()).reversed());
    }

    public DecodeResult decode(RawMessage msg) {
        if (msg.framingError() != null) {
            return new DecodeResult.Failed(msg.framingError());
        }
        String key = msg.key() == null ? "" : msg.key();
        for (Route r : routes) {
            if (key.startsWith(r.topic())) {
                try {
                    return r.decoder().decode(msg.payload());
                } catch (RuntimeException e) {
                    return new DecodeResult.Failed(e.toString());
                }
            }
        }
        return new DecodeResult.Failed("no decoder bound for topic '" + msg.key() + "'");
    }
}
