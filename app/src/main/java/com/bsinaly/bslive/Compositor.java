package com.bsinaly.bslive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.Surface;
import com.pedro.encoder.input.gl.render.filters.BaseFilterRender;
import com.pedro.encoder.utils.gl.GlUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Mélangeur d'images : caméra du téléphone, caméras distantes, spot vidéo, puis l'habillage par-dessus. */
final class Compositor extends BaseFilterRender {
    /** Sources : 0 = caméra locale, 1 à 3 = téléphones distants, 4 = spot. La texture 5 porte l'habillage. */
    private static final int SPOT = 4, OVER = 5;
    private static final class Prog { int id, pos, tex, uTex, uM, uA, uFit; }
    private final float[] quad = {-1, -1, 0, 0, 0, 1, -1, 0, 1, 0, -1, 1, 0, 0, 1, 1, 1, 0, 1, 1}, unit = new float[16];
    private final Prog p2 = new Prog(), pe = new Prog(), po = new Prog();
    private final int[] tex = new int[5];
    private final SurfaceTexture[] st = new SurfaceTexture[6]; private final Surface[] sf = new Surface[6]; private final float[][] mt = new float[6][16];
    private HandlerThread thread; private Handler hd; private final Stage stage = new Stage(); private volatile boolean alive;
    volatile boolean spotOn; volatile int spotW = 16, spotH = 9; volatile Runnable ready; volatile long lastFrame;
    private float spotK, fade = 1; private int on = 0, before = 0; private long last;

