package com.livingschool.os;

/** Range-proximity obstacle policy with fixed-duration escape choices. Caller owns the arm latch. */
public final class AutonomousNavigator {
    private enum Maneuver { NONE, REVERSE, LEFT, RIGHT }
    private Maneuver committed=Maneuver.NONE;
    private long commitUntilMs;
    private boolean reverseThenTurn;
    private static final long MANEUVER_HOLD_MS=1400;
    public static final class Output {
        public final float left,right;
        public final String reason;
        private Output(float l,float r,String why){left=l;right=r;reason=why;}
        public boolean stopped(){return left==0f&&right==0f;}
    }
    public Output update(RobotTelemetry.Sample s,long now,boolean personPresent){
        return update(s,now,personPresent,false);
    }
    public Output update(RobotTelemetry.Sample s,long now,boolean personPresent,boolean visualStuck){
        if(s==null||!s.fresh(now)){reset();return stop("sensor sample stale");}
        if(personPresent){reset();return stop("person detected; greeting");}
        if(committed!=Maneuver.NONE&&now<commitUntilMs){if(!maneuverStillClear(s)){reset();return stop("committed route became unsafe");}return maneuverOutput(committed,"continue committed "+committed.name().toLowerCase());}
        if(committed==Maneuver.REVERSE&&reverseThenTurn){reverseThenTurn=false;Maneuver turn=bestTurn(s);if(turn==Maneuver.NONE){committed=Maneuver.NONE;return stop("reverse complete; no clear turn");}committed=turn;commitUntilMs=now+MANEUVER_HOLD_MS;return stop("reverse complete; pause before committed turn");}
        committed=Maneuver.NONE;
        if(s.frontCm<60f||visualStuck){
            float best=55f; Maneuver choice=Maneuver.NONE;
            if(s.rearCm>best){best=s.rearCm;choice=Maneuver.REVERSE;}
            if(s.leftCm>=60f&&s.rightCm>=25f&&s.leftCm>best){best=s.leftCm;choice=Maneuver.LEFT;}
            if(s.rightCm>=60f&&s.leftCm>=25f&&s.rightCm>best){best=s.rightCm;choice=Maneuver.RIGHT;}
            if(choice==Maneuver.NONE)return stop("front blocked; no clear escape route");
            reverseThenTurn=choice==Maneuver.REVERSE&&((s.leftCm>=60f&&s.rightCm>=25f)||(s.rightCm>=60f&&s.leftCm>=25f));
            committed=choice;commitUntilMs=now+MANEUVER_HOLD_MS;
            return maneuverOutput(choice,visualStuck?"camera scene stalled while moving; selected sensor-clearest escape":"front blocked; selected most clear route");
        }
        float speed=s.frontCm<90f?.10f:.18f;
        if(s.leftCm<38f){
            if(s.rightCm<38f)return stop("both sides close");
            return new Output(speed,speed*.45f,"left obstacle; arc right");
        }
        if(s.rightCm<38f)return new Output(speed*.45f,speed,"right obstacle; arc left");
        return new Output(speed,speed,"path clear in measured range");
    }
    private Maneuver bestTurn(RobotTelemetry.Sample s){if(s.leftCm>=60f&&s.rightCm>=25f&&s.leftCm>=s.rightCm)return Maneuver.LEFT;if(s.rightCm>=60f&&s.leftCm>=25f)return Maneuver.RIGHT;return Maneuver.NONE;}
    private boolean maneuverStillClear(RobotTelemetry.Sample s){switch(committed){case REVERSE:return s.rearCm>=35f;case LEFT:case RIGHT:return s.leftCm>=25f&&s.rightCm>=25f&&s.rearCm>=35f;default:return true;}}
    private Output maneuverOutput(Maneuver m,String reason){switch(m){case REVERSE:return new Output(-.18f,-.18f,reason);case LEFT:return new Output(-.14f,.14f,reason);case RIGHT:return new Output(.14f,-.14f,reason);default:return stop(reason);}}
    public void reset(){committed=Maneuver.NONE;commitUntilMs=0;reverseThenTurn=false;}
    private Output stop(String reason){return new Output(0f,0f,reason);}
}
