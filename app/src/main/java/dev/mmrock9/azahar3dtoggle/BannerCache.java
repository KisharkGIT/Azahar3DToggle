package dev.mmrock9.azahar3dtoggle;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads games' banner models in the background and keeps the last few. */
final class BannerCache {

    interface Callback {
        /** On the UI thread: the model, or null with the reason it couldn't be read. */
        void loaded(GameLibrary.Game g, BannerModel model, String problem);
    }

    private static final int KEEP = 8;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final Map<String, Object> cache = new LinkedHashMap<String, Object>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object> e) {
            return size() > KEEP;
        }
    };

    private BannerCache() {}

    /** Already read (model or problem), without waiting; null if not read yet. */
    static synchronized Object peek(String uri) {
        return cache.get(uri);
    }

    static void load(Context ctx, final GameLibrary.Game g, final Callback cb) {
        Object have = peek(g.uri);
        if (have != null) {
            deliver(g, have, cb);
            return;
        }
        final Context app = ctx.getApplicationContext();
        worker.execute(new Runnable() {
            @Override public void run() {
                Object result = peek(g.uri);
                if (result == null) {
                    try {
                        result = read(app, g);
                    } catch (Throwable e) {
                        result = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    synchronized (BannerCache.class) {
                        cache.put(g.uri, result);
                    }
                }
                final Object r = result;
                ui.post(new Runnable() {
                    @Override public void run() { deliver(g, r, cb); }
                });
            }
        });
    }

    private static void deliver(GameLibrary.Game g, Object r, Callback cb) {
        if (r instanceof BannerModel) cb.loaded(g, (BannerModel) r, null);
        else cb.loaded(g, null, String.valueOf(r));
    }

    static BannerModel read(Context ctx, GameLibrary.Game g) throws IOException {
        return BannerModel.fromBanner(readRaw(ctx, g));
    }

    /** The banner block exactly as stored in the game file. */
    static byte[] readRaw(Context ctx, GameLibrary.Game g) throws IOException {
        try (ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(Uri.parse(g.uri), "r")) {
            if (pfd == null) throw new IOException("couldn't open the game file");
            try (FileInputStream in = new FileInputStream(pfd.getFileDescriptor())) {
                final FileChannel ch = in.getChannel();
                RomInfo.Source src = new RomInfo.Source() {
                    @Override public int read(long pos, byte[] buf, int off, int len) throws IOException {
                        return ch.read(ByteBuffer.wrap(buf, off, len), pos);
                    }
                };
                RomInfo info = RomInfo.parse(src, g.fileName);
                byte[] banner = RomInfo.readBanner(src, info);
                if (banner == null) {
                    throw new IOException("couldn't find a banner in the file (it may be encrypted, or a format "
                            + "without one)");
                }
                return banner;
            }
        }
    }

    /** One line about a model, for the status text. */
    static String describe(BannerModel m) {
        StringBuilder s = new StringBuilder();
        s.append(m.meshes.size()).append(m.meshes.size() == 1 ? " part, " : " parts, ")
                .append(m.triangleCount()).append(" triangles, ")
                .append(m.textures.size()).append(m.textures.size() == 1 ? " texture" : " textures");
        if (m.animationFrames > 0) {
            s.append(", its own ").append(Math.round(m.animationFrames / BannerRenderer.ANIMATION_FPS))
                    .append("-second animation");
        } else {
            s.append(", no animation (slow turn instead)");
        }
        if (m.variant != null && !"common".equals(m.variant)) s.append(" (").append(m.variant).append(" version)");
        return s.toString();
    }
}
