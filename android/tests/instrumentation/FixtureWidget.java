package com.tobyyu.arlecchinowallpaper;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
public final class FixtureWidget extends AppWidgetProvider {
  @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){for(int id:ids){RemoteViews view=new RemoteViews("android",android.R.layout.simple_list_item_1);view.setTextViewText(android.R.id.text1,"Live widget fixture");manager.updateAppWidget(id,view);}}
}
