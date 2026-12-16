package com.livingschool.os;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Serial, bounded voice maneuvers. Turns stop only after fresh gyro integration reaches target. */
public final class VoiceMovement {
    public interface Listener { void status(String text); void finished(); }
    private final Esp32WebControl esp;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean active;
    private int direction;
    private long started,lastFreshAt,lastPoll=-1;
    private float degrees,target;
    private Runnable tick;
    private static final int SPEED_TURN=179, SPEED_STRAIGHT=102;
    public VoiceMovement(Esp32WebControl control,Listener l){esp=control;listener=l;}
    public boolean start(String phrase){
        if(active||phrase==null)return false;
        String p=VoicePhrase.parse(phrase);
        if(p.equals("forward")){beginTimed(1,1500,"Moving forward at 40%");return true;}
        if(p.equals("back")){beginTimed(2,1500,"Moving backward at 40%");return true;}
        if(p.equals("right")){beginTurn(4,90,"Turning right 90°");return true;}
        if(p.equals("left")){beginTurn(3,90,"Turning left 90°");return true;}
        if(p.equals("around")){beginTurn(3,180,"Turning around 180°");return true;}
        if(p.equals("360")){beginTurn(3,360,"Turning 360°");return true;}
        return false;
    }
    private void beginTimed(int d,long duration,String message){active=true;direction=d;started=SystemClock.elapsedRealtime();listener.status(message);command();tick=()->{if(!active)return;if(SystemClock.elapsedRealtime()-started>=duration){finish("Voice move complete");return;}command();main.postDelayed(tick,250);};main.postDelayed(tick,250);}
    private void beginTurn(int d,float wanted,String message){active=true;direction=d;target=wanted;degrees=0;started=SystemClock.elapsedRealtime();lastFreshAt=started;lastPoll=-1;listener.status(message+" · gyro guided");command();scheduleTurn();}
    private void scheduleTurn(){tick=()->{if(!active)return;long now=SystemClock.elapsedRealtime();if(now-started>(target>=360?30000:target>=180?18000:12000)){finish("Turn stopped: gyro angle limit timeout");return;}if(now-lastFreshAt>1400){finish("Turn stopped: fresh gyro data lost");return;}command();esp.readGyro(j->{if(!active)return;long at=SystemClock.elapsedRealtime();if(j==null||!j.optBoolean("valid",false)||j.optLong("age_ms",9999)>600){if(at-lastFreshAt>1400)finish("Turn stopped: gyro data stale");return;}long poll=j.optLong("polls",-1);if(poll<0||poll==lastPoll)return;lastPoll=poll;float gz=(float)j.optDouble("gz",0);long dt=at-lastFreshAt;lastFreshAt=at;if(dt>0&&dt<600){float rate=Math.max(0f,Math.abs(gz)/131f-2.5f);degrees+=rate*dt/1000f;}if(degrees>=target){finish("Turn complete · "+Math.round(degrees)+"°");}else listener.status("Turning · "+Math.round(degrees)+"° / "+Math.round(target)+"° · 70%");});if(active)main.postDelayed(tick,200);};main.post(tick);}
    private void command(){if(esp!=null)esp.sendDirection(direction,direction==1||direction==2?SPEED_STRAIGHT:SPEED_TURN);}
    public void stop(String reason){if(active)finish(reason);}
    private void finish(String message){active=false;if(tick!=null)main.removeCallbacks(tick);if(esp!=null)esp.sendDirection(9,0);listener.status(message);listener.finished();}
}
