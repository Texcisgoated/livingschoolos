package com.livingschool.os;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
/** Three rounded menu strokes inside a circular glass surface. */
public final class GlassMenuButton extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public GlassMenuButton(Context context){super(context);setBackground(new GlassDrawable(getResources().getDisplayMetrics().density));setClickable(true);setFocusable(true);setContentDescription("Open settings and controls");}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);paint.setColor(0xffeef5fa);paint.setStrokeWidth(getWidth()*.037f);paint.setStrokeCap(Paint.Cap.ROUND);float x=getWidth()*.32f,right=getWidth()*.68f;for(int i=-1;i<=1;i++){float y=getHeight()*(.5f+i*.12f);canvas.drawLine(x,y,right,y,paint);}}
}
