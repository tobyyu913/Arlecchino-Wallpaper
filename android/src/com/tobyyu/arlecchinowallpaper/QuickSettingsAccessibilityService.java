package com.tobyyu.arlecchinowallpaper;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import java.util.ArrayList;
import java.util.List;

/** Performs system navigation with edge strips, without reading app window content. */
public final class QuickSettingsAccessibilityService extends AccessibilityService {
  private static volatile QuickSettingsAccessibilityService connected;
  private static final String PREFS = "home";
  private static final String APP = "com.tobyyu.arlecchinowallpaper";
  private static final String HOME = "com.tobyyu.arlecchinowallpaper";
  private final Handler main = new Handler(Looper.getMainLooper());
  private final List<View> strips = new ArrayList<>();
  private WindowManager windows;
  private android.database.ContentObserver keeper;
  private String foregroundPackage = "";
  private boolean homeActive;
  private boolean overlayReady;
  private boolean bottomArmed;
  private GestureStrip bottomStrip;
  private final Runnable hideBottom = () -> setBottomArmed(false);

  static boolean isConnected() { return connected != null; }
  static boolean isBottomArmed() { return connected != null && connected.bottomArmed; }

  private void setBottomArmed(boolean armed) {
    main.removeCallbacks(hideBottom);
    bottomArmed = armed;
    if (bottomStrip != null && windows != null && bottomStrip.isAttachedToWindow()) {
      WindowManager.LayoutParams p = (WindowManager.LayoutParams) bottomStrip.getLayoutParams();
      p.height = Math.round((armed ? 36 : 5) * getResources().getDisplayMetrics().density);
      try { windows.updateViewLayout(bottomStrip, p); } catch (RuntimeException ignored) {}
      bottomStrip.invalidate();
    }
    if (armed) main.postDelayed(hideBottom, 4000);
  }

  static void setHomeActive(boolean active) {
    QuickSettingsAccessibilityService service = connected;
    if (service != null) {
      service.homeActive = active;
      service.foregroundPackage = active ? HOME : "";
      if (active && service.bottomArmed) service.setBottomArmed(false);
      service.updateStrips();
    }
  }

  static boolean openQuickSettings() {
    return performSystemAction(GLOBAL_ACTION_QUICK_SETTINGS);
  }

  static boolean performSystemAction(int action) {
    QuickSettingsAccessibilityService service = connected;
    return service != null && service.performGlobalAction(action);
  }

  static void featureChanged(Context context, boolean enabled) {
    QuickSettingsAccessibilityService service = connected;
    if (service != null) service.applyFeature(enabled);
    else if (!enabled) restoreNavigation(context);
    NavigationKeeperJobService.updateSchedule(context, enabled);
  }

  static boolean hasSecureSettingsPermission(Context context) {
    return context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
        == android.content.pm.PackageManager.PERMISSION_GRANTED;
  }

  static void recoverIfUnavailable(Context context) {
    android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
    if (!prefs.getBoolean("navHiddenByArlecchino", false)) return;
    if (!isAccessibilityServiceEnabled(context)) {
      restoreNavigation(context);
      NavigationKeeperJobService.updateSchedule(context, false);
    }
  }

