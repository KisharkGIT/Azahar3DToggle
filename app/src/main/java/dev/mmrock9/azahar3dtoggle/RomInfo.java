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
            if (name.equals("icon")) {
                long off = u32(eh, e + 8);
                long size = u32(eh, e + 12);
                if (size >= SMDH_SIZE) {
                    readSmdh(readFully(src, exefs + 0x200 + off, SMDH_SIZE), info);
                }
                return;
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
