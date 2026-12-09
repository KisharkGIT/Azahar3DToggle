package dev.mmrock9.azahar3dtoggle;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import javax.imageio.ImageIO;

/** Renders banner files with the app's renderer: a row of angles per banner, plus one stereo frame. */
public class BannerShots {
    public static void main(String[] a) throws Exception {
        int W = 400, H = 240;
        String err = NativeGl.init(W * 2, H);
        if (err != null) throw new RuntimeException(err);
        NativeGl gl = new NativeGl();
        BannerRenderer r = new BannerRenderer(gl);
        String out = a[0];
        float[] times = {0f, 1.5f, 3f, 4.5f, 6f, 9f};
        for (int i = 1; i < a.length; i++) {
            File f = new File(a[i]);
            byte[] d = Files.readAllBytes(f.toPath());
            String label = f.getParentFile().getParentFile().getName() + "_" + f.getParentFile().getName();
            BannerModel m;
            try {
                m = d[0] == 'C' && d[1] == 'B' ? BannerModel.fromBanner(d) : BannerModel.fromCgfx(d);
            } catch (Exception e) {
                System.out.println(label + ": FAILED " + e.getMessage());
                continue;
            }
            boolean ok = r.setModel(m);
            System.out.println(label + ": " + (ok ? "ok" : "nothing drawn") + (r.lastError() != null ? " ERR " + r.lastError() : "")
                    + " glError=" + NativeGl.glError());
            BufferedImage sheet = new BufferedImage(W * 3, H * 3, BufferedImage.TYPE_INT_RGB);
            for (int k = 0; k < times.length; k++) {
                r.draw(W, H, times[k], false, 0, new float[] {0.12f, 0.12f, 0.16f, 1});
                BufferedImage img = grab(W, H);
                sheet.getGraphics().drawImage(img, (k % 3) * W, (k / 3) * H, null);
            }
            r.draw(W * 2, H, 1.0f, true, 1f, new float[] {0, 0, 0, 1});
            sheet.getGraphics().drawImage(grab(W * 2, H), 0, 2 * H, null);
            int e = NativeGl.glError();
            if (e != 0) System.out.println("  glError after draw " + e);
            ImageIO.write(sheet, "png", new File(out, label + ".png"));
        }
    }

    static BufferedImage grab(int w, int h) {
        ByteBuffer px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        NativeGl.readPixels(w, h, px);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = (y * w + x) * 4;
                img.setRGB(x, h - 1 - y, (px.get(i + 3) & 0xFF) << 24 | (px.get(i) & 0xFF) << 16 | (px.get(i + 1) & 0xFF) << 8 | (px.get(i + 2) & 0xFF));
            }
        return img;
    }
}
