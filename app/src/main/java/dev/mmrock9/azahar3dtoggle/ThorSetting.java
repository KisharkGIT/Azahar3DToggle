package dev.mmrock9.azahar3dtoggle;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Thor's "Turn off handheld console's screen" switch isn't documented, so the app learns it:
 * it notes every Android setting, you flip the switch in Thor Settings, and whichever setting
 * changed is the one. After that the app can flip it itself (with a one-time permission).
 */
final class ThorSetting {

    static final String PERMISSION_COMMAND =
            "adb shell pm grant dev.mmrock9.azahar3dtoggle android.permission.WRITE_SECURE_SETTINGS";

    private static final String[] TABLES = {"global", "secure", "system"};
    private static final String SNAPSHOT_FILE = "settings-snapshot.json";

    /** Settings that change on their own all the time: listed last, after likelier ones. */
    private static final String[] NOISY = {
            "timestamp", "last_", "boot_count", "battery", "brightness", "alarm", "volume",
            "wifi", "bluetooth", "location", "data_roaming", "mobile_data"
    };

    enum WriteResult { OK, NEEDS_PERMISSION, NOT_ALLOWED, FAILED }

    static final class Change {
        String table;
        String name;
        String before;
        String after;

        @Override public String toString() {
            return table + " / " + name + ":  " + show(before) + " → " + show(after);
        }

        private static String show(String v) {
            return v == null ? "(none)" : v;
        }
    }

    private ThorSetting() {}

    // ---- snapshots ------------------------------------------------------------------------

    static Map<String, String> snapshot(ContentResolver cr) {
        Map<String, String> out = new HashMap<>();
        for (String table : TABLES) {
            try (Cursor c = cr.query(Uri.parse("content://settings/" + table),
                    new String[] {"name", "value"}, null, null, null)) {
                if (c == null) continue;
                while (c.moveToNext()) {
                    String name = c.getString(0);
                    if (name != null) out.put(table + "/" + name, c.getString(1));
                }
            } catch (Exception ignored) {
                // A table Android won't list for apps: skip it.
            }
        }
        return out;
    }

    static void saveSnapshot(Context ctx, Map<String, String> snap) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, String> e : snap.entrySet()) {
            o.put(e.getKey(), e.getValue() == null ? JSONObject.NULL : e.getValue());
        }
        try (FileOutputStream out = new FileOutputStream(new File(ctx.getFilesDir(), SNAPSHOT_FILE))) {
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    static Map<String, String> loadSnapshot(Context ctx) {
        File f = new File(ctx.getFilesDir(), SNAPSHOT_FILE);
        if (!f.exists()) return null;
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
            JSONObject o = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            Map<String, String> out = new HashMap<>();
            Iterator<String> keys = o.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                out.put(k, o.isNull(k) ? null : o.getString(k));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    static void deleteSnapshot(Context ctx) {
        new File(ctx.getFilesDir(), SNAPSHOT_FILE).delete();
    }

    /** Settings that differ between two snapshots, most likely candidates first. */
    static List<Change> diff(Map<String, String> before, Map<String, String> after) {
        Set<String> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        List<Change> out = new ArrayList<>();
        for (String k : keys) {
            String a = before.get(k);
            String b = after.get(k);
            if (a == null ? b == null : a.equals(b)) continue;
            int slash = k.indexOf('/');
            Change c = new Change();
            c.table = k.substring(0, slash);
            c.name = k.substring(slash + 1);
            c.before = a;
            c.after = b;
            out.add(c);
        }
        Collections.sort(out, new Comparator<Change>() {
            @Override public int compare(Change x, Change y) {
                return Integer.compare(score(y), score(x));
            }
        });
        return out;
    }

    private static boolean isNoisy(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String s : NOISY) {
            if (n.contains(s)) return true;
        }
        return false;
    }

    /** Names that sound like a screen / display switch, and simple on/off values, rank first. */
    private static int score(Change c) {
        String n = c.name.toLowerCase(Locale.ROOT);
        int s = isNoisy(c.name) ? -10 : 0;
        if (n.contains("screen") || n.contains("display") || n.contains("lcd") || n.contains("panel")) s += 3;
        if (n.contains("off") || n.contains("hdmi") || n.contains("dp") || n.contains("external")
                || n.contains("output") || n.contains("video")) s += 2;
        if (isOnOff(c.before) && isOnOff(c.after)) s += 1;
        return s;
    }

    private static boolean isOnOff(String v) {
        return v != null && (v.equals("0") || v.equals("1") || v.equalsIgnoreCase("true")
                || v.equalsIgnoreCase("false"));
    }

    // ---- reading / writing ----------------------------------------------------------------

    static String read(ContentResolver cr, String table, String name) {
        try {
            switch (table) {
                case "global": return Settings.Global.getString(cr, name);
                case "secure": return Settings.Secure.getString(cr, name);
                default: return Settings.System.getString(cr, name);
            }
        } catch (Exception e) {
            return null;
        }
    }

    static WriteResult write(ContentResolver cr, String table, String name, String value) {
        try {
            boolean ok;
            switch (table) {
                case "global": ok = Settings.Global.putString(cr, name, value); break;
                case "secure": ok = Settings.Secure.putString(cr, name, value); break;
                default: ok = Settings.System.putString(cr, name, value); break;
            }
            return ok ? WriteResult.OK : WriteResult.FAILED;
        } catch (SecurityException e) {
            // Global/secure need WRITE_SECURE_SETTINGS. "system" asks for WRITE_SETTINGS first,
            // but even with it Android refuses non-standard "system" keys from normal apps.
            return "system".equals(table) ? WriteResult.NOT_ALLOWED : WriteResult.NEEDS_PERMISSION;
        } catch (IllegalArgumentException e) {
            return WriteResult.NOT_ALLOWED;
        } catch (Exception e) {
            return WriteResult.FAILED;
        }
    }
}
