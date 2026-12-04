package com.endpointdebugger.demo;

import com.endpointdebugger.core.decode.SchemaException;
import com.endpointdebugger.decoder.protobuf.DescriptorLoader;
import com.google.protobuf.ByteString;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.DynamicMessage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Builds sample payloads: SBE MarketData (samples/market-data.xml) and protobuf sample.Trade. */
public final class SamplePayloads {

    private static final int MARKET_DATA_BLOCK_LENGTH = 23; // 6 + 8 + 8 + 1
    private static final int LEVEL_LENGTH = 16; // 8 + 8
    private static final String[] SYMBOLS = {"EURUSD", "GBPUSD"};

    private static Path samplesDir = Path.of("samples");
    private static Descriptor tradeType;

    private SamplePayloads() {}

    /** Sets the samples directory used to find proto/trade.proto; call before {@link #trade(long)}. */
    public static synchronized void useSamples(Path dir) {
        samplesDir = dir;
        tradeType = null;
    }

    public static byte[] marketData(long i) {
        ByteBuffer b = ByteBuffer.allocate(8 + MARKET_DATA_BLOCK_LENGTH + 4 + 2 * LEVEL_LENGTH)
                .order(ByteOrder.LITTLE_ENDIAN);
        b.putShort((short) MARKET_DATA_BLOCK_LENGTH).putShort((short) 1).putShort((short) 1).putShort((short) 0);
        double bid = 1.08 + (i % 100) / 10000.0;
        b.put(symbol(i).getBytes(StandardCharsets.US_ASCII));
        b.putDouble(bid).putDouble(bid + 0.0002).put((byte) (i % 2));
        b.putShort((short) LEVEL_LENGTH).putShort((short) 2);
        b.putDouble(bid).putLong(100);
        b.putDouble(bid - 0.0001).putLong(200);
        return b.array();
    }

    public static byte[] trade(long i) {
        Descriptor trade = tradeType();
        Descriptor fill = trade.findNestedTypeByName("Fill");
        Descriptor money = trade.findFieldByName("fee").getMessageType();
        double price = 1.08 + (i % 100) / 10000.0;
        DynamicMessage.Builder b = DynamicMessage.newBuilder(trade)
                .setField(trade.findFieldByName("symbol"), symbol(i))
                .setField(trade.findFieldByName("price"), price)
                .setField(trade.findFieldByName("qty"), 1000L + i % 10)
                .setField(
                        trade.findFieldByName("side"),
                        trade.findFieldByName("side").getEnumType().findValueByNumber(1 + (int) (i % 2)))
                .setField(
                        trade.findFieldByName("fee"),
                        DynamicMessage.newBuilder(money)
                                .setField(money.findFieldByName("currency"), "USD")
                                .setField(money.findFieldByName("amount"), 0.5)
                                .build())
                .setField(trade.findFieldByName("raw"), ByteString.copyFrom(new byte[] {1, 2, 3}));
        for (int n = 0; n < 2; n++) {
            b.addRepeatedField(
                    trade.findFieldByName("fills"),
                    DynamicMessage.newBuilder(fill)
                            .setField(fill.findFieldByName("price"), price + n * 0.0001)
                            .setField(fill.findFieldByName("qty"), 500L)
                            .build());
        }
        return b.build().toByteArray();
    }

    private static String symbol(long i) {
        return SYMBOLS[(int) (i % 2)];
    }

    private static synchronized Descriptor tradeType() {
        if (tradeType == null) {
            try {
                tradeType = DescriptorLoader.load(samplesDir.resolve("proto").resolve("trade.proto"))
                        .get("sample.Trade");
            } catch (SchemaException e) {
                throw new IllegalStateException(
                        "cannot load sample.Trade from " + samplesDir + ": " + e.getMessage(), e);
            }
            if (tradeType == null) {
                throw new IllegalStateException("sample.Trade not found in " + samplesDir);
            }
        }
        return tradeType;
    }
}
