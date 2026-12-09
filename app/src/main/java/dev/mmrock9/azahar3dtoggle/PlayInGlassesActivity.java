package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Display;

/**
 * For frontends like iiSU: "open this game file" the way they open it with Azahar, but it starts in
 * glasses mode through this app. Invisible; hands the game to the main screen and closes.
 *
 * Frontend setup: package dev.mmrock9.azahar3dtoggle, activity .PlayInGlassesActivity,
 * action android.intent.action.VIEW, data = the game's content:// (or file://) address.
 */
public class PlayInGlassesActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        Uri game = in == null ? null : in.getData();
        String slotFile = null, slotName = null;
        int slot = AppSlots.slotOf(in);
        if (game == null && slot > 0) {
            // Opened from one of the per-game app entries ("3D Game 3")
            String uri = AppSlots.uri(this, slot);
            if (uri != null) game = Uri.parse(uri);
            slotFile = AppSlots.file(this, slot);
            slotName = AppSlots.name(this, slot);
        }
        if (game == null && in != null) game = fromExtras(in);
        if (game != null) {
            Intent play = new Intent(this, MainActivity.class);
            play.setAction(MainActivity.ACTION_PLAY_GLASSES);
            play.putExtra(MainActivity.EXTRA_URI, game.toString());
            String name = slotFile != null ? slotFile : displayName(game);
            if (name != null) {
                play.putExtra(MainActivity.EXTRA_FILE, name);
                play.putExtra(MainActivity.EXTRA_NAME, slotName != null ? slotName : RomInfo.nameFromFile(name));
            }
            play.setData(game);
            if (in != null && in.getComponent() != null && in.getComponent().getClassName().endsWith(".PlayAuto")) {
                play.putExtra(MainActivity.EXTRA_AUTO, true);
            }
            play.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            try {
                startActivity(play, opts.toBundle());
            } catch (Exception e) {
                startActivity(play);
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }

    /** Some frontends pass the path as an extra instead of the data. */
    private static Uri fromExtras(Intent in) {
        if (in.getExtras() == null) return null;
        for (String key : in.getExtras().keySet()) {
            Object v = in.getExtras().get(key);
            if (!(v instanceof String)) continue;
            String s = (String) v;
            String lower = s.toLowerCase(java.util.Locale.US);
            if (lower.endsWith(".3ds") || lower.endsWith(".cci") || lower.endsWith(".cia")
                    || lower.endsWith(".cxi") || lower.endsWith(".3dsx") || lower.endsWith(".app")) {
                return s.startsWith("content:") || s.startsWith("file:") ? Uri.parse(s) : Uri.fromFile(new java.io.File(s));
            }
        }
        return null;
    }

    private String displayName(Uri u) {
        if ("file".equals(u.getScheme())) return u.getLastPathSegment();
        try (Cursor c = getContentResolver().query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        }
        String last = u.getLastPathSegment();
        if (last == null) return null;
        int slash = last.lastIndexOf('/');
        return slash >= 0 ? last.substring(slash + 1) : last;
    }
}
