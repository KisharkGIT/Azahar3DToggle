#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>

typedef void* EGLDisplay; typedef void* EGLConfig; typedef void* EGLSurface; typedef void* EGLContext;
typedef int EGLint; typedef unsigned int EGLBoolean; typedef unsigned int EGLenum;
extern void* eglGetProcAddress(const char*);
extern EGLDisplay eglGetDisplay(void*);
extern EGLBoolean eglInitialize(EGLDisplay, EGLint*, EGLint*);
extern EGLBoolean eglChooseConfig(EGLDisplay, const EGLint*, EGLConfig*, EGLint, EGLint*);
extern EGLSurface eglCreatePbufferSurface(EGLDisplay, EGLConfig, const EGLint*);
extern EGLBoolean eglBindAPI(EGLenum);
extern EGLContext eglCreateContext(EGLDisplay, EGLConfig, EGLContext, const EGLint*);
extern EGLBoolean eglMakeCurrent(EGLDisplay, EGLSurface, EGLSurface, EGLContext);
extern EGLint eglGetError(void);

typedef unsigned int GLuint; typedef int GLint; typedef unsigned int GLenum; typedef int GLsizei;
typedef float GLfloat; typedef unsigned char GLboolean; typedef long GLsizeiptr; typedef unsigned int GLbitfield;
extern GLuint glCreateShader(GLenum); extern void glShaderSource(GLuint, GLsizei, const char* const*, const GLint*);
extern void glCompileShader(GLuint); extern void glGetShaderiv(GLuint, GLenum, GLint*);
extern void glGetShaderInfoLog(GLuint, GLsizei, GLsizei*, char*); extern void glDeleteShader(GLuint);
extern GLuint glCreateProgram(void); extern void glAttachShader(GLuint, GLuint);
extern void glBindAttribLocation(GLuint, GLuint, const char*); extern void glLinkProgram(GLuint);
extern void glGetProgramiv(GLuint, GLenum, GLint*); extern void glGetProgramInfoLog(GLuint, GLsizei, GLsizei*, char*);
extern void glUseProgram(GLuint); extern void glDeleteProgram(GLuint); extern GLint glGetUniformLocation(GLuint, const char*);
extern void glUniformMatrix4fv(GLint, GLsizei, GLboolean, const GLfloat*); extern void glUniformMatrix3fv(GLint, GLsizei, GLboolean, const GLfloat*);
extern void glUniform4fv(GLint, GLsizei, const GLfloat*); extern void glUniform3fv(GLint, GLsizei, const GLfloat*); extern void glUniform1i(GLint, GLint);
extern void glGenBuffers(GLsizei, GLuint*); extern void glBindBuffer(GLenum, GLuint); extern void glBufferData(GLenum, GLsizeiptr, const void*, GLenum);
extern void glDeleteBuffers(GLsizei, const GLuint*); extern void glVertexAttribPointer(GLuint, GLint, GLenum, GLboolean, GLsizei, const void*);
extern void glEnableVertexAttribArray(GLuint); extern void glDisableVertexAttribArray(GLuint); extern void glVertexAttrib4f(GLuint, GLfloat, GLfloat, GLfloat, GLfloat);
extern void glGenTextures(GLsizei, GLuint*); extern void glActiveTexture(GLenum); extern void glBindTexture(GLenum, GLuint);
extern void glTexImage2D(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, const void*);
extern void glTexParameteri(GLenum, GLenum, GLint); extern void glGenerateMipmap(GLenum); extern void glDeleteTextures(GLsizei, const GLuint*);
extern void glViewport(GLint, GLint, GLsizei, GLsizei); extern void glScissor(GLint, GLint, GLsizei, GLsizei);
extern void glClearColor(GLfloat, GLfloat, GLfloat, GLfloat); extern void glClear(GLbitfield);
extern void glEnable(GLenum); extern void glDisable(GLenum); extern void glDepthMask(GLboolean); extern void glDepthFunc(GLenum);
extern void glBlendFuncSeparate(GLenum, GLenum, GLenum, GLenum); extern void glPolygonOffset(GLfloat, GLfloat); extern void glBlendEquationSeparate(GLenum, GLenum); extern void glBlendColor(GLfloat, GLfloat, GLfloat, GLfloat); extern void glCullFace(GLenum); extern void glDrawArrays(GLenum, GLint, GLsizei);
extern void glReadPixels(GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, void*); extern GLenum glGetError(void); extern void glFinish(void);

#define F(name) JNICALL Java_dev_mmrock9_azahar3dtoggle_NativeGl_##name

