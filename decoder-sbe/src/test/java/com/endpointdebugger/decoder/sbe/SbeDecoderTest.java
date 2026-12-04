package com.endpointdebugger.decoder.sbe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.decode.DecoderRegistry;
import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.co.real_logic.sbe.ir.Ir;
import uk.co.real_logic.sbe.xml.IrGenerator;
import uk.co.real_logic.sbe.xml.ParserOptions;
import uk.co.real_logic.sbe.xml.XmlSchemaParser;

class SbeDecoderTest {

    private static final int MARKET_DATA_BLOCK_LENGTH = 23; // 6 + 8 + 8 + 1
    private static Path schema;
    private static PayloadDecoder decoder;

    @BeforeAll
    static void setUp() throws Exception {
        schema = Path.of(SbeDecoderTest.class.getResource("/market-data.xml").toURI());
        decoder = new SbeDecoderFactory().create(new DecoderConfig("sbe", schema.toString(), null, Map.of()));
    }

    private static ByteBuffer header(int size, int blockLength, int templateId) {
        ByteBuffer b = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) blockLength).putShort((short) templateId).putShort((short) 1).putShort((short) 0);
        return b;
    }

    private static byte[] marketDataBytes() {
        ByteBuffer b = header(8 + MARKET_DATA_BLOCK_LENGTH + 4 + 2 * 16, MARKET_DATA_BLOCK_LENGTH, 1);
        b.put("EURUSD".getBytes(StandardCharsets.US_ASCII));
        b.putDouble(1.0842).putDouble(1.0844).put((byte) 1);
        b.putShort((short) 16).putShort((short) 2);
        b.putDouble(1.08).putLong(100);
        b.putDouble(1.09).putLong(200);
        return b.array();
    }

    private static byte[] heartbeatBytes(int templateId) {
        ByteBuffer b = header(16, 8, templateId);
        b.putLong(42);
        return b.array();
    }

    private static List<String> values(DecodedNode root, String path) {
        return root.findAll(path).stream().map(DecodedNode::value).toList();
    }

    @Test
    void schemaBlockLengthMatchesTestConstant() throws Exception {
        try (InputStream in = Files.newInputStream(schema)) {
            Ir ir = new IrGenerator().generate(XmlSchemaParser.parse(in, ParserOptions.DEFAULT));
            assertThat(ir.getMessage(1).get(0).encodedLength()).isEqualTo(MARKET_DATA_BLOCK_LENGTH);
        }
    }

    @Test
    void decodesFixedFieldsByTemplateId() {
        DecodeResult result = decoder.decode(marketDataBytes());
        assertThat(result).isInstanceOf(DecodeResult.Ok.class);
        DecodeResult.Ok ok = (DecodeResult.Ok) result;
        assertThat(ok.typeName()).isEqualTo("MarketData");
        assertThat(values(ok.root(), "symbol")).containsExactly("EURUSD");
        assertThat(values(ok.root(), "bid")).containsExactly("1.0842");
        assertThat(values(ok.root(), "ask")).containsExactly("1.0844");
        assertThat(values(ok.root(), "side")).containsExactly("SELL");
    }

    @Test
    void decodesRepeatingGroup() {
        DecodeResult.Ok ok = (DecodeResult.Ok) decoder.decode(marketDataBytes());
        assertThat(values(ok.root(), "levels.price")).containsExactly("1.08", "1.09");
        assertThat(values(ok.root(), "levels.qty")).containsExactly("100", "200");
    }

    @Test
    void selectsSecondMessageByTemplateId() {
        DecodeResult result = decoder.decode(heartbeatBytes(2));
        assertThat(result).isInstanceOf(DecodeResult.Ok.class);
        DecodeResult.Ok ok = (DecodeResult.Ok) result;
        assertThat(ok.typeName()).isEqualTo("Heartbeat");
        assertThat(values(ok.root(), "ts")).containsExactly("42");
    }

    @Test
    void unknownTemplateIdFails() {
        DecodeResult result = decoder.decode(heartbeatBytes(99));
        assertThat(result).isInstanceOf(DecodeResult.Failed.class);
        assertThat(((DecodeResult.Failed) result).error()).contains("unknown templateId 99");
    }

    @Test
    void truncatedPayloadFails() {
        byte[] full = marketDataBytes();
        assertThat(decoder.decode(Arrays.copyOf(full, 5))).isInstanceOf(DecodeResult.Failed.class);
        assertThat(decoder.decode(Arrays.copyOf(full, 11))).isInstanceOf(DecodeResult.Failed.class);
        // cut inside the repeating group
        assertThat(decoder.decode(Arrays.copyOf(full, full.length - 3))).isInstanceOf(DecodeResult.Failed.class);
    }

    @Test
    void invalidSchemaFailsAtCreate() throws Exception {
        Path bad = Files.createTempFile("bad-schema", ".xml");
        try {
            Files.writeString(bad, "<xml/>");
            assertThatThrownBy(() -> new SbeDecoderFactory()
                            .create(new DecoderConfig("sbe", bad.toString(), null, Map.of())))
                    .isInstanceOf(SchemaException.class)
                    .hasMessageContaining(bad.toString());
        } finally {
            Files.deleteIfExists(bad);
        }
    }

    @Test
    void listsMessageTypes() throws Exception {
        assertThat(new SbeDecoderFactory().messageTypes(schema)).containsExactlyInAnyOrder("MarketData", "Heartbeat");
    }

    @Test
    void registeredViaServiceLoader() {
        assertThat(DecoderRegistry.loadFromServiceLoader().formats()).contains("sbe");
    }
}
