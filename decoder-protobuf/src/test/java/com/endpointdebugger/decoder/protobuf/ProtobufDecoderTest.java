package com.endpointdebugger.decoder.protobuf;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.endpointdebugger.core.decode.PayloadDecoder;
import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import com.google.protobuf.ByteString;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.DynamicMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProtobufDecoderTest {

    @TempDir Path tmp;

    private ProtocRunner runner;
    private ProtobufDecoderFactory factory;
    private Path trade;

    @BeforeEach
    void setUp() throws Exception {
        runner = new ProtocRunner(tmp.resolve("bin"));
        factory = new ProtobufDecoderFactory(runner);
        trade = Path.of(getClass().getResource("/proto/trade.proto").toURI());
    }

    private PayloadDecoder decoder() throws SchemaException {
        return factory.create(new DecoderConfig("protobuf", trade.toString(), "sample.Trade", Map.of()));
    }

    private byte[] tradeBytes() throws Exception {
        Map<String, Descriptor> types = DescriptorLoader.load(trade, runner);
        Descriptor tradeType = types.get("sample.Trade");
        Descriptor fill = types.get("sample.Trade.Fill");
        Descriptor money = types.get("sample.common.Money");
        DynamicMessage.Builder b = DynamicMessage.newBuilder(tradeType);
        b.setField(tradeType.findFieldByName("symbol"), "EURUSD");
        b.setField(tradeType.findFieldByName("price"), 1.5);
        b.setField(tradeType.findFieldByName("qty"), 7L);
        b.setField(
                tradeType.findFieldByName("side"),
                tradeType.findFieldByName("side").getEnumType().findValueByName("SELL"));
        for (long q : new long[] {3, 4}) {
            b.addRepeatedField(
                    tradeType.findFieldByName("fills"),
                    DynamicMessage.newBuilder(fill)
                            .setField(fill.findFieldByName("price"), 1.4)
                            .setField(fill.findFieldByName("qty"), q)
                            .build());
        }
        b.setField(
                tradeType.findFieldByName("fee"),
                DynamicMessage.newBuilder(money)
                        .setField(money.findFieldByName("currency"), "EUR")
                        .setField(money.findFieldByName("amount"), 0.1)
                        .build());
        b.setField(tradeType.findFieldByName("raw"), ByteString.copyFrom(new byte[] {0x0a, (byte) 0xff}));
        return b.build().toByteArray();
    }

    private static String single(DecodedNode root, String path) {
        List<DecodedNode> found = root.findAll(path);
        assertThat(found).hasSize(1);
        return found.get(0).value();
    }

    @Test
    void resolvesImportsFromSameDirectory() throws Exception {
        assertThat(factory.messageTypes(trade)).contains("sample.Trade", "sample.Trade.Fill", "sample.common.Money");
    }

    @Test
    void decodesAllFieldKinds() throws Exception {
        DecodeResult r = decoder().decode(tradeBytes());
        assertThat(r).isInstanceOf(DecodeResult.Ok.class);
        DecodeResult.Ok ok = (DecodeResult.Ok) r;
        assertThat(ok.typeName()).isEqualTo("sample.Trade");
        assertThat(single(ok.root(), "symbol")).isEqualTo("EURUSD");
        assertThat(single(ok.root(), "price")).isEqualTo("1.5");
        assertThat(single(ok.root(), "qty")).isEqualTo("7");
        assertThat(single(ok.root(), "side")).isEqualTo("SELL");
        assertThat(ok.root().findAll("fills.qty")).extracting(DecodedNode::value).containsExactly("3", "4");
        assertThat(single(ok.root(), "fee.currency")).isEqualTo("EUR");
        assertThat(single(ok.root(), "raw")).isEqualTo("0a ff");
    }

    @Test
    void proto3DefaultsAreShown() throws Exception {
        DecodeResult r = decoder().decode(new byte[0]);
        assertThat(r).isInstanceOf(DecodeResult.Ok.class);
        assertThat(single(((DecodeResult.Ok) r).root(), "qty")).isEqualTo("0");
    }

    @Test
    void unknownFieldsAreShown() throws Exception {
        // field 99, varint 1
        DecodeResult r = decoder().decode(new byte[] {(byte) 0x98, 0x06, 0x01});
        assertThat(r).isInstanceOf(DecodeResult.Ok.class);
        assertThat(((DecodeResult.Ok) r).root().findAll("(unknown fields)")).hasSize(1);
    }

    @Test
    void garbagePayloadFails() throws Exception {
        DecodeResult r = decoder().decode(new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff});
        assertThat(r).isInstanceOf(DecodeResult.Failed.class);
    }

    @Test
    void loadsDescriptorSet() throws Exception {
        Path desc = tmp.resolve("x.desc");
        Files.write(desc, runner.compile(trade).toByteArray());
        assertThat(DescriptorLoader.load(desc, runner)).containsKey("sample.Trade");
    }

    @Test
    void syntaxErrorReportsProtocMessage() throws Exception {
        Path bad = tmp.resolve("bad.proto");
        Files.writeString(bad, "message {");
        assertThatThrownBy(() -> factory.messageTypes(bad))
                .isInstanceOf(SchemaException.class)
                .hasMessageContaining("bad.proto");
    }

    @Test
    void unknownTypeFailsAtCreate() {
        assertThatThrownBy(() ->
                        factory.create(new DecoderConfig("protobuf", trade.toString(), "sample.Nope", Map.of())))
                .isInstanceOf(SchemaException.class)
                .hasMessageContaining("sample.Nope");
    }

    @Test
    void missingMessageTypeFailsAtCreate() {
        assertThatThrownBy(() -> factory.create(new DecoderConfig("protobuf", trade.toString(), " ", Map.of())))
                .isInstanceOf(SchemaException.class)
                .hasMessage("protobuf binding needs a message type");
    }

    @Test
    void loadsOutOfOrderDescriptorSet() throws Exception {
        var set = runner.compile(trade);
        var reversed = com.google.protobuf.DescriptorProtos.FileDescriptorSet.newBuilder();
        for (int i = set.getFileCount() - 1; i >= 0; i--) {
            reversed.addFile(set.getFile(i));
        }
        Path desc = tmp.resolve("rev.desc");
        Files.write(desc, reversed.build().toByteArray());
        assertThat(DescriptorLoader.load(desc, runner)).containsKeys("sample.Trade", "sample.common.Money");
    }

    @Test
    void unsignedValuesAreNotShownNegative() throws Exception {
        Path proto = tmp.resolve("u.proto");
        Files.writeString(proto, "syntax = \"proto3\";\nmessage U { uint64 a = 1; fixed64 b = 2; uint32 c = 3; fixed32 d = 4; }\n");
        var f = new ProtobufDecoderFactory(runner);
        var dec = f.create(new DecoderConfig("protobuf", proto.toString(), "U", Map.of()));
        byte[] ff8 = new byte[8];
        java.util.Arrays.fill(ff8, (byte) 0xff);
        var out = new java.io.ByteArrayOutputStream();
        out.write(new byte[] {0x08, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x01});
        out.write(0x11);
        out.write(ff8);
        out.write(new byte[] {0x18, (byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f});
        out.write(0x25);
        out.write(new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff});
        var root = ((DecodeResult.Ok) dec.decode(out.toByteArray())).root();
        assertThat(single(root, "a")).isEqualTo("18446744073709551615");
        assertThat(single(root, "b")).isEqualTo("18446744073709551615");
        assertThat(single(root, "c")).isEqualTo("4294967295");
        assertThat(single(root, "d")).isEqualTo("4294967295");
    }
}
