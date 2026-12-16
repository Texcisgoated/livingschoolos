package com.livingschool.os;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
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

/** Low-rate rear-camera labels for supervised robot mode. It never issues actuator commands. */
@SuppressWarnings("deprecation")
public final class TabletVision implements Camera.PreviewCallback {
    public static final class Label {
        public final String text; public final float confidence;
        Label(String t,float c){text=t;confidence=c;}
    }
    public static final class PersonPose {
        public final float centerX,confidence; public final long atMs;
        PersonPose(float x,float c,long at){centerX=x;confidence=c;atMs=at;}
    }
    public interface Listener { void status(String message,boolean ready); void labels(List<Label> labels,long atMs); default void person(PersonPose pose,long atMs){} }
    private final Context context; private final Listener listener; private final AtomicBoolean busy=new AtomicBoolean(false);
    private Camera camera; private SurfaceTexture surface; private ImageLabeler labeler; private PoseDetector poseDetector; private boolean trackPerson; private int width,height,rotation; private volatile long lastFrameAt; private long lastInferenceAt,lastPoseAt; private volatile boolean running; private byte[] previousLuma; private volatile long lowMotionSinceMs;
    public TabletVision(Context c,Listener l){context=c.getApplicationContext();listener=l;}
    public synchronized void start(){start(false);}
    public synchronized void start(boolean followPerson){if(running)return;trackPerson=followPerson;running=true;new Thread(this::open,"tablet-vision-camera").start();}
    private void open(){try{
        int id=-1;Camera.CameraInfo info=new Camera.CameraInfo();
        for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.CameraInfo x=new Camera.CameraInfo();Camera.getCameraInfo(i,x);if(x.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;info=x;break;}}
        if(id<0)throw new IllegalStateException("No rear camera available");
        Camera c=Camera.open(id);synchronized(this){if(!running){c.release();return;}camera=c;}Camera.Parameters p=c.getParameters();p.setPreviewFormat(ImageFormat.NV21);
        Camera.Size selected=null;for(Camera.Size z:p.getSupportedPreviewSizes()){if(z.width<=640&&z.height<=480&&(selected==null||z.width*z.height>selected.width*selected.height))selected=z;}
        if(selected==null)selected=p.getPreviewSize();p.setPreviewSize(selected.width,selected.height);width=selected.width;height=selected.height;c.setParameters(p);
        int display=((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();int degrees=display==Surface.ROTATION_90?90:display==Surface.ROTATION_180?180:display==Surface.ROTATION_270?270:0;
        rotation=(info.orientation-degrees+360)%360;c.setDisplayOrientation(rotation);surface=new SurfaceTexture(0);c.setPreviewTexture(surface);
        labeler=ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.45f).build());
        if(trackPerson){PoseDetectorOptions options=new PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build();poseDetector=PoseDetection.getClient(options);}
        int bytes=width*height*ImageFormat.getBitsPerPixel(ImageFormat.NV21)/8;c.addCallbackBuffer(new byte[bytes]);c.setPreviewCallbackWithBuffer(this);camera=c;c.startPreview();listener.status("Rear camera ready · on-device labels",true);
    }catch(Exception e){running=false;listener.status("Camera unavailable: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()),false);stop();}}
    @Override public void onPreviewFrame(byte[] data,Camera source){if(data==null||!running)return;long now=android.os.SystemClock.elapsedRealtime();trackFrameMotion(data,now);if(poseDetector!=null&&now-lastPoseAt>=180&&busy.compareAndSet(false,true)){lastPoseAt=now;byte[] frame=data.clone();InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);poseDetector.process(image).addOnSuccessListener(pose->{if(!running||camera!=source)return;long at=now;PersonPose person=toPersonPose(pose,at);lastFrameAt=at;android.util.Log.d("RobotVision","pose="+(person!=null));listener.person(person,at);}).addOnFailureListener(e->{listener.person(null,android.os.SystemClock.elapsedRealtime());listener.status("Body tracking failed",false);}).addOnCompleteListener(t->{busy.set(false);Camera active=camera;if(running&&active==source)try{active.addCallbackBuffer(data);}catch(Exception ignored){}});}else if(!trackPerson&&now-lastInferenceAt>=1100&&busy.compareAndSet(false,true)){lastInferenceAt=now;byte[] frame=data.clone();InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);labeler.process(image).addOnSuccessListener(found->{List<Label> out=new ArrayList<>();for(ImageLabel x:found)out.add(new Label(x.getText(),x.getConfidence()));lastFrameAt=android.os.SystemClock.elapsedRealtime();listener.labels(out,lastFrameAt);}).addOnFailureListener(e->listener.status("Vision inference failed",false)).addOnCompleteListener(t->{busy.set(false);Camera active=camera;if(running&&active==source)try{active.addCallbackBuffer(data);}catch(Exception ignored){}});}else{try{source.addCallbackBuffer(data);}catch(Exception ignored){}}}
    private PersonPose toPersonPose(Pose pose,long at){PoseLandmark ls=pose.getPoseLandmark(PoseLandmark.LEFT_SHOULDER),rs=pose.getPoseLandmark(PoseLandmark.RIGHT_SHOULDER);if(ls==null||rs==null)return null;float confidence=(ls.getInFrameLikelihood()+rs.getInFrameLikelihood())*.5f;if(confidence<.45f)return null;float x=(ls.getPosition().x+rs.getPosition().x)*.5f;float orientedWidth=(rotation==90||rotation==270)?height:width;return new PersonPose(Math.max(0f,Math.min(1f,x/orientedWidth)),confidence,at);}
    /** Compares a small luma grid on every preview frame; no images leave the tablet. */
    private void trackFrameMotion(byte[] data,long now){int cols=16,rows=12,count=cols*rows;byte[] prev=previousLuma;if(prev==null){previousLuma=new byte[count];sampleGrid(data,previousLuma,cols,rows);lowMotionSinceMs=now;return;}int changed=0,i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);int luma=data[y*width+x]&255;int old=prev[i]&255;if(Math.abs(luma-old)>=14)changed++;prev[i]=(byte)luma;i++;}}if(changed>=count/30)lowMotionSinceMs=now;}
    private void sampleGrid(byte[] data,byte[] out,int cols,int rows){int i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);out[i++]=data[y*width+x];}}}
    public boolean sceneStaticFor(long now,long durationMs){long since=lowMotionSinceMs;return running&&since>0&&now-since>=durationMs;}
    public boolean fresh(long now){return running&&lastFrameAt>0&&now-lastFrameAt<=3500;}
    public boolean running(){return running;}
    public synchronized void stop(){running=false;Camera c=camera;camera=null;if(c!=null){try{c.setPreviewCallbackWithBuffer(null);c.stopPreview();}catch(Exception ignored){}try{c.release();}catch(Exception ignored){}}if(surface!=null){try{surface.release();}catch(Exception ignored){}surface=null;}if(labeler!=null){try{labeler.close();}catch(Exception ignored){}labeler=null;}if(poseDetector!=null){try{poseDetector.close();}catch(Exception ignored){}poseDetector=null;}lastFrameAt=0;previousLuma=null;lowMotionSinceMs=0;trackPerson=false;}
}
