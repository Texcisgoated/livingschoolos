package com.livingschool.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Draws ML Kit body landmarks in the same normalized camera coordinates as the preview. */
public final class HumanSkeletonOverlay extends View {
    private final Paint outline=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bone=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint joint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hitbox=new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile TabletVision.PersonPose pose;
    private float density;

    public HumanSkeletonOverlay(Context context){super(context);density=getResources().getDisplayMetrics().density;setWillNotDraw(false);setLayerType(View.LAYER_TYPE_HARDWARE,null);outline.setStyle(Paint.Style.STROKE);outline.setStrokeWidth(6f*density);outline.setStrokeCap(Paint.Cap.ROUND);outline.setStrokeJoin(Paint.Join.ROUND);outline.setColor(0xcc06120a);bone.setStyle(Paint.Style.STROKE);bone.setStrokeWidth(3.2f*density);bone.setStrokeCap(Paint.Cap.ROUND);bone.setStrokeJoin(Paint.Join.ROUND);bone.setColor(0xff49ff78);joint.setStyle(Paint.Style.FILL);joint.setColor(0xfff4fff4);hitbox.setStyle(Paint.Style.STROKE);hitbox.setStrokeWidth(1.8f*density);hitbox.setColor(0xd9a6ffb5);}

    public void setPose(TabletVision.PersonPose value){pose=value;postInvalidateOnAnimation();}

    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);TabletVision.PersonPose p=pose;if(p==null||p.landmarkX==null)return;float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        // TextureView fills this view; normalized camera coordinates therefore align with its pixels.
        RectF box=new RectF(p.boxLeft*w,p.boxTop*h,p.boxRight*w,p.boxBottom*h);if(box.width()>4*density&&box.height()>8*density)canvas.drawRoundRect(box,8*density,8*density,hitbox);
        int[][] links={{0,1},{0,2},{2,4},{1,3},{3,5},{0,6},{1,7},{6,7},{6,8},{8,10},{10,12},{7,9},{9,11},{11,13}};
        for(int[] link:links)line(canvas,p,link[0],link[1],w,h);
        for(int i=0;i<p.landmarkVisible.length;i++)if(p.landmarkVisible[i]){float x=p.landmarkX[i]*w,y=p.landmarkY[i]*h;canvas.drawCircle(x,y,4.6f*density,outline);canvas.drawCircle(x,y,2.8f*density,joint);}
    }

    private void line(Canvas canvas,TabletVision.PersonPose p,int a,int b,float w,float h){if(a>=p.landmarkVisible.length||b>=p.landmarkVisible.length||!p.landmarkVisible[a]||!p.landmarkVisible[b])return;float x1=p.landmarkX[a]*w,y1=p.landmarkY[a]*h,x2=p.landmarkX[b]*w,y2=p.landmarkY[b]*h;canvas.drawLine(x1,y1,x2,y2,outline);canvas.drawLine(x1,y1,x2,y2,bone);}
}
