package com.tobyyu.arlecchinowallpaper;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

/** Detect holds even when a widget's RemoteViews child handles ordinary taps. */
final class WidgetHostView extends AppWidgetHostView {
  private final Runnable options;
  private final int slop;
  private float downX,downY;
  private long downTime;
  private boolean tracking,held;
  private final Runnable hold=this::showOptions;
  WidgetHostView(Context context,Runnable options){
    super(context);this.options=options;slop=ViewConfiguration.get(context).getScaledTouchSlop();
    setOnLongClickListener(v->{showOptions();return true;});
  }
  private void showOptions(){
    if(held)return;
    held=true;tracking=false;removeCallbacks(hold);
    MotionEvent cancel=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,downX,downY,0);
    super.dispatchTouchEvent(cancel);cancel.recycle();
    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    options.run();
  }
  @Override public boolean dispatchTouchEvent(MotionEvent event){
    int action=event.getActionMasked();
    if(action==MotionEvent.ACTION_DOWN){
      removeCallbacks(hold);held=false;tracking=true;downX=event.getX();downY=event.getY();downTime=event.getDownTime();
      postDelayed(hold,ViewConfiguration.getLongPressTimeout());
    }else if(action==MotionEvent.ACTION_MOVE && (Math.abs(event.getX()-downX)>slop||Math.abs(event.getY()-downY)>slop)){
      tracking=false;removeCallbacks(hold);
    }else if(action==MotionEvent.ACTION_POINTER_DOWN){tracking=false;removeCallbacks(hold);}
    boolean consume=held;
    if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){tracking=false;removeCallbacks(hold);}
    boolean handled=consume||super.dispatchTouchEvent(event);
    if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)held=false;
    return handled||tracking;
  }
  @Override protected void onDetachedFromWindow(){removeCallbacks(hold);tracking=false;held=false;super.onDetachedFromWindow();}
}