  static boolean isAccessibilityServiceEnabled(Context context) {
    String enabled = Settings.Secure.getString(context.getContentResolver(),
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    return enabled != null && enabled.contains(APP)
        && enabled.contains("QuickSettingsAccessibilityService");
  }

  static boolean featureRequested(Context context) {
    return context.getSharedPreferences(PREFS, MODE_PRIVATE)
        .getBoolean("fullScreenControls", true);
  }

  static void enforceNavigation(Context context) {
    if (!hasSecureSettingsPermission(context)) return;
    android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
    if (!prefs.getBoolean("navPreviousSaved", false)) {
      prefs.edit()
          .putInt("navPreviousMode", Settings.Secure.getInt(context.getContentResolver(), "navigation_mode", 0))
          .putInt("navPreviousForce", Settings.Global.getInt(context.getContentResolver(), "force_fsg_nav_bar", 0))
          .putBoolean("navPreviousSaved", true)
          .apply();
    }
    if (Settings.Secure.getInt(context.getContentResolver(), "navigation_mode", 0) != 2)
      Settings.Secure.putInt(context.getContentResolver(), "navigation_mode", 2);
    if (Settings.Global.getInt(context.getContentResolver(), "force_fsg_nav_bar", 0) != 1)
      Settings.Global.putInt(context.getContentResolver(), "force_fsg_nav_bar", 1);
    prefs.edit().putBoolean("navHiddenByArlecchino", true).apply();
  }

  private boolean featureEnabled() {
    return getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("fullScreenControls", true);
  }

  @Override public void onServiceConnected() {
    super.onServiceConnected();
    connected = this;
    windows = (WindowManager) getSystemService(WINDOW_SERVICE);
    applyFeature(featureEnabled());
  }

  @Override public void onAccessibilityEvent(AccessibilityEvent event) {
    CharSequence packageName = event.getPackageName();
    if (packageName != null) {
      String reported = packageName.toString();
      CharSequence className = event.getClassName();
      boolean homeActivity = APP.equals(reported) && className != null
          && className.toString().endsWith("HomeActivity");
      if (!APP.equals(reported) || homeActivity) foregroundPackage = reported;
      // HomeActivity owns this state through its focus lifecycle. Accessibility events
      // also arrive for transient system windows while Home is still visible; using
      // those events to clear homeActive leaves the edge overlays covering the rail.
      if (homeActivity) homeActive = true;
    }
    if (featureEnabled() && hasSecureSettingsPermission(this) && !overlayReady) applyFeature(true);
    updateStrips();
    if (featureEnabled()) keepNavigationHidden();
  }

  private void applyFeature(boolean enabled) {
    if (enabled && hasSecureSettingsPermission(this)) {
      installStrips();
      if (overlayReady) {
        keepNavigationHidden();
        observeNavigationSettings();
        NavigationKeeperJobService.updateSchedule(this, true);
      }
    } else {
      removeStrips();
      stopObservingNavigationSettings();
      if (!enabled) {
        NavigationKeeperJobService.updateSchedule(this, false);
        restoreNavigation(this);
      }
    }
  }

  private void installStrips() {
    if (overlayReady || windows == null) return;
    float density = getResources().getDisplayMetrics().density;
    int edge = Math.round(26 * density);
    int bottom = Math.round(5 * density);
    try {
      addStrip(new GestureStrip(Kind.LEFT), edge, -1, Gravity.LEFT | Gravity.TOP);
      addStrip(new GestureStrip(Kind.RIGHT), edge, -1, Gravity.RIGHT | Gravity.TOP);
      bottomStrip = new GestureStrip(Kind.BOTTOM);
      addStrip(bottomStrip, -1, bottom, Gravity.BOTTOM | Gravity.LEFT);
      overlayReady = true;
      updateStrips();
    } catch (RuntimeException failure) {
      removeStrips();
    }
  }

  private void addStrip(View view, int width, int height, int gravity) {
    WindowManager.LayoutParams params = new WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT);
    params.gravity = gravity;
    params.setTitle("Arlecchino gesture edge");
    windows.addView(view, params);
    strips.add(view);
  }

