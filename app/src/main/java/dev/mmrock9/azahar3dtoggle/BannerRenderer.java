package dev.mmrock9.azahar3dtoggle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a {@link BannerModel} turning slowly, like the 3DS HOME Menu's top screen, either flat or
 * side by side for the glasses' 3D mode. All calls must come from the GL thread.
 */
final class BannerRenderer {

    /** Seconds for one full turn, for banners without their own animation. */
    static final float TURN_SECONDS = 12f;
    /** The HOME Menu plays banner animations at 60 frames a second. */
    static final float ANIMATION_FPS = 60f;

    /*
     * The HOME Menu's own banner camera (pycgfx's banner-camera.gltf): at (0, 1, 44.786) looking
     * straight down -Z, 30 degrees tall for the 5:3 top screen, near plane 26.5. Banners are built
     * for it: anything closer than the near plane is cut away on purpose (like the front of a sky
     * dome), so it has to be the same here.
     */
    static final float CAMERA_Y = 1f;
    static final float CAMERA_Z = 44.786f;
    static final float NEAR = 26.5f;
    static final float FAR = 1000f;
    static final float TAN_HALF_FOV = (float) Math.tan(Math.toRadians(15));
    static final float TOP_SCREEN_ASPECT = 400f / 240f;

    private static final int GL_MIRRORED_REPEAT = 0x8370;
    private final BannerGl gl;
    private BannerModel model;
    private final List<DrawMesh> meshes = new ArrayList<>();
    private final Map<String, Program> programs = new HashMap<>();
    private final List<Integer> textures = new ArrayList<>();
    /** Each lit material's lighting tables, 256 x 8 (row = reflection R/G/B, dist 0/1, Fresnel). */
    private final Map<BannerModel.Material, Integer> lutTextures = new HashMap<>();
    private String lastError;
    /** Banners turn around their own origin (where the HOME Menu turns them). */
    private final float cx = 0, cy = 0, cz = 0;

    BannerRenderer(BannerGl gl) {
        this.gl = gl;
    }

    /** The shader compile/link problem from the last setModel, if any (for the status line). */
    String lastError() {
        return lastError;
    }

    private static final class Program {
        int id;
        int mvp, mv, lut, normalMatrix, uvU, uvV, consts, bufferColor, emission, ambient, diffuse, specular, lightDir;
        int[] tex = new int[3];
    }

    private static final class DrawMesh {
        BannerModel.Mesh mesh;
        Program program;
        int[] buffers = new int[6]; // position, normal, colour, uv0, uv1, uv2 (0 = none)
        int count;
        // Re-posed every frame for parts that bend with several bones
        float[] skinnedPos;
        float[] skinnedNormal;
        FloatBuffer posBuffer;
        FloatBuffer normalBuffer;
    }

    // ---- setting up ----------------------------------------------------------------------

