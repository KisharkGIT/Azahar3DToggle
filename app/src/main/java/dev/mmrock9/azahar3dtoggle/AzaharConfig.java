package dev.mmrock9.azahar3dtoggle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads and edits Azahar's config.ini as plain text.
 *
 * Only the lines this app cares about are touched; every other line, comment and
 * blank line is written back exactly as it was. Values and section names come from
 * Azahar 2127.1 (src/common/settings.h and src/android/.../jni/default_ini.h).
 *
 * This class has no Android dependencies so it can be unit-tested on a desktop JVM.
 */
public final class AzaharConfig {

    public enum Mode { MODE_3D, MODE_2D, CUSTOM }

    static final String RENDERER = "Renderer";
    static final String LAYOUT = "Layout";

    /** Render Stereoscopic 3D: 0 = off, 1 = both displays, 2 = primary only, 3 = secondary only. */
    static final String WHICH_DISPLAY = "render_3d_which_display";
    /** Stereoscopic 3D Mode: 2 = Side by Side Full Width (matches the Beast's Full SBS). */
    static final String STEREO_MODE = "render_3d";
    /** Depth, 0-255 (%). */
    static final String DEPTH = "factor_3d";
    static final String DISABLE_RIGHT_EYE = "disable_right_eye_render";
    /**
     * Swap Screens. Both modes are built to work with this OFF, because Azahar restores its own
     * private copy of Swap Screens when a game starts and ignores config.ini. Keeping the same
     * value in both modes means switching modes never needs a swap press.
     */
    static final String SWAP = "swap_screen";
    /** Secondary Display Layout: 1 = Top Screen, 2 = Bottom Screen (fixed; ignore Swap Screens). */
    static final String SECONDARY_LAYOUT = "secondary_display_layout";
    static final String SECONDARY_TOP = "1";
    static final String SECONDARY_BOTTOM = "2";
    /** Azahar's "Large Screen" second-display layout: big top screen, small bottom screen. */
    static final String SECONDARY_LARGE = "7";
    /** The second screen shows whichever 3DS screen the main one doesn't, so Swap Screens flips both. */
    static final String SECONDARY_OPPOSITE = "4";
    /** render_3d_which_display: 3D only on the screen Azahar runs on (the glasses, when the game is there). */
    static final String WHICH_PRIMARY = "2";
    static final String WHICH_SECONDARY = "3";

    /** What the glasses show. */
    public static final int GLASSES_FULL = 0; // the top screen, filling the view
    public static final int GLASSES_BOTH = 1; // big top screen with a small bottom screen
    /** Landscape Screen Layout: 1 = Single Screen, 5 = Custom Layout (Android numbering). */
    static final String LAYOUT_OPTION = "layout_option";
    static final String LAYOUT_SINGLE = "1";
    static final String LAYOUT_LARGE = "2";
    static final String LAYOUT_CUSTOM = "5";
    /** Portrait Screen Layout: 0 = Top Full Width, 1 = Custom Layout. */
    static final String PORTRAIT_LAYOUT_OPTION = "portrait_layout_option";
    static final String ENABLE_SECONDARY = "enable_secondary_display";
    /** Opacity of whichever screen is drawn second in a custom layout (100 = solid). */
    static final String SECOND_LAYER_OPACITY = "custom_second_layer_opacity";

    /** Internal Resolution: 0 = Auto (screen size), 1 = 1x (native 400x240), 2 = 2x ... */
    static final String RESOLUTION = "resolution_factor";
    /**
     * Layouts the Cycle Layouts hotkey steps through. Set to just the current layout, the hotkey
     * keeps the layout but still makes Azahar re-read this file: a "refresh settings" button.
     */
    static final String LAYOUTS_TO_CYCLE = "layouts_to_cycle";

    static final String CONTROLS = "Controls";
    /** Azahar's Cycle Layouts hotkey binding, e.g. "engine:gamepad,code:107". */
    static final String HOTKEY_CYCLE_LAYOUT = "hotkey_cycle_layout";
    /** Azahar's Swap Screens hotkey binding. */
    static final String HOTKEY_SWAP = "hotkey_swap";
    public static final int RESOLUTION_AUTO = 0;

