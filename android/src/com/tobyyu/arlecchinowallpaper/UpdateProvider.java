package com.tobyyu.arlecchinowallpaper;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class UpdateProvider extends ContentProvider {
  static final String MIME = "application/vnd.android.package-archive";
  static final Uri URI = Uri.parse("content://com.tobyyu.arlecchinowallpaper.update/launcher.apk");
  static File apk(Context c) { return new File(c.getCacheDir(), "launcher.apk"); }
  @Override public boolean onCreate() { return true; }
  @Override public String getType(Uri uri) { return URI.equals(uri) ? MIME : null; }
  @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!URI.equals(uri) || !"r".equals(mode)) throw new FileNotFoundException();
    return ParcelFileDescriptor.open(apk(getContext()), ParcelFileDescriptor.MODE_READ_ONLY);
  }
  @Override public Cursor query(Uri uri, String[] columns, String selection, String[] args, String order) {
    if (!URI.equals(uri)) return null;
    if (columns == null) columns = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor result = new MatrixCursor(columns);
    MatrixCursor.RowBuilder row = result.newRow();
    for (String column : columns) {
      if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add("launcher.apk");
      else if (OpenableColumns.SIZE.equals(column)) row.add(apk(getContext()).length());
      else row.add(null);
    }
    return result;
  }
  @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
  @Override public int delete(Uri uri, String s, String[] args) { throw new UnsupportedOperationException(); }
  @Override public int update(Uri uri, ContentValues v, String s, String[] args) { throw new UnsupportedOperationException(); }
}
