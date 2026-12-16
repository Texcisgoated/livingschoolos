package com.livingschool.os;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.YuvImage;
import android.hardware.Camera;
import android.view.Surface;
import android.view.WindowManager;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.pose.Pose;
import com.google.mlkit.vision.pose.PoseDetection;
import com.google.mlkit.vision.pose.PoseDetector;
import com.google.mlkit.vision.pose.PoseLandmark;
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Low-rate rear-camera labels for supervised robot mode. It never issues actuator commands. */
@SuppressWarnings("deprecation")
public final class TabletVision implements Camera.PreviewCallback {
    public static final class Label {
        public final String text; public final float confidence;
        Label(String t,float c){text=t;confidence=c;}
    }
    public static final class PersonPose {
        public final float centerX,confidence,bodyCenterY,bodyCoverage; public final long atMs;
        PersonPose(float x,float c,float y,float coverage,long at){centerX=x;confidence=c;bodyCenterY=y;bodyCoverage=coverage;atMs=at;}
    }
    public interface Listener { void status(String message,boolean ready); void labels(List<Label> labels,long atMs); default void person(PersonPose pose,long atMs){} default void preview(Bitmap bitmap,PersonPose pose){} }
    private final Context context; private final Listener listener; private final AtomicBoolean busy=new AtomicBoolean(false),previewBusy=new AtomicBoolean(false); private final ExecutorService previewWorker=Executors.newSingleThreadExecutor();
    private Camera camera; private SurfaceTexture surface; private ImageLabeler labeler; private PoseDetector poseDetector; private boolean trackPerson; private int width,height,rotation; private volatile long lastFrameAt,lastPreviewAt; private long lastInferenceAt,lastPoseAt; private volatile PersonPose latestPreviewPose; private volatile boolean running; private byte[] previousLuma; private volatile long lowMotionSinceMs;
    public TabletVision(Context c,Listener l){context=c.getApplicationContext();listener=l;}
    public synchronized void start(){start(false);}
    public synchronized void start(boolean followPerson){if(running)return;trackPerson=followPerson;running=true;new Thread(this::open,"tablet-vision-camera").start();}
    private void open(){try{
        int id=-1;Camera.CameraInfo info=new Camera.CameraInfo();
        int wanted=trackPerson?Camera.CameraInfo.CAMERA_FACING_FRONT:Camera.CameraInfo.CAMERA_FACING_BACK;
        for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.CameraInfo x=new Camera.CameraInfo();Camera.getCameraInfo(i,x);if(x.facing==wanted){id=i;info=x;break;}}
        if(id<0)throw new IllegalStateException(trackPerson?"No front camera available":"No rear camera available");
        Camera c=Camera.open(id);synchronized(this){if(!running){c.release();return;}camera=c;}Camera.Parameters p=c.getParameters();p.setPreviewFormat(ImageFormat.NV21);
        Camera.Size selected=null;for(Camera.Size z:p.getSupportedPreviewSizes()){if(z.width<=640&&z.height<=480&&(selected==null||z.width*z.height>selected.width*selected.height))selected=z;}
        if(selected==null)selected=p.getPreviewSize();p.setPreviewSize(selected.width,selected.height);width=selected.width;height=selected.height;c.setParameters(p);
        int display=((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();int degrees=display==Surface.ROTATION_90?90:display==Surface.ROTATION_180?180:display==Surface.ROTATION_270?270:0;
        rotation=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT?(info.orientation+degrees)%360:(info.orientation-degrees+360)%360;c.setDisplayOrientation(rotation);surface=new SurfaceTexture(0);c.setPreviewTexture(surface);
        labeler=ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.45f).build());
        if(trackPerson){PoseDetectorOptions options=new PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build();poseDetector=PoseDetection.getClient(options);}
        int bytes=width*height*ImageFormat.getBitsPerPixel(ImageFormat.NV21)/8;for(int i=0;i<3;i++)c.addCallbackBuffer(new byte[bytes]);c.setPreviewCallbackWithBuffer(this);camera=c;c.startPreview();listener.status("Rear camera ready · on-device labels",true);
    }catch(Exception e){running=false;listener.status("Camera unavailable: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()),false);stop();}}
    @Override public void onPreviewFrame(byte[] data,Camera source){
        if(data==null||!running)return;
        long now=android.os.SystemClock.elapsedRealtime();trackFrameMotion(data,now);
        if(trackPerson&&now-lastPreviewAt>=100&&previewBusy.compareAndSet(false,true)){
            lastPreviewAt=now;byte[] previewFrame=data.clone();PersonPose target=latestPreviewPose;
            try{previewWorker.execute(()->{try{Bitmap bitmap=makePreview(previewFrame,target);if(bitmap!=null&&running)listener.preview(bitmap,target);}finally{previewBusy.set(false);}});}catch(java.util.concurrent.RejectedExecutionException e){previewBusy.set(false);}
        }
        if(poseDetector!=null&&now-lastPoseAt>=140&&busy.compareAndSet(false,true)){
            lastPoseAt=now;byte[] frame=data.clone();source.addCallbackBuffer(data);
            InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);
            poseDetector.process(image).addOnSuccessListener(pose->{if(!running||camera!=source)return;long at=android.os.SystemClock.elapsedRealtime();PersonPose person=toPersonPose(pose,at);latestPreviewPose=person;lastFrameAt=at;android.util.Log.d("RobotVision","front body pose="+(person!=null));listener.person(person,at);})
                .addOnFailureListener(e->{latestPreviewPose=null;listener.person(null,android.os.SystemClock.elapsedRealtime());listener.status("Body tracking failed",false);})
                .addOnCompleteListener(t->busy.set(false));
            return;
        }
        if(!trackPerson&&now-lastInferenceAt>=1100&&busy.compareAndSet(false,true)){
            lastInferenceAt=now;byte[] frame=data.clone();source.addCallbackBuffer(data);
            InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);
            labeler.process(image).addOnSuccessListener(found->{List<Label> out=new ArrayList<>();for(ImageLabel x:found)out.add(new Label(x.getText(),x.getConfidence()));lastFrameAt=android.os.SystemClock.elapsedRealtime();listener.labels(out,lastFrameAt);})
                .addOnFailureListener(e->listener.status("Vision inference failed",false)).addOnCompleteListener(t->busy.set(false));
            return;
        }
        try{source.addCallbackBuffer(data);}catch(Exception ignored){}
    }
    /** Follows torso and leg landmarks; face landmarks never determine the target position. */
    private PersonPose toPersonPose(Pose pose,long at){int[] types={PoseLandmark.LEFT_SHOULDER,PoseLandmark.RIGHT_SHOULDER,PoseLandmark.LEFT_HIP,PoseLandmark.RIGHT_HIP,PoseLandmark.LEFT_KNEE,PoseLandmark.RIGHT_KNEE,PoseLandmark.LEFT_ANKLE,PoseLandmark.RIGHT_ANKLE};float sx=0,sy=0,sw=0,conf=0,minY=1f,maxY=0f;int count=0;for(int type:types){PoseLandmark point=pose.getPoseLandmark(type);if(point==null||point.getInFrameLikelihood()<.35f)continue;float weight=type==PoseLandmark.LEFT_HIP||type==PoseLandmark.RIGHT_HIP?1.4f:type==PoseLandmark.LEFT_SHOULDER||type==PoseLandmark.RIGHT_SHOULDER?1.2f:.7f;sx+=point.getPosition().x*weight;sy+=point.getPosition().y*weight;sw+=weight;conf+=point.getInFrameLikelihood();count++;minY=Math.min(minY,point.getPosition().y);maxY=Math.max(maxY,point.getPosition().y);}if(count<2||sw==0)return null;float ow=(rotation==90||rotation==270)?height:width,oh=(rotation==90||rotation==270)?width:height;float x=sx/sw,y=sy/sw;return new PersonPose(Math.max(0f,Math.min(1f,x/ow)),conf/count,Math.max(0f,Math.min(1f,y/oh)),Math.max(0f,Math.min(1f,(maxY-minY)/oh)),at);}
    private Bitmap makePreview(byte[] data,PersonPose person){try{YuvImage yuv=new YuvImage(data,ImageFormat.NV21,width,height,null);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();if(!yuv.compressToJpeg(new Rect(0,0,width,height),42,out))return null;BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=2;options.inPreferredConfig=Bitmap.Config.RGB_565;Bitmap raw=BitmapFactory.decodeByteArray(out.toByteArray(),0,out.size(),options);if(raw==null)return null;Matrix matrix=new Matrix();matrix.postRotate(rotation);Bitmap image=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),matrix,true);if(image!=raw)raw.recycle();if(person!=null){Canvas canvas=new Canvas(image);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.GREEN);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2,image.getWidth()/100f));float x=person.centerX*image.getWidth(),y=person.bodyCenterY*image.getHeight();canvas.drawCircle(x,y,Math.max(6,image.getWidth()*.04f),paint);canvas.drawLine(x,0,x,image.getHeight(),paint);}return image;}catch(Exception e){return null;}}
    /** Compares a small luma grid on every preview frame; no images leave the tablet. */
    private void trackFrameMotion(byte[] data,long now){int cols=16,rows=12,count=cols*rows;byte[] prev=previousLuma;if(prev==null){previousLuma=new byte[count];sampleGrid(data,previousLuma,cols,rows);lowMotionSinceMs=now;return;}int changed=0,i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);int luma=data[y*width+x]&255;int old=prev[i]&255;if(Math.abs(luma-old)>=14)changed++;prev[i]=(byte)luma;i++;}}if(changed>=count/30)lowMotionSinceMs=now;}
    private void sampleGrid(byte[] data,byte[] out,int cols,int rows){int i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);out[i++]=data[y*width+x];}}}
    public boolean sceneStaticFor(long now,long durationMs){long since=lowMotionSinceMs;return running&&since>0&&now-since>=durationMs;}
    public boolean fresh(long now){return running&&lastFrameAt>0&&now-lastFrameAt<=3500;}
    public boolean running(){return running;}
    public synchronized void stop(){running=false;Camera c=camera;camera=null;if(c!=null){try{c.setPreviewCallbackWithBuffer(null);c.stopPreview();}catch(Exception ignored){}try{c.release();}catch(Exception ignored){}}if(surface!=null){try{surface.release();}catch(Exception ignored){}surface=null;}if(labeler!=null){try{labeler.close();}catch(Exception ignored){}labeler=null;}if(poseDetector!=null){try{poseDetector.close();}catch(Exception ignored){}poseDetector=null;}previewWorker.shutdownNow();lastFrameAt=lastPreviewAt=0;latestPreviewPose=null;previousLuma=null;lowMotionSinceMs=0;trackPerson=false;}
}
