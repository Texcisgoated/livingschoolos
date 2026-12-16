package com.livingschool.os;
import org.junit.Test;
import static org.junit.Assert.*;
public class RobotModeTest {
    RobotTelemetry telemetry=new RobotTelemetry();
    RobotTelemetry.Sample ranges(String front){
        telemetry.accept("Front: "+front+" | Back: NO ECHO | Left: 99 cm | Right: NO ECHO cm",1000);
        return telemetry.latest();
    }
    @Test public void sonar(){
        RobotTelemetry.Sample s=ranges("42.6 cm");
        assertEquals(42.6f,s.frontCm,.01f);
        assertFalse(s.rearEcho);
        telemetry.accept("Front: 40 | Back: 60 | Left: 90 | Right: invalid",2000);
        assertSame(s,telemetry.latest());
        assertFalse(s.fresh(2900));
        telemetry.clear();assertNull(telemetry.latest());
    }
    @Test public void navigation(){
        AutonomousNavigator n=new AutonomousNavigator();
        assertTrue(n.update(null,1000,false).stopped());
        assertFalse(n.update(ranges("150 cm"),1100,false).stopped());
        assertTrue(n.update(telemetry.latest(),3000,false).stopped());
        assertTrue(n.update(ranges("20 cm"),1100,false).left<=0 || n.update(telemetry.latest(),1100,false).right<=0);
    }
    @Test public void tracking(){
        FollowNavigator n=new FollowNavigator();n.start();
        RobotTelemetry.Sample s=ranges("120 cm");
        assertTrue(n.update(s,null,1000).stopped());
        for(int t=1000;t<=1400;t+=200)
            assertTrue(n.update(s,new TabletVision.PersonPose(.75f,.9f,.5f,.6f,t),t).stopped());
        FollowNavigator.Output o=n.update(s,new TabletVision.PersonPose(.75f,.9f,.5f,.6f,1600),1600);
        assertTrue(o.left>0&&o.right<0);
        assertTrue(n.update(s,null,1800).stopped());
        assertTrue(n.update(ranges("25 cm"),new TabletVision.PersonPose(.75f,.9f,.5f,.6f,1900),1900).stopped());
        assertTrue(n.update(ranges("35 cm"),new TabletVision.PersonPose(.75f,.9f,.5f,.6f,1950),1950).stopped());
        assertTrue(n.update(ranges("NO ECHO"),new TabletVision.PersonPose(.75f,.9f,.5f,.6f,1975),1975).stopped());
        assertTrue(n.update(null,new TabletVision.PersonPose(.75f,.9f,.5f,.6f,2000),2000).stopped());
    }
    @Test public void followCorrectsSmallCenterError(){
        FollowNavigator n=new FollowNavigator();n.start();RobotTelemetry.Sample s=ranges("120 cm");
        for(int t=1000;t<=1400;t+=200)n.update(s,new TabletVision.PersonPose(.53f,.9f,.5f,.6f,t),t);
        FollowNavigator.Output small=n.update(s,new TabletVision.PersonPose(.53f,.9f,.5f,.6f,1600),1600);
        assertTrue(small.left>0f&&small.right<0f);
        FollowNavigator.Output powered=FollowNavigator.atConfiguredPower(small);
        assertTrue(Math.max(Math.abs(powered.left),Math.abs(powered.right))>0f);
        assertTrue(Math.max(Math.abs(powered.left),Math.abs(powered.right))<.70f);
    }
    @Test public void followPowerScaling(){
        FollowNavigator.Output straight=FollowNavigator.atConfiguredPower(new FollowNavigator.Output(.12f,.12f,"straight"));
        assertEquals(.40f,straight.left,.001f);assertEquals(.40f,straight.right,.001f);
        FollowNavigator.Output turn=FollowNavigator.atConfiguredPower(new FollowNavigator.Output(.18f,-.18f,"turn"));
        assertEquals(.18f,turn.left,.001f);assertEquals(-.18f,turn.right,.001f);
        FollowNavigator.Output maxTurn=FollowNavigator.atConfiguredPower(new FollowNavigator.Output(.9f,-.9f,"turn"));
        assertEquals(.70f,maxTurn.left,.001f);assertEquals(-.70f,maxTurn.right,.001f);
        FollowNavigator.Output corrected=FollowNavigator.atConfiguredPower(FollowNavigator.swapLeftRight(turn));
        assertEquals(-.18f,corrected.left,.001f);assertEquals(.18f,corrected.right,.001f);
        FollowNavigator.Output reverse=FollowNavigator.swapLeftRight(new FollowNavigator.Output(-.4f,-.4f,"reverse"));
        assertEquals(-.4f,reverse.left,.001f);assertEquals(-.4f,reverse.right,.001f);
    }
    @Test public void voiceTurnTiming(){
        assertEquals(1000,VoiceMovement.timedTurnDurationMs(90));
        assertEquals(2000,VoiceMovement.timedTurnDurationMs(180));
        assertEquals(4000,VoiceMovement.timedTurnDurationMs(360));
    }
    @Test public void commands(){
        String[] words={"Turn left.","Turn right","Turn around!","turn three sixty","move forward","move backwards"};
        String[] keys={"left","right","around","360","forward","back"};
        for(int i=0;i<words.length;i++)assertEquals(keys[i],VoicePhrase.parse(words[i]));
        assertEquals("",VoicePhrase.parse("do not turn around"));
        assertEquals("stop",VoicePhrase.parse("Emergency stop!"));
    }
}
