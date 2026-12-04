package com.endpointdebugger.decoder.sbe;

import com.endpointdebugger.core.decode.DecoderFactory;
import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.model.DecoderConfig;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import uk.co.real_logic.sbe.ir.Ir;
import uk.co.real_logic.sbe.ir.Token;

/** Registers the "sbe" format; schemas are SBE XML files read at runtime. */
public class SbeDecoderFactory implements DecoderFactory {

    @Override
    public String format() {
        return "sbe";
    }

    @Override
    public PayloadDecoder create(DecoderConfig cfg) throws SchemaException {
        if (cfg.schemaPath() == null) {
            throw new SchemaException("SBE decoder needs a schema path");
        }
        return new SbeDecoder(Path.of(cfg.schemaPath()));
    }

    @Override
    public List<String> messageTypes(Path schema) throws SchemaException {
        Ir ir = SbeDecoder.loadIr(schema);
        List<String> names = new ArrayList<>();
        for (List<Token> message : ir.messages()) {
            names.add(message.get(0).name());
        }
        return names;
    }
}
