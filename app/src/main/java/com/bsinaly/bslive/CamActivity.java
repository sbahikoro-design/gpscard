package com.bsinaly.bslive;

import android.Manifest;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.pedro.encoder.input.sources.video.Camera2Source;
import java.io.ByteArrayOutputStream;

/** Ce téléphone devient une caméra du studio. Un cadre rouge dit quand il est à l'antenne. */
public class CamActivity extends Activity {
    CamStream s; private Camera2Source cam; private TextureView tv; private TextView chip; private View frame; private Button mute; private boolean tall, on, asked; private int side = -1; int state; boolean air;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); tall = getIntent().getBooleanExtra("tall", false); setRequestedOrientation(tall ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(Ui.INK); tv = new TextureView(this); FrameLayout.LayoutParams c = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER); root.addView(tv, c);
        root.addOnLayoutChangeListener((v, a, t, r, bt, x0, x1, x2, x3) -> { int w = r - a, h = bt - t; float k = tall ? 9 / 16f : 16 / 9f; int vw = Math.min(w, Math.round(h * k)), vh = Math.round(vw / k); if (w > 0 && (c.width != vw || c.height != vh)) { c.width = vw; c.height = vh; v.post(() -> tv.setLayoutParams(c)); } });
        frame = new View(this); root.addView(frame, -1, -1); chip = Ui.text(this, "Connexion au studio…", 22, Draw.C8, Ui.WHITE); chip.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8)); FrameLayout.LayoutParams q = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); q.topMargin = Ui.dp(this, 22); root.addView(chip, q);
        LinearLayout bar = Ui.row(this); String[] n = {"Caméra", "Lampe", "Micro", "Quitter"}; for (int i = 0; i < 4; i++) { int k = i; Button x = Ui.button(this, n[i], 0xCC222A35, Ui.WHITE, v -> act(k)); if (i == 2) mute = x; bar.addView(x, Ui.part(this, i == 0 ? 0 : 8)); }
        FrameLayout.LayoutParams z = new FrameLayout.LayoutParams(Math.min(Ui.dp(this, 460), getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 32)), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); z.bottomMargin = Ui.dp(this, 22); root.addView(bar, z); setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() { public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { open(); } public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { if (s != null && s.isOnPreview()) s.getGlInterface().setPreviewResolution(w, h); } public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { shut(); return true; } public void onSurfaceTextureUpdated(SurfaceTexture t) { } });
        tv.setOnTouchListener((v, e) -> { if (cam != null) try { if (e.getPointerCount() > 1) cam.setZoom(e, .1f); else if (e.getAction() == MotionEvent.ACTION_UP) { v.performClick(); cam.tapToFocus(v, e); } } catch (RuntimeException x) { App.log("zoom", x); } return true; });
    }
    private void act(int k) {
        if (k == 3) { finish(); return; } if (cam == null) return;
        try { if (k == 0) cam.switchCamera(); else if (k == 1) { if (cam.isLanternEnabled()) cam.disableLantern(); else cam.enableLantern(); } else { s.mic.muted = !s.mic.muted; mute.setText(s.mic.muted ? "Muet" : "Micro"); } } catch (Throwable e) { App.toast(k == 1 ? "Pas de lampe sur cette caméra" : "Impossible sur ce téléphone"); }
    }
    @Override protected void onResume() { super.onResume(); on = true; open(); }
    @Override protected void onPause() { super.onPause(); on = false; shut(); }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { open(); }
    private void open() {
        if (!on || s != null || !tv.isAvailable()) return; String[] need = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
        for (String n : need) if (checkSelfPermission(n) != PackageManager.PERMISSION_GRANTED) { if (!asked) { asked = true; requestPermissions(need, 5); } else chip.setText("Autorisez la caméra et le micro dans les réglages"); return; }
        try {
            cam = new Camera2Source(this); MixMic mic = new MixMic(); Size z = Engine.pick(cam, 720); int w = z.getWidth(), h = z.getHeight(); String nm = getIntent().getStringExtra("nom");
            s = new CamStream(getApplicationContext(), cam, mic, getIntent().getStringExtra("ip"), getIntent().getStringExtra("code"), Licence.device().substring(0, 12), nm == null || nm.isEmpty() ? android.os.Build.MODEL : nm, tall ? h : w, tall ? w : h, this::show);
            if (!s.prepareVideo(w, h, 1500000, 30, 1, tall ? 90 : 0) || !s.prepareAudio(MixMic.RATE, true, 64000)) throw new IllegalStateException("encodeur");
            s.startPreview(tv); side = -1; s.startStream(""); s.go(); App.ui.post(tick);
        } catch (Throwable e) { App.log("camera", e); shut(); chip.setText("La caméra n'a pas pu s'ouvrir. Fermez les autres applications."); }
    }
    private void shut() { App.ui.removeCallbacks(tick); if (s == null) return; CamStream x = s; s = null; cam = null; x.end(); try { if (x.isStreaming()) x.stopStream(); if (x.isOnPreview()) x.stopPreview(); x.release(); } catch (Throwable e) { App.log("fermeture", e); } }
    private void show(int st, boolean a) {
        state = st; air = a; chip.setText(st == CamStream.BADCODE ? "Code refusé. Quittez et retapez le code." : st == CamStream.FULL ? "Le studio a déjà ses 3 caméras" : st == CamStream.SEARCH ? "Connexion au studio…" : a ? "À L'ANTENNE" : "Prêt, pas à l'antenne"); chip.setBackground(Ui.box(this, a ? Ui.RED : st == CamStream.ON ? 0xCC1B7A3D : 0xCC10141B, 10));
        GradientDrawable g = new GradientDrawable(); g.setStroke(Ui.dp(this, a ? 10 : 0), Ui.RED); frame.setBackground(g);
    }
    private final Runnable tick = new Runnable() { @SuppressWarnings("deprecation") @Override public void run() {
        CamStream x = s; if (x == null) return; int r = getWindowManager().getDefaultDisplay().getRotation(); if (r != side) { side = r; x.setOrientation(r == 0 ? 0 : r == 1 ? 270 : r == 2 ? 180 : 90); }
        Bitmap b = tv.getBitmap(tall ? 144 : 256, tall ? 256 : 144); if (b != null) { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 55, o); x.thumb(o.toByteArray()); } App.ui.postDelayed(this, 600);
    } };
}
