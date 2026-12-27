package com.bsinaly.bslive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/** Aperçu fidèle de l'habillage, sur un terrain dessiné. fix : vignette figée d'un réglage donné. */
final class StageView extends View {
    private final Stage stage = new Stage(); private final Paint p = new Paint(); private final M fix; private final boolean live, tall; private final float zoom;
    StageView(Context c, M fixed, boolean portrait, float zoom) { super(c); fix = fixed; live = fixed == null; tall = portrait; this.zoom = zoom; setClipToOutline(true); setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND); setBackground(Ui.box(c, Ui.INK, 10)); }
    @Override protected void onMeasure(int w, int h) { int x = MeasureSpec.getSize(w); setMeasuredDimension(x, tall ? x * 16 / 9 : x * 9 / 16); }
    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight(); if (w == 0) return; float y = h * .36f;
        if (!(live ? App.m : fix).match()) { // plateau : un présentateur derrière sa table
            p.setColor(0xFF2F4858); c.drawRect(0, 0, w, h, p); p.setColor(0xFF3B5A6D); for (int i = 0; i < 6; i += 2) c.drawRect(w * i / 6f, 0, w * (i + 1) / 6f, h, p);
            float cx = w / 2f, q = Math.min(w, h); p.setColor(0xFFE9C46A); c.drawRoundRect(cx - q * .27f, h * .5f, cx + q * .27f, h * 1.1f, q * .16f, q * .16f, p); p.setColor(0xFF6B4226); c.drawCircle(cx, h * .36f, q * .13f, p); p.setColor(0xFF8A5A34); c.drawRect(0, h * .84f, w, h, p);
        } else {
        p.setShader(new LinearGradient(0, 0, 0, y, 0xFF8FBAD3, 0xFFDCE7E4, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, y, p);
        p.setShader(new LinearGradient(0, y, 0, h, 0xFFB98A52, 0xFF9A6A38, Shader.TileMode.CLAMP)); c.drawRect(0, y, w, h, p); p.setShader(null);
        p.setColor(0xFF4E7D3E); for (int i = 0; i < 14; i++) c.drawCircle(w * (i / 13f), y, h * (.05f + .025f * ((i * 7) % 4)), p);
        p.setColor(0xFFA97B46); c.drawRect(0, y, w, h, p); p.setColor(0x66FFFFFF); c.drawRect(0, h * .56f, w, h * .567f, p); }
        int W = tall ? 720 : 1280, H = tall ? 1280 : 720; c.save(); c.scale(w / (float) W, h / (float) H);
        if (zoom > 1) c.scale(zoom, zoom, 0, 0);
        stage.draw(c, W, H, System.currentTimeMillis(), live ? App.m : fix, true, false); c.restore();
        if (live && isShown()) postInvalidateDelayed(stage.moving() ? 33 : 250);
    }
}
