package com.livingschool.os;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
/** Resolution-independent microphone control, including a mute slash. */
public final class MicButton extends View {
 private boolean muted;private final Paint p=new Paint(3);
 public MicButton(Context c){super(c);setClickable(true);setFocusable(true);setBackground(new GlassDrawable(getResources().getDisplayMetrics().density));}
 public void setMuted(boolean value){muted=value;setContentDescription(value?"Unmute microphone":"Mute microphone");invalidate();}
 protected void onDraw(Canvas c){super.onDraw(c);float s=Math.min(getWidth(),getHeight())/48f;c.save();c.scale(s,s);p.setStyle(Paint.Style.FILL);p.setColor(muted?0xffa5afb9:0xfff3f8fc);c.drawRoundRect(new RectF(20,9,28,28),4,4,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);p.setStrokeCap(Paint.Cap.ROUND);c.drawArc(new RectF(15,17,33,33),0,180,false,p);c.drawLine(24,33,24,39,p);c.drawLine(19,39,29,39,p);if(muted)c.drawLine(11,10,37,38,p);c.restore();}
}
