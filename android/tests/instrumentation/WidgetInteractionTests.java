package com.tobyyu.arlecchinowallpaper;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class WidgetInteractionTests extends Instrumentation {
  Activity activity;WidgetHostView view;AtomicInteger opens=new AtomicInteger(),taps=new AtomicInteger();long down;
  void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
  void touch(int action,float x,float y){runOnMainSync(()->{long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)down=now;MotionEvent e=MotionEvent.obtain(down,now,action,x,y,0);view.dispatchTouchEvent(e);e.recycle();});}
  void waitHold(){SystemClock.sleep(ViewConfiguration.getLongPressTimeout()+150);waitForIdleSync();}
  @Override public void onCreate(Bundle args){super.onCreate(args);start();}
  @Override public void onStart(){Bundle result=new Bundle();try{
    activity=startActivitySync(new Intent(getTargetContext(),HomeActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    runOnMainSync(()->{
      WidgetGrid grid=new WidgetGrid(activity);View first=new View(activity),second=new View(activity),wide=new View(activity),last=new View(activity);
      grid.addTile(first,1);grid.addTile(second,1);grid.addTile(wide,2);grid.addTile(last,1);
      for(int width:new int[]{400,700}){
        grid.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));grid.layout(0,0,width,grid.getMeasuredHeight());
        int cell=(width-grid.gap)/2;
        check(first.getWidth()==cell&&first.getHeight()==cell,"First tile is not square");
        check(first.getTop()==second.getTop()&&second.getLeft()==cell+grid.gap,"Two squares do not share a row");
        check(wide.getWidth()==width&&wide.getHeight()==cell&&wide.getTop()==cell+grid.gap,"Rectangle does not span one row");
        check(last.getTop()==2*(cell+grid.gap)&&last.getWidth()==cell,"Odd square expanded or overlapped");
        check(grid.getMeasuredHeight()==3*cell+2*grid.gap,"Grid vertical extent wrong");
      }
    });
    runOnMainSync(()->{view=new WidgetHostView(activity,opens::incrementAndGet);TextView child=new TextView(activity);child.setText("Clickable widget fixture");child.setOnClickListener(v->taps.incrementAndGet());view.addView(child,new android.widget.FrameLayout.LayoutParams(-1,-1));activity.addContentView(view,new android.view.ViewGroup.LayoutParams(400,400));});waitForIdleSync();
    runOnMainSync(()->{view.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY));view.layout(0,0,400,400);});
    touch(MotionEvent.ACTION_DOWN,50,50);touch(MotionEvent.ACTION_UP,50,50);waitForIdleSync();check(taps.get()==1&&opens.get()==0,"Ordinary widget tap changed taps="+taps.get()+" opens="+opens.get()+" child="+view.getChildAt(0).getWidth()+"x"+view.getChildAt(0).getHeight());
    touch(MotionEvent.ACTION_DOWN,50,50);waitHold();touch(MotionEvent.ACTION_UP,50,50);waitForIdleSync();check(opens.get()==1&&taps.get()==1,"Hold must open options once without activating child");
    touch(MotionEvent.ACTION_DOWN,50,50);touch(MotionEvent.ACTION_MOVE,250,250);waitHold();touch(MotionEvent.ACTION_UP,250,250);check(opens.get()==1,"Scrolling opened widget options");
    touch(MotionEvent.ACTION_DOWN,50,50);touch(MotionEvent.ACTION_CANCEL,50,50);waitHold();check(opens.get()==1,"Canceled touch opened options");
    runOnMainSync(()->view.performLongClick());check(opens.get()==2,"Accessibility long-click missing");
    result.putString("stream","PASS: two square/one rectangle rows at phone/tablet widths, odd-row placement; hold over clickable widget child opens options once without a tap; normal taps preserved; movement/cancel suppress menu; accessibility long-click\n");finish(Activity.RESULT_OK,result);
  }catch(Throwable e){result.putString("stream","FAIL: "+e);finish(Activity.RESULT_CANCELED,result);}finally{if(view!=null)runOnMainSync(()->((android.view.ViewGroup)view.getParent()).removeView(view));}}
}