JNIEXPORT jstring F(init)(JNIEnv* env, jclass c, jint w, jint h) {
    typedef EGLDisplay (*GetPlatformDisplay)(EGLenum, void*, const EGLint*);
    GetPlatformDisplay gpd = (GetPlatformDisplay) eglGetProcAddress("eglGetPlatformDisplayEXT");
    EGLDisplay d = gpd ? gpd(0x31DD, 0, 0) : eglGetDisplay(0);
    EGLint maj, min;
    if (!d || !eglInitialize(d, &maj, &min)) return (*env)->NewStringUTF(env, "eglInitialize failed");
    EGLint attrs[] = {0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3025, 24, 0x3040, 4, 0x3033, 1, 0x3038};
    EGLConfig cfg; EGLint n = 0;
    if (!eglChooseConfig(d, attrs, &cfg, 1, &n) || n < 1) return (*env)->NewStringUTF(env, "no EGL config");
    EGLint sattrs[] = {0x3057, w, 0x3056, h, 0x3038};
    EGLSurface s = eglCreatePbufferSurface(d, cfg, sattrs);
    if (!s) return (*env)->NewStringUTF(env, "no pbuffer");
    eglBindAPI(0x30A0);
    EGLint cattrs[] = {0x3098, 2, 0x3038};
    EGLContext ctx = eglCreateContext(d, cfg, 0, cattrs);
    if (!ctx || !eglMakeCurrent(d, s, s, ctx)) return (*env)->NewStringUTF(env, "no context");
    return 0;
}
JNIEXPORT void F(readPixels)(JNIEnv* env, jclass c, jint w, jint h, jobject buf) { glFinish(); glReadPixels(0, 0, w, h, 0x1908, 0x1401, (*env)->GetDirectBufferAddress(env, buf)); }
JNIEXPORT jint F(glError)(JNIEnv* env, jclass c) { return glGetError(); }

JNIEXPORT jint F(createShader)(JNIEnv* env, jobject o, jint t) { return glCreateShader(t); }
JNIEXPORT void F(shaderSource)(JNIEnv* env, jobject o, jint s, jstring src) {
    const char* p = (*env)->GetStringUTFChars(env, src, 0); glShaderSource(s, 1, &p, 0); (*env)->ReleaseStringUTFChars(env, src, p); }
JNIEXPORT void F(compileShader)(JNIEnv* env, jobject o, jint s) { glCompileShader(s); }
JNIEXPORT jint F(getShaderi)(JNIEnv* env, jobject o, jint s, jint pn) { GLint v = 0; glGetShaderiv(s, pn, &v); return v; }
JNIEXPORT jstring F(getShaderInfoLog)(JNIEnv* env, jobject o, jint s) { char b[8192]; GLsizei l = 0; b[0] = 0; glGetShaderInfoLog(s, sizeof b, &l, b); return (*env)->NewStringUTF(env, b); }
JNIEXPORT void F(deleteShader)(JNIEnv* env, jobject o, jint s) { glDeleteShader(s); }
JNIEXPORT jint F(createProgram)(JNIEnv* env, jobject o) { return glCreateProgram(); }
JNIEXPORT void F(attachShader)(JNIEnv* env, jobject o, jint p, jint s) { glAttachShader(p, s); }
JNIEXPORT void F(bindAttribLocation)(JNIEnv* env, jobject o, jint p, jint i, jstring n) {
    const char* c = (*env)->GetStringUTFChars(env, n, 0); glBindAttribLocation(p, i, c); (*env)->ReleaseStringUTFChars(env, n, c); }
JNIEXPORT void F(linkProgram)(JNIEnv* env, jobject o, jint p) { glLinkProgram(p); }
JNIEXPORT jint F(getProgrami)(JNIEnv* env, jobject o, jint p, jint pn) { GLint v = 0; glGetProgramiv(p, pn, &v); return v; }
JNIEXPORT jstring F(getProgramInfoLog)(JNIEnv* env, jobject o, jint p) { char b[8192]; GLsizei l = 0; b[0] = 0; glGetProgramInfoLog(p, sizeof b, &l, b); return (*env)->NewStringUTF(env, b); }
JNIEXPORT void F(useProgram)(JNIEnv* env, jobject o, jint p) { glUseProgram(p); }
JNIEXPORT void F(deleteProgram)(JNIEnv* env, jobject o, jint p) { glDeleteProgram(p); }
JNIEXPORT jint F(getUniformLocation)(JNIEnv* env, jobject o, jint p, jstring n) {
    const char* c = (*env)->GetStringUTFChars(env, n, 0); jint r = glGetUniformLocation(p, c); (*env)->ReleaseStringUTFChars(env, n, c); return r; }