  private void updateStrips() {
    if (!overlayReady) return;
    KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
    boolean locked = keyguard != null && keyguard.isKeyguardLocked();
    boolean home = homeActive;
    boolean keyboard = foregroundPackage.toLowerCase(java.util.Locale.ROOT).contains("inputmethod")
        || foregroundPackage.toLowerCase(java.util.Locale.ROOT).contains("keyboard");
    for (View strip : strips) {
      Kind kind = (Kind) strip.getTag();
      boolean visible = !locked && (kind == Kind.BOTTOM ? !keyboard : (!home || keyboard));
      strip.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
  }

  private void removeStrips() {
    main.removeCallbacks(hideBottom);
    bottomArmed = false;
    if (windows != null) for (View strip : strips) {
      try { windows.removeView(strip); } catch (RuntimeException ignored) {}
    }
    strips.clear();
    bottomStrip = null;
    overlayReady = false;
  }

  private void keepNavigationHidden() {
    enforceNavigation(this);
  }

  private void observeNavigationSettings() {
    if (keeper != null || !hasSecureSettingsPermission(this)) return;
    keeper = new android.database.ContentObserver(main) {
      @Override public void onChange(boolean selfChange, Uri uri) {
        if (featureEnabled()) keepNavigationHidden();
      }
    };
    getContentResolver().registerContentObserver(
        Settings.Secure.getUriFor("navigation_mode"), false, keeper);
    getContentResolver().registerContentObserver(
        Settings.Global.getUriFor("force_fsg_nav_bar"), false, keeper);
  }

  private void stopObservingNavigationSettings() {
    if (keeper == null) return;
    try { getContentResolver().unregisterContentObserver(keeper); }
    catch (RuntimeException ignored) {}
    keeper = null;
  }

  static void restoreNavigation(Context context) {
    if (!hasSecureSettingsPermission(context)) return;
    android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
    if (!prefs.getBoolean("navPreviousSaved", false)) return;
    Settings.Secure.putInt(context.getContentResolver(), "navigation_mode",
        prefs.getInt("navPreviousMode", 0));
    Settings.Global.putInt(context.getContentResolver(), "force_fsg_nav_bar",
        prefs.getInt("navPreviousForce", 0));
    prefs.edit().putBoolean("navPreviousSaved", false)
        .putBoolean("navHiddenByArlecchino", false).apply();
  }

  private enum Kind { LEFT, RIGHT, BOTTOM }

  private final class GestureStrip extends View {
    private final Kind kind;
    private float downX, downY;
    private long downTime;
    private boolean tracking;

    GestureStrip(Kind kind) {
      super(QuickSettingsAccessibilityService.this);
      this.kind = kind;
      setTag(kind);
      setBackgroundColor(android.graphics.Color.TRANSPARENT);
      setOnTouchListener((v, event) -> onGesture(event));
    }

    @Override protected void onDraw(android.graphics.Canvas canvas) {
      super.onDraw(canvas);
      if (kind != Kind.BOTTOM || !bottomArmed) return;
      float d = getResources().getDisplayMetrics().density;
      android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
      p.setColor(0xDDFFFFFF);
      float cx = getWidth() / 2f, bottom = getHeight() - 6 * d;
      canvas.drawRoundRect(cx - 54 * d, bottom - 4 * d, cx + 54 * d, bottom, 2 * d, 2 * d, p);
    }

    private boolean onGesture(MotionEvent event) {
      int action = event.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        downX = event.getRawX(); downY = event.getRawY(); downTime = android.os.SystemClock.uptimeMillis();
        tracking = true;
        return true;
      }
      if (!tracking) return true;
      if (action == MotionEvent.ACTION_UP) {
        tracking = false;
        float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
        float threshold = 48 * getResources().getDisplayMetrics().density;
        long held = android.os.SystemClock.uptimeMillis() - downTime;
        if (kind == Kind.LEFT && dx > threshold && Math.abs(dx) > Math.abs(dy) * 1.2f)
          performSystemAction(GLOBAL_ACTION_BACK);
        else if (kind == Kind.RIGHT && dx < -threshold && Math.abs(dx) > Math.abs(dy) * 1.2f)
          performSystemAction(GLOBAL_ACTION_BACK);
        else if (kind == Kind.BOTTOM && dy < -threshold && Math.abs(dy) > Math.abs(dx) * 1.1f) {
          if (!homeActive && !bottomArmed) setBottomArmed(true);
          else {
            setBottomArmed(false);
            performSystemAction(held >= 220 ? GLOBAL_ACTION_RECENTS : GLOBAL_ACTION_HOME);
          }
        }
        else if (kind == Kind.BOTTOM && homeActive
            && Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy))
          performSystemAction(GLOBAL_ACTION_RECENTS);
        return true;
      }
      if (action == MotionEvent.ACTION_CANCEL) tracking = false;
      return true;
    }
  }

  @Override public void onInterrupt() {}

  @Override public boolean onUnbind(android.content.Intent intent) {
    removeStrips();
    stopObservingNavigationSettings();
    NavigationKeeperJobService.updateSchedule(this, false);
    restoreNavigation(this);
    if (connected == this) connected = null;
    return super.onUnbind(intent);
  }

  @Override public void onDestroy() {
    removeStrips();
    stopObservingNavigationSettings();
    NavigationKeeperJobService.updateSchedule(this, false);
    restoreNavigation(this);
    if (connected == this) connected = null;
    super.onDestroy();
  }
}
