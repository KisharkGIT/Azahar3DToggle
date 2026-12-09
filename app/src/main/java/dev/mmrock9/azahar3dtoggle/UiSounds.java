package dev.mmrock9.azahar3dtoggle;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Soft, bubbly menu sounds, made on the fly (no audio files shipped): a pop when the cursor
 * moves, a rising double pop when something opens or starts, a falling pop for going back.
 */
final class UiSounds {

    static final int MOVE = 0;
    static final int OPEN = 1;
    static final int BACK = 2;

    private static final int RATE = 44100;

    private final SoundPool pool;
    private final int[] ids = new int[3];

    UiSounds(Context ctx) {
        pool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        File dir = new File(ctx.getCacheDir(), "ui-sounds-v1");
        dir.mkdirs();
        ids[MOVE] = load(dir, "move.wav", pop(520, 980, 0.070, 0.30));
        ids[OPEN] = load(dir, "open.wav", mix(pop(660, 1250, 0.060, 0.30), pop(880, 1700, 0.085, 0.30), 0.055));
        ids[BACK] = load(dir, "back.wav", pop(900, 430, 0.085, 0.28));
    }

    void play(int kind) {
        if (ids[kind] != 0) pool.play(ids[kind], 1f, 1f, 1, 0, 1f);
    }

    void release() {
        pool.release();
    }

    private int load(File dir, String name, short[] pcm) {
        try {
            File f = new File(dir, name);
            if (!f.exists()) {
                RomInfo.Sound s = new RomInfo.Sound();
                s.sampleRate = RATE;
                s.channels = 1;
                s.pcm = pcm;
                try (FileOutputStream out = new FileOutputStream(f)) {
                    out.write(RomInfo.toWav(s));
                }
            }
            return pool.load(f.getAbsolutePath(), 1);
        } catch (Exception e) {
            return 0;
        }
    }

    /** A "bloop": a quick pitch glide with a fast attack and a soft exponential tail. */
    static short[] pop(double fromHz, double toHz, double seconds, double volume) {
        int n = (int) (seconds * RATE);
        short[] out = new short[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;
            double freq = fromHz * Math.pow(toHz / fromHz, Math.min(1, t * 1.6));
            phase += 2 * Math.PI * freq / RATE;
            double attack = Math.min(1, i / (0.004 * RATE));
            double env = attack * Math.exp(-t * 5.5);
            double v = Math.sin(phase) + 0.22 * Math.sin(2 * phase);
            out[i] = (short) Math.max(-32767, Math.min(32767, v * env * volume * 32767));
        }
        return out;
    }

    /** b starts `offsetSeconds` after a; the two are added together. */
    static short[] mix(short[] a, short[] b, double offsetSeconds) {
        int off = (int) (offsetSeconds * RATE);
        short[] out = new short[Math.max(a.length, off + b.length)];
        for (int i = 0; i < out.length; i++) {
            int v = (i < a.length ? a[i] : 0) + (i >= off && i - off < b.length ? b[i - off] : 0);
            out[i] = (short) Math.max(-32767, Math.min(32767, v));
        }
        return out;
    }
}
