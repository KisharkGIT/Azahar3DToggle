package dev.mmrock9.azahar3dtoggle;

/**
 * GLSL ES 1.00 shaders for banner models. The fragment shader is written per material: it runs
 * the material's texture-combiner stages the way the 3DS GPU does (following Citra), with a
 * simple stand-in for the 3DS's fragment lighting.
 */
final class BannerShaders {

    private BannerShaders() {}

    static final String[] ATTRIBUTES = {"aPos", "aNormal", "aColor", "aUv0", "aUv1", "aUv2"};

    static final String VERTEX =
            "attribute vec3 aPos;\n"
            + "attribute vec3 aNormal;\n"
            + "attribute vec4 aColor;\n"
            + "attribute vec2 aUv0;\n"
            + "attribute vec2 aUv1;\n"
            + "attribute vec2 aUv2;\n"
            + "uniform mat4 uMvp;\n"
            + "uniform mat3 uNormalMatrix;\n"
            + "uniform mat4 uMv;\n"
            + "varying vec3 vNormal;\n"
            + "varying vec3 vView;\n"
            + "varying vec4 vColor;\n"
            + "varying vec2 vUv0;\n"
            + "varying vec2 vUv1;\n"
            + "varying vec2 vUv2;\n"
            + "void main() {\n"
            + "  gl_Position = uMvp * vec4(aPos, 1.0);\n"
            + "  vNormal = uNormalMatrix * aNormal;\n"
            + "  vView = -(uMv * vec4(aPos, 1.0)).xyz;\n"
            + "  vColor = aColor;\n"
            + "  vUv0 = aUv0;\n"
            + "  vUv1 = aUv1;\n"
            + "  vUv2 = aUv2;\n"
            + "}\n";

    /** The fragment shader for one material. */
    static String fragment(BannerModel.Material m) {
        return fragment(m, null);
    }

    static boolean usesLuts(BannerModel.Material m, BannerModel.Light light) {
        if (light == null || !m.fragmentLighting) return false;
        for (BannerModel.Lut l : m.luts) if (l != null) return true;
        return false;
    }

