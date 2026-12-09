package dev.mmrock9.azahar3dtoggle;

import android.content.Context;
import android.graphics.PixelFormat;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Shows a game's HOME Menu banner model, animating; side by side for the glasses' 3D mode. */
final class BannerView extends GLSurfaceView {

    private final Render render = new Render();
    private volatile boolean stereo;
    private volatile float depth = 1f;
    private final float[] clear;

    /** @param clearColor background as r, g, b, a (0-1); alpha 0 lets what's behind show through */
    BannerView(Context ctx, float[] clearColor) {
        super(ctx);
        clear = clearColor.clone();
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        if (clear[3] < 1f) {
            getHolder().setFormat(PixelFormat.TRANSLUCENT);
            setZOrderOnTop(true);
        }
        setPreserveEGLContextOnPause(true);
        setRenderer(render);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
    }

    /** Shows this model (null shows nothing). Safe to call from the UI thread. */
    void setModel(final BannerModel m) {
        queueEvent(new Runnable() {
            @Override public void run() {
                render.pending = m;
                render.dirty = true;
            }
        });
    }

    void setStereo(boolean sideBySide, float depth01) {
        stereo = sideBySide;
        depth = depth01;
    }

    /** Set on the GL thread after a model is uploaded: null, or what went wrong. */
    volatile String glError;

    private final class Render implements Renderer {
        BannerRenderer renderer;
        BannerModel current;
        BannerModel pending;
        boolean dirty;
        int width;
        int height;
        long start = SystemClock.uptimeMillis();

        @Override public void onSurfaceCreated(GL10 unused, EGLConfig config) {
            // A new context: the old one's objects are gone, so upload again
            renderer = new BannerRenderer(new AndroidBannerGl());
            if (!dirty && current != null) {
                try {
                    renderer.setModel(current);
                    glError = renderer.lastError();
                } catch (Throwable e) {
                    glError = e.toString();
                    current = null;
                }
            }
        }

        @Override public void onSurfaceChanged(GL10 unused, int w, int h) {
            width = w;
            height = h;
        }

        @Override public void onDrawFrame(GL10 unused) {
            try {
                if (dirty) {
                    dirty = false;
                    current = pending;
                    renderer.setModel(current);
                    glError = renderer.lastError();
                    start = SystemClock.uptimeMillis();
                }
                float seconds = (SystemClock.uptimeMillis() - start) / 1000f;
                renderer.draw(width, height, seconds, stereo, depth, clear);
            } catch (Throwable e) {
                // A model this renderer can't handle: show nothing rather than crash the app
                glError = e.toString();
                current = null;
                try {
                    renderer = new BannerRenderer(new AndroidBannerGl());
                    renderer.draw(width, height, 0, false, 0, clear);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
