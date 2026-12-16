package com.livingschool.os;

import java.util.Locale;

/** Coarse local 2D occupancy map from the four sonars and estimated short-term motion. */
public final class ExplorationMap {
    private static final int SIDE=41;
    private static final float CELL_CM=20f;
    private final byte[][] occupancy=new byte[SIDE][SIDE]; // 0 unknown, 1 free, 2 occupied
    private final short[][] visits=new short[SIDE][SIDE];
    private float xCm,yCm,headingDeg,yawOffset;
    private boolean yawInitialized;
    private long lastAt;

    public void reset(){for(int x=0;x<SIDE;x++){java.util.Arrays.fill(occupancy[x],(byte)0);java.util.Arrays.fill(visits[x],(short)0);}xCm=yCm=headingDeg=yawOffset=0f;yawInitialized=false;lastAt=0;}

    /** Integrates the preceding command (coarsely) then paints fresh sonar rays into the grid. */
    public void observe(RobotTelemetry.Sample s,long now,float previousLeft,float previousRight,Float absoluteYaw){
        if(lastAt>0){float dt=Math.min(450f,Math.max(0f,now-lastAt))/1000f;integrate(previousLeft,previousRight,dt);}
        if(absoluteYaw!=null&&!Float.isNaN(absoluteYaw)&&!Float.isInfinite(absoluteYaw)){if(!yawInitialized){yawOffset=absoluteYaw;headingDeg=0f;yawInitialized=true;}else headingDeg=normalize(absoluteYaw-yawOffset);}
        lastAt=now;int[] center=cell(xCm,yCm);if(inside(center[0],center[1])&&visits[center[0]][center[1]]<Short.MAX_VALUE)visits[center[0]][center[1]]++;
        if(s==null)return;
        ray(s.frontCm,s.frontEcho,headingDeg);ray(s.rightCm,s.rightEcho,headingDeg+90f);ray(s.rearCm,s.rearEcho,headingDeg+180f);ray(s.leftCm,s.leftEcho,headingDeg-90f);
    }

    private void integrate(float left,float right,float dt){if(dt<=0)return;float throttle=(left+right)*.5f,differential=right-left;boolean pivot=left*right<-.015f;if(pivot){headingDeg=normalize(headingDeg-differential*320f*dt);return;}if(Math.abs(throttle)>.02f){float distance=Math.signum(throttle)*15f*dt;double radians=Math.toRadians(headingDeg);xCm+=(float)Math.sin(radians)*distance;yCm+=(float)Math.cos(radians)*distance;if(Math.abs(differential)>.04f)headingDeg=normalize(headingDeg-differential*85f*dt);}}

    private void ray(float distance,boolean echo,float angle){float max=Math.max(0f,Math.min(275f,distance));double rad=Math.toRadians(angle);float dx=(float)Math.sin(rad),dy=(float)Math.cos(rad);for(float d=CELL_CM;d<max;d+=CELL_CM)paint(xCm+dx*d,yCm+dy*d,(byte)1);if(echo&&max>0f)paint(xCm+dx*max,yCm+dy*max,(byte)2);}
    private void paint(float x,float y,byte value){int[] p=cell(x,y);if(inside(p[0],p[1]))occupancy[p[0]][p[1]]=value;}
    private int[] cell(float x,float y){return new int[]{Math.round(x/CELL_CM)+SIDE/2,SIDE/2-Math.round(y/CELL_CM)};}
    private boolean inside(int x,int y){return x>=0&&x<SIDE&&y>=0&&y<SIDE;}
    private static float normalize(float a){a%=360f;if(a<0)a+=360f;return a;}

    /** Visit count in a prospective corridor, used to break ties between clear routes. */
    public int visitsAhead(float relativeAngleDeg,float distanceCm){double a=Math.toRadians(headingDeg+relativeAngleDeg);int[] p=cell(xCm+(float)Math.sin(a)*distanceCm,yCm+(float)Math.cos(a)*distanceCm);return inside(p[0],p[1])?visits[p[0]][p[1]]:Short.MAX_VALUE;}
    public int exploredCells(){int n=0;for(int i=0;i<SIDE;i++)for(int j=0;j<SIDE;j++)if(occupancy[i][j]!=0)n++;return n;}
    public int occupiedCells(){int n=0;for(int i=0;i<SIDE;i++)for(int j=0;j<SIDE;j++)if(occupancy[i][j]==2)n++;return n;}
    public String summary(){return String.format(Locale.US,"2D map %d cells (%d obstacles) · pose %.0f,%.0f cm · heading %.0f°",exploredCells(),occupiedCells(),xCm,yCm,headingDeg);}
}
