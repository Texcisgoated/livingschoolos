package com.livingschool.os;

/** Deterministic virtual following/obstacle policy; it never emits motor commands. */
public final class NavigationSimulation {
    public enum State { SEARCHING, TRACKING, APPROACHING, STOPPED, TARGET_LOST, SENSOR_UNRELIABLE }
    public static final class Sensor { public final float front,rear,left,right; public final long ageMs; public Sensor(float f,float r,float l,float ri,long age){front=f;rear=r;left=l;right=ri;ageMs=age;} public boolean valid(){return ageMs<1000&&front>=0&&rear>=0&&left>=0&&right>=0;} }
    public static final class Person { public final float centerX,confidence; public Person(float x,float c){centerX=x;confidence=c;} }
    public static final class Output { public State state; public float intendedTurn,intendedDistance; public boolean actuatorEnabled; public boolean emergencyStop; public String safetyReason=""; }
    private State state=State.SEARCHING; private long candidateSince;
    public Output update(Person person,Sensor sensor,long now){Output o=new Output();o.actuatorEnabled=false;o.intendedTurn=0;o.intendedDistance=0;o.emergencyStop=true;o.safetyReason="PHYSICAL_ACTUATORS_DISABLED";if(!sensor.valid()){candidateSince=0;state=State.SENSOR_UNRELIABLE;o.state=state;o.safetyReason="SENSOR_INVALID_OR_STALE";return o;}if(person==null||person.confidence<.55f){candidateSince=0;state=State.TARGET_LOST;o.state=state;o.safetyReason="TARGET_LOST";return o;}if(candidateSince==0)candidateSince=now;if(now-candidateSince<500){state=State.SEARCHING;o.state=state;o.safetyReason="TARGET_CONFIRMATION";return o;}float error=person.centerX-.5f;o.intendedTurn=Math.max(-1,Math.min(1,error*2));o.intendedDistance=Math.max(0,sensor.front);state=sensor.front<=50f?State.STOPPED:(Math.abs(error)>.12f?State.APPROACHING:State.TRACKING);o.state=state;if(state==State.STOPPED)o.safetyReason="OBSTACLE_WITHIN_50CM";else{o.emergencyStop=true;o.safetyReason="SIMULATION_ONLY";}return o;}
}
