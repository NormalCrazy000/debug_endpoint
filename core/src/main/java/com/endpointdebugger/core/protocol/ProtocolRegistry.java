package com.endpointdebugger.core.protocol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;

/** Looks up {@link ProtocolPlugin} instances by id. */
public final class ProtocolRegistry {
    private final Map<String, ProtocolPlugin> plugins = new LinkedHashMap<>();

    public ProtocolRegistry(List<ProtocolPlugin> plugins) {
        for (ProtocolPlugin p : plugins) {
            this.plugins.put(p.id(), p);
        }
    }

    public static ProtocolRegistry loadFromServiceLoader() {
        return new ProtocolRegistry(ServiceLoader.load(ProtocolPlugin.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList());
    }

    public List<ProtocolPlugin> all() {
        return List.copyOf(plugins.values());
    }

    public ProtocolPlugin get(String id) {
        ProtocolPlugin p = plugins.get(id);
        if (p == null) {
            throw new IllegalArgumentException("unknown protocol: " + id);
        }
        return p;
    }
}
