package com.endpointdebugger.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class HexDumpTest {
    @Test
    void formatsTwentyBytes() {
        byte[] data = new byte[20];
        byte[] head = "EURUSD".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(head, 0, data, 0, head.length);
        for (int i = 0; i < 14; i++) {
            data[6 + i] = (byte) i;
        }
        assertThat(HexDump.format(data)).isEqualTo(
                "00000000  45 55 52 55 53 44 00 01  02 03 04 05 06 07 08 09  |EURUSD..........|\n"
                + "00000010  " + String.format("%-48s", "0a 0b 0c 0d") + "  |....|\n");
    }

    @Test
    void emptyInputIsEmptyString() {
        assertThat(HexDump.format(new byte[0])).isEmpty();
    }
}
