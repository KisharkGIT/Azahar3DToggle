package dev.mmrock9.azahar3dtoggle;

/** Rules for telling the Thor's lower screen apart from other screens. No Android dependencies. */
final class Screens {
    private Screens() {}

    /**
     * The Thor's lower screen is 1240 x 1080. XR glasses and TVs are at least 1920 wide (3840 in
     * full side-by-side 3D), so anything with a side longer than 1600 pixels is not the lower screen.
     */
    static boolean isHandheldSize(int w, int h) {
        return w > 0 && h > 0 && Math.max(w, h) <= 1600;
    }

    /** Glasses in full side-by-side 3D mode report a very wide screen (3840 x 1080). */
    static boolean isSideBySide3D(int w, int h) {
        return w > 0 && h > 0 && w >= h * 3;
    }

    /** Label for an Internal Resolution factor. */
    static String resolutionLabel(int factor) {
        return factor <= 0 ? "Auto" : factor + "x";
    }
}
