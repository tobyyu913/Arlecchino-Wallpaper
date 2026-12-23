package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.service.wallpaper.WallpaperService;
import android.view.*;
import android.widget.*;

public final class VideoWallpaperService extends WallpaperService {
  static void preview(Activity a, Uri uri) {
    SharedPreferences prefs = a.getSharedPreferences("curtain", MODE_PRIVATE);
    LinearLayout layout = new LinearLayout(a);
    layout.setOrientation(LinearLayout.VERTICAL);
    int pad = (int)(20 * a.getResources().getDisplayMetrics().density);
    layout.setPadding(pad, pad, pad, pad);
    VideoView video = new VideoView(a);
    video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE);
    FrameLayout frame = new FrameLayout(a);
    frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    layout.addView(frame, new LinearLayout.LayoutParams(-1, a.getResources().getDisplayMetrics().heightPixels / 3));
    TextView hint = new TextView(a);
    hint.setText("Loading video…");
    layout.addView(hint);
    SeekBar slider = new SeekBar(a);
    layout.addView(slider);
    AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Choose the open frame")
        .setView(layout).setNegativeButton("Cancel", null).setPositiveButton("Use video", null).show();
    Button apply = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    apply.setEnabled(false);
    dialog.setOnDismissListener(d -> video.stopPlayback());
    video.setOnPreparedListener(player -> {
      player.setVolume(0, 0);
      int duration = player.getDuration();
      if (duration < 100) { hint.setText("Choose a longer clip."); return; }
      slider.setMax(duration - 50);
      slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        public void onStartTrackingTouch(SeekBar bar) {}
        public void onStopTrackingTouch(SeekBar bar) {}
        public void onProgressChanged(SeekBar bar, int position, boolean user) {
          int ms = Math.max(50, position);
          player.seekTo(ms, MediaPlayer.SEEK_CLOSEST);
          hint.setText(String.format("Play on wake, then hold at %.2f s", ms / 1000f));
        }
      });
      slider.setProgress(uri.toString().equals(prefs.getString("uri", null))
          ? prefs.getInt("stop", duration / 2) : duration / 2);
      apply.setEnabled(true);
    });
    video.setOnErrorListener((mp,w,e) -> { hint.setText("Cannot play this clip. Try an H.264 MP4."); return true; });
    apply.setOnClickListener(v -> {
      try {
        a.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        String old = prefs.getString("uri", null);
        prefs.edit().putInt("stop", Math.max(50, slider.getProgress())).putString("uri", uri.toString()).apply();
        if (old != null && !old.equals(uri.toString())) {
          try { a.getContentResolver().releasePersistableUriPermission(Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION); }
          catch (SecurityException ignored) {}
        }
        dialog.dismiss();
        a.getPackageManager().setComponentEnabledSetting(new ComponentName(a, VideoWallpaperService.class),
            android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
        WallpaperInfo active = WallpaperManager.getInstance(a).getWallpaperInfo();
        if (active == null || !VideoWallpaperService.class.getName().equals(active.getServiceName()))
          a.startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
              .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(a, VideoWallpaperService.class)));
      } catch (RuntimeException e) {
        Toast.makeText(a, "Could not apply the video. Choose a local file in Files.", Toast.LENGTH_LONG).show();
      }
    });
    video.setVideoURI(uri);
  }

  @Override public Engine onCreateEngine() { return new VideoEngine(); }

  final class VideoEngine extends Engine {
    final Handler ui = new Handler(Looper.getMainLooper());
    final SharedPreferences prefs = getSharedPreferences("curtain", MODE_PRIVATE);
    final PowerManager power = getSystemService(PowerManager.class);
    MediaPlayer player;
    boolean ready, visible, opened;
    int stop;
    final Runnable check = new Runnable() {
      public void run() {
        if (player == null || !ready) return;
        int remaining = stop - player.getCurrentPosition();
        if (remaining > 0) ui.postDelayed(this, Math.min(remaining, 120));
        else hold();
      }
    };
    final BroadcastReceiver screen = new BroadcastReceiver() {
      public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { opened = false; release(); }
        else start();
      }
    };
    final SharedPreferences.OnSharedPreferenceChangeListener changed = (p,k) -> {
      opened = false; release(); start();
    };

    @Override public void onCreate(SurfaceHolder holder) {
      super.onCreate(holder);
      setTouchEventsEnabled(false);
      prefs.registerOnSharedPreferenceChangeListener(changed);
      IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
      filter.addAction(Intent.ACTION_SCREEN_OFF);
      if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, RECEIVER_NOT_EXPORTED);
      else registerReceiver(screen, filter);
    }

    void start() {
      String uri = prefs.getString("uri", null);
      if (uri == null || player != null || !visible || !power.isInteractive()
          || !getSurfaceHolder().getSurface().isValid()) return;
      stop = prefs.getInt("stop", 2000);
      try {
        MediaPlayer mp = player = new MediaPlayer();
        mp.setDisplay(getSurfaceHolder());
        mp.setVolume(0, 0);
        mp.setDataSource(VideoWallpaperService.this, Uri.parse(uri));
        mp.setOnPreparedListener(p -> {
          if (p != player) return;
          ready = true;
          p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
          if (opened) hold();
          else { p.start(); ui.post(check); }
        });
        mp.setOnCompletionListener(p -> { if (p == player) hold(); });
        mp.setOnErrorListener((p,w,e) -> { if (player == p) release(); return true; });
        mp.prepareAsync();
      } catch (Exception e) { release(); }
    }

    void hold() {
      ui.removeCallbacks(check);
      opened = true;
      if (player.isPlaying()) player.pause();
      player.seekTo(stop, MediaPlayer.SEEK_CLOSEST);
    }
    void release() {
      ui.removeCallbacks(check);
      if (player != null) { player.release(); player = null; }
      ready = false;
    }
    @Override public void onVisibilityChanged(boolean shown) {
      visible = shown;
      if (shown) start();
      else { if (ready && power.isInteractive()) opened = true; release(); }
    }
    @Override public void onSurfaceCreated(SurfaceHolder holder) { super.onSurfaceCreated(holder); start(); }
    @Override public void onSurfaceDestroyed(SurfaceHolder holder) { release(); super.onSurfaceDestroyed(holder); }
    @Override public void onDestroy() {
      prefs.unregisterOnSharedPreferenceChangeListener(changed);
      unregisterReceiver(screen);
      release();
      super.onDestroy();
    }
  }
}
