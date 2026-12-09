package dev.mmrock9.azahar3dtoggle;

import android.app.Activity;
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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * One screen: "Azahar 3D" / "Azahar 2D" buttons, a 3D depth slider, and an update bar.
 * Works with the Thor's controls: D-pad / stick to move, A to choose, B to leave.
 */
public class MainActivity extends Activity {

    /** Tried in order: the Azahar 3D+ mod first, then official Azahar. */
    private static final String[] AZAHAR_PACKAGES = {
            "org.azahar_emu.azahar.plus3d", // Azahar 3D+ (3D toggle/depth hotkeys)
            "org.azahar_emu.azahar",     // GitHub "vanilla" build
            "io.github.lime3ds.android"  // Google Play build
    };

    private static final int REQ_PICK_FOLDER = 1;
    private static final String PREFS = "toggle";
    private static final String KEY_TREE = "tree_uri";
    private static final String KEY_AUTO_OPEN = "auto_open";
    private static final String KEY_LOWER_NAME = "lower_screen_name";
    private static final String KEY_LOWER_ID = "lower_screen_id";
    private static final String KEY_DEPTH = "depth";
    private static final String KEY_LOWER_W = "lower_screen_w";
    private static final String KEY_LOWER_H = "lower_screen_h";
    private static final String KEY_SWAP_HINT = "swap_hint_shown";
    private static final String KEY_RES_3D = "resolution_3d";
    private static final String KEY_RES_2D = "resolution_2d";
    private static final int DEFAULT_RES_3D = 3;
    private static final int DEFAULT_RES_2D = 4;
    private static final int MAX_RES_CHOICE = 6;
    private static final int DEFAULT_DEPTH = 100;
    private static final long UPDATE_CHECK_INTERVAL_MS = 30 * 60 * 1000L;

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

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int pendingMode = -1; // 1 = 3D, 0 = 2D, chosen before a folder was picked
    private boolean downloading;
    private boolean ignoreSeek;
    private boolean depthSavePending;

    private TextView versionLine;
    private TextView modeLine;
    private View card3d;
    private View card2d;
    private TextView badge3d;
    private TextView badge2d;
    private SeekBar depthBar;
    private TextView depthValue;
    private TextView autoOpenButton;
    private TextView folderButton;
    private TextView lowerButton;
    private TextView updateBar;
    private TextView res3dButton;
    private TextView res2dButton;
    private TextView fixGamesButton;
    private TextView statusLine;
    private CharSequence lastStatus;
    private int lastStatusColor = SUBTEXT;

    private final Runnable saveDepthSoon = new Runnable() {
        @Override public void run() {
            depthSavePending = false;
            saveDepth(depthBar.getProgress());
        }
    };

