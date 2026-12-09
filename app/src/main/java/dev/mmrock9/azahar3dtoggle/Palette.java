package dev.mmrock9.azahar3dtoggle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Picks the two most prominent colours of a game icon, for theming its menu. No Android deps. */
final class Palette {

    private Palette() {}

    private static final class Bucket {
        long r, g, b;
        int count;
        double weight;

        int color() {
            return 0xFF000000 | ((int) (r / count) << 16) | ((int) (g / count) << 8) | (int) (b / count);
        }
    }

    /** Two colours that read well on a dark background, or null for an empty icon. */
    static int[] dominant(int[] argb) {
        int[] c = pick(argb, true);
        if (c == null) c = pick(argb, false); // all greys: take them anyway
        if (c == null) return null;
        return new int[] {readable(c[0]), readable(c[1])};
    }

    private static int[] pick(int[] argb, boolean colourfulOnly) {
        Map<Integer, Bucket> buckets = new HashMap<>();
        for (int p : argb) {
            if ((p >>> 24) < 200) continue;
            int r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            double sat = max == 0 ? 0 : (max - min) / (double) max;
            if (colourfulOnly && (max - min < 28 || max < 40)) continue;
            int key = ((r >> 5) << 6) | ((g >> 5) << 3) | (b >> 5);
            Bucket k = buckets.get(key);
            if (k == null) {
                k = new Bucket();
                buckets.put(key, k);
            }
            k.r += r;
            k.g += g;
            k.b += b;
            k.count++;
            k.weight += 1 + 2 * sat;
        }
        if (buckets.isEmpty()) return null;
        List<Bucket> list = new ArrayList<>(buckets.values());
        Collections.sort(list, new Comparator<Bucket>() {
            @Override public int compare(Bucket x, Bucket y) { return Double.compare(y.weight, x.weight); }
        });
        int first = list.get(0).color();
        for (int i = 1; i < list.size(); i++) {
            int c = list.get(i).color();
            if (distance(first, c) > 95) return new int[] {first, c};
        }
        return new int[] {first, shift(first)};
    }

    static double distance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF);
        int dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF);
        int db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** 0 (black) to 1 (white). */
    static double luminance(int c) {
        return (0.299 * ((c >> 16) & 0xFF) + 0.587 * ((c >> 8) & 0xFF) + 0.114 * (c & 0xFF)) / 255.0;
    }

    /** Text colour that stays readable on top of c. */
    static int textOn(int c) {
        return luminance(c) > 0.6 ? 0xFF0F1117 : 0xFFFFFFFF;
    }

    /** Lightens colours too dark to see on the app's dark background. */
    static int readable(int c) {
        double l = luminance(c);
        if (l >= 0.32) return c;
        double t = Math.min(0.6, (0.32 - l) * 1.6 + 0.15);
        return mix(c, 0xFFFFFFFF, t);
    }

    static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int shift(int c) {
        return luminance(c) > 0.5 ? mix(c, 0xFF000000, 0.45) : mix(c, 0xFFFFFFFF, 0.45);
    }
}
