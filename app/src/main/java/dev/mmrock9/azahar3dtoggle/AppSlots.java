package dev.mmrock9.azahar3dtoggle;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/**
 * Per-game entries in Android's app list ("3D Game 1" to "3D Game 12") that frontends like iiSU
 * can add like any app. Each is a built-in alias of PlayInGlassesActivity, switched on when a
 * game is given it. Their names and icons are fixed by Android; rename them in the frontend.
 */
final class AppSlots {

    static final int COUNT = 12;
    private static final String PREFS = "app_slots";

    private AppSlots() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static ComponentName component(Context c, int slot) {
        return new ComponentName(c.getPackageName(), c.getPackageName() + ".Glasses" + slot);
    }

    /** Which slot an intent came through (0 if none). */
    static int slotOf(Intent in) {
        if (in == null || in.getComponent() == null) return 0;
        String cls = in.getComponent().getClassName();
        int i = cls.lastIndexOf(".Glasses");
        if (i < 0) return 0;
        try {
            return Integer.parseInt(cls.substring(i + 8));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String uri(Context c, int slot) { return prefs(c).getString("uri" + slot, null); }
    static String name(Context c, int slot) { return prefs(c).getString("name" + slot, null); }
    static String file(Context c, int slot) { return prefs(c).getString("file" + slot, null); }

    /** The slot this game has, or 0. */
    static int slotFor(Context c, GameLibrary.Game g) {
        for (int i = 1; i <= COUNT; i++) if (g.uri.equals(uri(c, i))) return i;
        return 0;
    }

    /** Gives the game a slot (its own, or the first free one) and switches it on; 0 if all are used. */
    static int assign(Context c, GameLibrary.Game g) {
        int slot = slotFor(c, g);
        for (int i = 1; slot == 0 && i <= COUNT; i++) if (uri(c, i) == null) slot = i;
        if (slot == 0) return 0;
        prefs(c).edit().putString("uri" + slot, g.uri).putString("name" + slot, g.name)
                .putString("file" + slot, g.fileName).apply();
        c.getPackageManager().setComponentEnabledSetting(component(c, slot),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
        return slot;
    }

    static void release(Context c, int slot) {
        prefs(c).edit().remove("uri" + slot).remove("name" + slot).remove("file" + slot).apply();
        c.getPackageManager().setComponentEnabledSetting(component(c, slot),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
    }
}
