package dev.mmrock9.azahar3dtoggle;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** A real HOME Menu banner inside a minimal CXI: RomInfo finds it, BannerModel reads model, jingle still works. */
public class BannerModelE2ETest {
    static void p32(byte[] b, int o, long v) { for (int i=0;i<4;i++) b[o+i]=(byte)(v>>(8*i)); }
    static void p64(byte[] b, int o, long v) { p32(b,o,v); p32(b,o+4,v>>>32); }
    static void ascii(byte[] b, int o, String s) { for (int i=0;i<s.length();i++) b[o+i]=(byte)s.charAt(i); }
    public static void main(String[] a) throws Exception {
        int f = 0;
        for (String path : a) {
            byte[] cbmd = Files.readAllBytes(Paths.get(path));
            int exefs=0x200; byte[] n = new byte[exefs+0x200+0x100+cbmd.length+0x36C0];
            ascii(n,0x100,"NCCH"); p64(n,0x118,0x0004000000054000L); n[0x18F]=4; p32(n,0x1A0,1);
            ascii(n,exefs,".code"); p32(n,exefs+8,0); p32(n,exefs+12,0x100);
            ascii(n,exefs+16,"banner"); p32(n,exefs+24,0x100); p32(n,exefs+28,cbmd.length);
            ascii(n,exefs+32,"icon"); p32(n,exefs+40,0x100+cbmd.length); p32(n,exefs+44,0x36C0);
            System.arraycopy(cbmd,0,n,exefs+0x200+0x100,cbmd.length);
            int ic=exefs+0x200+0x100+cbmd.length; ascii(n,ic,"SMDH");
            byte[] title="Test Game".getBytes(StandardCharsets.UTF_16LE); System.arraycopy(title,0,n,ic+8+0x200,title.length);
            final byte[] data = n;
            RomInfo.Source src = new RomInfo.Source() { public int read(long pos, byte[] buf, int off, int len) {
                if (pos >= data.length) return -1; int k=(int)Math.min(len,data.length-pos); System.arraycopy(data,(int)pos,buf,off,k); return k; } };
            RomInfo info = RomInfo.parse(src, "Test.cxi");
            byte[] banner = RomInfo.readBanner(src, info);
            BannerModel m = BannerModel.fromBanner(banner);
            RomInfo.Sound s = RomInfo.jingle(banner);
            boolean ok = m.meshes.size() > 0 && m.textures.size() > 0 && m.animationFrames > 0;
            if (!ok) f++;
            System.out.println((ok ? "ok   " : "FAIL ") + path.replaceAll(".*CustomGameFiles/", "") + ": " + m.meshes.size() + " parts, "
                    + m.triangleCount() + " tris, anim " + m.animationFrames + ", jingle " + (s == null ? "none" : s.pcm.length / s.channels + " samples"));
        }
        System.out.println(f == 0 ? "banner model end-to-end passed" : f + " failed");
    }
}
