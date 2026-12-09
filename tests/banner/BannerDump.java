package dev.mmrock9.azahar3dtoggle;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import javax.imageio.ImageIO;

public class BannerDump {
    public static void main(String[] a) throws Exception {
        String outDir = a[0];
        for (int i = 1; i < a.length; i++) {
            File f = new File(a[i]);
            byte[] d = Files.readAllBytes(f.toPath());
            String label = f.getParentFile().getParentFile().getName() + "_" + f.getParentFile().getName() + "_" + f.getName();
            try {
                BannerModel m = d.length > 4 && d[0] == 'C' && d[1] == 'B' ? BannerModel.fromBanner(d) : BannerModel.fromCgfx(d);
                System.out.printf("%-60s %s meshes=%d tris=%d tex=%d bbox=[%.1f %.1f %.1f]..[%.1f %.1f %.1f] %s%n", label,
                        m.variant, m.meshes.size(), m.triangleCount(), m.textures.size(),
                        m.min[0], m.min[1], m.min[2], m.max[0], m.max[1], m.max[2], m.notes);
                if (a.length < 6) {
                    for (BannerModel.Mesh me : m.meshes) {
                        BannerModel.Material mt = me.material;
                        System.out.printf("   mesh %-10s mat %-10s verts=%d nrm=%b col=%b uv=%b/%b/%b tex=%s map=%s src=%s blend=%b(%d,%d) cull=%d layer=%d stages=%b light=%b bb=%b%n",
                                me.name, mt.name, me.vertexCount(), me.normal != null, me.color != null,
                                me.uv[0] != null, me.uv[1] != null, me.uv[2] != null,
                                java.util.Arrays.toString(mt.texture), java.util.Arrays.toString(mt.mapping),
                                java.util.Arrays.toString(mt.uvSource), mt.blend, mt.blendSrc, mt.blendDst, mt.cull,
                                mt.translucencyLayer, mt.stages != null, mt.fragmentLighting, me.billboard);
                        if (mt.stages != null) {
                            for (int s = 0; s < 6; s++) {
                                BannerModel.TevStage st = mt.stages[s];
                                System.out.printf("      tev%d src=%08x op=%08x comb=%08x scale=%08x const=%s%n", s, st.source, st.operand, st.combiner, st.scale, java.util.Arrays.toString(st.constant));
                            }
                            System.out.printf("      update=%08x buf=%s alphaTest=%b%n", mt.updateBuffer, java.util.Arrays.toString(mt.bufferColor), mt.alphaTest);
                        }
                    }
                    for (BannerModel.Texture t : m.textures) {
                        BufferedImage img = new BufferedImage(t.width, t.height, BufferedImage.TYPE_INT_ARGB);
                        for (int y = 0; y < t.height; y++)
                            for (int x = 0; x < t.width; x++) img.setRGB(x, t.height - 1 - y, t.argb[y * t.width + x]);
                        ImageIO.write(img, "png", new File(outDir, label + "_" + t.name + ".png"));
                    }
                }
            } catch (Exception e) {
                System.out.printf("%-60s FAILED: %s%n", label, e);
                e.printStackTrace();
            }
        }
    }
}