    /** Uploads a model (null clears). Returns false if nothing could be drawn. */
    boolean setModel(BannerModel m) {
        release();
        model = m;
        lastError = null;
        if (m == null) return false;
        for (BannerModel.Texture t : m.textures) textures.add(upload(t));
        for (BannerModel.Mesh mesh : m.meshes) {
            Program p = program(mesh.material);
            if (p == null) continue;
            if (BannerShaders.usesLuts(mesh.material, m.light) && !lutTextures.containsKey(mesh.material)) {
                lutTextures.put(mesh.material, uploadLuts(mesh.material));
            }
            DrawMesh d = new DrawMesh();
            d.mesh = mesh;
            d.program = p;
            d.count = mesh.vertexCount();
            d.buffers[0] = buffer(mesh.position);
            d.buffers[1] = buffer(mesh.normal);
            d.buffers[2] = buffer(mesh.color);
            for (int i = 0; i < 3; i++) d.buffers[3 + i] = buffer(mesh.uv[i]);
            if (mesh.skinBones != null && m.animationFrames > 0) {
                d.skinnedPos = new float[mesh.position.length];
                d.posBuffer = ByteBuffer.allocateDirect(mesh.position.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
                if (mesh.normal != null) {
                    d.skinnedNormal = new float[mesh.normal.length];
                    d.normalBuffer = ByteBuffer.allocateDirect(mesh.normal.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
                }
            }
            meshes.add(d);
        }
        // Solid parts first, then see-through ones, each in the model's own order
        final List<DrawMesh> order = new ArrayList<>(meshes);
        Collections.sort(meshes, new Comparator<DrawMesh>() {
            @Override public int compare(DrawMesh a, DrawMesh b) {
                BannerModel.Material ma = a.mesh.material, mb = b.mesh.material;
                if (ma.blend != mb.blend) return ma.blend ? 1 : -1;
                if (ma.translucencyLayer != mb.translucencyLayer) return ma.translucencyLayer - mb.translucencyLayer;
                if (a.mesh.priority != b.mesh.priority) return a.mesh.priority - b.mesh.priority;
                return order.indexOf(a) - order.indexOf(b);
            }
        });
        return !meshes.isEmpty();
    }

    /** Frees everything on the GPU. */
    void release() {
        for (DrawMesh d : meshes) {
            for (int b : d.buffers) if (b != 0) gl.deleteBuffer(b);
        }
        meshes.clear();
        for (int t : textures) if (t != 0) gl.deleteTexture(t);
        textures.clear();
        for (int t : lutTextures.values()) if (t != 0) gl.deleteTexture(t);
        lutTextures.clear();
        for (Program p : programs.values()) gl.deleteProgram(p.id);
        programs.clear();
        model = null;
    }

    private int uploadLuts(BannerModel.Material m) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(256 * 8 * 4).order(ByteOrder.nativeOrder());
        for (int row = 0; row < 8; row++) {
            BannerModel.Lut l = row < 6 ? m.luts[row] : null;
            for (int i = 0; i < 256; i++) {
                int v = l == null ? 255 : Math.max(0, Math.min(255, Math.round(l.table[i] * 255f)));
                bytes.put((byte) v).put((byte) v).put((byte) v).put((byte) 255);
            }
        }
        bytes.position(0);
        int id = gl.genTexture();
        gl.activeTexture(BannerGl.GL_TEXTURE0);
        gl.bindTexture(BannerGl.GL_TEXTURE_2D, id);
        gl.texImage2D(256, 8, bytes);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_MIN_FILTER, BannerGl.GL_LINEAR);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_MAG_FILTER, BannerGl.GL_LINEAR);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_S, BannerGl.GL_CLAMP_TO_EDGE);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_T, BannerGl.GL_CLAMP_TO_EDGE);
        return id;
    }

    private int upload(BannerModel.Texture t) {
        ByteBuffer bytes = ByteBuffer.allocateDirect(t.width * t.height * 4).order(ByteOrder.nativeOrder());
        for (int c : t.argb) {
            bytes.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
        }
        bytes.position(0);
        int id = gl.genTexture();
        gl.activeTexture(BannerGl.GL_TEXTURE0);
        gl.bindTexture(BannerGl.GL_TEXTURE_2D, id);
        gl.texImage2D(t.width, t.height, bytes);
        // No mipmaps, like the HOME Menu: banner textures are atlases, and averaged-down levels
        // blend neighbouring parts together (Mario's white gloves came out bronze from his shoes)
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_MIN_FILTER, BannerGl.GL_LINEAR);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_MAG_FILTER, BannerGl.GL_LINEAR);
        return id;
    }

    private int buffer(float[] data) {
        if (data == null || data.length == 0) return 0;
        FloatBuffer fb = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(data).position(0);
        int id = gl.genBuffer();
        gl.bindBuffer(BannerGl.GL_ARRAY_BUFFER, id);
        gl.bufferData(BannerGl.GL_ARRAY_BUFFER, fb);
        return id;
    }

    private Program program(BannerModel.Material m) {
        String frag = BannerShaders.fragment(m, model == null ? null : model.light);
        Program cached = programs.get(frag);
        if (cached != null) return cached;
        int vs = shader(BannerGl.GL_VERTEX_SHADER, BannerShaders.VERTEX);
        int fs = shader(BannerGl.GL_FRAGMENT_SHADER, frag);
        if (vs == 0 || fs == 0) {
            if (vs != 0) gl.deleteShader(vs);
            if (fs != 0) gl.deleteShader(fs);
            return null;
        }
        int id = gl.createProgram();
        gl.attachShader(id, vs);
        gl.attachShader(id, fs);
        for (int i = 0; i < BannerShaders.ATTRIBUTES.length; i++) {
            gl.bindAttribLocation(id, i, BannerShaders.ATTRIBUTES[i]);
        }
        gl.linkProgram(id);
        gl.deleteShader(vs);
        gl.deleteShader(fs);
        if (gl.getProgrami(id, BannerGl.GL_LINK_STATUS) == 0) {
            lastError = "link: " + gl.getProgramInfoLog(id);
            gl.deleteProgram(id);
            return null;
        }
        Program p = new Program();
        p.id = id;
        p.mvp = gl.getUniformLocation(id, "uMvp");
        p.normalMatrix = gl.getUniformLocation(id, "uNormalMatrix");
        p.mv = gl.getUniformLocation(id, "uMv");
        p.lut = gl.getUniformLocation(id, "uLut");
        p.uvU = gl.getUniformLocation(id, "uUvU");
        p.uvV = gl.getUniformLocation(id, "uUvV");
        p.consts = gl.getUniformLocation(id, "uConst");
        p.bufferColor = gl.getUniformLocation(id, "uBufferColor");
        p.emission = gl.getUniformLocation(id, "uEmission");
        p.ambient = gl.getUniformLocation(id, "uAmbient");
        p.diffuse = gl.getUniformLocation(id, "uDiffuse");
        p.specular = gl.getUniformLocation(id, "uSpecular");
        p.lightDir = gl.getUniformLocation(id, "uLightDir");
        for (int i = 0; i < 3; i++) p.tex[i] = gl.getUniformLocation(id, "uTex" + i);
        programs.put(frag, p);
        return p;
    }

    private int shader(int type, String src) {
        int s = gl.createShader(type);
        gl.shaderSource(s, src);
        gl.compileShader(s);
        if (gl.getShaderi(s, BannerGl.GL_COMPILE_STATUS) == 0) {
            lastError = "compile: " + gl.getShaderInfoLog(s);
            gl.deleteShader(s);
            return 0;
        }
        return s;
    }

    // ---- drawing --------------------------------------------------------------------------

    /**
     * Draws one frame filling width x height.
     *
     * @param seconds time, for the turning
     * @param stereo  side by side: left eye in the left half, right eye in the right half
     * @param depth   0-1, how strong the 3D is
     */
    void draw(int width, int height, float seconds, boolean stereo, float depth, float[] clear) {
        gl.disable(BannerGl.GL_SCISSOR_TEST);
        gl.viewport(0, 0, width, height);
        gl.clearColor(clear[0], clear[1], clear[2], clear[3]);
        gl.depthMask(true);
        gl.clear(BannerGl.GL_COLOR_BUFFER_BIT | BannerGl.GL_DEPTH_BUFFER_BIT);
        if (model == null || meshes.isEmpty()) return;
        // The banner's own animation, or a slow turn when it has none
        float angle = 0;
        float[][] pose;
        if (model.animationFrames > 0) {
            float f = seconds * ANIMATION_FPS;
            f = model.animationLoops ? f % model.animationFrames : Math.min(f, model.animationFrames);
            pose = model.pose(f);
        } else {
            angle = (float) ((seconds % TURN_SECONDS) / TURN_SECONDS * Math.PI * 2);
            pose = model.pose(0);
        }
        // Parts that bend with several bones: re-pose and re-upload once per frame
        if (model.animationFrames > 0) {
            float[][] skinM = null;
            for (DrawMesh d : meshes) {
                if (d.skinnedPos == null) continue;
                if (skinM == null) skinM = model.skinMatrices(pose);
                BannerModel.skin(d.mesh, skinM, d.skinnedPos, d.skinnedNormal);
                d.posBuffer.position(0);
                d.posBuffer.put(d.skinnedPos).position(0);
                gl.bindBuffer(BannerGl.GL_ARRAY_BUFFER, d.buffers[0]);
                gl.bufferData(BannerGl.GL_ARRAY_BUFFER, d.posBuffer);
                if (d.skinnedNormal != null && d.buffers[1] != 0) {
                    d.normalBuffer.position(0);
                    d.normalBuffer.put(d.skinnedNormal).position(0);
                    gl.bindBuffer(BannerGl.GL_ARRAY_BUFFER, d.buffers[1]);
                    gl.bufferData(BannerGl.GL_ARRAY_BUFFER, d.normalBuffer);
                }
            }
        }
        if (!stereo) {
            drawEye(0, 0, width, height, angle, pose, 0);
            return;
        }
        int half = width / 2;
        // Depth as a percentage like Azahar's: 100% puts the far background about 2% of the
        // picture apart between the eyes (comfortable); higher goes stronger, 0% is flat
        float eye = 0.1f * Math.max(0f, Math.min(2.55f, depth));
        gl.enable(BannerGl.GL_SCISSOR_TEST);
        gl.scissor(0, 0, half, height);
        drawEye(0, 0, half, height, angle, pose, -eye);
        gl.scissor(half, 0, width - half, height);
        drawEye(half, 0, width - half, height, angle, pose, eye);
        gl.disable(BannerGl.GL_SCISSOR_TEST);
    }

    /** eye: -x for the left eye, +x for the right, as a fraction of the model's size. */
    private void drawEye(int x, int y, int w, int h, float angle, float[][] pose, float eye) {
        gl.viewport(x, y, w, h);
        float aspect = h > 0 ? (float) w / h : 1;
        // The HOME Menu camera; a narrower view than 5:3 widens it so the sides still fit
        float tanY = TAN_HALF_FOV;
        if (aspect < TOP_SCREEN_ASPECT) tanY = TAN_HALF_FOV * TOP_SCREEN_ASPECT / aspect;
        float near = NEAR, far = FAR, dist = CAMERA_Z;
        float top = near * tanY, right = top * aspect;
        // Off-axis eyes so the banner's origin plane sits at screen depth
        float sep = eye * 12f;
        float shift = sep * near / dist;
        float[] proj = frustum(-right - shift, right - shift, -top, top, near, far);
        float[] view = translate(-sep, -CAMERA_Y, -dist);
        float[] spin = rotateY(angle);
        float[] model = mul(spin, translate(-cx, -cy, -cz));
        float[] light = normalize(new float[] {-0.45f, 0.6f, 0.65f});

        gl.enable(BannerGl.GL_DEPTH_TEST);
        gl.depthFunc(BannerGl.GL_LEQUAL);
        for (DrawMesh d : meshes) {
            BannerModel.Mesh mesh = d.mesh;
            BannerModel.Material mat = mesh.material;
            float[] m = model;
            boolean onBone = mesh.bone >= 0 && mesh.bone < pose.length;
            if (onBone) m = mul(model, pose[mesh.bone]);
            if (mesh.billboard && onBone) {
                // Keep facing the viewer: go where the bone goes, without its turn
                float[] at = transform(m, new float[] {0, 0, 0});
                m = translate(at[0], at[1], at[2]);
            } else if (mesh.billboard && mesh.pivot != null) {
                float[] p = {mesh.pivot[0] - cx, mesh.pivot[1] - cy, mesh.pivot[2] - cz};
                float[] r = transform(spin, p);
                m = translate(r[0] - mesh.pivot[0], r[1] - mesh.pivot[1], r[2] - mesh.pivot[2]);
            }
            float[] mv = mul(view, m);
            float[] mvp = mul(proj, mv);
            Program p = d.program;
            gl.useProgram(p.id);
            gl.uniformMatrix4fv(p.mvp, mvp);
            gl.uniformMatrix3fv(p.normalMatrix, normalMatrix(mv));
            gl.uniformMatrix4fv(p.mv, mv);
            Integer lutTex = lutTextures.get(mat);
            gl.activeTexture(BannerGl.GL_TEXTURE0 + 3);
            gl.bindTexture(BannerGl.GL_TEXTURE_2D, lutTex == null ? 0 : lutTex);
            gl.uniform1i(p.lut, 3);
            float[] uvU = new float[9], uvV = new float[9];
            for (int i = 0; i < 3; i++) {
                float[] t = mat.uvMatrix[i];
                uvU[i * 3] = t[0]; uvU[i * 3 + 1] = t[1]; uvU[i * 3 + 2] = t[2];
                uvV[i * 3] = t[3]; uvV[i * 3 + 1] = t[4]; uvV[i * 3 + 2] = t[5];
            }
            gl.uniform3fv(p.uvU, 3, uvU);
            gl.uniform3fv(p.uvV, 3, uvV);
            float[] consts = new float[24];
            if (mat.stages != null) {
                for (int i = 0; i < 6; i++) System.arraycopy(mat.stages[i].constant, 0, consts, i * 4, 4);
            }
            gl.uniform4fv(p.consts, 6, consts);
            gl.uniform4fv(p.bufferColor, 1, mat.bufferColor);
            gl.uniform4fv(p.emission, 1, mat.emission);
            gl.uniform4fv(p.ambient, 1, mat.ambient);
            gl.uniform4fv(p.diffuse, 1, mat.diffuse);
            gl.uniform4fv(p.specular, 1, mat.specular0);
            gl.uniform3fv(p.lightDir, 1, light);
            for (int i = 0; i < 3; i++) {
                gl.activeTexture(BannerGl.GL_TEXTURE0 + i);
                int tex = mat.texture[i] >= 0 && mat.texture[i] < textures.size() ? textures.get(mat.texture[i]) : 0;
                gl.bindTexture(BannerGl.GL_TEXTURE_2D, tex);
                if (tex != 0) {
                    gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_S, mat.clampU[i]
                            ? BannerGl.GL_CLAMP_TO_EDGE : mat.mirrorU[i] ? GL_MIRRORED_REPEAT : BannerGl.GL_REPEAT);
                    gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_T, mat.clampV[i]
                            ? BannerGl.GL_CLAMP_TO_EDGE : mat.mirrorV[i] ? GL_MIRRORED_REPEAT : BannerGl.GL_REPEAT);
                }
                gl.uniform1i(p.tex[i], i);
            }

            // Fixed-function state
            if (mat.cull == 0) {
                gl.disable(BannerGl.GL_CULL_FACE);
            } else {
                gl.enable(BannerGl.GL_CULL_FACE);
                gl.cullFace(mat.cull == 1 ? BannerGl.GL_FRONT : BannerGl.GL_BACK);
            }
            if (mat.depthTest) gl.enable(BannerGl.GL_DEPTH_TEST); else gl.disable(BannerGl.GL_DEPTH_TEST);
            if (mat.polygonOffset != 0) {
                gl.enable(BannerGl.GL_POLYGON_OFFSET_FILL);
                float u = mat.polygonOffset;
                gl.polygonOffset(Math.signum(u), u * 2);
            } else {
                gl.disable(BannerGl.GL_POLYGON_OFFSET_FILL);
            }
            gl.depthMask(mat.depthWrite);
            if (mat.blend) {
                gl.enable(BannerGl.GL_BLEND);
                gl.blendFuncSeparate(blendFactor(mat.blendSrc), blendFactor(mat.blendDst),
                        blendFactor(mat.blendSrcA), blendFactor(mat.blendDstA));
                gl.blendEquationSeparate(blendEquation(mat.blendEq), blendEquation(mat.blendEqA));
                gl.blendColor(mat.blendColor[0], mat.blendColor[1], mat.blendColor[2], mat.blendColor[3]);
            } else {
                gl.disable(BannerGl.GL_BLEND);
            }

            attribute(0, d.buffers[0], 3, 0, 0, 0, 1);
            attribute(1, d.buffers[1], 3, 0, 0, 1, 0);
            attribute(2, d.buffers[2], 4, 1, 1, 1, 1);
            for (int i = 0; i < 3; i++) attribute(3 + i, d.buffers[3 + i], 2, 0, 0, 0, 0);
            gl.drawArrays(BannerGl.GL_TRIANGLES, 0, d.count);
        }
        for (int i = 0; i < 6; i++) gl.disableVertexAttribArray(i);
        gl.bindBuffer(BannerGl.GL_ARRAY_BUFFER, 0);
        gl.disable(BannerGl.GL_BLEND);
        gl.blendEquationSeparate(BannerGl.GL_FUNC_ADD, BannerGl.GL_FUNC_ADD);
        gl.disable(BannerGl.GL_CULL_FACE);
        gl.disable(BannerGl.GL_POLYGON_OFFSET_FILL);
        gl.depthMask(true);
    }

    /** Binds a vertex buffer, or a constant value (x, y, z, w) when there's no buffer. */
    private void attribute(int index, int buffer, int size, float x, float y, float z, float w) {
        if (buffer == 0) {
            gl.disableVertexAttribArray(index);
            gl.vertexAttrib4f(index, x, y, z, w);
            return;
        }
        gl.bindBuffer(BannerGl.GL_ARRAY_BUFFER, buffer);
        gl.enableVertexAttribArray(index);
        gl.vertexAttribPointer(index, size, 0, 0);
    }

    /** PICA blend equation to GL (min/max are GL_EXT_blend_minmax, on every phone GPU). */
    static int blendEquation(int pica) {
        switch (pica) {
            case 1: return 0x800A; // GL_FUNC_SUBTRACT
            case 2: return 0x800B; // GL_FUNC_REVERSE_SUBTRACT
            case 3: return 0x8007; // GL_MIN
            case 4: return 0x8008; // GL_MAX
            default: return BannerGl.GL_FUNC_ADD;
        }
    }

    static int blendFactor(int pica) {
        switch (pica) {
            case 0: return 0;           // GL_ZERO
            case 1: return 1;           // GL_ONE
            case 2: return 0x0300;      // GL_SRC_COLOR
            case 3: return 0x0301;
            case 4: return 0x0306;      // GL_DST_COLOR
            case 5: return 0x0307;
            case 6: return 0x0302;      // GL_SRC_ALPHA
            case 7: return 0x0303;
            case 8: return 0x0304;      // GL_DST_ALPHA
            case 9: return 0x0305;
            case 10: return 0x8001;     // GL_CONSTANT_COLOR
            case 11: return 0x8002;
            case 12: return 0x8003;     // GL_CONSTANT_ALPHA
            case 13: return 0x8004;
            case 14: return 0x0308;     // GL_SRC_ALPHA_SATURATE
            default: return 1;
        }
    }

    // ---- column-major 4x4 matrices -------------------------------------------------------

    static float[] mul(float[] a, float[] b) {
        return BannerModel.Mat.mul(a, b);
    }

    static float[] translate(float x, float y, float z) {
        float[] m = BannerModel.Mat.identity();
        m[12] = x;
        m[13] = y;
        m[14] = z;
        return m;
    }

    static float[] rotateX(float a) {
        float[] m = BannerModel.Mat.identity();
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        m[5] = c; m[6] = s; m[9] = -s; m[10] = c;
        return m;
    }

    static float[] rotateY(float a) {
        float[] m = BannerModel.Mat.identity();
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        m[0] = c; m[2] = -s; m[8] = s; m[10] = c;
        return m;
    }

    static float[] frustum(float l, float r, float b, float t, float n, float f) {
        float[] m = new float[16];
        m[0] = 2 * n / (r - l);
        m[5] = 2 * n / (t - b);
        m[8] = (r + l) / (r - l);
        m[9] = (t + b) / (t - b);
        m[10] = -(f + n) / (f - n);
        m[11] = -1;
        m[14] = -2 * f * n / (f - n);
        return m;
    }

    static float[] transform(float[] m, float[] p) {
        return new float[] {
                BannerModel.Mat.x(m, p[0], p[1], p[2]),
                BannerModel.Mat.y(m, p[0], p[1], p[2]),
                BannerModel.Mat.z(m, p[0], p[1], p[2])};
    }

    /** The rotation part, normalised per column (the model may be scaled). */
    static float[] normalMatrix(float[] m) {
        float[] n = new float[9];
        for (int c = 0; c < 3; c++) {
            float x = m[c * 4], y = m[c * 4 + 1], z = m[c * 4 + 2];
            float l = (float) Math.sqrt(x * x + y * y + z * z);
            if (l < 1e-6f) l = 1;
            n[c * 3] = x / l;
            n[c * 3 + 1] = y / l;
            n[c * 3 + 2] = z / l;
        }
        return n;
    }

    static float[] normalize(float[] v) {
        float l = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new float[] {v[0] / l, v[1] / l, v[2] / l};
    }
}
