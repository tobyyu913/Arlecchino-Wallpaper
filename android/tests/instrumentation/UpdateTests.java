package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.nio.file.Files;
import org.json.*;

public final class UpdateTests extends Instrumentation {
  @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

  @Override public void onStart() {
    Bundle result = new Bundle();
    Context app = getTargetContext();
    try {
      JSONArray releases = new JSONArray();
      for (String tag : new String[]{"mac-v4", "android-v2.2", "android-v2.1", "android-v2.0", "android-v1.99"}) {
        String name = "Arlecchino-Home-Android-" + tag.substring(tag.indexOf('v') + 1) + ".apk";
        if (tag.endsWith("2.0")) name = "Duo-Status-Android-2.0.apk";
        JSONObject asset = new JSONObject().put("name",name).put("state","uploaded");
        releases.put(new JSONObject().put("tag_name",tag).put("draft",tag.endsWith("2.2"))
            .put("prerelease",tag.endsWith("2.1")).put("assets",new JSONArray().put(asset)));
      }
      if (!"1.99".equals(LauncherUpdate.latest(releases))) throw new AssertionError("Asset selection");
      File apk = UpdateProvider.apk(app);
      Files.copy(new File(app.getPackageCodePath()).toPath(),apk.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      try (ParcelFileDescriptor fd = app.getContentResolver().openFileDescriptor(UpdateProvider.URI,"r")) {
        if (fd.getStatSize()!=apk.length()) throw new AssertionError("APK length");
      }
      app.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(UpdateProvider.URI,UpdateProvider.MIME)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
      result.putString("stream","PASS: stable Android asset selection, APK read and installer dispatch\n");
      finish(Activity.RESULT_OK,result);
    } catch (Throwable e) {
      result.putString("stream","FAIL: "+e);
      finish(Activity.RESULT_CANCELED,result);
    }
  }
}
