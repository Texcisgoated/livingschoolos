package com.livingschool.os;

/** Stateful room exploration using a coarse sonar occupancy map and fixed safe maneuvers. */
public final class AutonomousNavigator {
    private enum Maneuver { NONE, REVERSE, LEFT, RIGHT }
    private static final long TURN_HOLD_MS=950;
    private static final long REVERSE_HOLD_MS=700;
    private static final long EXPLORATION_LEG_MS=3200;
    private static final float FRONT_BLOCKED_CM=55f;
    private final ExplorationMap map=new ExplorationMap();
    private Maneuver committed=Maneuver.NONE;
    private long commitUntilMs,forwardSinceMs;
    private boolean reverseThenTurn,preferLeft=true;
    private float lastLeft,lastRight;

    public static final class Output {
        public final float left,right;
        public final String reason;
        private Output(float l,float r,String why){left=l;right=r;reason=why;}
        public boolean stopped(){return left==0f&&right==0f;}
    }

    public Output update(RobotTelemetry.Sample s,long now,boolean personPresent){return update(s,now,personPresent,false,null);}
    public Output update(RobotTelemetry.Sample s,long now,boolean personPresent,boolean visualStuck){return update(s,now,personPresent,visualStuck,null);}
    public Output update(RobotTelemetry.Sample s,long now,boolean personPresent,boolean visualStuck,Float yawDegrees){
        if(s==null||!s.fresh(now)){lastLeft=lastRight=0;return stop("sensor sample stale; holding position");}
        map.observe(s,now,lastLeft,lastRight,yawDegrees);
        if(personPresent){committed=Maneuver.NONE;lastLeft=lastRight=0;return stop("person detected; holding and greeting");}

        if(committed!=Maneuver.NONE){
            if(!maneuverStillClear(s)){committed=Maneuver.NONE;reverseThenTurn=false;lastLeft=lastRight=0;return stop("planned route became unsafe; rescanning");}
            if(now<commitUntilMs)return remember(maneuverOutput(committed,"continuing mapped "+committed.name().toLowerCase()));
            Maneuver completed=committed;committed=Maneuver.NONE;lastLeft=lastRight=0;
            if(completed==Maneuver.REVERSE&&reverseThenTurn){reverseThenTurn=false;Maneuver turn=bestTurn(s);if(turn==Maneuver.NONE)return stop("reverse complete; no verified clear turn");return begin(turn,now,"backed away; turning toward clearer mapped space");}
            if(completed==Maneuver.LEFT||completed==Maneuver.RIGHT){forwardSinceMs=now;return stop("turn complete; continuing exploration");}
        }

        boolean frontBlocked=s.frontEcho&&s.frontCm<FRONT_BLOCKED_CM;
        if(frontBlocked||visualStuck&&s.frontEcho&&s.frontCm<100f){
            Maneuver turn=bestTurn(s);
            if(turn!=Maneuver.NONE)return begin(turn,now,visualStuck?"front blocked and camera stalled; choosing a less-visited route":"front blocked; choosing clearest unexplored turn");
            if(s.rearCm>45f)return begin(Maneuver.REVERSE,now,"front and side routes blocked; short safe reverse before rescanning",true);
            lastLeft=lastRight=0;return stop("front blocked; no clear escape path");
        }

        if(forwardSinceMs==0)forwardSinceMs=now;
        if(now-forwardSinceMs>=EXPLORATION_LEG_MS){
            Maneuver frontier=bestTurn(s);
            if(frontier!=Maneuver.NONE)return begin(frontier,now,"mapped straight leg complete; exploring a less-visited heading");
            forwardSinceMs=now;
        }

        float forward=.18f;
        if(s.frontEcho&&s.frontCm<95f)forward=.12f;
        if(s.leftEcho&&s.leftCm<38f&&s.rightEcho&&s.rightCm<38f){lastLeft=lastRight=0;return stop("both side clearances narrow; holding for a new map sample");}
        if(s.leftEcho&&s.leftCm<38f){return remember(new Output(forward,forward*.45f,"mapping and arcing away from left obstacle"));}
        if(s.rightEcho&&s.rightCm<38f){return remember(new Output(forward*.45f,forward,"mapping and arcing away from right obstacle"));}
        return remember(new Output(forward,forward,"mapping clear corridor; exploring forward"));
    }

    private Maneuver bestTurn(RobotTelemetry.Sample s){
        boolean leftClear=s.leftCm>=50f&&s.rightCm>=28f&&s.rearCm>=35f;
        boolean rightClear=s.rightCm>=50f&&s.leftCm>=28f&&s.rearCm>=35f;
        if(!leftClear&&!rightClear)return Maneuver.NONE;
        float leftScore=leftClear?s.leftCm-map.visitsAhead(-90f,100f)*45f:Float.NEGATIVE_INFINITY;
        float rightScore=rightClear?s.rightCm-map.visitsAhead(90f,100f)*45f:Float.NEGATIVE_INFINITY;
        if(Math.abs(leftScore-rightScore)<8f){Maneuver choice=preferLeft?Maneuver.LEFT:Maneuver.RIGHT;preferLeft=!preferLeft;return leftClear&&rightClear?choice:leftClear?Maneuver.LEFT:Maneuver.RIGHT;}
        return leftScore>rightScore?Maneuver.LEFT:Maneuver.RIGHT;
    }

    private boolean maneuverStillClear(RobotTelemetry.Sample s){switch(committed){case REVERSE:return s.rearCm>35f;case LEFT:return s.leftCm>25f&&s.rightCm>25f&&s.rearCm>30f;case RIGHT:return s.rightCm>25f&&s.leftCm>25f&&s.rearCm>30f;default:return true;}}
    private Output begin(Maneuver m,long now,String why){return begin(m,now,why,false);}
    private Output begin(Maneuver m,long now,String why,boolean turnAfter){committed=m;reverseThenTurn=turnAfter;commitUntilMs=now+(m==Maneuver.REVERSE?REVERSE_HOLD_MS:TURN_HOLD_MS);return remember(maneuverOutput(m,why));}
    private Output maneuverOutput(Maneuver m,String why){switch(m){case REVERSE:return new Output(-.18f,-.18f,why+" · reverse power 40%");case LEFT:return new Output(-.14f,.14f,why+" · left turn power 70%");case RIGHT:return new Output(.14f,-.14f,why+" · right turn power 70%");default:return stop(why);}}
    private Output remember(Output output){lastLeft=output.left;lastRight=output.right;return output;}
    public String mapSummary(){return map.summary();}
    public void reset(){committed=Maneuver.NONE;commitUntilMs=forwardSinceMs=0;reverseThenTurn=false;lastLeft=lastRight=0;map.reset();}
    private Output stop(String reason){return new Output(0f,0f,reason);}
}
