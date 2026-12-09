package dev.mmrock9.azahar3dtoggle;

import java.io.IOException;

/** Nintendo's LZ10/LZ11 decompression (the HOME Menu banner models are packed with LZ11). */
final class Lz11 {

    private Lz11() {}

    /** Largest output accepted; banner models are at most 0x80000 bytes. */
    static final int MAX_SIZE = 4 * 1024 * 1024;

    static byte[] decompress(byte[] in, int off) throws IOException {
        if (off < 0 || off + 4 > in.length) throw new IOException("no compressed data");
        int type = in[off] & 0xFF;
        if (type != 0x11 && type != 0x10) throw new IOException("not LZ11 (type 0x" + Integer.toHexString(type) + ")");
        int size = (in[off + 1] & 0xFF) | (in[off + 2] & 0xFF) << 8 | (in[off + 3] & 0xFF) << 16;
        int p = off + 4;
        if (size == 0) {
            if (p + 4 > in.length) throw new IOException("truncated header");
            size = (in[p] & 0xFF) | (in[p + 1] & 0xFF) << 8 | (in[p + 2] & 0xFF) << 16 | (in[p + 3] & 0xFF) << 24;
            p += 4;
        }
        if (size <= 0 || size > MAX_SIZE) throw new IOException("bad size " + size);
        byte[] out = new byte[size];
        int o = 0;
        try {
            while (o < size) {
                int flags = in[p++] & 0xFF;
                for (int bit = 7; bit >= 0 && o < size; bit--) {
                    if (((flags >> bit) & 1) == 0) {
                        out[o++] = in[p++];
                        continue;
                    }
                    int len;
                    int disp;
                    int b0 = in[p++] & 0xFF;
                    if (type == 0x10) {
                        int b1 = in[p++] & 0xFF;
                        len = (b0 >> 4) + 3;
                        disp = (((b0 & 0xF) << 8) | b1) + 1;
                    } else {
                        int ind = b0 >> 4;
                        if (ind == 0) {
                            int b1 = in[p++] & 0xFF;
                            int b2 = in[p++] & 0xFF;
                            len = (((b0 & 0xF) << 4) | (b1 >> 4)) + 0x11;
                            disp = (((b1 & 0xF) << 8) | b2) + 1;
                        } else if (ind == 1) {
                            int b1 = in[p++] & 0xFF;
                            int b2 = in[p++] & 0xFF;
                            int b3 = in[p++] & 0xFF;
                            len = (((b0 & 0xF) << 12) | (b1 << 4) | (b2 >> 4)) + 0x111;
                            disp = (((b2 & 0xF) << 8) | b3) + 1;
                        } else {
                            int b1 = in[p++] & 0xFF;
                            len = ind + 1;
                            disp = (((b0 & 0xF) << 8) | b1) + 1;
                        }
                    }
                    if (disp > o) throw new IOException("bad back-reference");
                    for (int i = 0; i < len && o < size; i++, o++) out[o] = out[o - disp];
                }
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            throw new IOException("compressed data ends early");
        }
        return out;
    }
}
