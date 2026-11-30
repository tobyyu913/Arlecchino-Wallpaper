package com.tobyyu.arlecchinowallpaper;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
/** Synthetic provider configuration activity; never installed on a physical phone. */
public final class FixtureWidgetSetup extends Activity {
  @Override public void onCreate(Bundle state){super.onCreate(state);if("PIN_FIXTURE".equals(getIntent().getAction())){return;}int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1);getSharedPreferences("fixture",0).edit().putInt("configured",id).apply();setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id));finish();}
  boolean requested;
  @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus&&!requested&&"PIN_FIXTURE".equals(getIntent().getAction())){requested=true;getWindow().getDecorView().postDelayed(()->{AppWidgetManager.getInstance(this).requestPinAppWidget(new android.content.ComponentName(this,FixtureWidget.class),null,null);finish();},100);}}
}
