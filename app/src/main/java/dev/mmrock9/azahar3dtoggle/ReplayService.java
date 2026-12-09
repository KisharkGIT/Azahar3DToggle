package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Runs Instant Replay in the background: keeps the last N seconds of the Thor's top screen (what
 * Android lets apps record) and saves them on request, from the notification or a small floating
 * button on the lower screen. Clips go to Movies/Azahar Replays.
 */
public class ReplayService extends Service {

    static final String ACTION_START = "dev.mmrock9.azahar3dtoggle.replay.START";
    static final String ACTION_SAVE = "dev.mmrock9.azahar3dtoggle.replay.SAVE";
    static final String ACTION_STOP = "dev.mmrock9.azahar3dtoggle.replay.STOP";
    static final String ACTION_GAME = "dev.mmrock9.azahar3dtoggle.replay.GAME";
    static final String EXTRA_RESULT_CODE = "resultCode";
    static final String EXTRA_RESULT_DATA = "resultData";
    static final String EXTRA_GAME = "game";

    static final String PREFS = "replay";
    static final String KEY_SECONDS = "seconds";
    static final String KEY_GAME_AUDIO = "game_audio";
    static final String KEY_MIC = "mic";
    static final String KEY_BUTTON = "button";
    static final String KEY_ENABLED = "enabled";
    static final String FOLDER = "Azahar Replays";

    private static final String CHANNEL = "replay";
    private static final int NOTE_ID = 7;

    /** The running service, if any (same process). */
    static volatile ReplayService running;
    /** Last thing worth telling the user (shown in settings). */
    static volatile String lastNote = "";

    private MediaProjection projection;
    private ReplayRecorder recorder;
    private ReplayRecorder.Settings settings;
    private String game = "Game";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager overlayWm;
    private TextView overlay;
    private volatile boolean saving;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isRunning() { return running != null; }

    /** Tells a running service which game is on, for clip names. */
    static void setGame(Context c, String name) {
        if (running == null) return;
        Intent i = new Intent(c, ReplayService.class).setAction(ACTION_GAME).putExtra(EXTRA_GAME, name);
        c.startService(i);
    }