    private static String num(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) v = 0;
        String t = Float.toString(v);
        return t.contains("E") ? String.format(java.util.Locale.US, "%.8f", v) : t;
    }

    private static String vec3(float[] a) {
        return "vec3(" + num(a[0]) + ", " + num(a[1]) + ", " + num(a[2]) + ")";
    }

    private static String vec3(float[] a, float[] b) {
        return vec3(new float[] {a[0] * b[0], a[1] * b[1], a[2] * b[2]});
    }

    private static final String[] LUT_INPUTS = {"nh", "vh", "nv", "ln", "1.0", "1.0"};

    /** scale * table(input) for the material's LUT at row i (of 8 rows in uLut). */
    private static String lut(BannerModel.Lut l, int row) {
        String x = LUT_INPUTS[Math.max(0, Math.min(5, l.input))];
        String u = l.abs
                ? "(clamp(abs(" + x + "), 0.0, 1.0) * 255.0 + 0.5) / 256.0"
                : "(clamp(" + x + " * 128.0 + 128.0, 0.0, 255.0) + 0.5) / 256.0";
        return "(" + num(l.scale) + " * texture2D(uLut, vec2(" + u + ", " + num((row + 0.5f) / 8f) + ")).r)";
    }

    /**
     * The 3DS's fragment lighting for one directional light, the way Citra writes it. The
     * NintendoWare runtime multiplies the material's colours into the light's, so both go in.
     */
    private static void realLighting(StringBuilder s, BannerModel.Material m, BannerModel.Light L) {
        BannerModel.Lut[] t = m.luts;
        int f = m.lightingFlags;
        s.append("  vec3 v = normalize(vView);\n")
                .append("  vec3 l = ").append(vec3(L.toLight)).append(";\n")
                .append("  vec3 hv = normalize(l + v);\n")
                .append("  float ln = dot(l, n);\n")
                .append("  float nh = dot(n, hv);\n")
                .append("  float vh = dot(v, hv);\n")
                .append("  float nv = dot(n, v);\n")
                .append("  float dotp = ").append(L.twoSided ? "abs(ln)" : "max(ln, 0.0)").append(";\n")
                .append("  float clampH = ").append((f & 1) != 0 ? "ln <= 0.0 ? 0.0 : 1.0" : "1.0").append(";\n")
                .append("  float d0 = ").append((f & 2) != 0 && t[3] != null ? lut(t[3], 3) : "1.0").append(";\n")
                .append("  float d1 = ").append((f & 4) != 0 && t[4] != null ? lut(t[4], 4) : "1.0").append(";\n");
        if ((f & 16) != 0 && t[0] != null) {
            s.append("  float rr = ").append(lut(t[0], 0)).append(";\n")
                    .append("  vec3 refl = vec3(rr, ").append(t[1] != null ? lut(t[1], 1) : "rr").append(", ")
                    .append(t[2] != null ? lut(t[2], 2) : "rr").append(");\n");
        } else {
            s.append("  vec3 refl = vec3(1.0);\n");
        }
        s.append("  vec3 diffuseSum = ").append(vec3(m.diffuse, L.diffuse)).append(" * dotp + ")
                .append(vec3(m.ambient, L.ambient)).append(" + ").append(vec3(m.emission)).append(";\n")
                .append("  vec3 specularSum = (d0 * ").append(vec3(m.specular0, L.specular0))
                .append(" + d1 * refl * ").append(vec3(m.specular1, L.specular1)).append(") * clampH;\n")
                .append("  vec4 fragPrimary = vec4(clamp(diffuseSum, 0.0, 1.0), 1.0);\n")
                .append("  vec4 fragSecondary = vec4(clamp(specularSum, 0.0, 1.0), 1.0);\n");
        if (t[5] != null && m.fresnelSelector != 0) {
            s.append("  float fres = clamp(").append(lut(t[5], 5)).append(", 0.0, 1.0);\n");
            if ((m.fresnelSelector & 1) != 0) s.append("  fragPrimary.a = fres;\n");
            if ((m.fresnelSelector & 2) != 0) s.append("  fragSecondary.a = fres;\n");
        }
    }

    /** The fragment shader for one material, lit by the banner's own light when it has one. */
    static String fragment(BannerModel.Material m, BannerModel.Light light) {
        StringBuilder s = new StringBuilder();
        s.append("precision mediump float;\n")
                .append("uniform sampler2D uTex0;\n")
                .append("uniform sampler2D uTex1;\n")
                .append("uniform sampler2D uTex2;\n")
                .append("uniform vec3 uUvU[3];\n")
                .append("uniform vec3 uUvV[3];\n")
                .append("uniform vec4 uConst[6];\n")
                .append("uniform vec4 uBufferColor;\n")
                .append("uniform vec4 uEmission;\n")
                .append("uniform vec4 uAmbient;\n")
                .append("uniform vec4 uDiffuse;\n")
                .append("uniform vec4 uSpecular;\n")
                .append("uniform vec3 uLightDir;\n")
                .append("uniform sampler2D uLut;\n")
                .append("varying vec3 vNormal;\n")
                .append("varying vec3 vView;\n")
                .append("varying vec4 vColor;\n")
                .append("varying vec2 vUv0;\n")
                .append("varying vec2 vUv1;\n")
                .append("varying vec2 vUv2;\n")
                .append("void main() {\n")
                .append("  vec3 n = normalize(vNormal);\n");

        // Texture units
        for (int i = 0; i < 3; i++) {
            if (m.texture[i] < 0) {
                s.append("  vec4 tex").append(i).append(" = vec4(0.0, 0.0, 0.0, 1.0);\n");
                continue;
            }
            String uv;
            switch (m.mapping[i]) {
                case 1: // cube environment map: approximated with the sphere mapping
                case 2: // sphere environment map
                    uv = "(n.xy * 0.5 + 0.5)";
                    break;
                default:
                    uv = "vUv" + Math.max(0, Math.min(2, m.uvSource[i]));
                    break;
            }
            s.append("  vec3 c").append(i).append(" = vec3(").append(uv).append(", 1.0);\n");
            s.append("  vec4 tex").append(i).append(" = texture2D(uTex").append(i)
                    .append(", vec2(dot(uUvU[").append(i).append("], c").append(i)
                    .append("), dot(uUvV[").append(i).append("], c").append(i).append(")));\n");
        }

        if (m.fragmentLighting && light != null) {
            realLighting(s, m, light);
        } else if (m.fragmentLighting) {
            // Stand-in for banners without a light: one from the viewer's upper left, plus ambient
            s.append("  float d = max(dot(n, normalize(uLightDir)), 0.0);\n")
                    .append("  vec3 h = normalize(normalize(uLightDir) + vec3(0.0, 0.0, 1.0));\n")
                    .append("  float sp = pow(max(dot(n, h), 0.0), 24.0);\n")
                    .append("  vec4 fragPrimary = vec4(clamp(uEmission.rgb + uAmbient.rgb * 0.35"
                            + " + uDiffuse.rgb * (0.3 + 0.7 * d), 0.0, 1.0), uDiffuse.a);\n")
                    .append("  vec4 fragSecondary = vec4(clamp(uSpecular.rgb * sp, 0.0, 1.0), 1.0);\n");
        } else {
            s.append("  vec4 fragPrimary = vec4(0.0);\n")
                    .append("  vec4 fragSecondary = vec4(0.0);\n");
        }

        if (m.stages == null) {
            // Unknown combiner setup: texture 0 (if any) times the vertex colour, lit a little
            s.append("  vec4 outColor = vColor;\n");
            if (m.texture[0] >= 0) s.append("  outColor *= tex0;\n");
            s.append("  float lit = 0.55 + 0.45 * max(dot(n, normalize(uLightDir)), 0.0);\n")
                    .append("  outColor.rgb *= lit;\n");
        } else {
            s.append("  vec4 buf = vec4(0.0);\n")
                    .append("  vec4 nextBuf = uBufferColor;\n")
                    .append("  vec4 prev = vec4(0.0);\n")
                    .append("  vec3 cs0; vec3 cs1; vec3 cs2; float as0; float as1; float as2;\n")
                    .append("  vec3 rc; float ra;\n");
            int updateRgb = (m.updateBuffer >> 8) & 0xF;
            int updateA = (m.updateBuffer >> 12) & 0xF;
            for (int i = 0; i < 6; i++) {
                BannerModel.TevStage st = m.stages[i];
                if (!passThrough(st)) {
                    for (int k = 0; k < 3; k++) {
                        s.append("  cs").append(k).append(" = ")
                                .append(colorOp((st.operand >> (k * 4)) & 0xF, source((st.source >> (k * 4)) & 0xF, i)))
                                .append(";\n");
                        s.append("  as").append(k).append(" = ")
                                .append(alphaOp((st.operand >> (12 + k * 4)) & 0x7,
                                        source((st.source >> (16 + k * 4)) & 0xF, i)))
                                .append(";\n");
                    }
                    int colorMode = st.combiner & 0xF;
                    int alphaMode = (st.combiner >> 16) & 0xF;
                    s.append("  rc = ").append(combineColor(colorMode)).append(";\n");
                    if (colorMode == 7) {
                        s.append("  ra = rc.r;\n"); // DOT3_RGBA writes the dot product to alpha too
                    } else {
                        s.append("  ra = ").append(combineAlpha(alphaMode)).append(";\n");
                    }
                    s.append("  prev = vec4(clamp(rc * ").append(scale(st.scale & 3))
                            .append(", 0.0, 1.0), clamp(ra * ").append(scale((st.scale >> 16) & 3))
                            .append(", 0.0, 1.0));\n");
                }
                s.append("  buf = nextBuf;\n");
                if (i < 4 && (updateRgb & (1 << i)) != 0) s.append("  nextBuf.rgb = prev.rgb;\n");
                if (i < 4 && (updateA & (1 << i)) != 0) s.append("  nextBuf.a = prev.a;\n");
            }
            s.append("  vec4 outColor = prev;\n");
        }

        if (m.alphaTest) {
            String test = alphaTest(m.alphaFunc, "outColor.a", fmt(m.alphaRef));
            if (test != null) s.append("  if (!(").append(test).append(")) discard;\n");
        }
        s.append("  gl_FragColor = outColor;\n}\n");
        return s.toString();
    }

    /** A stage that only passes the previous result on (Citra skips these too). */
    static boolean passThrough(BannerModel.TevStage st) {
        return (st.combiner & 0xF) == 0 && ((st.combiner >> 16) & 0xF) == 0
                && (st.source & 0xF) == 0xF && ((st.source >> 16) & 0xF) == 0xF
                && (st.operand & 0xF) == 0 && ((st.operand >> 12) & 7) == 0
                && (st.scale & 3) == 0 && ((st.scale >> 16) & 3) == 0;
    }

    private static String source(int src, int stage) {
        switch (src) {
            case 0: return "vColor";
            case 1: return "fragPrimary";
            case 2: return "fragSecondary";
            case 3: return "tex0";
            case 4: return "tex1";
            case 5: return "tex2";
            case 0xD: return "buf";
            case 0xE: return "uConst[" + stage + "]";
            case 0xF: return "prev";
            default: return "vec4(0.0)";
        }
    }

    private static String colorOp(int op, String v) {
        switch (op) {
            case 1: return "(vec3(1.0) - " + v + ".rgb)";
            case 2: return v + ".aaa";
            case 3: return "(vec3(1.0) - " + v + ".aaa)";
            case 4: return v + ".rrr";
            case 5: return "(vec3(1.0) - " + v + ".rrr)";
            case 8: return v + ".ggg";
            case 9: return "(vec3(1.0) - " + v + ".ggg)";
            case 0xC: return v + ".bbb";
            case 0xD: return "(vec3(1.0) - " + v + ".bbb)";
            default: return v + ".rgb";
        }
    }

    private static String alphaOp(int op, String v) {
        switch (op) {
            case 1: return "(1.0 - " + v + ".a)";
            case 2: return v + ".r";
            case 3: return "(1.0 - " + v + ".r)";
            case 4: return v + ".g";
            case 5: return "(1.0 - " + v + ".g)";
            case 6: return v + ".b";
            case 7: return "(1.0 - " + v + ".b)";
            default: return v + ".a";
        }
    }

    private static String combineColor(int mode) {
        switch (mode) {
            case 1: return "cs0 * cs1";
            case 2: return "cs0 + cs1";
            case 3: return "cs0 + cs1 - vec3(0.5)";
            case 4: return "cs0 * cs2 + cs1 * (vec3(1.0) - cs2)";
            case 5: return "cs0 - cs1";
            case 6:
            case 7: return "vec3(4.0 * dot(cs0 - vec3(0.5), cs1 - vec3(0.5)))";
            case 8: return "cs0 * cs1 + cs2";
            case 9: return "min(cs0 + cs1, vec3(1.0)) * cs2";
            default: return "cs0";
        }
    }

    private static String combineAlpha(int mode) {
        switch (mode) {
            case 1: return "as0 * as1";
            case 2: return "as0 + as1";
            case 3: return "as0 + as1 - 0.5";
            case 4: return "as0 * as2 + as1 * (1.0 - as2)";
            case 5: return "as0 - as1";
            case 8: return "as0 * as1 + as2";
            case 9: return "min(as0 + as1, 1.0) * as2";
            default: return "as0";
        }
    }

    private static String scale(int s) {
        return s == 1 ? "2.0" : s == 2 ? "4.0" : "1.0";
    }

    /** The PICA alpha test as a GLSL condition that passes the fragment, or null to skip. */
    static String alphaTest(int func, String a, String ref) {
        switch (func) {
            case 0: return "false";
            case 2: return "abs(" + a + " - " + ref + ") < 0.002";
            case 3: return "abs(" + a + " - " + ref + ") >= 0.002";
            case 4: return a + " < " + ref;
            case 5: return a + " <= " + ref;
            case 6: return a + " > " + ref;
            case 7: return a + " >= " + ref;
            default: return null; // always
        }
    }

    static String fmt(float v) {
        String s = Float.toString(v);
        if (s.contains("E")) s = String.format(java.util.Locale.US, "%.6f", v);
        return s.contains(".") ? s : s + ".0";
    }
}
