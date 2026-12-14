package com.tobyyu.duostatus;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.PixelFormat;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;

/** A non-interactive home-screen display, without access to window content. */
public final class DuoOverlayService extends AccessibilityService {
  static volatile boolean connected;
  private WindowManager windows;
  private DuoStatusView status;
  private String foreground = "";
  private boolean receiverRegistered;
  private final BroadcastReceiver lockReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context context, Intent intent) { updateVisibility(); }
  };
  private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
  @Override public void onServiceConnected() {
    super.onServiceConnected(); connected = true;
    windows = (WindowManager)getSystemService(WINDOW_SERVICE);
    status = new DuoStatusView(this, null, null);
    status.setVisibility(View.GONE);
    WindowManager.LayoutParams p = new WindowManager.LayoutParams(dp(80), dp(120),
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.TOP | Gravity.RIGHT; p.x = dp(12); p.y = dp(34);
    p.setTitle("Duo Status display");
    try { windows.addView(status, p); status.start(); }
    catch (RuntimeException e) { status = null; }
    IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
    filter.addAction(Intent.ACTION_SCREEN_ON); filter.addAction(Intent.ACTION_USER_PRESENT);
    if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(lockReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(lockReceiver, filter);
    receiverRegistered = true; updateVisibility();
  }
  @Override public void onAccessibilityEvent(AccessibilityEvent event) {
    if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.getPackageName() != null) {
      foreground = event.getPackageName().toString();
      updateVisibility();
    }
  }
  private boolean isOtherHome(String packageName) {
    if (packageName.isEmpty() || "com.tobyyu.arlecchinowallpaper".equals(packageName)) return false;
    Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    for (ResolveInfo item : getPackageManager().queryIntentActivities(home, 0)) {
      if (item.activityInfo != null && packageName.equals(item.activityInfo.packageName)) return true;
    }
    return false;
  }
  private void updateVisibility() {
    if (status == null) return;
    KeyguardManager keyguard = (KeyguardManager)getSystemService(KEYGUARD_SERVICE);
    android.os.PowerManager power = (android.os.PowerManager)getSystemService(POWER_SERVICE);
    boolean locked = keyguard != null && keyguard.isKeyguardLocked();
    boolean screenOff = power != null && !power.isInteractive();
    status.setVisibility(!locked && !screenOff && isOtherHome(foreground) ? View.VISIBLE : View.GONE);
  }
  @Override public void onInterrupt() {}
  @Override public boolean onUnbind(Intent intent) { cleanup(); return super.onUnbind(intent); }
  @Override public void onDestroy() { cleanup(); super.onDestroy(); }
  private void cleanup() {
    connected = false;
    if (status != null) { status.stop(); try { windows.removeView(status); } catch (RuntimeException ignored) {} status = null; }
    if (receiverRegistered) { unregisterReceiver(lockReceiver); receiverRegistered = false; }
  }
}
