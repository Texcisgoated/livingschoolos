package com.livingschool.os;

/** Person-size follow controller; range sensors remain the near-obstacle safety layer. */
public final class FollowNavigator {
    // Target the person occupying most of the camera's vertical image. Hysteresis
    // keeps the car from toggling between forward and reverse at one threshold.
    private static final float APPROACH_RESUME_COVERAGE=.60f;
    private static final float APPROACH_STOP_COVERAGE=.68f;
    private static final float RETREAT_START_COVERAGE=.84f;
    private static final float RETREAT_STOP_COVERAGE=.72f;
    private static final float CENTER_TOLERANCE=0.025f;
    public static final class Output {
        public final float left,right; public final String reason;
        public Output(float l,float r,String why){left=l;right=r;reason=why;}
        public boolean stopped(){return left==0f&&right==0f;}
    }
    /** Scales active follow outputs to 40% straight power and 70% while steering. */
    public static Output atConfiguredPower(Output output){float peak=Math.max(Math.abs(output.left),Math.abs(output.right));boolean turning=peak>0.001f&&(output.left*output.right<0f||Math.abs(output.left-output.right)>0.035f);float target=peak==0f?0f:turning?0.70f:0.40f;float scale=peak==0f?0f:turning?Math.min(1f,target/peak):target/peak;return new Output(output.left*scale,output.right*scale,output.reason);}
    private boolean active,locked,lost,approaching,retreating;
    private int acquireCount;
    private float candidateX,lastX;
    private long candidateAt,lastPoseAt;
    private float filteredX=.5f;
    public void start(){active=true;locked=false;lost=false;approaching=false;retreating=false;acquireCount=0;candidateAt=lastPoseAt=0;filteredX=.5f;}
    public void reset(){active=false;locked=false;lost=false;approaching=false;retreating=false;acquireCount=0;candidateAt=lastPoseAt=0;}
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
            locked=true;lastPoseAt=p.atMs;lastX=p.centerX;filteredX=p.centerX;approaching=p.bodyCoverage<APPROACH_STOP_COVERAGE;retreating=p.bodyCoverage>RETREAT_START_COVERAGE;
            return stop("person locked; using body size to set following distance");
        }
        if(!poseFresh){if(lastPoseAt==0||now-lastPoseAt>1800)lost=true;return stop(lost?"person lost; confirming again":"person temporarily out of view; stopped");}
        if(poseFresh){
            if(Math.abs(p.centerX-lastX)>.48f){lost=true;return stop("target changed abruptly; stopped for reacquisition");}
            lastX=p.centerX;lastPoseAt=p.atMs;filteredX=.55f*filteredX+.45f*p.centerX;
        }
        if(lastPoseAt==0||now-lastPoseAt>850){if(now-lastPoseAt>1800)lost=true;return stop(lost?"person lost; confirming again":"person temporarily out of view; stopped");}
        if((s.leftEcho&&s.leftCm<28f)||(s.rightEcho&&s.rightCm<28f))return stop("nearby side obstacle; holding position");
        float error=filteredX-.5f;
        if(Math.abs(error)>CENTER_TOLERANCE){
            boolean right=error>0;
            float side=right?s.rightCm:s.leftCm;boolean sideEcho=right?s.rightEcho:s.leftEcho;
            if((sideEcho&&side<45f)||(s.rearEcho&&s.rearCm<45f))return stop("target off-center; nearby turn obstacle");
            float turn=Math.max(.10f,Math.min(.70f,Math.abs(error)*2.5f));
            return right?new Output(turn,-turn,"turning right to center person"):new Output(-turn,turn,"turning left to center person");
        }
        float coverage=p.bodyCoverage;if(retreating){if(coverage<=RETREAT_STOP_COVERAGE){retreating=false;return stop("following distance reached · body height "+Math.round(coverage*100)+"% of camera view");}if(!s.rearEcho||s.rearCm<=35f)return stop("too close to person; rear path is not verified clear");return new Output(-.18f,-.18f,"backing away · body height "+Math.round(coverage*100)+"% of camera view · 40% reverse power");}if(coverage>=RETREAT_START_COVERAGE){retreating=true;approaching=false;if(!s.rearEcho||s.rearCm<=35f)return stop("too close to person; rear path is not verified clear");return new Output(-.18f,-.18f,"backing away · body height "+Math.round(coverage*100)+"% of camera view · 40% reverse power");}if(approaching&&coverage>=APPROACH_STOP_COVERAGE)approaching=false;else if(!approaching&&coverage<=APPROACH_RESUME_COVERAGE)approaching=true;if(!approaching)return stop("following distance reached · body height "+Math.round(coverage*100)+"% of camera view");if(s.frontEcho&&s.frontCm<=30f)return stop("front obstacle inside 30 cm safety margin");
        float speed=.18f;
        float steer=Math.max(-.35f,Math.min(.35f,error*1.25f));
        if((steer<-.04f&&s.leftEcho&&s.leftCm<40f)||(steer>.04f&&s.rightEcho&&s.rightCm<40f))return stop("steering side too close");
        float left=speed*(1f+steer),right=speed*(1f-steer),peak=Math.max(left,right);if(peak>.18f){left*=.18f/peak;right*=.18f/peak;}
        return new Output(left,right,"approaching person · body height "+Math.round(coverage*100)+"% of camera view · 40% forward power");
    }
    private Output stop(String reason){return new Output(0f,0f,reason);}
}
