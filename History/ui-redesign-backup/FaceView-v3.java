package com.livingschool.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class FaceView extends View {
    private final Paint paint=new Paint(3);
    private final RectF rect=new RectF();
    private String expression="NEUTRAL";
    private float eyeX=0,eyeY=0,mouth=0,blink=1;
    private int eyeColor=Color.rgb(88,221,231);
    private int frameDelay=33;
    private long lastBlink=System.currentTimeMillis();
    private long blinkAt=System.currentTimeMillis()+2600;
    public FaceView(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
    public void expression(String e){expression=e;invalidate();}
    public String expression(){return expression;}
    public void color(int c){eyeColor=c;invalidate();}
    public void quality(String q){frameDelay="LOW".equals(q)?66:33;}
    public void eyeTarget(float x,float y){eyeX=Math.max(-1,Math.min(1,x));eyeY=Math.max(-1,Math.min(1,y));}
    public void amplitude(float a){mouth=Math.min(1,Math.max(0,a));}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight(),cx=w/2,cy=h/2,s=Math.min(w/700f,h/430f);canvas.drawColor(Color.rgb(7,19,30));
        paint.setStyle(Paint.Style.FILL);paint.setColor(Color.rgb(12,35,48));rect.set(cx-310*s,cy-175*s,cx+310*s,cy+175*s);canvas.drawRoundRect(rect,62*s,62*s,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*s);paint.setColor(Color.rgb(26,75,91));canvas.drawRoundRect(rect,62*s,62*s,paint);paint.setStyle(Paint.Style.FILL);
        long now=System.currentTimeMillis();if(now>=blinkAt){lastBlink=now;blinkAt=now+2600+(long)(Math.random()*2800);}float phase=(now-lastBlink)/180f;blink=phase<1?Math.max(.08f,Math.abs(phase-.5f)*2):1;
        float target="SLEEPING".equals(expression)?.12f:1f;float open=Math.min(blink,target);
        drawEye(canvas,cx-135*s,cy-30*s,s,open);drawEye(canvas,cx+135*s,cy-30*s,s,open);
        paint.setColor(eyeColor);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(7*s);paint.setStrokeCap(Paint.Cap.ROUND);
        float m="SPEAKING".equals(expression)?12*s+mouth*35*s:7*s;
        if("SAD".equals(expression)){rect.set(cx-82*s,cy+100*s,cx+82*s,cy+163*s);canvas.drawArc(rect,200,140,false,paint);}else if("HAPPY".equals(expression)){rect.set(cx-90*s,cy+80*s,cx+90*s,cy+155*s);canvas.drawArc(rect,20,140,false,paint);}else if("LISTENING".equals(expression)){canvas.drawCircle(cx,cy+105*s,14*s,paint);}else{rect.set(cx-70*s,cy+105*s-m,cx+70*s,cy+105*s+m);canvas.drawRoundRect(rect,20*s,20*s,paint);}paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(130,170,187));paint.setTextSize(12*s);paint.setTextAlign(Paint.Align.CENTER);canvas.drawText(expression,cx,cy+150*s,paint);
        if(getWindowVisibility()==VISIBLE&&getVisibility()==VISIBLE)postInvalidateDelayed(frameDelay);
    }
    private void drawEye(Canvas c,float x,float y,float s,float open){paint.setColor(Color.argb(36,88,221,231));rect.set(x-82*s,y-105*s*open,x+82*s,y+105*s*open);c.drawRoundRect(rect,55*s,55*s,paint);paint.setColor(eyeColor);rect.set(x-59*s,y-82*s*open,x+59*s,y+82*s*open);c.drawRoundRect(rect,45*s,45*s,paint);paint.setColor(Color.rgb(8,28,42));c.drawCircle(x+eyeX*22*s,y+eyeY*17*s,Math.max(5*s,26*s*open),paint);paint.setColor(Color.argb(170,240,255,255));c.drawCircle(x-15*s+eyeX*12*s,y-20*s*open,9*s*open,paint);}
}