    static void start(Context c, int resultCode, Intent data, String game) {
        Intent i = new Intent(c, ReplayService.class).setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_RESULT_DATA, data);
        if (game != null) i.putExtra(EXTRA_GAME, game);
        c.startForegroundService(i);
    }

    static void stop(Context c) {
        c.startService(new Intent(c, ReplayService.class).setAction(ACTION_STOP));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_START.equals(action)) {
            if (intent.getStringExtra(EXTRA_GAME) != null) game = intent.getStringExtra(EXTRA_GAME);
            startForeground(NOTE_ID, notification("Starting..."));
            begin(intent);
        } else if (ACTION_SAVE.equals(action)) {
            saveClip();
        } else if (ACTION_GAME.equals(action)) {
            String g = intent.getStringExtra(EXTRA_GAME);
            if (g != null) game = g;
            updateNotification();
        } else if (ACTION_STOP.equals(action)) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void begin(Intent intent) {
        if (recorder != null) return;
        SharedPreferences p = prefs(this);
        settings = new ReplayRecorder.Settings();
        settings.seconds = p.getInt(KEY_SECONDS, 30);
        settings.gameAudio = p.getBoolean(KEY_GAME_AUDIO, true);
        settings.mic = p.getBoolean(KEY_MIC, false)
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            settings.gameAudio = false; // Android needs the microphone permission to record other apps' sound too
        }
        // The Thor's top screen, at its real size (even numbers for the encoder)
        Display main = ((DisplayManager) getSystemService(DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics m = new DisplayMetrics();
        main.getRealMetrics(m);
        int w = m.widthPixels, h = m.heightPixels;
        float scale = Math.min(1f, 1920f / Math.max(w, h));
        settings.width = ((int) (w * scale)) & ~15;
        settings.height = ((int) (h * scale)) & ~15;
        settings.dpi = m.densityDpi;
        try {
            int code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) throw new IllegalStateException("screen recording wasn't allowed");
            projection.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { ui.post(new Runnable() { @Override public void run() { stopSelf(); } }); }
            }, ui);
            recorder = new ReplayRecorder(projection, settings);
            recorder.start();
            running = this;
            lastNote = "Replay is on: keeping the last " + settings.seconds + " s ("
                    + settings.width + "x" + settings.height + ")"
                    + (recorder.audioProblem != null ? ". No sound: " + recorder.audioProblem : "") + ".";
            updateNotification();
            showOverlay();
        } catch (Exception e) {
            lastNote = "Replay couldn't start: " + e.getMessage();
            stopSelf();
        }
    }

    private void saveClip() {
        if (recorder == null || saving) return;
        saving = true;
        flash("Saving…");
        final String name = game;
        new Thread(new Runnable() {
            @Override public void run() {
                String note;
                try {
                    File tmp = new File(getCacheDir(), "replay.mp4");
                    float secs = recorder.save(tmp);
                    String file = safe(name) + " " + new SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(new Date()) + ".mp4";
                    Uri saved = publish(getContentResolver(), tmp, file);
                    tmp.delete();
                    note = saved != null ? "Saved " + Math.round(secs) + " s of " + name + "." : "Couldn't save the clip.";
                } catch (Exception e) {
                    note = "Couldn't save the clip: " + e.getMessage();
                }
                lastNote = note;
                final String n = note;
                ui.post(new Runnable() {
                    @Override public void run() {
                        saving = false;
                        flash(n.startsWith("Saved") ? "Saved ✓" : "Failed");
                        android.widget.Toast.makeText(ReplayService.this, n, android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    static String safe(String s) {
        String t = s.replaceAll("[^\\p{L}\\p{N} ._-]", " ").replaceAll(" +", " ").trim();
        return t.isEmpty() ? "Replay" : (t.length() > 60 ? t.substring(0, 60).trim() : t);
    }

    /** Copies the clip into Movies/Azahar Replays so it shows in the gallery and can be shared. */
    static Uri publish(ContentResolver cr, File src, String name) throws Exception {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + FOLDER);
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri uri = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        if (uri == null) return null;
        try (InputStream in = new FileInputStream(src); OutputStream out = cr.openOutputStream(uri)) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        v.clear();
        v.put(MediaStore.Video.Media.IS_PENDING, 0);
        cr.update(uri, v, null, null);
        return uri;
    }

    // ---- notification --------------------------------------------------------------------------

    private Notification notification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Instant Replay", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        int pf = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent save = PendingIntent.getService(this, 1, new Intent(this, ReplayService.class).setAction(ACTION_SAVE), pf);
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, ReplayService.class).setAction(ACTION_STOP), pf);
        PendingIntent open = PendingIntent.getActivity(this, 3, new Intent(this, ReplayActivity.class), pf);
        int secs = settings == null ? prefs(this).getInt(KEY_SECONDS, 30) : settings.seconds;
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.presence_video_online)
                .setContentTitle("Instant Replay: " + game)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Save last " + secs + " s", save).build())
                .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
                .build();
    }

    private void updateNotification() {
        if (settings == null) return;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTE_ID,
                notification("Keeping the last " + settings.seconds + " s" + (settings.mic ? " · mic on" : "")));
    }

    // ---- floating save button on the lower screen ----------------------------------------------

    private void showOverlay() {
        if (!prefs(this).getBoolean(KEY_BUTTON, true) || !Settings.canDrawOverlays(this)) return;
        try {
            Display target = null;
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            for (Display d : dm.getDisplays()) {
                if (d.getDisplayId() == Display.DEFAULT_DISPLAY) continue;
                Display.Mode mode = d.getMode();
                if (Screens.isHandheldSize(mode.getPhysicalWidth(), mode.getPhysicalHeight())) target = d;
            }
            if (target == null) target = dm.getDisplay(Display.DEFAULT_DISPLAY);
            Context dc = createDisplayContext(target);
            if (Build.VERSION.SDK_INT >= 30) dc = dc.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null);
            overlayWm = (WindowManager) dc.getSystemService(WINDOW_SERVICE);
            overlay = new TextView(dc);
            overlay.setText("⏺ Save");
            overlay.setTextColor(Color.WHITE);
            overlay.setTextSize(13);
            overlay.setPadding(28, 14, 28, 14);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xB0C62828);
            bg.setCornerRadius(60);
            overlay.setBackground(bg);
            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            SharedPreferences p = prefs(this);
            lp.x = p.getInt("button_x", 16);
            lp.y = p.getInt("button_y", 16);
            overlay.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                int startX, startY;
                boolean moved;

                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX(); downY = e.getRawY();
                            startX = lp.x; startY = lp.y; moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                            if (Math.abs(dx) + Math.abs(dy) > 24) moved = true;
                            if (moved) {
                                lp.x = startX + (int) dx;
                                lp.y = startY + (int) dy;
                                try { overlayWm.updateViewLayout(overlay, lp); } catch (Exception ignored) {}
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (moved) prefs(ReplayService.this).edit().putInt("button_x", lp.x).putInt("button_y", lp.y).apply();
                            else saveClip();
                            return true;
                    }
                    return false;
                }
            });
            overlayWm.addView(overlay, lp);
        } catch (Exception e) {
            overlay = null;
            lastNote = lastNote + " (Save button couldn't be shown: " + e.getMessage() + ")";
        }
    }

    private final Runnable resetLabel = new Runnable() {
        @Override public void run() { if (overlay != null) overlay.setText("⏺ Save"); }
    };

    private void flash(String text) {
        if (overlay == null) return;
        overlay.setText(text);
        ui.removeCallbacks(resetLabel);
        ui.postDelayed(resetLabel, 2000);
    }

    @Override
    public void onDestroy() {
        running = null;
        if (overlay != null) {
            try { overlayWm.removeView(overlay); } catch (Exception ignored) {}
            overlay = null;
        }
        if (recorder != null) recorder.stop();
        recorder = null;
        if (projection != null) {
            try { projection.stop(); } catch (Exception ignored) {}
            projection = null;
        }
        if (!lastNote.startsWith("Replay couldn't")) lastNote = "Replay is off.";
        super.onDestroy();
    }
}
