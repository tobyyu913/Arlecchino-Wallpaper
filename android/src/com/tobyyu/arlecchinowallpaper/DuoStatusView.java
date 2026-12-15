package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.*;
import android.net.wifi.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.telephony.*;
import android.text.format.DateFormat;
import android.view.*;
import android.widget.*;
import java.util.Calendar;

/** A launcher-local Duo-inspired status column. No overlay, root or dangerous phone permission. */
final class DuoStatusView extends View {
  private final Activity activity;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Typeface roundedStatusTypeface;
  private final Typeface roundedBatteryTypeface;
  private final ConnectivityManager connectivity;
  private final WifiManager wifi;
  private final AudioManager audio;
  private final Bitmap appleFull;
  private final Bitmap appleAirplane;
  private final Bitmap appleBolt;
  private final Bitmap appleCharging;
  private final Bitmap appleCellArc;
  private final Bitmap appleWifiGlyph;
  private final TelephonyManager baseTelephony;
  private TelephonyManager telephony;
  private volatile boolean started;
  private boolean networkRegistered, signalRegistered, wifiConnected, charging, airplane, saver;
  private boolean activelyCharging;
  private boolean lastActiveCharging;
  private boolean chargingStateKnown;
  private float chargingTransition;
  private android.animation.ValueAnimator chargingAnimator;
  private int batteryStatus = BatteryManager.BATTERY_STATUS_UNKNOWN;
  private int battery = -1, wifiLevel = -1, cellLevel = -1;
  private double batteryEstimate = -1;
  private final Runnable batteryPoll = new Runnable() {
    @Override public void run() {
      updateBatteryEstimate();
      if (started) handler.postDelayed(this, 10000);
    }
  };
  private int mediaVolume, mediaVolumeMax = 1;
  private Object mobileCallback;
  private boolean mobileConnected;
  private int secondaryLevel = -1;
  private final Runnable signalPoll = this::refresh;

  private void readDualSignal() {
    handler.removeCallbacks(signalPoll);
    secondaryLevel = -1;
    if (!started || !mobileConnected || baseTelephony == null) return;
    handler.postDelayed(signalPoll, 5000);
    try {
      int data = Build.VERSION.SDK_INT >= 30 ? SubscriptionManager.getActiveDataSubscriptionId()
          : SubscriptionManager.getDefaultDataSubscriptionId();
      if (!SubscriptionManager.isValidSubscriptionId(data)) return;
      int activeLevel = levelFor(data);
      if (activeLevel >= 0) cellLevel = activeLevel;
      if (activity.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE)
          != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
      SubscriptionManager manager = activity.getSystemService(SubscriptionManager.class);
      java.util.List<SubscriptionInfo> sims = manager == null ? null : manager.getActiveSubscriptionInfoList();
      if (sims == null) return;
      for (SubscriptionInfo sim : sims) {
        if (sim.getSubscriptionId() == data) continue;
        secondaryLevel = levelFor(sim.getSubscriptionId());
        break;
      }
    } catch (RuntimeException unavailable) { secondaryLevel = -1; }
  }

  private int levelFor(int id) {
    SignalStrength signal = baseTelephony.createForSubscriptionId(id).getSignalStrength();
    return signal == null ? -1 : signal.getLevel();
  }

