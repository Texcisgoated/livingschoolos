package com.livingschool.os;

/** Controller mapping for simulation only; returned outputs are normalized requests. */
public final class DualSenseInput {
    public static final class Output { public final float r2,l2,steering,left,right; public final boolean connected; Output(float r,float l,float s,float a,float b,boolean c){r2=r;l2=l;steering=s;left=a;right=b;connected=c;} }
    private float smoothR2,smoothL2,smoothSteer;
    public Output update(float r2,float l2,float steering,boolean connected,float deadZone,float smoothing){
        if(!connected)return new Output(0,0,0,0,0,false);r2=axis(r2,deadZone);l2=axis(l2,deadZone);steering=axis(steering,deadZone);float k=Math.max(.05f,Math.min(1,smoothing));smoothR2+=k*(r2-smoothR2);smoothL2+=k*(l2-smoothL2);smoothSteer+=k*(steering-smoothSteer);float throttle=smoothR2-smoothL2;float left=Math.max(-1f,Math.min(1f,throttle+smoothSteer*.5f));float right=Math.max(-1f,Math.min(1f,throttle-smoothSteer*.5f));return new Output(smoothR2,smoothL2,smoothSteer,left,right,true);
    }
    private float axis(float x,float dz){x=Math.max(-1,Math.min(1,x));if(Math.abs(x)<=dz)return 0;return Math.copySign((Math.abs(x)-dz)/(1-dz),x);}
}
