package com.mmdev.videoaraci;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/** Kareleri MediaCodec (H.264) ile kodlar, sesi (AAC) ekler, MP4 yazar. */
class Exporter {
    interface Prog { void on(float frac, String msg); }

    static final int FPS = 24;

    // --- kod çözülmüş ses ve muxer durumu
    private MediaMuxer muxer;
    private boolean started;
    private int vTrack, aTrack, aIdx;
    private AudioUtil.Aac aac;

    // --- EGL / GL
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ectx = EGL14.EGL_NO_CONTEXT;
    private EGLSurface esurf = EGL14.EGL_NO_SURFACE;
    private int prog, tex;
    private boolean texReady;
    private FloatBuffer quad;

    static void run(java.util.List<Scene> sc, int W, int H, boolean subs, short[] mix, Lay[] lay, double total,
                    File out, Prog prog, AtomicBoolean cancel) throws Exception {
        new Exporter().go(sc, W, H, subs, mix, lay, total, out, prog, cancel);
    }

    private void go(java.util.List<Scene> sc, int W, int H, boolean subs, short[] mix, Lay[] lay, double total,
                    File out, Prog progress, AtomicBoolean cancel) throws Exception {
        progress.on(0f, "Ses kodlanıyor...");
        aac = AudioUtil.encodeAac(mix, cancel);

        MediaCodec venc = null;
        Surface surf = null;
        Renderer rend = null;
        Bitmap frame = null;
        try {
            MediaFormat vf = MediaFormat.createVideoFormat("video/avc", W, H);
            vf.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            vf.setInteger(MediaFormat.KEY_BIT_RATE, (int) Math.min(8000000L, Math.max(1500000L, (long) W * H * FPS / 6)));
            vf.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
            vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            venc = MediaCodec.createEncoderByType("video/avc");
            venc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surf = venc.createInputSurface();
            venc.start();

            if (out.exists()) out.delete();
            muxer = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            eglSetup(surf);
            initGl(W, H);

            frame = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            rend = new Renderer(W, H, sc, lay, subs, false);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            int nFrames = (int) Math.ceil(total * FPS);
            long t0 = System.currentTimeMillis();
            for (int f = 0; f < nFrames; f++) {
                if (cancel.get()) throw new InterruptedException("iptal");
                double t = f / (double) FPS;
                rend.draw(canvas, t);
                drawFrame(frame, W, H);
                EGLExt.eglPresentationTimeANDROID(dpy, esurf, (long) f * 1000000000L / FPS);
                EGL14.eglSwapBuffers(dpy, esurf);
                drain(venc, info, false);
                if (f % 6 == 0) {
                    long el = System.currentTimeMillis() - t0;
                    long left = f > 0 ? el * (nFrames - f) / f / 1000 : 0;
                    progress.on(0.05f + 0.93f * f / nFrames,
                            "Video işleniyor %" + (int) (100f * f / nFrames) + (left > 0 ? "  (~" + Util.fmtTime(left) + " kaldı)" : ""));
                }
            }
            venc.signalEndOfInputStream();
            drain(venc, info, true);
            // kalan ses
            flushAudio(Long.MAX_VALUE);
            progress.on(0.99f, "Dosya kapatılıyor...");
            if (started) muxer.stop();
            started = false;
        } finally {
            if (rend != null) rend.release();
            if (frame != null) frame.recycle();
            try { eglRelease(); } catch (Throwable e) { }
            try { if (venc != null) { venc.stop(); } } catch (Throwable e) { }
            try { if (venc != null) venc.release(); } catch (Throwable e) { }
            try { if (surf != null) surf.release(); } catch (Throwable e) { }
            try { if (muxer != null) muxer.release(); } catch (Throwable e) { }
        }
    }

    private void flushAudio(long untilUs) {
        if (!started) return;
        while (aIdx < aac.data.size() && aac.infos.get(aIdx).presentationTimeUs <= untilUs) {
            ByteBuffer bb = ByteBuffer.wrap(aac.data.get(aIdx));
            MediaCodec.BufferInfo bi = aac.infos.get(aIdx);
            muxer.writeSampleData(aTrack, bb, bi);
            aIdx++;
        }
    }

