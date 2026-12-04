package com.endpointdebugger.decoder.protobuf;

import com.endpointdebugger.core.decode.DecoderFactory;
import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.model.DecoderConfig;
import com.google.protobuf.Descriptors.Descriptor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Registers the "protobuf" format; schemas are .proto sources or descriptor sets read at runtime. */
public class ProtobufDecoderFactory implements DecoderFactory {

    private final ProtocRunner runner;

    public ProtobufDecoderFactory() {
        this(new ProtocRunner());
    }

    ProtobufDecoderFactory(ProtocRunner runner) {
        this.runner = runner;
    }

    @Override
    public String format() {
        return "protobuf";
    }

    @Override
    public PayloadDecoder create(DecoderConfig cfg) throws SchemaException {
        if (cfg.schemaPath() == null || cfg.schemaPath().isBlank()) {
            throw new SchemaException("protobuf binding needs a schema path");
        }
        if (cfg.messageType() == null || cfg.messageType().isBlank()) {
            throw new SchemaException("protobuf binding needs a message type");
        }
        Map<String, Descriptor> types = DescriptorLoader.load(Path.of(cfg.schemaPath()), runner);
        Descriptor type = types.get(cfg.messageType());
        if (type == null) {
            throw new SchemaException("message type " + cfg.messageType() + " not found in " + cfg.schemaPath());
        }
        return new ProtobufDecoder(type);
    }

    @Override
    public List<String> messageTypes(Path schema) throws SchemaException {
        return new ArrayList<>(DescriptorLoader.load(schema, runner).keySet());
    }
}
