package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Opened briefly on the Thor's lower screen. It covers Azahar so Android lets us close it, closes
 * it (Azahar only reads its settings when it starts), then starts the game on this screen.
 * With no game it just closes Azahar and goes away (used when switching back to 2D).
 */
public class CoverActivity extends Activity {

    static final String EXTRA_GAME_URI = "game_uri";
    static final String EXTRA_GAME_NAME = "game_name";
    static final String EXTRA_PACKAGE = "azahar_package";

    static final String EMULATION_ACTIVITY = "org.citra.citra_emu.activities.EmulationActivity";

    // Azahar has to be fully hidden (stopped) before Android lets us close it, so try twice.
    private static final long KILL_AFTER_MS = 500;
    private static final long KILL_AGAIN_AFTER_MS = 1100;
    private static final long LAUNCH_AFTER_MS = 1500;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView message;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        message = new TextView(this);
        message.setBackgroundColor(0xFF0F1117);
        message.setTextColor(0xFFF2F4F8);
        message.setTextSize(20);
        message.setTypeface(Typeface.DEFAULT_BOLD);
        message.setGravity(Gravity.CENTER);
        message.setPadding(40, 40, 40, 40);
        setContentView(message);
        run(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        ui.removeCallbacksAndMessages(null);
        run(intent);
    }

    private void run(final Intent intent) {
        final String gameUri = intent.getStringExtra(EXTRA_GAME_URI);
        String name = intent.getStringExtra(EXTRA_GAME_NAME);
        final String pkg = intent.getStringExtra(EXTRA_PACKAGE);
        message.setText(gameUri == null ? "Closing Azahar…"
                : "Starting " + (name == null ? "your game" : name) + "…");

        Runnable close = new Runnable() {
            @Override public void run() { closeAzahar(); }
        };
        ui.postDelayed(close, KILL_AFTER_MS);
        ui.postDelayed(close, KILL_AGAIN_AFTER_MS);

        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (gameUri == null || pkg == null) {
                    finish();
                    return;
                }
                startGame(pkg, Uri.parse(gameUri));
            }
        }, LAUNCH_AFTER_MS);
    }

    /** Ends Azahar's process now that it's hidden behind this screen. */
    private void closeAzahar() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        for (String p : MainActivity.AZAHAR_PACKAGES) {
            try {
                am.killBackgroundProcesses(p);
            } catch (Exception ignored) {
            }
        }
    }

    private void startGame(String pkg, Uri game) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setClassName(pkg, EMULATION_ACTIVITY);
        i.setDataAndType(game, "application/octet-stream");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(getWindowManager().getDefaultDisplay().getDisplayId());
            startActivity(i, opts.toBundle());
            ui.postDelayed(new Runnable() {
                @Override public void run() { finish(); }
            }, 400);
        } catch (Exception e) {
            message.setText("Couldn't start the game in Azahar:\n" + e.getMessage());
            ui.postDelayed(new Runnable() {
                @Override public void run() { finish(); }
            }, 4000);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
    }
}
