package dev.mmrock9.azahar3dtoggle;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageInstaller;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home page: your 3DS games. Picking one starts it in 3D (glasses show the top screen, the
 * Thor's lower screen is the touch screen). "2D" puts Azahar back to normal Thor play, and the
 * cog opens Settings. Works with the Thor's controls: D-pad / stick to move, A to choose,
 * Start for Settings, B to go back.
 */
public class MainActivity extends Activity {

    /** Tried in order: the Azahar 3D+ mod first, then official Azahar. */
    static final String[] AZAHAR_PACKAGES = {
            "org.azahar_emu.azahar.plus3d", // Azahar 3D+ (3D toggle/depth hotkeys)
            "org.azahar_emu.azahar",     // GitHub "vanilla" build
            "io.github.lime3ds.android"  // Google Play build
    };

    private static final int REQ_PICK_FOLDER = 1;
    private static final int REQ_PICK_GAMES = 2;
    private static final int REQ_PICK_SOUNDS = 3;
    private static final int REQ_PICK_IISU = 40;
    private static final int REQ_REPLAY = 41;
    private static final int REQ_REPLAY_GAME = 42;
    private GameLibrary.Game pendingReplayGame;
    private int pendingReplayHow;
    private boolean skipReplayGate;
    private static final int REQ_PICK_GAME_SOUND = 4;
    private static final String KEY_MENU_SOUNDS = "menu_sounds";
    private static final String KEY_PERF_PRESET = "perf_preset";
    private static final String KEY_SORT = "sort_order"; // 0 recently played, 1 A-Z
    private static final String KEY_NOW_PLAYING = "now_playing_uri";
    private static final String KEY_LAST_DEPTH_WRITTEN = "last_depth_written";
    private static final String KEY_AUTO_BACKUP = "auto_backup";
    private static final String KEY_BACKUP_STATES = "backup_states";
    private static final String KEY_LAST_BACKUP_DAY = "last_backup_day";
    private static final String KEY_LAST_BACKUP_INFO = "last_backup_info";
    private static final String KEY_GLASSES_PROMPTS = "glasses_prompts";
    private static final String KEY_PREVIEW = "lower_preview";
    private static final String KEY_GLASSES_BANNER = "glasses_banner";
    private static final String KEY_LAUNCH_TIME = "glasses_launch_time";
    private static final String KEY_GAME_PACKAGE = "glasses_game_package";
    /** What the glasses show while you browse in glasses mode: 0 the 3D banner, 1 the game list. */
    private static final String KEY_GLASSES_VIEW = "glasses_view";
    private static final String KEY_SHORTCUT_ICONS = "shortcut_icon_style";
    /** Master switch for the turning HOME Menu models (off: icons only). */
    private static final String KEY_BANNERS_3D = "banners_3d";
    static final String ACTION_PLAY_GLASSES = "dev.mmrock9.azahar3dtoggle.PLAY_GLASSES";
    /** With ACTION_PLAY_GLASSES: glasses if they're plugged in, otherwise 2D on the Thor. */
    static final String EXTRA_AUTO = "dev.mmrock9.azahar3dtoggle.AUTO";
    private static final String KEY_IISU_TREE = "iisu_tree";
    /** iiSU's Auto entry with the glasses plugged in: true = always 3D, false = follow the 2D | 3D toggle. */
    private static final String KEY_AUTO_GLASSES = "auto_3d_with_glasses";
    static final String EXTRA_URI = "game_uri";
    static final String EXTRA_NAME = "game_name";
    static final String EXTRA_PID = "game_pid";
    /** The game file's name, when a frontend (iiSU) sends the file. */
    static final String EXTRA_FILE = "game_file";
    private static final String PAGE_BACKUPS = "Save backups";
    private static final String[] PRESET_NAMES = {"Performance", "Balanced", "Quality"};
    private static final int[][] PRESET_RES = {{2, 3}, {3, 4}, {4, 5}}; // {glasses, Thor 2D}
    private static final String PAGE_GLASSES = "Glasses";
    private static final String PAGE_PERF = "Performance";
    private static final String PAGE_GAMES = "Games and folders";
    private static final String PAGE_SCREENS = "Screens";
    private static final String PAGE_SOUNDS = "Sounds";
    private static final String PAGE_ABOUT = "About and updates";
    private static final String PAGE_REPLAY = "Instant Replay";
    private static final String KEY_SOUNDS = "selection_sounds";
    private static final String KEY_SOUNDS_FOLDER = "sounds_folder";
    private static final long SOUND_DELAY_MS = 350;
    private static final String PREFS = "toggle";
    private static final String KEY_TREE = "tree_uri";
    private static final String KEY_GAME_FOLDERS = "game_folders";
    private static final String KEY_LOWER_NAME = "lower_screen_name";
    private static final String KEY_LOWER_ID = "lower_screen_id";
    private static final String KEY_DEPTH = "depth";
    private static final String KEY_LOWER_W = "lower_screen_w";
    private static final String KEY_LOWER_H = "lower_screen_h";
    private static final String KEY_SWAP_HINT = "swap_hint_shown";
    private static final String KEY_RES_3D = "resolution_3d";
    private static final String KEY_RES_2D = "resolution_2d";
    private static final String KEY_STEREO = "glasses_stereo";
    private static final String KEY_GLASSES_LAYOUT = "glasses_layout";
    private static final String KEY_FIX_AT_LAUNCH = "fix_games_at_launch";
    private static final String KEY_ORIG_CYCLE = "original_layouts_to_cycle";
    private static final String KEY_REFRESH_HINT = "refresh_hint_shown";
    /** Button that applies the depth slider mid-game (Azahar's Cycle Layouts hotkey, 3D only). */
    private static final String KEY_REFRESH_KEY = "refresh_hotkey";
    private static final String KEY_ORIG_HOTKEY = "original_cycle_hotkey";
    private static final String KEY_RETURN_CONTROLS = "return_controls_after_slider";
    /** A glasses game was started from here and may still be running on the lower screen. */
    private static final String KEY_GAME_ON_LOWER = "game_on_lower_screen";
    /** Set with KEY_GAME_ON_LOWER when the glasses game runs on the glasses (swap button set). */
    private static final String KEY_GAME_ON_GLASSES = "game_on_glasses";
    /** Left from version 2.9's Swap Screens button: cleared, and the user's own hotkey restored. */
    private static final String KEY_SWAP_KEY = "swap_hotkey";
    private static final String KEY_ORIG_SWAP = "original_swap_hotkey";
    private static final int DEFAULT_RES_3D = 3;
    private static final int DEFAULT_RES_2D = 4;
    private static final int MAX_RES_CHOICE = 6;
    private static final int DEFAULT_DEPTH = 100;
    private static final long UPDATE_CHECK_INTERVAL_MS = 30 * 60 * 1000L;
    private static final long RESCAN_INTERVAL_MS = 30 * 1000L;

    // Colours
    private static final int BG = 0xFF0F1117;
    private static final int CARD = 0xFF1A1D26;
    private static final int CARD_PRESSED = 0xFF252A38;
    private static final int BORDER = 0xFF2B3040;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int SUBTEXT = 0xFF9AA3B5;
    private static final int ACCENT_3D = 0xFF35C6F4;
    private static final int ACCENT_2D = 0xFFB69CFF;
    private static final int GOOD = 0xFF6EE7A8;
    private static final int WARN = 0xFFFFC857;
    private static final int BAD = 0xFFFF6B6B;

    // Survives screen rebuilds / activity recreation within the same process.
    private static long lastUpdateCheck;
    private static Updater.Release availableUpdate;
    private static String updateCheckNote = "";
    private static int overrideCount;
    private static List<GameLibrary.Game> games;
    private static long lastScan;
    private static boolean scanning;
    private static String selectedUri;
    private static Map<String, String> folderSounds = new HashMap<>();

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> icons = new HashMap<>();
    private SharedPreferences prefs;
    private boolean downloading;
    private boolean ignoreSeek;
    private boolean depthSavePending;
    private boolean showingSettings;
    private String settingsPage;          // null: the list of categories
    private ScrollView settingsScroll;
    private int settingsScrollY;
    private UiSounds uiSounds;
    private GameLibrary.Game pendingSoundGame;
    private boolean resumed;
    private boolean backingUp;
    private boolean lastGlassesPresent;
    private AzaharConfig.Mode cachedMode;
    private DisplayManager.DisplayListener glassesWatcher;
    private LowerPreview preview;
    private GlassesShowcase showcase;
    private boolean showingSetup;
    private int setupStep;
    private static final String KEY_SETUP_DONE = "setup_done";
    private static final int SETUP_LAST = 9;
    private int pendingDepth;

    // Views (rebuilt with the screen)
    private final List<SeekBar> depthBars = new ArrayList<>();
    private final List<TextView> depthValues = new ArrayList<>();
    private final List<TextView> statusLines = new ArrayList<>();
    private final List<TextView> updateBars = new ArrayList<>();
    private TextView versionLine;
    private TextView subtitle;
    private GridView grid;
    private GameAdapter adapter;
    private int selectedPos = -1;
    private View modeToggle;
    private TextView seg2d;
    private GlassesIcon seg3d;
    private TextView selName;
    private TextView selPublisher;
    private TextView startButton;
    private ValueAnimator pulse;
    private MediaPlayer player;
    private TextView soundsButton;
    private TextView refreshKeyButton;
    private TextView returnControlsButton;
    private TextView soundsFolderButton;
    private float pulseValue;
    /** Presses this soon after the screen comes up are leftovers (e.g. the A that opened the app). */
    private long readyAt;
    private static final long IGNORE_PRESSES_MS = 700;
    private LinearLayout emptyBox;
    private TextView emptyText;
    private TextView emptyButton;
    private TextView res3dButton;
    private TextView res2dButton;
    private TextView folderButton;
    private TextView lowerButton;
    private TextView fixAtLaunchButton;
    private TextView fixGamesButton;
    private LinearLayout gameFoldersBox;
    private View stereoOn;
    private View stereoOff;
    private View layoutFull;
    private View layoutBoth;
    private CharSequence lastStatus;
    private int lastStatusColor = SUBTEXT;

    private final Runnable saveDepthSoon = new Runnable() {
        @Override public void run() {
            depthSavePending = false;
            saveDepth(pendingDepth);
        }
    };

    // ---- lifecycle --------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (games == null) games = GameLibrary.loadCache(this);
        buildUi();
        handleInstallStatus(getIntent());
        forgetThorSwitch();
        uiSounds = new UiSounds(this);
        if (!prefs.getBoolean(KEY_SETUP_DONE, false)) {
            showingSetup = true;
            setupStep = 0;
            buildUi();
        }
        lastGlassesPresent = screenState().glasses != null;
        undoSwapButton();
        watchGlasses();
        handlePlayIntent(getIntent());
    }

    /** 1.7-2.0 could learn the Thor's screen-off switch; that's gone, so drop what it saved. */
    private void forgetThorSwitch() {
        SharedPreferences.Editor e = prefs.edit();
        for (String k : prefs.getAll().keySet()) {
            if (k.startsWith("thor_")) e.remove(k);
        }
        e.apply();
        new File(getFilesDir(), "settings-snapshot.json").delete();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleInstallStatus(intent);
        handlePlayIntent(intent);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildUi(); // e.g. moved between the Thor's wide top screen and the near-square lower screen
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        readyAt = android.os.SystemClock.uptimeMillis() + IGNORE_PRESSES_MS;
        refresh();
        checkForUpdate(false);
        if (System.currentTimeMillis() - lastScan > RESCAN_INTERVAL_MS) rescan();
        startPulse();
        resumed = true;
        checkGameStillOpen();
        updatePreview();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        ui.removeCallbacks(watchGame);
        dismissPreview();
        stopPulse();
        stopSound();
        if (depthSavePending) {
            ui.removeCallbacks(saveDepthSoon);
            depthSavePending = false;
            saveDepth(pendingDepth);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // The cursor only breathes while this screen has the controls (like the 3DS menu).
        if (hasFocus) {
            startPulse();
        } else {
            stopPulse();
            stopSound();
        }
    }

    @Override
    public void onBackPressed() {
        if (showingSettings && settingsPage != null && !showingSetup) {
            settingsPage = null;
            settingsScrollY = 0;
            blip(UiSounds.BACK);
            buildUi();
            return;
        }
        if (!showingSettings && !showingSetup && grid == null && nowPlayingFromPrefs() != null) {
            leaveNowPlaying();
            return;
        }
        if (showingSetup) {
            if (setupStep > 0) {
                setupStep--;
                buildUi();
            } else {
                leaveSetup();
            }
        } else if (showingSettings) {
            showSettings(false);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (uiSounds != null) uiSounds.release();
        dismissPreview();
        if (glassesWatcher != null) {
            ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).unregisterDisplayListener(glassesWatcher);
        }
    }

    private void blip(int kind) {
        if (uiSounds != null && prefs.getBoolean(KEY_MENU_SOUNDS, true)) uiSounds.play(kind);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_Y && !showingSettings && !showingSetup
                && games != null && selectedPos >= 0 && selectedPos < games.size() && grid != null) {
            openGameMenu(games.get(selectedPos));
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_X && !showingSettings && !showingSetup && grid != null
                && showcase != null) {
            toggleGlassesView();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_START || keyCode == KeyEvent.KEYCODE_MENU) {
            if (showingSetup) return true;
            showSettings(!showingSettings);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    // ---- UI: building -----------------------------------------------------------------------

    private void buildUi() {
        depthBars.clear();
        depthValues.clear();
        statusLines.clear();
        updateBars.clear();
        setContentView(showingSetup ? buildSetup() : showingSettings ? buildSettings() : buildHome());
        ui.post(new Runnable() {
            @Override public void run() { updatePreview(); }
        });
        showUpdateState();
        if (lastStatus != null) status(lastStatus, lastStatusColor);
    }

    private void showSettings(boolean show) {
        if (show != showingSettings) blip(show ? UiSounds.OPEN : UiSounds.BACK);
        showingSettings = show;
        settingsPage = null;
        settingsScrollY = 0;
        buildUi();
        refresh();
        if (show) refreshOverrideCount();
    }

    private View buildHome() {
        grid = null;
        selName = null;
        selPublisher = null;
        startButton = null;
        emptyBox = null;
        Configuration cfg = getResources().getConfiguration();
        boolean wide = cfg.screenWidthDp >= cfg.screenHeightDp * 1.25f;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(10), dp(16), dp(8));

        // Top bar: [2D]  title / subtitle  [update] [replays] [refresh] [cog]
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        // 2D | 3D toggle: the lit side is what Azahar is set to now; press to switch.
        LinearLayout toggle = new LinearLayout(this);
        toggle.setOrientation(LinearLayout.HORIZONTAL);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setFocusable(true);
        toggle.setClickable(true);
        toggle.setPadding(dp(4), dp(4), dp(4), dp(4));
        toggle.setBackground(cardBackground(BORDER, 2));
        seg2d = text("2D", 17, SUBTEXT, true);
        seg2d.setGravity(Gravity.CENTER);
        seg2d.setMinWidth(dp(46));
        seg2d.setPadding(dp(12), dp(6), dp(12), dp(6));
        seg2d.setContentDescription("2D: normal Thor play");
        toggle.addView(seg2d, wrap());
        // The glasses side: lit when Azahar is set up for the glasses (3D).
        seg3d = new GlassesIcon(this);
        seg3d.setContentDescription("Glasses: play in your XR glasses");
        toggle.addView(seg3d, new LinearLayout.LayoutParams(dp(62), ViewGroup.LayoutParams.MATCH_PARENT));
        toggle.setFocusedByDefault(false);
        modeToggle = toggle;
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (tooSoon()) return;
                confirmSwitch(currentMode() != AzaharConfig.Mode.MODE_3D);
            }
        });
        bar.addView(toggle, wrap());

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, dp(8), 0);
        titles.addView(text("Games", 22, TEXT, true), wrap());
        subtitle = text("", 13, SUBTEXT, false);
        subtitle.setSingleLine(!wide ? false : true);
        titles.addView(subtitle, wrap());
        bar.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView update = smallButton("");
        update.setTextColor(BG);
        update.setTypeface(Typeface.DEFAULT_BOLD);
        update.setBackground(cardBackgroundFilled(GOOD));
        update.setVisibility(View.GONE);
        update.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { installUpdate(); }
        });
        updateBars.add(update);
        LinearLayout.LayoutParams up = wrap();
        up.setMargins(dp(4), 0, dp(4), 0);
        bar.addView(update, up);

        TextView replays = iconButton("📁");
        replays.setContentDescription("Replays");
        replays.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                blip(UiSounds.OPEN);
                startActivity(new Intent(MainActivity.this, ReplayActivity.class));
            }
        });
        bar.addView(replays, up);

        TextView rescan = iconButton("↻");
        rescan.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { rescan(); }
        });
        bar.addView(rescan, up);

        TextView cog = iconButton("⚙");
        cog.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(true); }
        });
        bar.addView(cog, up);
        root.addView(bar, matchWrap());

        GameLibrary.Game playing = nowPlayingGame();
        if (playing != null) {
            buildNowPlaying(root, playing);
        } else {
        // The selected game's name, shown above the icons like on a 3DS
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(14), dp(8), dp(8), dp(8));
        info.setBackground(shape(CARD, BORDER, 1));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        selName = text("", 19, TEXT, true);
        selName.setSingleLine(true);
        selName.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(selName, matchWrap());
        selPublisher = text("", 13, SUBTEXT, false);
        selPublisher.setSingleLine(true);
        names.addView(selPublisher, matchWrap());
        info.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sort = smallButton(prefs.getInt(KEY_SORT, 0) == 0 ? "Sort: Recent" : "Sort: A–Z");
        sort.setMinWidth(dp(110));
        sort.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseSort(); }
        });
        LinearLayout.LayoutParams sl = wrap();
        sl.setMargins(0, 0, dp(8), 0);
        info.addView(sort, sl);
        startButton = smallButton("Start  (A)");
        startButton.setTextColor(BG);
        startButton.setTypeface(Typeface.DEFAULT_BOLD);
        startButton.setTextSize(16);
        startButton.setMinWidth(dp(120));
        startButton.setBackground(cardBackgroundFilled(ACCENT_3D));
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (tooSoon()) return;
                if (games != null && selectedPos >= 0 && selectedPos < games.size()) {
                    launchGame(games.get(selectedPos));
                }
            }
        });
        info.addView(startButton, wrap());
        LinearLayout.LayoutParams ip = matchWrap();
        ip.setMargins(0, dp(10), 0, 0);
        root.addView(info, ip);

        // Games
        FrameLayout content = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(wide ? 104 : 96));
        grid.setStretchMode(GridView.STRETCH_SPACING_UNIFORM);
        grid.setHorizontalSpacing(dp(2));
        grid.setVerticalSpacing(dp(2));
        grid.setPadding(0, dp(6), 0, dp(6));
        grid.setClipToPadding(false);
        grid.setSelector(new ColorDrawable(0x00000000));
        grid.setFocusable(true);
        grid.setFocusedByDefault(true); // the controller starts on your games, not the 2D/3D toggle
        adapter = new GameAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == selectedPos) return;
                selectGame(position, false);
                blip(UiSounds.MOVE);
                playSelectSound();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (tooSoon()) return;
                // Like a 3DS: the first tap picks the game, the second opens it. A opens right away.
                if (grid.isInTouchMode() && position != selectedPos) {
                    selectGame(position, false);
                    blip(UiSounds.MOVE);
                    playSelectSound();
                } else {
                    selectGame(position, false);
                    launchGame(adapter.getItem(position));
                }
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                selectGame(position, false);
                openGameMenu(adapter.getItem(position));
                return true;
            }
        });
        content.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyBox = new LinearLayout(this);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyText = text("", 16, SUBTEXT, false);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(dp(20), 0, dp(20), dp(12));
        emptyBox.addView(emptyText, wrap());
        emptyButton = smallButton("Choose games folder");
        emptyButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickGamesFolder(); }
        });
        emptyBox.addView(emptyButton, wrap());
        content.addView(emptyBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Depth (works while a game is running, with the Cycle Layouts hotkey)
        root.addView(depthRow(), matchWrap());
        }

        TextView status = text("", 13, SUBTEXT, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(6), dp(8), 0);
        statusLines.add(status);
        root.addView(status, matchWrap());

        showGames();
        return root;
    }

    private View buildSettings() {
        versionLine = null;
        int gap = dp(6);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(10), dp(18), dp(14));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = smallButton(settingsPage == null ? "‹ Games" : "‹ Settings");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (settingsPage == null) {
                    showSettings(false);
                } else {
                    settingsPage = null;
                    settingsScrollY = 0;
                    blip(UiSounds.BACK);
                    buildUi();
                }
            }
        });
        bar.addView(back, wrap());
        TextView title = text(settingsPage == null ? "Settings" : settingsPage, 22, TEXT, true);
        title.setPadding(dp(14), 0, dp(8), 0);
        bar.addView(title, wrap());
        root.addView(bar, matchWrap());

        TextView update = smallButton("");
        update.setTextColor(BG);
        update.setTypeface(Typeface.DEFAULT_BOLD);
        update.setBackground(cardBackgroundFilled(GOOD));
        update.setVisibility(View.GONE);
        update.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { installUpdate(); }
        });
        updateBars.add(update);
        LinearLayout.LayoutParams up = matchWrap();
        up.setMargins(gap, gap, gap, 0);
        root.addView(update, up);

        if (settingsPage == null) {
            buildSettingsList(root);
        } else if (PAGE_GLASSES.equals(settingsPage)) {
            buildGlassesPage(root);
        } else if (PAGE_PERF.equals(settingsPage)) {
            buildPerformancePage(root);
        } else if (PAGE_GAMES.equals(settingsPage)) {
            buildGamesPage(root);
        } else if (PAGE_SCREENS.equals(settingsPage)) {
            buildScreensPage(root);
        } else if (PAGE_SOUNDS.equals(settingsPage)) {
            buildSoundsPage(root);
        } else if (PAGE_BACKUPS.equals(settingsPage)) {
            buildBackupsPage(root);
        } else if (PAGE_REPLAY.equals(settingsPage)) {
            buildReplayPage(root);
        } else {
            buildAboutPage(root);
        }

        TextView status = text("", 13, SUBTEXT, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(10), dp(8), 0);
        statusLines.add(status);
        root.addView(status, matchWrap());

        final ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        settingsScroll = scroll;
        final int y = settingsScrollY;
        if (y > 0) {
            scroll.post(new Runnable() {
                @Override public void run() { scroll.scrollTo(0, y); }
            });
        }
        return scroll;
    }

    private void buildSettingsList(LinearLayout root) {
        boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
        boolean both = prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL) == AzaharConfig.GLASSES_BOTH;
        int key = prefs.getInt(KEY_REFRESH_KEY, -1);
        int preset = prefs.getInt(KEY_PERF_PRESET, -1);
        String lower = prefs.getString(KEY_LOWER_NAME, null);
        int n = games == null ? 0 : games.size();
        int folders = gameFolders().size();

        root.addView(categoryTile(new GlassesIcon(this), PAGE_GLASSES,
                (stereo ? "3D" : "Flat") + " · " + (both ? "Both Screens" : "Full Screen")
                        + " · depth " + prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH) + "%"
                        + " · refresh " + (key > 0 ? keyName(key).split(" ")[0] : "not set"), PAGE_GLASSES));
        root.addView(categoryTile(glyph("▲"), PAGE_PERF,
                (preset >= 0 ? PRESET_NAMES[preset] : "Custom")
                        + " · glasses " + Screens.resolutionLabel(prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D))
                        + " · 2D " + Screens.resolutionLabel(prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D)), PAGE_PERF));
        root.addView(categoryTile(glyph("▦"), PAGE_GAMES,
                n + (n == 1 ? " game" : " games") + " · " + folders + (folders == 1 ? " folder" : " folders")
                        + " · Azahar folder " + (hasFolderAccess() ? "set" : "not set"), PAGE_GAMES));
        root.addView(categoryTile(glyph("◫"), PAGE_SCREENS,
                "Lower screen: " + (lower == null ? "Auto" : lower)
                        + " · 3D banners " + (prefs.getBoolean(KEY_BANNERS_3D, true) ? "on" : "off"), PAGE_SCREENS));
        root.addView(categoryTile(glyph("♪"), PAGE_SOUNDS,
                "Menu sounds " + (prefs.getBoolean(KEY_MENU_SOUNDS, true) ? "on" : "off")
                        + " · game sounds " + (prefs.getBoolean(KEY_SOUNDS, true) ? "on" : "off"), PAGE_SOUNDS));
        android.content.SharedPreferences rp = ReplayService.prefs(this);
        root.addView(categoryTile(glyph("⏺"), PAGE_REPLAY,
                (ReplayService.isRunning() ? "Recording now" : rp.getBoolean(ReplayService.KEY_ENABLED, false)
                        ? "On (starts with a game)" : "Off")
                        + " · last " + rp.getInt(ReplayService.KEY_SECONDS, 30) + " s"
                        + " · mic " + (rp.getBoolean(ReplayService.KEY_MIC, false) ? "on" : "off"), PAGE_REPLAY));
        String lastBackup = prefs.getString(KEY_LAST_BACKUP_INFO, null);
        root.addView(categoryTile(glyph("⇩"), PAGE_BACKUPS,
                (prefs.getBoolean(KEY_AUTO_BACKUP, true) ? "Daily automatic backup on" : "Automatic backup off")
                        + (lastBackup == null ? "" : " · last: " + lastBackup), PAGE_BACKUPS));
        root.addView(categoryTile(glyph("i"), PAGE_ABOUT,
                "v" + installedVersion() + (updateCheckNote.isEmpty() ? "" : " · " + updateCheckNote)
                        + " · Getting started", PAGE_ABOUT));
    }

    private TextView glyph(String g) {
        TextView t = text(g, 22, ACCENT_3D, true);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** A row on the Settings list: icon, name, a summary of what's set, and a chevron. */
    private View categoryTile(View icon, String titleText, String summary, final String page) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setPadding(dp(12), dp(12), dp(14), dp(12));
        card.setBackground(cardBackground(BORDER, 1));
        if (icon instanceof GlassesIcon) ((GlassesIcon) icon).setColor(ACCENT_3D);
        card.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(36)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(10), 0, dp(8), 0);
        col.addView(text(titleText, 17, TEXT, true), wrap());
        TextView sum = text(summary, 13, SUBTEXT, false);
        col.addView(sum, wrap());
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(text("›", 24, SUBTEXT, true), wrap());
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                settingsPage = page;
                settingsScrollY = 0;
                blip(UiSounds.OPEN);
                buildUi();
                if (PAGE_GAMES.equals(page)) refreshOverrideCount();
            }
        });
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(dp(6), dp(5), dp(6), dp(5));
        card.setLayoutParams(lp);
        return card;
    }

    private void addRow(LinearLayout root, View v) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(dp(6), dp(6), dp(6), 0);
        root.addView(v, lp);
    }

    private TextView toggleButton(String label, final String key, final boolean def) {
        final boolean on = prefs.getBoolean(key, def);
        TextView b = smallButton(label + ": " + (on ? "ON" : "OFF"));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(key, !on).apply();
                if (KEY_SOUNDS.equals(key) && on) stopSound();
                blip(UiSounds.MOVE);
                refreshButtons();
            }
        });
        return b;
    }

    private void buildGlassesPage(LinearLayout root) {
        boolean wide = getResources().getConfiguration().screenWidthDp
                >= getResources().getConfiguration().screenHeightDp * 1.25f;
        boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
        boolean both = prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL) == AzaharConfig.GLASSES_BOTH;

        root.addView(section("Picture"), matchWrap());
        LinearLayout stereoRow = new LinearLayout(this);
        View on = optionCard(Preview.STEREO, "3D", "Glasses in 3D mode (double-press R1)");
        View off = optionCard(Preview.FLAT, "Flat", "No 3D effect, glasses in normal mode");
        on.setBackground(cardBackground(stereo ? ACCENT_3D : BORDER, stereo ? 3 : 2));
        off.setBackground(cardBackground(!stereo ? ACCENT_3D : BORDER, !stereo ? 3 : 2));
        on.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setGlassesChoice(KEY_STEREO, 1); }
        });
        off.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setGlassesChoice(KEY_STEREO, 0); }
        });
        addPair(stereoRow, on, off, wide);
        root.addView(stereoRow, matchWrap());

        root.addView(section("Default layout (glasses, and the Thor's top screen in 2D)"), matchWrap());
        LinearLayout layoutRow = new LinearLayout(this);
        View full = optionCard(Preview.FULL, "Full Screen", "Only the top screen");
        View two = optionCard(Preview.BOTH, "Both Screens", "Big top screen, small bottom screen");
        full.setBackground(cardBackground(!both ? ACCENT_3D : BORDER, !both ? 3 : 2));
        two.setBackground(cardBackground(both ? ACCENT_3D : BORDER, both ? 3 : 2));
        full.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setGlassesChoice(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL); }
        });
        two.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setGlassesChoice(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_BOTH); }
        });
        addPair(layoutRow, full, two, wide);
        root.addView(layoutRow, matchWrap());

        root.addView(section("Default 3D depth"), matchWrap());
        root.addView(depthRow(), matchWrap());
        root.addView(setupText("Games can have their own depth and layout: hold a game (or press Y on it)."), matchWrap());

        root.addView(section("Refresh button"), matchWrap());
        int key = prefs.getInt(KEY_REFRESH_KEY, -1);
        TextView refresh = smallButton(key > 0
                ? "Refresh button (glasses only): " + keyName(key)
                  + "\nMove the depth slider, then press " + keyName(key) + " in the game to apply it"
                : "Refresh button (glasses only): not set\nPick a button that applies the depth slider mid-game");
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { refreshKeyMenu(); }
        });
        addRow(root, refresh);
        addRow(root, toggleButton("Give the controls back to the game after moving the slider",
                KEY_RETURN_CONTROLS, true));
    }

    private void buildPerformancePage(LinearLayout root) {
        boolean wide = getResources().getConfiguration().screenWidthDp
                >= getResources().getConfiguration().screenHeightDp * 1.25f;
        int preset = prefs.getInt(KEY_PERF_PRESET, -1);
        root.addView(section("Preset"), matchWrap());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        String[] desc = {"Smoothest. Glasses 2x, Thor 3x", "Glasses 3x, Thor 4x", "Sharpest. Glasses 4x, Thor 5x"};
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            final int which = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setFocusable(true);
            card.setClickable(true);
            card.setPadding(dp(10), dp(14), dp(10), dp(14));
            card.addView(text(PRESET_NAMES[i], 17, TEXT, true), wrap());
            TextView d = text(desc[i], 12, SUBTEXT, false);
            d.setGravity(Gravity.CENTER);
            card.addView(d, wrap());
            boolean sel = preset == i;
            card.setBackground(cardBackground(sel ? ACCENT_3D : BORDER, sel ? 3 : 2));
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { applyPreset(which); }
            });
            LinearLayout.LayoutParams lp = wide
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : matchWrap();
            lp.setMargins(dp(6), dp(3), dp(6), dp(3));
            row.addView(card, lp);
        }
        root.addView(row, matchWrap());

        root.addView(section("Resolution (picking one makes the preset Custom)"), matchWrap());
        LinearLayout resRow = new LinearLayout(this);
        TextView r3 = smallButton("Glasses: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D)));
        r3.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseResolution(true); }
        });
        TextView r2 = smallButton("Thor 2D: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D)));
        r2.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseResolution(false); }
        });
        addPair(resRow, r3, r2, true);
        root.addView(resRow, matchWrap());

        root.addView(section("In-game"), matchWrap());
        AzaharConfig cfg = readConfig();
        final boolean fps = cfg != null && "true".equalsIgnoreCase(
                String.valueOf(cfg.get(AzaharConfig.LAYOUT, "performance_overlay_enable")).trim());
        TextView fpsButton = smallButton("Show FPS while playing: " + (fps ? "ON" : "OFF"));
        fpsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setFpsCounter(!fps); }
        });
        addRow(root, fpsButton);
    }

    private void buildLaunchingSection(LinearLayout root) {
        root.addView(section("Starting games"), matchWrap());
        boolean watching = AzaharWatch.hasAccess(this);
        TextView usage = smallButton(watching
                ? "Notices when you close Azahar yourself: on (Usage access)"
                : "Notice when you close Azahar yourself: off. Tap to turn on Usage access");
        usage.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUsageAccess(); }
        });
        addRow(root, usage);
        root.addView(section("iiSU"), matchWrap());
        Uri iisu = iisuTree();
        boolean added = iisu != null && IisuSetup.isAdded(getContentResolver(), iisu);
        TextView addIisu = smallButton(added
                ? "In iiSU's emulator list: yes. Tap to check it again"
                : "Add this app to iiSU's emulator list");
        addIisu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { addToIisu(); }
        });
        addRow(root, addIisu);
        final boolean autoGlasses = prefs.getBoolean(KEY_AUTO_GLASSES, true);
        TextView autoButton = smallButton("Auto 3D with the glasses: " + (autoGlasses ? "ON" : "OFF"));
        autoButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(KEY_AUTO_GLASSES, !autoGlasses).apply();
                blip(UiSounds.MOVE);
                buildUi();
            }
        });
        addRow(root, autoButton);
        root.addView(setupText(autoGlasses
                ? "ON: games from iiSU play in 3D in the glasses whenever they're plugged in, and in 2D on the Thor when they aren't."
                : "OFF: with the glasses plugged in, games from iiSU follow this app's 2D | 3D toggle. Without the glasses they always play in 2D on the Thor."), matchWrap());
        root.addView(setupText("Then in iiSU: highlight 3DS, press Select > Edit Console Settings > Emulator > "
                + "Choose Emulator > \"" + IisuSetup.NAME + "\" > Summary > Update Console. Every 3DS game "
                + "on iiSU's home page then starts through this app: Auto plays in 3D on the glasses when "
                + "they're plugged in and in 2D on the Thor when they aren't (pick \"Always in the glasses\" "
                + "under Choose Core to force 3D). If an iiSU update resets its emulator list, tap the button again.\n"
                + "By hand instead (Custom Launch Command):\n  " + IisuSetup.command(getPackageName(), ".PlayAuto")), matchWrap());
    }

    // ---- Instant Replay ---------------------------------------------------------------------------

    /** With Replay on but not running, asks Android for screen recording first, then starts the game. */
    private boolean replayGate(GameLibrary.Game g, int how) {
        if (skipReplayGate) {
            skipReplayGate = false;
            return false;
        }
        if (!ReplayService.prefs(this).getBoolean(ReplayService.KEY_ENABLED, false) || ReplayService.isRunning()) return false;
        pendingReplayGame = g;
        pendingReplayHow = how;
        try {
            android.media.projection.MediaProjectionManager mpm =
                    (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_REPLAY_GAME);
            return true;
        } catch (Exception e) {
            pendingReplayGame = null;
            return false;
        }
    }

    private void startReplayNow() {
        try {
            android.media.projection.MediaProjectionManager mpm =
                    (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_REPLAY);
        } catch (Exception e) {
            status("Couldn't ask for screen recording: " + e.getMessage(), BAD);
        }
    }

    private void needMicPermission() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 43);
        }
    }

    private void buildReplayPage(LinearLayout root) {
        final android.content.SharedPreferences rp = ReplayService.prefs(this);
        final boolean enabled = rp.getBoolean(ReplayService.KEY_ENABLED, false);
        boolean live = ReplayService.isRunning();
        root.addView(setupText("Keeps the last few seconds of gameplay so you can save a clip after something "
                + "happens. Tap the floating ⏺ Save button on the lower screen (or Save in the notification). "
                + "Clips go to Movies/" + ReplayService.FOLDER + ", ready to send to friends."), matchWrap());

        root.addView(section("Instant Replay"), matchWrap());
        TextView onOff = smallButton("Instant Replay: " + (enabled ? "ON" : "OFF")
                + (enabled ? " (starts when you start a game)" : ""));
        onOff.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                rp.edit().putBoolean(ReplayService.KEY_ENABLED, !enabled).apply();
                if (enabled && ReplayService.isRunning()) ReplayService.stop(MainActivity.this);
                if (!enabled) needMicPermission();
                buildUi();
            }
        });
        addRow(root, onOff);
        TextView now = smallButton(live ? "Recording now. Tap to stop" : "Start recording now (to test it)");
        now.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (ReplayService.isRunning()) {
                    ReplayService.stop(MainActivity.this);
                    ui.postDelayed(new Runnable() { @Override public void run() { buildUi(); } }, 400);
                } else {
                    needMicPermission();
                    startReplayNow();
                }
            }
        });
        addRow(root, now);
        TextView open = smallButton("Watch replays");
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(MainActivity.this, ReplayActivity.class)); }
        });
        addRow(root, open);
        if (!ReplayService.lastNote.isEmpty()) root.addView(setupText(ReplayService.lastNote), matchWrap());

        root.addView(section("Clip length"), matchWrap());
        LinearLayout lens = new LinearLayout(this);
        final int cur = rp.getInt(ReplayService.KEY_SECONDS, 30);
        for (final int secs : new int[] {15, 30, 60, 120}) {
            TextView t = smallButton((secs == cur ? "● " : "") + (secs < 60 ? secs + " s" : (secs / 60) + " min"));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    rp.edit().putInt(ReplayService.KEY_SECONDS, secs).apply();
                    status("Clip length " + (secs < 60 ? secs + " s" : (secs / 60) + " min")
                            + (ReplayService.isRunning() ? ". Applies next time Replay starts." : "."), GOOD);
                    buildUi();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(dp(3), dp(4), dp(3), dp(4));
            lens.addView(t, lp);
        }
        root.addView(lens, matchWrap());

        root.addView(section("Sound and controls"), matchWrap());
        final boolean gameAudio = rp.getBoolean(ReplayService.KEY_GAME_AUDIO, true);
        final boolean mic = rp.getBoolean(ReplayService.KEY_MIC, false);
        final boolean button = rp.getBoolean(ReplayService.KEY_BUTTON, true);
        TextView ga = smallButton("Game sound: " + (gameAudio ? "ON" : "OFF"));
        ga.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                rp.edit().putBoolean(ReplayService.KEY_GAME_AUDIO, !gameAudio).apply();
                if (!gameAudio) needMicPermission();
                buildUi();
            }
        });
        TextView mc = smallButton("Microphone: " + (mic ? "ON" : "OFF"));
        mc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                rp.edit().putBoolean(ReplayService.KEY_MIC, !mic).apply();
                if (!mic) needMicPermission();
                buildUi();
            }
        });
        LinearLayout sound = new LinearLayout(this);
        addPair(sound, ga, mc, true);
        root.addView(sound, matchWrap());
        TextView fb = smallButton("Floating ⏺ Save button on the lower screen: " + (button ? "ON" : "OFF")
                + (button && !android.provider.Settings.canDrawOverlays(this) ? " (needs permission: tap)" : ""));
        fb.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (button && !android.provider.Settings.canDrawOverlays(MainActivity.this)) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {
                    }
                    return;
                }
                rp.edit().putBoolean(ReplayService.KEY_BUTTON, !button).apply();
                buildUi();
            }
        });
        addRow(root, fb);
        root.addView(setupText("Sound and mic changes apply the next time Replay starts. Android asks for "
                + "permission to record the screen each time Replay starts (it stays on across games until you stop it). "
                + "Android only lets apps record the Thor's top screen, so that's what clips show. To check what "
                + "that is in glasses mode: Start recording now, play a few seconds, Save, then Watch replays."), matchWrap());
    }

    private Uri iisuTree() {
        String t = prefs.getString(KEY_IISU_TREE, null);
        if (t == null) return null;
        Uri u = Uri.parse(t);
        for (android.content.UriPermission p : getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(u) && p.isWritePermission()) return u;
        }
        return null;
    }

    private void addToIisu() {
        Uri tree = iisuTree();
        if (tree != null) {
            finishIisu(tree);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Add to iiSU")
                .setMessage("Next, choose iiSU's Emuladores folder:\n\nAndroid > media > com.iisulauncher > "
                        + "iiSULauncher > Emuladores\n\nthen tap \"Use this folder\" and Allow. This app adds a "
                        + "\"" + IisuSetup.NAME + "\" entry next to Azahar's in iiSU's emulator list and keeps "
                        + "the original as a .bak file.")
                .setPositiveButton("Choose folder", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                        pick.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                                android.provider.DocumentsContract.buildDocumentUri(
                                        "com.android.externalstorage.documents", IisuSetup.FOLDER_DOC_ID));
                        try {
                            startActivityForResult(pick, REQ_PICK_IISU);
                        } catch (Exception e) {
                            status("Couldn't open the folder picker: " + e.getMessage(), BAD);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void finishIisu(final Uri tree) {
        status("Adding this app to iiSU's emulator list...", SUBTEXT);
        new Thread(new Runnable() {
            @Override public void run() {
                final IisuSetup.Result r = IisuSetup.apply(getContentResolver(), tree, getPackageName());
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (r.problem != null) {
                            status(r.problem, BAD);
                            return;
                        }
                        String how = "In iiSU: highlight 3DS, press Select > Edit Console Settings > Emulator > "
                                + "Choose Emulator > \"" + IisuSetup.NAME + "\" > Summary > Update Console.";
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(r.alreadyThere ? "Already in iiSU" : "Added to iiSU")
                                .setMessage((r.alreadyThere ? "iiSU's emulator list already has this app. "
                                        : "iiSU's emulator list now has \"" + IisuSetup.NAME + "\". ")
                                        + how + "\n\nIf it isn't listed, restart iiSU (or remove and re-add the 3DS "
                                        + "console in iiSU).")
                                .setPositiveButton("OK", null)
                                .show();
                        status(r.alreadyThere ? "iiSU already has this app as an emulator." : "Added to iiSU's emulator list.", GOOD);
                        if (showingSettings) buildUi();
                    }
                });
            }
        }).start();
    }

    private void buildGamesPage(LinearLayout root) {
        buildLaunchingSection(root);
        root.addView(section("Games folders"), matchWrap());
        for (final Uri folder : gameFolders()) {
            TextView row = smallButton(prettyFolder(folder) + "   (remove)");
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmRemoveFolder(folder); }
            });
            addRow(root, row);
        }
        LinearLayout r = new LinearLayout(this);
        TextView add = smallButton("+ Add games folder");
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickGamesFolder(); }
        });
        TextView look = smallButton("Look for games again");
        look.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                scanning = false;
                rescan();
                status("Looking for games…", SUBTEXT);
            }
        });
        addPair(r, add, look, true);
        root.addView(r, matchWrap());

        root.addView(section("Azahar"), matchWrap());
        Uri tree = treeUri();
        TextView folder = smallButton("Azahar folder: " + (tree == null ? "Not set" : prettyFolder(tree)));
        folder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFolder(); }
        });
        addRow(root, folder);
        addRow(root, toggleButton("Ignore each game's own screen settings in Azahar when starting",
                KEY_FIX_AT_LAUNCH, true));
        if (overrideCount > 0) {
            TextView fix = smallButton("Make " + overrideCount + (overrideCount == 1 ? " game" : " games")
                    + " follow 2D/glasses everywhere (they have their own screen settings in Azahar)");
            fix.setTextColor(BG);
            fix.setTypeface(Typeface.DEFAULT_BOLD);
            fix.setBackground(cardBackgroundFilled(WARN));
            fix.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { confirmFixGames(); }
            });
            addRow(root, fix);
        }
    }

    private void buildBackupsPage(LinearLayout root) {
        TextView now = smallButton(backingUp ? "Backing up…" : "Back up saves now");
        now.setTextColor(BG);
        now.setTypeface(Typeface.DEFAULT_BOLD);
        now.setBackground(cardBackgroundFilled(GOOD));
        now.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { backupNow(false); }
        });
        addRow(root, now);
        addRow(root, toggleButton("Back up automatically once a day, when you start a game", KEY_AUTO_BACKUP, true));
        addRow(root, toggleButton("Include Azahar's save states (bigger backups)", KEY_BACKUP_STATES, false));
        String last = prefs.getString(KEY_LAST_BACKUP_INFO, null);
        root.addView(setupText("\n" + (last == null ? "No backups yet." : "Last backup: " + last) + "\n\n"
                + "Backups are zip files named with the date and time, in the \"backups\" folder inside your "
                + "Azahar folder" + (hasFolderAccess() ? " (" + prettyFolder(treeUri()) + "/backups)" : "")
                + ". They hold every game's in-game save and the shared extra data. To restore one, unzip it "
                + "into the Azahar folder and replace the files (with Azahar closed)."), matchWrap());
    }

    private void buildScreensPage(LinearLayout root) {
        String lower = prefs.getString(KEY_LOWER_NAME, null);
        TextView pick = smallButton("Lower screen: " + (lower == null ? "Auto" : lower));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseLowerScreen(null, true); }
        });
        addRow(root, pick);
        TextView open = smallButton("Open Azahar");
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAzahar(); }
        });
        addRow(root, open);
        addRow(root, toggleButton("Ask to switch modes when the glasses are plugged in or unplugged",
                KEY_GLASSES_PROMPTS, true));
        root.addView(section("Previews while you browse"), matchWrap());
        addRow(root, toggleButton("3D banners: the turning HOME Menu model of the selected game "
                + "(off: just its icon)", KEY_BANNERS_3D, true));
        addRow(root, toggleButton("Show the selected game on the Thor's lower screen", KEY_PREVIEW, true));
        if (prefs.getBoolean(KEY_BANNERS_3D, true)) {
            TextView view = smallButton("In the glasses while you browse (glasses mode): "
                    + (glassesView() == 0 ? "the 3D banner" : "the game list")
                    + "\nTap to switch. Also on the lower screen's button, or X");
            view.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putInt(KEY_GLASSES_VIEW, glassesView() == 0 ? 1 : 0).apply();
                    refreshButtons();
                }
            });
            addRow(root, view);
        }
        root.addView(setupText("Any game's banner can still be opened from its menu (hold it, or press Y): "
                + "View 3D banner."), matchWrap());
        root.addView(section("Other"), matchWrap());
        root.addView(setupText("\nFor glasses play:\n"
                + "  •  Thor Settings > Video Output > \"Turn off handheld console's screen\" must be OFF.\n"
                + "  •  AYN menu > Focus Mode on Auto works: the app hands the controls back to the game "
                + "after you use the depth slider."), matchWrap());
    }

    private void buildSoundsPage(LinearLayout root) {
        addRow(root, toggleButton("Menu sounds", KEY_MENU_SOUNDS, true));
        int total = games == null ? 0 : games.size();
        int jingles = 0;
        int named = 0;
        if (games != null) {
            for (GameLibrary.Game g : games) {
                if (g.soundPath != null) jingles++;
                if (g.iconPath != null) named++;
            }
        }
        addRow(root, toggleButton("Play a game's sound when the cursor rests on it", KEY_SOUNDS, true));
        String found = "Game jingles found in the game files: " + jingles + " of " + total;
        if (total > 0 && jingles == 0 && named == 0) {
            found += " (these games can't be read: encrypted or compressed)";
        }
        root.addView(setupText(found + "\nTo pick a sound for one game, hold it (or press Y) > Sound."), matchWrap());
        String sf = prefs.getString(KEY_SOUNDS_FOLDER, null);
        TextView folder = smallButton(sf == null
                ? "Sounds folder: none"
                : "Sounds folder: " + prettyFolder(Uri.parse(sf)) + " (" + folderSounds.size() + " sounds)");
        folder.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { soundsFolderMenu(); }
        });
        addRow(root, folder);
    }

    private void buildAboutPage(LinearLayout root) {
        versionLine = smallButton("");
        versionLine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                manualCheck = true;
                checkForUpdate(true);
            }
        });
        addRow(root, versionLine);
        showUpdateState();
        TextView again = smallButton("Run Getting started again (sets up everything step by step)");
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startSetup(); }
        });
        addRow(root, again);
        root.addView(setupText("\nTap the version to check for updates. Updates install from GitHub "
                + "(KisharkGIT/Azahar3DToggle)."), matchWrap());
    }

    // ---- save backups ----------------------------------------------------------------------

    private static String today() {
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(new java.util.Date());
    }

    private void maybeAutoBackup() {
        if (!prefs.getBoolean(KEY_AUTO_BACKUP, true) || !hasFolderAccess()) return;
        if (today().equals(prefs.getString(KEY_LAST_BACKUP_DAY, null))) return;
        backupNow(true);
    }

    private void backupNow(final boolean automatic) {
        if (backingUp) return;
        if (!hasFolderAccess()) {
            status("First choose your Azahar folder (Settings > Games and folders).", WARN);
            return;
        }
        backingUp = true;
        prefs.edit().putString(KEY_LAST_BACKUP_DAY, today()).apply();
        if (!automatic) status("Backing up your saves…", SUBTEXT);
        refreshButtons();
        final Uri tree = treeUri();
        final boolean states = prefs.getBoolean(KEY_BACKUP_STATES, false);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                int color;
                try {
                    SaveBackup.Result r = SaveBackup.run(app, tree, states);
                    if (r.name == null) {
                        msg = "No game saves found to back up yet.";
                        color = SUBTEXT;
                    } else {
                        String info = r.name + " (" + r.files + (r.files == 1 ? " file, " : " files, ")
                                + Math.max(1, r.bytes / 1024) + " KB)";
                        prefs.edit().putString(KEY_LAST_BACKUP_INFO, info).apply();
                        msg = (automatic ? "Daily save backup made: " : "Saves backed up: ") + info;
                        color = GOOD;
                    }
                } catch (Exception e) {
                    prefs.edit().remove(KEY_LAST_BACKUP_DAY).apply();
                    msg = "Couldn't back up the saves: " + e.getMessage();
                    color = BAD;
                }
                final String m = msg;
                final int c = color;
                ui.post(new Runnable() {
                    @Override public void run() {
                        backingUp = false;
                        status(m, c);
                        refreshButtons();
                    }
                });
            }
        }, "save-backup").start();
    }

    // ---- home-screen shortcuts that start a game in glasses mode -----------------------------

    private void pinToHome(GameLibrary.Game g) {
        android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
        if (sm == null || !sm.isRequestPinShortcutSupported()) {
            status("Your home screen app doesn't accept shortcuts from other apps. "
                    + "(Android's own launcher, Nova and most others do; some game launchers don't.)", WARN);
            return;
        }
        Intent play = new Intent(this, MainActivity.class);
        play.setAction(ACTION_PLAY_GLASSES);
        play.putExtra(EXTRA_URI, g.uri);
        play.putExtra(EXTRA_NAME, g.name);
        play.putExtra(EXTRA_PID, g.programId);
        play.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        String label = g.name.length() > 24 ? g.name.substring(0, 23) + "…" : g.name;
        android.content.pm.ShortcutInfo info = new android.content.pm.ShortcutInfo.Builder(this,
                "glasses-" + GameProfiles.key(g).hashCode())
                .setShortLabel(label)
                .setLongLabel(g.name + " (glasses)")
                .setIcon(android.graphics.drawable.Icon.createWithBitmap(shortcutIcon(g)))
                .setIntent(play)
                .build();
        try {
            sm.requestPinShortcut(info, null);
            status("Confirm on the home screen to add " + g.name + ".", GOOD);
        } catch (Exception e) {
            status("Couldn't add the shortcut: " + e.getMessage(), BAD);
        }
    }

    /** The game's icon with a "3D" badge in the bottom right, so it stands out from normal ones. */
    private Bitmap shortcutIcon(GameLibrary.Game g) {
        int size = 192;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        RectF whole = new RectF(6, 6, size - 6, size - 6);
        Path clip = new Path();
        clip.addRoundRect(whole, 34, 34, Path.Direction.CW);
        Bitmap icon = icon(g);
        c.save();
        c.clipPath(clip);
        if (icon != null) {
            c.drawBitmap(icon, null, whole, new Paint(Paint.FILTER_BITMAP_FLAG));
        } else {
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(CARD);
            c.drawRect(whole, bg);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(TEXT);
            t.setTextSize(90);
            t.setTextAlign(Paint.Align.CENTER);
            t.setFakeBoldText(true);
            c.drawText(g.name.isEmpty() ? "?" : g.name.substring(0, 1).toUpperCase(), size / 2f, size / 2f + 32, t);
        }
        c.restore();
        // "3D" badge: dark outline, accent fill, white bold text
        RectF badge = new RectF(size - 100, size - 70, size - 4, size - 4);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setColor(0xE0101018);
        c.drawRoundRect(badge, 18, 18, edge);
        RectF fill = new RectF(badge.left + 5, badge.top + 5, badge.right - 5, badge.bottom - 5);
        Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
        accent.setColor(ACCENT_3D);
        c.drawRoundRect(fill, 14, 14, accent);
        Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        label.setColor(Palette.textOn(ACCENT_3D));
        label.setTextSize(44);
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        label.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = label.getFontMetrics();
        c.drawText("3D", fill.centerX(), fill.centerY() - (fm.ascent + fm.descent) / 2, label);
        return out;
    }

    /** Gives shortcuts made by older versions the current icon (once). */
    private void refreshPinnedShortcuts() {
        if (prefs.getInt(KEY_SHORTCUT_ICONS, 0) >= 2 || games == null || games.isEmpty()) return;
        prefs.edit().putInt(KEY_SHORTCUT_ICONS, 2).apply();
        try {
            android.content.pm.ShortcutManager sm = getSystemService(android.content.pm.ShortcutManager.class);
            if (sm == null) return;
            List<android.content.pm.ShortcutInfo> updates = new ArrayList<>();
            for (android.content.pm.ShortcutInfo info : sm.getPinnedShortcuts()) {
                Intent in = info.getIntent();
                String uri = in == null ? null : in.getStringExtra(EXTRA_URI);
                if (uri == null) continue;
                for (GameLibrary.Game g : games) {
                    if (!g.uri.equals(uri)) continue;
                    updates.add(new android.content.pm.ShortcutInfo.Builder(this, info.getId())
                            .setIcon(android.graphics.drawable.Icon.createWithBitmap(shortcutIcon(g)))
                            .build());
                    break;
                }
            }
            if (!updates.isEmpty()) sm.updateShortcuts(updates);
        } catch (Exception ignored) {
        }
    }

    /** Checks again every few seconds while the "now playing" page is up. */
    private final Runnable watchGame = new Runnable() {
        @Override public void run() { checkGameStillOpen(); }
    };

    /**
     * If Azahar's game screen was closed (Usage access tells us), stop acting like the game is
     * running: back to the games.
     */
    private void checkGameStillOpen() {
        ui.removeCallbacks(watchGame);
        if (!prefs.contains(KEY_NOW_PLAYING) && !prefs.getBoolean(KEY_GAME_ON_LOWER, false)) return;
        long since = prefs.getLong(KEY_LAUNCH_TIME, 0);
        if (since > 0 && System.currentTimeMillis() - since > 8000) {
            Boolean open = AzaharWatch.gameOpen(this, prefs.getString(KEY_GAME_PACKAGE, null), since);
            if (Boolean.FALSE.equals(open)) {
                boolean wasShowing = nowPlayingGame() != null;
                prefs.edit().remove(KEY_NOW_PLAYING).putBoolean(KEY_GAME_ON_LOWER, false)
                        .putBoolean(KEY_GAME_ON_GLASSES, false).apply();
                if (wasShowing) {
                    buildUi();
                    status("Azahar was closed, so you're back at your games.", SUBTEXT);
                }
                return;
            }
        }
        if (resumed && nowPlayingGame() != null) ui.postDelayed(watchGame, 3000);
    }

    /** A home-screen shortcut was tapped: start that game in glasses mode. */
    private void handlePlayIntent(Intent intent) {
        if (intent == null || !ACTION_PLAY_GLASSES.equals(intent.getAction())) return;
        final String uri = intent.getStringExtra(EXTRA_URI);
        String name = intent.getStringExtra(EXTRA_NAME);
        String file = intent.getStringExtra(EXTRA_FILE);
        long pid = intent.getLongExtra(EXTRA_PID, 0);
        final boolean auto = intent.getBooleanExtra(EXTRA_AUTO, false);
        intent.setAction(Intent.ACTION_MAIN); // don't start it again if the screen is rebuilt
        if (uri == null) return;
        GameLibrary.Game found = null;
        if (games != null) {
            for (GameLibrary.Game g : games) {
                if (g.uri.equals(uri) || (pid != 0 && g.programId == pid)) found = g;
            }
            // From a frontend: the same file in this app's library opens with the access it keeps
            if (found == null && file != null) {
                for (GameLibrary.Game g : games) {
                    if (file.equalsIgnoreCase(g.fileName)) found = g;
                }
            }
        }
        if (found == null) {
            found = new GameLibrary.Game();
            found.uri = uri;
            found.name = name == null ? "your game" : name;
            found.fileName = file != null ? file : found.name;
            found.programId = pid;
        }
        if (showingSetup) return;
        showingSettings = false;
        final GameLibrary.Game g = found;
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (!auto) launchGame(g, LAUNCH_GLASSES);
                else if (screenState().glasses == null) launchGame(g, LAUNCH_2D);
                else launchGame(g, prefs.getBoolean(KEY_AUTO_GLASSES, true) ? LAUNCH_GLASSES : LAUNCH_TOGGLE);
            }
        }, 400);
    }

    // ---- glasses plugged in / unplugged ---------------------------------------------------

    private final Runnable checkGlasses = new Runnable() {
        @Override public void run() {
            boolean present = screenState().glasses != null;
            if (present == lastGlassesPresent) return;
            lastGlassesPresent = present;
            if (!resumed || showingSetup || !prefs.getBoolean(KEY_GLASSES_PROMPTS, true)) return;
            AzaharConfig.Mode mode = currentMode();
            if (present && mode == AzaharConfig.Mode.MODE_2D) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Glasses plugged in")
                        .setMessage("Switch to glasses mode? (Closes Azahar if it's open.)")
                        .setPositiveButton("Use the glasses", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) { switchTo3D(); }
                        })
                        .setNegativeButton("Not now", null)
                        .show();
            } else if (!present && mode == AzaharConfig.Mode.MODE_3D) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Glasses unplugged")
                        .setMessage("Go back to 2D? (Closes Azahar if it's open.)")
                        .setPositiveButton("Switch to 2D", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) { switchTo2D(); }
                        })
                        .setNegativeButton("Not now", null)
                        .show();
            }
        }
    };

    private void watchGlasses() {
        glassesWatcher = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { soon(); }
            @Override public void onDisplayRemoved(int id) { soon(); }
            @Override public void onDisplayChanged(int id) { soon(); }

            // Switching the glasses between 2D and 3D briefly looks like an unplug: wait it out.
            private void soon() {
                ui.removeCallbacks(checkGlasses);
                ui.postDelayed(checkGlasses, 3000);
                ui.post(new Runnable() {
                    @Override public void run() { updatePreview(); }
                });
            }
        };
        ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).registerDisplayListener(glassesWatcher, ui);
    }

    // ---- the selected game on the Thor's lower screen --------------------------------------

    private void dismissPreview() {
        ui.removeCallbacks(loadBanner);
        if (preview != null) {
            try {
                preview.dismiss();
            } catch (Exception ignored) {
            }
            preview = null;
        }
        dismissShowcase();
    }

    private void dismissShowcase() {
        stopMirror();
        if (showcase != null) {
            try {
                showcase.dismiss();
            } catch (Exception ignored) {
            }
            showcase = null;
        }
    }

    /** Reads the selected game's 3D banner (after a moment, so fast scrolling doesn't queue them all). */
    private final Runnable loadBanner = new Runnable() {
        @Override public void run() {
            if (games == null || selectedPos < 0 || selectedPos >= games.size()) return;
            if (preview == null && showcase == null) return;
            BannerCache.load(MainActivity.this, games.get(selectedPos), new BannerCache.Callback() {
                @Override public void loaded(GameLibrary.Game g, BannerModel model, String problem) {
                    if (games == null || selectedPos < 0 || selectedPos >= games.size()
                            || !games.get(selectedPos).uri.equals(g.uri)) {
                        return;
                    }
                    if (preview != null) preview.showModel(g.uri, model);
                    if (showcase != null) showcase.showModel(g.uri, model);
                }
            });
        }
    };

    private void updatePreview() {
        updateShowcase();
        boolean want = resumed && prefs.getBoolean(KEY_PREVIEW, true) && !showingSettings && !showingSetup
                && grid != null && games != null && selectedPos >= 0 && selectedPos < games.size();
        Display lower = want ? screenState().lower : null;
        if (lower == null) {
            if (preview != null) {
                try {
                    preview.dismiss();
                } catch (Exception ignored) {
                }
                preview = null;
            }
            requestBanner();
            return;
        }
        if (preview == null || preview.getDisplay().getDisplayId() != lower.getDisplayId()) {
            dismissPreview();
            try {
                preview = new LowerPreview(this, lower);
                preview.show();
            } catch (Exception e) {
                preview = null;
                return;
            }
        }
        GameLibrary.Game g = games.get(selectedPos);
        boolean glasses = cachedMode != AzaharConfig.Mode.MODE_2D;
        if (showcase == null) preview.setGlassesLabel(null);
        else preview.setGlassesLabel(glassesView() == 0
                ? "Glasses: 3D banner  ·  tap for the game list (X)"
                : "Glasses: game list  ·  tap for the 3D banner (X)");
        preview.bind(g, icon(g), gameColors(g), glasses
                ? "Starts with the glasses" + (prefs.getInt(KEY_STEREO, 1) == 1 ? " in 3D" : "")
                : "Starts in 2D on the Thor");
        requestBanner();
    }

    private void requestBanner() {
        ui.removeCallbacks(loadBanner);
        if (!prefs.getBoolean(KEY_BANNERS_3D, true)) {
            if (preview != null) preview.showIcon();
            return;
        }
        if (preview == null && showcase == null) return;
        ui.postDelayed(loadBanner, 160);
    }

    /**
     * In glasses mode, while you browse, the glasses show the selected game's HOME Menu banner
     * turning, in 3D when they're in 3D mode.
     */
    private void updateShowcase() {
        // In glasses mode the glasses always get something sensible while you're in this app: the
        // banner, or this screen copied (Android's own mirroring splits it in their 3D mode)
        boolean want = resumed && cachedMode == AzaharConfig.Mode.MODE_3D && nowPlayingGame() == null;
        Display glasses = want ? screenState().glasses : null;
        if (glasses == null) {
            dismissShowcase();
            return;
        }
        if (showcase == null || showcase.getDisplay().getDisplayId() != glasses.getDisplayId()) {
            dismissShowcase();
            try {
                showcase = new GlassesShowcase(this, glasses);
                showcase.show();
            } catch (Exception e) {
                showcase = null;
                return;
            }
        }
        Display.Mode m = glasses.getMode();
        boolean sbs = Screens.isSideBySide3D(m.getPhysicalWidth(), m.getPhysicalHeight());
        showcase.setStereo(sbs);
        boolean banner = grid != null && games != null && selectedPos >= 0 && selectedPos < games.size()
                && glassesView() == 0;
        if (banner) {
            GameLibrary.Game g = games.get(selectedPos);
            showcase.bind(g, icon(g), sbs, effectiveDepth(g) / 100f);
            stopMirror();
        } else {
            showcase.showMirror();
            startMirror();
        }
        if (preview != null) preview.setGlassesLabel(glassesView() == 0
                ? "Glasses: 3D banner  ·  tap for the game list (X)"
                : "Glasses: game list  ·  tap for the 3D banner (X)");
    }

    /** The depth a game starts with: its own, or the default. */
    private int effectiveDepth(GameLibrary.Game g) {
        GameProfiles.Profile p = GameProfiles.get(this, g);
        return p.depth != null ? p.depth : prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH);
    }

    private int glassesView() {
        if (!prefs.getBoolean(KEY_BANNERS_3D, true)) return 1;
        return prefs.getInt(KEY_GLASSES_VIEW, prefs.getBoolean(KEY_GLASSES_BANNER, true) ? 0 : 1);
    }

    /** Lower screen button / X: the glasses swap between the 3D banner and the game list. */
    private void toggleGlassesView() {
        if (!prefs.getBoolean(KEY_BANNERS_3D, true)) {
            status("3D banners are off (Settings > Screens), so the glasses show the game list.", SUBTEXT);
            return;
        }
        prefs.edit().putInt(KEY_GLASSES_VIEW, glassesView() == 0 ? 1 : 0).apply();
        blip(UiSounds.MOVE);
        updatePreview();
    }

    // ---- the game list in the glasses: a live copy of this screen, once per eye in 3D ------

    private final Bitmap[] mirrorFrames = new Bitmap[2];
    private int mirrorNext;

    private final Runnable mirrorTick = new Runnable() {
        @Override public void run() {
            if (showcase == null || !showcase.mirroring() || !resumed) return;
            View decor = getWindow().getDecorView();
            int w = decor.getWidth(), h = decor.getHeight();
            if (w <= 0 || h <= 0) {
                ui.postDelayed(this, 200);
                return;
            }
            int bw = Math.max(1, w * 2 / 3), bh = Math.max(1, h * 2 / 3);
            Bitmap b = mirrorFrames[mirrorNext];
            if (b == null || b.getWidth() != bw || b.getHeight() != bh) {
                b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                mirrorFrames[mirrorNext] = b;
            }
            final Bitmap target = b;
            try {
                android.view.PixelCopy.request(getWindow(), target, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                    @Override public void onPixelCopyFinished(int result) {
                        if (result == android.view.PixelCopy.SUCCESS && showcase != null) {
                            showcase.setMirrorFrame(target);
                            mirrorNext ^= 1;
                        }
                        ui.postDelayed(mirrorTick, 33);
                    }
                }, ui);
            } catch (Exception e) {
                ui.postDelayed(this, 500);
            }
        }
    };

    private void startMirror() {
        ui.removeCallbacks(mirrorTick);
        ui.post(mirrorTick);
    }

    private void stopMirror() {
        ui.removeCallbacks(mirrorTick);
    }

    /** Draws the latest copy of the main screen, side by side when the glasses are in 3D. */
    static final class MirrorView extends View {
        private Bitmap frame;
        boolean stereo;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF dst = new RectF();

        MirrorView(Context c) {
            super(c);
        }

        void setFrame(Bitmap b) {
            frame = b;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(0xFF000000);
            if (frame == null) return;
            int eyes = stereo ? 2 : 1;
            float ew = getWidth() / (float) eyes, h = getHeight();
            float scale = Math.min(ew / frame.getWidth(), h / frame.getHeight());
            float fw = frame.getWidth() * scale, fh = frame.getHeight() * scale;
            for (int e = 0; e < eyes; e++) {
                float x = e * ew + (ew - fw) / 2, y = (h - fh) / 2;
                dst.set(x, y, x + fw, y + fh);
                c.drawBitmap(frame, null, dst, paint);
            }
        }
    }

    private static float[] rgbaOf(int argb, float alpha) {
        return new float[] {((argb >> 16) & 0xFF) / 255f, ((argb >> 8) & 0xFF) / 255f, (argb & 0xFF) / 255f, alpha};
    }

    /** The glasses while browsing: the game's 3D banner on black (see-through in the glasses). */
    final class GlassesShowcase extends android.app.Presentation {
        private final FrameLayout root;
        private final BannerView banner;
        private final LinearLayout fallback;
        private final MirrorView mirror;
        private boolean mirroring;
        private float depth = 1f;
        private String shownUri;
        private BannerModel shownModel;
        private boolean stereo;
        private GameLibrary.Game game;
        private Bitmap icon;

        GlassesShowcase(Context ctx, Display display) {
            super(ctx, display);
            Context c = getContext();
            root = new FrameLayout(c);
            root.setBackgroundColor(0xFF000000);
            banner = new BannerView(c, new float[] {0, 0, 0, 1});
            banner.setVisibility(View.GONE);
            root.addView(banner, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            fallback = new LinearLayout(c);
            fallback.setOrientation(LinearLayout.HORIZONTAL);
            root.addView(fallback, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            mirror = new MirrorView(c);
            mirror.setVisibility(View.GONE);
            root.addView(mirror, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            setContentView(root);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        boolean mirroring() {
            return mirroring;
        }

        void setStereo(boolean sideBySide) {
            mirror.stereo = sideBySide;
            mirror.invalidate();
        }

        /** Shows the game list (a copy of the main screen) instead of the banner. */
        void showMirror() {
            if (mirroring) return;
            mirroring = true;
            banner.setVisibility(View.GONE);
            fallback.setVisibility(View.GONE);
            mirror.setVisibility(View.VISIBLE);
        }

        void setMirrorFrame(Bitmap b) {
            if (mirroring) mirror.setFrame(b);
        }

        void setDepth(float d) {
            depth = d;
            banner.setStereo(stereo, d);
        }

        void bind(GameLibrary.Game g, Bitmap ic, boolean sideBySide, float depthNow) {
            boolean wasMirroring = mirroring;
            if (mirroring) {
                mirroring = false;
                mirror.setVisibility(View.GONE);
                shownUri = null;
            }
            boolean changed = wasMirroring || game == null || !game.uri.equals(g.uri) || stereo != sideBySide;
            game = g;
            icon = ic;
            stereo = sideBySide;
            depth = depthNow;
            banner.setStereo(sideBySide, depthNow);
            if (!g.uri.equals(shownUri)) {
                // Until its banner is read: the icon (once per eye in 3D)
                shownUri = null;
                banner.setVisibility(View.GONE);
                fallback.setVisibility(View.VISIBLE);
            }
            if (changed) buildFallback();
        }

        private void buildFallback() {
            fallback.removeAllViews();
            int copies = stereo ? 2 : 1;
            for (int i = 0; i < copies; i++) {
                LinearLayout eye = new LinearLayout(getContext());
                eye.setOrientation(LinearLayout.VERTICAL);
                eye.setGravity(Gravity.CENTER);
                GameTile t = new GameTile(getContext());
                t.setGame(icon, game.name);
                eye.addView(t, new LinearLayout.LayoutParams(dp(150), dp(150)));
                TextView n = new TextView(getContext());
                n.setText(game.name);
                n.setTextColor(TEXT);
                n.setTextSize(20);
                n.setGravity(Gravity.CENTER);
                n.setPadding(dp(12), dp(10), dp(12), 0);
                eye.addView(n, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                fallback.addView(eye, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
        }

        /** The banner for uri arrived (null: the game has none we can read; keep the icon). */
        void showModel(String uri, BannerModel m) {
            if (mirroring || game == null || !game.uri.equals(uri)) return;
            shownUri = uri;
            if (m == null) {
                banner.setVisibility(View.GONE);
                fallback.setVisibility(View.VISIBLE);
                return;
            }
            if (m != shownModel) {
                shownModel = m;
                banner.setModel(m);
            }
            fallback.setVisibility(View.GONE);
            banner.setVisibility(View.VISIBLE);
        }
    }

    /** Shown on the lower screen while you browse: the selected game, big. Tap it to start. */
    final class LowerPreview extends android.app.Presentation {
        private final TextView glassesToggle;
        private final GameTile tile;
        private final BannerView banner;
        private BannerModel shownModel;
        private String uri;
        private final TextView name;
        private final TextView publisher;
        private final TextView mode;
        private final LinearLayout root;

        LowerPreview(Context ctx, Display display) {
            super(ctx, display);
            Context c = getContext();
            root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setPadding(dp(24), dp(16), dp(24), dp(24));
            glassesToggle = new TextView(c);
            glassesToggle.setTextSize(15);
            glassesToggle.setTextColor(TEXT);
            glassesToggle.setTypeface(Typeface.DEFAULT_BOLD);
            glassesToggle.setGravity(Gravity.CENTER);
            glassesToggle.setPadding(dp(18), dp(12), dp(18), dp(12));
            glassesToggle.setBackground(shape(CARD, BORDER, 1));
            glassesToggle.setVisibility(View.GONE);
            glassesToggle.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleGlassesView(); }
            });
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gl.setMargins(0, 0, 0, dp(10));
            root.addView(glassesToggle, gl);
            // The game's 3D banner when it can be read, its icon until then
            FrameLayout stage = new FrameLayout(c);
            tile = new GameTile(c);
            stage.addView(tile, new FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER));
            banner = new BannerView(c, new float[] {0, 0, 0, 0});
            banner.setVisibility(View.GONE);
            stage.addView(banner, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));
            name = new TextView(c);
            name.setTextSize(24);
            name.setTextColor(TEXT);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(8), 0, 0);
            root.addView(name, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            publisher = new TextView(c);
            publisher.setTextSize(15);
            publisher.setTextColor(SUBTEXT);
            root.addView(publisher, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mode = new TextView(c);
            mode.setTextSize(14);
            mode.setTypeface(Typeface.DEFAULT_BOLD);
            mode.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ml.setMargins(0, dp(16), 0, 0);
            root.addView(mode, ml);
            TextView hint = new TextView(c);
            hint.setText("Tap here or press A to start");
            hint.setTextSize(13);
            hint.setTextColor(SUBTEXT);
            hint.setPadding(0, dp(10), 0, 0);
            root.addView(hint, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (games != null && selectedPos >= 0 && selectedPos < games.size()) {
                        launchGame(games.get(selectedPos));
                    }
                }
            });
            setContentView(root);
            // Never take the controller away from the home page.
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }

        void bind(GameLibrary.Game g, Bitmap icon, int[] col, String modeText) {
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {Palette.mix(col[0], BG, 0.55), BG, BG});
            root.setBackground(bg);
            tile.setGame(icon, g.name);
            tile.invalidate();
            if (!g.uri.equals(uri)) {
                uri = g.uri;
                banner.setVisibility(View.GONE);
                tile.setVisibility(View.VISIBLE);
            }
            name.setText(g.name);
            boolean pub = g.publisher != null && !g.publisher.isEmpty();
            publisher.setText(pub ? g.publisher : "");
            publisher.setVisibility(pub ? View.VISIBLE : View.GONE);
            mode.setText(modeText);
            mode.setTextColor(Palette.textOn(col[0]));
            GradientDrawable chip = new GradientDrawable();
            chip.setColor(col[0]);
            chip.setCornerRadius(dp(14));
            mode.setBackground(chip);
        }

        void showIcon() {
            banner.setVisibility(View.GONE);
            tile.setVisibility(View.VISIBLE);
        }

        /** The glasses' banner / game list button (null hides it). */
        void setGlassesLabel(String label) {
            glassesToggle.setVisibility(label == null ? View.GONE : View.VISIBLE);
            if (label != null) glassesToggle.setText(label);
        }

        void showModel(String forUri, BannerModel m) {
            if (!forUri.equals(uri)) return;
            if (m == null) {
                showIcon();
                return;
            }
            if (m != shownModel) {
                shownModel = m;
                banner.setModel(m);
            }
            tile.setVisibility(View.GONE);
            banner.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Copies the game's banner (just the HOME Menu model and jingle, as stored in the game) to
     * <Azahar folder>/banners, then offers to share it.
     */
    private void saveBannerFile(final GameLibrary.Game g, final TextView info) {
        if (!hasFolderAccess()) {
            info.setText("Choose your Azahar folder first (Settings > Games and folders).");
            return;
        }
        final Uri tree = treeUri();
        final ContentResolver cr = getContentResolver();
        info.setText("Saving…");
        new Thread(new Runnable() {
            @Override public void run() {
                String msg;
                Uri saved = null;
                try {
                    byte[] banner = BannerCache.readRaw(getApplicationContext(), g);
                    String rootId = android.provider.DocumentsContract.getTreeDocumentId(tree);
                    SafFiles.Doc dir = SafFiles.child(cr, tree, rootId, "banners");
                    Uri dirUri = dir != null
                            ? android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, dir.id)
                            : android.provider.DocumentsContract.createDocument(cr,
                                    android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
                                    android.provider.DocumentsContract.Document.MIME_TYPE_DIR, "banners");
                    if (dirUri == null) throw new java.io.IOException("couldn't make the banners folder");
                    String name = g.name.replaceAll("[^A-Za-z0-9 ._-]", "").trim();
                    if (name.isEmpty()) name = "banner";
                    saved = android.provider.DocumentsContract.createDocument(cr, dirUri,
                            "application/octet-stream", name + ".bnr");
                    if (saved == null) throw new java.io.IOException("couldn't create the file");
                    try (java.io.OutputStream out = cr.openOutputStream(saved, "w")) {
                        out.write(banner);
                    }
                    // A text copy too: chat apps that refuse unknown files take a .txt
                    Uri text = android.provider.DocumentsContract.createDocument(cr, dirUri,
                            "text/plain", name + " banner.txt");
                    if (text != null) {
                        try (java.io.OutputStream out = cr.openOutputStream(text, "w")) {
                            String header = "Azahar 3D Toggle banner file (base64 of the game's ExeFS banner)\n"
                                    + "Game: " + g.name + "\nBytes: " + banner.length + "\n\n";
                            out.write(header.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            out.write(android.util.Base64.encode(banner, android.util.Base64.DEFAULT));
                        }
                        saved = text;
                    }
                    msg = "Saved " + name + ".bnr and \"" + name + " banner.txt\" to "
                            + prettyFolder(tree) + "/banners. Sharing the .txt (it attaches anywhere).";
                } catch (Exception e) {
                    msg = "Couldn't save the banner: " + e.getMessage();
                }
                final String m = msg;
                final Uri file = saved;
                ui.post(new Runnable() {
                    @Override public void run() {
                        info.setText(m);
                        if (file == null) return;
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType("text/plain");
                        send.putExtra(Intent.EXTRA_STREAM, file);
                        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        try {
                            startActivity(Intent.createChooser(send, "Send the banner file"));
                        } catch (Exception ignored) {
                        }
                    }
                });
            }
        }, "save-banner").start();
    }

    /** Game menu > View 3D banner: shows it on this screen, with what was found (or why not). */
    private void showBanner(final GameLibrary.Game g) {
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(BG);
        box.setPadding(dp(20), dp(16), dp(20), dp(16));
        TextView title = text(g.name, 20, TEXT, true);
        box.addView(title, matchWrap());
        FrameLayout stage = new FrameLayout(this);
        final TextView waiting = text("Reading the banner from the game file…", 15, SUBTEXT, false);
        waiting.setGravity(Gravity.CENTER);
        stage.addView(waiting, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final BannerView view = new BannerView(this, rgbaOf(BG, 1f));
        view.setVisibility(View.GONE);
        stage.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        final TextView info = text("", 13, SUBTEXT, false);
        info.setPadding(0, dp(8), 0, dp(8));
        box.addView(info, matchWrap());
        TextView save = smallButton("Save banner file (to send if it looks wrong)");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveBannerFile(g, info); }
        });
        box.addView(save, matchWrap());
        TextView close = smallButton("Close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        LinearLayout.LayoutParams clp = matchWrap();
        clp.setMargins(0, dp(6), 0, 0);
        box.addView(close, clp);
        d.setContentView(box);
        d.show();
        close.requestFocus();
        BannerCache.load(this, g, new BannerCache.Callback() {
            @Override public void loaded(GameLibrary.Game game, BannerModel model, String problem) {
                if (!d.isShowing()) return;
                if (model == null) {
                    waiting.setText("No 3D banner for this game.\n" + problem);
                    info.setText("The glasses and the lower screen show its icon instead.");
                    return;
                }
                waiting.setVisibility(View.GONE);
                view.setVisibility(View.VISIBLE);
                view.setModel(model);
                info.setText("3D banner: " + BannerCache.describe(model)
                        + (model.notes.isEmpty() ? "" : "\nNotes: " + TextUtils.join("; ", model.notes)));
                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (d.isShowing() && view.glError != null) {
                            info.append("\nDrawing problem: " + view.glError);
                        }
                    }
                }, 1500);
            }
        });
    }

    // ---- performance ---------------------------------------------------------------------

    private void applyPreset(int p) {
        prefs.edit()
                .putInt(KEY_PERF_PRESET, p)
                .putInt(KEY_RES_3D, PRESET_RES[p][0])
                .putInt(KEY_RES_2D, PRESET_RES[p][1])
                .apply();
        blip(UiSounds.MOVE);
        if (hasFolderAccess()) {
            try {
                ContentResolver cr = getContentResolver();
                Uri ini = SafFiles.findConfigIni(cr, treeUri());
                if (ini != null) {
                    String before = SafFiles.read(cr, ini);
                    AzaharConfig cfg = new AzaharConfig(before);
                    AzaharConfig.Mode m = cfg.mode();
                    if (m == AzaharConfig.Mode.MODE_3D) cfg.setResolution(PRESET_RES[p][0]);
                    if (m == AzaharConfig.Mode.MODE_2D) cfg.setResolution(PRESET_RES[p][1]);
                    // Compile shaders in the background (less stutter) except on Quality.
                    cfg.set(AzaharConfig.RENDERER, "async_shader_compilation", p == 2 ? "false" : "true");
                    String after = cfg.toText();
                    if (!after.equals(before)) {
                        backup(before);
                        SafFiles.write(cr, ini, after);
                    }
                }
            } catch (Exception e) {
                status("Couldn't save it to Azahar: " + e.getMessage(), BAD);
            }
        }
        status(PRESET_NAMES[p] + " preset. Used from the next game you start.", GOOD);
        refreshButtons();
    }

    private void setFpsCounter(boolean on) {
        if (!hasFolderAccess()) {
            status("First choose your Azahar folder (Games and folders).", WARN);
            return;
        }
        try {
            ContentResolver cr = getContentResolver();
            Uri ini = SafFiles.findConfigIni(cr, treeUri());
            if (ini == null) return;
            String before = SafFiles.read(cr, ini);
            AzaharConfig cfg = new AzaharConfig(before);
            cfg.set(AzaharConfig.LAYOUT, "performance_overlay_enable", on ? "true" : "false");
            if (on) cfg.set(AzaharConfig.LAYOUT, "performance_overlay_show_fps", "true");
            backup(before);
            SafFiles.write(cr, ini, cfg.toText());
            status("FPS counter " + (on ? "on" : "off") + ". Shows from the next game you start.", GOOD);
        } catch (Exception e) {
            status("Couldn't save it to Azahar: " + e.getMessage(), BAD);
        }
        blip(UiSounds.MOVE);
        refreshButtons();
    }

    // ---- sorting and "now playing" ---------------------------------------------------------

    private void chooseSort() {
        blip(UiSounds.OPEN);
        String[] items = {"Recently played", "A–Z"};
        new AlertDialog.Builder(this)
                .setTitle("Sort games")
                .setSingleChoiceItems(items, prefs.getInt(KEY_SORT, 0), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        prefs.edit().putInt(KEY_SORT, which).apply();
                        blip(UiSounds.MOVE);
                        buildUi();
                    }
                })
                .show();
    }

    private void sortGames() {
        if (games == null) return;
        final boolean recent = prefs.getInt(KEY_SORT, 0) == 0;
        final Map<String, Long> played = new HashMap<>();
        if (recent) {
            for (GameLibrary.Game g : games) played.put(g.uri, GameProfiles.lastPlayed(this, g));
        }
        java.util.Collections.sort(games, new java.util.Comparator<GameLibrary.Game>() {
            @Override public int compare(GameLibrary.Game a, GameLibrary.Game b) {
                if (recent) {
                    int c = Long.compare(played.get(b.uri), played.get(a.uri));
                    if (c != 0) return c;
                }
                return a.name.compareToIgnoreCase(b.name);
            }
        });
    }

    /** The glasses game started from here that may still be running (no file reads). */
    private GameLibrary.Game nowPlayingFromPrefs() {
        if (!prefs.getBoolean(KEY_GAME_ON_LOWER, false) || games == null) return null;
        String uri = prefs.getString(KEY_NOW_PLAYING, null);
        if (uri == null) return null;
        for (GameLibrary.Game g : games) {
            if (g.uri.equals(uri)) return g;
        }
        return null;
    }

    private GameLibrary.Game nowPlayingGame() {
        GameLibrary.Game g = nowPlayingFromPrefs();
        if (g == null || currentMode() != AzaharConfig.Mode.MODE_3D) return null;
        return g;
    }

    private void leaveNowPlaying() {
        prefs.edit().remove(KEY_NOW_PLAYING).apply();
        blip(UiSounds.BACK);
        buildUi();
        refresh();
    }

    /** While a glasses game runs: just that game, big, and the depth slider. No distractions. */
    private void buildNowPlaying(LinearLayout root, final GameLibrary.Game g) {
        int[] col = gameColors(g);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);

        GameTile tile = new GameTile(this);
        tile.setGame(icon(g), g.name);
        box.addView(tile, new LinearLayout.LayoutParams(dp(170), dp(170)));
        TextView label = text("NOW PLAYING", 13, col[0], true);
        label.setLetterSpacing(0.15f);
        label.setPadding(0, dp(6), 0, dp(2));
        box.addView(label, wrap());
        TextView name = text(g.name, 26, TEXT, true);
        name.setGravity(Gravity.CENTER);
        box.addView(name, wrap());
        if (g.publisher != null && !g.publisher.isEmpty()) box.addView(text(g.publisher, 14, SUBTEXT, false), wrap());
        int key = prefs.getInt(KEY_REFRESH_KEY, -1);
        GameProfiles.Profile prof = GameProfiles.get(this, g);
        TextView hint = text((prof.depth != null ? "This game has its own depth. " : "")
                + "Move the slider, then press " + (key > 0 ? keyName(key) : "your refresh button")
                + " in the game to apply it.", 13, SUBTEXT, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(20), dp(10), dp(20), dp(4));
        box.addView(hint, wrap());
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(depthRow(), matchWrap());

        LinearLayout buttons = new LinearLayout(this);
        TextView backToGames = smallButton("‹ Back to games");
        backToGames.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { leaveNowPlaying(); }
        });
        TextView close = smallButton("Close game");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Close " + g.name + "?")
                        .setMessage("This closes Azahar. Save your game first.")
                        .setPositiveButton("Close it", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                closeAzahar();
                                prefs.edit().putBoolean(KEY_GAME_ON_LOWER, false).apply();
                                leaveNowPlaying();
                                status(g.name + " closed.", SUBTEXT);
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        addPair(buttons, backToGames, close, true);
        LinearLayout.LayoutParams bp = matchWrap();
        bp.setMargins(0, dp(6), 0, 0);
        root.addView(buttons, bp);
        if (!AzaharWatch.hasAccess(this)) {
            TextView allow = smallButton("Closed Azahar yourself? Tap \"Back to games\". To have the app notice on "
                    + "its own, turn on Usage access for it (opens Android settings)");
            allow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUsageAccess(); }
            });
            LinearLayout.LayoutParams ap = matchWrap();
            ap.setMargins(0, dp(8), 0, 0);
            root.addView(allow, ap);
        }
        ui.removeCallbacks(watchGame);
        ui.postDelayed(watchGame, 3000);
    }

    private void openUsageAccess() {
        try {
            startActivity(AzaharWatch.settingsIntent(this));
            status("Find Azahar 3D Toggle in the list and turn it on, then come back.", SUBTEXT);
        } catch (Exception e) {
            status("Couldn't open Usage access. It's in Android Settings > Apps > Special app access.", WARN);
        }
    }

    // ---- per-game menu (hold a game, or Y) ---------------------------------------------------

    private final Map<String, int[]> colorCache = new HashMap<>();

    /** The icon's two most prominent colours (the app's colours when there's no icon). */
    private int[] gameColors(GameLibrary.Game g) {
        int[] c = colorCache.get(g.uri);
        if (c != null) return c;
        Bitmap b = icon(g);
        if (b != null) {
            int[] px = new int[b.getWidth() * b.getHeight()];
            b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
            c = Palette.dominant(px);
        }
        if (c == null) c = new int[] {ACCENT_3D, ACCENT_2D};
        colorCache.put(g.uri, c);
        return c;
    }

    private TextView chip(String label, boolean selected, int color, View.OnClickListener click) {
        TextView t = text(label, 14, selected ? Palette.textOn(color) : TEXT, selected);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setPadding(dp(10), dp(9), dp(10), dp(9));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused},
                shape(selected ? color : CARD_PRESSED, 0xFFFFFFFF, 3));
        s.addState(new int[] {}, shape(selected ? color : CARD, selected ? color : BORDER, selected ? 2 : 1));
        t.setBackground(s);
        t.setOnClickListener(click);
        return t;
    }

    private LinearLayout chipRow(TextView... chips) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (TextView c : chips) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(c, lp);
        }
        return row;
    }

    private void openGameMenu(final GameLibrary.Game g) {
        stopSound();
        blip(UiSounds.OPEN);
        final int[] col = gameColors(g);
        final android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(16), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(2), col[0]);
        box.setBackground(bg);

        final Runnable[] render = new Runnable[1];
        render[0] = new Runnable() {
            @Override public void run() {
                box.removeAllViews();
                final GameProfiles.Profile p = GameProfiles.get(MainActivity.this, g);
                final int c1 = col[0];
                final int c2 = col[1];

                // Header in the icon's colours
                LinearLayout head = new LinearLayout(MainActivity.this);
                head.setOrientation(LinearLayout.HORIZONTAL);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.setPadding(dp(8), dp(8), dp(14), dp(8));
                GradientDrawable hg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {c1, c2});
                hg.setCornerRadius(dp(14));
                head.setBackground(hg);
                GameTile tile = new GameTile(MainActivity.this);
                tile.setGame(icon(g), g.name);
                head.addView(tile, new LinearLayout.LayoutParams(dp(78), dp(78)));
                LinearLayout names = new LinearLayout(MainActivity.this);
                names.setOrientation(LinearLayout.VERTICAL);
                names.setPadding(dp(8), 0, 0, 0);
                TextView t = text(g.name, 18, Palette.textOn(c1), true);
                names.addView(t, wrap());
                if (g.publisher != null && !g.publisher.isEmpty()) {
                    TextView pub = text(g.publisher, 13, Palette.textOn(c1), false);
                    pub.setAlpha(0.8f);
                    names.addView(pub, wrap());
                }
                head.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                box.addView(head, matchWrap());

                // Depth
                TextView ds = section("3D depth");
                ds.setTextColor(c1);
                box.addView(ds, matchWrap());
                final int def = prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH);
                box.addView(chipRow(
                        chip("Default (" + def + "%)", p.depth == null, c1, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                p.depth = null;
                                GameProfiles.put(MainActivity.this, g, p);
                                blip(UiSounds.MOVE);
                                render[0].run();
                            }
                        }),
                        chip(p.depth == null ? "Custom" : "Custom (" + p.depth + "%)", p.depth != null, c1,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        if (p.depth == null) p.depth = def;
                                        GameProfiles.put(MainActivity.this, g, p);
                                        blip(UiSounds.MOVE);
                                        render[0].run();
                                    }
                                })), matchWrap());
                if (p.depth != null) {
                    LinearLayout sr = new LinearLayout(MainActivity.this);
                    sr.setGravity(Gravity.CENTER_VERTICAL);
                    final SeekBar sb = new SeekBar(MainActivity.this);
                    sb.setMax(AzaharConfig.DEPTH_MAX);
                    sb.setKeyProgressIncrement(5);
                    sb.setProgress(p.depth);
                    sb.setProgressTintList(ColorStateList.valueOf(c1));
                    sb.setThumbTintList(ColorStateList.valueOf(c1));
                    sb.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
                    sb.setPadding(dp(14), dp(10), dp(14), dp(10));
                    sb.setBackground(focusOnlyBackground());
                    final TextView val = text(p.depth + "%", 16, TEXT, true);
                    val.setMinWidth(dp(60));
                    val.setGravity(Gravity.CENTER);
                    sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onProgressChanged(SeekBar s, int v, boolean u) {
                            val.setText(v + "%");
                            if (showcase != null && games != null && selectedPos >= 0 && selectedPos < games.size()
                                    && games.get(selectedPos).uri.equals(g.uri)) {
                                showcase.setDepth(v / 100f);
                            }
                        }
                        @Override public void onStartTrackingTouch(SeekBar s) {}
                        @Override public void onStopTrackingTouch(SeekBar s) {
                            p.depth = s.getProgress();
                            GameProfiles.put(MainActivity.this, g, p);
                            if (g.uri.equals(prefs.getString(KEY_NOW_PLAYING, null))) saveDepth(p.depth);
                        }
                    });
                    sr.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    sr.addView(val, wrap());
                    box.addView(sr, matchWrap());
                }

                // Layout
                TextView ls = section("Screen layout");
                ls.setTextColor(c1);
                box.addView(ls, matchWrap());
                boolean defBoth = prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL) == AzaharConfig.GLASSES_BOTH;
                box.addView(chipRow(
                        chip("Default (" + (defBoth ? "Both" : "Full") + ")", p.layout == null, c2, layoutClick(g, p, null, render)),
                        chip("Full Screen", p.layout != null && p.layout == AzaharConfig.GLASSES_FULL, c2,
                                layoutClick(g, p, AzaharConfig.GLASSES_FULL, render)),
                        chip("Both Screens", p.layout != null && p.layout == AzaharConfig.GLASSES_BOTH, c2,
                                layoutClick(g, p, AzaharConfig.GLASSES_BOTH, render))), matchWrap());

                // Sound
                TextView ss = section("Sound when the cursor is on it");
                ss.setTextColor(c1);
                box.addView(ss, matchWrap());
                boolean custom = p.sound != null && !GameProfiles.SOUND_NONE.equals(p.sound);
                box.addView(chipRow(
                        chip(g.soundPath != null ? "Game's jingle" : "Game's jingle (none found)", p.sound == null, c2,
                                new View.OnClickListener() {
                                    @Override public void onClick(View v) {
                                        p.sound = null;
                                        GameProfiles.put(MainActivity.this, g, p);
                                        blip(UiSounds.MOVE);
                                        render[0].run();
                                    }
                                }),
                        chip(custom ? "Sound file ✓" : "Sound file…", custom, c2, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                pendingSoundGame = g;
                                dialog.dismiss();
                                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                                i.addCategory(Intent.CATEGORY_OPENABLE);
                                i.setType("audio/*");
                                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                                try {
                                    startActivityForResult(i, REQ_PICK_GAME_SOUND);
                                } catch (Exception e) {
                                    status("No file picker found: " + e.getMessage(), BAD);
                                }
                            }
                        }),
                        chip("No sound", GameProfiles.SOUND_NONE.equals(p.sound), c2, new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                p.sound = GameProfiles.SOUND_NONE;
                                GameProfiles.put(MainActivity.this, g, p);
                                stopSound();
                                blip(UiSounds.MOVE);
                                render[0].run();
                            }
                        })), matchWrap());
                if (custom) {
                    TextView file = text("    " + soundName(Uri.parse(p.sound)), 13, SUBTEXT, false);
                    box.addView(file, matchWrap());
                }

                // Footer
                LinearLayout foot = new LinearLayout(MainActivity.this);
                TextView play = smallButton("▶  Play sound");
                play.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { playSoundFor(g); }
                });
                TextView reset = smallButton("Reset to defaults");
                reset.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        GameProfiles.put(MainActivity.this, g, new GameProfiles.Profile());
                        blip(UiSounds.BACK);
                        render[0].run();
                    }
                });
                TextView done = smallButton("Done");
                done.setTextColor(Palette.textOn(c1));
                done.setTypeface(Typeface.DEFAULT_BOLD);
                done.setBackground(cardBackgroundFilled(c1));
                done.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { dialog.dismiss(); }
                });
                done.setFocusedByDefault(true);
                for (TextView b : new TextView[] {play, reset, done}) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.setMargins(dp(3), dp(12), dp(3), 0);
                    foot.addView(b, lp);
                }
                box.addView(foot, matchWrap());

                TextView see = smallButton("View 3D banner (the model a 3DS shows for it)");
                see.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { showBanner(g); }
                });
                LinearLayout.LayoutParams sl = matchWrap();
                sl.setMargins(dp(3), dp(8), dp(3), 0);
                box.addView(see, sl);

                final int slot = AppSlots.slotFor(MainActivity.this, g);
                TextView app = smallButton(slot > 0
                        ? "Android app entry: \"3D Game " + slot + "\" (tap to remove it)"
                        : "Make an Android app entry for it (to add in iiSU): opens straight into glasses mode");
                app.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (slot > 0) {
                            AppSlots.release(MainActivity.this, slot);
                            status("Removed \"3D Game " + slot + "\" from your apps.", SUBTEXT);
                        } else {
                            int s = AppSlots.assign(MainActivity.this, g);
                            if (s == 0) {
                                status("All " + AppSlots.COUNT + " app entries are in use. Remove one from another game's menu first.", WARN);
                            } else {
                                status("Added \"3D Game " + s + "\" to your Android apps for " + g.name
                                        + ". In iiSU, add that app, then rename it and give it art there.", GOOD);
                            }
                        }
                        render[0].run();
                    }
                });
                LinearLayout.LayoutParams apl = matchWrap();
                apl.setMargins(dp(3), dp(8), dp(3), 0);
                box.addView(app, apl);

                TextView pin = smallButton("Add to home screen: opens straight into glasses mode");
                pin.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { pinToHome(g); }
                });
                LinearLayout.LayoutParams pl = matchWrap();
                pl.setMargins(dp(3), dp(8), dp(3), 0);
                box.addView(pin, pl);
            }
        };
        render[0].run();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dialog.setContentView(scroll);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                stopSound();
                if (pendingSoundGame == null) blip(UiSounds.BACK);
            }
        });
        dialog.show();
        android.view.Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            int width = Math.min(dp(600), (int) (getResources().getDisplayMetrics().widthPixels * 0.92f));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private View.OnClickListener layoutClick(final GameLibrary.Game g, final GameProfiles.Profile p,
                                             final Integer layout, final Runnable[] render) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                p.layout = layout;
                GameProfiles.put(MainActivity.this, g, p);
                blip(UiSounds.MOVE);
                render[0].run();
            }
        };
    }

    /** A sound file's display name. */
    private String soundName(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[] {android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null ? "sound file" : last;
    }

    // ---- Getting started ----------------------------------------------------------------------

    private void startSetup() {
        showingSettings = false;
        showingSetup = true;
        setupStep = 0;
        buildUi();
    }

    private void leaveSetup() {
        showingSetup = false;
        showingSettings = false;
        buildUi();
        refresh();
    }

    private void finishSetup() {
        prefs.edit().putBoolean(KEY_SETUP_DONE, true).apply();
        leaveSetup();
        status("All set. Pick a game to play.", GOOD);
        if (System.currentTimeMillis() - lastScan > RESCAN_INTERVAL_MS) rescan();
    }

    private View buildSetup() {
        int gap = dp(6);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(14), dp(24), dp(14));

        // Header: title and progress dots
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(text("Getting started", 22, TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout dots = new LinearLayout(this);
        for (int i = 0; i <= SETUP_LAST; i++) {
            View d = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(i == setupStep ? ACCENT_3D : i < setupStep ? 0xFF4F6B80 : BORDER);
            d.setBackground(g);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(9), dp(9));
            dl.setMargins(dp(3), 0, dp(3), 0);
            dots.addView(d, dl);
        }
        head.addView(dots, wrap());
        root.addView(head, matchWrap());

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(12), 0, dp(12));
        boolean ready = setupBody(body);
        root.addView(body, matchWrap());

        // Footer: Back / Next
        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = smallButton(setupStep == 0 ? "Skip setup" : "‹ Back");
        back.setMinWidth(dp(120));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (setupStep == 0) {
                    prefs.edit().putBoolean(KEY_SETUP_DONE, true).apply();
                    leaveSetup();
                    status("Setup skipped. You can run it any time from Settings.", SUBTEXT);
                } else {
                    setupStep--;
                    buildUi();
                }
            }
        });
        foot.addView(back, wrap());
        View spacer = new View(this);
        foot.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        String nextLabel = setupStep == 0 ? "Let's go  ›"
                : setupStep == SETUP_LAST ? "Finish"
                : ready ? "Next  ›" : "Skip this step  ›";
        TextView next = smallButton(nextLabel);
        next.setMinWidth(dp(150));
        next.setTypeface(Typeface.DEFAULT_BOLD);
        if (ready || setupStep == 0 || setupStep == SETUP_LAST) {
            next.setTextColor(BG);
            next.setBackground(cardBackgroundFilled(ACCENT_3D));
        }
        next.setFocusedByDefault(true);
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (setupStep == SETUP_LAST) {
                    finishSetup();
                } else {
                    setupStep++;
                    buildUi();
                }
            }
        });
        foot.addView(next, wrap());
        root.addView(foot, matchWrap());

        TextView status = text("", 13, SUBTEXT, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(10), dp(8), 0);
        statusLines.add(status);
        root.addView(status, matchWrap());

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private TextView setupTitle(String t) {
        TextView v = text(t, 20, TEXT, true);
        v.setPadding(0, 0, 0, dp(6));
        return v;
    }

    private TextView setupText(String t) {
        TextView v = text(t, 15, SUBTEXT, false);
        v.setPadding(0, dp(2), 0, dp(8));
        v.setLineSpacing(0, 1.15f);
        return v;
    }

    private TextView setupCheck(boolean ok, String t) {
        TextView v = text((ok ? "✓  " : "•  ") + t, 15, ok ? GOOD : WARN, true);
        v.setPadding(0, dp(4), 0, dp(8));
        return v;
    }

    private void addSetupButton(LinearLayout body, TextView b) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, dp(4), 0, dp(4));
        body.addView(b, lp);
    }

    /** Fills in the current step. Returns true when the step has what it needs. */
    private boolean setupBody(LinearLayout body) {
        boolean wide = getResources().getConfiguration().screenWidthDp
                >= getResources().getConfiguration().screenHeightDp * 1.25f;
        switch (setupStep) {
            case 0: {
                body.addView(setupTitle("Welcome!"));
                body.addView(setupText("This app starts your 3DS games either normally on the Thor, or with "
                        + "the top screen in your XR glasses (in 3D) and the touch screen on the Thor's lower "
                        + "screen.\n\nIt'll ask for:\n"
                        + "  1. Azahar's folder\n  2. Your games folder\n  3. The Thor's screens\n"
                        + "  4. How the glasses show the game\n  5. 3D depth and sharpness\n"
                        + "  6. A button to apply depth changes mid-game\n  7. Game sounds\n"
                        + "  8. Which mode to start in\n\n"
                        + "Takes about a minute. Everything can be changed later in Settings (the cog)."));
                return true;
            }
            case 1: {
                body.addView(setupTitle("1. Azahar's folder"));
                boolean ok = hasFolderAccess();
                body.addView(setupCheck(ok, ok ? "Using " + prettyFolder(treeUri()) : "Not chosen yet"));
                body.addView(setupText("This is the folder Azahar keeps its settings and saves in (it has a "
                        + "\"config\" folder inside). It's the one shown in Azahar > Options > Select User "
                        + "Folder. The app needs it to switch Azahar between 2D and the glasses."));
                TextView pick = smallButton(ok ? "Choose a different folder" : "Choose Azahar's folder");
                pick.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { pickFolder(); }
                });
                addSetupButton(body, pick);
                if (!ok) {
                    body.addView(setupText("Without it the app can't change Azahar's settings, so most "
                            + "things won't work."));
                }
                return ok;
            }
            case 2: {
                body.addView(setupTitle("2. Your games"));
                List<Uri> folders = gameFolders();
                int n = games == null ? 0 : games.size();
                if (folders.isEmpty()) {
                    body.addView(setupCheck(false, "No games folder yet"));
                } else if (scanning) {
                    body.addView(setupCheck(true, folders.size() + (folders.size() == 1 ? " folder" : " folders")
                            + " added. Looking for games…"));
                } else {
                    body.addView(setupCheck(n > 0, n + (n == 1 ? " game" : " games") + " found in "
                            + folders.size() + (folders.size() == 1 ? " folder" : " folders")));
                }
                for (Uri f : folders) body.addView(setupText("    " + prettyFolder(f)));
                body.addView(setupText("Pick the folder with your .3ds / .cci / .cxi / .3dsx files. "
                        + "Subfolders are included, and you can add more than one."));
                TextView add = smallButton(folders.isEmpty() ? "Choose games folder" : "Add another folder");
                add.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { pickGamesFolder(); }
                });
                addSetupButton(body, add);
                return !folders.isEmpty();
            }
            case 3: {
                body.addView(setupTitle("3. The Thor's screens"));
                ScreenState st = screenState();
                String saved = prefs.getString(KEY_LOWER_NAME, null);
                boolean lowerOk = st.lower != null;
                body.addView(setupCheck(lowerOk, lowerOk
                        ? "Lower screen: " + st.lower.getName() + (saved == null ? " (found automatically)" : "")
                        : "The lower screen isn't showing up right now"));
                body.addView(setupCheck(st.glasses != null, st.glasses == null
                        ? "Glasses not plugged in (that's fine for now)"
                        : "Glasses plugged in" + (st.glasses3d ? ", in 3D mode" : ", in 2D mode")));
                TextView pick = smallButton("Pick the lower screen myself");
                pick.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseLowerScreen(null, true); }
                });
                addSetupButton(body, pick);
                body.addView(setupText("For glasses play, two Thor settings matter:\n"
                        + "  •  Thor Settings > Video Output > \"Turn off handheld console's screen\" must be "
                        + "OFF, or the lower screen goes dark when the glasses are plugged in.\n"
                        + "  •  AYN menu > Focus Mode decides which screen gets the controller. Auto works: "
                        + "the app hands the controls back to the game after you use it."));
                return lowerOk;
            }
            case 4: {
                body.addView(setupTitle("4. How the glasses show the game"));
                boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
                boolean both = prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL) == AzaharConfig.GLASSES_BOTH;
                body.addView(section("Picture"));
                LinearLayout pic = new LinearLayout(this);
                View on = optionCard(Preview.STEREO, "3D", "Glasses in 3D mode (double-press R1)");
                View off = optionCard(Preview.FLAT, "Flat", "No 3D effect, glasses in normal mode");
                on.setBackground(cardBackground(stereo ? ACCENT_3D : BORDER, stereo ? 3 : 2));
                off.setBackground(cardBackground(!stereo ? ACCENT_3D : BORDER, !stereo ? 3 : 2));
                on.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { setGlassesChoice(KEY_STEREO, 1); buildUi(); }
                });
                off.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { setGlassesChoice(KEY_STEREO, 0); buildUi(); }
                });
                addPair(pic, on, off, wide);
                body.addView(pic, matchWrap());
                body.addView(section("Layout (glasses, and the Thor's top screen in 2D)"));
                LinearLayout lay = new LinearLayout(this);
                View full = optionCard(Preview.FULL, "Full Screen", "Only the top screen");
                View two = optionCard(Preview.BOTH, "Both Screens", "Big top screen, small bottom screen");
                full.setBackground(cardBackground(!both ? ACCENT_3D : BORDER, !both ? 3 : 2));
                two.setBackground(cardBackground(both ? ACCENT_3D : BORDER, both ? 3 : 2));
                full.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setGlassesChoice(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL);
                        buildUi();
                    }
                });
                two.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setGlassesChoice(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_BOTH);
                        buildUi();
                    }
                });
                addPair(lay, full, two, wide);
                body.addView(lay, matchWrap());
                return true;
            }
            case 5: {
                body.addView(setupTitle("5. 3D depth and sharpness"));
                body.addView(setupText("Depth is how strong the 3D effect is (100% is a 3DS with its slider "
                        + "all the way up; you can go higher). You can change it mid-game from the home page."));
                body.addView(depthRow(), matchWrap());
                setDepthUi(prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH), null);
                body.addView(setupText("Resolution: higher looks sharper but works the Thor harder. "
                        + "3x is a good start with the glasses, 4x on the Thor's own screens."));
                LinearLayout res = new LinearLayout(this);
                TextView r3 = smallButton("Glasses: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D)));
                r3.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseResolution(true); }
                });
                TextView r2 = smallButton("Thor 2D: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D)));
                r2.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { chooseResolution(false); }
                });
                addPair(res, r3, r2, true);
                body.addView(res, matchWrap());
                return true;
            }
            case 6: {
                body.addView(setupTitle("6. Refresh button"));
                int key = prefs.getInt(KEY_REFRESH_KEY, -1);
                body.addView(setupCheck(key > 0, key > 0 ? "Refresh button: " + keyName(key) : "No refresh button yet"));
                body.addView(setupText("Azahar only picks up a new depth when it refreshes its settings. Pick a "
                        + "Thor button your games don't use (L3 or R3 work well): in glasses mode, pressing it "
                        + "applies the depth slider instantly. In 2D it goes back to doing nothing special."));
                TextView choose = smallButton(key > 0 ? "Choose a different button" : "Choose a button");
                choose.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { captureRefreshKey(); }
                });
                addSetupButton(body, choose);
                if (key > 0) {
                    TextView none = smallButton("Don't use a refresh button");
                    none.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { setRefreshKey(-1); }
                    });
                    addSetupButton(body, none);
                }
                final boolean give = prefs.getBoolean(KEY_RETURN_CONTROLS, true);
                TextView giveBack = smallButton("Give the controls back to the game after moving the slider: "
                        + (give ? "ON" : "OFF"));
                giveBack.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        prefs.edit().putBoolean(KEY_RETURN_CONTROLS, !give).apply();
                        buildUi();
                    }
                });
                addSetupButton(body, giveBack);
                return key > 0;
            }
            case 7: {
                body.addView(setupTitle("7. Game sounds"));
                final boolean on = prefs.getBoolean(KEY_SOUNDS, true);
                body.addView(setupText("Like the 3DS menu, resting the cursor on a game can play its jingle (read "
                        + "from the game file). You can also pick a sound file for any game: hold the game (or "
                        + "press Y) > Sound. A folder of sounds named after your games works too."));
                addSetupButton(body, toggleButton("Menu sounds (bubbly pops)", KEY_MENU_SOUNDS, true));
                TextView toggle = smallButton("Play a game's sound when the cursor rests on it: " + (on ? "ON" : "OFF"));
                toggle.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        prefs.edit().putBoolean(KEY_SOUNDS, !on).apply();
                        buildUi();
                    }
                });
                addSetupButton(body, toggle);
                String sf = prefs.getString(KEY_SOUNDS_FOLDER, null);
                TextView folder = smallButton(sf == null ? "Choose a sounds folder (optional)"
                        : "Sounds folder: " + prettyFolder(Uri.parse(sf)));
                folder.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { soundsFolderMenu(); }
                });
                addSetupButton(body, folder);
                return true;
            }
            case 8: {
                body.addView(setupTitle("8. Start in…"));
                AzaharConfig.Mode mode = currentMode();
                boolean is3d = mode == AzaharConfig.Mode.MODE_3D;
                boolean is2d = mode == AzaharConfig.Mode.MODE_2D;
                body.addView(setupText("The 2D | glasses toggle on the home page switches this any time. "
                        + "Switching closes Azahar if it's open."));
                LinearLayout row = new LinearLayout(this);
                View twoD = modeCard("2D", "Normal Thor play: top and touch screens on the Thor", ACCENT_2D, is2d);
                View glasses = modeCard("Glasses", "Top screen in the glasses, touch screen on the Thor", ACCENT_3D, is3d);
                twoD.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!hasFolderAccess()) { setupStep = 1; buildUi(); return; }
                        switchTo2D();
                        buildUi();
                    }
                });
                glasses.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!hasFolderAccess()) { setupStep = 1; buildUi(); return; }
                        switchTo3D();
                        buildUi();
                    }
                });
                addPair(row, twoD, glasses, wide);
                body.addView(row, matchWrap());
                return is2d || is3d;
            }
            default: {
                body.addView(setupTitle("You're all set"));
                int key = prefs.getInt(KEY_REFRESH_KEY, -1);
                StringBuilder sb = new StringBuilder();
                sb.append("Azahar folder: ").append(hasFolderAccess() ? prettyFolder(treeUri()) : "not chosen").append('\n');
                sb.append("Games: ").append(games == null ? 0 : games.size()).append('\n');
                sb.append("Glasses: ").append(prefs.getInt(KEY_STEREO, 1) == 1 ? "3D" : "Flat").append(", ")
                        .append(prefs.getInt(KEY_GLASSES_LAYOUT, 0) == AzaharConfig.GLASSES_BOTH ? "Both Screens" : "Full Screen")
                        .append(", depth ").append(prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH)).append("%\n");
                sb.append("Refresh button: ").append(key > 0 ? keyName(key) : "none").append('\n');
                AzaharConfig.Mode mode = currentMode();
                sb.append("Mode: ").append(mode == AzaharConfig.Mode.MODE_3D ? "Glasses"
                        : mode == AzaharConfig.Mode.MODE_2D ? "2D" : "not set");
                body.addView(setupText(sb.toString()));
                body.addView(setupText("Playing with the glasses:\n"
                        + "  1. Plug the glasses in and double-press R1 for 3D (the app waits for it).\n"
                        + "  2. Pick a game on the home page: it opens on the lower screen.\n"
                        + "  3. To change depth mid-game, move the slider, then press "
                        + (key > 0 ? keyName(key) : "your refresh button") + ".\n\n"
                        + "Press Start (or the cog) any time for Settings."));
                return true;
            }
        }
    }

    /** A big card for the start-mode step. */
    private View modeCard(String titleText, String desc, int accent, boolean selected) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setFocusable(true);
        card.setClickable(true);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        if (titleText.equals("Glasses")) {
            GlassesIcon icon = new GlassesIcon(this);
            icon.setColor(selected ? accent : TEXT);
            card.addView(icon, new LinearLayout.LayoutParams(dp(90), dp(46)));
        } else {
            card.addView(text("2D", 30, selected ? accent : TEXT, true), wrap());
        }
        TextView t = text(titleText + (selected ? "  (now)" : ""), 17, TEXT, true);
        t.setPadding(0, dp(6), 0, 0);
        card.addView(t, wrap());
        TextView d = text(desc, 12, SUBTEXT, false);
        d.setGravity(Gravity.CENTER);
        card.addView(d, wrap());
        card.setBackground(cardBackground(selected ? accent : BORDER, selected ? 3 : 2));
        return card;
    }

    private View depthRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(2), dp(6), dp(2));
        row.setBackground(shape(CARD, BORDER, 1));
        row.addView(text("3D depth", 15, TEXT, true), wrap());

        final SeekBar bar = new SeekBar(this);
        bar.setMax(AzaharConfig.DEPTH_MAX);
        bar.setKeyProgressIncrement(5);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT_3D));
        bar.setThumbTintList(ColorStateList.valueOf(ACCENT_3D));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        bar.setPadding(dp(18), dp(10), dp(18), dp(10));
        bar.setBackground(focusOnlyBackground());
        bar.setFocusable(true);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                if (ignoreSeek) return;
                setDepthUi(value, s);
                // The banner in the glasses follows the slider when the selected game uses the default
                if (fromUser && showcase != null && games != null && selectedPos >= 0 && selectedPos < games.size()
                        && GameProfiles.get(MainActivity.this, games.get(selectedPos)).depth == null) {
                    showcase.setDepth(value / 100f);
                }
                if (fromUser) {
                    pendingDepth = value;
                    ui.removeCallbacks(saveDepthSoon);
                    depthSavePending = true;
                    ui.postDelayed(saveDepthSoon, 600);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {
                ui.removeCallbacks(saveDepthSoon);
                depthSavePending = false;
                saveDepth(s.getProgress());
                giveControlsBackToGame();
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp.setMargins(dp(8), 0, dp(8), 0);
        row.addView(bar, sp);
        depthBars.add(bar);

        TextView value = smallButton("100%");
        value.setTextSize(16);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setMinWidth(dp(76));
        value.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { typeDepth(); }
        });
        row.addView(value, wrap());
        depthValues.add(value);
        return row;
    }

    private void addPair(LinearLayout row, View a, View b, boolean sideBySide) {
        row.setOrientation(sideBySide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        int gap = dp(6);
        for (View v : new View[] {a, b}) {
            LinearLayout.LayoutParams lp = sideBySide
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    : matchWrap();
            lp.setMargins(gap, gap / 2, gap, gap / 2);
            row.addView(v, lp);
        }
    }

    private TextView section(String label) {
        TextView t = text(label.toUpperCase(), 12, SUBTEXT, true);
        t.setLetterSpacing(0.1f);
        t.setPadding(dp(8), dp(14), dp(8), dp(4));
        return t;
    }

    /** A big choice card with a little drawing of what the glasses will show. */
    private View optionCard(int preview, String titleText, String desc) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setFocusable(true);
        card.setClickable(true);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        Preview p = new Preview(this, preview);
        card.addView(p, new LinearLayout.LayoutParams(dp(150), dp(84)));
        TextView t = text(titleText, 17, TEXT, true);
        t.setPadding(0, dp(6), 0, 0);
        card.addView(t, wrap());
        TextView d = text(desc, 12, SUBTEXT, false);
        d.setGravity(Gravity.CENTER);
        card.addView(d, wrap());
        card.setBackground(cardBackground(BORDER, 2));
        return card;
    }

    private TextView iconButton(String glyph) {
        TextView b = text(glyph, 22, TEXT, false);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinWidth(dp(52));
        b.setPadding(dp(10), dp(4), dp(10), dp(6));
        b.setBackground(cardBackground(BORDER, 1));
        return b;
    }

    private TextView smallButton(String label) {
        TextView b = text(label, 14, TEXT, false);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        b.setSingleLine(false);
        b.setPadding(dp(10), dp(9), dp(10), dp(9));
        b.setBackground(cardBackground(BORDER, 1));
        return b;
    }

    private Drawable cardBackground(int borderColor, int borderDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, shape(CARD_PRESSED, 0xFFFFFFFF, 3));
        s.addState(new int[] {android.R.attr.state_pressed}, shape(CARD_PRESSED, borderColor, borderDp));
        s.addState(new int[] {}, shape(CARD, borderColor, borderDp));
        return s;
    }

    private Drawable cardBackgroundFilled(int fill) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, shape(fill, 0xFFFFFFFF, 3));
        s.addState(new int[] {}, shape(fill, fill, 1));
        return s;
    }

    private Drawable focusOnlyBackground() {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[] {android.R.attr.state_focused}, shape(CARD_PRESSED, 0xFFFFFFFF, 3));
        s.addState(new int[] {}, shape(0x00000000, 0x00000000, 0));
        return s;
    }

    private GradientDrawable shape(int fill, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(14));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    private TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void status(CharSequence msg, int color) {
        lastStatus = msg;
        lastStatusColor = color;
        for (TextView t : statusLines) {
            t.setText(msg);
            t.setTextColor(color);
        }
    }

    // ---- UI: state --------------------------------------------------------------------------

    private void refresh() {
        AzaharConfig cfg = readConfig();
        AzaharConfig.Mode mode = cfg == null ? null : cfg.mode();
        cachedMode = mode;

        // Depth: the playing game's own depth if it has one, otherwise the default. If Azahar's
        // value differs from what this app last wrote, it was changed inside Azahar: adopt it.
        GameLibrary.Game np = nowPlayingFromPrefs();
        GameProfiles.Profile npProf = np == null ? null : GameProfiles.get(this, np);
        boolean perGame = npProf != null && npProf.depth != null;
        int depth = perGame ? npProf.depth : prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH);
        if (cfg != null && cfg.get(AzaharConfig.RENDERER, AzaharConfig.DEPTH) != null
                && !cfg.get(AzaharConfig.RENDERER, AzaharConfig.DEPTH).trim().isEmpty()) {
            int inAzahar = cfg.depth();
            if (inAzahar != prefs.getInt(KEY_LAST_DEPTH_WRITTEN, -1)) {
                depth = inAzahar;
                prefs.edit().putInt(KEY_LAST_DEPTH_WRITTEN, inAzahar).apply();
                if (perGame) {
                    npProf.depth = inAzahar;
                    GameProfiles.put(this, np, npProf);
                } else {
                    prefs.edit().putInt(KEY_DEPTH, inAzahar).apply();
                }
            }
        }
        if (!depthSavePending) setDepthUi(depth, null);

        if (seg2d != null) showModeToggle(mode);
        if (subtitle != null) {
            String where;
            if (!hasFolderAccess()) where = "Choose your Azahar folder in Settings (⚙)";
            else if (mode == null) where = "Couldn't read Azahar's settings file";
            else if (mode == AzaharConfig.Mode.MODE_3D) where = "Azahar is set for the glasses";
            else if (mode == AzaharConfig.Mode.MODE_2D) where = "Azahar is set to 2D";
            else where = "Azahar has a mix of settings";
            boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
            boolean both = prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL) == AzaharConfig.GLASSES_BOTH;
            subtitle.setText((stereo ? "3D" : "Flat") + " · " + (both ? "Both Screens" : "Full Screen")
                    + " · " + where);
        }
        refreshButtons();
    }

    private void setDepthUi(int depth, SeekBar except) {
        ignoreSeek = true;
        for (SeekBar b : depthBars) {
            if (b != except) b.setProgress(depth);
        }
        ignoreSeek = false;
        for (TextView t : depthValues) t.setText(depth + "%");
    }

    private int currentDepth() {
        return depthBars.isEmpty() ? prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH) : depthBars.get(0).getProgress();
    }

    private final Runnable rebuildSetup = new Runnable() {
        @Override public void run() {
            if (showingSetup) buildUi();
        }
    };

    private final Runnable rebuildSettings = new Runnable() {
        @Override public void run() {
            if (showingSettings && !showingSetup) buildUi();
        }
    };

    private void refreshButtons() {
        if (showingSetup) {
            // Something changed during Getting started (a folder, a choice): redraw the step.
            ui.removeCallbacks(rebuildSetup);
            ui.post(rebuildSetup);
            return;
        }
        if (!showingSettings) return;
        // Redraw the open settings page, keeping its scroll position.
        if (settingsScroll != null) settingsScrollY = settingsScroll.getScrollY();
        ui.removeCallbacks(rebuildSettings);
        ui.post(rebuildSettings);
    }

    private AzaharConfig readConfig() {
        Uri tree = treeUri();
        if (tree == null || !hasFolderAccess()) return null;
        try {
            Uri ini = SafFiles.findConfigIni(getContentResolver(), tree);
            if (ini == null) return null;
            return new AzaharConfig(SafFiles.read(getContentResolver(), ini));
        } catch (Exception e) {
            return null;
        }
    }

    private AzaharConfig.Mode currentMode() {
        AzaharConfig cfg = readConfig();
        return cfg == null ? null : cfg.mode();
    }

    // ---- games list -------------------------------------------------------------------------

    private List<Uri> gameFolders() {
        List<Uri> out = new ArrayList<>();
        Set<String> saved = prefs.getStringSet(KEY_GAME_FOLDERS, null);
        if (saved == null) return out;
        for (String s : saved) out.add(Uri.parse(s));
        return out;
    }

    private void rescan() {
        final List<Uri> folders = gameFolders();
        if (folders.isEmpty()) {
            games = new ArrayList<>();
            showGames();
            return;
        }
        if (scanning) return;
        scanning = true;
        lastScan = System.currentTimeMillis();
        String sf = prefs.getString(KEY_SOUNDS_FOLDER, null);
        final Uri soundsFolder = sf == null ? null : Uri.parse(sf);
        showGames();
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<GameLibrary.Game> found = GameLibrary.scan(app, folders);
                final Map<String, String> sounds = soundsFolder == null
                        ? new HashMap<String, String>() : GameLibrary.scanSounds(app, soundsFolder);
                ui.post(new Runnable() {
                    @Override public void run() {
                        scanning = false;
                        games = found;
                        folderSounds = sounds;
                        refreshButtons();
                        icons.clear();
                        showGames();
                    }
                });
            }
        }, "game-scan").start();
    }

    private void showGames() {
        sortGames();
        refreshPinnedShortcuts();
        if (grid == null) return;
        adapter.notifyDataSetChanged();
        boolean empty = games == null || games.isEmpty();
        grid.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
        startButton.setEnabled(!empty);
        startButton.setAlpha(empty ? 0.4f : 1f);
        if (!empty) {
            int pos = 0;
            for (int i = 0; i < games.size(); i++) {
                if (games.get(i).uri.equals(selectedUri)) pos = i;
            }
            selectGame(pos, true);
            View focus = getCurrentFocus();
            if (focus == null || focus == modeToggle) grid.requestFocus();
            return;
        }
        selName.setText(scanning ? "Looking for games…" : "No games yet");
        selPublisher.setText("");
        selPublisher.setVisibility(View.GONE);
        if (gameFolders().isEmpty()) {
            emptyText.setText("Add the folder where your 3DS games are.\n"
                    + "They'll show up here, and picking one starts it in 3D.");
            emptyButton.setText("Choose games folder");
            emptyButton.setVisibility(View.VISIBLE);
        } else if (scanning) {
            emptyText.setText("Looking for games…");
            emptyButton.setVisibility(View.GONE);
        } else {
            emptyText.setText("No 3DS games found in the chosen folders.\n"
                    + "Games need to be .3ds, .cci, .cxi or .3dsx files (.cia files are installed in Azahar instead).");
            emptyButton.setText("Add another folder");
            emptyButton.setVisibility(View.VISIBLE);
        }
        emptyButton.requestFocus();
    }

    private final class GameAdapter extends BaseAdapter {
        @Override public int getCount() { return games == null ? 0 : games.size(); }
        @Override public GameLibrary.Game getItem(int position) { return games.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            GameLibrary.Game g = getItem(position);
            GameTile tile = convertView instanceof GameTile
                    ? (GameTile) convertView : new GameTile(MainActivity.this);
            tile.position = position;
            tile.setGame(icon(g), g.name);
            tile.selected = position == selectedPos;
            tile.pulse = pulseValue;
            tile.setContentDescription(g.name);
            return tile;
        }
    }

    /** Moves the cursor to a game and shows its name above the icons. */
    private void selectGame(int position, boolean scrollTo) {
        if (games == null || position < 0 || position >= games.size()) return;
        selectedPos = position;
        GameLibrary.Game g = games.get(position);
        selectedUri = g.uri;
        if (selName == null || grid == null) return;
        updatePreview();
        selName.setText(g.name);
        // Just the game's name, plus its publisher when the game file has one (never the file name).
        boolean hasPublisher = g.publisher != null && !g.publisher.isEmpty();
        selPublisher.setText(hasPublisher ? g.publisher : "");
        selPublisher.setVisibility(hasPublisher ? View.VISIBLE : View.GONE);
        for (int i = 0; i < grid.getChildCount(); i++) {
            View v = grid.getChildAt(i);
            if (v instanceof GameTile) {
                GameTile t = (GameTile) v;
                t.selected = t.position == selectedPos;
                t.invalidate();
            }
        }
        if (scrollTo && !grid.isInTouchMode()) grid.setSelection(position);
    }

    private void startPulse() {
        if (pulse != null) return;
        pulse = ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(800);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                pulseValue = (Float) a.getAnimatedValue();
                if (grid == null) return;
                for (int i = 0; i < grid.getChildCount(); i++) {
                    View v = grid.getChildAt(i);
                    if (v instanceof GameTile && ((GameTile) v).selected) {
                        ((GameTile) v).pulse = pulseValue;
                        v.invalidate();
                    }
                }
            }
        });
        pulse.start();
    }

    // ---- selection sounds (the game's own 3DS jingle, or a file from the sounds folder) ------

    private final Runnable playSoon = new Runnable() {
        @Override public void run() {
            if (games == null || selectedPos < 0 || selectedPos >= games.size()) return;
            playSoundFor(games.get(selectedPos));
        }
    };

    /** Plays a game's sound: its own pick from the hold menu, a sounds-folder match, or its jingle. */
    private void playSoundFor(GameLibrary.Game g) {
        stopSound();
        GameProfiles.Profile prof = GameProfiles.get(MainActivity.this, g);
        if (GameProfiles.SOUND_NONE.equals(prof.sound)) return;
        String fromFolder = prof.sound != null ? prof.sound : GameLibrary.findSound(folderSounds, g);
        if (fromFolder == null && g.soundPath == null) return;
        final MediaPlayer mp = new MediaPlayer();
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            if (fromFolder != null) {
                mp.setDataSource(MainActivity.this, Uri.parse(fromFolder));
            } else {
                mp.setDataSource(g.soundPath);
            }
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer m) {
                    if (player == m) m.start();
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer m) {
                    if (player == m) player = null;
                    m.release();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer m, int what, int extra) {
                    if (player == m) player = null;
                    m.release();
                    return true;
                }
            });
            player = mp;
            mp.prepareAsync();
        } catch (Exception e) {
            if (player == mp) player = null;
            mp.release();
            status("Couldn't play that sound file (" + e.getMessage() + ").", WARN);
        }
    }

    private void playSelectSound() {
        stopSound();
        if (!prefs.getBoolean(KEY_SOUNDS, true)) return;
        ui.postDelayed(playSoon, SOUND_DELAY_MS);
    }

    private void stopSound() {
        ui.removeCallbacks(playSoon);
        MediaPlayer mp = player;
        player = null;
        if (mp != null) {
            try {
                mp.stop();
            } catch (Exception ignored) {
            }
            mp.release();
        }
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.cancel();
            pulse = null;
        }
    }

    /**
     * One game icon, drawn like the 3DS HOME Menu: a square tile with a frame around the icon,
     * and corner-bracket cursor around the selected one (breathing gently).
     */
    static final class GameTile extends View {
        int position;
        boolean selected;
        float pulse;
        private Bitmap icon;
        private String letter = "?";
        private final Paint bezel = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint empty = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cursor = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tile = new RectF();
        private final RectF inner = new RectF();
        private final Path clip = new Path();
        private final Path brackets = new Path();
        private float shaderTop = -1;

        GameTile(Context c) {
            super(c);
            edge.setStyle(Paint.Style.STROKE);
            edge.setColor(0xFF5C6377);
            empty.setColor(BORDER);
            letterPaint.setColor(TEXT);
            letterPaint.setTextAlign(Paint.Align.CENTER);
            letterPaint.setFakeBoldText(true);
            for (Paint p : new Paint[] {cursor, glow}) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(ACCENT_3D);
            }
        }

        void setGame(Bitmap icon, String name) {
            this.icon = icon;
            this.letter = name == null || name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int w = MeasureSpec.getSize(widthSpec);
            setMeasuredDimension(w, w); // always square
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float m = w * 0.12f; // room around the tile for the cursor
            tile.set(m, m, w - m, w - m);
            float tw = tile.width();

            if (shaderTop != tile.top) {
                bezel.setShader(new LinearGradient(0, tile.top, 0, tile.bottom,
                        0xFF4B5163, 0xFF2A2F3C, Shader.TileMode.CLAMP));
                shaderTop = tile.top;
            }
            float r = tw * 0.17f;
            canvas.drawRoundRect(tile, r, r, bezel);
            edge.setStrokeWidth(Math.max(1f, tw * 0.015f));
            canvas.drawRoundRect(tile, r, r, edge);

            float pad = tw * 0.1f;
            inner.set(tile.left + pad, tile.top + pad, tile.right - pad, tile.bottom - pad);
            float ir = inner.width() * 0.08f;
            if (icon != null) {
                clip.reset();
                clip.addRoundRect(inner, ir, ir, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                canvas.drawBitmap(icon, null, inner, image);
                canvas.restore();
            } else {
                canvas.drawRoundRect(inner, ir, ir, empty);
                letterPaint.setTextSize(inner.height() * 0.5f);
                canvas.drawText(letter, inner.centerX(),
                        inner.centerY() + letterPaint.getTextSize() * 0.36f, letterPaint);
            }

            if (selected) drawCursor(canvas, m);
        }

        private void drawCursor(Canvas canvas, float m) {
            float off = m * 0.42f + m * 0.15f * pulse; // brackets breathe outward
            float l = tile.left - off;
            float t = tile.top - off;
            float rr = tile.right + off;
            float b = tile.bottom + off;
            float len = tile.width() * 0.32f;
            float c = len * 0.45f;
            brackets.reset();
            // top-left, top-right, bottom-right, bottom-left
            brackets.moveTo(l, t + len); brackets.lineTo(l, t + c); brackets.quadTo(l, t, l + c, t); brackets.lineTo(l + len, t);
            brackets.moveTo(rr - len, t); brackets.lineTo(rr - c, t); brackets.quadTo(rr, t, rr, t + c); brackets.lineTo(rr, t + len);
            brackets.moveTo(rr, b - len); brackets.lineTo(rr, b - c); brackets.quadTo(rr, b, rr - c, b); brackets.lineTo(rr - len, b);
            brackets.moveTo(l + len, b); brackets.lineTo(l + c, b); brackets.quadTo(l, b, l, b - c); brackets.lineTo(l, b - len);

            glow.setStrokeWidth(m * 0.75f);
            glow.setAlpha((int) (40 + 40 * pulse));
            canvas.drawPath(brackets, glow);
            cursor.setStrokeWidth(m * 0.4f);
            cursor.setAlpha((int) (200 + 55 * pulse));
            canvas.drawPath(brackets, cursor);
        }
    }

    private Bitmap icon(GameLibrary.Game g) {
        if (g.iconPath == null) return null;
        if (icons.containsKey(g.iconPath)) return icons.get(g.iconPath);
        Bitmap b = null;
        try {
            b = BitmapFactory.decodeFile(g.iconPath);
        } catch (Exception ignored) {
        }
        icons.put(g.iconPath, b);
        return b;
    }

    // ---- starting a game in 3D --------------------------------------------------------------

    private static final int LAUNCH_TOGGLE = 0, LAUNCH_GLASSES = 1, LAUNCH_2D = 2;

    private void launchGame(final GameLibrary.Game g) {
        launchGame(g, LAUNCH_TOGGLE);
    }

    private void launchGame(final GameLibrary.Game g, boolean forceGlasses) {
        launchGame(g, forceGlasses ? LAUNCH_GLASSES : LAUNCH_TOGGLE);
    }

    /** how: the 2D | 3D toggle decides, or always the glasses (shortcuts), or always 2D. */
    private void launchGame(final GameLibrary.Game g, int how) {
        if (replayGate(g, how)) return;
        ReplayService.setGame(this, g.name);
        stopSound();
        dismissPreview();
        blip(UiSounds.OPEN);
        if (!hasFolderAccess()) {
            status("First choose your Azahar folder (Settings ⚙ > Azahar folder).", WARN);
            showSettings(true);
            return;
        }
        final String pkg = azaharPackage();
        if (pkg == null) {
            status("Couldn't find Azahar on this device.", BAD);
            return;
        }
        maybeAutoBackup();
        // The 2D | 3D toggle decides how the game starts, unless the caller already did.
        if (how == LAUNCH_2D || (how == LAUNCH_TOGGLE && currentMode() == AzaharConfig.Mode.MODE_2D)) {
            startGame2D(g, pkg);
            return;
        }
        final boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
        waitForScreens(stereo, new Runnable() {
            @Override public void run() { startGame(g, pkg, stereo); }
        });
    }

    /** Normal Thor play: the game opens on the top screen, touch screen on the lower screen. */
    private void startGame2D(GameLibrary.Game g, String pkg) {
        ui.removeCallbacks(saveDepthSoon);
        depthSavePending = false;
        try {
            GameProfiles.Profile prof = GameProfiles.get(this, g);
            String problem = write2DConfig(prof.layout != null ? prof.layout
                    : prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL));
            if (problem != null) {
                status(problem, BAD);
                return;
            }
            GameProfiles.markPlayed(this, g);
            prefs.edit().remove(KEY_NOW_PLAYING).apply();
            boolean fixed = false;
            if (prefs.getBoolean(KEY_FIX_AT_LAUNCH, true) && g.programId != 0) {
                fixed = fixOneGame(getContentResolver(), treeUri(), g.programId);
            }
            Intent cover = new Intent(this, CoverActivity.class);
            cover.putExtra(CoverActivity.EXTRA_GAME_URI, g.uri);
            cover.putExtra(CoverActivity.EXTRA_GAME_NAME, g.name);
            cover.putExtra(CoverActivity.EXTRA_PACKAGE, pkg);
            cover.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(cover, opts.toBundle());
            prefs.edit().putBoolean(KEY_GAME_ON_LOWER, false).apply();
            status("Starting " + g.name + " in 2D on the Thor's screens."
                    + (fixed ? " (Removed its own screen settings so it uses Single Screen.)" : ""), GOOD);
        } catch (Exception e) {
            status("Couldn't start the game: " + e.getMessage(), BAD);
        }
    }

    private static final class ScreenState {
        Display lower;
        Display glasses;
        boolean glasses3d;
    }

    private ScreenState screenState() {
        ScreenState s = new ScreenState();
        List<Display> others = otherScreens();
        String savedName = prefs.getString(KEY_LOWER_NAME, null);
        List<Display> handheld = new ArrayList<>();
        for (Display d : others) {
            Display.Mode m = d.getMode();
            if (Screens.isHandheldSize(m.getPhysicalWidth(), m.getPhysicalHeight())) handheld.add(d);
        }
        for (Display d : handheld) {
            if (savedName != null && savedName.equals(d.getName())) s.lower = d;
        }
        if (s.lower == null && handheld.size() == 1) s.lower = handheld.get(0);
        for (Display d : others) {
            if (d == s.lower || handheld.contains(d)) continue;
            s.glasses = d;
            Display.Mode m = d.getMode();
            s.glasses3d = Screens.isSideBySide3D(m.getPhysicalWidth(), m.getPhysicalHeight());
            break;
        }
        return s;
    }

    /** What's stopping a 3D start right now, or null when the screens are ready. */
    private String screenProblem(ScreenState s, boolean stereo) {
        if (s.lower == null) {
            return "The Thor's lower screen is off.\n\nIf the Thor turns its screens off when the "
                    + "glasses are plugged in, turn off Thor Settings > Video Output > "
                    + "\"Turn off handheld console's screen\".";
        }
        if (s.glasses == null) return "Plug in your glasses.";
        if (stereo && !s.glasses3d) return "Double-press R1 on the glasses to switch them to 3D.";
        if (!stereo && s.glasses3d) {
            return "The glasses are in 3D mode, but the glasses picture is set to Flat.\n\n"
                    + "Double-press R1 to switch them back, or choose 3D in Settings.";
        }
        return null;
    }

    /** Runs `then` once the lower screen and glasses are ready, waiting for them if needed. */
    private void waitForScreens(final boolean stereo, final Runnable then) {
        String problem = screenProblem(screenState(), stereo);
        if (problem == null) {
            then.run();
            return;
        }
        final DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        final boolean[] done = {false};
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Getting the glasses ready")
                .setMessage(problem)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Start anyway", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (!done[0]) {
                            done[0] = true;
                            then.run();
                        }
                    }
                })
                .create();
        final DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) { check(); }
            @Override public void onDisplayRemoved(int id) { check(); }
            @Override public void onDisplayChanged(int id) { check(); }

            private void check() {
                if (done[0]) return;
                String p = screenProblem(screenState(), stereo);
                if (p == null) {
                    done[0] = true;
                    dialog.setMessage("Ready!");
                    // Give the glasses a moment to settle in their new mode.
                    ui.postDelayed(new Runnable() {
                        @Override public void run() {
                            dialog.dismiss();
                            then.run();
                        }
                    }, 1200);
                } else {
                    dialog.setMessage(p);
                }
            }
        };
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) { dm.unregisterDisplayListener(listener); }
        });
        dm.registerDisplayListener(listener, ui);
        dialog.show();
    }

    private void startGame(GameLibrary.Game g, String pkg, boolean stereo) {
        ui.removeCallbacks(saveDepthSoon);
        depthSavePending = false;
        ScreenState screens = screenState();
        Display lower = screens.lower;
        if (lower == null) {
            status("Couldn't find the Thor's lower screen. Is it turned on? "
                    + "(Settings ⚙ > Lower screen lets you pick it.)", BAD);
            return;
        }
        boolean onGlasses = false;
        ContentResolver cr = getContentResolver();
        Uri tree = treeUri();
        try {
            GameProfiles.Profile prof = GameProfiles.get(this, g);
            String problem = writeGlassesConfig(lower, stereo,
                    prof.depth != null ? prof.depth : prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH),
                    prof.layout != null ? prof.layout : prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL),
                    onGlasses);
            if (problem != null) {
                status(problem, BAD);
                return;
            }
            GameProfiles.markPlayed(this, g);

            boolean fixed = false;
            if (prefs.getBoolean(KEY_FIX_AT_LAUNCH, true) && g.programId != 0) {
                fixed = fixOneGame(cr, tree, g.programId);
            }

            Intent cover = new Intent(this, CoverActivity.class);
            cover.putExtra(CoverActivity.EXTRA_GAME_URI, g.uri);
            cover.putExtra(CoverActivity.EXTRA_GAME_NAME, g.name);
            cover.putExtra(CoverActivity.EXTRA_PACKAGE, pkg);
            cover.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(onGlasses ? screens.glasses.getDisplayId() : lower.getDisplayId());
            startActivity(cover, opts.toBundle());

            prefs.edit().putBoolean(KEY_GAME_ON_LOWER, true).putBoolean(KEY_GAME_ON_GLASSES, onGlasses)
                    .putString(KEY_NOW_PLAYING, g.uri)
                    .putLong(KEY_LAUNCH_TIME, System.currentTimeMillis())
                    .putString(KEY_GAME_PACKAGE, pkg).apply();
            ui.post(new Runnable() {
                @Override public void run() {
                    if (!showingSettings && !showingSetup) buildUi(); // switch to the "now playing" view
                }
            });
            String msg = onGlasses
                    ? "Starting " + g.name + " in the glasses" + (stereo ? " in 3D" : "")
                      + ", touch screen on the Thor's lower screen."
                    : "Starting " + g.name + " on the lower screen" + (stereo ? " in 3D" : "") + ".";
            if (fixed) msg += " (Removed its own screen settings so it follows the glasses setup.)";
            if (!prefs.getBoolean(KEY_SWAP_HINT, false)) {
                prefs.edit().putBoolean(KEY_SWAP_HINT, true).apply();
                msg += "\nIf the lower screen shows the top screen, press Swap Screens once in Azahar. "
                        + "It stays right after that.";
            } else if (!prefs.getBoolean(KEY_REFRESH_HINT, false)) {
                prefs.edit().putBoolean(KEY_REFRESH_HINT, true).apply();
                msg += "\nTo change depth mid-game: move the slider here, then press your "
                        + "Cycle Layouts hotkey in Azahar.";
            }
            status(msg, GOOD);
            refresh();
        } catch (Exception e) {
            status("Couldn't start the game: " + e.getMessage(), BAD);
        }
    }

    /**
     * Sets Azahar up for the glasses: top screen (or both) in the glasses, touch screen filling
     * the Thor's lower screen. Returns a problem to show, or null when it worked.
     */
    private String writeGlassesConfig(Display lower, boolean stereo, int depth, int layout) throws Exception {
        return writeGlassesConfig(lower, stereo, depth, layout, false);
    }

    /** onGlasses: run the game on the glasses (lower screen as Azahar's second screen). */
    private String writeGlassesConfig(Display lower, boolean stereo, int depth, int layout, boolean onGlasses)
            throws Exception {
        ContentResolver cr = getContentResolver();
        Uri tree = treeUri();
        Uri ini = SafFiles.findConfigIni(cr, tree);
        if (ini == null) {
            return "Couldn't find config/config.ini in " + prettyFolder(tree)
                    + ". Choose the folder Azahar uses in Settings.";
        }
        String before = SafFiles.read(cr, ini);
        backup(before);
        AzaharConfig cfg = new AzaharConfig(before);
        if (!prefs.contains(KEY_ORIG_CYCLE) && cfg.mode() != AzaharConfig.Mode.MODE_3D) {
            String current = cfg.layoutsToCycle();
            if (!current.equals(AzaharConfig.LAYOUT_CUSTOM)) {
                prefs.edit().putString(KEY_ORIG_CYCLE, current).apply();
            }
        }
        int w = prefs.getInt(KEY_LOWER_W, 1240); // AYN Thor lower screen: 1240 x 1080
        int h = prefs.getInt(KEY_LOWER_H, 1080);
        if (lower != null) {
            Display.Mode m = lower.getMode();
            if (Screens.isHandheldSize(m.getPhysicalWidth(), m.getPhysicalHeight())) {
                w = m.getPhysicalWidth();
                h = m.getPhysicalHeight();
                prefs.edit().putInt(KEY_LOWER_W, w).putInt(KEY_LOWER_H, h).apply();
            }
        }
        if (onGlasses) {
            cfg.apply3DOnGlasses(depth, stereo, layout);
            // Cycle Layouts (the refresh button) must land on the same layout again.
            cfg.setLayoutsToCycle(AzaharConfig.glassesLayoutOption(layout));
        } else {
            cfg.apply3D(depth, w, h, stereo, layout);
            cfg.setLayoutsToCycle(AzaharConfig.LAYOUT_CUSTOM);
        }
        cfg.setResolution(prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D));
        applyRefreshKey(cfg);
        restoreSwapKey(cfg);
        String after = cfg.toText();
        if (!after.equals(before)) SafFiles.write(cr, ini, after);
        if (new AzaharConfig(SafFiles.read(cr, ini)).mode() != AzaharConfig.Mode.MODE_3D) {
            return "Azahar's settings didn't save as expected. Try again.";
        }
        prefs.edit().putInt(KEY_LAST_DEPTH_WRITTEN, depth).apply();
        return null;
    }

    /** Removes one game's own screen/3D settings (keeping a copy). Returns true if it had any. */
    private boolean fixOneGame(ContentResolver cr, Uri tree, long programId) {
        String wanted = RomInfo.titleIdHex(programId) + ".ini";
        for (Uri u : SafFiles.findPerGameInis(cr, tree)) {
            String id = DocumentsContract.getDocumentId(u);
            String name = id.substring(id.lastIndexOf('/') + 1);
            if (!name.equalsIgnoreCase(wanted)) continue;
            try {
                String text = SafFiles.read(cr, u);
                if (!AzaharConfig.overridesModeKeys(text)) return false;
                File backupDir = new File(getFilesDir(), "per-game-backup");
                backupDir.mkdirs();
                File copy = new File(backupDir, name);
                if (!copy.exists()) writeFile(copy, text);
                AzaharConfig c = new AzaharConfig(text);
                if (c.removeModeOverrides() > 0) {
                    SafFiles.write(cr, u, c.toText());
                    return true;
                }
            } catch (Exception ignored) {
            }
            return false;
        }
        return false;
    }

    private String azaharPackage() {
        for (String pkg : AZAHAR_PACKAGES) {
            try {
                getPackageManager().getPackageInfo(pkg, 0);
                return pkg;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    // ---- the 2D / 3D toggle -----------------------------------------------------------------

    private void showModeToggle(AzaharConfig.Mode mode) {
        boolean is3d = mode == AzaharConfig.Mode.MODE_3D;
        boolean is2d = mode == AzaharConfig.Mode.MODE_2D;
        styleSegment(seg2d, is2d, ACCENT_2D);
        styleSegment(seg3d, is3d, ACCENT_3D);
    }

    private void styleSegment(View seg, boolean active, int accent) {
        int color = active ? BG : SUBTEXT;
        if (active) {
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(accent);
            pill.setCornerRadius(dp(10));
            seg.setBackground(pill);
        } else {
            seg.setBackground(null);
        }
        if (seg instanceof TextView) ((TextView) seg).setTextColor(color);
        if (seg instanceof GlassesIcon) ((GlassesIcon) seg).setColor(color);
    }

    /**
     * A sleek pair of XR glasses: one brow bar across the top, two wide lenses with swept
     * outer corners, a soft tint and a little shine on each lens.
     */
    static final class GlassesIcon extends View {
        private int color = SUBTEXT;
        private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path lens = new Path();
        private final RectF box = new RectF();

        GlassesIcon(Context c) {
            super(c);
            frame.setStyle(Paint.Style.STROKE);
            frame.setStrokeJoin(Paint.Join.ROUND);
            frame.setStrokeCap(Paint.Cap.ROUND);
            tint.setStyle(Paint.Style.FILL);
            shine.setStyle(Paint.Style.STROKE);
            shine.setStrokeCap(Paint.Cap.ROUND);
            shine.setColor(0x88FFFFFF);
        }

        void setColor(int c) {
            color = c;
            invalidate();
        }

        /** Draws the glasses into any canvas area (used for the home-screen shortcut badge). */
        static void paint(Context ctx, Canvas canvas, float x, float y, float width, float height, int color) {
            GlassesIcon g = new GlassesIcon(ctx);
            g.color = color;
            canvas.save();
            canvas.translate(x, y);
            g.drawInto(canvas, width, height);
            canvas.restore();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            drawInto(canvas, getWidth(), getHeight());
        }

        private void drawInto(Canvas canvas, float viewW, float viewH) {
            // Fit a 40 x 22 drawing in the middle of the area.
            float scale = Math.min(viewW * 0.72f / 40f, viewH * 0.62f / 22f);
            float w = 40 * scale;
            float h = 22 * scale;
            float ox = (viewW - w) / 2f;
            float oy = (viewH - h) / 2f;
            float stroke = h * 0.10f;
            float brow = oy + h * 0.26f;
            float bottom = oy + h * 0.80f;
            float lh = bottom - brow;

            frame.setColor(color);
            frame.setStrokeWidth(stroke);
            tint.setColor((color & 0x00FFFFFF) | 0x48000000);
            shine.setStrokeWidth(stroke * 0.7f);

            float top = lh * 0.18f;
            float outer = lh * 0.55f;
            float inner = lh * 0.35f;
            float[][] lenses = {
                    {ox + w * 0.06f, ox + w * 0.46f, 1},
                    {ox + w * 0.54f, ox + w * 0.94f, 0}
            };
            for (float[] l : lenses) {
                boolean left = l[2] == 1;
                box.set(l[0], brow, l[1], bottom);
                float bl = left ? outer : inner;
                float br = left ? inner : outer;
                lens.reset();
                lens.addRoundRect(box, new float[] {top, top, top, top, br, br, bl, bl}, Path.Direction.CW);
                canvas.drawPath(lens, tint);
                canvas.drawPath(lens, frame);
                float lw = l[1] - l[0];
                canvas.drawLine(l[0] + lw * 0.22f, brow + lh * 0.68f,
                        l[0] + lw * 0.44f, brow + lh * 0.28f, shine);
            }
            frame.setStrokeWidth(stroke * 1.15f);
            canvas.drawLine(ox + w * 0.02f, brow, ox + w * 0.98f, brow, frame);
        }
    }

    private boolean tooSoon() {
        return android.os.SystemClock.uptimeMillis() < readyAt;
    }

    private void confirmSwitch(final boolean to3d) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(to3d ? "Switch to the glasses?" : "Switch to 2D?")
                .setMessage((to3d
                        ? "Games you start here open in 3D: top screen in the glasses, touch "
                          + "screen on the Thor's lower screen."
                        : "Games you start here (or from iiSU) open in normal Thor 2D.")
                        + "\n\nThis closes Azahar if it's open, so save your game first.")
                .setPositiveButton(to3d ? "Use the glasses" : "Switch to 2D",
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                if (to3d) {
                                    switchTo3D();
                                } else {
                                    switchTo2D();
                                }
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
        // Start on Cancel, so pressing A twice can't switch modes by accident.
        View cancel = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (cancel != null) cancel.requestFocus();
    }

    private void switchTo3D() {
        if (!hasFolderAccess()) {
            status("First choose your Azahar folder (Settings ⚙ > Azahar folder).", WARN);
            showSettings(true);
            return;
        }
        ui.removeCallbacks(saveDepthSoon);
        depthSavePending = false;
        boolean stereo = prefs.getInt(KEY_STEREO, 1) == 1;
        try {
            String problem = writeGlassesConfig(screenState().lower, stereo,
                    prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH),
                    prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL));
            if (problem != null) {
                status(problem, BAD);
                return;
            }
        } catch (Exception e) {
            status("Couldn't change Azahar's settings: " + e.getMessage(), BAD);
            return;
        }
        closeAzahar();
        status("Glasses mode is on. Pick a game here and it opens on the Thor's lower screen, with the top "
                + "screen in your glasses.", GOOD);
        refresh();
    }

    private void switchTo2D() {
        if (!hasFolderAccess()) {
            status("First choose your Azahar folder (Settings ⚙ > Azahar folder).", WARN);
            showSettings(true);
            return;
        }
        ui.removeCallbacks(saveDepthSoon);
        depthSavePending = false;
        try {
            String problem = write2DConfig(prefs.getInt(KEY_GLASSES_LAYOUT, AzaharConfig.GLASSES_FULL));
            prefs.edit().remove(KEY_NOW_PLAYING).apply();
            if (problem != null) {
                status(problem, BAD);
                return;
            }
        } catch (Exception e) {
            status("Couldn't change Azahar's settings: " + e.getMessage(), BAD);
            return;
        }
        closeAzahar();
        prefs.edit().putBoolean(KEY_GAME_ON_LOWER, false).apply();
        status("2D is on. Games from here or from iiSU open on the Thor's screens.", GOOD);
        refresh();
    }

    /** Normal Thor play settings. Returns a problem to show, or null when it worked. */
    private String write2DConfig(int layout) throws Exception {
        ContentResolver cr = getContentResolver();
        Uri ini = SafFiles.findConfigIni(cr, treeUri());
        if (ini == null) return "Couldn't find Azahar's config/config.ini.";
        String before = SafFiles.read(cr, ini);
        backup(before);
        AzaharConfig cfg = new AzaharConfig(before);
        boolean wasGlasses = cfg.mode() == AzaharConfig.Mode.MODE_3D;
        cfg.apply2D(layout);
        cfg.setResolution(prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D));
        if (prefs.contains(KEY_ORIG_CYCLE)) {
            cfg.setLayoutsToCycle(prefs.getString(KEY_ORIG_CYCLE, ""));
            prefs.edit().remove(KEY_ORIG_CYCLE).apply();
        } else if (wasGlasses || AzaharConfig.LAYOUT_CUSTOM.equals(cfg.layoutsToCycle())) {
            cfg.setLayoutsToCycle("");
        }
        restoreCycleHotkey(cfg);
        restoreSwapKey(cfg);
        String after = cfg.toText();
        if (!after.equals(before)) SafFiles.write(cr, ini, after);
        if (new AzaharConfig(SafFiles.read(cr, ini)).mode() != AzaharConfig.Mode.MODE_2D) {
            return "Azahar's settings didn't save as expected. Try again.";
        }
        return null;
    }

    /** Closes Azahar so it reads the new settings next time it opens. */
    private void closeAzahar() {
        Display target = gameScreen();
        if (target != null) {
            Intent cover = new Intent(this, CoverActivity.class);
            cover.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(target.getDisplayId());
            try {
                startActivity(cover, opts.toBundle());
                return;
            } catch (Exception ignored) {
            }
        }
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        for (String p : AZAHAR_PACKAGES) {
            try {
                am.killBackgroundProcesses(p);
            } catch (Exception ignored) {
            }
        }
    }

    // ---- handing the controls back to the game ---------------------------------------------

    /**
     * Touching this screen moves the Thor's controls here. After the depth slider, send them back
     * to the game on the lower screen (by opening and closing an invisible screen there), so the
     * refresh button goes straight to Azahar. The game pauses for a blink while that happens.
     */
    /** The screen Azahar's game runs on in glasses mode: the glasses or the lower screen. */
    private Display gameScreen() {
        ScreenState s = screenState();
        if (prefs.getBoolean(KEY_GAME_ON_LOWER, false) && prefs.getBoolean(KEY_GAME_ON_GLASSES, false)
                && s.glasses != null) {
            return s.glasses;
        }
        return s.lower;
    }

    private void giveControlsBackToGame() {
        if (!prefs.getBoolean(KEY_GAME_ON_LOWER, false) || !prefs.getBoolean(KEY_RETURN_CONTROLS, true)) return;
        if (currentMode() != AzaharConfig.Mode.MODE_3D) return;
        Display lower = gameScreen();
        if (lower == null) return;
        try {
            Intent i = new Intent(this, ReturnFocusActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            ActivityOptions opts = ActivityOptions.makeCustomAnimation(this, 0, 0);
            opts.setLaunchDisplayId(lower.getDisplayId());
            startActivity(i, opts.toBundle());
        } catch (Exception ignored) {
        }
    }

    // ---- the refresh button (Azahar's Cycle Layouts hotkey, only while in 3D) ---------------

    /** In 3D: bind Cycle Layouts to the chosen button, remembering what it was. */
    private void applyRefreshKey(AzaharConfig cfg) {
        int key = prefs.getInt(KEY_REFRESH_KEY, -1);
        if (key <= 0) return;
        if (!prefs.contains(KEY_ORIG_HOTKEY)) {
            prefs.edit().putString(KEY_ORIG_HOTKEY, cfg.cycleLayoutHotkey()).apply();
        }
        cfg.setCycleLayoutHotkey(AzaharConfig.buttonBinding(key));
    }

    /** In 2D: put Cycle Layouts back to what it was before 3D. */
    private void restoreCycleHotkey(AzaharConfig cfg) {
        if (!prefs.contains(KEY_ORIG_HOTKEY)) return;
        cfg.setCycleLayoutHotkey(prefs.getString(KEY_ORIG_HOTKEY, ""));
        prefs.edit().remove(KEY_ORIG_HOTKEY).apply();
    }

    /**
     * Version 2.9 had a Swap Screens button that ran glasses games in the glasses and rebound
     * Azahar's Swap Screens hotkey. Puts both back once.
     */
    private void undoSwapButton() {
        if (!prefs.contains(KEY_SWAP_KEY) && !prefs.contains(KEY_ORIG_SWAP)) return;
        prefs.edit().remove(KEY_SWAP_KEY).apply();
        if (!hasFolderAccess()) return;
        try {
            ContentResolver cr = getContentResolver();
            Uri ini = SafFiles.findConfigIni(cr, treeUri());
            if (ini == null) return;
            AzaharConfig cfg = new AzaharConfig(SafFiles.read(cr, ini));
            if (cfg.mode() == AzaharConfig.Mode.MODE_3D && cfg.gameOnGlasses()) {
                // Back to the lower-screen setup (this also restores the hotkey)
                writeGlassesConfig(screenState().lower, cfg.stereoOn(), prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH),
                        cfg.glassesLayout(), false);
            } else {
                String before = cfg.toText();
                restoreSwapKey(cfg);
                String after = cfg.toText();
                if (!after.equals(before)) {
                    backup(before);
                    SafFiles.write(cr, ini, after);
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Puts Azahar's Swap Screens hotkey back to the user's own (version 2.9 could change it). */
    private void restoreSwapKey(AzaharConfig cfg) {
        if (!prefs.contains(KEY_ORIG_SWAP)) return;
        cfg.setSwapHotkey(prefs.getString(KEY_ORIG_SWAP, ""));
        prefs.edit().remove(KEY_ORIG_SWAP).apply();
    }

    private static String keyName(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return "L3 (left stick click)";
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return "R3 (right stick click)";
            case KeyEvent.KEYCODE_BUTTON_SELECT: return "Select";
            case KeyEvent.KEYCODE_BUTTON_START: return "Start";
            case KeyEvent.KEYCODE_BUTTON_MODE: return "Mode";
            case KeyEvent.KEYCODE_BUTTON_L1: return "L1";
            case KeyEvent.KEYCODE_BUTTON_R1: return "R1";
            case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
            case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
            default:
                String n = KeyEvent.keyCodeToString(keyCode);
                return n.replace("KEYCODE_", "").replace("BUTTON_", "").replace('_', ' ');
        }
    }

    private void refreshKeyMenu() {
        final int current = prefs.getInt(KEY_REFRESH_KEY, -1);
        String[] items = current > 0
                ? new String[] {"Choose a different button", "Don't use a refresh button"}
                : new String[] {"Choose a button"};
        new AlertDialog.Builder(this)
                .setTitle("Refresh button (3D only)")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            captureRefreshKey();
                        } else {
                            setRefreshKey(-1);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Waits for a button press on the Thor and uses that button. */
    private void captureRefreshKey() {
        final int[] downKey = {-1};
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Press the button to use")
                .setMessage("Press the Thor button that should apply the depth slider while you play in 3D. "
                        + "Pick one your games don't use, like L3 or R3 (clicking a stick).\n\n"
                        + "It only does this in 3D. Switching to 2D puts your Cycle Layouts hotkey back.")
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override public boolean onKey(DialogInterface d, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_HOME
                        || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
                        || keyCode == KeyEvent.KEYCODE_POWER) {
                    return false;
                }
                int code = keyCode == 0 ? event.getScanCode() : keyCode;
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    downKey[0] = code;
                    return true;
                }
                if (event.getAction() == KeyEvent.ACTION_UP && downKey[0] == code) {
                    d.dismiss();
                    confirmRefreshKey(code);
                }
                return true; // the A that opened this dialog doesn't count
            }
        });
        dialog.show();
    }

    private void confirmRefreshKey(final int code) {
        AzaharConfig cfg = readConfig();
        List<String> used = cfg == null ? new ArrayList<String>() : cfg.controlsUsingButton(code);
        if (used.isEmpty()) {
            setRefreshKey(code);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(keyName(code) + " is already used")
                .setMessage("Azahar already uses " + keyName(code) + " for: " + TextUtils.join(", ", used)
                        + ".\n\nIn 3D it would refresh the settings instead of doing that. Use it anyway?")
                .setPositiveButton("Use it", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { setRefreshKey(code); }
                })
                .setNegativeButton("Pick another", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { captureRefreshKey(); }
                })
                .show();
    }

    /** Saves the choice; if Azahar is in 3D right now, writes it there too. */
    private void setRefreshKey(int code) {
        if (code > 0) {
            prefs.edit().putInt(KEY_REFRESH_KEY, code).apply();
        } else {
            prefs.edit().remove(KEY_REFRESH_KEY).apply();
        }
        String note = "";
        if (hasFolderAccess()) {
            try {
                ContentResolver cr = getContentResolver();
                Uri ini = SafFiles.findConfigIni(cr, treeUri());
                if (ini != null) {
                    String before = SafFiles.read(cr, ini);
                    AzaharConfig cfg = new AzaharConfig(before);
                    if (cfg.mode() == AzaharConfig.Mode.MODE_3D) {
                        if (code > 0) {
                            applyRefreshKey(cfg);
                        } else {
                            restoreCycleHotkey(cfg);
                        }
                        String after = cfg.toText();
                        if (!after.equals(before)) {
                            backup(before);
                            SafFiles.write(cr, ini, after);
                        }
                        note = " Azahar uses it from the next game you start.";
                    }
                    String enable = cfg.get(AzaharConfig.CONTROLS, "hotkey_enable");
                    if (code > 0 && enable != null && !enable.trim().isEmpty()) {
                        note += " You have a Hotkey Enable button set in Azahar, so hold it while pressing "
                                + keyName(code) + ".";
                    }
                }
            } catch (Exception e) {
                status("Couldn't save it to Azahar: " + e.getMessage(), BAD);
                refreshButtons();
                return;
            }
        }
        refreshButtons();
        status(code > 0
                ? "Refresh button set to " + keyName(code) + " (3D only)." + note
                : "No refresh button. Your Cycle Layouts hotkey stays as it is." + note, GOOD);
    }

    // ---- glasses choices --------------------------------------------------------------------

    private void setGlassesChoice(String key, int value) {
        prefs.edit().putInt(key, value).apply();
        refreshButtons();
        refresh();
        String what = KEY_STEREO.equals(key)
                ? (value == 1 ? "3D picture" : "Flat picture (glasses stay in normal mode)")
                : (value == AzaharConfig.GLASSES_BOTH ? "Both Screens" : "Full Screen");
        // Save it to Azahar now for whichever mode it's in, so iiSU launches get it too.
        if (KEY_GLASSES_LAYOUT.equals(key) && hasFolderAccess()) {
            try {
                ContentResolver cr = getContentResolver();
                Uri ini = SafFiles.findConfigIni(cr, treeUri());
                if (ini != null) {
                    String before = SafFiles.read(cr, ini);
                    AzaharConfig cfg = new AzaharConfig(before);
                    cfg.applyLayout(value);
                    String after = cfg.toText();
                    if (!after.equals(before)) {
                        backup(before);
                        SafFiles.write(cr, ini, after);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        status(what + ". Used the next time a game starts.", GOOD);
    }

    // ---- depth ------------------------------------------------------------------------------

    private void typeDepth() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
        input.setText(String.valueOf(currentDepth()));
        input.setSelectAllOnFocus(true);
        input.setGravity(Gravity.CENTER);
        input.setTextSize(28);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);

        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(input, matchWrap());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("3D depth (0-255)")
                .setView(box)
                .setPositiveButton("Set", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        applyTypedDepth(input);
                        giveControlsBackToGame();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                applyTypedDepth(input);
                dialog.dismiss();
                return true;
            }
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
        input.requestFocus();
    }

    private void applyTypedDepth(EditText input) {
        int v;
        try {
            v = Integer.parseInt(input.getText().toString().trim());
        } catch (NumberFormatException e) {
            status("Type a number from 0 to 255.", WARN);
            return;
        }
        v = AzaharConfig.clampDepth(v);
        setDepthUi(v, null);
        saveDepth(v);
    }

    /** Remembers the depth and writes it to Azahar's settings file right away. */
    private void saveDepth(int depth) {
        depth = AzaharConfig.clampDepth(depth);
        // While a game with its own depth is playing, the slider changes that game's depth.
        GameLibrary.Game np = nowPlayingFromPrefs();
        GameProfiles.Profile npProf = np == null ? null : GameProfiles.get(this, np);
        if (npProf != null && npProf.depth != null) {
            npProf.depth = depth;
            GameProfiles.put(this, np, npProf);
        } else {
            prefs.edit().putInt(KEY_DEPTH, depth).apply();
        }
        if (!hasFolderAccess()) {
            status("3D depth set to " + depth + "%. It's saved to Azahar once you choose the folder.", SUBTEXT);
            return;
        }
        try {
            ContentResolver cr = getContentResolver();
            Uri ini = SafFiles.findConfigIni(cr, treeUri());
            if (ini == null) return;
            String before = SafFiles.read(cr, ini);
            AzaharConfig cfg = new AzaharConfig(before);
            if (cfg.depth() == depth && cfg.get(AzaharConfig.RENDERER, AzaharConfig.DEPTH) != null) {
                return;
            }
            backup(before);
            cfg.setDepth(depth);
            SafFiles.write(cr, ini, cfg.toText());
            prefs.edit().putInt(KEY_LAST_DEPTH_WRITTEN, depth).apply();
            boolean glasses = cfg.mode() == AzaharConfig.Mode.MODE_3D;
            status("3D depth set to " + depth + "%"
                    + (glasses ? ". Playing now? Press " + (prefs.getInt(KEY_REFRESH_KEY, -1) > 0
                                    ? keyName(prefs.getInt(KEY_REFRESH_KEY, -1)) : "your Cycle Layouts hotkey")
                                    + " in the game to apply it."
                               : "."), GOOD);
        } catch (Exception e) {
            status("Couldn't save the depth: " + e.getMessage(), BAD);
        }
    }

    // ---- resolution -------------------------------------------------------------------------

    private void chooseResolution(final boolean for3d) {
        final String[] labels = new String[MAX_RES_CHOICE + 1];
        labels[0] = "Auto (matches the screen)";
        labels[1] = "1x (400 x 240, blurry, fastest)";
        for (int i = 2; i <= MAX_RES_CHOICE; i++) {
            labels[i] = i + "x (" + (400 * i) + " x " + (240 * i) + ")"
                    + (i == 3 ? "  recommended for 3D" : i == 4 ? "  recommended for 2D" : "");
        }
        int current = prefs.getInt(for3d ? KEY_RES_3D : KEY_RES_2D, for3d ? DEFAULT_RES_3D : DEFAULT_RES_2D);
        new AlertDialog.Builder(this)
                .setTitle(for3d ? "Resolution with the glasses" : "Resolution in Thor 2D")
                .setSingleChoiceItems(labels, Math.min(current, MAX_RES_CHOICE),
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                d.dismiss();
                                setModeResolution(for3d, which);
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Saves the choice; if that mode is active right now, writes it to Azahar too. */
    private void setModeResolution(boolean for3d, int factor) {
        prefs.edit().putInt(for3d ? KEY_RES_3D : KEY_RES_2D, factor).putInt(KEY_PERF_PRESET, -1).apply();
        refreshButtons();
        String label = Screens.resolutionLabel(factor);
        String which = for3d ? "Glasses" : "Thor 2D";
        AzaharConfig.Mode mode = currentMode();
        boolean active = mode == (for3d ? AzaharConfig.Mode.MODE_3D : AzaharConfig.Mode.MODE_2D);
        if (!active || !hasFolderAccess()) {
            status(which + " resolution set to " + label + ". It's used next time you switch to "
                    + (for3d ? "the glasses." : "2D."), GOOD);
            return;
        }
        try {
            ContentResolver cr = getContentResolver();
            Uri ini = SafFiles.findConfigIni(cr, treeUri());
            if (ini == null) return;
            String before = SafFiles.read(cr, ini);
            backup(before);
            AzaharConfig cfg = new AzaharConfig(before);
            cfg.setResolution(factor);
            SafFiles.write(cr, ini, cfg.toText());
            status(which + " resolution set to " + label + ". It's used next time a game starts.", GOOD);
        } catch (Exception e) {
            status("Couldn't save the resolution: " + e.getMessage(), BAD);
        }
    }

    // ---- games with their own screen settings --------------------------------------------

    private void refreshOverrideCount() {
        if (!hasFolderAccess()) return;
        final Uri tree = treeUri();
        final ContentResolver cr = getContentResolver();
        new Thread(new Runnable() {
            @Override public void run() {
                final int n = countPerGameOverrides(cr, tree);
                ui.post(new Runnable() {
                    @Override public void run() {
                        overrideCount = n;
                        refreshButtons();
                    }
                });
            }
        }, "override-count").start();
    }

    private void confirmFixGames() {
        new AlertDialog.Builder(this)
                .setTitle("Make games follow 3D/2D?")
                .setMessage(overrideCount + (overrideCount == 1 ? " game has" : " games have")
                        + " its own screen and 3D settings (Azahar > Application Settings), which "
                        + "beat the 3D/2D switch, including when opened from iiSU.\n\nThis removes just "
                        + "those screen/3D settings from the game files. Everything else in them (like "
                        + "resolution or cheats) stays. A copy of each file is kept inside this app first.")
                .setPositiveButton("Fix them", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { fixGames(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void fixGames() {
        if (!hasFolderAccess()) return;
        ContentResolver cr = getContentResolver();
        int fixed = 0;
        File backupDir = new File(getFilesDir(), "per-game-backup");
        backupDir.mkdirs();
        for (Uri u : SafFiles.findPerGameInis(cr, treeUri())) {
            try {
                String text = SafFiles.read(cr, u);
                if (!AzaharConfig.overridesModeKeys(text)) continue;
                String id = DocumentsContract.getDocumentId(u);
                String name = id.substring(id.lastIndexOf('/') + 1);
                File copy = new File(backupDir, name);
                if (!copy.exists()) writeFile(copy, text);
                AzaharConfig cfg = new AzaharConfig(text);
                if (cfg.removeModeOverrides() > 0) {
                    SafFiles.write(cr, u, cfg.toText());
                    fixed++;
                }
            } catch (Exception ignored) {
            }
        }
        overrideCount = countPerGameOverrides(cr, treeUri());
        refreshButtons();
        status(fixed == 0 ? "Nothing needed fixing."
                : "Done: " + fixed + (fixed == 1 ? " game now follows" : " games now follow")
                + " the 3D/2D switch.", overrideCount == 0 ? GOOD : WARN);
    }

    private static int countPerGameOverrides(ContentResolver cr, Uri tree) {
        int n = 0;
        for (Uri u : SafFiles.findPerGameInis(cr, tree)) {
            try {
                if (AzaharConfig.overridesModeKeys(SafFiles.read(cr, u))) n++;
            } catch (Exception ignored) {
            }
        }
        return n;
    }

    /** Keeps the very first original (config-original.ini) and the one before the latest change. */
    private void backup(String text) {
        try {
            File first = new File(getFilesDir(), "config-original.ini");
            if (!first.exists()) writeFile(first, text);
            writeFile(new File(getFilesDir(), "config-before-last-switch.ini"), text);
        } catch (Exception ignored) {
        }
    }

    private static void writeFile(File f, String text) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    // ---- opening Azahar / screens -----------------------------------------------------------

    private void openAzahar() {
        Intent launch = null;
        for (String pkg : AZAHAR_PACKAGES) {
            launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) break;
        }
        if (launch == null) {
            status("Couldn't find Azahar on this device.", BAD);
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(launch, opts.toBundle());
        } catch (Exception e) {
            status("Couldn't open Azahar: " + e.getMessage(), BAD);
        }
    }

    private interface DisplayCallback {
        void onDisplay(Display display);
    }

    /**
     * Finds the Thor's lower screen. Uses the saved choice when it's connected, picks
     * automatically when there's only one candidate, otherwise asks once and remembers.
     */
    private void chooseLowerScreen(final DisplayCallback then, boolean forceAsk) {
        final List<Display> candidates = lowerScreenCandidates();
        String savedName = prefs.getString(KEY_LOWER_NAME, null);
        int savedId = prefs.getInt(KEY_LOWER_ID, -1);

        if (!forceAsk && savedName != null) {
            Display byName = null;
            for (Display d : candidates) {
                if (savedName.equals(d.getName())) {
                    if (byName == null || d.getDisplayId() == savedId) byName = d;
                }
            }
            if (byName != null) {
                if (then != null) then.onDisplay(byName);
                return;
            }
        }
        if (candidates.isEmpty()) {
            if (forceAsk) status("No other screens found. Is the lower screen turned on?", WARN);
            if (then != null) then.onDisplay(null);
            return;
        }
        if (candidates.size() == 1) {
            remember(candidates.get(0));
            if (forceAsk) status("Lower screen set to " + candidates.get(0).getName() + ".", GOOD);
            if (then != null) then.onDisplay(candidates.get(0));
            return;
        }

        String[] labels = new String[candidates.size()];
        for (int i = 0; i < labels.length; i++) {
            Display d = candidates.get(i);
            Display.Mode m = d.getMode();
            labels[i] = d.getName() + "  (" + m.getPhysicalWidth() + " x " + m.getPhysicalHeight() + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle("Which one is the Thor's lower screen?")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        Display d = candidates.get(which);
                        remember(d);
                        status("Lower screen set to " + d.getName() + ".", GOOD);
                        if (then != null) then.onDisplay(d);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void remember(Display d) {
        prefs.edit()
                .putString(KEY_LOWER_NAME, d.getName())
                .putInt(KEY_LOWER_ID, d.getDisplayId())
                .apply();
        refreshButtons();
    }

    /**
     * Screens that could be the Thor's lower screen: every other screen that isn't glasses- or
     * TV-sized. Falls back to all other screens if that would leave nothing to choose from.
     */
    private List<Display> lowerScreenCandidates() {
        List<Display> all = otherScreens();
        List<Display> handheld = new ArrayList<>();
        for (Display d : all) {
            Display.Mode m = d.getMode();
            if (Screens.isHandheldSize(m.getPhysicalWidth(), m.getPhysicalHeight())) handheld.add(d);
        }
        return handheld.isEmpty() ? all : handheld;
    }

    /** Every usable screen except the main one (the Thor's top screen). */
    private List<Display> otherScreens() {
        List<Display> out = new ArrayList<>();
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY) continue;
            if (!d.isValid()) continue;
            if ((d.getFlags() & Display.FLAG_PRIVATE) != 0) continue;
            if ("HiddenDisplay".equals(d.getName())) continue; // Azahar's own off-screen surface
            out.add(d);
        }
        return out;
    }

    // ---- updates ----------------------------------------------------------------------------

    private String installedVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    private boolean manualCheck;

    private void checkForUpdate(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastUpdateCheck < UPDATE_CHECK_INTERVAL_MS) {
            showUpdateState();
            return;
        }
        lastUpdateCheck = now;
        updateCheckNote = "checking for updates…";
        showUpdateState();
        new Thread(new Runnable() {
            @Override public void run() {
                Updater.Release found = null;
                String note;
                String error = null;
                try {
                    Updater.Release r = Updater.fetchLatest();
                    if (r != null && Updater.compareVersions(r.version, installedVersion()) > 0) {
                        found = r;
                        note = "update available";
                    } else {
                        note = "up to date";
                    }
                } catch (Exception e) {
                    note = "couldn't check for updates";
                    error = e.getMessage();
                    lastUpdateCheck = 0; // try again next time the app opens
                }
                final Updater.Release result = found;
                final String finalNote = note;
                final String finalError = error;
                ui.post(new Runnable() {
                    @Override public void run() {
                        availableUpdate = result;
                        updateCheckNote = finalNote;
                        showUpdateState();
                        if (finalError != null) {
                            if (manualCheck) {
                                status("Couldn't check for updates (" + finalError + ").", WARN);
                            }
                        } else if (manualCheck) {
                            status(result == null ? "You're on the latest version." : "Update found.", GOOD);
                        }
                        manualCheck = false;
                    }
                });
            }
        }, "update-check").start();
    }

    private void showUpdateState() {
        if (versionLine != null) {
            String v = "v" + installedVersion();
            versionLine.setText(updateCheckNote.isEmpty() ? v : v + " · " + updateCheckNote);
        }
        for (TextView bar : updateBars) {
            if (availableUpdate != null && !downloading) {
                bar.setText(showingSettings
                        ? "Update to v" + availableUpdate.version + " available. Press to install."
                        : "Update v" + availableUpdate.version);
                bar.setVisibility(View.VISIBLE);
            } else if (!downloading) {
                bar.setVisibility(View.GONE);
            }
        }
    }

    private void setUpdateText(String s) {
        for (TextView bar : updateBars) bar.setText(s);
    }

    private void installUpdate() {
        final Updater.Release r = availableUpdate;
        if (r == null || downloading) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            status("Allow \"Azahar 3D Toggle\" to install unknown apps, then come back and press Update again.", WARN);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
            return;
        }
        downloading = true;
        setUpdateText("Downloading v" + r.version + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Updater.downloadAndInstall(MainActivity.this, r, new Updater.Progress() {
                        @Override public void onProgress(final int pct) {
                            ui.post(new Runnable() {
                                @Override public void run() {
                                    setUpdateText("Downloading v" + r.version + "… " + pct + "%");
                                }
                            });
                        }
                    });
                    ui.post(new Runnable() {
                        @Override public void run() { setUpdateText("Confirm the update on screen…"); }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        @Override public void run() {
                            downloading = false;
                            showUpdateState();
                            status("Update failed: " + e.getMessage(), BAD);
                        }
                    });
                }
            }
        }, "update-download").start();
    }

    /** Results from Android's installer come back here. */
    private void handleInstallStatus(Intent intent) {
        if (intent == null || !Updater.ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
        int code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(confirm);
                } catch (Exception e) {
                    status("Couldn't show the install screen: " + e.getMessage(), BAD);
                }
            }
            return;
        }
        downloading = false;
        if (code == PackageInstaller.STATUS_SUCCESS) {
            availableUpdate = null;
            status("Updated!", GOOD);
        } else {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            status("Update didn't install" + (msg == null ? "." : ": " + msg), BAD);
        }
        showUpdateState();
    }

    // ---- folder access ----------------------------------------------------------------------

    private Uri treeUri() {
        String s = prefs.getString(KEY_TREE, null);
        return s == null ? null : Uri.parse(s);
    }

    private boolean hasFolderAccess() {
        Uri tree = treeUri();
        if (tree == null) return false;
        for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(tree) && p.isReadPermission() && p.isWritePermission()) return true;
        }
        return false;
    }

    private void pickFolder() {
        status("Choose the folder Azahar uses (the one shown in Azahar > Options > Select User Folder), "
                + "then tap \"Use this folder\".", SUBTEXT);
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "primary:Azahar"));
        try {
            startActivityForResult(i, REQ_PICK_FOLDER);
        } catch (Exception e) {
            status("This device has no folder picker: " + e.getMessage(), BAD);
        }
    }

    private void pickGamesFolder() {
        status("Choose the folder with your 3DS games (subfolders are included), "
                + "then tap \"Use this folder\".", SUBTEXT);
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_PICK_GAMES);
        } catch (Exception e) {
            status("This device has no folder picker: " + e.getMessage(), BAD);
        }
    }

    private void soundsFolderMenu() {
        final String sf = prefs.getString(KEY_SOUNDS_FOLDER, null);
        if (sf == null) {
            pickSoundsFolder();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Sounds folder")
                .setMessage(prettyFolder(Uri.parse(sf)) + "\n\nA sound file plays when its name matches "
                        + "the game's file name, the game's title or its title ID (e.g. \"Super Mario "
                        + "3D Land.mp3\"), or when it sits in a folder named after the game. Games "
                        + "without one play their own 3DS jingle.")
                .setPositiveButton("Choose another", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { pickSoundsFolder(); }
                })
                .setNeutralButton("Stop using it", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        prefs.edit().remove(KEY_SOUNDS_FOLDER).apply();
                        folderSounds = new HashMap<>();
                        refreshButtons();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickSoundsFolder() {
        status("Choose the folder with your game sound files (subfolders are included).", SUBTEXT);
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_PICK_SOUNDS);
        } catch (Exception e) {
            status("This device has no folder picker: " + e.getMessage(), BAD);
        }
    }

    private void confirmRemoveFolder(final Uri folder) {
        new AlertDialog.Builder(this)
                .setTitle("Remove this games folder?")
                .setMessage(prettyFolder(folder) + "\n\nThe games stay on your device; they just "
                        + "won't show here.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Set<String> set = new HashSet<>(prefs.getStringSet(KEY_GAME_FOLDERS,
                                new HashSet<String>()));
                        set.remove(folder.toString());
                        prefs.edit().putStringSet(KEY_GAME_FOLDERS, set).apply();
                        if (!folder.equals(treeUri())) {
                            try {
                                getContentResolver().releasePersistableUriPermission(folder,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (Exception ignored) {
                            }
                        }
                        refreshButtons();
                        rescan();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_REPLAY || requestCode == REQ_REPLAY_GAME) {
            if (resultCode == RESULT_OK && data != null) {
                ReplayService.start(this, resultCode, data,
                        pendingReplayGame != null && requestCode == REQ_REPLAY_GAME ? pendingReplayGame.name : null);
                status("Instant Replay is on.", GOOD);
            } else {
                status("Screen recording wasn't allowed, so Replay is off for now.", WARN);
            }
            if (requestCode == REQ_REPLAY_GAME && pendingReplayGame != null) {
                final GameLibrary.Game g = pendingReplayGame;
                final int how = pendingReplayHow;
                pendingReplayGame = null;
                skipReplayGate = true;
                ui.postDelayed(new Runnable() { @Override public void run() { launchGame(g, how); } }, 300);
            } else if (showingSettings) {
                ui.postDelayed(new Runnable() { @Override public void run() { buildUi(); } }, 500);
            }
            return;
        }
        if (requestCode == REQ_PICK_IISU) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) {
                status("No folder chosen, so iiSU wasn't changed.", WARN);
                return;
            }
            Uri tree = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            prefs.edit().putString(KEY_IISU_TREE, tree.toString()).apply();
            finishIisu(tree);
            return;
        }
        if (requestCode != REQ_PICK_FOLDER && requestCode != REQ_PICK_GAMES
                && requestCode != REQ_PICK_SOUNDS && requestCode != REQ_PICK_GAME_SOUND) return;
        if (requestCode == REQ_PICK_GAME_SOUND && (resultCode != RESULT_OK || data == null)) {
            GameLibrary.Game g = pendingSoundGame;
            pendingSoundGame = null;
            if (g != null) openGameMenu(g);
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            status("No folder chosen.", WARN);
            return;
        }
        Uri tree = data.getData();
        if (requestCode == REQ_PICK_GAME_SOUND) {
            GameLibrary.Game g = pendingSoundGame;
            pendingSoundGame = null;
            if (g == null) return;
            try {
                getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // Some pickers don't offer lasting access; it still works until the app restarts.
            }
            GameProfiles.Profile prof = GameProfiles.get(this, g);
            prof.sound = tree.toString();
            GameProfiles.put(this, g, prof);
            status("Sound set for " + g.name + ".", GOOD);
            openGameMenu(g);
            return;
        }
        if (requestCode == REQ_PICK_SOUNDS) {
            try {
                getContentResolver().takePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                status("Android didn't allow access to that folder: " + e.getMessage(), BAD);
                return;
            }
            prefs.edit().putString(KEY_SOUNDS_FOLDER, tree.toString()).apply();
            status("Sounds folder set to " + prettyFolder(tree) + ". Matching sounds to games…", GOOD);
            refreshButtons();
            scanning = false;
            rescan();
            return;
        }
        if (requestCode == REQ_PICK_GAMES) {
            try {
                getContentResolver().takePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception e) {
                status("Android didn't allow access to that folder: " + e.getMessage(), BAD);
                return;
            }
            Set<String> set = new HashSet<>(prefs.getStringSet(KEY_GAME_FOLDERS, new HashSet<String>()));
            set.add(tree.toString());
            prefs.edit().putStringSet(KEY_GAME_FOLDERS, set).apply();
            status("Games folder added: " + prettyFolder(tree) + ". Looking for games…", GOOD);
            refreshButtons();
            rescan();
            return;
        }
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            status("Android didn't allow access to that folder: " + e.getMessage(), BAD);
            return;
        }
        if (SafFiles.findConfigIni(getContentResolver(), tree) == null) {
            status("That folder doesn't have Azahar's config/config.ini. Pick the folder Azahar uses.", BAD);
            return;
        }
        prefs.edit().putString(KEY_TREE, tree.toString()).apply();
        status("Azahar folder set to " + prettyFolder(tree) + ".", GOOD);
        refresh();
        refreshOverrideCount();
    }

    private static String prettyFolder(Uri tree) {
        try {
            String id = DocumentsContract.getTreeDocumentId(tree);
            int colon = id.indexOf(':');
            String path = colon >= 0 ? id.substring(colon + 1) : id;
            return path.isEmpty() ? "Internal storage" : path;
        } catch (Exception e) {
            return tree.getLastPathSegment();
        }
    }

    // ---- little drawings for the glasses choices --------------------------------------------

    /** Draws what the glasses will show: a dark frame with the 3DS screens in it. */
    static final class Preview extends View {
        static final int FULL = 0;
        static final int BOTH = 1;
        static final int STEREO = 2;
        static final int FLAT = 3;

        private final int kind;
        private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint top = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bottom = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

        Preview(Context c, int kind) {
            super(c);
            this.kind = kind;
            frame.setColor(0xFF05060A);
            top.setColor(ACCENT_3D);
            bottom.setColor(ACCENT_2D);
            label.setColor(BG);
            label.setTextAlign(Paint.Align.CENTER);
            label.setFakeBoldText(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            // Glasses view: 16:9, centred
            float fw = Math.min(w, h * 16f / 9f);
            float fh = fw * 9f / 16f;
            float fx = (w - fw) / 2f;
            float fy = (h - fh) / 2f;
            float r = fh * 0.12f;
            canvas.drawRoundRect(new RectF(fx, fy, fx + fw, fy + fh), r, r, frame);
            float pad = fh * 0.08f;
            RectF area = new RectF(fx + pad, fy + pad, fx + fw - pad, fy + fh - pad);
            label.setTextSize(fh * 0.16f);

            if (kind == FULL || kind == FLAT) {
                drawScreen(canvas, fit(area, 400, 240), top, kind == FLAT ? "" : "TOP");
            } else if (kind == BOTH) {
                // Azahar's Large Screen: top screen 4x the size of the bottom one, bottom at the right
                float scale = Math.min(area.width() / (400 * 4f + 320), area.height() / (240 * 4f));
                float tw = 400 * 4f * scale;
                float th = 240 * 4f * scale;
                float bw = 320 * scale;
                float bh = 240 * scale;
                float x0 = area.left + (area.width() - tw - bw) / 2f;
                float y0 = area.top + (area.height() - th) / 2f;
                drawScreen(canvas, new RectF(x0, y0, x0 + tw, y0 + th), top, "TOP");
                drawScreen(canvas, new RectF(x0 + tw, y0 + th - bh, x0 + tw + bw, y0 + th), bottom, "");
            } else if (kind == STEREO) {
                float half = area.width() / 2f;
                RectF left = new RectF(area.left, area.top, area.left + half - pad / 2, area.bottom);
                RectF right = new RectF(area.left + half + pad / 2, area.top, area.right, area.bottom);
                drawScreen(canvas, fit(left, 400, 240), top, "L");
                drawScreen(canvas, fit(right, 400, 240), top, "R");
            }
        }

        private void drawScreen(Canvas canvas, RectF rect, Paint p, String text) {
            float r = rect.height() * 0.08f;
            canvas.drawRoundRect(rect, r, r, p);
            if (!text.isEmpty()) {
                canvas.drawText(text, rect.centerX(), rect.centerY() + label.getTextSize() * 0.35f, label);
            }
        }

        private static RectF fit(RectF area, float w, float h) {
            float s = Math.min(area.width() / w, area.height() / h);
            float rw = w * s;
            float rh = h * s;
            float x = area.left + (area.width() - rw) / 2f;
            float y = area.top + (area.height() - rh) / 2f;
            return new RectF(x, y, x + rw, y + rh);
        }
    }
}
