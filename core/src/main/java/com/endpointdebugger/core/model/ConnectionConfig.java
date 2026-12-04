package com.endpointdebugger.core.model;

import java.util.List;
import java.util.Map;

/** A saved endpoint connection. */
public record ConnectionConfig(String name, String protocol, String host, int port,
                               List<TopicBinding> bindings, Map<String, String> options) {

    public ConnectionConfig {
        bindings = bindings == null ? List.of() : List.copyOf(bindings);
        options = options == null ? Map.of() : Map.copyOf(options);
    }
}
