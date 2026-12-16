package com.livingschool.os;

/** Low-speed person-follow controller. Range sensors own distance and obstacle safety. */
public final class FollowNavigator {
    private static final float MIN_FOLLOW_GAP_CM=60f;
    public static final class Output {
        public final float left,right; public final String reason;
        private Output(float l,float r,String why){left=l;right=r;reason=why;}
        public boolean stopped(){return left==0f&&right==0f;}
    }
    private boolean active,locked,lost;
    private int acquireCount;
    private float candidateX,lastX;
    private long candidateAt,lastPoseAt;
    private float filteredX=.5f;
    public void start(){active=true;locked=false;lost=false;acquireCount=0;candidateAt=lastPoseAt=0;filteredX=.5f;}
    public void reset(){active=false;locked=false;lost=false;acquireCount=0;candidateAt=lastPoseAt=0;}
    public Output update(RobotTelemetry.Sample s,TabletVision.PersonPose p,long now){
        if(!active)return stop("follow disarmed");
        if(s==null||!s.fresh(now))return stop("waiting for fresh range sensors");
        if(lost){start();return stop("looking for a person again");}
        boolean poseFresh=p!=null&&p.confidence>=.45f&&now-p.atMs<=700;
        if(!locked){
            if(!poseFresh){acquireCount=0;candidateAt=0;return stop("looking for a person to lock onto");}
            if(candidateAt==0||p.atMs-candidateAt>1000||Math.abs(p.centerX-candidateX)>.28f){acquireCount=1;candidateX=p.centerX;candidateAt=p.atMs;return stop("person seen; confirming target");}
            if(p.atMs==candidateAt)return stop("person seen; waiting for another camera frame");
            candidateX=.5f*candidateX+.5f*p.centerX;candidateAt=p.atMs;acquireCount++;
            if(acquireCount<3)return stop("confirming person target");
            locked=true;lastPoseAt=p.atMs;lastX=p.centerX;filteredX=p.centerX;
            return stop("person locked; checking following distance");
        }
        if(!poseFresh){if(lastPoseAt==0||now-lastPoseAt>1800)lost=true;return stop(lost?"person lost; confirming again":"person temporarily out of view; stopped");}
        if(poseFresh){
            if(Math.abs(p.centerX-lastX)>.48f){lost=true;return stop("target changed abruptly; stopped for reacquisition");}
            lastX=p.centerX;lastPoseAt=p.atMs;filteredX=.55f*filteredX+.45f*p.centerX;
        }
        if(lastPoseAt==0||now-lastPoseAt>850){if(now-lastPoseAt>1800)lost=true;return stop(lost?"person lost; confirming again":"person temporarily out of view; stopped");}
        if(s.frontEcho&&s.frontCm<=MIN_FOLLOW_GAP_CM)return stop("nearby person or obstacle inside "+Math.round(MIN_FOLLOW_GAP_CM)+" cm gap");
        if((s.leftEcho&&s.leftCm<28f)||(s.rightEcho&&s.rightCm<28f))return stop("nearby side obstacle; holding position");
        float error=filteredX-.5f;
        if(Math.abs(error)>.16f){
            boolean right=error>0;
            float side=right?s.rightCm:s.leftCm;boolean sideEcho=right?s.rightEcho:s.leftEcho;
            if((sideEcho&&side<45f)||(s.rearEcho&&s.rearCm<45f))return stop("target off-center; nearby turn obstacle");
            return right?new Output(.18f,-.18f,"turning right to center person · 18%"):new Output(-.18f,.18f,"turning left to center person · 18%");
        }
        float speed=s.frontEcho?Math.max(.08f,Math.min(.18f,.08f+Math.max(0f,s.frontCm-MIN_FOLLOW_GAP_CM)*.0004f)):.16f;
        float steer=Math.max(-.35f,Math.min(.35f,error*1.25f));
        if((steer<-.04f&&s.leftEcho&&s.leftCm<40f)||(steer>.04f&&s.rightEcho&&s.rightCm<40f))return stop("steering side too close");
        float left=speed*(1f+steer),right=speed*(1f-steer),peak=Math.max(left,right);if(peak>.18f){left*=.18f/peak;right*=.18f/peak;}
        return new Output(left,right,"following locked person · "+(s.frontEcho?"range "+Math.round(s.frontCm)+" cm":"no nearby sonar obstacle")+" · capped 18%");
    }
    private Output stop(String reason){return new Output(0f,0f,reason);}
}
