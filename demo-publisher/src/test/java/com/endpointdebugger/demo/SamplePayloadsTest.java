package com.endpointdebugger.demo;

import static org.assertj.core.api.Assertions.assertThat;

import com.endpointdebugger.core.model.DecodeResult;
import com.endpointdebugger.core.model.DecodedNode;
import com.endpointdebugger.core.model.DecoderConfig;
import com.endpointdebugger.decoder.protobuf.ProtobufDecoderFactory;
import com.endpointdebugger.decoder.sbe.SbeDecoder;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SamplePayloadsTest {

    // Gradle runs tests with the module directory as the working directory
    private static final Path SAMPLES = Path.of("..", "samples");

    private static List<String> values(DecodedNode root, String path) {
        return root.findAll(path).stream().map(DecodedNode::value).toList();
    }

    @Test
    void marketDataDecodesWithSbeDecoder() throws Exception {
        SbeDecoder decoder = new SbeDecoder(SAMPLES.resolve("market-data.xml"));
        DecodeResult result = decoder.decode(SamplePayloads.marketData(3));
        assertThat(result).isInstanceOf(DecodeResult.Ok.class);
        DecodeResult.Ok ok = (DecodeResult.Ok) result;
        assertThat(ok.typeName()).isEqualTo("MarketData");
        assertThat(values(ok.root(), "symbol")).containsExactly("GBPUSD");
        assertThat(values(ok.root(), "bid")).containsExactly("1.0803");
    }

    @Test
    void tradeDecodesWithProtobufDecoder() throws Exception {
        SamplePayloads.useSamples(SAMPLES);
        String proto = SAMPLES.resolve("proto").resolve("trade.proto").toString();
        var decoder = new ProtobufDecoderFactory()
                .create(new DecoderConfig("protobuf", proto, "sample.Trade", Map.of()));
        DecodeResult result = decoder.decode(SamplePayloads.trade(3));
        assertThat(result).isInstanceOf(DecodeResult.Ok.class);
        DecodeResult.Ok ok = (DecodeResult.Ok) result;
        assertThat(values(ok.root(), "symbol")).containsExactly("GBPUSD");
    }
}