    /**
     * Keys that, if set in a game's own settings file (config/custom/*.ini), stop the switch from
     * applying to that game. Resolution is deliberately not here: a per-game resolution is often
     * a deliberate performance choice.
     */
    static final String[] MODE_KEYS = {
            WHICH_DISPLAY, STEREO_MODE, DISABLE_RIGHT_EYE, DEPTH, SWAP, SECONDARY_LAYOUT,
            ENABLE_SECONDARY, LAYOUT_OPTION, PORTRAIT_LAYOUT_OPTION, SECOND_LAYER_OPACITY, LAYOUTS_TO_CYCLE,
            "custom_top_x", "custom_top_y", "custom_top_width", "custom_top_height",
            "custom_bottom_x", "custom_bottom_y", "custom_bottom_width", "custom_bottom_height",
            "custom_portrait_top_x", "custom_portrait_top_y", "custom_portrait_top_width",
            "custom_portrait_top_height", "custom_portrait_bottom_x", "custom_portrait_bottom_y",
            "custom_portrait_bottom_width", "custom_portrait_bottom_height"
    };

    private final List<String> lines;
    private final String newline;
    private final boolean endsWithNewline;

    public AzaharConfig(String text) {
        if (text == null) text = "";
        newline = text.contains("\r\n") ? "\r\n" : "\n";
        endsWithNewline = text.endsWith("\n");
        lines = new ArrayList<>(Arrays.asList(text.split("\r?\n", -1)));
        if (endsWithNewline && !lines.isEmpty()) {
            lines.remove(lines.size() - 1); // split() leaves an empty string after the final newline
        }
    }

