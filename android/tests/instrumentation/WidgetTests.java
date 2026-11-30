package com.tobyyu.arlecchinowallpaper;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.reflect.*;

public final class WidgetTests extends Instrumentation {
  HomeActivity activity;HomeWidgets widgets;SharedPreferences prefs;
  Object field(String name){try{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}catch(Exception e){throw new RuntimeException(e);}}
  void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
  boolean text(View v){if(v instanceof TextView&&"Live widget fixture".contentEquals(((TextView)v).getText()))return true;if(v instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)v).getChildCount();i++)if(text(((android.view.ViewGroup)v).getChildAt(i)))return true;return false;}
  @Override public void onCreate(Bundle args){super.onCreate(args);start();}
  @Override public void onStart(){Bundle result=new Bundle();try{
    activity=(HomeActivity)startActivitySync(new Intent(getTargetContext(),HomeActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    widgets=(HomeWidgets)field("homeWidgets");prefs=getTargetContext().getSharedPreferences("home",0);
    runOnMainSync(()->{widgets.cancel();for(int old:new java.util.ArrayList<>(widgets.ids()))widgets.remove(old);});
    AppWidgetProviderInfo provider=null;for(AppWidgetProviderInfo info:widgets.manager.getInstalledProviders())if(info.provider.getClassName().endsWith("FixtureWidget"))provider=info;
    check(provider!=null,"Fixture provider not discovered");final AppWidgetProviderInfo selected=provider;
    runOnMainSync(()->widgets.add(selected));waitForIdleSync();
    long configuredEnd=SystemClock.uptimeMillis()+4000;while(widgets.ids().isEmpty()&&SystemClock.uptimeMillis()<configuredEnd)SystemClock.sleep(40);
    runOnMainSync(()->{
      activity.applyHeaderMargins();
      LinearLayout.LayoutParams widgetMargins=(LinearLayout.LayoutParams)widgets.container.getLayoutParams();
      LinearLayout.LayoutParams clockMargins=(LinearLayout.LayoutParams)((View)field("clockBlock")).getLayoutParams();
      check(widgetMargins.leftMargin+widgetMargins.rightMargin<clockMargins.leftMargin+clockMargins.rightMargin,"Widgets still squeezed into app column");
      check(clockMargins.leftMargin==activity.appInsetLeft()&&clockMargins.rightMargin==activity.appInsetRight(),"Clock alignment changed with widget widening");
      check(((ListView)field("list")).getPaddingLeft()==0&&((ListView)field("list")).getPaddingRight()==0,"List still clips wide widget area");
    });
    check(widgets.ids().size()==1,"Bound widget not saved");int id=widgets.ids().get(0);
    long end=SystemClock.uptimeMillis()+4000;boolean rendered=false;while(SystemClock.uptimeMillis()<end){java.util.concurrent.atomic.AtomicBoolean found=new java.util.concurrent.atomic.AtomicBoolean();runOnMainSync(()->found.set(text(widgets.container)));if(found.get()){rendered=true;break;}SystemClock.sleep(50);}check(rendered,"RemoteViews did not render");
    runOnMainSync(()->{
      check(widgets.container.getChildAt(0) instanceof AppWidgetHostView,"Native host view missing");
      prefs.edit().putBoolean("homeClock",false).putBoolean("clockBelowWidgets",true).putInt("clockAlign",2).putInt("homeTopSpace",0).apply();activity.applyHomeLayout();
      check(((View)field("clockBlock")).getVisibility()==View.GONE,"Clock not removed");
      prefs.edit().putBoolean("homeClock",true).apply();activity.applyHomeLayout();check(((View)field("clockBlock")).getVisibility()==View.VISIBLE,"Clock not restored");
      LinearLayout header=(LinearLayout)field("homeHeader");check(header.indexOfChild((View)field("clockBlock"))>header.indexOfChild(widgets.container),"Clock not moved below widgets");check((((TextView)field("clock")).getGravity()&Gravity.HORIZONTAL_GRAVITY_MASK)==Gravity.RIGHT,"Alignment not applied");
      prefs.edit().putInt("widgetSpan:"+id,1).apply();widgets.render();
      check(((WidgetGrid.Params)widgets.container.getChildAt(0).getLayoutParams()).span==1,"Square shape not applied");
      prefs.edit().putInt("widgetSpan:"+id,2).apply();widgets.render();
      check(((WidgetGrid.Params)widgets.container.getChildAt(0).getLayoutParams()).span==2,"Rectangle shape not applied");
      widgets.container.measure(View.MeasureSpec.makeMeasureSpec(widgets.dp(360),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
      widgets.container.layout(0,0,widgets.dp(360),widgets.container.getMeasuredHeight());
      View sized=widgets.container.getChildAt(0);
      android.graphics.Rect padding=AppWidgetHostView.getDefaultPaddingForWidget(activity,selected.provider,null);
      int contentHeight=Math.round(sized.getHeight()/activity.getResources().getDisplayMetrics().density)-(int)((padding.top+padding.bottom)/activity.getResources().getDisplayMetrics().density);
      check(widgets.manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)==contentHeight,"Provider size subtracted host padding twice");
      AppWidgetProviderInfo oversized=selected.clone();oversized.minWidth=widgets.dp(400);oversized.minHeight=widgets.dp(400);
      WidgetHostView fitting=new WidgetHostView(activity,()->{});fitting.setAppWidget(id,oversized);
      WidgetGrid scaling=new WidgetGrid(activity);scaling.addTile(fitting,1);
      scaling.measure(View.MeasureSpec.makeMeasureSpec(widgets.dp(360),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));scaling.layout(0,0,widgets.dp(360),scaling.getMeasuredHeight());
      int cell=(widgets.dp(360)-scaling.gap)/2;
      check(fitting.getScaleX()<1f&&Math.abs(fitting.getWidth()*fitting.getScaleX()-cell)<2&&Math.abs(fitting.getHeight()*fitting.getScaleY()-cell)<2,"Large provider content did not scale into square tile");
      widgets.stop();HomeWidgets restored=new HomeWidgets(activity,prefs);check(restored.ids().contains(id)&&restored.container.getChildCount()==1,"Widget not restored from storage");restored.start();restored.stop();widgets.start();
      int pending=widgets.host.allocateAppWidgetId();prefs.edit().putInt("pendingWidget",pending).apply();widgets.result(HomeWidgets.BIND,Activity.RESULT_CANCELED);check(prefs.getInt("pendingWidget",-1)==-1,"Canceled binding leaked pending id");
      widgets.container.getChildAt(0).performLongClick();
      check(widgets.optionsDialog!=null&&widgets.optionsDialog.isShowing(),"Widget long press did not open options");
      ListView options=widgets.optionsDialog.getListView();options.performItemClick(options.getChildAt(4),4,4);
      check(widgets.ids().isEmpty()&&widgets.container.getChildCount()==0,"Widget removal failed");check(widgets.manager.getAppWidgetInfo(id)==null,"Removed host id not released");
      prefs.edit().remove("homeClock").remove("clockBelowWidgets").remove("clockAlign").remove("homeTopSpace").apply();activity.applyHomeLayout();
    });
    ActivityMonitor pinHomes=addMonitor(HomeActivity.class.getName(),null,false);
    runOnMainSync(()->activity.startActivity(new Intent("PIN_FIXTURE").setComponent(new ComponentName("com.tobyyu.arlecchinowallpaper.tests",FixtureWidgetSetup.class.getName()))));
    Activity pinHome=waitForMonitorWithTimeout(pinHomes,3000);removeMonitor(pinHomes);
    if(pinHome!=null){activity=(HomeActivity)pinHome;widgets=(HomeWidgets)field("homeWidgets");}
    long pinEnd=SystemClock.uptimeMillis()+5000;boolean showing=false;
    while(SystemClock.uptimeMillis()<pinEnd){java.util.concurrent.atomic.AtomicBoolean found=new java.util.concurrent.atomic.AtomicBoolean();runOnMainSync(()->found.set(widgets.pinDialog!=null&&widgets.pinDialog.isShowing()));if(found.get()){showing=true;break;}SystemClock.sleep(40);}
    check(showing,"Real provider pin request did not reach launcher");
    runOnMainSync(()->widgets.pinDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick());waitForIdleSync();
    check(widgets.ids().size()==1,"Pinned widget not saved");int pinned=widgets.ids().get(0);
    check(widgets.manager.getAppWidgetInfo(pinned)!=null,"Pin saved unbound widget ID");
    check(widgets.manager.getAppWidgetInfo(pinned).provider.equals(selected.provider),"Pinned provider mismatch");
    runOnMainSync(()->{check(widgets.container.getChildAt(0) instanceof AppWidgetHostView,"Pinned widget rendered unavailable placeholder");widgets.render();check(widgets.container.getChildAt(0) instanceof AppWidgetHostView,"Pinned provider disappeared on redraw");widgets.remove(pinned);});
    result.putString("stream","PASS: wide widget area with preserved app/clock insets; real provider pin request binding/acceptance and redraw; native provider binding/configuration, live RemoteViews, persisted restore, resize, cancel/delete lifecycle, clock remove/restore/alignment/order\n");finish(Activity.RESULT_OK,result);
  }catch(Throwable e){result.putString("stream","FAIL: "+e);finish(Activity.RESULT_CANCELED,result);}}
}
