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

/** On-device tablet camera inference. Preview is rendered directly by the camera surface. */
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
    public interface Listener { void status(String message,boolean ready); void labels(List<Label> labels,long atMs); default void person(PersonPose pose,long atMs){} }
    private final Context context; private final Listener listener; private final AtomicBoolean busy=new AtomicBoolean(false);
    private Camera camera; private SurfaceTexture fallbackSurface,requestedPreviewSurface,currentPreviewSurface; private ImageLabeler labeler; private PoseDetector poseDetector; private boolean trackPerson; private int width,height,rotation; private volatile long lastFrameAt; private long lastInferenceAt,lastPoseAt; private volatile boolean running; private byte[] previousLuma; private volatile long lowMotionSinceMs; private long fpsWindowAt; private int fpsWindowFrames;
    public TabletVision(Context c,Listener l){context=c.getApplicationContext();listener=l;}
    public synchronized void start(){start(false);}
    public synchronized void start(boolean followPerson){if(running)return;trackPerson=followPerson;running=true;new Thread(this::open,"tablet-vision-camera").start();}
    private void open(){try{
        int id=-1;Camera.CameraInfo info=new Camera.CameraInfo();int wanted=trackPerson?Camera.CameraInfo.CAMERA_FACING_FRONT:Camera.CameraInfo.CAMERA_FACING_BACK;
        for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.CameraInfo x=new Camera.CameraInfo();Camera.getCameraInfo(i,x);if(x.facing==wanted){id=i;info=x;break;}}
        if(id<0)throw new IllegalStateException(trackPerson?"No front camera available":"No rear camera available");
        Camera c=Camera.open(id);synchronized(this){if(!running){c.release();return;}camera=c;}Camera.Parameters p=c.getParameters();p.setPreviewFormat(ImageFormat.NV21);
        Camera.Size selected=null;for(Camera.Size z:p.getSupportedPreviewSizes()){if(z.width<=640&&z.height<=480&&(selected==null||z.width*z.height>selected.width*selected.height))selected=z;}
        if(selected==null)selected=p.getPreviewSize();p.setPreviewSize(selected.width,selected.height);List<int[]> supportedFps=p.getSupportedPreviewFpsRange();int[] fps=chooseFpsRange(supportedFps);if(fps!=null){try{p.setPreviewFpsRange(fps[0],fps[1]);}catch(RuntimeException ignored){}}width=selected.width;height=selected.height;c.setParameters(p);int[] activeFps=new int[2];c.getParameters().getPreviewFpsRange(activeFps);
        int display=((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();int degrees=display==Surface.ROTATION_90?90:display==Surface.ROTATION_180?180:display==Surface.ROTATION_270?270:0;
        rotation=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT?(info.orientation+degrees)%360:(info.orientation-degrees+360)%360;c.setDisplayOrientation(rotation);
        fallbackSurface=new SurfaceTexture(0);currentPreviewSurface=requestedPreviewSurface==null?fallbackSurface:requestedPreviewSurface;c.setPreviewTexture(currentPreviewSurface);
        labeler=ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.45f).build());
        if(trackPerson){PoseDetectorOptions options=new PoseDetectorOptions.Builder().setDetectorMode(PoseDetectorOptions.STREAM_MODE).build();poseDetector=PoseDetection.getClient(options);}
        int bytes=width*height*ImageFormat.getBitsPerPixel(ImageFormat.NV21)/8;for(int i=0;i<3;i++)c.addCallbackBuffer(new byte[bytes]);c.setPreviewCallbackWithBuffer(this);camera=c;c.startPreview();StringBuilder available=new StringBuilder();if(supportedFps!=null)for(int[] range:supportedFps){if(available.length()>0)available.append(',');available.append(range[0]).append('-').append(range[1]);}android.util.Log.i("RobotVision","camera preview configured "+width+"x"+height+" fps selected="+activeFps[0]+"-"+activeFps[1]+" supported="+available);listener.status(trackPerson?"Front camera ready · 30 fps target preview, on-device body tracking":"Rear camera ready · on-device labels",true);
    }catch(Exception e){running=false;listener.status("Camera unavailable: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()),false);stop();}}
    private int[] chooseFpsRange(List<int[]> ranges){if(ranges==null||ranges.isEmpty())return null;int[] best=null;int score=Integer.MAX_VALUE;for(int[] range:ranges){if(range==null||range.length<2)continue;int s;if(range[0]==30000&&range[1]==30000)return range;if(range[0]<=30000&&range[1]>=30000)s=30000-range[0];else s=100000+Math.abs(range[1]-30000)+Math.abs(range[0]-30000);if(s<score){score=s;best=range;}}return best;}
    /** Rebind the live stream to the visible TextureView without restarting tracking. */
    public synchronized void setPreviewSurface(SurfaceTexture preview){requestedPreviewSurface=preview;Camera c=camera;if(c==null||!running)return;SurfaceTexture desired=preview==null?fallbackSurface:preview;if(desired==currentPreviewSurface)return;try{c.stopPreview();c.setPreviewTexture(desired);currentPreviewSurface=desired;c.startPreview();}catch(Exception e){android.util.Log.e("RobotVision","preview surface bind failed",e);}}
    @Override public void onPreviewFrame(byte[] data,Camera source){
        if(data==null||!running)return;long now=android.os.SystemClock.elapsedRealtime();trackFrameMotion(data,now);
        if(fpsWindowAt==0)fpsWindowAt=now;fpsWindowFrames++;if(now-fpsWindowAt>=5000){android.util.Log.i("RobotVision","camera callback rate="+Math.round(fpsWindowFrames*1000f/(now-fpsWindowAt))+" fps");fpsWindowAt=now;fpsWindowFrames=0;}
        // Limit pose submissions to 30 Hz and drop frames during in-flight inference.
        if(poseDetector!=null&&now-lastPoseAt>=33&&busy.compareAndSet(false,true)){
            lastPoseAt=now;byte[] frame=data.clone();source.addCallbackBuffer(data);InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);
            poseDetector.process(image).addOnSuccessListener(pose->{if(!running||camera!=source)return;long at=android.os.SystemClock.elapsedRealtime();PersonPose person=toPersonPose(pose,at);lastFrameAt=at;android.util.Log.d("RobotVision","front body pose="+(person!=null));listener.person(person,at);})
                .addOnFailureListener(e->{listener.person(null,android.os.SystemClock.elapsedRealtime());listener.status("Body tracking failed",false);}).addOnCompleteListener(t->busy.set(false));return;
        }
        if(!trackPerson&&now-lastInferenceAt>=1100&&busy.compareAndSet(false,true)){
            lastInferenceAt=now;byte[] frame=data.clone();source.addCallbackBuffer(data);InputImage image=InputImage.fromByteArray(frame,width,height,rotation,ImageFormat.NV21);
            labeler.process(image).addOnSuccessListener(found->{List<Label> out=new ArrayList<>();for(ImageLabel x:found)out.add(new Label(x.getText(),x.getConfidence()));lastFrameAt=android.os.SystemClock.elapsedRealtime();listener.labels(out,lastFrameAt);})
                .addOnFailureListener(e->listener.status("Vision inference failed",false)).addOnCompleteListener(t->busy.set(false));return;
        }
        try{source.addCallbackBuffer(data);}catch(Exception ignored){}
    }
    /** Follows torso and leg landmarks; face landmarks never determine the target position. */
    private PersonPose toPersonPose(Pose pose,long at){int[] types={PoseLandmark.LEFT_SHOULDER,PoseLandmark.RIGHT_SHOULDER,PoseLandmark.LEFT_HIP,PoseLandmark.RIGHT_HIP,PoseLandmark.LEFT_KNEE,PoseLandmark.RIGHT_KNEE,PoseLandmark.LEFT_ANKLE,PoseLandmark.RIGHT_ANKLE};float sx=0,sy=0,sw=0,conf=0,minY=1f,maxY=0f;int count=0;for(int type:types){PoseLandmark point=pose.getPoseLandmark(type);if(point==null||point.getInFrameLikelihood()<.35f)continue;float weight=type==PoseLandmark.LEFT_HIP||type==PoseLandmark.RIGHT_HIP?1.4f:type==PoseLandmark.LEFT_SHOULDER||type==PoseLandmark.RIGHT_SHOULDER?1.2f:.7f;sx+=point.getPosition().x*weight;sy+=point.getPosition().y*weight;sw+=weight;conf+=point.getInFrameLikelihood();count++;minY=Math.min(minY,point.getPosition().y);maxY=Math.max(maxY,point.getPosition().y);}if(count<2||sw==0)return null;float ow=(rotation==90||rotation==270)?height:width,oh=(rotation==90||rotation==270)?width:height;float x=sx/sw,y=sy/sw;return new PersonPose(Math.max(0f,Math.min(1f,x/ow)),conf/count,Math.max(0f,Math.min(1f,y/oh)),Math.max(0f,Math.min(1f,(maxY-minY)/oh)),at);}
    /** Compares a small luma grid on each frame; images remain on-device. */
    private void trackFrameMotion(byte[] data,long now){int cols=16,rows=12,count=cols*rows;byte[] prev=previousLuma;if(prev==null){previousLuma=new byte[count];sampleGrid(data,previousLuma,cols,rows);lowMotionSinceMs=now;return;}int changed=0,i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);int luma=data[y*width+x]&255;int old=prev[i]&255;if(Math.abs(luma-old)>=14)changed++;prev[i]=(byte)luma;i++;}}if(changed>=count/30)lowMotionSinceMs=now;}
    private void sampleGrid(byte[] data,byte[] out,int cols,int rows){int i=0;for(int gy=0;gy<rows;gy++){int y=Math.min(height-1,(gy*height+height/2)/rows);for(int gx=0;gx<cols;gx++){int x=Math.min(width-1,(gx*width+width/2)/cols);out[i++]=data[y*width+x];}}}
    public boolean sceneStaticFor(long now,long durationMs){long since=lowMotionSinceMs;return running&&since>0&&now-since>=durationMs;}
    public boolean fresh(long now){return running&&lastFrameAt>0&&now-lastFrameAt<=3500;}
    public boolean running(){return running;}
    public synchronized void stop(){running=false;Camera c=camera;camera=null;if(c!=null){try{c.setPreviewCallbackWithBuffer(null);c.stopPreview();}catch(Exception ignored){}try{c.release();}catch(Exception ignored){}}if(fallbackSurface!=null){try{fallbackSurface.release();}catch(Exception ignored){}fallbackSurface=null;}currentPreviewSurface=null;requestedPreviewSurface=null;if(labeler!=null){try{labeler.close();}catch(Exception ignored){}labeler=null;}if(poseDetector!=null){try{poseDetector.close();}catch(Exception ignored){}poseDetector=null;}lastFrameAt=0;previousLuma=null;lowMotionSinceMs=0;fpsWindowAt=0;fpsWindowFrames=0;trackPerson=false;}
}
