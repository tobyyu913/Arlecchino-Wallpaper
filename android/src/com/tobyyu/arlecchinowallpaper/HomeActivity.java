package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.text.format.DateFormat;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Independent native launcher. Home, alphabet and search share one app surface. */
public final class HomeActivity extends Activity {
  private boolean blueTheme, refreshingTheme;
  private int INK = 0xFFF8F4F1, MUTED = 0xFFCBC2C5, ACCENT = 0xFFF2A2B0;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Map<String, App> dualApps = new HashMap<>();
  private final List<App> apps = new ArrayList<>();
  private final List<Row> rows = new ArrayList<>();
  private final Map<String, String> expandedNotifications = new HashMap<>();
  private final Set<String> favorites = new LinkedHashSet<>(), hidden = new HashSet<>();
  private final Map<String, Integer> sections = new HashMap<>();
  private final android.util.LruCache<String, Drawable> icons = new android.util.LruCache<>(192);
  private final ExecutorService iconWorker = Executors.newSingleThreadExecutor();
  private final Map<String, List<java.lang.ref.WeakReference<ImageView>>> iconWaiters = new HashMap<>();
  private final Map<String, String> sectionCache = new HashMap<>();
  private final android.util.LruCache<Integer, LinearLayout> gestureGroups = new android.util.LruCache<>(4);
  private int iconGeneration;
  private boolean iconPackReady;
  private Bitmap departureBitmap;
  private SharedPreferences prefs;
  private IconPack iconPack;
  private String iconPackPackage = "";
  private FrameLayout root;
  private View appScrim;
  private ImageView favoritesDeparture;
  private boolean departingFavorites, pendingGestureSettle;
  private android.animation.ValueAnimator favoritesAnimation;
  private int departureGeneration;
  private float departureOrigin;
  private int previewTransition;
  private ListView list;
  private LinearLayout homeHeader, clockBlock;
  private View clockSpacing;
  private HomeWidgets homeWidgets;
  private MusicPlayerView musicPlayer;
  private DuoStatusView duoStatus;
  private View navigationHandle;
  private boolean navigationGestureStream;
  private boolean edgeChildActive;
  private float navigationDownX, navigationDownY;
  private long navigationDownTime;
  private boolean statusTouchStream;
  private TextView clock, date;
  private EditText search;
  private View searchChip;
  private Alphabet rail;
  private FrameLayout gestureLayer;
  private ScrollView gestureScroll;
  private int previewIndex = -1;
  private float previewTop;
  private AppsAdapter adapter;
  private boolean all, searching, dead, registered, showIcons = true;
  private int generation, topInset, bottomInset, edgePointer = -1;
  private int gestureLeft, gestureRight, gestureBottom;
  private boolean systemGestureStream, widgetTouchStream, searchChipTouchStream;
  private Object backCallback;
  private float downX, downY;
  private Row downRow;
  private boolean edgeGesture, intercepted;
  private final BroadcastReceiver changes =
      new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
          String action = i.getAction();
          if (Intent.ACTION_WALLPAPER_CHANGED.equals(action)) {
            refreshWallpaperTheme();
            return;
          }
          if (HomeNotifications.CHANGED.equals(action)) {
            if (musicPlayer != null) musicPlayer.refreshArtwork();
            gestureGroups.evictAll();
            adapter.notifyDataSetChanged();
            return;
          }
          if (Intent.ACTION_TIME_TICK.equals(action)
              || Intent.ACTION_TIME_CHANGED.equals(action)
              || Intent.ACTION_DATE_CHANGED.equals(action)
              || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) updateClock();
          else {
            invalidateIcons();
            loadApps();
          }
        }
      };

  private static final class App {
    final String id, pkg, label;
    final ResolveInfo info;
    final LauncherActivityInfo other;
    final ComponentName component;
    final UserHandle user;

    App(LauncherActivityInfo activity, long serial, String suffix) {
      info = null;
      other = activity;
      user = activity.getUser();
      component = activity.getComponentName();
      pkg = component.getPackageName();
      id = component.flattenToString() + "#" + serial;
      label = activity.getLabel() + " · " + suffix;
      installed = activity.getFirstInstallTime();
    }
    final long installed;

    App(ResolveInfo info, String label, long installed) {
      this.info = info;
      this.label = label;
      this.installed = installed;
      pkg = info.activityInfo.packageName;
      other = null;
      user = android.os.Process.myUserHandle();
      component = new ComponentName(pkg, info.activityInfo.name);
      id = component.flattenToString();
    }
  }

  private static final class Row {
    final String title;
    final App app;
    final String folder;
    final String action;

    Row(String title, App app, String folder, String action) {
      this.title = title;
      this.app = app;
      this.folder = folder;
      this.action = action;
    }

    static Row app(App app) {
      return new Row(null, app, null, null);
    }

    static Row title(String title) {
      return new Row(title, null, null, null);
    }

    static Row action(String title, String action) {
      return new Row(title, null, null, action);
    }
  }

  private int dp(float n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private TextView text(String value, float size, int color) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setShadowLayer(dp(1.5f), 0, dp(.5f), 0xBF000000);
    return t;
  }

  private GradientDrawable background(int color, float radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  private void loadSets() {
    favorites.clear();
    hidden.clear();
    for (String s : prefs.getString("favorites", "").split("\n"))
      if (!s.isEmpty()) favorites.add(s);
    hidden.addAll(prefs.getStringSet("hidden", new HashSet<>()));
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    blueTheme = blueWallpaperActive();
    if (blueTheme) {
      INK = 0xFFEAF5FF;
      MUTED = 0xFFB3D1E3;
      ACCENT = 0xFF9CD7FF;
    }
    prefs = getSharedPreferences("home", MODE_PRIVATE);
    QuickSettingsAccessibilityService.recoverIfUnavailable(this);
    if (Build.VERSION.SDK_INT >= 29) {
      try {
        android.icu.text.Transliterator converter =
            android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII");
        AppIndex.setTransliterator(value -> {
          synchronized (converter) {
            return converter.transliterate(value);
          }
        });
      } catch (IllegalArgumentException ignored) {
      }
    }
    loadSets();
    showIcons = prefs.getBoolean("icons", true);
    iconPackPackage = prefs.getString("iconPack", "@outline");
    iconPack = new IconPack(this, "");
    iconPackReady = false;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
    getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    getWindow().setStatusBarColor(Color.TRANSPARENT);
    getWindow().setNavigationBarColor(Color.TRANSPARENT);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
    root = new FrameLayout(this);
    root.setFocusableInTouchMode(true);
    appScrim = new View(this);
    appScrim.setBackgroundColor(0x30000000);
    appScrim.setAlpha(0);
    root.addView(appScrim, new FrameLayout.LayoutParams(-1, -1));
    root.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[] {blueTheme ? 0x65071120 : 0x650B080D, blueTheme ? 0x30071120 : 0x300B080D, 0x00000000}));
    list = new ListView(this);
    list.setDivider(null);
    list.setVerticalScrollBarEnabled(false);
    list.setClipToPadding(false);
    list.setSelector(new ColorDrawable(blueTheme ? 0x4549637F : 0x264F2934));
    list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
    homeHeader = new LinearLayout(this);
    homeHeader.setOrientation(LinearLayout.VERTICAL);
    homeHeader.setClipChildren(false);
    View breathingRoom = new View(this);
    clockSpacing = breathingRoom;
    clockBlock = new LinearLayout(this);
    clockBlock.setOrientation(LinearLayout.VERTICAL);
    breathingRoom.setLayoutParams(
        new LinearLayout.LayoutParams(
            1, (int) (getResources().getDisplayMetrics().heightPixels * .15f)));
    homeHeader.addView(breathingRoom);
    clock = text("", 48, INK);
    clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
    clock.setFontFeatureSettings("tnum");
    clock.setPadding(0, 0, 0, 0);
    clock.setOnClickListener(v -> openClock());
    clock.setOnLongClickListener(v -> {
      clockSettings();
      return true;
    });
    clockBlock.addView(clock);
    date = text("", 17, INK);
    date.setPadding(dp(1), dp(1), 0, dp(8));
    TextView searchChip = text("⌕  Search apps", 17, MUTED);
    this.searchChip = searchChip;
    searchChip.setGravity(Gravity.CENTER_VERTICAL);
    searchChip.setPadding(dp(14), 0, dp(14), 0);
    searchChip.setBackground(background(blueTheme ? 0x951F324D : 0x75201820, 18));
    searchChip.setOnClickListener(v -> openSearch());
    LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-1, dp(44));
    chipParams.topMargin = dp(4);
    chipParams.bottomMargin = dp(16);
    date.setOnClickListener(v -> openCalendar());
    date.setOnLongClickListener(v -> {
      settings();
      return true;
    });
    clockBlock.addView(date);
    homeHeader.addView(clockBlock);
    homeHeader.addView(searchChip, chipParams);
    musicPlayer = new MusicPlayerView(this, blueTheme);
    LinearLayout.LayoutParams musicParams = new LinearLayout.LayoutParams(-1, -2);
    musicParams.leftMargin = -dp(2);
    musicParams.bottomMargin = 0;
    homeHeader.addView(musicPlayer, musicParams);
    homeWidgets = new HomeWidgets(this, prefs);
    applyHomeLayout();
    homeHeader.setOnLongClickListener(v -> {
      settings();
      return true;
    });
    list.addHeaderView(homeHeader, null, false);
    adapter = new AppsAdapter();
    list.setAdapter(adapter);
    root.addView(list, new FrameLayout.LayoutParams(-1, -1));
    list.setOnItemClickListener((parent, view, pos, id) -> {
      int index = pos - list.getHeaderViewsCount();
      if (index < 0 || index >= rows.size()) return;
      Row row = rows.get(index);
      if (row.app != null) launch(row.app);
      else if (row.folder != null) folderPopup(row.folder);
      else if ("favorites".equals(row.action)) chooseFavorites();
      else if ("settings".equals(row.action)) settings();
      else if ("search".equals(row.action)) openSearch();
      else if ("web".equals(row.action)) {
        try {
          startActivity(
              new Intent(
                  Intent.ACTION_VIEW,
                  Uri.parse(
                      "https://www.google.com/search?q="
                          + Uri.encode(search.getText().toString()))));
        } catch (ActivityNotFoundException ignored) {
        }
      }
    });
    list.setOnItemLongClickListener((parent, view, pos, id) -> {
      int index = pos - list.getHeaderViewsCount();
      if (index < 0 || index >= rows.size()) {
        settings();
        return true;
      }
      Row row = rows.get(index);
      if (row.app != null) appPopup(row.app);
      else if (row.folder != null) folderMenu(row.folder);
      else settings();
      return true;
    });
    favoritesDeparture = new ImageView(this);
    favoritesDeparture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    favoritesDeparture.setVisibility(View.GONE);
    root.addView(favoritesDeparture, new FrameLayout.LayoutParams(-1, -1));
    gestureLayer = new FrameLayout(this);
    gestureLayer.setBackgroundColor(Color.TRANSPARENT);
    gestureLayer.setVisibility(View.GONE);
    gestureScroll = new ScrollView(this);
    gestureScroll.setVerticalScrollBarEnabled(false);
    gestureLayer.addView(gestureScroll);
    root.addView(gestureLayer, new FrameLayout.LayoutParams(-1, -1));
    rail = new Alphabet();
    FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -1, Gravity.RIGHT);
    root.addView(rail, rp);
    search = new EditText(this);
    search.setTextColor(INK);
    search.setHintTextColor(MUTED);
    search.setTextSize(20);
    search.setSingleLine(true);
    search.setHint("Search apps");
    search.setBackground(background(blueTheme ? 0xE0122035 : 0xD51A141C, 20));
    search.setPadding(dp(18), 0, dp(18), 0);
    search.setVisibility(View.GONE);
    search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    search.setInputType(
        android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, dp(52));
    sp.leftMargin = dp(40);
    sp.rightMargin = dp(40);
    root.addView(search, sp);
    duoStatus = new DuoStatusView(this, this::settings, this::openNativeQuickSettings);
    FrameLayout.LayoutParams initialStatusParams = new FrameLayout.LayoutParams(dp(80), dp(120), Gravity.TOP | Gravity.RIGHT);
    root.addView(duoStatus, initialStatusParams);
    navigationHandle = new View(this) {
      private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
      @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        WindowInsets bars = getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 30 && bars != null
            && bars.isVisible(WindowInsets.Type.navigationBars())) return;
        float density = getResources().getDisplayMetrics().density;
        float width = 128 * density, height = 4.5f * density;
        float cx = getWidth() / 2f, cy = getHeight() - 9.5f * density;
        paint.setColor(Color.WHITE);
        canvas.drawRoundRect(cx - width / 2, cy - height / 2, cx + width / 2,
            cy + height / 2, height / 2, height / 2, paint);
      }
    };
    navigationHandle.setContentDescription("Navigation handle. Swipe up for Home, swipe up and hold for Recents, or swipe in from a side for Back.");
    navigationHandle.setVisibility(View.GONE);
    root.addView(navigationHandle,
        new FrameLayout.LayoutParams(-1, dp(36), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int c, int f) {}

          public void onTextChanged(CharSequence s, int a, int b, int c) {
            if (searching) rebuild();
          }

          public void afterTextChanged(Editable e) {}
        });
    search.setOnEditorActionListener((v, action, event) -> {
      if (action == EditorInfo.IME_ACTION_SEARCH) {
        for (Row row : rows)
          if (row.app != null) {
            launch(row.app);
            break;
          }
        return true;
      }
      return false;
    });
    root.setOnApplyWindowInsetsListener((v, insets) -> {
      navigationHandle.invalidate();
      int ime = 0;
      if (Build.VERSION.SDK_INT >= 30) {
        Insets bars =
            insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        topInset = bars.top;
        bottomInset = bars.bottom;
        ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
      } else {
        topInset = insets.getSystemWindowInsetTop();
        bottomInset = insets.getSystemWindowInsetBottom();
      }
      gestureLeft = gestureRight = gestureBottom = 0;
      if (Build.VERSION.SDK_INT >= 29) {
        Insets gestures = insets.getSystemGestureInsets();
        Insets mandatory = insets.getMandatorySystemGestureInsets();
        gestureLeft = Math.max(gestures.left, mandatory.left);
        gestureRight = Math.max(gestures.right, mandatory.right);
        gestureBottom = Math.max(gestures.bottom, mandatory.bottom);
      }
      FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) search.getLayoutParams();
      p.topMargin = topInset + dp(14);
      p.rightMargin = prefs.getBoolean("duoStatus", true) ? Math.max(dp(96), dp(88) + gestureRight) : dp(40);
      search.setLayoutParams(p);
      int statusSpace = 0;
      list.setPadding(
          0, searching ? topInset + dp(84) : 0,
          0, Math.max(Math.max(bottomInset, gestureBottom), ime)
              + (customNavigationGesturesActive() ? dp(56) : dp(24)));
      applyHeaderMargins();
      if (adapter != null) adapter.notifyDataSetChanged();
      FrameLayout.LayoutParams statusParams = (FrameLayout.LayoutParams)duoStatus.getLayoutParams();
      statusParams.topMargin = Math.max(topInset, dp(8)) + dp(4);
      statusParams.rightMargin = Math.max(dp(12), gestureRight + dp(6));
      duoStatus.setLayoutParams(statusParams);
      rail.invalidate();
      return insets;
    });
    setContentView(root);
    backCallback = BackNavigation.register(this, this::home);
    setDim();
    root.requestFocus();
    root.requestApplyInsets();
    updateClock();
    applyStatusBarMode();
    IntentFilter pkg = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
    pkg.addAction(Intent.ACTION_PACKAGE_REMOVED);
    pkg.addAction(Intent.ACTION_PACKAGE_CHANGED);
    pkg.addDataScheme("package");
    register(pkg);
    IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
    time.addAction(Intent.ACTION_TIME_CHANGED);
    time.addAction(Intent.ACTION_DATE_CHANGED);
    time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
    time.addAction(Intent.ACTION_LOCALE_CHANGED);
    register(time);
    register(new IntentFilter(HomeNotifications.CHANGED));
    register(new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
    registered = true;
    getSystemService(LauncherApps.class).registerCallback(profileChanges, ui);
    loadApps();
    homeWidgets.pin(getIntent());
  }

  private void register(IntentFilter filter) {
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(changes, filter);
  }

  private void updateClock() {
    if (clock == null) return;
    Calendar c = Calendar.getInstance();
    clock.setText(DateFormat.format(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", c));
    date.setText(
        DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMEd"), c));
  }

  @Override
  protected void onResume() {
    super.onResume();
    refreshWallpaperTheme();
    updater.resume();
    QuickSettingsAccessibilityService.setGestureHome(this);
    QuickSettingsAccessibilityService.setHomeActive(true);
    ui.postDelayed(() -> {
      if (!dead && hasWindowFocus()) QuickSettingsAccessibilityService.setHomeActive(true);
    }, 500);
    resetNavigationPreview(false);
    updateClock();
    if (homeWidgets != null) homeWidgets.start();
    if (root != null) root.requestApplyInsets();
    if (duoStatus != null) { applyStatusBarMode(); if (prefs.getBoolean("duoStatus", true)) duoStatus.start(); }
    maybePromptHyperOsNavigation();
    if (musicPlayer != null) musicPlayer.start();
    if (adapter != null) adapter.notifyDataSetChanged();
  }

  @Override
  protected void onPause() {
    QuickSettingsAccessibilityService.setGestureHome(null);
    QuickSettingsAccessibilityService.setHomeActive(false);
    settleNavigationTransition();
    if (duoStatus != null) duoStatus.stop();
    if (musicPlayer != null) musicPlayer.stop();
    super.onPause();
  }

  @Override public void onConfigurationChanged(android.content.res.Configuration configuration) {
    super.onConfigurationChanged(configuration);
    if (root != null) root.requestApplyInsets();
  }

  @Override protected void onStop() {
    if (homeWidgets != null) homeWidgets.stop();
    super.onStop();
  }

  private String label(App app) {
    return prefs.getString("name:" + app.id, app.label);
  }

  private String sectionOf(App app) {
    String name = label(app), section = sectionCache.get(name);
    if (section == null) { section = AppIndex.section(name); sectionCache.put(name, section); }
    return section;
  }

  private void invalidateIcons() {
    iconGeneration++;
    icons.evictAll();
    iconWaiters.clear();
  }

  private void requestIcon(App app, ImageView target) {
    target.setTag(app.id);
    Drawable cached = icons.get(app.id);
    target.setImageDrawable(cached);
    if (cached != null || !iconPackReady || dead) return;
    List<java.lang.ref.WeakReference<ImageView>> waiters = iconWaiters.get(app.id);
    boolean queued = waiters != null;
    if (waiters == null) { waiters = new ArrayList<>(); iconWaiters.put(app.id, waiters); }
    waiters.add(new java.lang.ref.WeakReference<>(target));
    if (queued) return;
    final int token = iconGeneration, size = dp(40);
    final String packPackage = iconPackPackage;
    final IconPack pack = iconPack;
    iconWorker.execute(() -> {
      Drawable image = null;
      try {
        if (packPackage.equals("@outline")) {
          image = AiIcons.icon(this, app.pkg);
          if (image == null) image = new MinimalIcon(app.pkg, app.label);
        } else image = pack.icon(app.component.flattenToString(), packPackage);
        if (image == null && !packPackage.isEmpty()) image = AiIcons.icon(this, app.pkg);
        if (image == null) image = app.other == null ? app.info.loadIcon(getPackageManager()) : app.other.getBadgedIcon(0);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        image.setBounds(0, 0, size, size); image.draw(new Canvas(bitmap));
        image = new BitmapDrawable(getResources(), bitmap);
      } catch (RuntimeException ignored) {}
      final Drawable decoded = image;
      ui.post(() -> {
        if (dead || token != iconGeneration) return;
        List<java.lang.ref.WeakReference<ImageView>> views = iconWaiters.remove(app.id);
        if (decoded != null) icons.put(app.id, decoded);
        if (views != null) for (java.lang.ref.WeakReference<ImageView> ref : views) {
          ImageView view = ref.get();
          if (view != null && app.id.equals(view.getTag())) view.setImageDrawable(decoded);
        }
      });
    });
  }

  private App app(String id) {
    for (App a : apps) if (a.id.equals(id)) return a;
    return null;
  }

  private final LauncherApps.Callback profileChanges = new LauncherApps.Callback() {
    private void refresh(UserHandle user) {
      if (!dead && !android.os.Process.myUserHandle().equals(user)) loadApps();
    }
    public void onPackageAdded(String pkg, UserHandle user) { refresh(user); }
    public void onPackageRemoved(String pkg, UserHandle user) { refresh(user); }
    public void onPackageChanged(String pkg, UserHandle user) { refresh(user); }
    public void onPackagesAvailable(String[] pkgs, UserHandle user, boolean replacing) { refresh(user); }
    public void onPackagesUnavailable(String[] pkgs, UserHandle user, boolean replacing) { refresh(user); }
  };

  private void loadApps() {
    final int token = ++generation;
    final String packPackage = iconPackPackage;
    worker.execute(() -> {
      IconPack loadedPack = new IconPack(this, packPackage);
      Map<String, String> loadedSections = new HashMap<>();
      List<App> result = new ArrayList<>();
      Set<String> seen = new HashSet<>();
      Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
      for (ResolveInfo i : getPackageManager().queryIntentActivities(intent, 0)) {
        if (i.activityInfo == null
            || !i.activityInfo.exported
            || !i.activityInfo.enabled
            || getPackageName().equals(i.activityInfo.packageName)) continue;
        try {
          long installed =
              getPackageManager().getPackageInfo(i.activityInfo.packageName, 0).firstInstallTime;
          App a = new App(i, i.loadLabel(getPackageManager()).toString(), installed);
          if (seen.add(a.id)) {
            result.add(a);
            String name = prefs.getString("name:" + a.id, a.label);
            loadedSections.put(name, AppIndex.section(name));
          }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
      }
      LauncherApps launcher = getSystemService(LauncherApps.class);
      UserManager users = getSystemService(UserManager.class);
      Set<UserHandle> profiles = new LinkedHashSet<>(users.getUserProfiles());
      try { profiles.addAll(launcher.getProfiles()); } catch (RuntimeException ignored) {}
      for (UserHandle user : profiles) {
        if (user.equals(android.os.Process.myUserHandle())) continue;
        try {
          long serial = users.getSerialNumberForUser(user);
          if (serial < 0) continue;
          String suffix = "Profile " + serial;
          for (LauncherActivityInfo entry : launcher.getActivityList(null, user)) {
            if (!user.equals(entry.getUser()) || getPackageName().equals(entry.getComponentName().getPackageName())) continue;
            try {
              App a = new App(entry, serial, suffix);
              if (!seen.add(a.id)) continue;
              result.add(a);
              String name = prefs.getString("name:" + a.id, a.label);
              loadedSections.put(name, AppIndex.section(name));
            } catch (RuntimeException unavailable) { /* Package changed during enumeration. */ }
          }
        } catch (RuntimeException unavailable) { /* Profile locked or restricted by the OS. */ }
      }
      ui.post(() -> {
        if (dead || token != generation) return;
        iconPack = loadedPack; iconPackReady = true;
        sectionCache.clear(); sectionCache.putAll(loadedSections);
        apps.clear();
        dualApps.clear();
        for (App a : result) {
          String original = a.component.flattenToString();
          if (a.other != null && seen.contains(original)
              && UserHandle.getUserHandleForUid(999 * 100000).equals(a.user)
              && "Xiaomi".equalsIgnoreCase(Build.MANUFACTURER)) {
            dualApps.put(original, a);
          } else apps.add(a);
        }
        if (!dualApps.isEmpty()) {
          Set<String> merged = new LinkedHashSet<>();
          for (String key : favorites) merged.add(groupId(key));
          favorites.clear();
          favorites.addAll(merged);
        }
        rebuild();
      });
    });
  }

  private void mode(boolean appsMode, boolean searchMode) {
    all = appsMode;
    searching = searchMode;
    appScrim.animate().cancel();
    appScrim.animate().alpha(all || searching ? 1 : 0).setDuration(140).start();
    if (all || searching) {
      if (list.getHeaderViewsCount() > 0) list.removeHeaderView(homeHeader);
    } else if (list.getHeaderViewsCount() == 0) {
      homeHeader.setVisibility(View.VISIBLE);
      homeHeader.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
      list.addHeaderView(homeHeader, null, false);
    }
    search.setVisibility(searching ? View.VISIBLE : View.GONE);
    rail.setVisibility(searching ? View.GONE : View.VISIBLE);
    root.requestApplyInsets();
    rebuild();
    list.setSelection(0);
  }

  private void home() {
    cancelFavoritesDeparture();
    if (rail != null) rail.cancelInteraction();
    previewTransition++;
    gestureLayer.animate().cancel();
    gestureLayer.setVisibility(View.GONE);
    previewIndex = -1;
    list.animate().cancel();
    list.setAlpha(1);
    hideKeyboard();
    search.setText("");
    mode(false, false);
    list.setAdapter(adapter);
    list.setSelectionFromTop(0, 0);
  }

  private void openSearch() {
    mode(false, true);
    search.requestFocus();
    ui.postDelayed(
        () -> {
          if (!dead && searching)
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
        },
        100);
  }

  private void hideKeyboard() {
    ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(search.getWindowToken(), 0);
    search.clearFocus();
    root.requestFocus();
  }

  private void rebuild() {
    gestureGroups.evictAll();
    rows.clear();
    sections.clear();
    String query = searching ? search.getText().toString() : "";
    if (!all && !searching) {
      sections.put("★", 0);
      for (String id : favorites) {
        if (id.startsWith("folder:")) rows.add(new Row(null, null, id, null));
        else {
          App a = app(id);
          if (a != null) rows.add(Row.app(a));
        }
      }
      if (rows.isEmpty()) {
        rows.add(Row.action("Choose favorites", "favorites"));
        rows.add(Row.action("Arlecchino settings", "settings"));
      }
    } else {
      Collator collator = Collator.getInstance();
      List<App> sorted = new ArrayList<>();
      for (App a : apps)
        if (!hidden.contains(a.id) && AppIndex.matches(label(a), a.pkg, query)) sorted.add(a);
      sorted.sort((a, b) -> {
        if (searching && query.isEmpty()) {
          long av = prefs.getLong("last:" + a.id, 0), bv = prefs.getLong("last:" + b.id, 0);
          if (av != bv) return Long.compare(bv, av);
          return Long.compare(b.installed, a.installed);
        }
        int group = sectionOf(a).compareTo(sectionOf(b));
        if (group != 0) return group;
        if (prefs.getBoolean("usageOrder", true)) {
          int count =
              Integer.compare(prefs.getInt("count:" + b.id, 0), prefs.getInt("count:" + a.id, 0));
          if (count != 0) return count;
        }
        return collator.compare(label(a), label(b));
      });
      String group = "";
      int limit = searching && query.isEmpty() ? Math.min(8, sorted.size()) : sorted.size();
      for (int i = 0; i < limit; i++) {
        App a = sorted.get(i);
        String next = sectionOf(a);
        if (!searching && !next.equals(group)) {
          group = next;
          sections.put(group, rows.size());
          rows.add(Row.title(group));
        }
        rows.add(Row.app(a));
      }
      if (sorted.isEmpty()) rows.add(Row.title(apps.isEmpty() ? "Loading apps…" : "No apps found"));
      if (searching && !query.trim().isEmpty())
        rows.add(Row.action("Search web for “" + query + "”", "web"));
      if (all) {
        sections.put("⚙", rows.size());
        rows.add(Row.title("Settings"));
        rows.add(Row.action("Arlecchino settings", "settings"));
      }
    }
    adapter.notifyDataSetChanged();
    rail.invalidate();
  }

  private void appDetails(App a) {
    try {
      getSystemService(LauncherApps.class).startAppDetailsActivity(a.component, a.user, null, null);
    } catch (RuntimeException unavailable) {
      Toast.makeText(this, "App info unavailable", Toast.LENGTH_SHORT).show();
    }
  }

  private String groupId(String key) {
    for (App copy : dualApps.values())
      if (copy.id.equals(key)) return copy.component.flattenToString();
    return key;
  }

  private void launch(App a) {
    App copy = dualApps.get(a.id);
    if (copy == null) {
      openApp(a, false);
      return;
    }
    hideKeyboard();
    sheet(label(a), Arrays.asList("Original", "Dual app"),
        index -> openApp(index == 0 ? a : copy, true));
  }

  private void openApp(App a, boolean selected) {
    try {
      Intent i =
          new Intent(Intent.ACTION_MAIN)
              .addCategory(Intent.CATEGORY_LAUNCHER)
              .setComponent(a.component)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
      hideKeyboard();
      if (selected) {
        int profile = a.other == null ? 0 : 999;
        i.putExtra("android.intent.extra.xspace_userid_selected", profile);
        i.putExtra("android.intent.extra.xspace_cached_uid", profile);
        startActivity(i);
      } else if (a.other == null) startActivity(i);
      else getSystemService(LauncherApps.class).startMainActivity(a.component, a.user, null, null);
      prefs
          .edit()
          .putLong("last:" + a.id, System.currentTimeMillis())
          .putInt("count:" + a.id, prefs.getInt("count:" + a.id, 0) + 1)
          .apply();
    } catch (RuntimeException e) {
      Toast.makeText(this, "App unavailable", Toast.LENGTH_SHORT).show();
      loadApps();
    }
  }

  private void saveFavorites() {
    StringBuilder s = new StringBuilder();
    for (String id : favorites) {
      if (s.length() > 0) s.append('\n');
      s.append(id);
    }
    prefs.edit().putString("favorites", s.toString()).apply();
    rebuild();
  }

  private void chooseFavorites() {
    List<App> choices = new ArrayList<>(apps);
    Collator c = Collator.getInstance();
    choices.sort((a, b) -> AppIndex.compare(label(a), label(b), c));
    CharSequence[] names = new CharSequence[choices.size()];
    boolean[] checked = new boolean[choices.size()];
    Set<String> selection = new LinkedHashSet<>(favorites);
    for (int i = 0; i < choices.size(); i++) {
      names[i] = label(choices.get(i));
      checked[i] = selection.contains(choices.get(i).id);
    }
    new AlertDialog.Builder(this)
        .setTitle("Edit favorites")
        .setMultiChoiceItems(
            names,
            checked,
            (d, index, on) -> {
              if (on) selection.add(choices.get(index).id);
              else selection.remove(choices.get(index).id);
            })
        .setPositiveButton(
            "Done",
            (d, w) -> {
              favorites.clear();
              favorites.addAll(selection);
              saveFavorites();
              home();
            })
        .setNeutralButton("Create folder", (d, w) -> createFolder())
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void sheet(String title, List<String> labels, java.util.function.IntConsumer action) {
    final Dialog dialog = new Dialog(this) {
      float gestureX, gestureY;
      boolean trackingGesture;
      @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int kind = event.getActionMasked();
        float x = event.getRawX(), y = event.getRawY();
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        if (kind == MotionEvent.ACTION_DOWN) {
          gestureX = x; gestureY = y;
          trackingGesture = customNavigationGesturesActive()
              && (x < dp(26) || x > metrics.widthPixels - dp(26)
                  || y > metrics.heightPixels - dp(36));
        } else if (trackingGesture && kind == MotionEvent.ACTION_UP) {
          trackingGesture = false;
          float dx = x - gestureX, dy = y - gestureY;
          boolean side = (gestureX < dp(26) || gestureX > metrics.widthPixels - dp(26))
              && Math.abs(dx) > dp(48) && Math.abs(dx) > Math.abs(dy);
          boolean bottom = gestureY > metrics.heightPixels - dp(36) && dy < -dp(52);
          if (side || bottom) { dismiss(); return true; }
        } else if (kind == MotionEvent.ACTION_CANCEL) trackingGesture = false;
        return super.dispatchTouchEvent(event);
      }
    };
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(LinearLayout.VERTICAL);
    body.setPadding(dp(24), dp(18), dp(24), dp(20));
    body.setBackground(background(blueTheme ? 0xF5111D31 : 0xF51D1720, 24));
    View handle = new View(this);
    handle.setBackground(background(blueTheme ? 0xFF7994AF : 0xFF786570, 3));
    LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(32), dp(4));
    hp.gravity = Gravity.CENTER_HORIZONTAL;
    hp.bottomMargin = dp(18);
    body.addView(handle, hp);
    TextView heading = text(title, 24, INK);
    heading.setPadding(0, 0, 0, dp(14));
    body.addView(heading);
    TextView close = text("Close", 16, INK);
    close.setGravity(Gravity.CENTER);
    close.setMinHeight(dp(44));
    close.setOnClickListener(v -> dialog.dismiss());
    body.addView(close);
    ScrollView scroll = new ScrollView(this);
    LinearLayout items = new LinearLayout(this);
    items.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(items);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
    for (int i = 0; i < labels.size(); i++) {
      final int index = i;
      TextView item = text(labels.get(i), 17, INK);
      item.setGravity(Gravity.CENTER_VERTICAL);
      item.setMinHeight(dp(48));
      item.setPadding(dp(4), dp(8), dp(4), dp(8));
      item.setOnClickListener(v -> {
        dialog.dismiss();
        action.accept(index);
      });
      items.addView(item);
    }
    dialog.setContentView(body);
    Window window = dialog.getWindow();
    if (window != null) {
      window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      window.setGravity(Gravity.BOTTOM);
      window.setLayout(-1, -2);
      window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
      WindowManager.LayoutParams p = window.getAttributes();
      p.dimAmount = .35f;
      window.setAttributes(p);
    }
    dialog.show();
    if (window != null) window.setLayout(-1, -2);
  }

  private void appMenu(App a) {
    boolean pinned = favorites.contains(a.id);
    List<String> actions =
        new ArrayList<>(
            Arrays.asList(
                pinned ? "Remove from favorites" : "Add to favorites",
                "Edit favorites",
                "Rename",
                "Hide app",
                "App info",
                "Uninstall"));
    if (a.other != null) actions.remove("Uninstall");
    if (pinned) {
      actions.add("Reorder favorites");
      actions.add("Move up");
      actions.add("Move down");
    }
    sheet(
        label(a),
        actions,
        n -> {
          String action = actions.get(n);
          switch (action) {
            case "Add to favorites":
              favorites.add(a.id);
              saveFavorites();
              break;
            case "Remove from favorites":
              favorites.remove(a.id);
              saveFavorites();
              break;
            case "Edit favorites":
              chooseFavorites();
              break;
            case "Rename":
              renameApp(a);
              break;
            case "Hide app":
              hidden.add(a.id);
              favorites.remove(a.id);
              prefs.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
              saveFavorites();
              break;
            case "App info":
              appDetails(a);
              break;
            case "Uninstall":
              startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg)));
              break;
            case "Move up":
              reorder(a.id, -1);
              break;
            case "Reorder favorites":
              reorderFavoritesDialog();
              break;
            case "Move down":
              reorder(a.id, 1);
              break;
          }
        });
  }

  private void reorder(String id, int delta) {
    List<String> order = new ArrayList<>(favorites);
    int p = order.indexOf(id), to = p + delta;
    if (p >= 0 && to >= 0 && to < order.size()) {
      Collections.swap(order, p, to);
      favorites.clear();
      favorites.addAll(order);
      saveFavorites();
    }
  }

  private void moveFavoriteTo(String id, int target) {
    List<String> order = new ArrayList<>(favorites);
    int from = order.indexOf(id);
    if (from < 0 || target < 0 || target >= order.size() || from == target) return;
    order.add(target, order.remove(from));
    favorites.clear();
    favorites.addAll(order);
    saveFavorites();
  }

  private String favoriteName(String id) {
    if (id.startsWith("folder:")) return folderName(id);
    App item = app(id);
    return item == null ? id : label(item);
  }

  private void reorderFavoritesDialog() {
    if (favorites.isEmpty()) {
      Toast.makeText(this, "Add favorites first", Toast.LENGTH_SHORT).show();
      return;
    }
    LinearLayout items = new LinearLayout(this);
    items.setOrientation(LinearLayout.VERTICAL);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(false);
    scroll.addView(items);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    TextView close = new TextView(this);
    close.setText("Done");
    close.setTextSize(16);
    close.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
    close.setPadding(dp(16), 0, dp(24), 0);
    close.setContentDescription("Done reordering favorites");
    content.addView(close, new LinearLayout.LayoutParams(-1, dp(48)));
    int availableDp = getResources().getConfiguration().screenHeightDp;
    int listHeight = Math.max(160, Math.min(420, availableDp - 300));
    content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(listHeight)));
    Runnable[] refresh = new Runnable[1];
    refresh[0] = () -> {
      items.removeAllViews();
      List<String> order = new ArrayList<>(favorites);
      for (int index = 0; index < order.size(); index++) {
        final String id = order.get(index);
        final int position = index;
        String name = favoriteName(id);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(2), dp(8), dp(2));
        TextView nameView = new TextView(this);
        nameView.setText(name);
        nameView.setTextSize(16);
        nameView.setSingleLine(true);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(nameView, new LinearLayout.LayoutParams(0, dp(52), 1));
        nameView.setGravity(Gravity.CENTER_VERTICAL);
        TextView up = new TextView(this);
        up.setText("↑"); up.setTextSize(24); up.setGravity(Gravity.CENTER);
        up.setContentDescription("Move " + name + " up");
        up.setEnabled(position > 0); up.setAlpha(position > 0 ? 1f : .3f);
        up.setOnClickListener(v -> { moveFavoriteTo(id, position - 1); refresh[0].run(); });
        row.addView(up, new LinearLayout.LayoutParams(dp(44), dp(52)));
        TextView down = new TextView(this);
        down.setText("↓"); down.setTextSize(24); down.setGravity(Gravity.CENTER);
        down.setContentDescription("Move " + name + " down");
        down.setEnabled(position < order.size() - 1); down.setAlpha(position < order.size() - 1 ? 1f : .3f);
        down.setOnClickListener(v -> { moveFavoriteTo(id, position + 1); refresh[0].run(); });
        row.addView(down, new LinearLayout.LayoutParams(dp(44), dp(52)));
        TextView handle = new TextView(this);
        handle.setText("≡"); handle.setTextSize(26); handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("Drag to move " + name);
        handle.setOnTouchListener((v, event) -> {
          if (event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
          v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
          return v.startDragAndDrop(null, new View.DragShadowBuilder(row), id, 0);
        });
        row.addView(handle, new LinearLayout.LayoutParams(dp(44), dp(52)));
        row.setOnDragListener((v, event) -> {
          switch (event.getAction()) {
            case android.view.DragEvent.ACTION_DRAG_STARTED:
              return event.getLocalState() instanceof String;
            case android.view.DragEvent.ACTION_DRAG_ENTERED:
              row.setAlpha(.55f); return true;
            case android.view.DragEvent.ACTION_DRAG_EXITED:
            case android.view.DragEvent.ACTION_DRAG_ENDED:
              row.setAlpha(1f); return true;
            case android.view.DragEvent.ACTION_DROP:
              row.setAlpha(1f);
              moveFavoriteTo((String)event.getLocalState(), position);
              items.post(refresh[0]);
              return true;
            default: return true;
          }
        });
        items.addView(row);
      }
    };
    refresh[0].run();
    AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Reorder favorites")
        .setMessage("Drag the handle or use the arrows to move an item.")
        .setView(content).setPositiveButton("Done", null).create();
    close.setOnClickListener(v -> dialog.dismiss());
    dialog.show();
  }

  private void renameApp(App a) {
    EditText name = new EditText(this);
    name.setSingleLine();
    name.setText(label(a));
    new AlertDialog.Builder(this)
        .setTitle("App name")
        .setView(name)
        .setPositiveButton(
            "Save",
            (d, w) -> {
              String value = name.getText().toString().trim();
              if (!value.isEmpty()) prefs.edit().putString("name:" + a.id, value).apply();
              rebuild();
            })
        .setNeutralButton(
            "Reset",
            (d, w) -> {
              prefs.edit().remove("name:" + a.id).apply();
              rebuild();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void appPopup(App a) {
    List<String> labels = new ArrayList<>();
    List<Runnable> actions = new ArrayList<>();
    HomeNotifications.Preview notification = HomeNotifications.latest(a.pkg, a.user);
    if (notification != null) {
      labels.add(notification.text);
      actions.add(() -> { expandedNotifications.put(a.id, notification.key); adapter.notifyDataSetChanged(); });
      if (notification.replyAction != null) {
        labels.add("Reply");
        actions.add(() -> reply(notification));
      }
      labels.add("Dismiss notification");
      actions.add(() -> HomeNotifications.dismiss(notification.key));
    }
    LauncherApps launcher = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
    try {
      if (launcher.hasShortcutHostPermission()) {
        LauncherApps.ShortcutQuery query =
            new LauncherApps.ShortcutQuery()
                .setPackage(a.pkg)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                        | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
        List<ShortcutInfo> shortcuts =
            launcher.getShortcuts(query, a.user);
        if (shortcuts != null)
          for (ShortcutInfo shortcut : shortcuts) {
            if (!shortcut.isEnabled()) continue;
            labels.add(
                shortcut.getShortLabel() == null
                    ? "Shortcut"
                    : shortcut.getShortLabel().toString());
            actions.add(() -> {
              try {
                launcher.startShortcut(
                    a.pkg, shortcut.getId(), null, null, shortcut.getUserHandle());
              } catch (RuntimeException e) {
                launch(a);
              }
            });
          }
      }
    } catch (RuntimeException ignored) {
    }
    labels.add("Open " + label(a));
    actions.add(() -> launch(a));
    labels.add("Manage app");
    actions.add(() -> appMenu(a));
    labels.add("App info");
    actions.add(() ->
        appDetails(a));
    sheet(label(a), labels, n -> actions.get(n).run());
  }

  private void openNotification(HomeNotifications.Preview n) {
    try {
      n.action.send();
    } catch (PendingIntent.CanceledException | SecurityException e) {
      Toast.makeText(this, "This notification is no longer available", Toast.LENGTH_SHORT).show();
    }
  }

  void addSharedNotification(LinearLayout words, String appName, String source,
      HomeNotifications.Preview n) {
    LinearLayout header = new LinearLayout(this);
    TextView message = text(source + " · " + n.text, 14, MUTED);
    message.setMaxLines(3);
    message.setMinHeight(dp(48));
    message.setGravity(Gravity.CENTER_VERTICAL);
    message.setPadding(0, dp(4), 0, dp(4));
    header.addView(message, new LinearLayout.LayoutParams(0, -2, 1));
    words.addView(header);
    LinearLayout details = new LinearLayout(this);
    details.setOrientation(LinearLayout.VERTICAL);
    TextView full = text("", 14, MUTED);
    LinearLayout buttons = new LinearLayout(this);
    buttons.setOrientation(LinearLayout.VERTICAL);
    details.addView(full);
    details.addView(buttons);
    words.addView(details);
    String key = "shared:" + n.key;
    Runnable expand = () -> {
      expandedNotifications.put(key, n.key);
      bindNotification(full, buttons, key, appName, n, "");
    };
    message.setOnClickListener(v -> {
      if (n.action != null) openNotification(n);
      else expand.run();
    });
    notificationAction(header, "More", expand);
    header.getChildAt(1).setLayoutParams(new LinearLayout.LayoutParams(dp(48), -2));
    full.setVisibility(View.GONE);
    if (expandedNotifications.containsKey(key)) expand.run();
  }

  void bindNotification(TextView preview, LinearLayout actions, String appId,
      String appName, HomeNotifications.Preview n, String fallback) {
    actions.removeAllViews();
    boolean expanded = n != null && n.key.equals(expandedNotifications.get(appId));
    if (!expanded) expandedNotifications.remove(appId);
    preview.setVisibility(n != null || !fallback.isEmpty() ? View.VISIBLE : View.GONE);
    if (appId.startsWith("shared:") && !expanded) preview.setVisibility(View.GONE);
    preview.setMaxLines(expanded ? Integer.MAX_VALUE : 3);
    preview.setText(n == null ? fallback : expanded ? n.fullText : n.text);
    preview.setContentDescription(n == null ? fallback : (expanded ? "Notification from " : "Expand notification from ") + appName + ". " + preview.getText());
    preview.setOnClickListener(n == null ? null : v -> {
      if (expanded) expandedNotifications.remove(appId);
      else expandedNotifications.put(appId, n.key);
      bindNotification(preview, actions, appId, appName, n, fallback);
    });
    preview.setClickable(n != null);
    actions.setVisibility(expanded ? View.VISIBLE : View.GONE);
    if (preview.getParent() instanceof LinearLayout) {
      android.view.ViewParent row = ((LinearLayout) preview.getParent()).getParent();
      if (row instanceof LinearLayout) ((LinearLayout) row).setGravity(expanded ? Gravity.TOP : Gravity.CENTER_VERTICAL);
    }
    if (!expanded) return;
    LinearLayout primary = new LinearLayout(this);
    actions.addView(primary);
    if (n.action != null) notificationAction(primary, "Open " + appName, () -> openNotification(n));
    if (n.replyAction != null) notificationAction(primary, "Reply", () -> reply(n));
    if (primary.getChildCount() == 0) primary.setVisibility(View.GONE);
    LinearLayout secondary = new LinearLayout(this);
    actions.addView(secondary);
    notificationAction(secondary, "Dismiss", () -> {
      expandedNotifications.remove(appId);
      HomeNotifications.dismiss(n.key);
    });
    notificationAction(secondary, "Collapse", () -> {
      expandedNotifications.remove(appId);
      bindNotification(preview, actions, appId, appName, n, fallback);
    });
  }

  private void notificationAction(LinearLayout row, String label, Runnable action) {
    TextView button = text(label, 13, ACCENT);
    button.setGravity(Gravity.CENTER_VERTICAL);
    button.setMinHeight(dp(48));
    button.setPadding(0, 0, dp(8), 0);
    button.setBackgroundResource(android.R.drawable.list_selector_background);
    button.setOnClickListener(v -> action.run());
    row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
  }

  private void reply(HomeNotifications.Preview n) {
    EditText field = new EditText(this);
    field.setHint("Reply");
    new AlertDialog.Builder(this)
        .setTitle("Reply")
        .setView(field)
        .setPositiveButton(
            "Send",
            (d, w) -> {
              String value = field.getText().toString().trim();
              if (value.isEmpty()) return;
              try {
                Intent result = new Intent();
                Bundle data = new Bundle();
                for (RemoteInput input : n.replyAction.getRemoteInputs())
                  data.putCharSequence(input.getResultKey(), value);
                RemoteInput.addResultsToIntent(n.replyAction.getRemoteInputs(), result, data);
                n.replyAction.actionIntent.send(this, 0, result);
              } catch (PendingIntent.CanceledException e) {
                Toast.makeText(this, "Reply is no longer available", Toast.LENGTH_SHORT).show();
              }
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private List<String> folderApps(String id) {
    List<String> ids = new ArrayList<>();
    try {
      JSONArray values = new JSONArray(prefs.getString(id + ":apps", "[]"));
      for (int i = 0; i < values.length(); i++) {
        String key = groupId(values.getString(i));
        if (!ids.contains(key)) ids.add(key);
      }
    } catch (JSONException ignored) {
    }
    return ids;
  }

  private String folderName(String id) {
    return prefs.getString(id + ":name", "Folder");
  }

  private void createFolder() {
    EditText input = new EditText(this);
    input.setSingleLine();
    input.setHint("Folder name");
    new AlertDialog.Builder(this)
        .setTitle("Create folder")
        .setView(input)
        .setPositiveButton(
            "Create",
            (d, w) -> {
              String name = input.getText().toString().trim();
              if (name.isEmpty()) return;
              String id = "folder:" + UUID.randomUUID();
              prefs.edit().putString(id + ":name", name).apply();
              favorites.add(id);
              saveFavorites();
              editFolder(id);
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void folderPopup(String id) {
    List<App> contents = new ArrayList<>();
    List<String> names = new ArrayList<>();
    for (String key : folderApps(id)) {
      App a = app(key);
      if (a != null) {
        contents.add(a);
        names.add(label(a));
      }
    }
    names.add("Edit folder");
    sheet(
        folderName(id),
        names,
        n -> {
          if (n < contents.size()) launch(contents.get(n));
          else editFolder(id);
        });
  }

  private void editFolder(String id) {
    List<App> choices = new ArrayList<>(apps);
    Collator col = Collator.getInstance();
    choices.sort((a, b) -> col.compare(label(a), label(b)));
    Set<String> selected = new LinkedHashSet<>(folderApps(id));
    String[] names = new String[choices.size()];
    boolean[] checked = new boolean[choices.size()];
    for (int i = 0; i < choices.size(); i++) {
      names[i] = label(choices.get(i));
      checked[i] = selected.contains(choices.get(i).id);
    }
    new AlertDialog.Builder(this)
        .setTitle(folderName(id))
        .setMultiChoiceItems(
            names,
            checked,
            (d, w, on) -> {
              if (on) selected.add(choices.get(w).id);
              else selected.remove(choices.get(w).id);
            })
        .setPositiveButton(
            "Done",
            (d, w) -> {
              prefs.edit().putString(id + ":apps", new JSONArray(selected).toString()).apply();
              rebuild();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void folderMenu(String id) {
    sheet(
        folderName(id),
        Arrays.asList("Edit folder", "Rename", "Move up", "Move down", "Remove folder", "Reorder favorites"),
        n -> {
          if (n == 0) editFolder(id);
          else if (n == 1) {
            EditText field = new EditText(this);
            field.setText(folderName(id));
            new AlertDialog.Builder(this)
                .setTitle("Folder name")
                .setView(field)
                .setPositiveButton(
                    "Save",
                    (d, w) -> {
                      String value = field.getText().toString().trim();
                      if (!value.isEmpty()) prefs.edit().putString(id + ":name", value).apply();
                      rebuild();
                    })
                .setNegativeButton("Cancel", null)
                .show();
          } else if (n == 2 || n == 3) reorder(id, n == 2 ? -1 : 1);
          else if (n == 4) {
            favorites.remove(id);
            saveFavorites();
          } else reorderFavoritesDialog();
        });
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 702) {
      if (result == RESULT_OK && data != null && data.getData() != null)
        VideoWallpaperService.preview(this, data.getData());
      return;
    }
    if (homeWidgets != null && homeWidgets.result(request, result)) return;
    if (request != 701 || result != RESULT_OK || data == null || data.getData() == null) return;
    try (java.io.InputStream input = getContentResolver().openInputStream(data.getData())) {
      java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
      byte[] buffer = new byte[4096];
      int count;
      while ((count = input.read(buffer)) != -1) {
        if (bytes.size() + count > 65536) throw new IllegalArgumentException("File too large");
        bytes.write(buffer, 0, count);
      }
      JSONArray entries = new JSONArray(new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.UTF_8));
      if (entries.length() > 512) throw new IllegalArgumentException("Too many entries");
      LinkedHashSet<String> imported = new LinkedHashSet<>();
      StringBuilder names = new StringBuilder();
      int skipped = 0;
      for (int i = 0; i < entries.length(); i++) {
        String entry = entries.getString(i);
        ComponentName component = ComponentName.unflattenFromString(entry);
        App match = app(component == null ? entry : component.flattenToString());
        if (match == null) for (App candidate : apps)
          if (candidate.pkg.equals(entry)) { match = candidate; break; }
        if (match == null) { skipped++; continue; }
        if (imported.add(match.id)) names.append(imported.size()).append(". ").append(label(match)).append('\n');
      }
      if (imported.isEmpty()) throw new IllegalArgumentException("No installed apps matched");
      final int missing = skipped;
      new AlertDialog.Builder(this)
          .setTitle("Import " + imported.size() + " favorites?")
          .setMessage("Replace your favorites with this order:\n\n" + names
              + (missing == 0 ? "" : "\nUnavailable entries skipped: " + missing))
          .setNegativeButton("Cancel", null)
          .setPositiveButton("Import", (dialog, which) -> {
            favorites.clear();
            favorites.addAll(imported);
            hidden.removeAll(imported);
            prefs.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
            saveFavorites();
            home();
          }).show();
    } catch (Exception e) {
      new AlertDialog.Builder(this).setTitle("Couldn't import favorites")
          .setMessage("Choose a JSON array of installed package names or launcher components. "
              + "Your favorites have not changed.")
          .setPositiveButton("OK", null).show();
    }
  }

  private final LauncherUpdate updater = new LauncherUpdate(this);

  private boolean blueWallpaperActive() {
    try {
      WallpaperInfo info = WallpaperManager.getInstance(this).getWallpaperInfo();
      return info != null && info.getComponent().equals(new ComponentName(this, BlueCurtainService.class));
    } catch (RuntimeException unavailable) {
      return blueTheme;
    }
  }

  private void refreshWallpaperTheme() {
    if (!dead && !refreshingTheme && blueTheme != blueWallpaperActive()) {
      refreshingTheme = true;
      recreate();
    }
  }

  private void curtainMenu() {
    List<String> choices = new ArrayList<>(Arrays.asList("Arlecchino", "Blue-eyed Girl", "Import curtain video"));
    String saved = getSharedPreferences("curtain", MODE_PRIVATE).getString("uri", null);
    if (saved != null) choices.add("Imported video · adjust and apply");
    sheet("Curtain wallpaper", choices, index -> {
      try {
        if (index == 0) MainActivity.applyWallpaper(this);
        else if (index == 1) MainActivity.applyWallpaper(this, BlueCurtainService.class);
        else if (index == 2) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("video/*"), 702);
        else VideoWallpaperService.preview(this, Uri.parse(saved));
      } catch (ActivityNotFoundException e) {
        Toast.makeText(this, "No app available to open this item", Toast.LENGTH_SHORT).show();
      }
    });
  }

  private void settings() {
    List<String> labels =
        Arrays.asList(
            "Edit favorites",
            "Create pop-up folder",
            "Look & theme",
            "Hidden apps",
            "Usage-based app ordering: " + (prefs.getBoolean("usageOrder", true) ? "on" : "off"),
            "Notification previews & replies",
            "Curtain wallpaper",
            "Default home app",
            "System settings",
            "Import favorites",
            "Music player",
            "Duo status bar: " + (prefs.getBoolean("duoStatus", true) ? "on" : "off"),
            "Home widgets",
            "Clock & home layout",
            "Arlecchino full-screen gestures: " + (prefs.getBoolean("fullScreenControls", true) ? "on" : "off"),
            "Dual SIM signal access",
            "Reorder favorites",
            "Check for updates");
    sheet(
        "Arlecchino settings",
        labels,
        n -> {
          switch (n) {
            case 17:
              updater.check();
              break;
            case 16:
              reorderFavoritesDialog();
              break;
            case 15:
              if (checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{android.Manifest.permission.READ_PHONE_STATE}, 752);
              else
                Toast.makeText(this, "Dual SIM signal access enabled", Toast.LENGTH_SHORT).show();
              break;
            case 12:
              homeWidgets.menu();
              break;
            case 13:
              clockSettings();
              break;
            case 14:
              boolean gesturesEnabled = !prefs.getBoolean("fullScreenControls", true);
              prefs.edit().putBoolean("fullScreenControls", gesturesEnabled).apply();
              QuickSettingsAccessibilityService.featureChanged(this, gesturesEnabled);
              applyStatusBarMode();
              if (gesturesEnabled && !QuickSettingsAccessibilityService.isConnected())
                requestSystemActionAccess("Enable Arlecchino system actions to use its own Home, Recents and Back gestures.");
              else if (gesturesEnabled && !QuickSettingsAccessibilityService.hasSecureSettingsPermission(this))
                requestNavigationSettingsGrant();
              break;
            case 0:
              chooseFavorites();
              break;
            case 1:
              createFolder();
              break;
            case 2:
              appearance();
              break;
            case 3:
              hiddenApps();
              break;
            case 4:
              prefs.edit().putBoolean("usageOrder", !prefs.getBoolean("usageOrder", true)).apply();
              rebuild();
              break;
            case 5:
              new AlertDialog.Builder(this)
                  .setTitle("Notification access")
                  .setMessage(
                      "Optional: show message previews and reply from Home. Text stays in memory on"
                          + " this phone. Enable notification access only if you want these"
                          + " features.")
                  .setPositiveButton(
                      "Android settings",
                      (d, w) ->
                          startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                  .setNegativeButton("Cancel", null)
                  .show();
              break;
            case 6:
              curtainMenu();
              break;
            case 7:
              chooseHome();
              break;
            case 8:
              startActivity(new Intent(Settings.ACTION_SETTINGS));
              break;
            case 11:
              boolean statusEnabled = !prefs.getBoolean("duoStatus", true);
              prefs.edit().putBoolean("duoStatus", statusEnabled).apply();
              if (statusEnabled) duoStatus.start(); else duoStatus.stop();
              applyStatusBarMode(); root.requestApplyInsets();
              break;
            case 10:
              new AlertDialog.Builder(this).setTitle("Music player")
                  .setSingleChoiceItems(new String[]{"Show when media is active", "Hide player"}, prefs.getBoolean("mediaPlayer", true) ? 0 : 1, (d, w) -> {
                    prefs.edit().putBoolean("mediaPlayer", w == 0).apply();
                    musicPlayer.refresh();
                  }).setPositiveButton("Media access", (d, w) -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                  .setNegativeButton("Done", null).show();
              break;
            case 9:
              startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                  .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"), 701);
              break;
          }
        });
  }

  private void openNativeQuickSettings() {
    if (QuickSettingsAccessibilityService.openQuickSettings()) return;
    new AlertDialog.Builder(this)
        .setTitle("Enable Quick Settings access")
        .setMessage("Android requires an Accessibility Service to open its system Quick Settings panel. Arlecchino's service only invokes requested Android system actions; it does not read screen content or perform gestures.")
        .setPositiveButton("Open Accessibility settings", (d,w) -> {
          try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
          catch (RuntimeException e) { Toast.makeText(this, "Accessibility settings could not be opened", Toast.LENGTH_LONG).show(); }
        })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private boolean customNavigationGesturesActive() {
    return prefs != null && prefs.getBoolean("fullScreenControls", true)
        && QuickSettingsAccessibilityService.isConnected();
  }

  private void maybePromptHyperOsNavigation() {
    if (prefs == null || !prefs.getBoolean("fullScreenControls", true)) return;
    if (!QuickSettingsAccessibilityService.isConnected()) {
      if (!prefs.getBoolean("navigationServicePrompted", false)) {
        prefs.edit().putBoolean("navigationServicePrompted", true).apply();
        requestSystemActionAccess("Enable Arlecchino system actions to use its own Home, Recents and Back gestures.");
      }
    } else if (!QuickSettingsAccessibilityService.hasSecureSettingsPermission(this)
        && !prefs.getBoolean("navigationGrantPrompted", false)) {
      prefs.edit().putBoolean("navigationGrantPrompted", true).apply();
      requestNavigationSettingsGrant();
    } else if (QuickSettingsAccessibilityService.hasSecureSettingsPermission(this)
        && !QuickSettingsAccessibilityService.hasNavigationDiagnostics(this)
        && !prefs.getBoolean("navigationDiagnosticsPrompted", false)) {
      prefs.edit().putBoolean("navigationDiagnosticsPrompted", true).apply();
      new AlertDialog.Builder(this)
          .setTitle("Follow the system gesture bar")
          .setMessage("To show the launcher gesture strip only when the system navigation bar is visible, grant diagnostic access from your computer:\n\nadb shell pm grant com.tobyyu.arlecchinowallpaper android.permission.DUMP\n\nThe launcher reads window visibility locally. Without this permission, its bottom strip stays hidden outside Home.")
          .setPositiveButton("OK", null).show();
    }
  }

  private void requestNavigationSettingsGrant() {
    new AlertDialog.Builder(this)
        .setTitle("Hide system navigation buttons")
        .setMessage("To hide HyperOS's three-button bar in every app, Arlecchino needs the ADB-grantable WRITE_SECURE_SETTINGS permission. It is not root. Run this once from your computer:\n\nadb shell pm grant com.tobyyu.arlecchinowallpaper android.permission.WRITE_SECURE_SETTINGS\n\nArlecchino restores your previous navigation mode when you turn its gestures off or disable its Accessibility Service.")
        .setPositiveButton("Open Accessibility settings", (d,w) -> {
          try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
          catch (RuntimeException ignored) {}
        })
        .setNegativeButton("Later", null)
        .show();
  }

  private void updateNavigationPreview(float x, float y) {
    if (root == null) return;
    float dx = x - navigationDownX;
    float dy = y - navigationDownY;
    boolean fromBottom = navigationDownY >= root.getHeight() - dp(36);
    float progress;
    if (!fromBottom) {
      progress = Math.max(0, Math.min(1, Math.abs(dx) / (float) dp(112)));
      root.setTranslationX(Math.signum(dx) * dp(22) * progress);
      root.setScaleX(1 - .018f * progress);
      root.setScaleY(1 - .018f * progress);
      root.setAlpha(1 - .025f * progress);
    } else if (Math.abs(dx) > Math.abs(dy)) {
      progress = Math.max(0, Math.min(1, Math.abs(dx) / (float) dp(120)));
      root.setTranslationX(Math.signum(dx) * dp(18) * progress);
      root.setScaleX(1 - .035f * progress);
      root.setScaleY(1 - .035f * progress);
      root.setAlpha(1 - .035f * progress);
    } else {
      progress = Math.max(0, Math.min(1, -dy / (float) dp(140)));
      root.setTranslationY(-dp(18) * progress);
      root.setScaleX(1 - .045f * progress);
      root.setScaleY(1 - .09f * progress);
      root.setAlpha(1 - .045f * progress);
    }
    if (navigationHandle != null) {
      navigationHandle.setScaleX(1 + .62f * progress);
      navigationHandle.setScaleY(1 + .34f * progress);
      navigationHandle.setTranslationX(fromBottom && Math.abs(dx) > Math.abs(dy)
          ? dx * .12f : 0);
      navigationHandle.setTranslationY(fromBottom && Math.abs(dy) >= Math.abs(dx)
          ? -dp(13) * progress : 0);
      navigationHandle.setAlpha(.72f + .28f * progress);
    }
  }

  // The bottom touch strip belongs to the accessibility service; animate the
  // existing home handle without changing its touch region or opening a window.
  void followBottomGesture(float dx, float dy) {
    if (navigationHandle == null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
    float progress = Math.max(0, Math.min(1, -dy / dp(100)));
    navigationHandle.animate().cancel();
    navigationHandle.setScaleX(1 + .35f * progress);
    navigationHandle.setScaleY(1 + .12f * progress);
    navigationHandle.setTranslationX(Math.max(-dp(12), Math.min(dp(12), dx * .12f)));
    navigationHandle.setTranslationY(-dp(10) * progress);
  }

  void finishBottomGesture() {
    if (navigationHandle == null) return;
    navigationHandle.animate().cancel();
    if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
      navigationHandle.setTranslationX(0); navigationHandle.setTranslationY(0);
      navigationHandle.setScaleX(1); navigationHandle.setScaleY(1);
      return;
    }
    navigationHandle.animate().translationX(0).translationY(0).scaleX(1).scaleY(1)
        .setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
  }

  private void resetNavigationPreview(boolean animate) {
    if (root == null) return;
    root.animate().cancel();
    if (animate) {
      root.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).alpha(1)
          .setDuration(230).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
          .start();
    } else {
      root.setTranslationX(0); root.setTranslationY(0);
      root.setScaleX(1); root.setScaleY(1); root.setAlpha(1);
    }
    if (navigationHandle != null) {
      navigationHandle.animate().cancel();
      if (animate) {
        navigationHandle.animate().translationX(0).translationY(0).scaleX(1).scaleY(1)
            .alpha(1).setDuration(210)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
      } else {
        navigationHandle.setTranslationX(0); navigationHandle.setTranslationY(0);
        navigationHandle.setScaleX(1); navigationHandle.setScaleY(1); navigationHandle.setAlpha(1);
      }
    }
  }

  private boolean performNavigationAction(int action) {
    if (QuickSettingsAccessibilityService.performSystemAction(action)) return true;
    applyStatusBarMode();
    requestSystemActionAccess("Full-screen gestures need Arlecchino's optional Accessibility Service to invoke Android's Home, Recents and Back actions.");
    return false;
  }

  private void requestSystemActionAccess(String message) {
    new AlertDialog.Builder(this)
        .setTitle("Enable system gesture actions")
        .setMessage(message + " It does not read screen content or perform gestures.")
        .setPositiveButton("Open Accessibility settings", (d,w) -> {
          try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
          catch (RuntimeException e) { Toast.makeText(this, "Accessibility settings could not be opened", Toast.LENGTH_LONG).show(); }
        })
        .setNegativeButton("Cancel", null)
        .show();
  }

  void applyHomeLayout() {
    if (clockBlock == null || homeWidgets == null) return;
    homeHeader.removeView(clockBlock);
    homeHeader.removeView(homeWidgets.container);
    homeHeader.removeView(clockSpacing);
    boolean below = prefs.getBoolean("clockBelowWidgets", true);
    if (below) {
      homeHeader.addView(clockSpacing, 0);
      homeHeader.addView(homeWidgets.container, 1);
      homeHeader.addView(clockBlock, 2);
    } else {
      homeHeader.addView(clockSpacing, 0);
      homeHeader.addView(clockBlock, 1);
      homeHeader.addView(homeWidgets.container, 2);
    }
    clockBlock.setVisibility(prefs.getBoolean("homeClock", true) ? View.VISIBLE : View.GONE);
    int alignment = prefs.getInt("clockAlign", 0);
    clock.setGravity(alignment == 1 ? Gravity.CENTER : alignment == 2 ? Gravity.RIGHT : Gravity.LEFT);
    date.setGravity(clock.getGravity());
    clock.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
    date.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
    int percent = Math.max(0, Math.min(60, prefs.getInt("homeTopSpace", 0)));
    clockSpacing.setLayoutParams(new LinearLayout.LayoutParams(1,
        Math.round(getResources().getDisplayMetrics().heightPixels * percent / 100f)));
    applyHeaderMargins();
    homeHeader.requestLayout();
  }

  int appInsetLeft() { return Math.max(dp(48), gestureLeft + dp(12)); }
  int appInsetRight() { return Math.max(dp(88), gestureRight + dp(32)); }
  void applyHeaderMargins() {
    if (homeHeader == null || homeWidgets == null) return;
    for (int i=0;i<homeHeader.getChildCount();i++) {
      View child = homeHeader.getChildAt(i);
      LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) child.getLayoutParams();
      boolean widget = child == homeWidgets.container;
      int left = widget ? Math.max(dp(12), gestureLeft + dp(4)) : appInsetLeft();
      int right = widget ? (prefs.getBoolean("duoStatus", true) && prefs.getBoolean("clockBelowWidgets", true) ? appInsetRight() : Math.max(dp(24), gestureRight + dp(4))) : appInsetRight();
      if (params.leftMargin != left || params.rightMargin != right) {
        params.leftMargin=left; params.rightMargin=right; child.setLayoutParams(params);
      }
    }
  }

  private void clockSettings() {
    String[] choices = {
      prefs.getBoolean("homeClock", true) ? "Remove clock and date" : "Add clock and date back",
      "Clock alignment",
      prefs.getBoolean("clockBelowWidgets", true) ? "Move clock above widgets" : "Move clock below widgets",
      "Vertical placement",
      "Reset clock layout"
    };
    sheet("Clock & home layout", Arrays.asList(choices), n -> {
      if (n == 0) prefs.edit().putBoolean("homeClock", !prefs.getBoolean("homeClock", true)).apply();
      else if (n == 1) {
        new AlertDialog.Builder(this).setTitle("Clock alignment")
            .setSingleChoiceItems(new String[]{"Left", "Center", "Right"}, prefs.getInt("clockAlign", 0), (d,w) -> {
              prefs.edit().putInt("clockAlign", w).apply(); applyHomeLayout(); d.dismiss();
            }).setNegativeButton("Cancel",null).show();
      } else if (n == 2) prefs.edit().putBoolean("clockBelowWidgets", !prefs.getBoolean("clockBelowWidgets", true)).apply();
      else if (n == 3) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        TextView value = text("Top space: " + prefs.getInt("homeTopSpace",0) + "%",16,INK);
        SeekBar slider = new SeekBar(this); slider.setMax(60); slider.setProgress(prefs.getInt("homeTopSpace",0));
        box.addView(value); box.addView(slider);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
          public void onStartTrackingTouch(SeekBar v) {} public void onStopTrackingTouch(SeekBar v) {}
          public void onProgressChanged(SeekBar v,int p,boolean user) { value.setText("Top space: " + p + "%"); }
        });
        new AlertDialog.Builder(this).setTitle("Vertical placement").setView(box)
            .setPositiveButton("Save",(d,w)->{prefs.edit().putInt("homeTopSpace",slider.getProgress()).apply();applyHomeLayout();})
            .setNegativeButton("Cancel",null).show();
      } else if (n == 4) prefs.edit().remove("homeClock").remove("clockAlign").remove("clockBelowWidgets").remove("homeTopSpace").apply();
      applyHomeLayout();
    });
  }

  private void appearance() {
    String[] choices = {
      showIcons ? "Hide app icons" : "Show app icons",
      "App label size",
      "Dim wallpaper",
      "Restore original app names",
      "Icon pack"
    };
    sheet(
        "Arlecchino theme",
        Arrays.asList(choices),
        n -> {
          if (n == 0) {
            showIcons = !showIcons;
            prefs.edit().putBoolean("icons", showIcons).apply();
            rebuild();
          } else if (n == 1) {
            String[] sizes = {"Small", "Default", "Large"};
            new AlertDialog.Builder(this)
                .setTitle("App label size")
                .setSingleChoiceItems(
                    sizes,
                    prefs.getInt("textSize", 1),
                    (d, w) -> {
                      prefs.edit().putInt("textSize", w).apply();
                      adapter.notifyDataSetChanged();
                      d.dismiss();
                    })
                .show();
          } else if (n == 2) {
            boolean dim = !prefs.getBoolean("dim", false);
            prefs.edit().putBoolean("dim", dim).apply();
            setDim();
          } else if (n == 3) {
            SharedPreferences.Editor edit = prefs.edit();
            for (String key : prefs.getAll().keySet())
              if (key.startsWith("name:")) edit.remove(key);
            edit.apply();
            rebuild();
          } else chooseIconPack();
        });
  }

  private void chooseIconPack() {
    Map<String, String> installed = IconPack.installed(this);
    List<String> packages = new ArrayList<>();
    packages.add("@outline");
    packages.add("");
    packages.addAll(installed.keySet());
    List<String> names = new ArrayList<>();
    names.add("Arlecchino Outline (built in)");
    names.add("System icons");
    names.addAll(installed.values());
    sheet(
        "Icon pack",
        names,
        n -> {
          iconPackPackage = packages.get(n);
          prefs.edit().putString("iconPack", iconPackPackage).apply();
          iconPack = new IconPack(this, "");
          iconPackReady = false;
          invalidateIcons();
          loadApps();
        });
  }

  private void setDim() {
    root.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            prefs.getBoolean("dim", false)
                ? new int[] {blueTheme ? 0xAF071120 : 0xAF0B080D, blueTheme ? 0x80071120 : 0x800B080D, 0x50000000}
                : new int[] {blueTheme ? 0x65071120 : 0x650B080D, blueTheme ? 0x30071120 : 0x300B080D, 0x00000000}));
  }

  private void hiddenApps() {
    List<App> choices = new ArrayList<>(apps);
    Collator col = Collator.getInstance();
    choices.sort((a, b) -> col.compare(label(a), label(b)));
    String[] names = new String[choices.size()];
    boolean[] checked = new boolean[choices.size()];
    Set<String> selection = new HashSet<>(hidden);
    for (int i = 0; i < choices.size(); i++) {
      names[i] = label(choices.get(i));
      checked[i] = hidden.contains(choices.get(i).id);
    }
    new AlertDialog.Builder(this)
        .setTitle("Hidden apps")
        .setMultiChoiceItems(
            names,
            checked,
            (d, w, on) -> {
              if (on) selection.add(choices.get(w).id);
              else selection.remove(choices.get(w).id);
            })
        .setPositiveButton(
            "Save",
            (d, w) -> {
              hidden.clear();
              hidden.addAll(selection);
              prefs.edit().putStringSet("hidden", new HashSet<>(hidden)).apply();
              rebuild();
            })
        .setNegativeButton("Cancel", null)
        .show();
  }

  private void chooseHome() {
    try {
      if (Build.VERSION.SDK_INT >= 29) {
        RoleManager manager = getSystemService(RoleManager.class);
        if (manager != null
            && manager.isRoleAvailable(RoleManager.ROLE_HOME)
            && !manager.isRoleHeld(RoleManager.ROLE_HOME)) {
          startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_HOME), 10);
          return;
        }
      }
      startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
    } catch (ActivityNotFoundException e) {
      Toast.makeText(this, "Choose Arlecchino Home in Android default apps", Toast.LENGTH_LONG)
          .show();
    }
  }

  private void openClock() {
    try {
      startActivity(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS));
    } catch (ActivityNotFoundException ignored) {
    }
  }

  private void openCalendar() {
    try {
      startActivity(
          new Intent(
              Intent.ACTION_VIEW,
              Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis())));
    } catch (ActivityNotFoundException e) {
      Toast.makeText(this, date.getText(), Toast.LENGTH_SHORT).show();
    }
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    home();
    if (homeWidgets != null) homeWidgets.pin(i);
  }

  @Override
  public void onBackPressed() {
    home();
  }

  @Override
  protected void onDestroy() {
    dead = true;
    if (homeWidgets != null) homeWidgets.stop();
    if (duoStatus != null) duoStatus.stop();
    BackNavigation.unregister(this, backCallback);
    cancelFavoritesDeparture();
    if (musicPlayer != null) musicPlayer.stop();
    if (registered) getSystemService(LauncherApps.class).unregisterCallback(profileChanges);
    if (registered) unregisterReceiver(changes);
    worker.shutdownNow();
    iconWorker.shutdownNow();
    iconWaiters.clear();
    departureBitmap = null;
    ui.removeCallbacksAndMessages(null);
    invalidateIcons();
    super.onDestroy();
  }

  private void applyStatusBarMode() {
    boolean enabled = prefs.getBoolean("duoStatus", true);
    boolean gestures = customNavigationGesturesActive();
    duoStatus.setVisibility(enabled ? View.VISIBLE : View.GONE);
    navigationHandle.setVisibility(gestures ? View.VISIBLE : View.GONE);
    navigationHandle.setScaleX(1);
    navigationHandle.setTranslationY(0);
    navigationHandle.setAlpha(1);
    setNativeSystemBars(enabled, gestures);
    root.post(() -> { if (!dead && hasWindowFocus()) {
      boolean active = customNavigationGesturesActive();
      navigationHandle.setVisibility(active ? View.VISIBLE : View.GONE);
      setNativeSystemBars(prefs.getBoolean("duoStatus", true), active);
    }});
  }

  private void setNativeSystemBars(boolean statusHidden, boolean navigationHidden) {
    if (statusHidden) {
      getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
      getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
    } else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController controller = getWindow().getInsetsController();
      if (controller != null) {
        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        int hide = 0;
        if (statusHidden) hide |= WindowInsets.Type.statusBars();
        if (navigationHidden) hide |= WindowInsets.Type.navigationBars();
        if (hide != 0) controller.hide(hide);
        int show = 0;
        if (!statusHidden) show |= WindowInsets.Type.statusBars();
        if (!navigationHidden) show |= WindowInsets.Type.navigationBars();
        if (show != 0) controller.show(show);
      }
    } else {
      int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
      if (statusHidden) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN;
      if (navigationHidden) flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
      getWindow().getDecorView().setSystemUiVisibility(flags);
    }
  }

  @Override public void onWindowFocusChanged(boolean focus) {
    super.onWindowFocusChanged(focus);
    if (focus) {
      QuickSettingsAccessibilityService.setHomeActive(true);
      if (duoStatus != null) applyStatusBarMode();
    } else QuickSettingsAccessibilityService.setHomeActive(false);
  }

  private void settleNavigationTransition() {
    if (list == null || rail == null) return;
    int position = all && previewIndex > 0 ? rail.anchor(previewIndex) + list.getHeaderViewsCount() : -1;
    int offset = Math.round(previewTop) - list.getPaddingTop();
    cancelFavoritesDeparture();
    previewTransition++; previewIndex = -1;
    gestureLayer.animate().cancel();
    gestureLayer.setVisibility(View.GONE); gestureLayer.setAlpha(1); gestureLayer.setTranslationY(0);
    list.animate().cancel(); list.setAlpha(1);
    if (position >= 0) list.setSelectionFromTop(position, offset);
    rail.cancelInteraction();
    edgeGesture = false; edgePointer = -1; intercepted = false; systemGestureStream = false;
  }

  private void cancelEdgeChild(MotionEvent event) {
    if (!edgeChildActive) return;
    edgeChildActive = false;
    MotionEvent cancel = MotionEvent.obtain(event);
    cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);
    cancel.recycle();
  }

  private void handNavigationGestureToAlphabet(MotionEvent event) {
    navigationGestureStream = false;
    edgeGesture = true;
    edgePointer = event.getPointerId(0);
    rail.touch(navigationDownX, navigationDownY, MotionEvent.ACTION_DOWN);
    rail.touch(event.getX(), event.getY(), MotionEvent.ACTION_MOVE);
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent e) {
    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
      downX = e.getX();
      downY = e.getY();
      intercepted = false;
      statusTouchStream = duoStatus != null && duoStatus.getVisibility() == View.VISIBLE
          && downX >= duoStatus.getLeft() && downX < duoStatus.getRight() && downY >= duoStatus.getTop() && downY < duoStatus.getBottom();
      boolean fullScreen = customNavigationGesturesActive();
      // The accessibility strip handles the bottom only after its reveal swipe.
      boolean bottomNavigation = false;
      boolean edgeNavigation = fullScreen && downY >= dp(72)
          && downY < root.getHeight() - dp(36)
          && (downX < dp(8) || downX >= root.getWidth() - dp(8));
      navigationGestureStream = bottomNavigation || edgeNavigation;
      if (navigationGestureStream) {
        edgeChildActive = super.dispatchTouchEvent(e);
        navigationDownX = downX;
        navigationDownY = downY;
        navigationDownTime = SystemClock.uptimeMillis();
        root.animate().cancel();
        root.setTranslationX(0); root.setTranslationY(0);
        root.setScaleX(1); root.setScaleY(1); root.setAlpha(1);
        root.setPivotX(root.getWidth() / 2f); root.setPivotY(root.getHeight());
        if (navigationHandle != null) {
          navigationHandle.animate().cancel();
          navigationHandle.setTranslationX(0); navigationHandle.setTranslationY(0);
          navigationHandle.setScaleX(1); navigationHandle.setScaleY(1);
          navigationHandle.setAlpha(1);
        }
        return true;
      }
      systemGestureStream = downY < topInset || NavigationZones.systemStart(downX, downY, root.getWidth(), root.getHeight(), gestureLeft, gestureRight, Math.max(bottomInset, gestureBottom));
      boolean alphabetStart = !searching && !statusTouchStream && !systemGestureStream
          && NavigationZones.alphabetStart(downX, downY, root.getWidth(), root.getHeight(),
              gestureLeft, gestureRight, Math.max(bottomInset, gestureBottom), dp(20), dp(48));
      android.graphics.Rect widgetBounds = new android.graphics.Rect();
      widgetTouchStream = !alphabetStart && homeWidgets != null
          && homeWidgets.container.getGlobalVisibleRect(widgetBounds)
          && widgetBounds.contains((int)e.getRawX(), (int)e.getRawY());
      android.graphics.Rect searchBounds = new android.graphics.Rect();
      searchChipTouchStream = searchChip != null
          && searchChip.getGlobalVisibleRect(searchBounds)
          && searchBounds.contains((int)e.getRawX(), (int)e.getRawY());
      downRow = null;
      int rowPosition =
          list.pointToPosition((int) e.getX() - list.getLeft(), (int) e.getY() - list.getTop())
              - list.getHeaderViewsCount();
      if (rowPosition >= 0 && rowPosition < rows.size()) downRow = rows.get(rowPosition);
      edgeGesture = alphabetStart;
      if (edgeGesture) {
        edgePointer = e.getPointerId(0);
        rail.touch(e.getX(), e.getY(), e.getActionMasked());
        return true;
      }
    }
    if (navigationGestureStream) {
      if (edgeChildActive) {
        float inward = (e.getX() - navigationDownX) * (navigationDownX < root.getWidth() / 2f ? 1 : -1);
        float vertical = Math.abs(e.getY() - navigationDownY);
        boolean swipe = (inward > dp(14) && inward > vertical * 1.2f)
            || (vertical > dp(14) && vertical > Math.abs(inward) * 1.15f);
        if (!swipe || e.getPointerCount() > 1 || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
          if (e.getActionMasked() != MotionEvent.ACTION_MOVE) {
            edgeChildActive = navigationGestureStream = false;
          }
          super.dispatchTouchEvent(e);
          return true;
        }
        cancelEdgeChild(e);
      }
      if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
        boolean fromSide = navigationDownY < root.getHeight() - dp(36);
        float dx = e.getX() - navigationDownX;
        float dy = e.getY() - navigationDownY;
        if (fromSide && Math.abs(dy) > dp(14) && Math.abs(dy) > Math.abs(dx) * 1.15f) {
          handNavigationGestureToAlphabet(e);
          return true;
        }
        updateNavigationPreview(e.getX(), e.getY());
      } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
        float dx = e.getX() - navigationDownX;
        float dy = e.getY() - navigationDownY;
        long duration = SystemClock.uptimeMillis() - navigationDownTime;
        boolean fromBottom = navigationDownY >= root.getHeight() - dp(36);
        if (!fromBottom && Math.abs(dy) > dp(24) && Math.abs(dy) > Math.abs(dx) * 1.15f) {
          handNavigationGestureToAlphabet(e);
          rail.touch(e.getX(), e.getY(), MotionEvent.ACTION_UP);
          edgeGesture = false;
          edgePointer = -1;
          return true;
        }
        int action = -1;
        if (!fromBottom && Math.abs(dx) > dp(48) && Math.abs(dx) > Math.abs(dy) * 1.2f) {
          action = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK;
        } else if (fromBottom && Math.abs(dx) > dp(48) && Math.abs(dx) > Math.abs(dy)) {
          action = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS;
        } else if (fromBottom && dy < -dp(52)) {
          action = duration >= 220
              ? android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
              : android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME;
        } else if (fromBottom && Math.abs(dx) < dp(18) && Math.abs(dy) < dp(18)) {
          action = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS;
        }
        navigationGestureStream = false;
        boolean systemTransition = action >= 0 && performNavigationAction(action)
            && action == android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS;
        if (!systemTransition) resetNavigationPreview(true);
      } else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
        navigationGestureStream = false;
        resetNavigationPreview(true);
      }
      return true;
    }
    if (systemGestureStream || statusTouchStream || widgetTouchStream) {
      if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { systemGestureStream = false; statusTouchStream = false; widgetTouchStream = false; }
      return super.dispatchTouchEvent(e);
    }
    if (e.getActionMasked() == MotionEvent.ACTION_CANCEL && edgeGesture) {
      settleNavigationTransition();
      return true;
    }
    if (edgeGesture) {
      int action = e.getActionMasked(), pointer = e.findPointerIndex(edgePointer);
      boolean pointerLifted = action == MotionEvent.ACTION_POINTER_UP
          && e.getPointerId(e.getActionIndex()) == edgePointer;
      if (pointer < 0 || pointerLifted) {
        settleNavigationTransition();
        // Consume the rest of this stream; it never began in the list.
        intercepted = true;
      } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP
          || action == MotionEvent.ACTION_CANCEL) {
        rail.touch(e.getX(pointer), e.getY(pointer), action);
        if (action != MotionEvent.ACTION_MOVE) {
          edgeGesture = false;
          edgePointer = -1;
        }
      }
      return true;
    }
    if (!intercepted
        && downRow != null
        && e.getActionMasked() == MotionEvent.ACTION_MOVE
        && e.getX() - downX > dp(55)
        && Math.abs(e.getY() - downY) < dp(35)) {
      MotionEvent cancel = MotionEvent.obtain(e);
      cancel.setAction(MotionEvent.ACTION_CANCEL);
      super.dispatchTouchEvent(cancel);
      cancel.recycle();
      intercepted = true;
      if (downRow.app != null) appPopup(downRow.app);
      else if (downRow.folder != null) folderPopup(downRow.folder);
      return true;
    }
    if (!intercepted
        && !all
        && !searching
        && !searchChipTouchStream
        && (downRow == null || (downRow.app == null && downRow.folder == null))
        && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
      float dy = e.getY() - downY, dx = e.getX() - downX;
      if (dy < -dp(70) && Math.abs(dy) > Math.abs(dx) * 1.8 && downX > dp(120)) {
        MotionEvent cancel = MotionEvent.obtain(e);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        intercepted = true;
        if (dy < 0) openSearch();
        return true;
      }
    }
    if (intercepted) {
      if (e.getActionMasked() == MotionEvent.ACTION_UP
          || e.getActionMasked() == MotionEvent.ACTION_CANCEL) intercepted = false;
      return true;
    }
    if (e.getActionMasked() == MotionEvent.ACTION_UP
        || e.getActionMasked() == MotionEvent.ACTION_CANCEL) searchChipTouchStream = false;
    return super.dispatchTouchEvent(e);
  }

  private final class AppsAdapter extends BaseAdapter {
    public int getCount() {
      return rows.size();
    }

    public Object getItem(int p) {
      return rows.get(p);
    }

    public long getItemId(int p) {
      return p;
    }

    public int getViewTypeCount() {
      return 2;
    }

    public int getItemViewType(int p) {
      return rows.get(p).app != null || rows.get(p).folder != null ? 1 : 0;
    }

    public boolean isEnabled(int p) {
      return rows.get(p).app != null || rows.get(p).folder != null || rows.get(p).action != null;
    }

    public View getView(int p, View recycled, ViewGroup parent) {
      Row row = rows.get(p);
      if (row.app == null && row.folder == null) {
        TextView title =
            recycled instanceof TextView
                ? (TextView) recycled
                : text("", row.action == null ? 20 : 16, row.action == null ? INK : MUTED);
        title.setText(row.title);
        if (blueTheme) title.setTextColor(row.action == null ? ACCENT : MUTED);
        title.setTextSize(row.action == null ? 20 : 16);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(appInsetLeft(), dp(row.action == null ? 16 : 10), appInsetRight(), dp(10));
        title.setMinHeight(dp(48));
        title.setTypeface(null, row.action == null ? Typeface.BOLD : Typeface.NORMAL);
        title.setClickable(false);
        return title;
      }
      LinearLayout line;
      if (recycled instanceof LinearLayout) line = (LinearLayout) recycled;
      else {
        line = new LinearLayout(HomeActivity.this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(8), 0, dp(8));
        line.setMinimumHeight(dp(56));
        ImageView icon = new ImageView(HomeActivity.this);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(40), dp(40));
        ip.rightMargin = dp(22);
        line.addView(icon, ip);
        LinearLayout words = new LinearLayout(HomeActivity.this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text("", 16, INK));
        TextView preview = text("", 14, MUTED);
        preview.setPadding(0, dp(2), 0, 0);
        preview.setMaxLines(3);
        words.addView(preview);
        LinearLayout notificationActions = new LinearLayout(HomeActivity.this);
        notificationActions.setOrientation(LinearLayout.VERTICAL);
        words.addView(notificationActions);
        line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
      }
      line.setPadding(appInsetLeft(), dp(8), appInsetRight(), dp(8));
      ImageView icon = (ImageView) line.getChildAt(0);
      LinearLayout words = (LinearLayout) line.getChildAt(1);
      TextView name = (TextView) words.getChildAt(0), preview = (TextView) words.getChildAt(1);
      LinearLayout notificationActions = (LinearLayout) words.getChildAt(2);
      if (words.getChildCount() > 3) words.removeViews(3, words.getChildCount() - 3);
      notificationActions.removeAllViews();
      notificationActions.setVisibility(View.GONE);
      name.setTextSize(
          prefs.getInt("textSize", 1) == 0 ? 14 : prefs.getInt("textSize", 1) == 2 ? 19 : 16);
      name.setMaxLines(2);
      if (blueTheme && (row.app == null || "@outline".equals(iconPackPackage)))
        icon.setColorFilter(0xFFCCE2F2, PorterDuff.Mode.SRC_IN);
      else icon.clearColorFilter();
      icon.setVisibility(showIcons ? View.VISIBLE : View.GONE);
      if (row.app == null) {
        icon.setTag(null);
        name.setText(folderName(row.folder));
        line.setContentDescription(folderName(row.folder) + ", folder");
        icon.setImageDrawable(getDrawable(R.drawable.folder));
        preview.setVisibility(View.GONE);

        return line;
      }
      App a = row.app;
      name.setText(label(a));
      line.setContentDescription(label(a) + (favorites.contains(a.id) ? ", favorite" : ""));
      if (showIcons) requestIcon(a, icon);
      else icon.setTag(null);
      App copy = dualApps.get(a.id);
      if (copy != null && !all && !searching) {
        preview.setVisibility(View.GONE);
        for (HomeNotifications.Preview item : HomeNotifications.shared(a.pkg, a.user, copy.user))
          addSharedNotification(words, label(a), item.user.equals(a.user) ? "Original" : "Dual app", item);
        return line;
      }
      HomeNotifications.Preview n = HomeNotifications.latest(a.pkg, a.user);
      boolean recent = searching && search.getText().length() == 0;
      bindNotification(preview, notificationActions, a.id, label(a), n,
          recent ? (prefs.getLong("last:" + a.id, 0) > 0 ? "Recently used" : "Recently installed") : "");

      return line;
    }
  }

  private void cancelFavoritesDeparture() {
    departureGeneration++;
    if (favoritesAnimation != null) { favoritesAnimation.cancel(); favoritesAnimation = null; }
    pendingGestureSettle = false;
    departingFavorites = false;
    if (gestureLayer != null) gestureLayer.setTranslationY(0);
    if (favoritesDeparture == null) return;
    favoritesDeparture.animate().cancel();
    favoritesDeparture.setVisibility(View.GONE);
    favoritesDeparture.setTranslationY(0);
    favoritesDeparture.setImageDrawable(null);
  }

  private boolean beginFavoritesDeparture() {
    cancelFavoritesDeparture();
    if (!android.animation.ValueAnimator.areAnimatorsEnabled()
        || list.getWidth() == 0 || list.getHeight() == 0) return false;
    int width = Math.max(1, list.getWidth() / 2), height = Math.max(1, list.getHeight() / 2);
    if (departureBitmap == null || departureBitmap.getWidth() != width || departureBitmap.getHeight() != height)
      departureBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    departureBitmap.eraseColor(Color.TRANSPARENT);
    Canvas canvas = new Canvas(departureBitmap);
    canvas.scale(width / (float) list.getWidth(), height / (float) list.getHeight());
    list.draw(canvas);
    departureOrigin = root.getHeight() * .55f;
    for (int i = 0; i < list.getChildCount(); i++) {
      if (list.getFirstVisiblePosition() + i >= list.getHeaderViewsCount()) {
        departureOrigin = list.getTop() + list.getChildAt(i).getTop();
        break;
      }
    }
    favoritesDeparture.setImageBitmap(departureBitmap);
    favoritesDeparture.setAlpha(1);
    favoritesDeparture.setVisibility(View.VISIBLE);
    departingFavorites = true;
    // Hide the live list before removing its Home header. Only the unchanged
    // snapshot and the incoming section are visible during the layout change.
    list.animate().cancel();
    list.setAlpha(0);
    return true;
  }

  private void animateFavoritesDeparture() {
    final int token = departureGeneration;
    final float travel = Math.max(dp(24), Math.min(dp(220), departureOrigin - previewTop - dp(48)));
    gestureLayer.animate().cancel();
    gestureLayer.setAlpha(0);
    gestureLayer.setTranslationY(travel);
    gestureLayer.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
      public boolean onPreDraw() {
        if (gestureLayer.getViewTreeObserver().isAlive())
          gestureLayer.getViewTreeObserver().removeOnPreDrawListener(this);
        if (token != departureGeneration || dead) return true;
        favoritesAnimation = android.animation.ValueAnimator.ofFloat(0, 1);
        favoritesAnimation.setDuration(260);
        favoritesAnimation.setInterpolator(new android.view.animation.PathInterpolator(.2f, 0, .2f, 1));
        favoritesAnimation.addUpdateListener(animation -> {
          if (token != departureGeneration) return;
          float progress = (Float) animation.getAnimatedValue();
          favoritesDeparture.setAlpha(1 - progress);
          favoritesDeparture.setTranslationY(-travel * progress);
          gestureLayer.setAlpha(progress);
          gestureLayer.setTranslationY(travel * (1 - progress));
        });
        favoritesAnimation.addListener(new android.animation.AnimatorListenerAdapter() {
          @Override public void onAnimationEnd(android.animation.Animator animation) {
            if (token != departureGeneration || dead) return;
            favoritesAnimation = null;
            departingFavorites = false;
            favoritesDeparture.setVisibility(View.GONE);
            favoritesDeparture.setImageDrawable(null);
            favoritesDeparture.setTranslationY(0);
            gestureLayer.setAlpha(1);
            gestureLayer.setTranslationY(0);
            boolean settle = pendingGestureSettle && !rail.dragging;
            pendingGestureSettle = false;
            if (settle) hideGestureGroup(true);
          }
        });
        favoritesAnimation.start();
        return true;
      }
    });
    gestureLayer.requestLayout();
  }

  private void showGestureGroup(int index) {
    if (index <= 0) {
      hideGestureGroup(false);
      return;
    }
    boolean entering = !all && !searching;
    boolean fadeIn = entering && beginFavoritesDeparture();
    if (!all) mode(true, false);
    if (previewIndex == index && gestureLayer.getVisibility() == View.VISIBLE) return;
    previewTransition++;
    previewIndex = index;
    int first = rail.anchor(index), last = rows.size();
    for (int i = first + 1; i < rows.size(); i++)
      if (rows.get(i).app == null && rows.get(i).folder == null) {
        last = i;
        break;
      }
    LinearLayout group = gestureGroups.get(index);
    if (group == null) {
      group = new LinearLayout(this);
      group.setOrientation(LinearLayout.VERTICAL);
      for (int i = first; i < last; i++)
        group.addView(adapter.getView(i, null, group), new LinearLayout.LayoutParams(-1, -2));
      gestureGroups.put(index, group);
    }
    int width = Math.max(dp(100), root.getWidth() - list.getPaddingLeft() - list.getPaddingRight());
    group.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
    int height;
    // The reference keeps each selected section's heading at one stable baseline.
    // Short sections must not sink lower than long sections as the finger moves.
    previewTop = Math.max(topInset + dp(24), root.getHeight() * .296f);
    height =
        Math.min(
            group.getMeasuredHeight(),
            Math.max(dp(80), root.getHeight() - Math.max(bottomInset, gestureBottom) - dp(24) - Math.round(previewTop)));
    gestureScroll.removeAllViews();
    gestureScroll.addView(group);
    gestureScroll.scrollTo(0, 0);
    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
    params.leftMargin = list.getPaddingLeft();
    params.topMargin = Math.round(previewTop);
    gestureScroll.setLayoutParams(params);
    if (fadeIn) {
      animateFavoritesDeparture();
    } else if (!departingFavorites) {
      gestureLayer.animate().cancel();
      gestureLayer.setAlpha(1);
      gestureLayer.setTranslationY(0);
    }
    gestureLayer.setVisibility(View.VISIBLE);
    list.animate().cancel();
    list.setAlpha(0);
  }

  private void hideGestureGroup(boolean settle) {
    if (gestureLayer.getVisibility() != View.VISIBLE) return;
    // A quick UP must not reveal the rebuilt list halfway through departure.
    if (settle && departingFavorites) { pendingGestureSettle = true; return; }
    final int token = ++previewTransition;
    final int position =
        settle && all && previewIndex > 0
            ? rail.anchor(previewIndex) + list.getHeaderViewsCount()
            : -1;
    final int offset = Math.round(previewTop) - list.getPaddingTop();
    previewIndex = -1;
    Runnable finish =
        () -> {
          if (token != previewTransition || dead) return;
          list.animate().cancel();
          list.animate().alpha(1).setDuration(100).start();
          gestureLayer.animate().cancel();
          gestureLayer
              .animate()
              .alpha(0)
              .setDuration(100)
              .withEndAction(() -> {
                if (token == previewTransition && !rail.dragging)
                  gestureLayer.setVisibility(View.GONE);
              })
              .start();
        };
    if (position >= 0) {
      list.post(() -> {
        if (token != previewTransition || !all || searching) return;
        list.setSelectionFromTop(position, offset);
        list.getViewTreeObserver()
            .addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                  public boolean onPreDraw() {
                    if (list.getViewTreeObserver().isAlive())
                      list.getViewTreeObserver().removeOnPreDrawListener(this);
                    finish.run();
                    return true;
                  }
                });
        list.requestLayout();
      });
    } else finish.run();
  }

  private final class Alphabet extends View implements Choreographer.FrameCallback {
    final String letters = "★#ABCDEFGHIJKLMNOPQRSTUVWXYZ⚙";
    final String[] glyphs = new String[letters.length()];
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    float strength, rawX, rawY, smoothY, downTrackX, trackStart, trackStep, animationScale = 1;
    boolean leftEdge;
    boolean dragging, posted, tracking, moved;
    float downTrackY;
    int selected = -1, lastPosition = -1, lastOffset = Integer.MIN_VALUE;
    long lastFrame;

    Alphabet() {
      super(HomeActivity.this);
      for (int i = 0; i < letters.length(); i++) glyphs[i] = String.valueOf(letters.charAt(i));
      paint.setShadowLayer(dp(2), 0, 0, Color.BLACK);
      setContentDescription("Alphabet index. Slide to jump to apps; star returns Home.");
    }

    float baseStart() {
      return getHeight() * .29f;
    }

    float baseStep() {
      return Math.max(1, (getHeight() - baseStart() - Math.max(bottomInset, gestureBottom) - dp(36)) / (letters.length() - 1));
    }

    private void schedule() {
      if (!posted) {
        posted = true;
        Choreographer.getInstance().postFrameCallback(this);
      }
    }

    protected void onDraw(Canvas c) {
      paint.setTextAlign(Paint.Align.CENTER);
      float begin = tracking ? trackStart : baseStart(), step = tracking ? trackStep : baseStep();
      float focus = tracking ? (smoothY - trackStart) / trackStep - .5f : selected;
      float handPull = leftEdge ? 0 : Math.max(0, downTrackX - rawX);
      paint.setTextSize(dp(16));
      paint.setColor(blueTheme ? 0xFFCCE2F2 : INK);
      float baseline = -(paint.ascent() + paint.descent()) / 2;
      for (int i = 0; i < letters.length(); i++) {
        float distance = i - focus,
            wave = selected < 0 ? 0 : (float) Math.exp(-distance * distance / 45) * strength;
        float x = getWidth() - Math.max(dp(30), gestureRight + dp(12)) - (dp(80) + handPull) * wave;
        float y = begin + step * (i + .5f);
        c.drawText(
            glyphs[i],
            x,
            y + baseline,
            paint);
      }
      if (selected >= 0 && strength > .01f) {
        float x = getWidth() - Math.max(dp(30), gestureRight + dp(12)) - (dp(115) + handPull) * strength;
        float y = begin + step * (Math.max(0, Math.min(letters.length() - 1, focus)) + .5f);
        paint.setColor(blueTheme ? 0xFF416F99 : 0xFFE45776);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(x, y, dp(22) * strength, paint);
        paint.clearShadowLayer();
        paint.setColor(INK);
        paint.setTextSize(dp(28));
        c.drawText(
            glyphs[selected],
            x,
            y - (paint.ascent() + paint.descent()) / 2,
            paint);
        paint.setShadowLayer(dp(2), 0, 0, Color.BLACK);
      }
    }

    private int anchor(int index) {
      for (int i = Math.max(1, index); i < letters.length(); i++) {
        Integer p = sections.get(String.valueOf(letters.charAt(i)));
        if (p != null) return p;
      }
      return Math.max(0, rows.size() - 1);
    }

    public void doFrame(long frameTime) {
      posted = false;
      if (dead || !isAttachedToWindow()) return;
      float dt =
          lastFrame == 0 ? 1f / 60f : Math.min(.05f, (frameTime - lastFrame) / 1_000_000_000f);
      lastFrame = frameTime;
      float blend = 1 - (float) Math.exp(-45 * dt / Math.max(.05f, animationScale));
      // Keep the pointer attached to the latest sampled touch. Only its
      // appearance eases; low-pass filtering the position adds finger lag.
      smoothY = dragging ? rawY : smoothY + (rawY - smoothY) * blend;
      float targetStrength = dragging ? 1 : 0;
      strength = android.animation.ValueAnimator.areAnimatorsEnabled()
          ? strength + (targetStrength - strength) * blend : targetStrength;
      float focus =
          Math.max(
              0,
              Math.min(
                  letters.length() - 1, (smoothY - trackStart) / Math.max(1, trackStep) - .5f));
      int index = Math.round(focus);
      boolean sectionChanged = index != selected;
      if (dragging && sectionChanged) {
        selected = index;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        announceForAccessibility(glyphs[index]);
      }
      if (dragging) {
        if (index == 0) {
          if (sectionChanged || all || searching || previewIndex >= 0) {
            cancelFavoritesDeparture();
            // Snap while held. Repeated preview fades would restart each frame,
            // leaving the favorites list invisible until the finger lifts.
            previewTransition++;
            previewIndex = -1;
            gestureLayer.animate().cancel();
            gestureLayer.setVisibility(View.GONE);
            gestureLayer.setAlpha(1);
            list.animate().cancel();
            list.setAlpha(1);
            hideKeyboard();
            search.setText("");
            mode(false, false);
            // Clear ListView's old all-apps scroll anchor after restoring its header.
            list.setAdapter(adapter);
            list.setSelectionFromTop(0, 0);
          }
        } else showGestureGroup(Math.max(1, index));
      }
      invalidate();
      if (dragging || Math.abs(rawY - smoothY) > .25f || strength > .01f) schedule();
      else {
        tracking = false;
        selected = -1;
        lastFrame = 0;
        invalidate();
      }
    }

    void cancelInteraction() {
      Choreographer.getInstance().removeFrameCallback(this);
      posted = false; dragging = false; tracking = false; selected = -1; strength = 0; lastFrame = 0;
      invalidate();
    }

    void touch(float x, float y, int action) {
      rawX = x;
      if (action == MotionEvent.ACTION_DOWN) {
        pendingGestureSettle = false;
        animationScale = Settings.Global.getFloat(
            getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1);
        downTrackX = x;
        leftEdge = x < root.getWidth() / 2f;
        trackStart = baseStart();
        trackStep = baseStep();
        rawY = smoothY = downTrackY = y;
        moved = false;
        dragging = tracking = true;
        lastPosition = -1;
        lastOffset = Integer.MIN_VALUE;
        lastFrame = 0;
        schedule();
      } else if (action == MotionEvent.ACTION_MOVE) {
        if (Math.abs(y - downTrackY) > dp(4)) moved = true;
        rawY = y;
        schedule();
      } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        // Commit the final touch before ending the gesture, even if UP arrives
        // before Choreographer has consumed the last MOVE.
        if (action == MotionEvent.ACTION_UP && dragging) {
          int index =
              Math.max(
                  0,
                  Math.min(
                      letters.length() - 1,
                      Math.round((y - trackStart) / Math.max(1, trackStep) - .5f)));
          if (index == 0) home();
          else if (index == letters.length() - 1) {
            cancelFavoritesDeparture();
            hideGestureGroup(false);
            settings();
          } else showGestureGroup(index);
        }
        hideGestureGroup(action == MotionEvent.ACTION_UP);
        rawY = y;
        dragging = false;
        schedule();
      }
    }

    public boolean onTouchEvent(MotionEvent e) {
      // Activity dispatch owns the narrow edge hit target. The broad visual wave
      // must not steal list scrolling or app taps underneath it.
      return false;
    }

    protected void onDetachedFromWindow() {
      Choreographer.getInstance().removeFrameCallback(this);
      posted = false;
      super.onDetachedFromWindow();
    }
  }
}
