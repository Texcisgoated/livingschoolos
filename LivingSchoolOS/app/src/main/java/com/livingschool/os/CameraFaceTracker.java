package com.livingschool.os;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import java.util.List;

/** Local anonymous front-camera position tracking using the platform face detector. */
@SuppressWarnings("deprecation")
public final class CameraFaceTracker implements Camera.FaceDetectionListener {
    public interface Listener { void onFace(float x,float y,boolean present); default void unavailable() {} }
    private final Context context; private final Listener listener; private Camera camera; private SurfaceTexture surface; private long lastEmit; private int sensorOrientation; private boolean absenceConfirmed; private long previewEmit;
    public CameraFaceTracker(Context c,Listener l){context=c;listener=l;}
    public boolean start(){try{int id=-1;for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(i,info);if(info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT){id=i;sensorOrientation=info.orientation;break;}}if(id<0)return false;camera=Camera.open(id);surface=new SurfaceTexture(0);camera.setPreviewTexture(surface);camera.setFaceDetectionListener(this);camera.setPreviewCallback((data,c)->{long n=android.os.SystemClock.elapsedRealtime();if(absenceConfirmed&&n-previewEmit>=100){previewEmit=n;listener.onFace(0,0,false);}});camera.startPreview();if(camera.getParameters().getMaxNumDetectedFaces()<=0){stop();return false;}camera.setErrorCallback((error,c)->{stop();});camera.startFaceDetection();return true;}catch(Exception e){stop();return false;}}
    public void stop(){absenceConfirmed=false;if(camera!=null){try{camera.stopFaceDetection();}catch(Exception ignored){}try{camera.setPreviewCallback(null);camera.stopPreview();}catch(Exception ignored){}camera.release();camera=null;}if(surface!=null){surface.release();surface=null;}listener.unavailable();}
    @Override public void onFaceDetection(Camera.Face[] faces,Camera c){long now=System.currentTimeMillis();if(now-lastEmit<55)return;lastEmit=now;absenceConfirmed=faces==null||faces.length==0;if(absenceConfirmed){listener.onFace(0,0,false);return;}Camera.Face best=faces[0];long area=(long)(best.rect.right-best.rect.left)*(best.rect.bottom-best.rect.top);for(Camera.Face f:faces){long a=(long)(f.rect.right-f.rect.left)*(f.rect.bottom-f.rect.top);if(a>area){best=f;area=a;}}float x=best.rect.centerX()/1000f,y=best.rect.centerY()/1000f;
int rotation=((android.view.WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation()*90;
float[] gaze=InteractionPolicy.displayGaze(x,y,sensorOrientation,rotation);x=gaze[0];y=gaze[1];listener.onFace(Math.max(-1,Math.min(1,x)),Math.max(-1,Math.min(1,y)),true);}
}
