package com.tobyyu.arlecchinowallpaper;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Persistent, user-approved Android widget hosting. No access to another launcher's widgets. */
final class HomeWidgets {
  static final int BIND=810, CONFIGURE=811;
  final Activity activity;
  final SharedPreferences prefs;
  final AppWidgetManager manager;
  final AppWidgetHost host;
  final LinearLayout container;
  boolean listening;
  AlertDialog pinDialog, optionsDialog;
  HomeWidgets(Activity activity, SharedPreferences prefs) {
    this.activity=activity;this.prefs=prefs;
    manager=AppWidgetManager.getInstance(activity);
    host=new AppWidgetHost(activity,2048){
      @Override protected AppWidgetHostView onCreateView(Context context,int id,AppWidgetProviderInfo info){
        return new WidgetHostView(context,()->edit(id));
      }
    };
    container=new LinearLayout(activity);container.setOrientation(LinearLayout.VERTICAL);
    render();
  }
  int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
  List<Integer> ids(){List<Integer> ids=new ArrayList<>();for(String s:prefs.getString("widgets","").split(","))try{ids.add(Integer.parseInt(s));}catch(NumberFormatException ignored){}return ids;}
  void save(List<Integer> ids){StringBuilder out=new StringBuilder();for(int id:ids){if(out.length()>0)out.append(',');out.append(id);}prefs.edit().putString("widgets",out.toString()).apply();}
  void start(){if(listening)return;try{host.startListening();listening=true;}catch(RuntimeException e){message("Widgets could not connect. Reopen Home to retry.");}}
  void stop(){if(listening){host.stopListening();listening=false;}}
  void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
  void menu(){
    if(prefs.getInt("pendingWidget",-1)>=0){new AlertDialog.Builder(activity).setTitle("Unfinished widget setup")
      .setMessage("Resume the widget setup, or cancel it to choose a different widget.")
      .setPositiveButton("Resume",(d,w)->bound(prefs.getInt("pendingWidget",-1)))
      .setNegativeButton("Cancel setup",(d,w)->cancel()).show();return;}
    List<Integer> ids=ids();List<String> labels=new ArrayList<>();labels.add("Add widget (Minimal Widgets or another app)");for(int id:ids){AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);labels.add(info==null?"Unavailable widget":info.loadLabel(activity.getPackageManager()));}
    new AlertDialog.Builder(activity).setTitle("Home widgets").setItems(labels.toArray(new String[0]),(d,n)->{if(n==0)choose();else edit(ids.get(n-1));}).setNegativeButton("Close",null).show();}
  void choose(){
    List<AppWidgetProviderInfo> providers=new ArrayList<>(manager.getInstalledProviders());
    providers.removeIf(p->(p.widgetCategory&AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)==0);
    providers.sort(Comparator.comparing((AppWidgetProviderInfo p)->p.provider.getPackageName().equals("com.jndapp.minimal.widgets")?0:1).thenComparing(p->p.loadLabel(activity.getPackageManager()),String.CASE_INSENSITIVE_ORDER));
    if(providers.isEmpty()){message("Install Minimal Widgets or another Android widget app first.");return;}
    String[] names=new String[providers.size()];for(int i=0;i<names.length;i++){AppWidgetProviderInfo p=providers.get(i);String app=p.provider.getPackageName();try{app=activity.getPackageManager().getApplicationLabel(activity.getPackageManager().getApplicationInfo(app,0)).toString();}catch(Exception ignored){}names[i]=app+" · "+p.loadLabel(activity.getPackageManager());}
    new AlertDialog.Builder(activity).setTitle("Add widget").setItems(names,(d,n)->add(providers.get(n))).setNegativeButton("Cancel",null).show();
  }
  void pin(Intent intent){
    if(!android.content.pm.LauncherApps.ACTION_CONFIRM_PIN_APPWIDGET.equals(intent.getAction()))return;
    android.content.pm.LauncherApps launcher=activity.getSystemService(android.content.pm.LauncherApps.class);
    android.content.pm.LauncherApps.PinItemRequest request=launcher.getPinItemRequest(intent);
    if(request==null||!request.isValid()||prefs.getInt("pendingWidget",-1)>=0)return;
    AppWidgetProviderInfo info=request.getAppWidgetProviderInfo(activity);
    if(info==null)return;
    pinDialog=new AlertDialog.Builder(activity).setTitle("Add widget?").setMessage(info.loadLabel(activity.getPackageManager()))
      .setPositiveButton("Add",(d,w)->begin(info,true)).setNegativeButton("Cancel",null).show();
  }
  void acceptPin(int id){
    android.content.pm.LauncherApps launcher=activity.getSystemService(android.content.pm.LauncherApps.class);
    android.content.pm.LauncherApps.PinItemRequest request=launcher.getPinItemRequest(activity.getIntent());
    AppWidgetProviderInfo bound=manager.getAppWidgetInfo(id);
    AppWidgetProviderInfo requested=request==null?null:request.getAppWidgetProviderInfo(activity);
    if(request==null||!request.isValid()||bound==null||requested==null||!bound.provider.equals(requested.provider)){
      cancel();message("Widget request expired. Add it again from the widget app.");return;
    }
    try{Bundle options=new Bundle();options.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
      if(request.accept(options))complete(id);else cancel();
    }catch(RuntimeException e){cancel();message("Widget request expired. Try adding it again.");}
  }
  void add(AppWidgetProviderInfo provider){begin(provider,false);}
  void begin(AppWidgetProviderInfo provider,boolean pin){
    if(prefs.getInt("pendingWidget",-1)!=-1){message("Finish the current widget setup first.");return;}
    int id=host.allocateAppWidgetId();prefs.edit().putInt("pendingWidget",id).putBoolean("pendingWidgetPin",pin).putString("widgetProvider:"+id,provider.provider.flattenToString()).apply();
    try{
      Bundle options=new Bundle();options.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
      if(manager.bindAppWidgetIdIfAllowed(id,provider.getProfile(),provider.provider,options))bound(id);
      else activity.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,provider.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE,provider.getProfile()).putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS,options),BIND);
    }catch(RuntimeException e){cancel();message("This widget could not be added.");}
  }
  void bound(int id){if(prefs.getBoolean("pendingWidgetPin",false))acceptPin(id);else configure(id);}
  void configure(int id){AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);if(info==null){cancel();return;}
    if(info.configure==null){complete(id);return;}
    try{host.startAppWidgetConfigureActivityForResult(activity,id,0,CONFIGURE,null);}catch(RuntimeException e){cancel();message("The widget's setup could not be opened.");}
  }
  boolean result(int request,int result){if(request!=BIND&&request!=CONFIGURE)return false;int id=prefs.getInt("pendingWidget",-1);if(id<0)return true;if(result!=Activity.RESULT_OK){cancel();return true;}if(request==BIND)bound(id);else complete(id);return true;}
  void complete(int id){if(manager.getAppWidgetInfo(id)==null){cancel();return;}List<Integer> ids=ids();if(!ids.contains(id))ids.add(id);save(ids);prefs.edit().remove("pendingWidget").remove("pendingWidgetPin").apply();render();}
  void cancel(){int id=prefs.getInt("pendingWidget",-1);if(id>=0)host.deleteAppWidgetId(id);prefs.edit().remove("pendingWidget").remove("pendingWidgetPin").remove("widgetProvider:"+id).apply();}
  void remove(int id){List<Integer> ids=ids();ids.remove(Integer.valueOf(id));save(ids);host.deleteAppWidgetId(id);prefs.edit().remove("widgetHeight:"+id).remove("widgetProvider:"+id).apply();render();}
  void edit(int id){
    if(manager.getAppWidgetInfo(id)==null){new AlertDialog.Builder(activity).setTitle("Widget setup incomplete")
      .setMessage("This widget ID has no provider attached. Choose the widget again to finish adding it.")
      .setPositiveButton("Choose widget again",(d,w)->{remove(id);choose();})
      .setNeutralButton("Remove",(d,w)->remove(id)).setNegativeButton("Cancel",null).show();return;}
    if(optionsDialog!=null&&optionsDialog.isShowing())optionsDialog.dismiss();
    optionsDialog=new AlertDialog.Builder(activity).setTitle("Widget").setItems(new String[]{"Height","Move up","Move down","Configure","Remove"},(d,n)->{
    if(n==0)resize(id);else if(n==1||n==2){List<Integer> ids=ids();int from=ids.indexOf(id),to=from+(n==1?-1:1);if(from>=0&&to>=0&&to<ids.size()){Collections.swap(ids,from,to);save(ids);render();}}
    else if(n==3){AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);if(info!=null&&info.configure!=null)try{host.startAppWidgetConfigureActivityForResult(activity,id,0,812,null);}catch(RuntimeException e){message("Widget setup is unavailable.");}else message("This widget has no setup screen.");}
    else remove(id);
  }).setNegativeButton("Close",null).show();}
  int height(int id,AppWidgetProviderInfo info){
    int width=container.getWidth();
    if(width<=0)width=activity.getResources().getDisplayMetrics().widthPixels-dp(56);
    return heightForWidth(id,info,width);
  }
  int heightForWidth(int id,AppWidgetProviderInfo info,int outerWidth){
    if(prefs.contains("widgetHeight:"+id))return prefs.getInt("widgetHeight:"+id,160);
    android.graphics.Rect padding=AppWidgetHostView.getDefaultPaddingForWidget(activity,info.provider,null);
    float density=activity.getResources().getDisplayMetrics().density;
    int contentWidth=Math.max(1,outerWidth-padding.left-padding.right);
    float scale=info.minWidth>0?Math.max(1f,contentWidth/(float)info.minWidth):1f;
    return Math.max(120,Math.min(1200,Math.round((info.minHeight*scale+padding.top+padding.bottom)/density)));
  }
  void resize(int id){AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);if(info==null)return;
    LinearLayout box=new LinearLayout(activity);box.setOrientation(1);box.setPadding(dp(24),dp(8),dp(24),0);
    TextView label=new TextView(activity);SeekBar slider=new SeekBar(activity);
    int minimum=48,maximum=Math.max(1200,Math.round(activity.getResources().getDisplayMetrics().heightPixels/activity.getResources().getDisplayMetrics().density)*2);
    maximum=Math.max(maximum,height(id,info));slider.setMax(maximum-minimum);slider.setProgress(Math.max(0,height(id,info)-minimum));
    label.setText("Height: "+height(id,info)+" dp"+(prefs.contains("widgetHeight:"+id)?"":" (automatic)"));box.addView(label);box.addView(slider);
    slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int value,boolean user){label.setText("Height: "+(minimum+value)+" dp");}});
    new AlertDialog.Builder(activity).setTitle("Widget height").setView(box)
      .setPositiveButton("Save",(d,w)->{prefs.edit().putInt("widgetHeight:"+id,minimum+slider.getProgress()).apply();render();})
      .setNeutralButton("Automatic",(d,w)->{prefs.edit().remove("widgetHeight:"+id).apply();render();})
      .setNegativeButton("Cancel",null).show();
  }
  void render(){container.removeAllViews();for(int id:ids()){
    AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);
    if(info==null){TextView missing=new TextView(activity);missing.setText("Widget setup incomplete · tap to fix");missing.setTextColor(0xFFCBC2C5);missing.setPadding(0,dp(12),0,dp(12));missing.setOnClickListener(v->edit(id));container.addView(missing);continue;}
    try{
      AppWidgetHostView view=host.createView(activity,id,info);
      LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,dp(height(id,info)));params.bottomMargin=dp(12);container.addView(view,params);
      view.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l<=0||b-t<=0)return;int desired=dp(heightForWidth(id,info,r-l));if(view.getLayoutParams().height!=desired){view.getLayoutParams().height=desired;view.requestLayout();return;}if(r-l==or-ol&&b-t==ob-ot)return;float density=activity.getResources().getDisplayMetrics().density;int width=Math.max(1,Math.round((r-l)/density)),height=Math.max(1,Math.round((b-t)/density));view.updateAppWidgetSize(null,width,height,width,height);});
    }catch(RuntimeException e){message("A widget could not be displayed. Manage it in Home widgets.");}
  }container.setVisibility(container.getChildCount()==0?View.GONE:View.VISIBLE);}
}
