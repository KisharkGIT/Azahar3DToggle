package dev.mmrock9.azahar3dtoggle;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * Per-game choices from the hold-a-game menu: depth, screen layout and selection sound.
 * Anything not set uses the defaults from Settings. Keyed by title ID, so moving or renaming the
 * game file keeps its settings (falls back to the file's address for games without one).
 */
final class GameProfiles {

    static final String SOUND_NONE = "none";

    static final class Profile {
        Integer depth;   // null: Settings default
        Integer layout;  // null: Settings default (AzaharConfig.GLASSES_FULL / GLASSES_BOTH)
        String sound;    // null: the game's own jingle (or sounds folder), SOUND_NONE, or a file URI

        boolean isEmpty() {
            return depth == null && layout == null && sound == null;
        }
    }

    private GameProfiles() {}

    private static SharedPreferences store(Context ctx) {
        return ctx.getSharedPreferences("per_game", Context.MODE_PRIVATE);
    }

    static String key(GameLibrary.Game g) {
        return g.programId != 0 ? RomInfo.titleIdHex(g.programId) : g.uri;
    }

    static Profile get(Context ctx, GameLibrary.Game g) {
        Profile p = new Profile();
        String json = store(ctx).getString(key(g), null);
        if (json == null) return p;
        try {
            JSONObject o = new JSONObject(json);
            if (o.has("depth")) p.depth = o.getInt("depth");
            if (o.has("layout")) p.layout = o.getInt("layout");
            if (o.has("sound")) p.sound = o.getString("sound");
        } catch (Exception ignored) {
        }
        return p;
    }

    static void put(Context ctx, GameLibrary.Game g, Profile p) {
        if (p.isEmpty()) {
            store(ctx).edit().remove(key(g)).apply();
            return;
        }
        try {
            JSONObject o = new JSONObject();
            if (p.depth != null) o.put("depth", (int) p.depth);
            if (p.layout != null) o.put("layout", (int) p.layout);
            if (p.sound != null) o.put("sound", p.sound);
            store(ctx).edit().putString(key(g), o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    // ---- when each game was last started from this app ---------------------------------

    private static SharedPreferences played(Context ctx) {
        return ctx.getSharedPreferences("played", Context.MODE_PRIVATE);
    }

    static void markPlayed(Context ctx, GameLibrary.Game g) {
        played(ctx).edit().putLong(key(g), System.currentTimeMillis()).apply();
    }

    static long lastPlayed(Context ctx, GameLibrary.Game g) {
        return played(ctx).getLong(key(g), 0);
    }
}
