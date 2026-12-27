package com.bsinaly.bslive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import com.pedro.encoder.input.gl.render.filters.BaseFilterRender;
import com.pedro.encoder.utils.gl.GlUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Mélange, en une passe, la caméra, la vidéo d'un spot et l'habillage dessiné par Stage. */
final class Compositor extends BaseFilterRender {
    private final float[] quad = {-1, -1, 0, 0, 0, 1, -1, 0, 1, 0, -1, 1, 0, 0, 1, 1, 1, 0, 1, 1};
    private int prog = -1, aPos, aTex, uBase, uSpot, uOver, uSpotM, uOverM, uSpotOn, uFit;
    private final int[] tex = new int[2];
    private final float[] mSpot = new float[16], mOver = new float[16];
    private volatile SurfaceTexture stSpot, stOver;
    private volatile Surface sfSpot, sfOver;
    private HandlerThread thread; private Handler hd;
    private final Stage stage = new Stage();
    private volatile boolean alive;
    volatile boolean spotOn; volatile int spotW = 16, spotH = 9;
    private float fade;
    volatile Runnable ready; volatile long lastFrame;

    Compositor() {
        squareVertex = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        squareVertex.put(quad).position(0);
        Matrix.setIdentityM(mSpot, 0); Matrix.setIdentityM(mOver, 0);
    }
    Surface spotSurface() { return sfSpot; }

    @Override protected void initGlFilter(Context c) {
        prog = GlUtil.createProgram(GlUtil.getStringFromRaw(c, R.raw.mix_vertex), GlUtil.getStringFromRaw(c, R.raw.mix_fragment));
        aPos = GLES20.glGetAttribLocation(prog, "aPosition"); aTex = GLES20.glGetAttribLocation(prog, "aTextureCoord");
        uBase = GLES20.glGetUniformLocation(prog, "uBase"); uSpot = GLES20.glGetUniformLocation(prog, "uSpot"); uOver = GLES20.glGetUniformLocation(prog, "uOver");
        uSpotM = GLES20.glGetUniformLocation(prog, "uSpotM"); uOverM = GLES20.glGetUniformLocation(prog, "uOverM");
        uSpotOn = GLES20.glGetUniformLocation(prog, "uSpotOn"); uFit = GLES20.glGetUniformLocation(prog, "uFit");
        GlUtil.createExternalTextures(2, tex, 0);
        stSpot = new SurfaceTexture(tex[0]); stOver = new SurfaceTexture(tex[1]);
        stOver.setDefaultBufferSize(getWidth(), getHeight());
        sfSpot = new Surface(stSpot); sfOver = new Surface(stOver);
        alive = true;
        thread = new HandlerThread("habillage"); thread.start(); hd = new Handler(thread.getLooper());
        hd.post(loop);
        Runnable r = ready; if (r != null) App.ui.post(r);
    }
    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!alive) return;
            long t0 = System.currentTimeMillis();
            Canvas c = null; Surface s = sfOver;
            try {
                c = s.lockHardwareCanvas();
                stage.draw(c, getWidth(), getHeight(), t0, App.m, false, true);
            } catch (Throwable e) { App.log("habillage", e); }
            finally { if (c != null) try { s.unlockCanvasAndPost(c); } catch (Throwable ignored) { } }
            if (alive) hd.postDelayed(this, Math.max(4, (stage.moving() ? 33 : 100) - (System.currentTimeMillis() - t0)));
        }
    };

    @Override protected void drawFilter() {
        lastFrame = android.os.SystemClock.elapsedRealtime();
        try {
            stOver.updateTexImage(); stOver.getTransformMatrix(mOver);
            stSpot.updateTexImage(); stSpot.getTransformMatrix(mSpot);
        } catch (RuntimeException e) { App.log("texture", e); }
        fade = Math.max(0, Math.min(1, fade + (spotOn ? .12f : -.12f)));
        GLES20.glUseProgram(prog);
        squareVertex.position(0); GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 20, squareVertex); GLES20.glEnableVertexAttribArray(aPos);
        squareVertex.position(3); GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 20, squareVertex); GLES20.glEnableVertexAttribArray(aTex);
        GLES20.glUniformMatrix4fv(uSpotM, 1, false, mSpot, 0); GLES20.glUniformMatrix4fv(uOverM, 1, false, mOver, 0);
        GLES20.glUniform1f(uSpotOn, fade);
        float ra = getWidth() / (float) getHeight(), rs = spotW / (float) Math.max(1, spotH);
        GLES20.glUniform2f(uFit, rs < ra ? ra / rs : 1, rs > ra ? rs / ra : 1);
        GLES20.glUniform1i(uBase, 0); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, previousTexId);
        GLES20.glUniform1i(uSpot, 1); GLES20.glActiveTexture(GLES20.GL_TEXTURE1); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[0]);
        GLES20.glUniform1i(uOver, 2); GLES20.glActiveTexture(GLES20.GL_TEXTURE2); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[1]);
    }
    @Override protected void disableResources() { GlUtil.disableResources(aTex, aPos); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); }

    @Override public void release() {
        alive = false; spotOn = false;
        if (thread != null) thread.quitSafely();
        if (sfOver != null) { sfOver.release(); stOver.release(); sfSpot.release(); stSpot.release(); }
        sfSpot = null;
        GLES20.glDeleteProgram(prog); GLES20.glDeleteTextures(2, tex, 0);
    }
}
