package com.livingschool.os;

import android.os.Handler;
import android.os.Looper;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Uses the same HTTP /tablet-sim protocol as the working ELEGOO tablet page. */
public final class Esp32WebControl {
    public interface Listener { void state(String message, boolean connected); }
    public interface GyroListener { void sample(org.json.JSONObject sample); }
    private static final String BASE = "http://192.0.2.19";
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService telemetryIo = Executors.newSingleThreadExecutor();
    private volatile boolean connected;
    private volatile boolean closed;
    public Esp32WebControl(Listener l) { listener=l; }
    public void check() { enqueue(0,0,true); }
    public boolean connected() { return connected&&!closed; }
    public void sendDirection(int direction,int speed){if(direction<1||direction>9||speed<0||speed>255||(direction==9&&speed!=0))return;enqueue(direction,speed,false);}
    public void readGyro(GyroListener callback){if(closed)return;try{telemetryIo.execute(()->{HttpURLConnection c=null;try{c=(HttpURLConnection)new URL(BASE+"/gyro").openConnection();c.setConnectTimeout(1200);c.setReadTimeout(1200);c.setUseCaches(false);if(c.getResponseCode()!=200)throw new IllegalStateException("HTTP "+c.getResponseCode());java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();byte[] chunk=new byte[256];int n;while((n=c.getInputStream().read(chunk))>0)b.write(chunk,0,n);org.json.JSONObject j=new org.json.JSONObject(new String(b.toByteArray(),java.nio.charset.StandardCharsets.UTF_8));main.post(()->callback.sample(j));}catch(Exception e){main.post(()->callback.sample(null));}finally{if(c!=null)c.disconnect();}});}catch(Exception ignored){}}
    public void send(float left,float right) {
        float l=clamp(left), r=clamp(right);
        int d=direction(l,r), s=d==9?0:Math.max(1,Math.min(255,Math.round(Math.max(Math.abs(l),Math.abs(r))*255f)));
        enqueue(d,s,false);
    }
    /** Mirrors the /tablet page's Gamepad API mapping, without smoothing or wheel remapping. */
    public void sendGamepad(float r2,float l2,float axisX) {
        float throttle=clamp(r2)-clamp(l2), steer=Math.abs(axisX)<.15f?0f:clamp(axisX);
        int d=0,s=0;
        if(throttle>.04f){d=steer<0?5:steer>0?7:1;s=Math.round(Math.min(1f,throttle)*255f);}
        else if(throttle<-.04f){d=steer<0?6:steer>0?8:2;s=Math.round(Math.min(1f,-throttle)*255f);}
        else if(steer!=0f){d=steer<0?3:4;s=Math.round(Math.abs(steer)*255f);}
        else d=9;
        enqueue(d,s,false);
    }
    private int direction(float l,float r) {
        float throttle=(l+r)*.5f, steer=(l-r)*.5f;
        if(Math.max(Math.abs(l),Math.abs(r))<.015f)return 9;
        if(Math.abs(throttle)<.04f)return steer>=0?4:3;
        if(throttle>0)return steer<-.04f?5:steer>.04f?7:1;
        return steer<-.04f?6:steer>.04f?8:2;
    }
    private float clamp(float x){return Math.max(-1f,Math.min(1f,x));}
    private void enqueue(int d,int s,boolean healthOnly){if(closed)return;try{io.execute(()->request(d,s,healthOnly));}catch(Exception ignored){}}
    private void request(int d,int s,boolean healthOnly){HttpURLConnection c=null;try{
        String path=healthOnly?"/tablet-health":"/tablet-sim?d="+d+"&s="+s+"&t="+System.currentTimeMillis();
        c=(HttpURLConnection)new URL(BASE+path).openConnection();c.setRequestMethod("GET");c.setConnectTimeout(1800);c.setReadTimeout(1800);c.setUseCaches(false);
        int status=c.getResponseCode();if(status<200||status>=300)throw new IllegalStateException("HTTP "+status);
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();byte[] chunk=new byte[512];int n;while((n=c.getInputStream().read(chunk))>0)bytes.write(chunk,0,n);
        String body=new String(bytes.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);
        if(!healthOnly&&!body.contains("\"forwarded\":true"))throw new IllegalStateException("ESP did not forward command");
        connected=true;main.post(()->listener.state("ESP HTTP connected"+(healthOnly?"":" · command forwarded"),true));
    }catch(Exception e){connected=false;main.post(()->{listener.state("ESP HTTP unavailable: "+e.getMessage(),false);main.postDelayed(this::check,1200);});}finally{if(c!=null)c.disconnect();}}
    public void close(){closed=true;connected=false;io.shutdownNow();telemetryIo.shutdownNow();}
}
