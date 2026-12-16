package com.livingschool.os;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Lightweight translucent glass treatment for the black robot stage. */
public final class GlassDrawable extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shell=new RectF(),inner=new RectF();
    private Shader body,rim,glint;
    private boolean pressed;
    private int opacity=255;
    private final float density; private int tint=0xff00c853;
    public GlassDrawable(float density){this.density=density;}
    public void setTintColor(int color){tint=color;onBoundsChange(getBounds());invalidateSelf();}
    private int shade(int alpha,float brightness){int red=(int)(((tint>>16)&255)*brightness),green=(int)(((tint>>8)&255)*brightness),blue=(int)((tint&255)*brightness);return (alpha<<24)|(red<<16)|(green<<8)|blue;}
    @Override protected void onBoundsChange(Rect b){
        float inset=2*density; shell.set(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset);
        inner.set(shell);inner.inset(1.1f*density,1.1f*density);
        float h=Math.max(1,shell.height());
        body=new LinearGradient(0,shell.top,0,shell.bottom,new int[]{shade(150,1f),shade(105,.8f),shade(85,.65f),shade(125,.95f)},new float[]{0,.35f,.70f,1},Shader.TileMode.CLAMP);
        rim=new LinearGradient(shell.left,shell.top,shell.right,shell.bottom,new int[]{0xc9f5ffff,0x4bcedce6,0x16485462,0x79c1d5e1},new float[]{0,.26f,.62f,1},Shader.TileMode.CLAMP);
        glint=new RadialGradient(shell.left+shell.width()*.24f,shell.top-h*.12f,Math.max(h,shell.width()*.7f),new int[]{0x55ffffff,0x08ffffff,0x00ffffff},new float[]{0,.55f,1},Shader.TileMode.CLAMP);
    }
    @Override public void draw(Canvas c){
        if(shell.isEmpty())return;
        float radius=shell.height()/2;
        paint.setAlpha(opacity);paint.setStyle(Paint.Style.FILL);paint.setShader(body);c.drawRoundRect(shell,radius,radius,paint);
        paint.setShader(glint);c.drawRoundRect(inner,radius,radius,paint);
        paint.setShader(rim);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density);c.drawRoundRect(shell,radius,radius,paint);
        paint.setShader(null);paint.setColor(0x16ffffff);paint.setAlpha(opacity*22/255);paint.setStrokeWidth(.6f*density);c.drawRoundRect(inner,radius,radius,paint);
        if(pressed){paint.setStyle(Paint.Style.FILL);paint.setColor(0x25ffffff);paint.setAlpha(opacity*37/255);c.drawRoundRect(shell,radius,radius,paint);}
        paint.setAlpha(255);paint.setStyle(Paint.Style.FILL);
    }
    @Override public boolean isStateful(){return true;}
    @Override protected boolean onStateChange(int[] states){boolean next=false;for(int value:states)if(value==android.R.attr.state_pressed||value==android.R.attr.state_focused)next=true;if(next==pressed)return false;pressed=next;invalidateSelf();return true;}
    @Override public void setAlpha(int value){opacity=value;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
