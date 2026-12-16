package com.livingschool.os;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ElegooManualControlTest {
  private DualSenseInput.Output o(float l,float r){return new DualSenseInput.Output(0,0,0,l,r,true);}
  @Test public void forwardUsesBothMotorsAndForwardDirection(){List<ElegooManualControl.MotorFrame> f=new ElegooManualControl().frameValues(o(.5f,.5f));assertEquals(2,f.size());assertEquals(1,f.get(0).direction);assertEquals(64,f.get(0).speed);assertEquals(1,f.get(1).direction);}
  @Test public void reverseUsesReverseDirection(){List<ElegooManualControl.MotorFrame> f=new ElegooManualControl().frameValues(o(-.5f,-.5f));assertEquals(2,f.size());assertEquals(2,f.get(0).direction);assertEquals(2,f.get(1).direction);}
  @Test public void differentialSteeringUsesIndependentMotorFrames(){List<ElegooManualControl.MotorFrame> f=new ElegooManualControl().frameValues(o(.5f,.25f));assertEquals(64,f.get(0).speed);assertEquals(32,f.get(1).speed);}
  @Test public void stopUsesZeroSpeedAndZeroDirection(){List<ElegooManualControl.MotorFrame> f=new ElegooManualControl().frameValues(o(0,0));assertEquals(0,f.get(0).speed);assertEquals(0,f.get(0).direction);assertEquals(0,f.get(1).speed);}
  @Test public void percentIsBoundedToFactoryRange(){List<ElegooManualControl.MotorFrame> f=new ElegooManualControl().frameValues(o(1,1));assertEquals(127,f.get(0).speed);}
  @Test public void steeringProducesDifferentialThrottle(){DualSenseInput.Output x=new DualSenseInput().update(1,0,.5f,true,0,.35f);assertTrue(x.left>x.right);assertTrue(x.left<=1f);assertTrue(x.right<=1f);}
  @Test public void releaseProducesStop(){DualSenseInput d=new DualSenseInput();d.update(1,0,0,true,0,1);DualSenseInput.Output x=d.update(0,0,0,true,0,1);assertEquals(0f,x.left,0.0001f);assertEquals(0f,x.right,0.0001f);}
  @Test public void disconnectProducesStop(){DualSenseInput.Output x=new DualSenseInput().update(1,0,0,false,.08f,.35f);assertFalse(x.connected);assertEquals(0f,x.left,0.0001f);assertEquals(0f,x.right,0.0001f);}
}
