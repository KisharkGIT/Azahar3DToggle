package dev.mmrock9.azahar3dtoggle;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/**
 * The few OpenGL ES 2.0 calls the banner renderer makes. On the device they go to GLES20; the
 * tests run the same renderer on a desktop OpenGL ES driver.
 */
interface BannerGl {
    int GL_VERTEX_SHADER = 0x8B31;
    int GL_FRAGMENT_SHADER = 0x8B30;
    int GL_COMPILE_STATUS = 0x8B81;
    int GL_LINK_STATUS = 0x8B82;
    int GL_ARRAY_BUFFER = 0x8892;
    int GL_TEXTURE_2D = 0x0DE1;
    int GL_TEXTURE0 = 0x84C0;
    int GL_TEXTURE_MIN_FILTER = 0x2801;
    int GL_TEXTURE_MAG_FILTER = 0x2800;
    int GL_TEXTURE_WRAP_S = 0x2802;
    int GL_TEXTURE_WRAP_T = 0x2803;
    int GL_LINEAR = 0x2601;
    int GL_LINEAR_MIPMAP_LINEAR = 0x2703;
    int GL_REPEAT = 0x2901;
    int GL_CLAMP_TO_EDGE = 0x812F;
    int GL_COLOR_BUFFER_BIT = 0x4000;
    int GL_DEPTH_BUFFER_BIT = 0x0100;
    int GL_DEPTH_TEST = 0x0B71;
    int GL_BLEND = 0x0BE2;
    int GL_CULL_FACE = 0x0B44;
    int GL_SCISSOR_TEST = 0x0C11;
    int GL_FRONT = 0x0404;
    int GL_BACK = 0x0405;
    int GL_TRIANGLES = 0x0004;
    int GL_LEQUAL = 0x0203;
    int GL_POLYGON_OFFSET_FILL = 0x8037;
    int GL_FUNC_ADD = 0x8006;

    int createShader(int type);
    void shaderSource(int shader, String source);
    void compileShader(int shader);
    int getShaderi(int shader, int pname);
    String getShaderInfoLog(int shader);
    void deleteShader(int shader);

    int createProgram();
    void attachShader(int program, int shader);
    void bindAttribLocation(int program, int index, String name);
    void linkProgram(int program);
    int getProgrami(int program, int pname);
    String getProgramInfoLog(int program);
    void useProgram(int program);
    void deleteProgram(int program);
    int getUniformLocation(int program, String name);

    void uniformMatrix4fv(int location, float[] m);
    void uniformMatrix3fv(int location, float[] m);
    void uniform4fv(int location, int count, float[] v);
    void uniform3fv(int location, int count, float[] v);
    void uniform1i(int location, int v);

    int genBuffer();
    void bindBuffer(int target, int buffer);
    void bufferData(int target, FloatBuffer data);
    void deleteBuffer(int buffer);
    /** GL_FLOAT data, not normalised. */
    void vertexAttribPointer(int index, int size, int stride, int offset);
    void enableVertexAttribArray(int index);
    void disableVertexAttribArray(int index);
    void vertexAttrib4f(int index, float x, float y, float z, float w);

    int genTexture();
    void activeTexture(int unit);
    void bindTexture(int target, int texture);
    /** Uploads RGBA bytes, rows from t = 0. */
    void texImage2D(int width, int height, ByteBuffer rgba);
    void texParameteri(int target, int pname, int value);
    void generateMipmap(int target);
    void deleteTexture(int texture);

    void viewport(int x, int y, int width, int height);
    void scissor(int x, int y, int width, int height);
    void clearColor(float r, float g, float b, float a);
    void clear(int mask);
    void enable(int cap);
    void disable(int cap);
    void depthMask(boolean on);
    void depthFunc(int func);
    void blendFuncSeparate(int src, int dst, int srcAlpha, int dstAlpha);
    void blendEquationSeparate(int mode, int modeAlpha);
    void blendColor(float r, float g, float b, float a);
    void cullFace(int mode);
    void polygonOffset(float factor, float units);
    void drawArrays(int mode, int first, int count);
}
