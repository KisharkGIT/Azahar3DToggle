package dev.mmrock9.azahar3dtoggle;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds 3DS games in the folders chosen in Settings and remembers their names and icons, so the
 * home page opens instantly and only new or changed files are read.
 */
final class GameLibrary {

    static final class Game {
        String uri;       // document URI of the game file
        String fileName;
        String name;      // from the game, or the file name
        String publisher; // from the game, or null
        long programId;   // 0 when unknown
        String iconPath;  // PNG in app storage, or null
        String soundPath; // the game's own 3DS jingle as a WAV in app storage, or null
        long size;
        long modified;
    }

    /** Files Azahar can boot directly. (.cia files have to be installed in Azahar first.) */
    private static final Set<String> GAME_EXTENSIONS = new HashSet<>(java.util.Arrays.asList(
            "3ds", "cci", "cxi", "3dsx", "z3ds", "zcci", "zcxi", "z3dsx"));

    /** Azahar's own data folders: never games, and some hold thousands of files. */
    private static final Set<String> SKIP_FOLDERS = new HashSet<>(java.util.Arrays.asList(
            "nand", "sdmc", "sysdata", "config", "cache", "log", "shaders", "load", "dump",
            "states", "screenshots", "cheats", "amiibo", "nintendo 3ds", ".thumbnails"));

    private static final int MAX_DEPTH = 5;
    private static final String CACHE_FILE = "games.json";

    private GameLibrary() {}

    static boolean isGameFile(String name) {
        return GAME_EXTENSIONS.contains(RomInfo.extension(name));
    }

    // ---- cache ----------------------------------------------------------------------------

    static List<Game> loadCache(Context ctx) {
        List<Game> out = new ArrayList<>();
        File f = new File(ctx.getFilesDir(), CACHE_FILE);
        if (!f.exists()) return out;
        try {
            byte[] bytes = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int read = 0;
                while (read < bytes.length) {
                    int n = in.read(bytes, read, bytes.length - read);
                    if (n < 0) break;
                    read += n;
                }
            }
            JSONArray arr = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Game g = new Game();
                g.uri = o.getString("uri");
                g.fileName = o.optString("file", "");
                g.name = o.optString("name", RomInfo.nameFromFile(g.fileName));
                g.programId = o.optLong("pid", 0);
                g.publisher = o.has("pub") ? o.optString("pub", "") : null;
                g.soundPath = o.has("snd") && !o.getString("snd").isEmpty() ? o.getString("snd") : null;
                if (!o.has("pub") || !o.has("snd")) g.size = -9; // cached by an older version: read again
                g.iconPath = o.has("icon") ? o.getString("icon") : null;
                g.size = o.optLong("size", -1);
                g.modified = o.optLong("mod", -1);
                out.add(g);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void saveCache(Context ctx, List<Game> games) {
        try {
            JSONArray arr = new JSONArray();
            for (Game g : games) {
                JSONObject o = new JSONObject();
                o.put("uri", g.uri);
                o.put("file", g.fileName);
                o.put("name", g.name);
                o.put("pid", g.programId);
                o.put("pub", g.publisher == null ? "" : g.publisher);
                o.put("snd", g.soundPath == null ? "" : g.soundPath);
                if (g.iconPath != null) o.put("icon", g.iconPath);
                o.put("size", g.size);
                o.put("mod", g.modified);
                arr.put(o);
            }
            File tmp = new File(ctx.getFilesDir(), CACHE_FILE + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            }
            tmp.renameTo(new File(ctx.getFilesDir(), CACHE_FILE));
        } catch (Exception ignored) {
        }
    }

    // ---- scanning -------------------------------------------------------------------------

    /** Scans every folder (slow: run off the main thread). Reuses cached info for unchanged files. */
    static List<Game> scan(Context ctx, List<Uri> folders) {
        ContentResolver cr = ctx.getContentResolver();
        Map<String, Game> cached = new HashMap<>();
        for (Game g : loadCache(ctx)) cached.put(g.uri, g);

        List<Game> games = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Uri tree : folders) {
            String rootId;
            try {
                rootId = DocumentsContract.getTreeDocumentId(tree);
            } catch (Exception e) {
                continue;
            }
            walk(ctx, cr, tree, rootId, 0, cached, games, seen);
        }
        Collections.sort(games, new Comparator<Game>() {
            @Override public int compare(Game a, Game b) {
                return a.name.toLowerCase(Locale.ROOT).compareTo(b.name.toLowerCase(Locale.ROOT));
            }
        });
        saveCache(ctx, games);
        return games;
    }

    private static void walk(Context ctx, ContentResolver cr, Uri tree, String parentId, int depth,
                             Map<String, Game> cached, List<Game> out, Set<String> seen) {
        if (depth > MAX_DEPTH) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        List<String[]> folders = new ArrayList<>();
        try (Cursor c = cr.query(children, cols, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (id == null || name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (!SKIP_FOLDERS.contains(name.toLowerCase(Locale.ROOT))) {
                        folders.add(new String[] {id, name});
                    }
                    continue;
                }
                if (!isGameFile(name)) continue;
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                String key = doc.toString();
                if (!seen.add(key)) continue;
                long size = c.isNull(3) ? -1 : c.getLong(3);
                long modified = c.isNull(4) ? -1 : c.getLong(4);
                Game old = cached.get(key);
                if (old != null && old.size == size && old.modified == modified) {
                    out.add(old);
                } else {
                    out.add(read(ctx, cr, doc, name, size, modified));
                }
            }
        } catch (Exception ignored) {
            return;
        }
        for (String[] f : folders) {
            walk(ctx, cr, tree, f[0], depth + 1, cached, out, seen);
        }
    }

