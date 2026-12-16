package com.livingschool.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class FaceView extends View {
    private final Paint p = new Paint(3);
    private final RectF r = new RectF();
    private String expression = "IDLE";
    private int eyeColor = Color.WHITE, frameDelay = 33;
    private float gazeX, gazeY, targetX, targetY, mouth, targetMouth;
    private long nextGaze, nextBlink, blinkStart;

    public FaceView(Context context) {
        super(context);
        nextGaze = System.currentTimeMillis() + 900;
        nextBlink = System.currentTimeMillis() + 2100;
        setContentDescription("Robot face, idle");
    }
    public void expression(String value) {
        expression = "NEUTRAL".equals(value) ? "IDLE" : "SAD".equals(value) ? "CONFUSED" : value;
        setContentDescription("Robot face, " + expression.toLowerCase());
        invalidate();
    }
    public String expression() { return expression; }
    public void color(int color) { eyeColor = color; invalidate(); }
    public void quality(String value) { frameDelay = "LOW".equals(value) ? 66 : 33; }
    public void eyeTarget(float x, float y) { targetX = clamp(x); targetY = clamp(y); }
    public void amplitude(float value) { targetMouth = Math.max(0, Math.min(1, value)); }
    private float clamp(float v) { return Math.max(-1, Math.min(1, v)); }
    public void labMouth(float value) { targetMouth = Math.max(0, Math.min(1, value)); invalidate(); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), cx = w/2f, cy = h/2f;
        float s = Math.min(w/1024f, h/600f);
        p.setColor(Color.WHITE);
        c.drawRect(0, 0, w, h, p);
        long now = System.currentTimeMillis();
        if (now > nextGaze) {
            targetX = (float)(Math.random()*1.4-.7);
            targetY = (float)(Math.random()*.7-.35);
            nextGaze = now+900+(long)(Math.random()*2300);
        }
        if (now > nextBlink) { blinkStart=now; nextBlink=now+2400+(long)(Math.random()*3100); }
        gazeX += (targetX-gazeX)*.07f; gazeY += (targetY-gazeY)*.07f;
        mouth += (targetMouth-mouth)*.28f;
        float blink=1;
        long elapsed=now-blinkStart;
        if(elapsed>=0&&elapsed<190)blink=Math.max(.05f,Math.abs(elapsed-95)/95f);
        if("THINKING".equals(expression))blink=Math.min(blink,.72f);
        if("HAPPY".equals(expression))blink=Math.min(blink,.58f);
        if("CONFUSED".equals(expression))blink=Math.min(blink,.76f);
        if("OFFLINE".equals(expression))blink=Math.min(blink,.42f);
        drawEye(c,cx-162*s,cy-28*s,0,blink,s);
        drawEye(c,cx+162*s,cy-28*s,1,blink,s);
        p.setColor(eyeColor);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(7*s);
        float my=cy+134*s;
        if("HAPPY".equals(expression)){r.set(cx-74*s,my-40*s,cx+74*s,my+25*s);c.drawArc(r,25,130,false,p);}
        else if("CONFUSED".equals(expression))c.drawLine(cx-48*s,my+8*s,cx+48*s,my-4*s,p);
        else if("LISTENING".equals(expression)){p.setStyle(Paint.Style.FILL);c.drawCircle(cx,my,(7+mouth*22)*s,p);}
        else if("TRANSCRIBING".equals(expression)||"UNDERSTANDING".equals(expression)){
            p.setStyle(Paint.Style.FILL);float phase=(now/240)%3;
            for(int i=0;i<3;i++)c.drawCircle(cx+(i-1)*22*s,my,4*s,p);
        }
        else if("SPEAKING".equals(expression)){r.set(cx-46*s,my-(7+mouth*30)*s,cx+46*s,my+(7+mouth*30)*s);c.drawRoundRect(r,20*s,20*s,p);}
        else c.drawLine(cx-45*s,my,cx+45*s,my,p);
        p.setStyle(Paint.Style.FILL);
        if(isShown())postInvalidateDelayed(frameDelay);
    }
    private void drawEye(Canvas c,float x,float y,int index,float open,float s){
        float height=105*s*open;
        if("CONFUSED".equals(expression)&&index==1)height*=.68f;
        p.setColor(0x2234b8b3);r.set(x-91*s,y-height-9*s,x+91*s,y+height+9*s);c.drawRoundRect(r,75*s,75*s,p);
        p.setColor("OFFLINE".equals(expression)?0xff586667:eyeColor);
        r.set(x-75*s,y-height,x+75*s,y+height);c.drawRoundRect(r,64*s,64*s,p);
        if(open>.25f){p.setColor(0xff111b1e);c.drawCircle(x+gazeX*27*s,y+gazeY*22*s,24*s*open,p);
            p.setColor(0xaaffffff);c.drawCircle(x-22*s+gazeX*12*s,y-25*s*open,7*s*open,p);}
    }
}
