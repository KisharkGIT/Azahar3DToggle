package dev.mmrock9.azahar3dtoggle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The 3D model a 3DS shows on its HOME Menu's top screen for a game: read from the game's own
 * banner (ExeFS "banner": a CBMD holding an LZ11-packed CGFX scene, plus the jingle).
 *
 * Only what's needed to draw it is kept: meshes (already posed by their bones and turned into
 * plain triangle lists), the textures as ARGB pixels, and each material's colours, texture units
 * and texture-combiner stages. Pure Java, so it can be tested off the device.
 */
final class BannerModel {

    // ---- what comes out ----------------------------------------------------------------------

    /** A lighting lookup table as the 3DS uses it: 256 steps over the input. */
    static final class Lut {
        /** 0 N·H, 1 V·H, 2 N·V, 3 L·N, 4 spot, 5 cos phi. */
        int input;
        float scale = 1;
        /** Input taken as |x| over 0..1; otherwise x over -1..1. */
        boolean abs;
        /** 256 values laid out over the input's range (linear, -1..1 when signed). */
        float[] table;
    }

    /** The scene's directional light, from the banner itself. */
    static final class Light {
        float[] ambient, diffuse, specular0, specular1;
        /** Points towards the light. */
        float[] toLight;
        boolean twoSided;
    }

    static final class Texture {
        String name;
        int width;
        int height;
        /**
         * ARGB, row 0 is the t = 0 row, as OpenGL wants it. That's the picture's bottom row: the
         * 3DS stores pictures top row first, with t = 1 at the top.
         */
        int[] argb;
    }

    /** One texture-combiner stage, PICA register values. */
    static final class TevStage {
        int source;    // GPUREG_TEXENVi_SOURCE
        int operand;   // GPUREG_TEXENVi_OPERAND
        int combiner;  // GPUREG_TEXENVi_COMBINER
        int scale;     // GPUREG_TEXENVi_SCALE
        float[] constant = {0, 0, 0, 1};
    }

    static final class Material {
        String name;
        boolean fragmentLighting;
        /** Texture index (into textures) for units 0-2, or -1. */
        int[] texture = {-1, -1, -1};
        /** Mapping per unit: 0 UV, 1 cube env, 2 sphere env, 3 projection. */
        int[] mapping = {0, 0, 0};
        /** UV attribute each unit reads (0-2). */
        int[] uvSource = {0, 1, 2};
        /** 2x3 affine UV transform per unit: u' = a*u + b*v + c, v' = d*u + e*v + f. */
        float[][] uvMatrix = {{1, 0, 0, 0, 1, 0}, {1, 0, 0, 0, 1, 0}, {1, 0, 0, 0, 1, 0}};
        boolean[] clampU = new boolean[3];
        boolean[] clampV = new boolean[3];
        /** Mirrored repeat (PICA wrap mode 3) per texture unit. */
        boolean[] mirrorU = new boolean[3], mirrorV = new boolean[3];
        float[] emission = {0, 0, 0, 1};
        float[] ambient = {1, 1, 1, 1};
        float[] diffuse = {1, 1, 1, 1};
        float[] specular0 = {0, 0, 0, 1};
        float[] specular1 = {0, 0, 0, 1};
        /** Fragment lighting tables: reflection R, G, B, distribution 0, 1, Fresnel (null = off). */
        final Lut[] luts = new Lut[6];
        /** Bit 0 clamp highlights, bit 1 distribution 0, bit 2 distribution 1, bit 4 reflection. */
        int lightingFlags;
        /** 1: Fresnel into the primary colour's alpha, 2: the secondary's, 3: both. */
        int fresnelSelector;
        float[][] constants = new float[6][];
        /** 0 none, 1 front, 2 back. */
        int cull = 2;
        boolean blend;
        /** PICA blend factors (src/dst colour, src/dst alpha) and equations. */
        int blendSrc = 6, blendDst = 7, blendSrcA = 6, blendDstA = 7;
        /** PICA blend equations: 0 add, 1 subtract, 2 reverse subtract, 3 min, 4 max. */
        int blendEq, blendEqA;
        float[] blendColor = {0, 0, 0, 0};
        boolean depthTest = true;
        /** Decals drawn on top of other surfaces are pulled toward the viewer by this much. */
        float polygonOffset;
        boolean depthWrite = true;
        boolean alphaTest;
        int alphaFunc = 7;     // PICA test func (7 = greater-or-equal)
        float alphaRef;
        int translucencyLayer; // drawn in this order
        TevStage[] stages;     // null: just texture 0 times vertex colour
        float[] bufferColor = {0, 0, 0, 0};
        int updateBuffer;      // GPUREG_TEXENV_UPDATE_BUFFER bits 8-15
    }

    static final class Mesh {
        String name;
        Material material;
        int priority;
        /**
         * The bone this mesh rides on, or -1. With a bone, position and normal are in the bone's
         * own space (so animations can move it); without, they're already posed in model space.
         */
        int bone = -1;
        /** Triangle list, 3 floats per vertex. */
        float[] position;
        /**
         * For parts that bend with several bones: per vertex up to 4 bone numbers (-1 unused) and
         * weights. Then position/normal are the rest pose in model space, re-posed each frame.
         */
        int[] skinBones;
        float[] skinWeights;
        float[] normal;               // null when the mesh has none
        float[][] uv = new float[3][]; // per UV set, 2 floats per vertex, or null
        float[] color;                // 4 floats per vertex, or null (white)
        /** Billboard meshes keep facing the viewer while the rest turns: pivot in model space. */
        boolean billboard;
        float[] pivot;
        int vertexCount() { return position.length / 3; }
    }

    static final class Bone {
        String name;
        int parent = -1;
        float[] scale = {1, 1, 1};
        float[] rotation = new float[3];
        float[] translation = new float[3];
        int billboard;
    }

    /** One animated value over time. */
    static final class Curve {
        float[] frame;
        float[] value;
        float[] inSlope;
        float[] outSlope;
        int interpolation; // 0 step, 1 linear, 2 hermite

        float at(float f) {
            int n = frame.length;
            if (n == 0) return 0;
            if (n == 1 || f <= frame[0]) return value[0];
            if (f >= frame[n - 1]) return value[n - 1];
            int r = 1;
            while (r < n - 1 && frame[r] < f) r++;
            int l = r - 1;
            float span = frame[r] - frame[l];
            if (span <= 0) return value[l];
            float diff = f - frame[l];
            float w = diff / span;
            switch (interpolation) {
                case 0: return value[l];
                case 1: return value[l] + (value[r] - value[l]) * w;
                default: // SPICA's Herp
                    float res = value[l] + (value[l] - value[r]) * (2 * w - 3) * w * w;
                    return res + (diff * (w - 1)) * (outSlope[l] * (w - 1) + inSlope[r] * w);
            }
        }
    }

    /** Scale XYZ, rotation XYZ, translation XYZ curves for one bone (null = not animated). */
    static final class BoneAnimation {
        int bone;
        Curve[] channels = new Curve[9];
    }

    final List<Bone> bones = new ArrayList<>();
    /** The banner's own fragment light, or null (then the renderer uses a stand-in). */
    Light light;
    final List<BoneAnimation> animation = new ArrayList<>();
    /** Length of the banner's own animation in frames (0 when it has none) and whether it loops. */
    float animationFrames;
    boolean animationLoops = true;
    float[] modelWorld = Mat.identity();
    /** Bone world matrices at rest (no animation), and their inverses, for skinning. */
    float[][] restWorld = new float[0][];
    float[][] restInverse = new float[0][];

    /** Per-bone skinning matrices for a frame: pose * inverse(rest). */
    float[][] skinMatrices(float[][] pose) {
        float[][] m = new float[pose.length][];
        for (int i = 0; i < pose.length; i++) {
            m[i] = i < restInverse.length && restInverse[i] != null ? Mat.mul(pose[i], restInverse[i]) : Mat.identity();
        }
        return m;
    }

