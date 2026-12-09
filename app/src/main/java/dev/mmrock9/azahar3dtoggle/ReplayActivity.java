package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Size;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Saved replays: a list, and a player. Side-by-side clips (recorded from the glasses in 3D) can be
 * watched in 3D (both halves, for the glasses in 3D mode) or 2D (one eye, filling the screen).
 */
public class ReplayActivity extends Activity {

    static final String EXTRA_CLIP = "clip";

    private static final int BG = 0xFF101418, CARD = 0xFF1C232B, TEXT = 0xFFECEFF4, SUB = 0xFF9AA5B1, ACCENT = 0xFF4FC3F7;

    private static final class Clip {
        Uri uri;
        String name;
        long date, durationMs;
        int width, height;

        boolean sideBySide() { return height > 0 && width >= height * 3; }
    }

    private final Handler ui = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private TextureView texture;
    private SeekBar seek;
    private TextView playButton, viewButton, timeText;
    private Clip current;
    private boolean show3d = true;
    private final List<Clip> clips = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String clip = getIntent().getStringExtra(EXTRA_CLIP);
        loadClips();
        if (clip != null) {
            for (Clip c : clips) if (c.uri.toString().equals(clip)) { showPlayer(c); return; }
        }
        showList();
    }

    private void loadClips() {
        clips.clear();
        String[] cols = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.DURATION, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT};
        String where = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?";
        String[] args = {Environment.DIRECTORY_MOVIES + "/" + ReplayService.FOLDER + "%"};
        try (Cursor c = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, where, args,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext()) {
                Clip x = new Clip();
                x.uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
                x.name = c.getString(1);
                x.date = c.getLong(2) * 1000;
                x.durationMs = c.getLong(3);
                x.width = c.getInt(4);
                x.height = c.getInt(5);
                clips.add(x);
            }
        } catch (Exception ignored) {
        }
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String s) {
        TextView t = text(s, 14, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), 0xFF2E3A46);
        t.setBackground(bg);
        return t;
    }

    // ---- list ------------------------------------------------------------------------------------

    private void showList() {
        releasePlayer();
        current = null;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹ Back");
        back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        bar.addView(back);
        TextView title = text("  Replays", 22, TEXT, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(bar);
        TextView where = text("Saved in Movies/" + ReplayService.FOLDER + ". " + clips.size()
                + (clips.size() == 1 ? " clip." : " clips."), 13, SUB, false);
        where.setPadding(0, dp(8), 0, dp(8));
        root.addView(where);
        if (clips.isEmpty()) {
            TextView none = text("No replays yet. Turn on Instant Replay in Settings > Replay, play, then tap the "
                    + "floating ⏺ Save button (or Save in the notification).", 15, SUB, false);
            none.setPadding(0, dp(24), 0, 0);
            root.addView(none);
        }
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        View first = null;
        for (final Clip c : clips) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setFocusable(true);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(CARD);
            bg.setCornerRadius(dp(10));
            row.setBackground(bg);
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            try {
                Bitmap bm = getContentResolver().loadThumbnail(c.uri, new Size(320, 180), null);
                thumb.setImageBitmap(bm);
            } catch (Exception ignored) {
                thumb.setBackgroundColor(Color.BLACK);
            }
            row.addView(thumb, new LinearLayout.LayoutParams(dp(128), dp(72)));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(12), 0, 0, 0);
            String name = c.name == null ? "Replay" : c.name.replaceAll("\\.mp4$", "");
            info.addView(text(name, 15, TEXT, true));
            info.addView(text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(c.date))
                    + " · " + Math.round(c.durationMs / 1000f) + " s" + (c.sideBySide() ? " · 3D" : ""), 12, SUB, false));
            row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showPlayer(c); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(8));
            list.addView(row, lp);
            if (first == null) first = row;
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        if (first != null) first.requestFocus();
    }

    // ---- player ----------------------------------------------------------------------------------

    private void showPlayer(final Clip c) {
        current = c;
        show3d = c.sideBySide();
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        texture = new TextureView(this);
        root.addView(texture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setBackgroundColor(0xAA000000);
        controls.setPadding(dp(12), dp(8), dp(12), dp(10));
        seek = new SeekBar(this);
        controls.addView(seek);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹ Replays");
        back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { loadClips(); showList(); } });
        playButton = button("Pause");
        playButton.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { togglePlay(); } });
        viewButton = button(show3d ? "View: 3D" : "View: 2D");
        viewButton.setVisibility(c.sideBySide() ? View.VISIBLE : View.GONE);
        viewButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                show3d = !show3d;
                viewButton.setText(show3d ? "View: 3D" : "View: 2D");
                fitVideo();
            }
        });
        TextView glasses = button("Watch in glasses");
        glasses.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { openOnGlasses(c); } });
        TextView share = button("Share");
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent s = new Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, c.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(s, "Send replay"));
            }
        });
        TextView delete = button("Delete");
        delete.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(ReplayActivity.this).setMessage("Delete this replay?")
                        .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                releasePlayer();
                                try { getContentResolver().delete(c.uri, null, null); } catch (Exception ignored) {}
                                loadClips();
                                showList();
                            }
                        }).setNegativeButton("Cancel", null).show();
            }
        });
        timeText = text("", 13, SUB, false);
        timeText.setPadding(dp(10), 0, dp(10), 0);
        for (View v : new View[] {back, playButton, viewButton, glasses, share, delete}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, dp(8), 0);
            row.addView(v, lp);
        }
        row.addView(timeText);
        controls.addView(row);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(controls, clp);
        setContentView(root);
        playButton.requestFocus();

        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { startPlayer(new Surface(st)); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { fitVideo(); }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) { releasePlayer(); return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && player != null) player.seekTo(p); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void startPlayer(Surface surface) {
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setDataSource(this, current.uri);
            player.setSurface(surface);
            player.setLooping(true);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    seek.setMax(mp.getDuration());
                    if (current.width == 0) { current.width = mp.getVideoWidth(); current.height = mp.getVideoHeight(); }
                    fitVideo();
                    mp.start();
                    ui.post(tick);
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            timeText.setText("Can't play this clip: " + e.getMessage());
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            try {
                int pos = player.getCurrentPosition();
                seek.setProgress(pos);
                timeText.setText(fmt(pos) + " / " + fmt(player.getDuration()));
            } catch (Exception ignored) {
            }
            ui.postDelayed(this, 250);
        }
    };

    private static String fmt(int ms) {
        int s = ms / 1000;
        return (s / 60) + ":" + String.format(java.util.Locale.US, "%02d", s % 60);
    }

    /** Letterboxes the video; in 2D view a side-by-side clip shows only its left (eye) half. */
    private void fitVideo() {
        if (texture == null || current == null || current.width == 0) return;
        View parent = (View) texture.getParent();
        float vw = parent.getWidth(), vh = parent.getHeight();
        if (vw == 0 || vh == 0) return;
        boolean half = current.sideBySide() && !show3d;
        float showW = half ? current.width / 2f : current.width;
        float scale = Math.min(vw / showW, vh / current.height);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.round(showW * scale), Math.round(current.height * scale), Gravity.CENTER);
        texture.setLayoutParams(lp);
        Matrix m = new Matrix();
        if (half) m.setScale(2f, 1f); // the left half fills the view; the right half falls outside it
        texture.setTransform(m);
        texture.invalidate();
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.isPlaying()) { player.pause(); playButton.setText("Play"); }
        else { player.start(); playButton.setText("Pause"); }
    }

    private void openOnGlasses(Clip c) {
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        Display glasses = null;
        for (Display d : dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            Display.Mode m = d.getMode();
            if (!Screens.isHandheldSize(m.getPhysicalWidth(), m.getPhysicalHeight())) glasses = d;
        }
        if (glasses == null) {
            android.widget.Toast.makeText(this, "Plug in the glasses first.", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        releasePlayer();
        Intent i = new Intent(this, ReplayActivity.class).putExtra(EXTRA_CLIP, c.uri.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(glasses.getDisplayId());
        try {
            startActivity(i, o.toBundle());
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Couldn't open it on the glasses: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (current != null && player != null) {
            switch (keyCode) {
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (getCurrentFocus() == playButton || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) { togglePlay(); return true; }
                    break;
                case KeyEvent.KEYCODE_BUTTON_L1:
                    player.seekTo(Math.max(0, player.getCurrentPosition() - 5000)); return true;
                case KeyEvent.KEYCODE_BUTTON_R1:
                    player.seekTo(Math.min(player.getDuration(), player.getCurrentPosition() + 5000)); return true;
                case KeyEvent.KEYCODE_BUTTON_B:
                case KeyEvent.KEYCODE_BACK:
                    loadClips(); showList(); return true;
            }
        }
        return super.onKeyDown(keyCode, e);
    }

    private void releasePlayer() {
        ui.removeCallbacks(tick);
        if (player != null) {
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null && player.isPlaying()) { player.pause(); if (playButton != null) playButton.setText("Play"); }
    }

    @Override
    protected void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }
}
