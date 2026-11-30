package com.tobyyu.arlecchinowallpaper;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
/** Synthetic provider configuration activity; never installed on a physical phone. */
public final class FixtureWidgetSetup extends Activity {
  @Override public void onCreate(Bundle state){super.onCreate(state);int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);getSharedPreferences("fixture",0).edit().putInt("configured",id).apply();setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id));finish();}
}
