package dev.mmrock9.azahar3dtoggle;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Reads the name, title ID and icon from a 3DS game file. Only the headers are read, so this is
 * quick even for multi-gigabyte files. No Android dependencies.
 *
 * Supported: .3ds/.cci (NCSD), .cxi (NCCH) and .3dsx (homebrew). Names and icons need a
 * decrypted game; encrypted games and compressed .z* files still get their file name, and
 * NCSD/NCCH files still get their title ID (it's in the unencrypted header).
 */
final class RomInfo {

    /** Random-access reads from the game file. */
    interface Source {
        /** Reads up to len bytes at pos; returns how many were read (fewer only at end of file). */
        int read(long pos, byte[] buf, int off, int len) throws IOException;
    }

    static final int ICON_SIZE = 48;

    String title;      // null when the file doesn't say
    String publisher;  // null when the file doesn't say
    long programId;    // 0 when unknown
    int[] icon;        // ICON_SIZE * ICON_SIZE ARGB pixels, or null
    long bannerOffset; // where the HOME Menu banner (with its jingle) sits in the file, or 0
    int bannerSize;

    private RomInfo() {}

    static RomInfo parse(Source src, String fileName) {
        RomInfo info = new RomInfo();
        String ext = extension(fileName);
        try {
            if (ext.equals("3ds") || ext.equals("cci")) {
                parseNcsd(src, info);
            } else if (ext.equals("cxi")) {
                parseNcch(src, 0, info);
            } else if (ext.equals("3dsx")) {
                parse3dsx(src, info);
            }
        } catch (Exception ignored) {
            // Damaged or unusual file: fall back to the file name.
        }
        return info;
    }

    static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** "Super Mario 3D Land (USA).3ds" -> "Super Mario 3D Land (USA)" */
    static String nameFromFile(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base.replace('_', ' ').trim();
    }

    /** Title ID as Azahar names per-game settings files: 16 upper-case hex digits. */
    static String titleIdHex(long programId) {
        return String.format(Locale.ROOT, "%016X", programId);
    }

    // ---- formats --------------------------------------------------------------------------

    private static void parseNcsd(Source src, RomInfo info) throws IOException {
        byte[] h = readFully(src, 0, 0x200);
        if (!magic(h, 0x100, "NCSD")) return;
        long unit = 0x200L << (h[0x188 + 6] & 0x0F);
        long partition0 = u32(h, 0x120) * unit;
        if (partition0 <= 0) return;
        parseNcch(src, partition0, info);
    }

    private static void parseNcch(Source src, long base, RomInfo info) throws IOException {
        byte[] h = readFully(src, base, 0x200);
        if (!magic(h, 0x100, "NCCH")) return;
        info.programId = u64(h, 0x118);
        boolean noCrypto = (h[0x188 + 7] & 0x04) != 0;
        if (!noCrypto) return; // ExeFS is encrypted: no name or icon
        long unit = 0x200L << (h[0x188 + 6] & 0x0F);
        long exefs = base + u32(h, 0x1A0) * unit;
        if (u32(h, 0x1A0) == 0) return;
        byte[] eh = readFully(src, exefs, 0x200);
        for (int i = 0; i < 10; i++) {
            int e = i * 16;
            String name = ascii(eh, e, 8);
            long off = u32(eh, e + 8);
            long size = u32(eh, e + 12);
            if (name.equals("icon")) {
                if (size >= SMDH_SIZE) {
                    readSmdh(readFully(src, exefs + 0x200 + off, SMDH_SIZE), info);
                }
            } else if (name.equals("banner")) {
                if (size > 0x88 && size <= MAX_BANNER) {
                    info.bannerOffset = exefs + 0x200 + off;
                    info.bannerSize = (int) size;
                }
            }
        }
    }

    private static void parse3dsx(Source src, RomInfo info) throws IOException {
        byte[] h = readFully(src, 0, 0x2C);
        if (!magic(h, 0, "3DSX")) return;
        int headerSize = u16(h, 4);
        if (headerSize <= 0x20) return; // no extended header, so no icon
        long smdhOff = u32(h, 0x20);
        long smdhSize = u32(h, 0x24);
        if (smdhOff > 0 && smdhSize >= SMDH_SIZE) {
            readSmdh(readFully(src, smdhOff, SMDH_SIZE), info);
        }
    }

    // ---- banner jingle (CBMD + CWAV) -------------------------------------------------------

    static final int MAX_BANNER = 4 * 1024 * 1024;

    /** Decoded jingle: interleaved 16-bit samples. */
    static final class Sound {
        int sampleRate;
        int channels;
        short[] pcm;
    }

    /** Reads the banner block from the game file (offset/size from parse()). */
    static byte[] readBanner(Source src, RomInfo info) throws IOException {
        if (info.bannerOffset <= 0 || info.bannerSize <= 0) return null;
        return readFully(src, info.bannerOffset, info.bannerSize);
    }

    /** The short sound a 3DS plays when the game is selected, or null if there isn't one. */
    static Sound jingle(byte[] banner) {
        try {
            if (banner == null || !magic(banner, 0, "CBMD")) return null;
            int cwav = (int) u32(banner, 0x84);
            if (cwav <= 0 || cwav + 0x40 > banner.length) return null;
            return decodeCwav(banner, cwav);
        } catch (Exception e) {
            return null;
        }
    }

    private static final int MAX_SECONDS = 20;

    static Sound decodeCwav(byte[] b, int base) {
        if (!magic(b, base, "CWAV")) return null;
        if (u16(b, base + 4) != 0xFEFF) return null; // little-endian only (3DS)
        int infoOff = -1;
        int dataOff = -1;
        int blocks = u16(b, base + 0x10);
        for (int i = 0; i < blocks && i < 4; i++) {
            int ref = base + 0x14 + i * 12;
            int type = u16(b, ref);
            int off = (int) u32(b, ref + 4);
            if (type == 0x7000) infoOff = base + off;
            if (type == 0x7001) dataOff = base + off;
        }
        if (infoOff < 0 || dataOff < 0 || !magic(b, infoOff, "INFO") || !magic(b, dataOff, "DATA")) return null;
        int encoding = b[infoOff + 8] & 0xFF;
        int rate = (int) u32(b, infoOff + 0x0C);
        int frames = (int) u32(b, infoOff + 0x14);
        int table = infoOff + 0x1C;
        int channels = (int) u32(b, table);
        if (rate <= 0 || rate > 96000 || channels < 1 || channels > 2 || frames <= 0) return null;
        frames = Math.min(frames, rate * MAX_SECONDS);
        int dataStart = dataOff + 8;

        Sound out = new Sound();
        out.sampleRate = rate;
        out.channels = channels;
        out.pcm = new short[frames * channels];
        for (int ch = 0; ch < channels; ch++) {
            int chInfo = table + (int) u32(b, table + 4 + ch * 8 + 4);
            int samples = dataStart + (int) u32(b, chInfo + 4);
            if (encoding == 2) { // DSP ADPCM
                int adpcm = chInfo + (int) u32(b, chInfo + 8 + 4);
                short[] coefs = new short[16];
                for (int i = 0; i < 16; i++) coefs[i] = (short) u16(b, adpcm + i * 2);
                decodeDsp(b, samples, coefs, frames, out.pcm, ch, channels);
            } else if (encoding == 1) { // PCM16
                for (int i = 0; i < frames; i++) {
                    int p = samples + i * 2;
                    if (p + 1 >= b.length) break;
                    out.pcm[i * channels + ch] = (short) u16(b, p);
                }
            } else if (encoding == 0) { // PCM8
                for (int i = 0; i < frames; i++) {
                    int p = samples + i;
                    if (p >= b.length) break;
                    out.pcm[i * channels + ch] = (short) (b[p] << 8);
                }
            } else {
                return null; // IMA ADPCM: not used by banners in practice
            }
        }
        return out;
    }

    /** Nintendo DSP ADPCM: 8-byte frames, each a header byte and 14 four-bit samples. */
    static void decodeDsp(byte[] b, int start, short[] coefs, int samples, short[] out, int ch, int channels) {
        int hist1 = 0;
        int hist2 = 0;
        int done = 0;
        int pos = start;
        while (done < samples && pos < b.length) {
            int header = b[pos] & 0xFF;
            int scale = 1 << (header & 0x0F);
            int pred = (header >> 4) & 0x07;
            int c1 = coefs[pred * 2];
            int c2 = coefs[pred * 2 + 1];
            for (int i = 0; i < 14 && done < samples; i++) {
                int byteIndex = pos + 1 + i / 2;
                if (byteIndex >= b.length) return;
                int nibble = (i % 2 == 0) ? (b[byteIndex] >> 4) & 0x0F : b[byteIndex] & 0x0F;
                if (nibble >= 8) nibble -= 16;
                int sample = ((nibble * scale) << 11) + 1024 + c1 * hist1 + c2 * hist2;
                sample >>= 11;
                if (sample > 32767) sample = 32767;
                if (sample < -32768) sample = -32768;
                out[done * channels + ch] = (short) sample;
                hist2 = hist1;
                hist1 = sample;
                done++;
            }
            pos += 8;
        }
    }

    /** A playable .wav file of the sound. */
    static byte[] toWav(Sound s) {
        int dataBytes = s.pcm.length * 2;
        byte[] w = new byte[44 + dataBytes];
        putAscii(w, 0, "RIFF");
        put32(w, 4, 36 + dataBytes);
        putAscii(w, 8, "WAVE");
        putAscii(w, 12, "fmt ");
        put32(w, 16, 16);
        put16(w, 20, 1);
        put16(w, 22, s.channels);
        put32(w, 24, s.sampleRate);
        put32(w, 28, s.sampleRate * s.channels * 2);
        put16(w, 32, s.channels * 2);
        put16(w, 34, 16);
        putAscii(w, 36, "data");
        put32(w, 40, dataBytes);
        for (int i = 0; i < s.pcm.length; i++) put16(w, 44 + i * 2, s.pcm[i]);
        return w;
    }

    private static void putAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) b[off + i] = (byte) s.charAt(i);
    }

    private static void put16(byte[] b, int off, int v) {
        b[off] = (byte) v;
        b[off + 1] = (byte) (v >> 8);
    }

    private static void put32(byte[] b, int off, long v) {
        for (int i = 0; i < 4; i++) b[off + i] = (byte) (v >> (8 * i));
    }

    // ---- matching sound files to games ----------------------------------------------------

    /** "Super Mario 3D Land (USA) [b].mp3" -> "supermario3dland" (lower case, no tags or symbols). */
    static String matchKey(String name) {
        String base = name;
        int dot = base.lastIndexOf('.');
        if (dot > 0 && base.length() - dot <= 5) base = base.substring(0, dot);
        base = base.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ");
        StringBuilder sb = new StringBuilder();
        for (char c : base.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    // ---- SMDH (name + icon block) ---------------------------------------------------------

    static final int SMDH_SIZE = 0x36C0;
    private static final int LANG_ENGLISH = 1;

    static void readSmdh(byte[] s, RomInfo info) {
        if (!magic(s, 0, "SMDH")) return;
        // 16 languages, each: short title (0x80), long title (0x100), publisher (0x80)
        int[] order = {LANG_ENGLISH, 0, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
        for (int lang : order) {
            int base = 0x8 + lang * 0x200;
            String shortTitle = utf16(s, base, 0x80);
            String longTitle = utf16(s, base + 0x80, 0x100);
            String title = !shortTitle.isEmpty() ? shortTitle : longTitle;
            if (!title.isEmpty()) {
                info.title = title.replace('\n', ' ').trim();
                String pub = utf16(s, base + 0x180, 0x80);
                info.publisher = pub.isEmpty() ? null : pub;
                break;
            }
        }
        info.icon = decodeIcon(s, 0x24C0);
    }

    /** The large icon is 48x48 RGB565, stored as 8x8 tiles with Z-order pixels inside each tile. */
    static int[] decodeIcon(byte[] s, int off) {
        int n = ICON_SIZE * ICON_SIZE;
        if (s.length < off + n * 2) return null;
        int[] px = new int[n];
        int tilesPerRow = ICON_SIZE / 8;
        for (int i = 0; i < n; i++) {
            int tile = i / 64;
            int inTile = i % 64;
            int x = (tile % tilesPerRow) * 8 + ((inTile & 1) | ((inTile >> 1) & 2) | ((inTile >> 2) & 4));
            int y = (tile / tilesPerRow) * 8 + (((inTile >> 1) & 1) | ((inTile >> 2) & 2) | ((inTile >> 3) & 4));
            int v = u16(s, off + i * 2);
            int r = (v >> 11) & 0x1F;
            int g = (v >> 5) & 0x3F;
            int b = v & 0x1F;
            px[y * ICON_SIZE + x] = 0xFF000000 | ((r * 255 / 31) << 16) | ((g * 255 / 63) << 8) | (b * 255 / 31);
        }
        return px;
    }

    // ---- bytes ----------------------------------------------------------------------------

    private static byte[] readFully(Source src, long pos, int len) throws IOException {
        byte[] buf = new byte[len];
        int done = 0;
        while (done < len) {
            int n = src.read(pos + done, buf, done, len - done);
            if (n <= 0) throw new IOException("unexpected end of file");
            done += n;
        }
        return buf;
    }

    private static boolean magic(byte[] b, int off, String m) {
        if (b.length < off + m.length()) return false;
        for (int i = 0; i < m.length(); i++) {
            if (b[off + i] != (byte) m.charAt(i)) return false;
        }
        return true;
    }

    private static String ascii(byte[] b, int off, int max) {
        int end = off;
        while (end < off + max && b[end] != 0) end++;
        return new String(b, off, end - off, StandardCharsets.US_ASCII);
    }

    private static String utf16(byte[] b, int off, int max) {
        int end = off;
        while (end + 1 < off + max && (b[end] != 0 || b[end + 1] != 0)) end += 2;
        return new String(b, off, end - off, StandardCharsets.UTF_16LE).trim();
    }

    static int u16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    static long u32(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8) | ((b[off + 2] & 0xFFL) << 16)
                | ((b[off + 3] & 0xFFL) << 24);
    }

    static long u64(byte[] b, int off) {
        return u32(b, off) | (u32(b, off + 4) << 32);
    }
}
