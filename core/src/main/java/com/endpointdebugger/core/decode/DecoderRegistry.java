package com.endpointdebugger.core.decode;

import com.endpointdebugger.core.model.DecoderConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;

/** Looks up {@link DecoderFactory} instances by format name. */
public final class DecoderRegistry {
    private final Map<String, DecoderFactory> factories = new LinkedHashMap<>();

    public DecoderRegistry(List<DecoderFactory> factories) {
        for (DecoderFactory f : factories) {
            this.factories.put(f.format(), f);
        }
    }

    public static DecoderRegistry loadFromServiceLoader() {
        return new DecoderRegistry(ServiceLoader.load(DecoderFactory.class).stream()
                .map(ServiceLoader.Provider::get)
                .toList());
    }

    public Set<String> formats() {
        return Set.copyOf(factories.keySet());
    }

    public PayloadDecoder create(DecoderConfig cfg) throws SchemaException {
        DecoderFactory factory = factory(cfg.format());
        requireSchemaFile(cfg.schemaPath());
        return factory.create(cfg);
    }

    public List<String> messageTypes(String format, String schemaPath) throws SchemaException {
        DecoderFactory factory = factory(format);
        requireSchemaFile(schemaPath);
        return factory.messageTypes(Path.of(schemaPath));
    }

    private DecoderFactory factory(String format) throws SchemaException {
        DecoderFactory f = factories.get(format);
        if (f == null) {
            throw new SchemaException("unknown format: " + format);
        }
        return f;
    }

    private static void requireSchemaFile(String schemaPath) throws SchemaException {
        if (schemaPath == null || !Files.isRegularFile(Path.of(schemaPath))) {
            throw new SchemaException("schema file not found: " + schemaPath);
        }
    }
}
