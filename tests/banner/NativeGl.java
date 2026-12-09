package dev.mmrock9.azahar3dtoggle;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** Test-only BannerGl on the desktop's OpenGL ES (Mesa), through a small JNI bridge. */
public class NativeGl implements BannerGl {
    static { System.load(new java.io.File("native/libnativegl.so").getAbsolutePath()); }
    static native String init(int w, int h);
    static native void readPixels(int w, int h, ByteBuffer out);
    static native int glError();

    public native int createShader(int type);
    public native void shaderSource(int shader, String source);
    public native void compileShader(int shader);
    public native int getShaderi(int shader, int pname);
    public native String getShaderInfoLog(int shader);
    public native void deleteShader(int shader);
    public native int createProgram();
    public native void attachShader(int program, int shader);
    public native void bindAttribLocation(int program, int index, String name);
    public native void linkProgram(int program);
    public native int getProgrami(int program, int pname);
    public native String getProgramInfoLog(int program);
    public native void useProgram(int program);
    public native void deleteProgram(int program);
    public native int getUniformLocation(int program, String name);
    public native void uniformMatrix4fv(int location, float[] m);
    public native void uniformMatrix3fv(int location, float[] m);
    public native void uniform4fv(int location, int count, float[] v);
    public native void uniform3fv(int location, int count, float[] v);
    public native void uniform1i(int location, int v);
    public native int genBuffer();
    public native void bindBuffer(int target, int buffer);
    public native void bufferData(int target, FloatBuffer data);
    public native void deleteBuffer(int buffer);
    public native void vertexAttribPointer(int index, int size, int stride, int offset);
    public native void enableVertexAttribArray(int index);
    public native void disableVertexAttribArray(int index);
    public native void vertexAttrib4f(int index, float x, float y, float z, float w);
    public native int genTexture();
    public native void activeTexture(int unit);
    public native void bindTexture(int target, int texture);
    public native void texImage2D(int width, int height, ByteBuffer rgba);
    public native void texParameteri(int target, int pname, int value);
    public native void generateMipmap(int target);
    public native void deleteTexture(int texture);
    public native void viewport(int x, int y, int width, int height);
    public native void scissor(int x, int y, int width, int height);
    public native void clearColor(float r, float g, float b, float a);
    public native void clear(int mask);
    public native void enable(int cap);
    public native void disable(int cap);
    public native void depthMask(boolean on);
    public native void depthFunc(int func);
    public native void blendFuncSeparate(int src, int dst, int srcAlpha, int dstAlpha);
    public native void cullFace(int mode);
    public native void blendEquationSeparate(int mode, int modeAlpha);
    public native void blendColor(float r, float g, float b, float a);
    public native void polygonOffset(float factor, float units);
    public native void drawArrays(int mode, int first, int count);
}