    // ---- lifecycle --------------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        buildUi();
        handleInstallStatus(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleInstallStatus(intent);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        buildUi(); // e.g. moved between the Thor's wide top screen and near-square lower screen
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        checkForUpdate(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (depthSavePending) {
            ui.removeCallbacks(saveDepthSoon);
            depthSavePending = false;
            saveDepth(depthBar.getProgress());
        }
    }

    // ---- UI ---------------------------------------------------------------------------------

    private void buildUi() {
        Configuration cfg = getResources().getConfiguration();
        boolean wide = cfg.screenWidthDp >= cfg.screenHeightDp * 1.25f;
        int gap = dp(6);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(22), dp(12), dp(22), dp(12));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.BOTTOM);
        titleRow.addView(text("Azahar 3D Toggle", 22, TEXT, true), wrap());
        versionLine = text("", 13, SUBTEXT, false);
        versionLine.setPadding(dp(10), dp(4), dp(10), dp(6));
        versionLine.setFocusable(true);
        versionLine.setClickable(true);
        versionLine.setBackground(focusOnlyBackground());
        versionLine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                manualCheck = true;
                checkForUpdate(true);
            }
        });
        titleRow.addView(versionLine, wrap());
        root.addView(titleRow, wrap());

        modeLine = text("", 14, SUBTEXT, false);
        modeLine.setPadding(0, dp(2), 0, dp(8));
        root.addView(modeLine, wrap());

        // Mode cards
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        card3d = modeCard("3D", "Azahar 3D", "Top screen in your glasses\nTouch screen on the Thor", ACCENT_3D);
        badge3d = (TextView) card3d.getTag();
        card2d = modeCard("2D", "Azahar 2D", "Normal Thor dual-screen play\nNo glasses needed", ACCENT_2D);
        badge2d = (TextView) card2d.getTag();
        card3d.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseMode(true); }
        });
        card2d.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseMode(false); }
        });
        LinearLayout.LayoutParams cp = wide
                ? new LinearLayout.LayoutParams(0, dp(118), 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112));
        cp.setMargins(gap, gap, gap, gap);
        cards.addView(card3d, cp);
        cards.addView(card2d, new LinearLayout.LayoutParams(cp));
        root.addView(cards, matchWrap());

        // Depth row
        LinearLayout depthRow = new LinearLayout(this);
        depthRow.setOrientation(LinearLayout.HORIZONTAL);
        depthRow.setGravity(Gravity.CENTER_VERTICAL);
        depthRow.setPadding(dp(14), dp(4), dp(6), dp(4));
        depthRow.setBackground(shape(CARD, BORDER, 1));
        TextView depthLabel = text("3D depth", 15, TEXT, true);
        depthRow.addView(depthLabel, wrap());

        depthBar = new SeekBar(this);
        depthBar.setMax(AzaharConfig.DEPTH_MAX);
        depthBar.setKeyProgressIncrement(5);
        depthBar.setProgressTintList(ColorStateList.valueOf(ACCENT_3D));
        depthBar.setThumbTintList(ColorStateList.valueOf(ACCENT_3D));
        depthBar.setProgressBackgroundTintList(ColorStateList.valueOf(BORDER));
        depthBar.setPadding(dp(18), dp(10), dp(18), dp(10));
        depthBar.setBackground(focusOnlyBackground());
        depthBar.setFocusable(true);
        depthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                depthValue.setText(value + "%");
                if (fromUser && !ignoreSeek) {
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
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sp.setMargins(dp(8), 0, dp(8), 0);
        depthRow.addView(depthBar, sp);

        depthValue = smallButton("100%");
        depthValue.setTextSize(16);
        depthValue.setTypeface(Typeface.DEFAULT_BOLD);
        depthValue.setMinWidth(dp(76));
        depthValue.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { typeDepth(); }
        });
        depthRow.addView(depthValue, wrap());
        LinearLayout.LayoutParams dpParams = matchWrap();
        dpParams.setMargins(gap, gap / 2, gap, gap);
        root.addView(depthRow, dpParams);

        // Resolution row
        LinearLayout resRow = new LinearLayout(this);
        resRow.setOrientation(LinearLayout.HORIZONTAL);
        resRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView resLabel = text("Resolution", 15, TEXT, true);
        resLabel.setPadding(dp(14), 0, dp(4), 0);
        resRow.addView(resLabel, wrap());
        res3dButton = smallButton("");
        res3dButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseResolution(true); }
        });
        res2dButton = smallButton("");
        res2dButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseResolution(false); }
        });
        for (TextView b : new TextView[] {res3dButton, res2dButton}) {
            LinearLayout.LayoutParams rp =
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rp.setMargins(gap, 0, gap, 0);
            resRow.addView(b, rp);
        }
        LinearLayout.LayoutParams resParams = matchWrap();
        resParams.setMargins(0, 0, 0, gap / 2);
        root.addView(resRow, resParams);

        // Small buttons
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        autoOpenButton = smallButton("");
        autoOpenButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean now = !prefs.getBoolean(KEY_AUTO_OPEN, true);
                prefs.edit().putBoolean(KEY_AUTO_OPEN, now).apply();
                refreshButtons();
            }
        });
        TextView openNow = smallButton("Open Azahar");
        openNow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                launchAzahar(currentMode() == AzaharConfig.Mode.MODE_3D);
            }
        });
        folderButton = smallButton("");
        folderButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickFolder(); }
        });
        lowerButton = smallButton("");
        lowerButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseLowerScreen(null, true); }
        });
        for (TextView b : new TextView[] {autoOpenButton, openNow, folderButton, lowerButton}) {
            LinearLayout.LayoutParams bp = wide
                    ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f) // equal heights
                    : matchWrap();
            bp.setMargins(gap, gap / 2, gap, gap / 2);
            row.addView(b, bp);
        }
        root.addView(row, matchWrap());

        // Shown when some games have their own screen settings
        fixGamesButton = smallButton("");
        fixGamesButton.setTextColor(BG);
        fixGamesButton.setTypeface(Typeface.DEFAULT_BOLD);
        fixGamesButton.setBackground(cardBackgroundFilled(WARN));
        fixGamesButton.setVisibility(View.GONE);
        fixGamesButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmFixGames(); }
        });
        LinearLayout.LayoutParams fp = matchWrap();
        fp.setMargins(gap, gap, gap, 0);
        root.addView(fixGamesButton, fp);

        // Update bar (hidden unless there's an update)
        updateBar = smallButton("");
        updateBar.setTextColor(BG);
        updateBar.setTypeface(Typeface.DEFAULT_BOLD);
        updateBar.setBackground(cardBackgroundFilled(GOOD));
        updateBar.setVisibility(View.GONE);
        updateBar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { installUpdate(); }
        });
        LinearLayout.LayoutParams up = matchWrap();
        up.setMargins(gap, gap, gap, 0);
        root.addView(updateBar, up);

        statusLine = text("", 13, SUBTEXT, false);
        statusLine.setGravity(Gravity.CENTER);
        statusLine.setPadding(dp(8), dp(8), dp(8), 0);
        root.addView(statusLine, matchWrap());
        if (lastStatus != null) status(lastStatus, lastStatusColor);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
        showUpdateState();
    }

    /** A big focusable card. The "ACTIVE" badge is stored in the view's tag. */
    private View modeCard(String glyph, String titleText, String desc, int accent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setFocusable(true);
        card.setClickable(true);
        card.setPadding(dp(12), dp(6), dp(12), dp(8));

        TextView badge = text("ACTIVE", 10, BG, true);
        badge.setLetterSpacing(0.12f);
        badge.setPadding(dp(8), dp(1), dp(8), dp(1));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(accent);
        pill.setCornerRadius(dp(10));
        badge.setBackground(pill);
        badge.setVisibility(View.INVISIBLE);
        card.addView(badge, wrap());

        card.addView(text(glyph, 27, accent, true), wrap());
        card.addView(text(titleText, 17, TEXT, true), wrap());
        TextView d = text(desc, 12, SUBTEXT, false);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, dp(2), 0, 0);
        card.addView(d, wrap());

        card.setTag(badge);
        return card;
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
        if (statusLine != null) {
            statusLine.setText(msg);
            statusLine.setTextColor(color);
        }
    }

    // ---- state ------------------------------------------------------------------------------

    private void refresh() {
        AzaharConfig cfg = readConfig();
        AzaharConfig.Mode mode = cfg == null ? null : cfg.mode();
        boolean is3d = mode == AzaharConfig.Mode.MODE_3D;
        boolean is2d = mode == AzaharConfig.Mode.MODE_2D;

        if (!hasFolderAccess()) {
            modeLine.setText("First, choose your Azahar folder");
        } else if (mode == null) {
            modeLine.setText("Couldn't read Azahar's settings file");
        } else if (is3d) {
            modeLine.setText("Azahar is set to 3D");
        } else if (is2d) {
            modeLine.setText("Azahar is set to 2D");
        } else {
            modeLine.setText("Azahar has a mix of settings. Pick a mode to tidy it up.");
        }

        card3d.setBackground(cardBackground(is3d ? ACCENT_3D : BORDER, is3d ? 3 : 2));
        card2d.setBackground(cardBackground(is2d ? ACCENT_2D : BORDER, is2d ? 3 : 2));
        badge3d.setVisibility(is3d ? View.VISIBLE : View.INVISIBLE);
        badge2d.setVisibility(is2d ? View.VISIBLE : View.INVISIBLE);

        // Depth: Azahar's own value wins when it's set; otherwise the last value chosen here.
        int depth = prefs.getInt(KEY_DEPTH, DEFAULT_DEPTH);
        if (cfg != null && cfg.depth() > 0) depth = cfg.depth();
        prefs.edit().putInt(KEY_DEPTH, depth).apply();
        if (!depthSavePending) setDepthUi(depth);

        refreshButtons();

        if (lastStatus == null) {
            status("Close Azahar before switching (swipe it away in Recents) so it picks up the change.",
                    SUBTEXT);
        }
        View focus = getCurrentFocus();
        if (focus == null) (is2d ? card2d : card3d).requestFocus();
    }

    private void setDepthUi(int depth) {
        ignoreSeek = true;
        depthBar.setProgress(depth);
        ignoreSeek = false;
        depthValue.setText(depth + "%");
    }

    private void refreshButtons() {
        autoOpenButton.setText("Auto-open: " + (prefs.getBoolean(KEY_AUTO_OPEN, true) ? "ON" : "OFF"));
        Uri tree = treeUri();
        folderButton.setText("Folder: " + (tree == null ? "Not set" : prettyFolder(tree)));
        String lower = prefs.getString(KEY_LOWER_NAME, null);
        lowerButton.setText("Lower screen: " + (lower == null ? "Auto" : lower));
        res3dButton.setText("3D: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D)));
        res2dButton.setText("2D: " + Screens.resolutionLabel(prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D)));
        if (overrideCount > 0) {
            fixGamesButton.setText("Make " + overrideCount + (overrideCount == 1 ? " game" : " games")
                    + " follow 3D/2D (they have their own screen settings)");
            fixGamesButton.setVisibility(View.VISIBLE);
        } else {
            fixGamesButton.setVisibility(View.GONE);
        }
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

    // ---- depth ------------------------------------------------------------------------------

    private void typeDepth() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(3)});
        input.setText(String.valueOf(depthBar.getProgress()));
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
                    @Override public void onClick(DialogInterface d, int w) { applyTypedDepth(input); }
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
        setDepthUi(v);
        saveDepth(v);
    }

    /** Remembers the depth and writes it to Azahar right away (used the next time Azahar starts). */
    private void saveDepth(int depth) {
        depth = AzaharConfig.clampDepth(depth);
        prefs.edit().putInt(KEY_DEPTH, depth).apply();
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
            status("3D depth set to " + depth + "%" + (depth == 0 ? " (no 3D effect)." : "."), GOOD);
        } catch (Exception e) {
            status("Couldn't save the depth: " + e.getMessage(), BAD);
        }
    }

    // ---- switching --------------------------------------------------------------------------

    private void chooseMode(boolean want3d) {
        if (!hasFolderAccess()) {
            pendingMode = want3d ? 1 : 0;
            pickFolder();
            return;
        }
        ui.removeCallbacks(saveDepthSoon);
        depthSavePending = false;
        ContentResolver cr = getContentResolver();
        Uri tree = treeUri();
        try {
            Uri ini = SafFiles.findConfigIni(cr, tree);
            if (ini == null) {
                status("Couldn't find config/config.ini in " + prettyFolder(tree)
                        + ". Choose the folder Azahar uses (Azahar > Options > Select User Folder).", BAD);
                return;
            }
            String before = SafFiles.read(cr, ini);
            backup(before);

            int depth = depthBar.getProgress();
            AzaharConfig cfg = new AzaharConfig(before);
            int resolution = want3d
                    ? prefs.getInt(KEY_RES_3D, DEFAULT_RES_3D)
                    : prefs.getInt(KEY_RES_2D, DEFAULT_RES_2D);
            if (want3d) {
                int[] size = lowerScreenSize();
                cfg.apply3D(depth, size[0], size[1]);
            } else {
                cfg.apply2D();
            }
            cfg.setResolution(resolution);
            String after = cfg.toText();
            if (!after.equals(before)) SafFiles.write(cr, ini, after);
            prefs.edit().putInt(KEY_DEPTH, depth).apply();

            AzaharConfig.Mode check = new AzaharConfig(SafFiles.read(cr, ini)).mode();
            boolean ok = check == (want3d ? AzaharConfig.Mode.MODE_3D : AzaharConfig.Mode.MODE_2D);
            if (!ok) {
                status("Saved, but the file didn't read back as expected. Try again with Azahar closed.", BAD);
                refresh();
                return;
            }

            int overridden = countPerGameOverrides(cr, tree);
            overrideCount = overridden;
            String res = Screens.resolutionLabel(resolution);
            String msg = want3d
                    ? "Azahar 3D is on (" + depth + "% depth, " + res + " resolution). Put the glasses in 3D (double-press R1) before you start a game."
                    : "Azahar 2D is on (" + res + " resolution). Normal Thor play.";
            if (!prefs.getBoolean(KEY_SWAP_HINT, false)) {
                prefs.edit().putBoolean(KEY_SWAP_HINT, true).apply();
                msg += "\nIf the screens start backwards, press Swap Screens once in Azahar. "
                        + "After that, switching between 3D and 2D never needs it.";
            }
            if (overridden > 0) {
                msg += "\nHeads up: " + overridden + (overridden == 1 ? " game has" : " games have")
                        + " its own screen settings and won't follow this switch. Use the yellow button to fix that.";
                status(msg, WARN);
            } else {
                status(msg, GOOD);
            }
            refresh();

            if (prefs.getBoolean(KEY_AUTO_OPEN, true)) launchAzahar(want3d);
        } catch (Exception e) {
            status("Couldn't change Azahar's settings: " + e.getMessage(), BAD);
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
                .setTitle(for3d ? "Resolution in 3D mode" : "Resolution in 2D mode")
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
        prefs.edit().putInt(for3d ? KEY_RES_3D : KEY_RES_2D, factor).apply();
        refreshButtons();
        String label = Screens.resolutionLabel(factor);
        AzaharConfig.Mode mode = currentMode();
        boolean active = mode == (for3d ? AzaharConfig.Mode.MODE_3D : AzaharConfig.Mode.MODE_2D);
        if (!active || !hasFolderAccess()) {
            status((for3d ? "3D" : "2D") + " resolution set to " + label
                    + ". It's applied when you switch to " + (for3d ? "3D." : "2D."), GOOD);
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
            status((for3d ? "3D" : "2D") + " resolution set to " + label
                    + ". Close and reopen Azahar to see it.", GOOD);
        } catch (Exception e) {
            status("Couldn't save the resolution: " + e.getMessage(), BAD);
        }
    }

    // ---- games with their own screen settings --------------------------------------------

    private void confirmFixGames() {
        new AlertDialog.Builder(this)
                .setTitle("Make games follow 3D/2D?")
                .setMessage(overrideCount + (overrideCount == 1 ? " game has" : " games have")
                        + " its own screen and 3D settings (Azahar > Application Settings), which "
                        + "beat the 3D/2D switch.\n\nThis removes just those screen/3D settings from "
                        + "the game files. Everything else in them (like resolution or cheats) stays. "
                        + "A copy of each file is kept inside this app first.")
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
                + " the 3D/2D switch. Close and reopen Azahar to see it.",
                overrideCount == 0 ? GOOD : WARN);
    }

    private int countPerGameOverrides(ContentResolver cr, Uri tree) {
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

    // ---- launching Azahar -------------------------------------------------------------------

    private void launchAzahar(boolean onLowerScreen) {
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
        final Intent intent = launch;
        if (onLowerScreen) {
            chooseLowerScreen(new DisplayCallback() {
                @Override public void onDisplay(Display display) {
                    if (display == null) {
                        status("Couldn't find the Thor's lower screen, so Azahar opened normally.", WARN);
                        startOn(intent, Display.DEFAULT_DISPLAY);
                    } else {
                        startOn(intent, display.getDisplayId());
                    }
                }
            }, false);
        } else {
            startOn(intent, Display.DEFAULT_DISPLAY);
        }
    }

    private void startOn(Intent intent, int displayId) {
        try {
            ActivityOptions opts = ActivityOptions.makeBasic();
            opts.setLaunchDisplayId(displayId);
            startActivity(intent, opts.toBundle());
        } catch (Exception e) {
            try {
                startActivity(intent);
                status("Android wouldn't open Azahar on that screen, so it opened on the main one.", WARN);
            } catch (Exception e2) {
                status("Couldn't open Azahar: " + e2.getMessage(), BAD);
            }
        }
    }

    private interface DisplayCallback {
        void onDisplay(Display display);
    }

    /**
     * Finds the Thor's lower screen. Uses the saved choice when it's connected, picks
     * automatically when there's only one other screen, otherwise asks once and remembers.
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
     * Pixel size of the Thor's lower screen, used to size the 3D layout. Uses the remembered
     * lower screen, or the only other screen if there's just one; otherwise the last size seen.
     */
    private int[] lowerScreenSize() {
        List<Display> candidates = otherScreens();
        String savedName = prefs.getString(KEY_LOWER_NAME, null);
        Display pick = null;
        for (Display d : candidates) {
            if (savedName != null && savedName.equals(d.getName())) pick = d;
        }
        if (pick == null && candidates.size() == 1) pick = candidates.get(0);
        if (pick != null) {
            Display.Mode m = pick.getMode();
            int w = m.getPhysicalWidth();
            int h = m.getPhysicalHeight();
            // A very wide screen is the glasses, not the Thor's lower screen.
            if (Math.max(w, h) <= 2000 && w > 0 && h > 0) {
                prefs.edit().putInt(KEY_LOWER_W, w).putInt(KEY_LOWER_H, h).apply();
                return new int[] {w, h};
            }
        }
        // AYN Thor lower screen: 3.92" 1240 x 1080
        return new int[] {prefs.getInt(KEY_LOWER_W, 1240), prefs.getInt(KEY_LOWER_H, 1080)};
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
                            status("Couldn't check for updates (" + finalError
                                    + "). Press the version number to try again.", WARN);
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
        if (versionLine == null) return;
        String v = "v" + installedVersion();
        versionLine.setText(updateCheckNote.isEmpty() ? v : v + " · " + updateCheckNote);
        if (availableUpdate != null && !downloading) {
            updateBar.setText("Update to v" + availableUpdate.version + " available. Press to install.");
            updateBar.setVisibility(View.VISIBLE);
        } else if (!downloading) {
            updateBar.setVisibility(View.GONE);
        }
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
        updateBar.setText("Downloading v" + r.version + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Updater.downloadAndInstall(MainActivity.this, r, new Updater.Progress() {
                        @Override public void onProgress(final int pct) {
                            ui.post(new Runnable() {
                                @Override public void run() {
                                    updateBar.setText("Downloading v" + r.version + "… " + pct + "%");
                                }
                            });
                        }
                    });
                    ui.post(new Runnable() {
                        @Override public void run() {
                            updateBar.setText("Confirm the update on screen…");
                        }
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_FOLDER) return;
        int wanted = pendingMode;
        pendingMode = -1;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            status("No folder chosen.", WARN);
            return;
        }
        Uri tree = data.getData();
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
        if (wanted != -1) chooseMode(wanted == 1);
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
}
