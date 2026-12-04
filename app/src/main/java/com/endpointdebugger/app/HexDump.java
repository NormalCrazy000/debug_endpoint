package com.endpointdebugger.app;

/** Classic hex dump: offset, 16 bytes per line, ASCII gutter. */
public final class HexDump {
    private static final int BYTES_PER_LINE = 16;

    private HexDump() {}

    public static String format(byte[] data) {
        StringBuilder out = new StringBuilder();
        for (int off = 0; off < data.length; off += BYTES_PER_LINE) {
            int n = Math.min(BYTES_PER_LINE, data.length - off);
            out.append(String.format("%08x  ", off));
            for (int i = 0; i < BYTES_PER_LINE; i++) {
                if (i > 0) {
                    out.append(i == 8 ? "  " : " ");
                }
                out.append(i < n ? String.format("%02x", data[off + i] & 0xff) : "  ");
            }
            out.append("  |");
            for (int i = 0; i < n; i++) {
                int b = data[off + i] & 0xff;
                out.append(b >= 0x20 && b < 0x7f ? (char) b : '.');
            }
            out.append("|\n");
        }
        return out.toString();
    }
}