    private static Game read(Context ctx, ContentResolver cr, Uri doc, String fileName,
                             long size, long modified) {
        Game g = new Game();
        g.uri = doc.toString();
        g.fileName = fileName;
        g.size = size;
        g.modified = modified;
        g.name = RomInfo.nameFromFile(fileName);

        RomInfo info = null;
        RomInfo.Sound jingle = null;
        try (ParcelFileDescriptor pfd = cr.openFileDescriptor(doc, "r")) {
            if (pfd != null) {
                final FileChannel ch = new FileInputStream(pfd.getFileDescriptor()).getChannel();
                RomInfo.Source source = new RomInfo.Source() {
                    @Override public int read(long pos, byte[] buf, int off, int len) throws IOException {
                        return ch.read(ByteBuffer.wrap(buf, off, len), pos);
                    }
                };
                info = RomInfo.parse(source, fileName);
                try {
                    jingle = RomInfo.jingle(RomInfo.readBanner(source, info));
                } catch (Exception ignored) {
                }
                ch.close();
            }
        } catch (Exception ignored) {
        }
        if (jingle != null) g.soundPath = saveSound(ctx, doc.toString(), jingle);
        if (info != null) {
            if (info.title != null && !info.title.isEmpty()) g.name = info.title;
            g.programId = info.programId;
            g.publisher = info.publisher;
            if (info.icon != null) g.iconPath = saveIcon(ctx, doc.toString(), info.icon);
        }
        return g;
    }

    private static String saveSound(Context ctx, String key, RomInfo.Sound sound) {
        try {
            File dir = new File(ctx.getFilesDir(), "sounds");
            dir.mkdirs();
            File f = new File(dir, Integer.toHexString(key.hashCode()) + ".wav");
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(RomInfo.toWav(sound));
            }
            return f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    // ---- sound files from a folder (e.g. the ones set up for iiSU) --------------------------

    private static final Set<String> SOUND_EXTENSIONS = new HashSet<>(java.util.Arrays.asList(
            "mp3", "ogg", "oga", "opus", "wav", "m4a", "aac", "flac"));

    /** Sound files in a folder, keyed by RomInfo.matchKey of their name (and of their folder). */
    static Map<String, String> scanSounds(Context ctx, Uri tree) {
        Map<String, String> out = new HashMap<>();
        try {
            walkSounds(ctx.getContentResolver(), tree, DocumentsContract.getTreeDocumentId(tree), null, 0, out);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void walkSounds(ContentResolver cr, Uri tree, String parentId, String parentName,
                                   int depth, Map<String, String> out) {
        if (depth > 4) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        List<String[]> folders = new ArrayList<>();
        try (Cursor c = cr.query(children, cols, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (id == null || name == null) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    folders.add(new String[] {id, name});
                    continue;
                }
                if (!SOUND_EXTENSIONS.contains(RomInfo.extension(name))) continue;
                String uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString();
                String key = RomInfo.matchKey(name);
                if (!key.isEmpty() && !out.containsKey(key)) out.put(key, uri);
                // e.g. "Super Mario 3D Land/soundbite.mp3"
                if (parentName != null) {
                    String folderKey = RomInfo.matchKey(parentName + ".x");
                    if (!folderKey.isEmpty() && !out.containsKey(folderKey)) out.put(folderKey, uri);
                }
            }
        } catch (Exception ignored) {
            return;
        }
        for (String[] f : folders) walkSounds(cr, tree, f[0], f[1], depth + 1, out);
    }

    /** The sound file for a game, matched by its file name, its title or its title ID. */
    static String findSound(Map<String, String> sounds, Game g) {
        if (sounds == null || sounds.isEmpty()) return null;
        String[] keys = {
                RomInfo.matchKey(g.fileName),
                RomInfo.matchKey(g.name + ".x"),
                g.programId != 0 ? RomInfo.titleIdHex(g.programId).toLowerCase(Locale.ROOT) : ""
        };
        for (String k : keys) {
            if (!k.isEmpty() && sounds.containsKey(k)) return sounds.get(k);
        }
        return null;
    }

    private static String saveIcon(Context ctx, String key, int[] pixels) {
        try {
            File dir = new File(ctx.getFilesDir(), "icons");
            dir.mkdirs();
            File f = new File(dir, Integer.toHexString(key.hashCode()) + ".png");
            Bitmap bmp = Bitmap.createBitmap(pixels, RomInfo.ICON_SIZE, RomInfo.ICON_SIZE,
                    Bitmap.Config.ARGB_8888);
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            bmp.recycle();
            return f.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }
}