    /** Skins a mesh's rest positions (and normals, when out != null) with the given matrices. */
    static void skin(Mesh mesh, float[][] skin, float[] outPos, float[] outNormal) {
        int n = mesh.vertexCount();
        float[] p = mesh.position, nr = mesh.normal;
        for (int v = 0; v < n; v++) {
            float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
            float sx = 0, sy = 0, sz = 0, nx = 0, ny = 0, nz = 0, total = 0;
            for (int k = 0; k < 4; k++) {
                int b = mesh.skinBones[v * 4 + k];
                float w = mesh.skinWeights[v * 4 + k];
                if (b < 0 || w <= 0 || b >= skin.length) continue;
                float[] m = skin[b];
                sx += w * Mat.x(m, x, y, z);
                sy += w * Mat.y(m, x, y, z);
                sz += w * Mat.z(m, x, y, z);
                if (outNormal != null && nr != null) {
                    float a = nr[v * 3], c = nr[v * 3 + 1], d = nr[v * 3 + 2];
                    nx += w * Mat.rx(m, a, c, d);
                    ny += w * Mat.ry(m, a, c, d);
                    nz += w * Mat.rz(m, a, c, d);
                }
                total += w;
            }
            if (total <= 0) {
                sx = x; sy = y; sz = z; total = 1;
                if (nr != null) { nx = nr[v * 3]; ny = nr[v * 3 + 1]; nz = nr[v * 3 + 2]; }
            }
            outPos[v * 3] = sx / total;
            outPos[v * 3 + 1] = sy / total;
            outPos[v * 3 + 2] = sz / total;
            if (outNormal != null && nr != null) {
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l < 1e-6f) l = 1;
                outNormal[v * 3] = nx / l;
                outNormal[v * 3 + 1] = ny / l;
                outNormal[v * 3 + 2] = nz / l;
            }
        }
    }

    /**
     * World matrices for every bone at the given animation frame (rest pose when there's no
     * animation), already including the model's own transform.
     */
    float[][] pose(float frame) {
        int n = bones.size();
        float[][] local = new float[n][];
        BoneAnimation[] byBone = new BoneAnimation[n];
        for (BoneAnimation a : animation) if (a.bone >= 0 && a.bone < n) byBone[a.bone] = a;
        for (int i = 0; i < n; i++) {
            Bone b = bones.get(i);
            float[] s = b.scale.clone(), r = b.rotation.clone(), t = b.translation.clone();
            BoneAnimation a = byBone[i];
            if (a != null && animationFrames > 0) {
                for (int k = 0; k < 3; k++) {
                    if (a.channels[k] != null) s[k] = a.channels[k].at(frame);
                    if (a.channels[3 + k] != null) r[k] = a.channels[3 + k].at(frame);
                    if (a.channels[6 + k] != null) t[k] = a.channels[6 + k].at(frame);
                }
            }
            local[i] = Mat.srt(s, r, t);
        }
        float[][] world = new float[n][];
        for (int i = 0; i < n; i++) world[i] = worldOf(i, local, world, 0);
        for (int i = 0; i < n; i++) world[i] = Mat.mul(modelWorld, world[i]);
        return world;
    }

    private float[] worldOf(int i, float[][] local, float[][] done, int depth) {
        if (done[i] != null) return done[i];
        int p = bones.get(i).parent;
        float[] w = p >= 0 && p < local.length && p != i && depth < 64
                ? Mat.mul(worldOf(p, local, done, depth + 1), local[i]) : local[i];
        done[i] = w;
        return w;
    }

    final List<Texture> textures = new ArrayList<>();
    final List<Material> materials = new ArrayList<>();
    final List<Mesh> meshes = new ArrayList<>();
    final float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
    final float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    /** Which CGFX in the banner was used, e.g. "USA English" or "common". */
    String variant;
    final List<String> notes = new ArrayList<>();

    int triangleCount() {
        int n = 0;
        for (Mesh m : meshes) n += m.vertexCount() / 3;
        return n;
    }

    // ---- reading the banner ----------------------------------------------------------------

    private static final String[] REGION_NAMES = {
            "EUR English", "EUR French", "EUR German", "EUR Italian", "EUR Spanish", "EUR Dutch",
            "EUR Portuguese", "EUR Russian", "JPN Japanese", "USA English", "USA French", "USA Spanish",
            "USA Portuguese"};
    /** Region slots tried before the common model: USA English, then EUR English. */
    private static final int[] PREFERRED_REGIONS = {9, 0};

    /** Reads the model from a CBMD banner (as stored in the game's ExeFS). */
    static BannerModel fromBanner(byte[] cbmd) throws IOException {
        if (cbmd == null || cbmd.length < 0x88 || !magic(cbmd, 0, "CBMD")) {
            throw new IOException("the game has no HOME Menu banner");
        }
        IOException firstError = null;
        for (int r : PREFERRED_REGIONS) {
            int off = (int) u32(cbmd, 0x0C + r * 4);
            if (off <= 0 || off >= cbmd.length) continue;
            try {
                BannerModel m = fromCgfx(Lz11.decompress(cbmd, off));
                m.variant = REGION_NAMES[r];
                return m;
            } catch (IOException | RuntimeException e) {
                if (firstError == null) firstError = asIo(e);
            }
        }
        int common = (int) u32(cbmd, 0x08);
        if (common <= 0 || common >= cbmd.length) {
            throw firstError != null ? firstError : new IOException("the banner has no model");
        }
        try {
            BannerModel m = fromCgfx(Lz11.decompress(cbmd, common));
            m.variant = "common";
            return m;
        } catch (RuntimeException e) {
            throw asIo(e);
        }
    }

    private static IOException asIo(Exception e) {
        if (e instanceof IOException) return (IOException) e;
        return new IOException("unexpected model data (" + e.getClass().getSimpleName()
                + (e.getMessage() == null ? "" : ": " + e.getMessage()) + ")");
    }

    /** Reads an uncompressed CGFX scene. */
    static BannerModel fromCgfx(byte[] b) throws IOException {
        if (b.length < 0x60 || !magic(b, 0, "CGFX")) throw new IOException("not a CGFX model");
        try {
            return new Reader(b).read();
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw asIo(e);
        }
    }

    private static final class Reader {
        final byte[] b;
        final BannerModel out = new BannerModel();
        final Map<String, Integer> textureByName = new HashMap<>();

        Reader(byte[] b) {
            this.b = b;
        }

        BannerModel read() throws IOException {
            int headerLen = u16(b, 6);
            int data = headerLen;
            if (!magic(b, data, "DATA")) throw new IOException("CGFX without a DATA block");
            // Dictionaries: models, textures, LUTs, materials, shaders, cameras, lights, ...
            List<int[]> models = dict(data + 8);
            List<int[]> textures = dict(data + 0x10);
            for (int[] t : textures) readTexture(t[1]);
            for (int[] t : dict(data + 0x18)) readLutTable(t[1]);
            for (int[] l : dict(data + 0x38)) if (out.light == null) readLight(l[1]);
            if (models.isEmpty()) throw new IOException("the banner has no model");
            // Only the first model is the banner (later ones would need their own skeletons)
            readModel(models.get(0)[1]);
            float savedFrames = out.animationFrames;
            out.animationFrames = 0;
            out.restWorld = out.pose(0);
            out.animationFrames = savedFrames;
            out.restInverse = new float[out.restWorld.length][];
            for (int i = 0; i < out.restWorld.length; i++) out.restInverse[i] = Mat.inverse(out.restWorld[i]);
            if (out.meshes.isEmpty()) throw new IOException("the model has nothing to draw");
            try {
                List<int[]> anims = dict(data + 8 + 9 * 8);
                if (!anims.isEmpty()) readAnimation(anims.get(0)[1]);
            } catch (RuntimeException e) {
                out.animation.clear();
                out.animationFrames = 0;
                out.notes.add("animation skipped (" + e.getMessage() + ")");
            }
            float[][] rest = out.pose(0);
            for (Mesh m : out.meshes) {
                float[] w = m.bone >= 0 && m.bone < rest.length ? rest[m.bone] : null;
                float[] p = m.position;
                for (int i = 0; i + 2 < p.length; i += 3) {
                    float x = p[i], y = p[i + 1], z = p[i + 2];
                    if (w != null) {
                        float tx = Mat.x(w, x, y, z), ty = Mat.y(w, x, y, z), tz = Mat.z(w, x, y, z);
                        x = tx;
                        y = ty;
                        z = tz;
                    }
                    out.min[0] = Math.min(out.min[0], x);
                    out.min[1] = Math.min(out.min[1], y);
                    out.min[2] = Math.min(out.min[2], z);
                    out.max[0] = Math.max(out.max[0], x);
                    out.max[1] = Math.max(out.max[1], y);
                    out.max[2] = Math.max(out.max[2], z);
                }
            }
            return out;
        }

        // -- structure helpers --

        /** Self-relative pointer at pos (0 stays 0). */
        int rel(int pos) {
            long v = u32(b, pos);
            if (v == 0) return 0;
            long t = pos + v;
            if (t <= 0 || t >= b.length) throw new IndexOutOfBoundsException("pointer at 0x" + Integer.toHexString(pos));
            return (int) t;
        }

        String str(int pos) {
            if (pos <= 0) return "";
            int e = pos;
            while (e < b.length && b[e] != 0) e++;
            return new String(b, pos, e - pos, java.nio.charset.StandardCharsets.ISO_8859_1);
        }

        /** A (count, pointer-to-DICT) pair: returns {nameOffset, dataOffset} per entry. */
        List<int[]> dict(int pos) {
            List<int[]> list = new ArrayList<>();
            int n = (int) u32(b, pos);
            if (n <= 0) return list;
            int d = rel(pos + 4);
            if (d == 0 || !magic(b, d, "DICT")) return list;
            n = Math.min(n, (int) u32(b, d + 8));
            for (int i = 0; i < n; i++) {
                int e = d + 0x1C + i * 16;
                list.add(new int[] {rel(e + 8), rel(e + 12)});
            }
            return list;
        }

        /** A (count, pointer-to-pointer-table) pair: returns the pointed-to offsets. */
        List<Integer> list(int pos) {
            List<Integer> l = new ArrayList<>();
            int n = (int) u32(b, pos);
            if (n <= 0 || n > 4096) return l;
            int t = rel(pos + 4);
            if (t == 0) return l;
            for (int i = 0; i < n; i++) l.add(rel(t + i * 4));
            return l;
        }

        float f(int pos) {
            return Float.intBitsToFloat((int) u32(b, pos));
        }

        float[] rgba(int pos) {
            return new float[] {(b[pos] & 0xFF) / 255f, (b[pos + 1] & 0xFF) / 255f,
                    (b[pos + 2] & 0xFF) / 255f, (b[pos + 3] & 0xFF) / 255f};
        }

        static float[] rgbaWord(long v) {
            return new float[] {(v & 0xFF) / 255f, ((v >> 8) & 0xFF) / 255f,
                    ((v >> 16) & 0xFF) / 255f, ((v >> 24) & 0xFF) / 255f};
        }

        // -- textures --

        final Map<String, float[]> lutTables = new HashMap<>();
        final Map<String, Boolean> lutAbs = new HashMap<>();

        void readLutTable(int t) {
            if (t == 0 || !magic(b, t + 4, "LUTS")) return;
            String table = str(rel(t + 0x0C));
            for (int[] e : dict(t + 0x18)) {
                int sp = e[1];
                String name = str(rel(sp + 4));
                boolean abs = u32(b, sp + 8) != 0;
                int len = (int) u32(b, sp + 12);
                int cmds = rel(sp + 16);
                if (cmds == 0 || len <= 0 || cmds + len > b.length) continue;
                float[] raw = new float[256];
                int index = 0, i = 0, words = len / 4;
                while (i + 1 < words) {
                    long param = u32(b, cmds + i * 4);
                    long header = u32(b, cmds + (i + 1) * 4);
                    int reg = (int) (header & 0xFFFF);
                    int extra = (int) ((header >> 20) & 0x7FF);
                    if (i + 2 + extra > words) break;
                    if (reg == 0x1C5) index = (int) (param & 0xFF);
                    else if (reg >= 0x1C8 && reg <= 0x1CF) {
                        if (index < 256) raw[index++] = (param & 0xFFF) / 4095f;
                        for (int k = 0; k < extra && index < 256; k++)
                            raw[index++] = (u32(b, cmds + (i + 2 + k) * 4) & 0xFFF) / 4095f;
                    }
                    i += 2 + extra;
                    if ((i & 1) != 0) i++;
                }
                float[] lin = raw;
                if (!abs) {
                    // The 3DS keeps 0..1 in entries 0-127 and -1..0 in 128-255; lay it out -1..1
                    lin = new float[256];
                    for (int k = 0; k < 256; k++) lin[k] = raw[k < 128 ? k + 128 : k - 128];
                }
                lutTables.put(table + "/" + name, lin);
                lutAbs.put(table + "/" + name, abs);
            }
        }

        void readLight(int l) {
            if (l == 0 || u32(b, l) != 0x400000A2L || u32(b, l + 0xB4) == 0) return;
            if (u32(b, l + 0xB8) != 0) return; // directional only
            float[] d = {f(l + 0x10C), f(l + 0x110), f(l + 0x114)};
            float len = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
            if (!(len > 0.01f && len < 100)) return;
            Light light = new Light();
            light.ambient = new float[] {f(l + 0xBC), f(l + 0xC0), f(l + 0xC4)};
            light.diffuse = new float[] {f(l + 0xCC), f(l + 0xD0), f(l + 0xD4)};
            light.specular0 = new float[] {f(l + 0xDC), f(l + 0xE0), f(l + 0xE4)};
            light.specular1 = new float[] {f(l + 0xEC), f(l + 0xF0), f(l + 0xF4)};
            light.toLight = new float[] {-d[0] / len, -d[1] / len, -d[2] / len};
            light.twoSided = (u32(b, l + 0x130) & 2) != 0;
            out.light = light;
        }

        Lut readLut(int p) {
            if (p == 0 || p + 12 > b.length) return null;
            int input = (int) u32(b, p);
            int scale = (int) u32(b, p + 4);
            int ref = rel(p + 8);
            if (ref == 0 || input > 5) return null;
            String key = str(rel(ref + 4)) + "/" + str(rel(ref + 8)); // table name, then sampler
            float[] table = lutTables.get(key);
            if (table == null) return null;
            Lut lut = new Lut();
            lut.input = input;
            switch (scale) {
                case 1: lut.scale = 2; break;
                case 2: lut.scale = 4; break;
                case 3: lut.scale = 8; break;
                case 6: lut.scale = 0.25f; break;
                case 7: lut.scale = 0.5f; break;
                default: lut.scale = 1;
            }
            lut.abs = lutAbs.get(key);
            lut.table = table;
            return lut;
        }

        void readTexture(int t) {
            if (t == 0) return;
            long type = u32(b, t);
            String name = str(rel(t + 0x0C));
            if (type != 0x20000011L) {
                out.notes.add("skipped texture " + name + " (type 0x" + Long.toHexString(type) + ")");
                return;
            }
            int height = (int) u32(b, t + 0x18);
            int width = (int) u32(b, t + 0x1C);
            int format = (int) u32(b, t + 0x34);
            int len = (int) u32(b, t + 0x44);
            int dataPos = rel(t + 0x48);
            if (width <= 0 || height <= 0 || width > 1024 || height > 1024 || dataPos == 0) {
                out.notes.add("skipped texture " + name + " (" + width + "x" + height + ")");
                return;
            }
            int[] px = decodeTexture(b, dataPos, Math.min(len, b.length - dataPos), width, height, format);
            if (px == null) {
                out.notes.add("texture " + name + " has unsupported format " + format);
                return;
            }
            Texture tex = new Texture();
            tex.name = name;
            tex.width = width;
            tex.height = height;
            tex.argb = px;
            textureByName.put(name, out.textures.size());
            out.textures.add(tex);
        }

        // -- models --

        void readModel(int m) throws IOException {
            if (!magic(b, m + 4, "CMDL")) throw new IOException("unknown model block");
            boolean skeletal = (u32(b, m) & 0x80) != 0;
            float[] modelWorld = matrix3x4(m + 0x84);
            if (isZero(modelWorld)) modelWorld = Mat.identity();
            out.modelWorld = modelWorld;

            // Materials
            List<int[]> mats = dict(m + 0xBC);
            List<Material> materials = new ArrayList<>();
            for (int[] e : mats) {
                Material mat = readMaterial(e[1]);
                materials.add(mat);
                out.materials.add(mat);
            }

            // Bones, posed as they are at rest
            float[][] boneWorld = new float[0][];
            int[] billboard = new int[0];
            if (skeletal) {
                int sk = rel(m + 0xE0);
                if (sk != 0 && magic(b, sk + 4, "SOBJ")) {
                    List<int[]> bones = dict(sk + 0x18);
                    int n = bones.size();
                    boneWorld = new float[n][];
                    billboard = new int[n];
                    float[][] local = new float[n][];
                    int[] parent = new int[n];
                    Bone[] list = new Bone[n];
                    for (int k = 0; k < n; k++) {
                        int bo = bones.get(k)[1];
                        int id = (int) u32(b, bo + 0x08);
                        int i = id >= 0 && id < n && list[id] == null ? id : k;
                        parent[i] = (int) u32(b, bo + 0x0C);
                        float[] s = {f(bo + 0x20), f(bo + 0x24), f(bo + 0x28)};
                        float[] r = {f(bo + 0x2C), f(bo + 0x30), f(bo + 0x34)};
                        float[] t = {f(bo + 0x38), f(bo + 0x3C), f(bo + 0x40)};
                        local[i] = Mat.srt(s, r, t);
                        billboard[i] = (int) u32(b, bo + 0xD4);
                        Bone bone = new Bone();
                        bone.name = str(rel(bo));
                        bone.parent = parent[i];
                        bone.scale = s;
                        bone.rotation = r;
                        bone.translation = t;
                        bone.billboard = billboard[i];
                        list[i] = bone;
                    }
                    for (int i = 0; i < n; i++) {
                        if (list[i] == null) list[i] = new Bone();
                        out.bones.add(list[i]);
                    }
                    for (int i = 0; i < n; i++) boneWorld[i] = world(i, local, parent, boneWorld, 0);
                }
            }

            // Shapes (geometry), then the meshes that pair a shape with a material
            List<Integer> shapes = list(m + 0xC4);
            List<Integer> objects = list(m + 0xB4);
            List<int[]> nodes = dict(m + 0xCC);
            boolean[] nodeVisible = new boolean[nodes.size()];
            for (int i = 0; i < nodes.size(); i++) {
                nodeVisible[i] = u32(b, nodes.get(i)[1] + 4) != 0;
            }
            for (int ob : objects) {
                if (ob == 0) continue;
                int shapeIndex = (int) u32(b, ob + 0x18);
                int materialIndex = (int) u32(b, ob + 0x1C);
                boolean visible = (b[ob + 0x24] & 1) != 0;
                int priority = b[ob + 0x25] & 0xFF;
                int nodeIndex = u16(b, ob + 0x26);
                if (nodeIndex < nodeVisible.length && !nodeVisible[nodeIndex]) visible = false;
                if (!visible || shapeIndex < 0 || shapeIndex >= shapes.size()) continue;
                Material mat = materialIndex >= 0 && materialIndex < materials.size()
                        ? materials.get(materialIndex) : new Material();
                Mesh mesh = readShape(shapes.get(shapeIndex), boneWorld, billboard, modelWorld);
                if (mesh == null) continue;
                mesh.name = str(rel(ob + 0x0C));
                mesh.material = mat;
                mesh.priority = priority;
                out.meshes.add(mesh);
            }
        }

        /** The banner's skeletal animation (CANM): Euler transform tracks per bone. */
        void readAnimation(int a) {
            if (a == 0 || !magic(b, a, "CANM") || out.bones.isEmpty()) return;
            long revision = u32(b, a + 4);
            out.animationLoops = u32(b, a + 0x10) != 0;
            float frames = f(a + 0x14);
            if (!finite(frames) || frames <= 0) return;
            Map<String, Integer> boneIndex = new HashMap<>();
            for (int i = 0; i < out.bones.size(); i++) boneIndex.put(out.bones.get(i).name, i);
            for (int[] e : dict(a + 0x18)) {
                int el = e[1];
                long flags = u32(b, el);
                String name = str(rel(el + 4));
                Integer bone = boneIndex.get(name);
                if (bone == null) continue;
                int typePos = el + 8;
                long type = u32(b, typePos);
                if (revision <= 0x05000000L && type > 9) {
                    typePos = el + 0x10;
                    type = u32(b, typePos);
                }
                if (type != 5) continue; // Euler transform; quaternion/matrix tracks aren't read
                BoneAnimation ba = new BoneAnimation();
                ba.bone = bone;
                int slots = typePos + 4;
                int[] slotOf = {0, 1, 2, 3, 4, 5, 7, 8, 9}; // slot 6 is an unused rotation W
                boolean any = false;
                for (int c = 0; c < 9; c++) {
                    int slot = slotOf[c];
                    boolean constant = (flags & (1L << (6 + slot))) != 0;
                    boolean missing = (flags & (1L << (16 + slot))) != 0;
                    if (missing) continue;
                    int pos = slots + slot * 4;
                    Curve curve = constant ? constantCurve(f(pos)) : readCurve(rel(pos));
                    if (curve != null) {
                        ba.channels[c] = curve;
                        any = true;
                    }
                }
                if (any) out.animation.add(ba);
            }
            if (!out.animation.isEmpty()) out.animationFrames = frames;
        }

        Curve constantCurve(float v) {
            Curve c = new Curve();
            c.frame = new float[] {0};
            c.value = new float[] {v};
            c.inSlope = c.outSlope = new float[1];
            c.interpolation = 1;
            return c;
        }

        /** A keyframe group: start/end, repeat modes, flags, then one segment of keys. */
        Curve readCurve(int g) {
            if (g == 0) return null;
            long curveFlags = u32(b, g + 0x0C);
            if ((curveFlags & 2) != 0) return constantCurve(f(g + 0x10));
            int seg = rel(g + 0x14);
            if (seg == 0) return null;
            float start = f(seg);
            long format = u32(b, seg + 8);
            int keys = (int) u32(b, seg + 0x0C);
            if (keys <= 0 || keys > 100000) return null;
            int quant = (int) (format >> 5) & 7;
            int p = seg + 0x14;
            float valueScale = 1, valueOffset = 0, frameScale = 1;
            if (quant != 0 && quant != 3 && quant != 6) {
                valueScale = f(p);
                valueOffset = f(p + 4);
                frameScale = f(p + 8);
                p += 12;
            }
            Curve c = new Curve();
            c.frame = new float[keys];
            c.value = new float[keys];
            c.inSlope = new float[keys];
            c.outSlope = new float[keys];
            c.interpolation = quant <= 5 ? 2 : (format & 4) != 0 ? 1 : 0;
            for (int k = 0; k < keys; k++) {
                float fr, val, in = 0, outS = 0;
                switch (quant) {
                    case 0: // Hermite128
                        fr = f(p); val = f(p + 4); in = f(p + 8); outS = f(p + 12);
                        p += 16;
                        break;
                    case 1: { // Hermite64
                        long fv = u32(b, p);
                        fr = fv & 0xFFF;
                        val = (fv >> 12) & 0xFFFFF;
                        in = (short) u16(b, p + 4) / 256f;
                        outS = (short) u16(b, p + 6) / 256f;
                        p += 8;
                        break;
                    }
                    case 2: { // Hermite48
                        fr = b[p] & 0xFF;
                        val = u16(b, p + 1);
                        int slopes = (b[p + 3] & 0xFF) | (b[p + 4] & 0xFF) << 8 | (b[p + 5] & 0xFF) << 16;
                        in = ((slopes << 20) >> 20) / 32f;
                        outS = ((slopes << 8) >> 20) / 32f;
                        p += 6;
                        break;
                    }
                    case 3: // UnifiedHermite96
                        fr = f(p); val = f(p + 4); in = outS = f(p + 8);
                        p += 12;
                        break;
                    case 4: // UnifiedHermite48
                        fr = u16(b, p) / 32f;
                        val = u16(b, p + 2);
                        in = outS = (short) u16(b, p + 4) / 256f;
                        p += 6;
                        break;
                    case 5: { // UnifiedHermite32
                        fr = b[p] & 0xFF;
                        int vs = (b[p + 1] & 0xFF) | (b[p + 2] & 0xFF) << 8 | (b[p + 3] & 0xFF) << 16;
                        val = vs & 0xFFF;
                        in = outS = ((vs << 8) >> 20) / 32f;
                        p += 4;
                        break;
                    }
                    case 6: // StepLinear64
                        fr = f(p); val = f(p + 4);
                        p += 8;
                        break;
                    default: { // StepLinear32
                        long fv = u32(b, p);
                        fr = fv & 0xFFF;
                        val = (fv >> 12) & 0xFFFFF;
                        p += 4;
                        break;
                    }
                }
                c.frame[k] = fr * frameScale + start;
                c.value[k] = val * valueScale + valueOffset;
                c.inSlope[k] = in;
                c.outSlope[k] = outS;
            }
            return c;
        }

        float[] world(int i, float[][] local, int[] parent, float[][] done, int depth) {
            if (done[i] != null) return done[i];
            int p = parent[i];
            float[] w = (p >= 0 && p < local.length && p != i && depth < 64)
                    ? Mat.mul(world(p, local, parent, done, depth + 1), local[i]) : local[i];
            done[i] = w;
            return w;
        }

        float[] matrix3x4(int pos) {
            float[] m = new float[16];
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 4; c++) m[c * 4 + r] = f(pos + (r * 4 + c) * 4);
            }
            m[15] = 1;
            return m;
        }

        // -- materials --

        Material readMaterial(int mt) {
            Material mat = new Material();
            mat.name = str(rel(mt + 0x0C));
            long flags = u32(b, mt + 0x18);
            mat.fragmentLighting = (flags & 1) != 0;
            int texCoordConfig = (int) u32(b, mt + 0x1C);
            mat.translucencyLayer = (int) u32(b, mt + 0x20);
            mat.emission = rgba(mt + 0xD4);
            mat.ambient = rgba(mt + 0xD8);
            mat.diffuse = rgba(mt + 0xDC);
            mat.specular0 = rgba(mt + 0xE0);
            mat.specular1 = rgba(mt + 0xE4);
            for (int i = 0; i < 6; i++) mat.constants[i] = rgba(mt + 0xE8 + i * 4);

            if (u32(b, mt + 0x104) != 0 || (flags & 0x20) != 0) {
                float unit = f(mt + 0x10C);
                mat.polygonOffset = finite(unit) && unit != 0 ? unit : -1;
            }
            int cull = (int) u32(b, mt + 0x108);
            mat.cull = cull == 0 ? 1 : cull == 1 ? 2 : 0;
            long depthFlags = u32(b, mt + 0x118);
            mat.depthTest = (depthFlags & 1) != 0;
            mat.depthWrite = (depthFlags & 2) != 0;
            int blendMode = (int) u32(b, mt + 0x12C);
            Map<Integer, Long> blendCmds = commands(mt + 0x140, 6);
            if ((blendMode == 1 || blendMode == 2) && blendCmds.containsKey(0x101)) {
                long fn = blendCmds.get(0x101);
                mat.blendEq = (int) (fn & 7);
                mat.blendEqA = (int) ((fn >> 8) & 7);
                if (blendCmds.containsKey(0x103)) mat.blendColor = rgbaWord(blendCmds.get(0x103));
                mat.blendSrc = (int) ((fn >> 16) & 0xF);
                mat.blendDst = (int) ((fn >> 20) & 0xF);
                mat.blendSrcA = (int) ((fn >> 24) & 0xF);
                mat.blendDstA = (int) ((fn >> 28) & 0xF);
                mat.blend = !(mat.blendSrc == 1 && mat.blendDst == 0 && mat.blendEq == 0);
            }

            // Texture coordinators: SPICA's layout, falling back to 4 bytes later (older files)
            int tc = mt + 0x168;
            if (!plausibleCoords(tc)) tc = mt + 0x16C;
            for (int i = 0; i < 3; i++) {
                int c = tc + 4 + i * 0x58;
                int src = (int) u32(b, c);
                mat.mapping[i] = (int) u32(b, c + 4);
                int transform = (int) u32(b, c + 0x0C);
                float su = f(c + 0x10), sv = f(c + 0x14), rot = f(c + 0x18);
                float tu = f(c + 0x1C), tv = f(c + 0x20);
                if (src >= 0 && src < 3) mat.uvSource[i] = src;
                if (finite(su) && finite(sv) && finite(rot) && finite(tu) && finite(tv)) {
                    mat.uvMatrix[i] = uvTransform(su, sv, rot, tu, tv, transform);
                }
            }
            // Texture unit 2 may read coordinator 1
            if (texCoordConfig >= 1 && texCoordConfig <= 3) {
                mat.mapping[2] = mat.mapping[1];
                mat.uvSource[2] = mat.uvSource[1];
                mat.uvMatrix[2] = mat.uvMatrix[1];
            }

            int mappers = tc + 4 + 3 * 0x58;
            for (int i = 0; i < 3; i++) {
                int tm = rel(mappers + i * 4);
                if (tm == 0) continue;
                int ref = rel(tm + 8);
                if (ref == 0) continue;
                String texName = str(rel(ref + 0x18));
                Integer idx = textureByName.get(texName);
                if (idx == null) continue;
                mat.texture[i] = idx;
                // Wrap modes from GPUREG_TEXUNITi_PARAM: 0 clamp to edge, 1 to border, 2 repeat, 3 mirror
                Map<Integer, Long> texCmds = commands(tm + 0x10, 14);
                for (int reg : new int[] {0x83, 0x93, 0x9B}) {
                    Long param = texCmds.get(reg);
                    if (param == null) continue;
                    mat.clampV[i] = ((param >> 8) & 3) < 2;
                    mat.clampU[i] = ((param >> 12) & 3) < 2;
                    mat.mirrorV[i] = ((param >> 8) & 3) == 3;
                    mat.mirrorU[i] = ((param >> 12) & 3) == 3;
                }
            }

            int fragShader = rel(mappers + 0x10 + 4);
            if (fragShader != 0) readFragmentShader(mat, fragShader);
            return mat;
        }

        /**
         * Reads a block of PICA GPU commands (param, header, extra params...): register -> last
         * value written. Stops at the end of the block or at anything that doesn't look right.
         */
        Map<Integer, Long> commands(int pos, int words) {
            Map<Integer, Long> regs = new HashMap<>();
            int i = 0;
            while (i + 1 < words) {
                long param = u32(b, pos + i * 4);
                long header = u32(b, pos + (i + 1) * 4);
                int reg = (int) (header & 0xFFFF);
                int extra = (int) ((header >> 20) & 0x7FF);
                boolean consecutive = (header & 0x80000000L) != 0;
                if (header == 0 && param == 0) break;
                if (reg >= 0x300 || i + 2 + extra > words) break;
                regs.put(reg, param);
                for (int k = 0; k < extra; k++) {
                    if (consecutive) reg++;
                    regs.put(reg, u32(b, pos + (i + 2 + k) * 4));
                }
                i += 2 + extra;
                if ((i & 1) != 0) i++; // commands are 8-byte aligned
            }
            return regs;
        }

        boolean plausibleCoords(int tc) {
            long used = u32(b, tc);
            if (used > 3) return false;
            for (int i = 0; i < 3; i++) {
                int c = tc + 4 + i * 0x58;
                if (u32(b, c) > 3 || u32(b, c + 4) > 5 || u32(b, c + 0x0C) > 2) return false;
                if (!finite(f(c + 0x10)) || !finite(f(c + 0x14))) return false;
            }
            return true;
        }

        void readFragmentShader(Material mat, int fs) {
            mat.bufferColor = new float[] {f(fs), f(fs + 4), f(fs + 8), f(fs + 12)};
            mat.lightingFlags = (int) u32(b, fs + 0x10);
            mat.fresnelSelector = (int) u32(b, fs + 0x18) & 3;
            int luts = rel(fs + 0x28);
            if (luts != 0) for (int i = 0; i < 6; i++) mat.luts[i] = readLut(rel(luts + i * 4));
            TevStage[] stages = new TevStage[6];
            int[] regs = {0xC0, 0xC8, 0xD0, 0xD8, 0xF0, 0xF8};
            for (int i = 0; i < 6; i++) {
                int te = fs + 0x2C + i * 28;
                int which = (int) u32(b, te);
                long hdr = u32(b, te + 8);
                if ((hdr & 0xFFFF) != regs[i]) return; // not the layout we know: keep the simple look
                TevStage s = new TevStage();
                s.source = (int) u32(b, te + 4);
                s.operand = (int) u32(b, te + 12);
                s.combiner = (int) u32(b, te + 16);
                long color = u32(b, te + 20);
                s.scale = (int) u32(b, te + 24);
                float[] c = constantFor(mat, which);
                s.constant = c != null ? c : rgbaWord(color);
                stages[i] = s;
            }
            // Alpha test, then the buffer update bits and buffer colour
            Long at = commands(fs + 0xD4, 2).get(0x104);
            if (at != null) {
                mat.alphaTest = (at & 1) != 0;
                mat.alphaFunc = (int) ((at >> 4) & 7);
                mat.alphaRef = ((at >> 8) & 0xFF) / 255f;
            }
            Map<Integer, Long> tail = commands(fs + 0xDC, 6);
            if (tail.containsKey(0xE0)) mat.updateBuffer = (int) (long) tail.get(0xE0);
            if (tail.containsKey(0xFD)) mat.bufferColor = rgbaWord(tail.get(0xFD));
            mat.stages = stages;
        }

        static float[] constantFor(Material mat, int which) {
            if (which >= 0 && which < 6) return mat.constants[which];
            switch (which) {
                case 6: return mat.emission;
                case 7: return mat.ambient;
                case 8: return mat.diffuse;
                case 9: return mat.specular0;
                default: return null;
            }
        }

        // -- geometry --

        static final int ATTR_POSITION = 0, ATTR_NORMAL = 1, ATTR_COLOR = 3, ATTR_UV0 = 4,
                ATTR_BONE_INDEX = 7, ATTR_BONE_WEIGHT = 8;

        /** One vertex attribute: interleaved in a buffer, its own stream, or a fixed value. */
        final class Attr {
            int name;
            int data;     // where the values start (0 for fixed)
            int stride;
            int offset;
            int type;     // 0 byte, 1 ubyte, 2 short, 6 float
            int count;
            float scale;
            float[] fixed;

            float[] get(int vertex, float[] into) {
                java.util.Arrays.fill(into, 0);
                if (fixed != null) {
                    for (int i = 0; i < Math.min(count, fixed.length); i++) into[i] = fixed[i] * scale;
                    if (fixed.length < count) into[3] = 1;
                    return into;
                }
                int p = data + vertex * stride + offset;
                int size = type == 2 ? 2 : type == 6 ? 4 : 1;
                for (int i = 0; i < count && i < 4; i++) {
                    int q = p + i * size;
                    if (q + size > b.length) break;
                    float v;
                    switch (type) {
                        case 0: v = b[q]; break;
                        case 1: v = b[q] & 0xFF; break;
                        case 2: v = (short) u16(b, q); break;
                        default: v = Float.intBitsToFloat((int) u32(b, q)); break;
                    }
                    into[i] = v * scale;
                }
                return into;
            }
        }

        Mesh readShape(int sh, float[][] boneWorld, int[] billboard, float[] modelWorld) {
            if (sh == 0 || !magic(b, sh + 4, "SOBJ")) return null;
            float ox = f(sh + 0x20), oy = f(sh + 0x24), oz = f(sh + 0x28);

            // Attributes
            List<Attr> attrs = new ArrayList<>();
            int vertexCount = Integer.MAX_VALUE;
            for (int vb : list(sh + 0x38)) {
                if (vb == 0) continue;
                long type = u32(b, vb);
                if (type == 0x40000002L) { // interleaved
                    int len = (int) u32(b, vb + 0x14);
                    int data = rel(vb + 0x18);
                    int stride = (int) u32(b, vb + 0x24);
                    if (stride > 0 && data != 0) vertexCount = Math.min(vertexCount, len / stride);
                    for (int a : list(vb + 0x28)) {
                        if (a == 0) continue;
                        Attr at = new Attr();
                        at.name = (int) u32(b, a + 4);
                        at.data = data;
                        at.stride = stride;
                        at.type = (int) (u32(b, a + 0x24) & 0xF);
                        at.count = (int) u32(b, a + 0x28);
                        at.scale = f(a + 0x2C);
                        at.offset = (int) u32(b, a + 0x30);
                        attrs.add(at);
                    }
                } else if (type == 0x40000001L) { // its own stream
                    Attr at = new Attr();
                    at.name = (int) u32(b, vb + 4);
                    int len = (int) u32(b, vb + 0x14);
                    at.data = rel(vb + 0x18);
                    at.type = (int) (u32(b, vb + 0x24) & 0xF);
                    at.count = (int) u32(b, vb + 0x28);
                    at.scale = f(vb + 0x2C);
                    int size = at.type == 2 ? 2 : at.type == 6 ? 4 : 1;
                    at.stride = Math.max(1, at.count) * size;
                    if (at.data != 0) {
                        vertexCount = Math.min(vertexCount, len / at.stride);
                        attrs.add(at);
                    }
                } else if (type == 0x80000000L) { // the same value for every vertex
                    Attr at = new Attr();
                    at.name = (int) u32(b, vb + 4);
                    at.type = 6;
                    at.count = (int) u32(b, vb + 0x10);
                    at.scale = f(vb + 0x14);
                    if (!finite(at.scale) || at.scale == 0) at.scale = 1;
                    int n = Math.min(4, (int) u32(b, vb + 0x18));
                    int vals = rel(vb + 0x1C);
                    at.fixed = new float[Math.max(0, n)];
                    for (int i = 0; i < at.fixed.length && vals != 0; i++) at.fixed[i] = f(vals + i * 4);
                    attrs.add(at);
                }
            }
            if (vertexCount == Integer.MAX_VALUE) vertexCount = 0;
            Attr pos = null, nrm = null, col = null, bIdx = null, bW = null;
            Attr[] uv = new Attr[3];
            for (Attr a : attrs) {
                if (a.name == ATTR_POSITION) pos = a;
                else if (a.name == ATTR_NORMAL) nrm = a;
                else if (a.name == ATTR_COLOR) col = a;
                else if (a.name >= ATTR_UV0 && a.name < ATTR_UV0 + 3) uv[a.name - ATTR_UV0] = a;
                else if (a.name == ATTR_BONE_INDEX) bIdx = a;
                else if (a.name == ATTR_BONE_WEIGHT) bW = a;
            }
            if (pos == null || pos.fixed != null || vertexCount <= 0) return null;

            FloatList P = new FloatList(), N = nrm != null ? new FloatList() : null;
            java.util.ArrayList<int[]> skinB = new java.util.ArrayList<>();
            FloatList skinW = new FloatList();
            FloatList C = col != null ? new FloatList() : null;
            FloatList[] T = new FloatList[3];
            for (int i = 0; i < 3; i++) if (uv[i] != null) T[i] = new FloatList();
            float[] v = new float[4], tmp = new float[4], bi = new float[4], bw = new float[4];
            int billboardBone = -1;
            // Does the whole shape ride on one bone? Then keep it in that bone's space.
            int onlyBone = -2;
            for (int sm : list(sh + 0x2C)) {
                if (sm == 0) continue;
                int nb = (int) u32(b, sm);
                int bl = rel(sm + 4);
                int skin = (int) u32(b, sm + 8);
                if (skin == 2 || nb != 1 || bl == 0) {
                    onlyBone = -1;
                    break;
                }
                int bone = (int) u32(b, bl);
                if (onlyBone == -2) onlyBone = bone;
                else if (onlyBone != bone) {
                    onlyBone = -1;
                    break;
                }
            }
            boolean boneSpace = onlyBone >= 0 && onlyBone < boneWorld.length;

            for (int sm : list(sh + 0x2C)) {
                if (sm == 0) continue;
                // Bone list and skinning for this part
                int nBones = (int) u32(b, sm);
                int boneList = rel(sm + 4);
                int[] bones = new int[Math.max(0, Math.min(nBones, 256))];
                for (int i = 0; i < bones.length && boneList != 0; i++) bones[i] = (int) u32(b, boneList + i * 4);
                int skinning = (int) u32(b, sm + 8);
                for (int bone : bones) {
                    if (bone >= 0 && bone < billboard.length && billboard[bone] != 0) billboardBone = bone;
                }

                for (int face : list(sm + 0x0C)) {
                    if (face == 0) continue;
                    for (int fd : list(face)) {
                        if (fd == 0) continue;
                        boolean u16 = (u32(b, fd) & 2) != 0;
                        int mode = b[fd + 4] & 0xFF;
                        int len = (int) u32(b, fd + 8);
                        int idx = rel(fd + 0x0C);
                        if (idx == 0 || len <= 0) continue;
                        int n = u16 ? len / 2 : len;
                        int[] ix = new int[n];
                        for (int i = 0; i < n; i++) ix[i] = u16 ? u16(b, idx + i * 2) : b[idx + i] & 0xFF;
                        int[] tris = triangles(ix, mode);
                        for (int corner : tris) {
                            if (corner >= vertexCount) corner = 0;
                            // Position and where it sits: rigid parts follow their bone
                            pos.get(corner, v);
                            float x = v[0] + ox, y = v[1] + oy, z = v[2] + oz;
                            float[] m = modelWorld;
                            if (boneSpace) {
                                m = Mat.identity();
                            } else if (skinning != 2 && bones.length > 0 && boneWorld.length > 0) {
                                int which = 0;
                                if (bIdx != null) which = (int) bIdx.get(corner, bi)[0];
                                if (which < 0 || which >= bones.length) which = 0;
                                int bone = bones[which];
                                if (bone >= 0 && bone < boneWorld.length) m = Mat.mul(modelWorld, boneWorld[bone]);
                            }
                            P.add(Mat.x(m, x, y, z), Mat.y(m, x, y, z), Mat.z(m, x, y, z));
                            // Which bones move this corner, and how much
                            int[] vb = {-1, -1, -1, -1};
                            float[] vw = new float[4];
                            if (!boneSpace && bones.length > 0) {
                                if (skinning == 2 && bIdx != null) {
                                    bIdx.get(corner, bi);
                                    if (bW != null) {
                                        bW.get(corner, bw);
                                    } else {
                                        bw[0] = 1; bw[1] = bw[2] = bw[3] = 0;
                                    }
                                    int count = Math.min(4, Math.max(1, bIdx.count));
                                    for (int k = 0; k < count; k++) {
                                        int slot = (int) bi[k];
                                        if (slot >= 0 && slot < bones.length) {
                                            vb[k] = bones[slot];
                                            vw[k] = bW != null ? bw[k] : (k == 0 ? 1 : 0);
                                        }
                                    }
                                } else {
                                    int which = bIdx != null ? (int) bIdx.get(corner, bi)[0] : 0;
                                    if (which < 0 || which >= bones.length) which = 0;
                                    vb[0] = bones[which];
                                    vw[0] = 1;
                                }
                            }
                            skinB.add(vb);
                            skinW.add(vw[0], vw[1]);
                            skinW.add(vw[2], vw[3]);
                            if (N != null) {
                                nrm.get(corner, tmp);
                                float nx = Mat.rx(m, tmp[0], tmp[1], tmp[2]);
                                float ny = Mat.ry(m, tmp[0], tmp[1], tmp[2]);
                                float nz = Mat.rz(m, tmp[0], tmp[1], tmp[2]);
                                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                                if (l > 1e-6f) { nx /= l; ny /= l; nz /= l; }
                                N.add(nx, ny, nz);
                            }
                            if (C != null) {
                                col.get(corner, tmp);
                                if (col.count < 4 && col.fixed == null) tmp[3] = 1;
                                C.add(clamp01(tmp[0]), clamp01(tmp[1]), clamp01(tmp[2]));
                                C.add(clamp01(tmp[3]));
                            }
                            for (int i = 0; i < 3; i++) {
                                if (T[i] == null) continue;
                                uv[i].get(corner, tmp);
                                T[i].add(tmp[0], tmp[1]);
                            }
                        }
                    }
                }
            }
            if (P.size == 0) return null;
            Mesh mesh = new Mesh();
            mesh.position = P.toArray();
            if (N != null) mesh.normal = N.toArray();
            if (C != null) mesh.color = C.toArray();
            for (int i = 0; i < 3; i++) if (T[i] != null) mesh.uv[i] = T[i].toArray();
            if (boneSpace) mesh.bone = onlyBone;
            boolean anySkin = false;
            for (int[] vb : skinB) if (vb[0] >= 0) { anySkin = true; break; }
            if (!boneSpace && anySkin && skinB.size() == mesh.vertexCount()) {
                mesh.skinBones = new int[skinB.size() * 4];
                for (int i = 0; i < skinB.size(); i++) System.arraycopy(skinB.get(i), 0, mesh.skinBones, i * 4, 4);
                mesh.skinWeights = skinW.toArray();
            }
            if (billboardBone >= 0) {
                float[] w = Mat.mul(modelWorld, boneWorld[billboardBone]);
                mesh.billboard = true;
                mesh.pivot = new float[] {w[12], w[13], w[14]};
            }
            return mesh;
        }
    }

    /** Index list in the given PICA primitive mode, as a plain triangle list. */
    static int[] triangles(int[] ix, int mode) {
        if (mode == 1) { // strip
            int n = Math.max(0, ix.length - 2);
            int[] t = new int[n * 3];
            for (int i = 0; i < n; i++) {
                boolean odd = (i & 1) != 0;
                t[i * 3] = ix[i];
                t[i * 3 + 1] = odd ? ix[i + 2] : ix[i + 1];
                t[i * 3 + 2] = odd ? ix[i + 1] : ix[i + 2];
            }
            return t;
        }
        if (mode == 2) { // fan
            int n = Math.max(0, ix.length - 2);
            int[] t = new int[n * 3];
            for (int i = 0; i < n; i++) {
                t[i * 3] = ix[0];
                t[i * 3 + 1] = ix[i + 1];
                t[i * 3 + 2] = ix[i + 2];
            }
            return t;
        }
        int n = ix.length / 3 * 3;
        return n == ix.length ? ix : java.util.Arrays.copyOf(ix, n);
    }

    /**
     * Nintendo's texture-coordinate transform (SPICA's TextureTransform), as a 2x3 matrix:
     * u' = a*u + b*v + c, v' = d*u + e*v + f.
     */
    static float[] uvTransform(float sx, float sy, float r, float tx, float ty, int type) {
        float ca = (float) Math.cos(r), sa = (float) Math.sin(r);
        float m11 = sx * ca, m12 = sy * sa, m21 = sx * -sa, m22 = sy * ca, m41, m42;
        switch (type) {
            case 1: // SoftImage
                m41 = sx * (-ca * tx - sa * ty);
                m42 = sy * (sa * tx - ca * ty);
                break;
            case 2: // 3ds Max
                m41 = sx * ca * (-tx - 0.5f) - sx * sa * (ty - 0.5f) + 0.5f;
                m42 = sy * sa * (-tx - 0.5f) + sy * ca * (ty - 0.5f) + 0.5f;
                break;
            default: // Maya
                m41 = sx * ((0.5f * sa - 0.5f * ca) + 0.5f - tx);
                m42 = sy * ((0.5f * -sa - 0.5f * ca) + 0.5f - ty);
                break;
        }
        // Row vectors: (u, v, 1) * M
        return new float[] {m11, m21, m41, m12, m22, m42};
    }

    // ---- texture decoding ------------------------------------------------------------------

    private static final int[] TILE_ORDER = {
            0, 1, 8, 9, 2, 3, 10, 11, 16, 17, 24, 25, 18, 19, 26, 27,
            4, 5, 12, 13, 6, 7, 14, 15, 20, 21, 28, 29, 22, 23, 30, 31,
            32, 33, 40, 41, 34, 35, 42, 43, 48, 49, 56, 57, 50, 51, 58, 59,
            36, 37, 44, 45, 38, 39, 46, 47, 52, 53, 60, 61, 54, 55, 62, 63};

    private static final int[][] ETC1_MODIFIERS = {
            {2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80}, {33, 106}, {47, 183}};

    /** PICA texture (8x8 Morton tiles, or ETC1) to ARGB; null for an unknown format. */
    static int[] decodeTexture(byte[] d, int off, int len, int w, int h, int format) {
        int[] out = new int[w * h];
        if (format == 12 || format == 13) {
            decodeEtc1(d, off, len, w, h, format == 13, out);
            return out;
        }
        int bpp;
        switch (format) {
            case 0: bpp = 32; break;
            case 1: bpp = 24; break;
            case 2: case 3: case 4: case 5: case 6: bpp = 16; break;
            case 7: case 8: case 9: bpp = 8; break;
            case 10: case 11: bpp = 4; break;
            default: return null;
        }
        long need = (long) w * h * bpp / 8;
        if (need > len) return null;
        int p = off;
        boolean high = false;
        for (int ty = 0; ty < h / 8; ty++) {
            for (int tx = 0; tx < w / 8; tx++) {
                for (int i = 0; i < 64; i++) {
                    int x = tx * 8 + (TILE_ORDER[i] & 7);
                    int y = ty * 8 + (TILE_ORDER[i] >> 3);
                    int a = 255, r, g, bl;
                    switch (format) {
                        case 0: // RGBA8: bytes A B G R
                            a = d[p] & 0xFF; bl = d[p + 1] & 0xFF; g = d[p + 2] & 0xFF; r = d[p + 3] & 0xFF;
                            p += 4;
                            break;
                        case 1: // RGB8: bytes B G R
                            bl = d[p] & 0xFF; g = d[p + 1] & 0xFF; r = d[p + 2] & 0xFF;
                            p += 3;
                            break;
                        case 2: { // RGBA5551
                            int v = (d[p] & 0xFF) | (d[p + 1] & 0xFF) << 8;
                            r = x5(v >> 11); g = x5(v >> 6); bl = x5(v >> 1); a = (v & 1) != 0 ? 255 : 0;
                            p += 2;
                            break;
                        }
                        case 3: { // RGB565
                            int v = (d[p] & 0xFF) | (d[p + 1] & 0xFF) << 8;
                            r = x5(v >> 11); g = ((v >> 5) & 0x3F) << 2 | ((v >> 5) & 0x3F) >> 4; bl = x5(v);
                            p += 2;
                            break;
                        }
                        case 4: { // RGBA4
                            int v = (d[p] & 0xFF) | (d[p + 1] & 0xFF) << 8;
                            r = ((v >> 12) & 0xF) * 17; g = ((v >> 8) & 0xF) * 17;
                            bl = ((v >> 4) & 0xF) * 17; a = (v & 0xF) * 17;
                            p += 2;
                            break;
                        }
                        case 5: // LA8: bytes A L
                            a = d[p] & 0xFF; r = g = bl = d[p + 1] & 0xFF;
                            p += 2;
                            break;
                        case 6: // HILO8: two normal-map channels (like Citra)
                            g = d[p] & 0xFF; r = d[p + 1] & 0xFF; bl = 0;
                            p += 2;
                            break;
                        case 7: // L8
                            r = g = bl = d[p] & 0xFF;
                            p++;
                            break;
                        case 8: // A8 (the 3DS gives these black colour)
                            r = g = bl = 0; a = d[p] & 0xFF;
                            p++;
                            break;
                        case 9: // LA4
                            r = g = bl = ((d[p] >> 4) & 0xF) * 17; a = (d[p] & 0xF) * 17;
                            p++;
                            break;
                        case 10: { // L4
                            int v = high ? (d[p++] >> 4) & 0xF : d[p] & 0xF;
                            high = !high;
                            r = g = bl = v * 17;
                            break;
                        }
                        default: { // A4
                            int v = high ? (d[p++] >> 4) & 0xF : d[p] & 0xF;
                            high = !high;
                            r = g = bl = 0; a = v * 17;
                            break;
                        }
                    }
                    out[(h - 1 - y) * w + x] = a << 24 | r << 16 | g << 8 | bl;
                }
            }
        }
        return out;
    }

    private static int x5(int v) {
        v &= 0x1F;
        return v << 3 | v >> 2;
    }

    /** ETC1 / ETC1A4: 8x8 tiles of four 4x4 blocks, each block a little-endian 64-bit word. */
    static void decodeEtc1(byte[] d, int off, int len, int w, int h, boolean alpha, int[] out) {
        int blockSize = alpha ? 16 : 8;
        int p = off;
        int end = off + len;
        for (int ty = 0; ty < h; ty += 8) {
            for (int tx = 0; tx < w; tx += 8) {
                for (int blk = 0; blk < 4; blk++) {
                    if (p + blockSize > end || p + blockSize > d.length) return;
                    int bx = tx + (blk & 1) * 4;
                    int by = ty + (blk >> 1) * 4;
                    long alphaBits = -1L;
                    int q = p;
                    if (alpha) {
                        alphaBits = le64(d, p);
                        q = p + 8;
                    }
                    decodeEtc1Block(le64(d, q), alphaBits, alpha, bx, by, w, h, out);
                    p += blockSize;
                }
            }
        }
    }

    private static void decodeEtc1Block(long word, long alphaBits, boolean alpha, int bx, int by,
                                        int w, int h, int[] out) {
        boolean diff = ((word >> 33) & 1) != 0;
        boolean flip = ((word >> 32) & 1) != 0;
        int t1 = (int) ((word >> 37) & 7), t2 = (int) ((word >> 34) & 7);
        int r1, g1, b1, r2, g2, b2;
        if (diff) {
            int r = (int) ((word >> 59) & 0x1F), g = (int) ((word >> 51) & 0x1F), b = (int) ((word >> 43) & 0x1F);
            int dr = sign3((int) ((word >> 56) & 7)), dg = sign3((int) ((word >> 48) & 7)), db = sign3((int) ((word >> 40) & 7));
            r1 = x5(r); g1 = x5(g); b1 = x5(b);
            r2 = x5(r + dr); g2 = x5(g + dg); b2 = x5(b + db);
        } else {
            r1 = (int) ((word >> 60) & 0xF) * 17; r2 = (int) ((word >> 56) & 0xF) * 17;
            g1 = (int) ((word >> 52) & 0xF) * 17; g2 = (int) ((word >> 48) & 0xF) * 17;
            b1 = (int) ((word >> 44) & 0xF) * 17; b2 = (int) ((word >> 40) & 0xF) * 17;
        }
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                int i = x * 4 + y;
                boolean second = flip ? y >= 2 : x >= 2;
                int lsb = (int) ((word >> i) & 1), msb = (int) ((word >> (16 + i)) & 1);
                int[] mods = ETC1_MODIFIERS[second ? t2 : t1];
                int mod = (msb == 0 ? 1 : -1) * mods[lsb];
                int r = clamp255((second ? r2 : r1) + mod);
                int g = clamp255((second ? g2 : g1) + mod);
                int b = clamp255((second ? b2 : b1) + mod);
                int a = 255;
                if (alpha) a = (int) ((alphaBits >> (i * 4)) & 0xF) * 17;
                int px = bx + x, py = by + y;
                if (px < w && py < h) out[(h - 1 - py) * w + px] = a << 24 | r << 16 | g << 8 | b;
            }
        }
    }

    private static int sign3(int v) {
        return v >= 4 ? v - 8 : v;
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : v > 255 ? 255 : v;
    }

    // ---- little helpers ----------------------------------------------------------------------

    static float clamp01(float v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static boolean finite(float v) {
        return !Float.isNaN(v) && !Float.isInfinite(v) && Math.abs(v) < 1e7f;
    }

    static boolean isZero(float[] m) {
        for (int i = 0; i < 12; i++) if (m[i] != 0) return false;
        return true;
    }

    static boolean magic(byte[] b, int pos, String m) {
        if (pos < 0 || pos + m.length() > b.length) return false;
        for (int i = 0; i < m.length(); i++) if (b[pos + i] != m.charAt(i)) return false;
        return true;
    }

    static long u32(byte[] b, int pos) {
        if (pos < 0 || pos + 4 > b.length) throw new IndexOutOfBoundsException("read past the end at 0x" + Integer.toHexString(pos));
        return (b[pos] & 0xFFL) | (b[pos + 1] & 0xFFL) << 8 | (b[pos + 2] & 0xFFL) << 16 | (b[pos + 3] & 0xFFL) << 24;
    }

    static int u16(byte[] b, int pos) {
        if (pos < 0 || pos + 2 > b.length) throw new IndexOutOfBoundsException("read past the end at 0x" + Integer.toHexString(pos));
        return (b[pos] & 0xFF) | (b[pos + 1] & 0xFF) << 8;
    }

    static long le64(byte[] b, int pos) {
        return u32(b, pos) | u32(b, pos + 4) << 32;
    }

    static final class FloatList {
        float[] a = new float[256];
        int size;

        void add(float x) {
            if (size == a.length) a = java.util.Arrays.copyOf(a, size * 2);
            a[size++] = x;
        }

        void add(float x, float y) {
            add(x);
            add(y);
        }

        void add(float x, float y, float z) {
            add(x);
            add(y);
            add(z);
        }

        float[] toArray() {
            return java.util.Arrays.copyOf(a, size);
        }
    }

    /** Column-major 4x4 matrices (like OpenGL). */
    static final class Mat {
        static float[] identity() {
            float[] m = new float[16];
            m[0] = m[5] = m[10] = m[15] = 1;
            return m;
        }

        static float[] mul(float[] a, float[] b) {
            float[] r = new float[16];
            for (int c = 0; c < 4; c++) {
                for (int row = 0; row < 4; row++) {
                    float s = 0;
                    for (int k = 0; k < 4; k++) s += a[k * 4 + row] * b[c * 4 + k];
                    r[c * 4 + row] = s;
                }
            }
            return r;
        }

        /** Scale, then rotate X, Y, Z (radians), then translate: CGFX bone order. */
        static float[] srt(float[] s, float[] r, float[] t) {
            float cx = (float) Math.cos(r[0]), sx = (float) Math.sin(r[0]);
            float cy = (float) Math.cos(r[1]), sy = (float) Math.sin(r[1]);
            float cz = (float) Math.cos(r[2]), sz = (float) Math.sin(r[2]);
            // R = Rz * Ry * Rx
            float[] m = new float[16];
            m[0] = cz * cy;  m[4] = cz * sy * sx - sz * cx; m[8] = cz * sy * cx + sz * sx;
            m[1] = sz * cy;  m[5] = sz * sy * sx + cz * cx; m[9] = sz * sy * cx - cz * sx;
            m[2] = -sy;      m[6] = cy * sx;                m[10] = cy * cx;
            for (int i = 0; i < 3; i++) {
                m[i] *= s[0];
                m[4 + i] *= s[1];
                m[8 + i] *= s[2];
            }
            m[12] = t[0];
            m[13] = t[1];
            m[14] = t[2];
            m[15] = 1;
            return m;
        }

        /** Inverse of an affine matrix (rotation/scale + translation). */
        static float[] inverse(float[] m) {
            float a = m[0], b = m[4], c = m[8], d = m[1], e = m[5], f = m[9], g = m[2], h = m[6], i = m[10];
            float det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
            if (Math.abs(det) < 1e-12f) return identity();
            float s = 1 / det;
            float[] r = new float[16];
            r[0] = (e * i - f * h) * s;  r[4] = (c * h - b * i) * s;  r[8] = (b * f - c * e) * s;
            r[1] = (f * g - d * i) * s;  r[5] = (a * i - c * g) * s;  r[9] = (c * d - a * f) * s;
            r[2] = (d * h - e * g) * s;  r[6] = (b * g - a * h) * s;  r[10] = (a * e - b * d) * s;
            float tx = m[12], ty = m[13], tz = m[14];
            r[12] = -(r[0] * tx + r[4] * ty + r[8] * tz);
            r[13] = -(r[1] * tx + r[5] * ty + r[9] * tz);
            r[14] = -(r[2] * tx + r[6] * ty + r[10] * tz);
            r[15] = 1;
            return r;
        }

        static float x(float[] m, float x, float y, float z) { return m[0] * x + m[4] * y + m[8] * z + m[12]; }
        static float y(float[] m, float x, float y, float z) { return m[1] * x + m[5] * y + m[9] * z + m[13]; }
        static float z(float[] m, float x, float y, float z) { return m[2] * x + m[6] * y + m[10] * z + m[14]; }
        static float rx(float[] m, float x, float y, float z) { return m[0] * x + m[4] * y + m[8] * z; }
        static float ry(float[] m, float x, float y, float z) { return m[1] * x + m[5] * y + m[9] * z; }
        static float rz(float[] m, float x, float y, float z) { return m[2] * x + m[6] * y + m[10] * z; }
    }
}