JNIEXPORT void F(uniformMatrix4fv)(JNIEnv* env, jobject o, jint l, jfloatArray m) { jfloat* p = (*env)->GetFloatArrayElements(env, m, 0); glUniformMatrix4fv(l, 1, 0, p); (*env)->ReleaseFloatArrayElements(env, m, p, JNI_ABORT); }
JNIEXPORT void F(uniformMatrix3fv)(JNIEnv* env, jobject o, jint l, jfloatArray m) { jfloat* p = (*env)->GetFloatArrayElements(env, m, 0); glUniformMatrix3fv(l, 1, 0, p); (*env)->ReleaseFloatArrayElements(env, m, p, JNI_ABORT); }
JNIEXPORT void F(uniform4fv)(JNIEnv* env, jobject o, jint l, jint n, jfloatArray m) { jfloat* p = (*env)->GetFloatArrayElements(env, m, 0); glUniform4fv(l, n, p); (*env)->ReleaseFloatArrayElements(env, m, p, JNI_ABORT); }
JNIEXPORT void F(uniform3fv)(JNIEnv* env, jobject o, jint l, jint n, jfloatArray m) { jfloat* p = (*env)->GetFloatArrayElements(env, m, 0); glUniform3fv(l, n, p); (*env)->ReleaseFloatArrayElements(env, m, p, JNI_ABORT); }
JNIEXPORT void F(uniform1i)(JNIEnv* env, jobject o, jint l, jint v) { glUniform1i(l, v); }
JNIEXPORT jint F(genBuffer)(JNIEnv* env, jobject o) { GLuint b = 0; glGenBuffers(1, &b); return b; }
JNIEXPORT void F(bindBuffer)(JNIEnv* env, jobject o, jint t, jint b) { glBindBuffer(t, b); }
JNIEXPORT void F(bufferData)(JNIEnv* env, jobject o, jint t, jobject buf) {
    glBufferData(t, (*env)->GetDirectBufferCapacity(env, buf) * 4, (*env)->GetDirectBufferAddress(env, buf), 0x88E4); }
JNIEXPORT void F(deleteBuffer)(JNIEnv* env, jobject o, jint b) { GLuint x = b; glDeleteBuffers(1, &x); }
JNIEXPORT void F(vertexAttribPointer)(JNIEnv* env, jobject o, jint i, jint size, jint stride, jint off) { glVertexAttribPointer(i, size, 0x1406, 0, stride, (const void*)(long) off); }
JNIEXPORT void F(enableVertexAttribArray)(JNIEnv* env, jobject o, jint i) { glEnableVertexAttribArray(i); }
JNIEXPORT void F(disableVertexAttribArray)(JNIEnv* env, jobject o, jint i) { glDisableVertexAttribArray(i); }
JNIEXPORT void F(vertexAttrib4f)(JNIEnv* env, jobject o, jint i, jfloat x, jfloat y, jfloat z, jfloat w) { glVertexAttrib4f(i, x, y, z, w); }
JNIEXPORT jint F(genTexture)(JNIEnv* env, jobject o) { GLuint t = 0; glGenTextures(1, &t); return t; }
JNIEXPORT void F(activeTexture)(JNIEnv* env, jobject o, jint u) { glActiveTexture(u); }
JNIEXPORT void F(bindTexture)(JNIEnv* env, jobject o, jint tg, jint t) { glBindTexture(tg, t); }
JNIEXPORT void F(texImage2D)(JNIEnv* env, jobject o, jint w, jint h, jobject buf) { glTexImage2D(0x0DE1, 0, 0x1908, w, h, 0, 0x1908, 0x1401, (*env)->GetDirectBufferAddress(env, buf)); }
JNIEXPORT void F(texParameteri)(JNIEnv* env, jobject o, jint t, jint p, jint v) { glTexParameteri(t, p, v); }
JNIEXPORT void F(generateMipmap)(JNIEnv* env, jobject o, jint t) { glGenerateMipmap(t); }
JNIEXPORT void F(deleteTexture)(JNIEnv* env, jobject o, jint t) { GLuint x = t; glDeleteTextures(1, &x); }
JNIEXPORT void F(viewport)(JNIEnv* env, jobject o, jint x, jint y, jint w, jint h) { glViewport(x, y, w, h); }
JNIEXPORT void F(scissor)(JNIEnv* env, jobject o, jint x, jint y, jint w, jint h) { glScissor(x, y, w, h); }
JNIEXPORT void F(clearColor)(JNIEnv* env, jobject o, jfloat r, jfloat g, jfloat b, jfloat a) { glClearColor(r, g, b, a); }
JNIEXPORT void F(clear)(JNIEnv* env, jobject o, jint m) { glClear(m); }
JNIEXPORT void F(enable)(JNIEnv* env, jobject o, jint c) { glEnable(c); }
JNIEXPORT void F(disable)(JNIEnv* env, jobject o, jint c) { glDisable(c); }
JNIEXPORT void F(depthMask)(JNIEnv* env, jobject o, jboolean on) { glDepthMask(on); }
JNIEXPORT void F(depthFunc)(JNIEnv* env, jobject o, jint f) { glDepthFunc(f); }
JNIEXPORT void F(blendFuncSeparate)(JNIEnv* env, jobject o, jint a, jint b, jint c2, jint d) { glBlendFuncSeparate(a, b, c2, d); }
JNIEXPORT void F(polygonOffset)(JNIEnv* env, jobject o, jfloat f, jfloat u) { glPolygonOffset(f, u); }
JNIEXPORT void F(blendEquationSeparate)(JNIEnv* env, jobject o, jint m, jint a) { glBlendEquationSeparate(m, a); }
JNIEXPORT void F(blendColor)(JNIEnv* env, jobject o, jfloat r, jfloat g, jfloat b, jfloat a) { glBlendColor(r, g, b, a); }
JNIEXPORT void F(cullFace)(JNIEnv* env, jobject o, jint m) { glCullFace(m); }
JNIEXPORT void F(drawArrays)(JNIEnv* env, jobject o, jint m, jint f, jint n) { glDrawArrays(m, f, n); }