    Compositor() {
        squareVertex = ByteBuffer.allocateDirect(quad.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer(); squareVertex.put(quad).position(0);
        Matrix.setIdentityM(unit, 0); for (float[] m : mt) Matrix.setIdentityM(m, 0);
    }
    Surface spotSurface() { return alive ? sf[SPOT] : null; }
    /** Surface où décoder la caméra distante du créneau donné, ou null si le moteur est arrêté. */
    Surface slot(int i) { return alive ? sf[i] : null; }

    private static void link(Context c, Prog g, int frag) {
        g.id = GlUtil.createProgram(GlUtil.getStringFromRaw(c, R.raw.mix_vertex), GlUtil.getStringFromRaw(c, frag));
        g.pos = GLES20.glGetAttribLocation(g.id, "aPosition"); g.tex = GLES20.glGetAttribLocation(g.id, "aTextureCoord");
        g.uTex = GLES20.glGetUniformLocation(g.id, "uTex"); g.uM = GLES20.glGetUniformLocation(g.id, "uM"); g.uA = GLES20.glGetUniformLocation(g.id, "uA"); g.uFit = GLES20.glGetUniformLocation(g.id, "uFit");
    }
    @Override protected void initGlFilter(Context c) {
        link(c, p2, R.raw.plan_2d); link(c, pe, R.raw.plan_oes); link(c, po, R.raw.habillage); GlUtil.createExternalTextures(5, tex, 0);
        for (int i = 1; i <= OVER; i++) { st[i] = new SurfaceTexture(tex[i - 1]); if (i == OVER) st[i].setDefaultBufferSize(getWidth(), getHeight()); sf[i] = new Surface(st[i]); }
        alive = true; thread = new HandlerThread("habillage"); thread.start(); hd = new Handler(thread.getLooper()); hd.post(loop);
        Runnable r = ready; if (r != null) App.ui.post(r);
    }
    private final java.util.concurrent.locks.ReentrantLock pen = new java.util.concurrent.locks.ReentrantLock();
    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!alive) return; long t0 = System.currentTimeMillis(); Canvas c = null; Surface s = sf[OVER];
            pen.lock(); if (!alive) { pen.unlock(); return; }
            try { c = s.lockHardwareCanvas(); stage.draw(c, getWidth(), getHeight(), t0, App.m, false, true); } catch (Throwable e) { App.log("habillage", e); }
            finally { if (c != null) try { s.unlockCanvasAndPost(c); } catch (Throwable ignored) { } pen.unlock(); }
            if (alive) hd.postDelayed(this, Math.max(4, (stage.moving() ? 33 : 100) - (System.currentTimeMillis() - t0)));
        }
    };
    private void use(Prog g, int unitTex, int target, int id, float[] m) {
        GLES20.glUseProgram(g.id);
        squareVertex.position(0); GLES20.glVertexAttribPointer(g.pos, 3, GLES20.GL_FLOAT, false, 20, squareVertex); GLES20.glEnableVertexAttribArray(g.pos);
        squareVertex.position(3); GLES20.glVertexAttribPointer(g.tex, 2, GLES20.GL_FLOAT, false, 20, squareVertex); GLES20.glEnableVertexAttribArray(g.tex);
        GLES20.glUniformMatrix4fv(g.uM, 1, false, m, 0); GLES20.glUniform1i(g.uTex, unitTex); GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unitTex); GLES20.glBindTexture(target, id);
    }
    /** Dessine une source dans un rectangle, en pixels. cover : remplit en rognant ; sinon image entière sur fond noir. */
    private void plan(int src, float x, float y, float w, float h, boolean cover, float a) {
        if (a <= 0) return; float rs; Prog g;
        if (src == 0) { use(g = p2, 0, GLES20.GL_TEXTURE_2D, previousTexId, unit); rs = getWidth() / (float) getHeight(); }
        else { use(g = pe, 1, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[src - 1], mt[src]); if (src == SPOT) rs = spotW / (float) Math.max(1, spotH); else { Cams.Cam c = Cams.at(src); rs = c == null ? 16 / 9f : c.w / (float) Math.max(1, c.h); } }
        float ra = w / h, fx = 1, fy = 1; if (cover ? rs > ra : rs < ra) fx = ra / rs; else fy = rs / ra;
        GLES20.glViewport(Math.round(x), Math.round(y), Math.round(w), Math.round(h)); GLES20.glUniform2f(g.uFit, fx, fy); GLES20.glUniform1f(g.uA, Math.min(1, a)); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }
    private void box(float x, float y, float w, float h, float r, float g, float b) { GLES20.glEnable(GLES20.GL_SCISSOR_TEST); GLES20.glScissor(Math.round(x), Math.round(y), Math.round(w), Math.round(h)); GLES20.glClearColor(r, g, b, 1); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); GLES20.glDisable(GLES20.GL_SCISSOR_TEST); GLES20.glClearColor(0, 0, 0, 1); }

    @Override protected void drawFilter() {
        long now = SystemClock.elapsedRealtime(); float dt = Math.min(.1f, (now - last) / 1000f); last = now; lastFrame = now;
        for (int i = 1; i <= OVER; i++) try { st[i].updateTexImage(); st[i].getTransformMatrix(mt[i]); } catch (RuntimeException e) { App.log("texture", e); }
        int W = getWidth(), H = getHeight(), main = Cams.slot(Cams.main), two = Cams.slot(Cams.two), lay = main == two ? 0 : Cams.layout; boolean tall = H > W; float full = W / (float) H;
        if (main != on) { before = on; on = main; fade = 0; } fade = Math.min(1, fade + dt / .3f); spotK = Math.max(0, Math.min(1, spotK + (spotOn ? dt : -dt) / .25f));
        GLES20.glClearColor(0, 0, 0, 1); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        if (spotK < 1) {
            if (lay == 2) { // deux images côte à côte, ou l'une sur l'autre en vertical
                float g = Math.max(2, Math.min(W, H) / 180f), a = tall ? W : (W - g) / 2, b = tall ? (H - g) / 2 : H; float x2 = tall ? 0 : a + g, y1 = tall ? b + g : 0;
                if (fade < 1) plan(before, 0, y1, a, b, true, 1); plan(on, 0, y1, a, b, true, fade); plan(two, x2, 0, a, b, true, 1);
            } else {
                boolean cover = true; Cams.Cam c = Cams.at(on); if (c != null && (c.w > c.h) == tall) cover = false; // plan tourné autrement : on le montre entier
                if (fade < 1) plan(before, 0, 0, W, H, true, 1); plan(on, 0, 0, W, H, cover, fade);
                if (lay == 1) { float w = tall ? W * .4f : W * .29f, h = w / (tall ? .75f : full), m = Math.min(W, H) * .05f, x = W - w - m, y = Math.min(W, H) * .13f, e = Math.max(2, Math.min(W, H) / 200f); box(x - e, y - e, w + 2 * e, h + 2 * e, 1, 1, 1); plan(two, x, y, w, h, true, 1); }
            }
        }
        plan(SPOT, 0, 0, W, H, false, spotK);
        GLES20.glViewport(0, 0, W, H); use(po, 2, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex[OVER - 1], mt[OVER]); // la classe mère trace ce dernier plan
    }
    @Override protected void disableResources() { GLES20.glDisable(GLES20.GL_BLEND); GlUtil.disableResources(po.tex, po.pos); GLES20.glActiveTexture(GLES20.GL_TEXTURE0); }
    private boolean uses(Surface s) { if (s != null) for (Surface x : sf) if (x == s) return true; return false; }
    private static boolean held(Surface s) { for (Cams.Cam c : Cams.list) if (c.using == s) return true; return false; }
    @Override public void release() {
        alive = false; spotOn = false; if (thread != null) thread.quitSafely();
        // personne ne doit encore dessiner ou décoder sur une surface qu'on libère
        boolean free = false; try { free = pen.tryLock(400, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        long end = SystemClock.elapsedRealtime() + 500; for (Cams.Cam c : Cams.list) while (uses(c.using) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(4);
        for (int i = 1; i <= OVER; i++) if (sf[i] != null && (i != OVER || free) && !held(sf[i])) { sf[i].release(); st[i].release(); }
        if (free) pen.unlock();
        GLES20.glDeleteProgram(p2.id); GLES20.glDeleteProgram(pe.id); GLES20.glDeleteProgram(po.id); GLES20.glDeleteTextures(5, tex, 0);
    }
}
