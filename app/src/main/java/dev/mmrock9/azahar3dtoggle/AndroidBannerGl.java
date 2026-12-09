package dev.mmrock9.azahar3dtoggle;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** BannerGl on the device's OpenGL ES 2.0. */
final class AndroidBannerGl implements BannerGl {
    private final int[] one = new int[1];

    @Override public int createShader(int type) { return GLES20.glCreateShader(type); }
    @Override public void shaderSource(int shader, String source) { GLES20.glShaderSource(shader, source); }
    @Override public void compileShader(int shader) { GLES20.glCompileShader(shader); }
    @Override public int getShaderi(int shader, int pname) {
        GLES20.glGetShaderiv(shader, pname, one, 0);
        return one[0];
    }
    @Override public String getShaderInfoLog(int shader) { return GLES20.glGetShaderInfoLog(shader); }
    @Override public void deleteShader(int shader) { GLES20.glDeleteShader(shader); }
    @Override public int createProgram() { return GLES20.glCreateProgram(); }
    @Override public void attachShader(int program, int shader) { GLES20.glAttachShader(program, shader); }
    @Override public void bindAttribLocation(int program, int index, String name) { GLES20.glBindAttribLocation(program, index, name); }
    @Override public void linkProgram(int program) { GLES20.glLinkProgram(program); }
    @Override public int getProgrami(int program, int pname) {
        GLES20.glGetProgramiv(program, pname, one, 0);
        return one[0];
    }
    @Override public String getProgramInfoLog(int program) { return GLES20.glGetProgramInfoLog(program); }
    @Override public void useProgram(int program) { GLES20.glUseProgram(program); }
    @Override public void deleteProgram(int program) { GLES20.glDeleteProgram(program); }
    @Override public int getUniformLocation(int program, String name) { return GLES20.glGetUniformLocation(program, name); }
    @Override public void uniformMatrix4fv(int location, float[] m) { GLES20.glUniformMatrix4fv(location, 1, false, m, 0); }
    @Override public void uniformMatrix3fv(int location, float[] m) { GLES20.glUniformMatrix3fv(location, 1, false, m, 0); }
    @Override public void uniform4fv(int location, int count, float[] v) { GLES20.glUniform4fv(location, count, v, 0); }
    @Override public void uniform3fv(int location, int count, float[] v) { GLES20.glUniform3fv(location, count, v, 0); }
    @Override public void uniform1i(int location, int v) { GLES20.glUniform1i(location, v); }
    @Override public int genBuffer() {
        GLES20.glGenBuffers(1, one, 0);
        return one[0];
    }
    @Override public void bindBuffer(int target, int buffer) { GLES20.glBindBuffer(target, buffer); }
    @Override public void bufferData(int target, FloatBuffer data) {
        GLES20.glBufferData(target, data.capacity() * 4, data, GLES20.GL_STATIC_DRAW);
    }
    @Override public void deleteBuffer(int buffer) {
        one[0] = buffer;
        GLES20.glDeleteBuffers(1, one, 0);
    }
    @Override public void vertexAttribPointer(int index, int size, int stride, int offset) {
        GLES20.glVertexAttribPointer(index, size, GLES20.GL_FLOAT, false, stride, offset);
    }
    @Override public void enableVertexAttribArray(int index) { GLES20.glEnableVertexAttribArray(index); }
    @Override public void disableVertexAttribArray(int index) { GLES20.glDisableVertexAttribArray(index); }
    @Override public void vertexAttrib4f(int index, float x, float y, float z, float w) { GLES20.glVertexAttrib4f(index, x, y, z, w); }
    @Override public int genTexture() {
        GLES20.glGenTextures(1, one, 0);
        return one[0];
    }
    @Override public void activeTexture(int unit) { GLES20.glActiveTexture(unit); }
    @Override public void bindTexture(int target, int texture) { GLES20.glBindTexture(target, texture); }
    @Override public void texImage2D(int width, int height, ByteBuffer rgba) {
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
    }
    @Override public void texParameteri(int target, int pname, int value) { GLES20.glTexParameteri(target, pname, value); }
    @Override public void generateMipmap(int target) { GLES20.glGenerateMipmap(target); }
    @Override public void deleteTexture(int texture) {
        one[0] = texture;
        GLES20.glDeleteTextures(1, one, 0);
    }
    @Override public void viewport(int x, int y, int width, int height) { GLES20.glViewport(x, y, width, height); }
    @Override public void scissor(int x, int y, int width, int height) { GLES20.glScissor(x, y, width, height); }
    @Override public void clearColor(float r, float g, float b, float a) { GLES20.glClearColor(r, g, b, a); }
    @Override public void clear(int mask) { GLES20.glClear(mask); }
    @Override public void enable(int cap) { GLES20.glEnable(cap); }
    @Override public void disable(int cap) { GLES20.glDisable(cap); }
    @Override public void depthMask(boolean on) { GLES20.glDepthMask(on); }
    @Override public void depthFunc(int func) { GLES20.glDepthFunc(func); }
    @Override public void blendFuncSeparate(int src, int dst, int srcAlpha, int dstAlpha) {
        GLES20.glBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
    }
    @Override public void cullFace(int mode) { GLES20.glCullFace(mode); }
    @Override public void blendEquationSeparate(int mode, int modeAlpha) { GLES20.glBlendEquationSeparate(mode, modeAlpha); }
    @Override public void blendColor(float r, float g, float b, float a) { GLES20.glBlendColor(r, g, b, a); }
    @Override public void polygonOffset(float factor, float units) { GLES20.glPolygonOffset(factor, units); }
    @Override public void drawArrays(int mode, int first, int count) { GLES20.glDrawArrays(mode, first, count); }
}
