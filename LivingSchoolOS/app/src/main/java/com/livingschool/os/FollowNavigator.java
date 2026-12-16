package com.livingschool.os;

/** Low-speed person-follow controller. Range sensors own distance and obstacle safety. */
public final class FollowNavigator {
    // Hold a 40 cm sonar margin to keep the requested 30 cm minimum after
    // sensor latency and braking distance. Unknown range is treated as unsafe.
    private static final float MIN_FOLLOW_GAP_CM=40f;
    private static final float CENTER_TOLERANCE=0.025f;
    public static final class Output {
        public final float left,right; public final String reason;
        public Output(float l,float r,String why){left=l;right=r;reason=why;}
        public boolean stopped(){return left==0f&&right==0f;}
    }
    /** Scales active follow outputs to 40% straight power and 70% while steering. */
    public static Output atConfiguredPower(Output output){float peak=Math.max(Math.abs(output.left),Math.abs(output.right));boolean turning=peak>0.001f&&(output.left*output.right<0f||Math.abs(output.left-output.right)>0.035f);float target=peak==0f?0f:turning?0.70f:0.40f;float scale=peak==0f?0f:turning?Math.min(1f,target/peak):target/peak;return new Output(output.left*scale,output.right*scale,output.reason);}
    /** Remaps steering direction for the tablet front-camera follow orientation; throttle remains unchanged. */
    public static Output swapLeftRight(Output output){return new Output(output.right,output.left,output.reason);}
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
        if(!s.frontEcho)return stop("front range unknown; holding position to protect 30 cm minimum gap");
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
        if(s.frontCm<=MIN_FOLLOW_GAP_CM)return stop("nearby person or obstacle inside "+Math.round(MIN_FOLLOW_GAP_CM)+" cm safety margin");
        if((s.leftEcho&&s.leftCm<28f)||(s.rightEcho&&s.rightCm<28f))return stop("nearby side obstacle; holding position");
        float error=filteredX-.5f;
        if(Math.abs(error)>CENTER_TOLERANCE){
            boolean right=error>0;
            float side=right?s.rightCm:s.leftCm;boolean sideEcho=right?s.rightEcho:s.leftEcho;
            if((sideEcho&&side<45f)||(s.rearEcho&&s.rearCm<45f))return stop("target off-center; nearby turn obstacle");
            float turn=Math.max(.10f,Math.min(.70f,Math.abs(error)*2.5f));
            return right?new Output(turn,-turn,"turning right to center person"):new Output(-turn,turn,"turning left to center person");
        }
        float speed=s.frontEcho?Math.max(.08f,Math.min(.18f,.08f+Math.max(0f,s.frontCm-MIN_FOLLOW_GAP_CM)*.0004f)):.16f;
        float steer=Math.max(-.35f,Math.min(.35f,error*1.25f));
        if((steer<-.04f&&s.leftEcho&&s.leftCm<40f)||(steer>.04f&&s.rightEcho&&s.rightCm<40f))return stop("steering side too close");
        float left=speed*(1f+steer),right=speed*(1f-steer),peak=Math.max(left,right);if(peak>.18f){left*=.18f/peak;right*=.18f/peak;}
        return new Output(left,right,"following locked person · "+(s.frontEcho?"range "+Math.round(s.frontCm)+" cm":"no nearby sonar obstacle")+" · 40% forward speed");
    }
    private Output stop(String reason){return new Output(0f,0f,reason);}
}
