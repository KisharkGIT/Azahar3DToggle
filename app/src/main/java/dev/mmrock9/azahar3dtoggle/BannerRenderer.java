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

    private final BannerGl gl;
    private BannerModel model;
    private final List<DrawMesh> meshes = new ArrayList<>();
    private final Map<String, Program> programs = new HashMap<>();
    private final List<Integer> textures = new ArrayList<>();
    private String lastError;
    /** Framing: middle of the model, its reach around the turning axis, and its half height. */
    private float cx, cy, cz, reachXZ = 1, halfHeight = 1;

    BannerRenderer(BannerGl gl) {
        this.gl = gl;
    }

    /** The shader compile/link problem from the last setModel, if any (for the status line). */
    String lastError() {
        return lastError;
    }

    private static final class Program {
        int id;
        int mvp, normalMatrix, uvU, uvV, consts, bufferColor, emission, ambient, diffuse, specular, lightDir;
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
        frame(m);
        for (BannerModel.Texture t : m.textures) textures.add(upload(t));
        for (BannerModel.Mesh mesh : m.meshes) {
            Program p = program(mesh.material);
            if (p == null) continue;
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

    /**
     * Works out where to look: the middle of everything the model covers over its whole
     * animation (or its turn), how far it reaches around the vertical axis, and how tall it is.
     */
    private void frame(BannerModel m) {
        int samples = m.animationFrames > 0 ? 24 : 1;
        float[][][] poses = new float[samples][][];
        for (int s = 0; s < samples; s++) poses[s] = m.pose(m.animationFrames * s / samples);
        float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (float[][] pose : poses) {
            float[][] skinM = m.animationFrames > 0 ? m.skinMatrices(pose) : null;
            for (BannerModel.Mesh mesh : m.meshes) {
                float[] w = mesh.bone >= 0 && mesh.bone < pose.length ? pose[mesh.bone] : null;
                float[] p = mesh.position;
                if (skinM != null && mesh.skinBones != null) {
                    p = new float[mesh.position.length];
                    BannerModel.skin(mesh, skinM, p, null);
                }
                for (int i = 0; i + 2 < p.length; i += 3) {
                    float[] v = w == null ? new float[] {p[i], p[i + 1], p[i + 2]}
                            : transform(w, new float[] {p[i], p[i + 1], p[i + 2]});
                    for (int k = 0; k < 3; k++) {
                        lo[k] = Math.min(lo[k], v[k]);
                        hi[k] = Math.max(hi[k], v[k]);
                    }
                }
            }
        }
        cx = (lo[0] + hi[0]) / 2;
        cy = (lo[1] + hi[1]) / 2;
        cz = (lo[2] + hi[2]) / 2;
        float rxz = 0, ry = 0;
        for (float[][] pose : poses) {
            float[][] skinM = m.animationFrames > 0 ? m.skinMatrices(pose) : null;
            for (BannerModel.Mesh mesh : m.meshes) {
                float[] w = mesh.bone >= 0 && mesh.bone < pose.length ? pose[mesh.bone] : null;
                float[] p = mesh.position;
                if (skinM != null && mesh.skinBones != null) {
                    p = new float[mesh.position.length];
                    BannerModel.skin(mesh, skinM, p, null);
                }
                for (int i = 0; i + 2 < p.length; i += 3) {
                    float[] v = w == null ? new float[] {p[i], p[i + 1], p[i + 2]}
                            : transform(w, new float[] {p[i], p[i + 1], p[i + 2]});
                    float dx = v[0] - cx, dz = v[2] - cz;
                    rxz = Math.max(rxz, dx * dx + dz * dz);
                    ry = Math.max(ry, Math.abs(v[1] - cy));
                }
            }
        }
        reachXZ = Math.max((float) Math.sqrt(rxz), 1e-3f);
        halfHeight = Math.max(ry, 1e-3f);
    }

    /** Frees everything on the GPU. */
    void release() {
        for (DrawMesh d : meshes) {
            for (int b : d.buffers) if (b != 0) gl.deleteBuffer(b);
        }
        meshes.clear();
        for (int t : textures) if (t != 0) gl.deleteTexture(t);
        textures.clear();
        for (Program p : programs.values()) gl.deleteProgram(p.id);
        programs.clear();
        model = null;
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
        boolean pot = (t.width & (t.width - 1)) == 0 && (t.height & (t.height - 1)) == 0;
        if (pot) gl.generateMipmap(BannerGl.GL_TEXTURE_2D);
        gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_MIN_FILTER,
                pot ? BannerGl.GL_LINEAR_MIPMAP_LINEAR : BannerGl.GL_LINEAR);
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
        String frag = BannerShaders.fragment(m);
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
        float eye = 0.18f * Math.max(0f, Math.min(2.55f, depth));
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
        float halfFov = (float) Math.toRadians(17);
        float tanY = (float) Math.tan(halfFov), tanX = tanY * aspect;
        // Close enough to fill the view, far enough that no turn pokes out of it
        float radius = (float) Math.sqrt(reachXZ * reachXZ + halfHeight * halfHeight);
        float dist = Math.max(halfHeight / tanY, reachXZ / tanX) * 1.1f + reachXZ;
        float near = Math.max(dist - radius * 2, dist * 0.02f), far = dist + radius * 2;
        float top = near * (float) Math.tan(halfFov), right = top * aspect;
        // Off-axis eyes so the model's middle sits at screen depth
        float sep = eye * radius;
        float shift = sep * near / dist;
        float[] proj = frustum(-right - shift, right - shift, -top, top, near, far);
        float[] view = mul(translate(-sep, 0, -dist), rotateX((float) Math.toRadians(10)));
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
                    gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_S,
                            mat.clampU[i] ? BannerGl.GL_CLAMP_TO_EDGE : BannerGl.GL_REPEAT);
                    gl.texParameteri(BannerGl.GL_TEXTURE_2D, BannerGl.GL_TEXTURE_WRAP_T,
                            mat.clampV[i] ? BannerGl.GL_CLAMP_TO_EDGE : BannerGl.GL_REPEAT);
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
