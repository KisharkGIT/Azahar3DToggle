package dev.mmrock9.azahar3dtoggle;
import java.nio.file.*;
public class SkinTest {
    public static void main(String[] a) throws Exception {
        BannerModel m = BannerModel.fromCgfx(Files.readAllBytes(Paths.get(a[0])));
        int fails = 0, checked = 0;
        for (BannerModel.Mesh me : m.meshes) {
            if (me.bone < 0) continue;
            // the same part as if it were skinned to its bone with weight 1
            BannerModel.Mesh sk = new BannerModel.Mesh();
            int n = me.vertexCount();
            sk.position = new float[n * 3];
            float[] rest = m.restWorld[me.bone];
            for (int v = 0; v < n; v++) {
                float x = me.position[v*3], y = me.position[v*3+1], z = me.position[v*3+2];
                sk.position[v*3] = BannerModel.Mat.x(rest, x, y, z);
                sk.position[v*3+1] = BannerModel.Mat.y(rest, x, y, z);
                sk.position[v*3+2] = BannerModel.Mat.z(rest, x, y, z);
            }
            sk.skinBones = new int[n * 4]; sk.skinWeights = new float[n * 4];
            for (int v = 0; v < n; v++) { sk.skinBones[v*4] = me.bone; sk.skinBones[v*4+1] = sk.skinBones[v*4+2] = sk.skinBones[v*4+3] = -1; sk.skinWeights[v*4] = 1; }
            for (float f = 0; f < m.animationFrames; f += 37) {
                float[][] pose = m.pose(f);
                float[] out = new float[n * 3];
                BannerModel.skin(sk, m.skinMatrices(pose), out, null);
                float[] w = pose[me.bone];
                for (int v = 0; v < n; v++) {
                    float x = me.position[v*3], y = me.position[v*3+1], z = me.position[v*3+2];
                    float ex = BannerModel.Mat.x(w, x, y, z), ey = BannerModel.Mat.y(w, x, y, z), ez = BannerModel.Mat.z(w, x, y, z);
                    float d = Math.abs(ex - out[v*3]) + Math.abs(ey - out[v*3+1]) + Math.abs(ez - out[v*3+2]);
                    checked++;
                    if (d > 1e-3f) { fails++; if (fails < 5) System.out.println("diff " + d + " frame " + f); }
                }
            }
        }
        System.out.println(fails == 0 ? "skinning matches bone posing (" + checked + " vertex checks)" : fails + " mismatches");
    }
}
