package com.livingschool.os;

import java.util.Random;

/**
 * Independent, RoboEyes-inspired behavior controller for the textured Concept 03 rig.
 * This is an original implementation; it does not copy RoboEyes source code.
 */
public final class EyeAnimationController {
    public enum Mood { IDLE, GREETING, LISTENING, THINKING, SPEAKING, HAPPY, CURIOUS, PLAYFUL, SURPRISED, CONFUSED, SLEEP, DISCONNECTED }
    public static final class Frame {
        public float gazeX, gazeY, leftOpen=1, rightOpen=1, leftPupil=1, rightPupil=1;
        public float leftBrow, rightBrow, smile, curiosity;
    }
    private final Random random=new Random(); private final Frame frame=new Frame(); private Mood mood=Mood.IDLE;
    private float targetX,targetY,targetOpen=1,targetSmile=.15f; private long nextBlink,nextIdle,nextDouble; private boolean blinking;
    public EyeAnimationController(){long n=System.currentTimeMillis();nextBlink=n+2400;nextIdle=n+1200;nextDouble=n+9000;}
    public void setMood(Mood value){mood=value==null?Mood.IDLE:value; targetSmile=(mood==Mood.HAPPY||mood==Mood.GREETING||mood==Mood.PLAYFUL)?.55f:mood==Mood.CONFUSED?.03f:.15f;}
    public void setPosition(float x,float y){targetX=Math.max(-1,Math.min(1,x));targetY=Math.max(-1,Math.min(1,y));}
    public void setCuriosity(boolean enabled){frame.curiosity=enabled?1f:0f;}
    public void setAutoblinker(boolean enabled){if(!enabled){nextBlink=Long.MAX_VALUE;nextDouble=Long.MAX_VALUE;}else if(nextBlink==Long.MAX_VALUE)nextBlink=System.currentTimeMillis()+2400;}
    public void setIdleMode(boolean enabled){if(!enabled)nextIdle=Long.MAX_VALUE;else if(nextIdle==Long.MAX_VALUE)nextIdle=System.currentTimeMillis()+1200;}
    public void update(long now,float deltaSeconds){
        if(now>=nextIdle){targetX=(random.nextFloat()*2f-1f)*.34f;targetY=(random.nextFloat()*2f-1f)*.22f;nextIdle=now+1600+random.nextInt(2600);}
        if(now>=nextBlink&&!blinking){blinking=true;nextBlink=now+2600+random.nextInt(3300);}
        if(blinking){targetOpen-=deltaSeconds*7f;if(targetOpen<=0){targetOpen=0;blinking=false;nextDouble=now+120;}}
        else if(targetOpen<1){targetOpen=Math.min(1,targetOpen+deltaSeconds*7f);}
        if(now>=nextDouble&&mood!=Mood.SLEEP){blinking=true;nextDouble=now+9000+random.nextInt(9000);}
        if(mood==Mood.SLEEP)targetOpen=.05f;else if(mood==Mood.SURPRISED)targetOpen=1.12f;else if(mood==Mood.THINKING)targetOpen=.82f;
        float k=Math.min(1,deltaSeconds*7f);frame.gazeX+=(targetX-frame.gazeX)*k;frame.gazeY+=(targetY-frame.gazeY)*k;frame.leftOpen+=(targetOpen-frame.leftOpen)*k;frame.rightOpen+=(targetOpen-frame.rightOpen)*k;frame.smile+=(targetSmile-frame.smile)*k;
        frame.leftPupil+=(1f+(mood==Mood.SURPRISED?.12f:0)-frame.leftPupil)*k;frame.rightPupil+=(1f+(mood==Mood.SURPRISED?.12f:0)-frame.rightPupil)*k;
        float asym=mood==Mood.CURIOUS?.18f:mood==Mood.CONFUSED?-.12f:0;frame.leftBrow+=(asym-frame.leftBrow)*k;frame.rightBrow+=(-asym-frame.rightBrow)*k;
    }
    public Frame frame(){return frame;}
}