  private void drawDualSignal(Canvas canvas, float cx, float cy) {
    for (int i = 0; i < 4; i++) {
      float x = cx + (i - 1.5f) * 3.25f;
      paint.setColor(i < cellLevel ? Color.WHITE : 0x55FFFFFF);
      canvas.drawRoundRect(x-1.22f, cy-1.9f-i*1.35f, x+1.22f, cy+.55f, .65f, .65f, paint);
      paint.setColor(i < secondaryLevel ? Color.WHITE : 0x55FFFFFF);
      canvas.drawRoundRect(x-1.22f, cy+1.45f, x+1.22f, cy+3.55f, .65f, .65f, paint);
    }
  }
  private int networkType, networkOverride;
  private String mobileLabel = "DATA";
  private Runnable settingsAction;
  private Runnable quickSettingsAction;
  private final Runnable refreshTask = this::refresh;
  private final Runnable volumeTask = new Runnable() {
    @Override public void run() {
      updateMediaVolume();
      if (started) handler.postDelayed(this, 500);
    }
  };
  private final BroadcastReceiver receiver = new BroadcastReceiver() {
    @Override public void onReceive(Context context, Intent intent) {
      if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) readBattery(intent);
      scheduleRefresh();
    }
  };
  private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
    @Override public void onAvailable(Network value) { scheduleRefresh(); }
    @Override public void onLost(Network value) { scheduleRefresh(); }
    @Override public void onCapabilitiesChanged(Network value, NetworkCapabilities capabilities) { scheduleRefresh(); }
  };
  private final PhoneStateListener signal = new PhoneStateListener() {
    @Override public void onSignalStrengthsChanged(SignalStrength strength) { cellLevel = strength == null ? -1 : strength.getLevel(); scheduleRefresh(); }
  };
  DuoStatusView(Activity activity, Runnable settingsAction, Runnable quickSettingsAction) {
    super(activity);
    this.activity = activity; this.settingsAction = settingsAction; this.quickSettingsAction = quickSettingsAction;
    roundedStatusTypeface = Typeface.create(getResources().getFont(R.font.duo_rounded), 850, false);
    roundedBatteryTypeface = Typeface.create(getResources().getFont(R.font.duo_rounded), 850, false);
    connectivity = activity.getSystemService(ConnectivityManager.class);
    wifi = (WifiManager)activity.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    audio = activity.getSystemService(AudioManager.class);
    appleFull = BitmapFactory.decodeResource(getResources(), R.drawable.duo_full_apple);
    appleAirplane = BitmapFactory.decodeResource(getResources(), R.drawable.airplane_apple);
    appleBolt = BitmapFactory.decodeResource(getResources(), R.drawable.duo_bolt_apple);
    appleCharging = BitmapFactory.decodeResource(getResources(), R.drawable.duo_charging_apple);
    appleCellArc = BitmapFactory.decodeResource(getResources(), R.drawable.duo_cell_arc_apple);
    appleWifiGlyph = BitmapFactory.decodeResource(getResources(), R.drawable.duo_wifi_apple);
    baseTelephony = activity.getSystemService(TelephonyManager.class); telephony = baseTelephony;
    setClickable(false); setFocusable(true);
    setOnClickListener(v -> { if (this.quickSettingsAction != null) this.quickSettingsAction.run(); });
    setOnLongClickListener(v -> { if (this.settingsAction != null) this.settingsAction.run(); return true; });
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    refresh();
  }
  private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
  private void scheduleRefresh() {
    handler.removeCallbacks(refreshTask);
    if (started) handler.postDelayed(refreshTask, 80);
  }
  private void readBattery(Intent intent) {
    int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
    int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
    battery = scale > 0 && level >= 0
        ? Math.max(0, Math.min(100, Math.round(level * 100f / scale))) : -1;
    boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    boolean changed = chargingStateKnown && charging != plugged;
    charging = plugged;
    batteryStatus = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
    if (battery == 100 && intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL) {
      int counter = chargeCounter();
      if (counter > 0) activity.getSharedPreferences("home", Context.MODE_PRIVATE).edit()
          .putInt("batteryFullCounter", counter).apply();
    }
    updateBatteryEstimate();
    if (!chargingStateKnown) {
      chargingStateKnown = true;
      chargingTransition = charging ? 1f : 0f;
    } else if (changed) {
      animateChargingTransition();
    }
    updateContentDescription();
    invalidate();
  }
  private void animateChargingTransition() {
    if (chargingAnimator != null) chargingAnimator.cancel();
    float target = charging ? 1f : 0f;
    if (!started || !isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
      chargingTransition = target; invalidate(); return;
    }
    chargingAnimator = android.animation.ValueAnimator.ofFloat(chargingTransition, target);
    chargingAnimator.setDuration(380);
    chargingAnimator.setInterpolator(new android.view.animation.PathInterpolator(.2f, 0, .2f, 1));
    chargingAnimator.addUpdateListener(animation -> {
      chargingTransition = (Float) animation.getAnimatedValue(); invalidate();
    });
    chargingAnimator.start();
  }
  private int chargeCounter() {
    BatteryManager manager = activity.getSystemService(BatteryManager.class);
    if (manager == null) return -1;
    try { return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER); }
    catch (RuntimeException ignored) { return -1; }
  }
  private void updateBatteryEstimate() {
    boolean active = charging && batteryStatus == BatteryManager.BATTERY_STATUS_CHARGING;
    BatteryManager manager = activity.getSystemService(BatteryManager.class);
    if (active && manager != null) {
      try {
        int current = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
        // Positive values follow Android's charging convention. Zero and unsupported
        // readings are inconclusive; rely on the system's charging status for those.
        if (current > 0 && current < 20000) active = false;
      } catch (RuntimeException ignored) {}
    }
    if (active != activelyCharging) { activelyCharging = active; updateContentDescription(); invalidate(); }
    if (charging) lastActiveCharging = active;
    int full = activity.getSharedPreferences("home", Context.MODE_PRIVATE).getInt("batteryFullCounter", -1);
    int remaining = chargeCounter();
    double next = full > 0 && remaining >= 0 ? remaining * 100.0 / full : -1;
    // The counter can drift or reset. Fall back if it disagrees with Android's reading.
    if (next < 0 || next > 101 || battery < 0 || Math.abs(next - battery) > 2) next = -1;
    else next = Math.min(100, next);
    if (next != batteryEstimate) { batteryEstimate = next; updateContentDescription(); invalidate(); }
  }
  private String batteryText() {
    return batteryEstimate >= 0 ? String.format(java.util.Locale.US, "%.2f", batteryEstimate)
        : Integer.toString(battery);
  }
  void start() {
    if (started) { refresh(); return; }
    started = true;
    updateMediaVolume();
    handler.postDelayed(volumeTask, 500);
    handler.postDelayed(batteryPoll, 10000);
    networkType = networkOverride = 0;
    try {
      int subscription = Build.VERSION.SDK_INT >= 30 ? SubscriptionManager.getActiveDataSubscriptionId() : SubscriptionManager.getDefaultDataSubscriptionId();
      telephony = baseTelephony != null && SubscriptionManager.isValidSubscriptionId(subscription) ? baseTelephony.createForSubscriptionId(subscription) : baseTelephony;
    } catch (RuntimeException ignored) { telephony = baseTelephony; }
    IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
    filter.addAction(Intent.ACTION_TIME_TICK); filter.addAction(Intent.ACTION_TIME_CHANGED);
    filter.addAction(Intent.ACTION_TIMEZONE_CHANGED); filter.addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED);
    filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
    filter.addAction("miui.intent.action.POWER_SAVE_MODE_CHANGED");
    filter.addAction(WifiManager.RSSI_CHANGED_ACTION); filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
    Intent stickyBattery;
    if (Build.VERSION.SDK_INT >= 33)
      stickyBattery = activity.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
    else stickyBattery = activity.registerReceiver(receiver, filter);
    if (stickyBattery != null && Intent.ACTION_BATTERY_CHANGED.equals(stickyBattery.getAction()))
      readBattery(stickyBattery);
    try { if (connectivity != null) { connectivity.registerDefaultNetworkCallback(network); networkRegistered = true; } } catch (RuntimeException ignored) {}
    try { if (telephony != null) { telephony.listen(signal, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS); signalRegistered = true; } } catch (RuntimeException ignored) {}
    mobileCallback = MobileDisplay.start(activity, telephony, (type, override) -> { networkType = type; networkOverride = override; scheduleRefresh(); });
    refresh();
  }
  void stop() {
    if (!started) return;
    if (chargingAnimator != null) { chargingAnimator.cancel(); chargingAnimator = null; }
    chargingStateKnown = false;
    started = false; handler.removeCallbacks(signalPoll); handler.removeCallbacks(refreshTask); handler.removeCallbacks(volumeTask); handler.removeCallbacks(batteryPoll);
    activity.unregisterReceiver(receiver);
    if (networkRegistered) { try { connectivity.unregisterNetworkCallback(network); } catch (RuntimeException ignored) {} networkRegistered = false; }
    if (signalRegistered) { try { telephony.listen(signal, PhoneStateListener.LISTEN_NONE); } catch (RuntimeException ignored) {} signalRegistered = false; }
    MobileDisplay.stop(telephony, mobileCallback); mobileCallback = null;
  }
  private void refresh() {
    airplane = Settings.Global.getInt(activity.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0;
    PowerManager power = activity.getSystemService(PowerManager.class);
    saver = BatterySaverState.enabled(activity);
    wifiConnected = false; wifiLevel = -1; mobileConnected = false;
    try {
      NetworkCapabilities active = connectivity == null ? null : connectivity.getNetworkCapabilities(connectivity.getActiveNetwork());
      // VPN capabilities include underlying transports when Android exposes them.
      mobileConnected = active != null && active.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !active.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    } catch (RuntimeException ignored) {}
    try {
      WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
      wifiConnected = info != null && info.getSupplicantState() == android.net.wifi.SupplicantState.COMPLETED;
      if (wifiConnected) wifiLevel = WifiManager.calculateSignalLevel(info.getRssi(), 5);
    } catch (RuntimeException ignored) {}
    try {
      if (telephony != null) {
        SignalStrength strength = telephony.getSignalStrength();
        cellLevel = strength == null ? -1 : strength.getLevel();
        if (airplane || telephony.getSimState() == TelephonyManager.SIM_STATE_ABSENT) cellLevel = 0;
      }
    } catch (RuntimeException ignored) { cellLevel = -1; }
    try { if (telephony != null) networkType = telephony.getDataNetworkType(); } catch (RuntimeException ignored) {
      try { NetworkInfo info = connectivity == null ? null : connectivity.getActiveNetworkInfo(); if (info != null && info.getType() == ConnectivityManager.TYPE_MOBILE) networkType = info.getSubtype(); } catch (RuntimeException unavailable) {}
    }
    readDualSignal();
    mobileLabel = NetworkLabel.mobile(networkType, networkOverride);
    updateContentDescription();
    invalidate();
  }
  private String signalDescription(int level) {
    return level < 0 ? "unavailable" : level + " of 4";
  }
  private void updateContentDescription() {
    setContentDescription("Status. Battery " + (battery < 0 ? "unavailable" : batteryText() + " percent" + (batteryEstimate >= 0 ? " estimated" : "")) + (charging ? (activelyCharging ? ", charging" : ", plugged in, charging paused or weak") : "")
        + ". " + (mobileConnected ? "Mobile data " + mobileLabel : "Wi-Fi " + (wifiConnected ? "connected, signal " + wifiLevel + " of 4" : "not connected"))
        + ". " + (airplane ? "Airplane mode" : (mobileConnected ? "Data SIM " + signalDescription(cellLevel) + ", second SIM " + signalDescription(secondaryLevel) : "Cellular standby"))
        + ". Media volume " + Math.round(mediaVolume * 100f / mediaVolumeMax) + " percent. Tap to open Android Quick Settings.");
  }
  private void updateMediaVolume() {
    int next = 0, max = 1;
    try {
      if (audio != null) {
        max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        next = Math.max(0, Math.min(max, audio.getStreamVolume(AudioManager.STREAM_MUSIC)));
      }
    } catch (RuntimeException ignored) {}
    if (next != mediaVolume || max != mediaVolumeMax) {
      mediaVolume = next; mediaVolumeMax = max;
      updateContentDescription(); invalidate();
    }
  }
  @Override protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    float density = getResources().getDisplayMetrics().density;
    canvas.save(); canvas.scale(density, density);
    float width = getWidth() / density;
    // Keep the view generous for placement/layout, while drawing the status marks
    // at true icon scale. Scaling the source artwork to the former full view made
    // the ring look fuzzy and detached from the tiny volume dots.
    float cx = width / 2f, cy = 52;
    paint.setTypeface(roundedStatusTypeface);
    paint.setTextAlign(Paint.Align.CENTER); paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
    paint.setShadowLayer(.7f, 0, .4f, 0x88000000); paint.setTextSize(15.2f);
    paint.setTextScaleX(.95f);
    canvas.drawText(DateFormat.format(DateFormat.is24HourFormat(activity) ? "HH:mm" : "h:mm", Calendar.getInstance()).toString(), cx, 18, paint);
    paint.setTextScaleX(1);
    paint.clearShadowLayer();
    float progress = Math.max(0, Math.min(1, chargingTransition));
    if (progress < 1f) drawChargingLayer(canvas, cx, cy, false, 1f - progress);
    if (progress > 0f) drawChargingLayer(canvas, cx, cy, true, progress);
    canvas.restore();
  }

  private void drawChargingLayer(Canvas canvas, float cx, float cy, boolean plugged, float opacity) {
    float density = getResources().getDisplayMetrics().density;
    boolean layerActive = plugged && (activelyCharging || (!charging && lastActiveCharging));
    canvas.saveLayerAlpha(0, 0, getWidth() / density, getHeight() / density, Math.round(255 * opacity));
    paint.setAlpha(255);
    paint.setColorFilter(null);
    paint.setTextScaleX(1);
    paint.setTextAlign(Paint.Align.CENTER);
    canvas.save();
    canvas.scale(1.08f, 1.08f, cx, cy);
    // Apple’s complete image is drawn at its original aspect ratio. Separate
    // clips let the original dots reflect volume and replace Wi-Fi for data.
    float iconWidth = 34, iconHeight = iconWidth * appleFull.getHeight() / appleFull.getWidth();
    // The unplugged number overlaps the arc's top edge, as in the reference.
    // Keep the charging artwork in its existing position.
    float left = cx - iconWidth / 2f, top = 29.5f + 4.5f * chargingTransition;
    String arcLabel = battery >= 0 && !plugged ? batteryText() : null;
    float arcLabelSize = 10.3f;
    if (arcLabel != null) {
      paint.setTypeface(roundedBatteryTypeface);
      paint.setTextSize(arcLabelSize);
      float measured = paint.measureText(arcLabel);
      if (measured > iconWidth * .48f) arcLabelSize *= iconWidth * .48f / measured;
    }
    RectF dest = new RectF(left, top, left + iconWidth, top + iconHeight);
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(Color.WHITE);
    paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
    paint.setFilterBitmap(true);
    canvas.save();
    canvas.clipRect(left, top, left + iconWidth, top + iconHeight * .80f);
    if (arcLabel != null) {
      paint.setTextSize(arcLabelSize);
      float halfGap = paint.measureText(arcLabel) / 2f + 1.2f;
      Path labelGap = new Path();
      labelGap.moveTo(cx - halfGap + 1.5f, top - 6);
      labelGap.lineTo(cx + halfGap - 1.5f, top - 6);
      labelGap.lineTo(cx + halfGap + 1.5f, top + 7);
      labelGap.lineTo(cx - halfGap - 1.5f, top + 7);
      labelGap.close();
      canvas.clipOutPath(labelGap);
    }
    if (plugged) canvas.clipRect(left + iconWidth * .18f, top + iconHeight * .28f,
        left + iconWidth * .82f, top + iconHeight * .72f);
    if (airplane || mobileConnected) {
      canvas.clipOutRect(left + iconWidth * .18f, top + iconHeight * .28f,
          left + iconWidth * .82f, top + iconHeight * .72f);
    }
    // Keep the exact artwork as the track, then reveal its charged portion.
    paint.setAlpha(75);
    canvas.drawBitmap(appleFull, null, dest, paint);
    if (battery >= 0) {
      float charge = (float)(batteryEstimate >= 0 ? batteryEstimate / 100.0 : Math.max(0, Math.min(100, battery)) / 100.0);
      // The ring is centered lower than the center of the complete artwork,
      // which also includes the four dots. Its visible ends are at ~148°/32°.
      float centerY = top + iconWidth * .50f;
      Path charged = new Path();
      charged.moveTo(cx, centerY);
      RectF sweep = new RectF(cx - iconWidth, centerY - iconWidth,
          cx + iconWidth, centerY + iconWidth);
      charged.arcTo(sweep, 148, 244 * charge);
      charged.close();
      canvas.save();
      canvas.clipPath(charged);
      int chargeColor = plugged ? 0xFF66D98A : battery <= 20 ? 0xFFFF777F
          : saver ? 0xFFFFD166 : Color.WHITE;
      paint.setColorFilter(new PorterDuffColorFilter(chargeColor, PorterDuff.Mode.SRC_IN));
      paint.setAlpha(255);
      canvas.drawBitmap(appleFull, null, dest, paint);
      canvas.restore();
    }
    if (!airplane && !mobileConnected) {
      canvas.save();
      canvas.clipRect(left + iconWidth * .18f, top + iconHeight * .28f,
          left + iconWidth * .82f, top + iconHeight * .72f);
      paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
      paint.setAlpha(wifiConnected ? 255 : 100);
      canvas.drawBitmap(appleFull, null, dest, paint);
      canvas.restore();
    }
    canvas.restore();
    paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
    int activeDots = mediaVolume == 0 ? 0
        : Math.min(4, (mediaVolume * 4 + mediaVolumeMax - 1) / mediaVolumeMax);
    float[] dotEdges = {0f, .33f, .50f, .67f, 1f};
    for (int i = 0; i < 4; i++) {
      canvas.save();
      canvas.clipRect(left + iconWidth * dotEdges[i], top + iconHeight * .80f,
          left + iconWidth * dotEdges[i + 1], top + iconHeight);
      paint.setAlpha(i < activeDots ? 255 : 90);
      canvas.drawBitmap(appleFull, null, dest, paint);
      canvas.restore();
    }
    paint.setAlpha(255);
    paint.setColorFilter(null);
    if (airplane) {
      paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
      float planeWidth = iconWidth * .47f;
      float planeHeight = planeWidth * appleAirplane.getHeight() / appleAirplane.getWidth();
      float planeCenterY = top + iconHeight * .50f;
      canvas.drawBitmap(appleAirplane, null, new RectF(cx - planeWidth / 2f,
          planeCenterY - planeHeight / 2f, cx + planeWidth / 2f,
          planeCenterY + planeHeight / 2f), paint);
      paint.setColorFilter(null);
    } else if (mobileConnected) drawDualSignal(canvas, cx, top + iconHeight * .51f);
    if (plugged) {
      // Draw the original charging arc and its bolt together so the gap and
      // proportions stay aligned. The sweep only changes the arc brightness.
      // Match the original artwork at the same horizontal scale, and align
      // its arc with the uncharged icon. The charging asset includes extra
      // space above the ring for the lightning bolt.
      float chargingTop = top - iconWidth * .089f;
      RectF chargingDest = new RectF(left, chargingTop, left + iconWidth,
          chargingTop + iconWidth * appleCharging.getHeight() / appleCharging.getWidth());
      paint.setColorFilter(layerActive ? null : new PorterDuffColorFilter(0xFF999999, PorterDuff.Mode.SRC_IN));
      paint.setAlpha(75);
      canvas.drawBitmap(appleCharging, null, chargingDest, paint);
      float amount = (float)(batteryEstimate >= 0 ? batteryEstimate / 100.0
          : Math.max(0, Math.min(100, battery)) / 100.0);
      float middleY = chargingTop + iconWidth * (49f / 81f);
      Path active = new Path();
      active.moveTo(cx, middleY);
      active.arcTo(new RectF(cx-iconWidth, middleY-iconWidth,
          cx+iconWidth, middleY+iconWidth), 148, 244 * amount);
      active.close();
      canvas.save();
      canvas.clipPath(active);
      paint.setAlpha(255);
      canvas.drawBitmap(appleCharging, null, chargingDest, paint);
      canvas.restore();
      // Color the extracted lightning separately from the ring and its fill.
      float boltLeft = left + iconWidth * (33f / 81f);
      float boltTop = chargingTop - iconWidth / 81f;
      paint.setColorFilter(new PorterDuffColorFilter(layerActive ? Color.WHITE : 0xFF999999, PorterDuff.Mode.SRC_IN));
      paint.setAlpha(layerActive ? 255 : 145);
      canvas.drawBitmap(appleBolt, null, new RectF(boltLeft, boltTop,
          boltLeft + iconWidth * (21f / 81f), boltTop + iconWidth * (24f / 81f)), paint);
      paint.setColorFilter(null);
      paint.setAlpha(255);
    }
    if (battery >= 0) {
      paint.setColor(layerActive ? 0xFF66D98A : battery <= 20 ? 0xFFFF777F
          : saver ? 0xFFFFD166 : Color.WHITE);
      if (!plugged) paint.setTypeface(roundedBatteryTypeface);
      paint.setTextSize(plugged ? 9 : arcLabelSize);
      paint.setShadowLayer(1f, 0, .5f, 0xAA000000);
      canvas.drawText(plugged ? batteryText() + "%" : arcLabel, cx,
          plugged ? top + iconHeight + 13 : top + 7.5f, paint);
      paint.clearShadowLayer();
    }
    canvas.restore();
    canvas.restore();
  }
}
