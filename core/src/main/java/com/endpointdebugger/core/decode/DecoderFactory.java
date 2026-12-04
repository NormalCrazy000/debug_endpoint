package com.endpointdebugger.core.decode;

import com.endpointdebugger.core.model.DecoderConfig;
import java.nio.file.Path;
import java.util.List;

/** Creates decoders for one schema format (for example "sbe" or "protobuf"). */
public interface DecoderFactory {
    String format();

    PayloadDecoder create(DecoderConfig cfg) throws SchemaException;

    List<String> messageTypes(Path schema) throws SchemaException;
}
