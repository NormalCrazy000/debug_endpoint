package com.endpointdebugger.core.model;

import java.util.Map;

/** Decoder selection. {@code messageType} is null for SBE. */
public record DecoderConfig(String format, String schemaPath, String messageType, Map<String, String> options) {

    public DecoderConfig {
        options = options == null ? Map.of() : Map.copyOf(options);
    }
}
