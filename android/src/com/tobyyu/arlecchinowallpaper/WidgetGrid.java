package com.tobyyu.arlecchinowallpaper;
import android.appwidget.*;
import android.content.Context;
import android.graphics.Rect;
import android.view.*;

/** Two square cells per row; rectangles span both. Oversized provider content scales to fit. */
final class WidgetGrid extends ViewGroup {
  static final class Params extends ViewGroup.LayoutParams {
    final int span;int x,y;
    Params(int span){super(MATCH_PARENT,WRAP_CONTENT);this.span=span;}
  }
  final int gap;
  WidgetGrid(Context context){super(context);gap=Math.round(12*getResources().getDisplayMetrics().density);}
  void addTile(View view,int span){addView(view,new Params(span));}
  @Override protected void onMeasure(int widthSpec,int heightSpec){
    int width=MeasureSpec.getSize(widthSpec),cell=Math.max(1,(width-gap)/2),column=0,y=0;boolean any=false;
    for(int i=0;i<getChildCount();i++){
      View child=getChildAt(i);if(child.getVisibility()==GONE)continue;
      Params p=(Params)child.getLayoutParams();if(p.span==2&&column==1){y+=cell+gap;column=0;}
      int tileWidth=p.span==2?width:cell;p.x=column*(cell+gap);p.y=y;
      int minWidth=tileWidth,minHeight=cell;
      if(child instanceof AppWidgetHostView){AppWidgetProviderInfo info=((AppWidgetHostView)child).getAppWidgetInfo();if(info!=null){Rect pad=AppWidgetHostView.getDefaultPaddingForWidget(getContext(),info.provider,null);minWidth=Math.max(minWidth,info.minWidth+pad.left+pad.right);minHeight=Math.max(minHeight,info.minHeight+pad.top+pad.bottom);}}
      float scale=Math.min(1f,Math.min(tileWidth/(float)minWidth,cell/(float)minHeight));
      child.setPivotX(0);child.setPivotY(0);child.setScaleX(scale);child.setScaleY(scale);
      child.measure(MeasureSpec.makeMeasureSpec(Math.round(tileWidth/scale),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(cell/scale),MeasureSpec.EXACTLY));
      any=true;if(p.span==2||column==1){y+=cell+gap;column=0;}else column=1;
    }
    int height=any?(column==1?y+cell:y-gap):0;
    setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(height,heightSpec));
  }
  @Override protected void onLayout(boolean changed,int l,int t,int r,int b){for(int i=0;i<getChildCount();i++){View child=getChildAt(i);if(child.getVisibility()==GONE)continue;Params p=(Params)child.getLayoutParams();child.layout(p.x,p.y,p.x+child.getMeasuredWidth(),p.y+child.getMeasuredHeight());}}
}