    private void drain(MediaCodec venc, MediaCodec.BufferInfo info, boolean eos) throws Exception {
        int idle = 0;
        while (true) {
            int i = venc.dequeueOutputBuffer(info, eos ? 10000 : 0);
            if (i == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!eos) return;
                if (++idle > 3000) throw new Exception("Kodlayıcı yanıt vermedi");
            } else if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (started) throw new Exception("Biçim iki kez değişti");
                vTrack = muxer.addTrack(venc.getOutputFormat());
                aTrack = muxer.addTrack(aac.format);
                muxer.start();
                started = true;
            } else if (i >= 0) {
                idle = 0;
                ByteBuffer b = venc.getOutputBuffer(i);
                if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                if (info.size > 0) {
                    if (!started) throw new Exception("Muxer başlamadı");
                    b.position(info.offset);
                    b.limit(info.offset + info.size);
                    flushAudio(info.presentationTimeUs);
                    muxer.writeSampleData(vTrack, b, info);
                }
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                venc.releaseOutputBuffer(i, false);
                if (end) return;
            }
        }
    }

    // ----------------------------------------------------------------- EGL / GL
    private void eglSetup(Surface s) throws Exception {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (dpy == EGL14.EGL_NO_DISPLAY) throw new Exception("EGL ekranı yok");
        int[] ver = new int[2];
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) throw new Exception("EGL başlatılamadı");
        int[] attribs = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142 /* EGL_RECORDABLE_ANDROID */, 1,
                EGL14.EGL_NONE};
        EGLConfig[] cfgs = new EGLConfig[1];
        int[] num = new int[1];
        if (!EGL14.eglChooseConfig(dpy, attribs, 0, cfgs, 0, 1, num, 0) || num[0] < 1) throw new Exception("EGL ayarı bulunamadı");
        int[] cattr = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        ectx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, cattr, 0);
        if (ectx == EGL14.EGL_NO_CONTEXT) throw new Exception("EGL bağlamı oluşmadı");
        int[] sattr = {EGL14.EGL_NONE};
        esurf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], s, sattr, 0);
        if (esurf == EGL14.EGL_NO_SURFACE) throw new Exception("EGL yüzeyi oluşmadı");
        if (!EGL14.eglMakeCurrent(dpy, esurf, esurf, ectx)) throw new Exception("EGL etkinleştirilemedi");
    }

    private void eglRelease() {
        if (dpy != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (esurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, esurf);
            if (ectx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ectx);
            EGL14.eglReleaseThread();
            EGL14.eglTerminate(dpy);
        }
        dpy = EGL14.EGL_NO_DISPLAY; ectx = EGL14.EGL_NO_CONTEXT; esurf = EGL14.EGL_NO_SURFACE;
    }

    private static int shader(int type, String src) throws Exception {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new Exception("Shader hatası: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private void initGl(int W, int H) throws Exception {
        String vs = "attribute vec4 aPos; attribute vec2 aTc; varying vec2 vTc; void main(){ gl_Position=aPos; vTc=aTc; }";
        String fs = "precision mediump float; varying vec2 vTc; uniform sampler2D uTex; void main(){ gl_FragColor=texture2D(uTex,vTc); }";
        int v = shader(GLES20.GL_VERTEX_SHADER, vs), f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, v);
        GLES20.glAttachShader(prog, f);
        GLES20.glLinkProgram(prog);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new Exception("GL program hatası");
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        tex = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        float[] q = {
                -1f, -1f, 0f, 1f,
                 1f, -1f, 1f, 1f,
                -1f,  1f, 0f, 0f,
                 1f,  1f, 1f, 0f};
        quad = ByteBuffer.allocateDirect(q.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(q).position(0);
    }

    private void drawFrame(Bitmap bmp, int W, int H) {
        GLES20.glViewport(0, 0, W, H);
        GLES20.glUseProgram(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        if (!texReady) { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0); texReady = true; }
        else GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp);
        int aPos = GLES20.glGetAttribLocation(prog, "aPos");
        int aTc = GLES20.glGetAttribLocation(prog, "aTc");
        GLES20.glUniform1i(GLES20.glGetUniformLocation(prog, "uTex"), 0);
        quad.position(0);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad);
        GLES20.glEnableVertexAttribArray(aPos);
        quad.position(2);
        GLES20.glVertexAttribPointer(aTc, 2, GLES20.GL_FLOAT, false, 16, quad);
        GLES20.glEnableVertexAttribArray(aTc);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aTc);
    }
}
