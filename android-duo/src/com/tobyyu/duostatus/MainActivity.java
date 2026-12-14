package com.tobyyu.duostatus;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.ComponentName;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;

/** Setup for the optional overlay. The launcher's own status display is independent. */
public final class MainActivity extends Activity {
  private TextView state;
  private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(24), dp(32), dp(24), dp(24));
    body.setBackgroundColor(0xFF17141A);
    TextView title = new TextView(this);
    title.setText("Duo Status"); title.setTextColor(Color.WHITE); title.setTextSize(28);
    body.addView(title);
    TextView info = new TextView(this);
    info.setText("A Duo status display for other home screens. It hides when you open an app or lock the phone. Arlecchino Home keeps its built-in display, and Android keeps its own status bar.");
    info.setTextSize(16); info.setTextColor(0xFFD2CBD0); info.setPadding(0,dp(16),0,dp(12));
    body.addView(info);
    this.state = new TextView(this); this.state.setTextColor(Color.WHITE); this.state.setTextSize(16);
    body.addView(this.state);
    Button access = new Button(this); access.setText("Enable or disable overlay");
    access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
    body.addView(access);
    Button sim = new Button(this); sim.setText("Allow dual SIM signal access");
    sim.setOnClickListener(v -> {
      if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        requestPermissions(new String[] {Manifest.permission.READ_PHONE_STATE}, 10);
      else Toast.makeText(this, "Dual SIM signal access is enabled", Toast.LENGTH_SHORT).show();
    });
    body.addView(sim);
    TextView previewLabel = new TextView(this); previewLabel.setText("Preview");
    previewLabel.setTextSize(16); previewLabel.setTextColor(0xFFD2CBD0); previewLabel.setPadding(0,dp(18),0,0);
    body.addView(previewLabel);
    DuoStatusView preview = new DuoStatusView(this, null, null);
    LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(100),dp(120)); previewParams.gravity = Gravity.CENTER_HORIZONTAL;
    body.addView(preview, previewParams);
    preview.start();
    preview.addOnAttachStateChangeListener(new android.view.View.OnAttachStateChangeListener() {
      public void onViewAttachedToWindow(android.view.View v) { preview.start(); }
      public void onViewDetachedFromWindow(android.view.View v) { preview.stop(); }
    });
    ScrollView scroll = new ScrollView(this); scroll.addView(body); setContentView(scroll);
  }
  @Override protected void onResume() { super.onResume(); if (state != null) state.setText(DuoOverlayService.connected ? "Overlay is on" : "Overlay is off"); }
}
