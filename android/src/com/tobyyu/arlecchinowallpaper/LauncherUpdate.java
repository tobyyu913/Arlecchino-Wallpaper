package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class LauncherUpdate {
  private static final String REPO = "tobyyu913/Arlecchino-Wallpaper";
  private final Activity home;
  private boolean busy, waiting;

  LauncherUpdate(Activity home) { this.home = home; }

  private void message(String text) {
    Toast.makeText(home, text, Toast.LENGTH_LONG).show();
  }

  private static void fetch(String url, OutputStream out, int limit) throws IOException {
    HttpsURLConnection c = (HttpsURLConnection)new URL(url).openConnection();
    c.setRequestProperty("User-Agent", "Arlecchino-Home");
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    c.setUseCaches(false);
    try {
      if (c.getResponseCode() != 200) throw new IOException();
      try (InputStream in = c.getInputStream()) {
        byte[] buf = new byte[32768];
        for (int n; (n = in.read(buf)) != -1;) {
          if ((limit -= n) < 0) throw new IOException();
          out.write(buf, 0, n);
        }
      }
    } finally { c.disconnect(); }
  }

  // GitHub's latest release can be a Mac build. Only accept published launcher assets.
  static String latest(JSONArray releases) throws JSONException, IOException {
    for (int i = 0; i < releases.length(); i++) {
      JSONObject release = releases.getJSONObject(i);
      String tag = release.optString("tag_name");
      if (release.optBoolean("draft") || release.optBoolean("prerelease")
          || !tag.matches("android-v[0-9]+(\\.[0-9]+)+")) continue;
      String version = tag.substring("android-v".length());
      JSONArray assets = release.getJSONArray("assets");
      for (int j = 0; j < assets.length(); j++) {
        JSONObject asset = assets.getJSONObject(j);
        if (("Arlecchino-Home-Android-" + version + ".apk").equals(asset.optString("name"))
            && "uploaded".equals(asset.optString("state"))) return version;
      }
    }
    throw new IOException();
  }

  void check() {
    if (busy) { message("Update check already running"); return; }
    busy = true;
    message("Checking GitHub for launcher updates…");
    new Thread(() -> {
      File temp = null;
      try {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        fetch("https://api.github.com/repos/" + REPO + "/releases?per_page=30", data, 4000000);
        String version = latest(new JSONArray(data.toString("UTF-8")));
        PackageManager pm = home.getPackageManager();
        PackageInfo current = pm.getPackageInfo(home.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (version.equals(current.versionName)) {
          finish("Arlecchino Home " + version + " is up to date", null);
          return;
        }
        home.runOnUiThread(() -> message("Downloading Arlecchino Home " + version + "…"));
        temp = File.createTempFile("update-", ".apk", home.getCacheDir());
        try (FileOutputStream out = new FileOutputStream(temp)) {
          fetch("https://github.com/" + REPO + "/releases/download/android-v" + version
              + "/Arlecchino-Home-Android-" + version + ".apk", out, 128 * 1024 * 1024);
        }
        PackageInfo next = pm.getPackageArchiveInfo(temp.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (next == null || !current.packageName.equals(next.packageName) || !version.equals(next.versionName)
            || next.signingInfo == null || current.signingInfo == null
            || !Arrays.equals(current.signingInfo.getApkContentsSigners(), next.signingInfo.getApkContentsSigners())) {
          finish("Update verification failed. Nothing was installed.", null);
          return;
        }
        if (next.getLongVersionCode() <= current.getLongVersionCode()) {
          finish("No newer launcher version available", null);
          return;
        }
        if (!temp.renameTo(UpdateProvider.apk(home))) throw new IOException();
        finish(null, version);
      } catch (Exception e) {
        finish("Couldn’t fetch the update from GitHub. Check your connection and try again.", null);
      } finally { if (temp != null) temp.delete(); }
    }, "LauncherUpdate").start();
  }

  private void finish(String status, String version) {
    home.runOnUiThread(() -> {
      busy = false;
      if (home.isDestroyed() || home.isFinishing()) return;
      if (status != null) { message(status); return; }
      new AlertDialog.Builder(home).setTitle("Arlecchino Home " + version)
          .setMessage("Update downloaded and verified. Android may ask you to allow installs from Arlecchino Home.")
          .setNegativeButton("Later", null).setPositiveButton("Install", (d,w) -> install()).show();
    });
  }

  void resume() {
    if (!waiting) return;
    waiting = false;
    if (home.getPackageManager().canRequestPackageInstalls()) install();
    else message("Install permission was not granted. Your launcher is unchanged.");
  }

  private void install() {
    try {
      if (!home.getPackageManager().canRequestPackageInstalls()) {
        waiting = true;
        home.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + home.getPackageName())));
      } else {
        home.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI, UpdateProvider.MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
      }
    } catch (RuntimeException e) {
      waiting = false;
      message("Couldn’t open Android’s installer");
    }
  }
}