    public String toText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append(newline);
            sb.append(lines.get(i));
        }
        if (endsWithNewline) sb.append(newline);
        return sb.toString();
    }

    // ---- mode logic -------------------------------------------------------------------------

    public Mode mode() {
        String which = get(RENDERER, WHICH_DISPLAY);
        if (WHICH_SECONDARY.equals(which) || WHICH_PRIMARY.equals(which)) return Mode.MODE_3D;
        if (which == null || which.isEmpty() || "0".equals(which)) return Mode.MODE_2D;
        return Mode.CUSTOM;
    }

    /** Azahar's Depth slider range. */
    public static final int DEPTH_MIN = 0;
    public static final int DEPTH_MAX = 255;

    /** Current 3D depth (0-255); 0 when unset. */
    public int depth() {
        return clampDepth(parseIntOr(get(RENDERER, DEPTH), 0));
    }

    public void setDepth(int depth) {
        set(RENDERER, DEPTH, String.valueOf(clampDepth(depth)));
    }

    public static int clampDepth(int depth) {
        return Math.max(DEPTH_MIN, Math.min(DEPTH_MAX, depth));
    }

    /**
     * Glasses: 3D top screen on the second display (the glasses), touch screen filling the screen
     * Azahar runs on (the Thor's lower screen), all with Swap Screens off.
     *
     * The main screen uses a custom layout where the top and bottom screens share the same
     * rectangle. With Swap Screens off Azahar draws the top screen first and the bottom screen
     * over it, so only the touch screen shows, and touches map to it.
     *
     * @param screenW,screenH size of the Thor's lower screen in pixels (either orientation)
     */
    public void apply3D(int depth, int screenW, int screenH) {
        apply3D(depth, screenW, screenH, true, GLASSES_FULL);
    }

    /**
     * Glasses mode: the glasses show the top screen (or both screens), the Thor's lower screen
     * shows the touch screen. With stereo off the glasses get a normal flat picture, for when
     * they're in their regular 2D mode.
     */
    public void apply3D(int depth, int screenW, int screenH, boolean stereo, int glassesLayout) {
        set(RENDERER, WHICH_DISPLAY, "3");
        set(RENDERER, STEREO_MODE, stereo ? "2" : "0");
        set(RENDERER, DISABLE_RIGHT_EYE, "false");
        set(RENDERER, SECOND_LAYER_OPACITY, "100");
        setDepth(depth);

        set(LAYOUT, SWAP, "false");
        set(LAYOUT, ENABLE_SECONDARY, "true");
        set(LAYOUT, SECONDARY_LAYOUT, glassesLayout == GLASSES_BOTH ? SECONDARY_LARGE : SECONDARY_TOP);
        set(LAYOUT, LAYOUT_OPTION, LAYOUT_CUSTOM);
        set(LAYOUT, PORTRAIT_LAYOUT_OPTION, "1");

        int longSide = Math.max(screenW, screenH);
        int shortSide = Math.min(screenW, screenH);
        int[] land = fitBottomScreen(longSide, shortSide);
        int[] port = fitBottomScreen(shortSide, longSide);
        setRect("custom_top_", land);
        setRect("custom_bottom_", land);
        setRect("custom_portrait_top_", port);
        setRect("custom_portrait_bottom_", port);
    }

    /**
     * Glasses mode with the game running on the glasses themselves: the glasses are Azahar's main
     * screen (top screen, or both screens) and the Thor's lower screen is its second screen,
     * showing the other 3DS screen (touch still works there). Unlike {@link #apply3D}, Azahar's
     * Swap Screens then trades what the glasses and the lower screen show, even in 3D.
     */
    public void apply3DOnGlasses(int depth, boolean stereo, int glassesLayout) {
        set(RENDERER, WHICH_DISPLAY, WHICH_PRIMARY);
        set(RENDERER, STEREO_MODE, stereo ? "2" : "0");
        set(RENDERER, DISABLE_RIGHT_EYE, "false");
        set(RENDERER, SECOND_LAYER_OPACITY, "100");
        setDepth(depth);

        set(LAYOUT, SWAP, "false");
        set(LAYOUT, ENABLE_SECONDARY, "true");
        set(LAYOUT, SECONDARY_LAYOUT, SECONDARY_OPPOSITE);
        set(LAYOUT, LAYOUT_OPTION, glassesLayoutOption(glassesLayout));
        set(LAYOUT, PORTRAIT_LAYOUT_OPTION, "0");
    }

    /** Azahar's layout_option for the glasses when the game runs on them. */
    public static String glassesLayoutOption(int glassesLayout) {
        return glassesLayout == GLASSES_BOTH ? LAYOUT_LARGE : LAYOUT_SINGLE;
    }

    /** True when glasses mode runs the game on the glasses (written by apply3DOnGlasses). */
    public boolean gameOnGlasses() {
        String v = get(RENDERER, WHICH_DISPLAY);
        return v != null && WHICH_PRIMARY.equals(v.trim());
    }

    /** Normal Thor play: top screen on the Thor's top screen, touch screen on the lower screen. */
    public void apply2D() {
        apply2D(GLASSES_FULL);
    }

    /**
     * Normal Thor play. The top screen shows just the 3DS top screen (Full Screen), or a big top
     * screen with a small bottom screen (Both Screens, Azahar's Large Screen layout) - handy when
     * the glasses mirror the Thor's top screen. The lower screen always gets the touch screen.
     */
    public void apply2D(int layout) {
        set(RENDERER, WHICH_DISPLAY, "0");
        set(LAYOUT, SWAP, "false");
        set(LAYOUT, ENABLE_SECONDARY, "true");
        // The bottom screen while Swap Screens is off (same picture as "bottom only"); swapping
        // then trades the two Thor screens instead of showing the touch screen twice.
        set(LAYOUT, SECONDARY_LAYOUT, SECONDARY_OPPOSITE);
        set(LAYOUT, LAYOUT_OPTION, layout == GLASSES_BOTH ? LAYOUT_LARGE : LAYOUT_SINGLE);
        set(LAYOUT, PORTRAIT_LAYOUT_OPTION, "0");
    }

    /** Changes only the layout choice, for whichever mode Azahar is set to now. */
    public void applyLayout(int layout) {
        Mode m = mode();
        if (m == Mode.MODE_3D && gameOnGlasses()) {
            // The refresh button cycles through just the current layout, so keep the two together.
            set(LAYOUT, LAYOUT_OPTION, glassesLayoutOption(layout));
            set(LAYOUT, LAYOUTS_TO_CYCLE, glassesLayoutOption(layout));
        } else if (m == Mode.MODE_3D) {
            set(LAYOUT, SECONDARY_LAYOUT, layout == GLASSES_BOTH ? SECONDARY_LARGE : SECONDARY_TOP);
        } else if (m == Mode.MODE_2D) {
            set(LAYOUT, LAYOUT_OPTION, layout == GLASSES_BOTH ? LAYOUT_LARGE : LAYOUT_SINGLE);
        }
    }

    /** The Cycle Layouts list as written in the file ("" when unset). */
    public String layoutsToCycle() {
        String v = get(LAYOUT, LAYOUTS_TO_CYCLE);
        return v == null ? "" : v.trim();
    }

    public void setLayoutsToCycle(String value) {
        set(LAYOUT, LAYOUTS_TO_CYCLE, value == null ? "" : value.trim());
    }

    /** Azahar's way of writing a controller button binding. */
    static String buttonBinding(int keyCode) {
        return "engine:gamepad,code:" + keyCode;
    }

    public String cycleLayoutHotkey() {
        String v = get(CONTROLS, HOTKEY_CYCLE_LAYOUT);
        return v == null ? "" : v.trim();
    }

    public void setCycleLayoutHotkey(String binding) {
        set(CONTROLS, HOTKEY_CYCLE_LAYOUT, binding == null ? "" : binding.trim());
    }

    public String swapHotkey() {
        String v = get(CONTROLS, HOTKEY_SWAP);
        return v == null ? "" : v.trim();
    }

    public void setSwapHotkey(String binding) {
        set(CONTROLS, HOTKEY_SWAP, binding == null ? "" : binding.trim());
    }

    /** Names of [Controls] settings already bound to this button (other than Cycle Layouts). */
    public List<String> controlsUsingButton(int keyCode) {
        return controlsUsingButton(keyCode, HOTKEY_CYCLE_LAYOUT);
    }

    /** Names of [Controls] settings already bound to this button, other than {@code except}. */
    public List<String> controlsUsingButton(int keyCode, String except) {
        List<String> out = new ArrayList<>();
        int[] range = sectionRange(CONTROLS);
        if (range == null) return out;
        for (int i = range[0] + 1; i < range[1]; i++) {
            String t = lines.get(i).trim();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) continue;
            int eq = t.indexOf('=');
            if (eq < 0) continue;
            String key = t.substring(0, eq).trim();
            String value = t.substring(eq + 1).trim();
            if (key.equals(except) || !value.startsWith("engine:gamepad")) continue;
            for (String part : value.split(",")) {
                if (part.trim().equals("code:" + keyCode)) {
                    out.add(key);
                    break;
                }
            }
        }
        return out;
    }

    /** True when the glasses picture is side-by-side 3D (not flat). */
    public boolean stereoOn() {
        String v = get(RENDERER, STEREO_MODE);
        return v != null && !v.trim().isEmpty() && !"0".equals(v.trim());
    }

    /** GLASSES_BOTH when the glasses show both screens, otherwise GLASSES_FULL. */
    public int glassesLayout() {
        if (gameOnGlasses()) {
            String o = get(LAYOUT, LAYOUT_OPTION);
            return o != null && LAYOUT_LARGE.equals(o.trim()) ? GLASSES_BOTH : GLASSES_FULL;
        }
        String v = get(LAYOUT, SECONDARY_LAYOUT);
        return v != null && SECONDARY_LARGE.equals(v.trim()) ? GLASSES_BOTH : GLASSES_FULL;
    }

    /** Largest 4:3 rectangle (the 3DS bottom screen is 320x240) centred in w x h: {x, y, w, h}. */
    static int[] fitBottomScreen(int w, int h) {
        double scale = Math.min(w / 320.0, h / 240.0);
        int rw = (int) Math.floor(320 * scale);
        int rh = (int) Math.floor(240 * scale);
        return new int[] {(w - rw) / 2, (h - rh) / 2, rw, rh};
    }

    private void setRect(String prefix, int[] r) {
        set(LAYOUT, prefix + "x", String.valueOf(r[0]));
        set(LAYOUT, prefix + "y", String.valueOf(r[1]));
        set(LAYOUT, prefix + "width", String.valueOf(r[2]));
        set(LAYOUT, prefix + "height", String.valueOf(r[3]));
    }

    public void setResolution(int factor) {
        set(RENDERER, RESOLUTION, String.valueOf(Math.max(0, factor)));
    }

    /** Current Internal Resolution factor; 1 (Azahar's Android default) when unset. */
    public int resolution() {
        return parseIntOr(get(RENDERER, RESOLUTION), 1);
    }

    /**
     * Removes every line that sets one of [keys] (in any section). Comments and other lines are
     * kept. Returns how many lines were removed.
     */
    public int removeKeys(String[] keys) {
        int removed = 0;
        for (int i = lines.size() - 1; i >= 0; i--) {
            for (String key : keys) {
                if (valueIfKey(lines.get(i), key) != null) {
                    lines.remove(i);
                    removed++;
                    break;
                }
            }
        }
        return removed;
    }

    /** Removes the per-game overrides that would stop the 3D/2D switch from applying. */
    public int removeModeOverrides() {
        return removeKeys(MODE_KEYS);
    }

    /** True if a per-game settings file overrides any key the switch relies on. */
    public static boolean overridesModeKeys(String perGameText) {
        AzaharConfig c = new AzaharConfig(perGameText);
        for (String key : MODE_KEYS) {
            for (String section : new String[] {RENDERER, LAYOUT}) {
                String v = c.get(section, key);
                if (v != null && !v.isEmpty()) return true;
            }
        }
        return false;
    }

    // ---- generic INI access -----------------------------------------------------------------

    /**
     * Returns the key's value in its section if set there; otherwise the last non-empty value
     * anywhere in the file (Azahar's own reader ignores sections). "" means present but empty,
     * null means absent.
     *
     * Azahar's default config.ini puts several [Layout] keys (swap_screen,
     * secondary_display_layout, ...) physically under [Storage] as empty placeholders, while the
     * app itself saves real values under [Layout]. Both cases are handled here.
     */
    public String get(String section, String key) {
        int[] range = sectionRange(section);
        boolean presentEmpty = false;
        if (range != null) {
            for (int i = range[0] + 1; i < range[1]; i++) {
                String v = valueIfKey(lines.get(i), key);
                if (v == null) continue;
                if (!v.isEmpty()) return v;
                presentEmpty = true;
            }
        }
        String lastAnywhere = null;
        for (String line : lines) {
            String v = valueIfKey(line, key);
            if (v == null) continue;
            if (!v.isEmpty()) lastAnywhere = v;
            else presentEmpty = true;
        }
        if (lastAnywhere != null) return lastAnywhere;
        return presentEmpty ? "" : null;
    }

    /**
     * Sets a value in its section, keeping the line's existing "key = " formatting, and adds the
     * key (or section) if it's missing. Non-empty copies of the same key elsewhere in the file are
     * updated too so no stale value can win; empty placeholders are left alone.
     */
    public void set(String section, String key, String value) {
        int[] range = sectionRange(section);
        boolean foundInSection = false;
        for (int i = 0; i < lines.size(); i++) {
            String v = valueIfKey(lines.get(i), key);
            if (v == null) continue;
            boolean inSection = range != null && i > range[0] && i < range[1];
            if (inSection || !v.isEmpty()) {
                lines.set(i, withValue(lines.get(i), value));
                if (inSection) foundInSection = true;
            }
        }
        if (foundInSection) return;
        if (range == null) {
            if (!lines.isEmpty() && !lines.get(lines.size() - 1).trim().isEmpty()) lines.add("");
            lines.add("[" + section + "]");
            lines.add(key + " = " + value);
            return;
        }
        int insertAt = range[0] + 1;
        for (int i = range[0] + 1; i < range[1]; i++) {
            if (!lines.get(i).trim().isEmpty()) insertAt = i + 1;
        }
        lines.add(insertAt, key + " = " + value);
    }

    private static String withValue(String line, String value) {
        int eq = line.indexOf('=');
        String after = line.substring(eq + 1);
        String gap = (!after.isEmpty() && !after.startsWith(" ") && !after.startsWith("\t")) ? "" : " ";
        return line.substring(0, eq + 1) + gap + value;
    }

    /** [headerIndex, endExclusive] of the first section with this name, or null. */
    private int[] sectionRange(String section) {
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i).trim();
            if (t.startsWith("[") && t.endsWith("]")) {
                if (start >= 0) return new int[] {start, i};
                if (t.substring(1, t.length() - 1).trim().equals(section)) start = i;
            }
        }
        return start >= 0 ? new int[] {start, lines.size()} : null;
    }

    private static String valueIfKey(String line, String key) {
        String t = line.trim();
        if (t.isEmpty() || t.startsWith("#") || t.startsWith(";")) return null;
        int eq = t.indexOf('=');
        if (eq < 0) return null;
        if (!t.substring(0, eq).trim().equals(key)) return null;
        return t.substring(eq + 1).trim();
    }

    static boolean isTrue(String v) {
        if (v == null) return false;
        String t = v.trim();
        return t.equalsIgnoreCase("true") || t.equals("1");
    }

    private static int parseIntOr(String v, int fallback) {
        if (v == null) return fallback;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
