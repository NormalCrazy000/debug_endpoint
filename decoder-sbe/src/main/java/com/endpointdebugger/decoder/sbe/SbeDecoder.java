package com.endpointdebugger.decoder.sbe;

import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.model.DecodeResult;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.agrona.concurrent.UnsafeBuffer;
import uk.co.real_logic.sbe.ir.Ir;
import uk.co.real_logic.sbe.ir.Token;
import uk.co.real_logic.sbe.otf.OtfHeaderDecoder;
import uk.co.real_logic.sbe.otf.OtfMessageDecoder;
import uk.co.real_logic.sbe.xml.IrGenerator;
import uk.co.real_logic.sbe.xml.ParserOptions;
import uk.co.real_logic.sbe.xml.XmlSchemaParser;

/**
 * Decodes SBE messages with the OTF decoder. The parsed IR and header decoder are immutable and shared;
 * the listener and buffer are created per call, so one instance is safe on several threads.
 */
public final class SbeDecoder implements PayloadDecoder {

    private final Ir ir;
    private final OtfHeaderDecoder headerDecoder;

    public SbeDecoder(Path schema) throws SchemaException {
        this.ir = loadIr(schema);
        this.headerDecoder = new OtfHeaderDecoder(ir.headerStructure());
    }

    static Ir loadIr(Path schema) throws SchemaException {
        try (InputStream in = Files.newInputStream(schema)) {
            ParserOptions options =
                    ParserOptions.builder().stopOnError(true).suppressOutput(true).build();
            return new IrGenerator().generate(XmlSchemaParser.parse(in, options));
        } catch (Exception e) {
            throw new SchemaException("Cannot load SBE schema " + schema + ": " + e.getMessage(), e);
        }
    }

    @Override
    public DecodeResult decode(byte[] payload) {
        try {
            int headerLength = headerDecoder.encodedLength();
            if (payload.length < headerLength) {
                return new DecodeResult.Failed(
                        "truncated: " + payload.length + " bytes, message header needs " + headerLength);
            }
            UnsafeBuffer buffer = new UnsafeBuffer(payload);
            int templateId = headerDecoder.getTemplateId(buffer, 0);
            int blockLength = headerDecoder.getBlockLength(buffer, 0);
            int actingVersion = headerDecoder.getSchemaVersion(buffer, 0);
            List<Token> tokens = ir.getMessage(templateId);
            if (tokens == null) {
                return new DecodeResult.Failed("unknown templateId " + templateId);
            }
            if (payload.length < headerLength + blockLength) {
                return new DecodeResult.Failed("truncated: " + payload.length + " bytes, header + root block need "
                        + (headerLength + blockLength));
            }
            TreeBuildingTokenListener listener = new TreeBuildingTokenListener();
            OtfMessageDecoder.decode(buffer, headerLength, actingVersion, blockLength, tokens, listener);
            return new DecodeResult.Ok(tokens.get(0).name(), listener.root());
        } catch (RuntimeException e) {
            return new DecodeResult.Failed("SBE decode failed: " + e);
        }
    }
}
