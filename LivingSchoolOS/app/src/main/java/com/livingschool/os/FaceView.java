package com.livingschool.os;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import java.io.InputStream;

/** Textured character renderer using the approved Concept 03 artwork as its visual source. */
public class FaceView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG); private final Paint overlay=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path(); private Bitmap artwork; private String expression="IDLE"; private int frameDelay=16;
    private float gazeX,gazeY,targetX,targetY,mouth,targetMouth,intensity=1f; private long nextBlink,blinkStart,nextMicro,lastFrame;
    private final EyeAnimationController eyeController=new EyeAnimationController();
    private final float[] mesh=new float[50]; private final float[] baseMesh=new float[50];
    public FaceView(Context context){super(context);setLayerType(View.LAYER_TYPE_HARDWARE,null);try{InputStream in=context.getAssets().open("character_concept03.png");artwork=BitmapFactory.decodeStream(in);in.close();}catch(Exception ignored){}long n=System.currentTimeMillis();nextBlink=n+2400;nextMicro=n+700;setContentDescription("LivingSchoolOS illustrated character");}
    public void expression(String v){expression=v==null?"IDLE":v.toUpperCase();eyeController.setMood(toMood(expression));setContentDescription("Illustrated character, "+expression.toLowerCase());invalidate();}
    public String expression(){return expression;} public void color(int c){} public void quality(String v){frameDelay="LOW".equals(v)?33:16;} public void intensity(float v){intensity=Math.max(.4f,Math.min(1.2f,v));}
    public void eyeTarget(float x,float y){targetX=Math.max(-1,Math.min(1,x));targetY=Math.max(-1,Math.min(1,y));} public void amplitude(float v){targetMouth=Math.max(0,Math.min(1,v));} public void labMouth(float v){amplitude(v);invalidate();}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();long now=System.currentTimeMillis(); if(artwork==null){c.drawColor(Color.rgb(8,10,8));return;}
        float sx=w/artwork.getWidth(),sy=h/artwork.getHeight(),breath=(float)Math.sin(now/1450.0)*1.2f; buildMesh(w,h,breath);
        c.drawBitmapMesh(artwork,4,4,mesh,0,null,0,paint);
        float dt=lastFrame==0?.016f:Math.min(.05f,(now-lastFrame)/1000f);lastFrame=now;eyeController.update(now,dt);EyeAnimationController.Frame ef=eyeController.frame();gazeX=ef.gazeX;gazeY=ef.gazeY;mouth+=(targetMouth-mouth)*.18f;drawFacialRig(c,w,h,(ef.leftOpen+ef.rightOpen)*.5f,now);if(isShown())postInvalidateDelayed(frameDelay);
    }
    private EyeAnimationController.Mood toMood(String v){try{return EyeAnimationController.Mood.valueOf(v);}catch(Exception ignored){return EyeAnimationController.Mood.IDLE;}}
    private void buildMesh(float bw,float bh,float breath){float[] xs={0,bw*.25f,bw*.5f,bw*.75f,bw},ys={0,bh*.25f,bh*.5f,bh*.75f,bh};int k=0;long now=System.currentTimeMillis();for(int y=0;y<5;y++)for(int x=0;x<5;x++){float sway=(float)Math.sin((now/1700.0)+y*.7+x*.4)*.45f;mesh[k++]=xs[x]+sway;mesh[k++]=ys[y]+(y>0&&y<4?breath:0);}}
    private void drawFacialRig(Canvas c,float w,float h,float blink,long now){float sx=w/1340f,sy=h/800f;float cx=w*.50f,ey=h*.445f;float left=cx-w*.145f,right=cx+w*.145f;float open=blink;if("SURPRISED".equals(expression))open=1.10f;if("CONFUSED".equals(expression))open=.92f;if("LISTENING".equals(expression))open=.96f;
        // The painted eyes, brows and makeup remain the visual source of truth.
        // Mouth animation follows the painted smile, adding only a restrained jaw/lip opening for future audio envelopes.
        float jaw=("SPEAKING".equals(expression)?Math.max(.12f,mouth):mouth)*intensity;if("SURPRISED".equals(expression))jaw=.34f;
        // Audio/jaw envelope is retained for future transparent viseme layers; the painted lips stay clean.
    }
}
