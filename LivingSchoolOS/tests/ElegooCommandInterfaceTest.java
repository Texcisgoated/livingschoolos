package com.livingschool.os;

/** Deterministic safety checks; run through the Android test source set when enabled. */
public final class ElegooCommandInterfaceTest {
    public static void run(){
        ElegooCommandInterface c=new ElegooCommandInterface();
        if(c.simulate(ElegooCommandInterface.Command.SET_SPEED,35,35).status.equals("ACKNOWLEDGED"))throw new AssertionError("stop gate bypassed");
        c.releaseSimulationStop();
        if(!c.simulate(ElegooCommandInterface.Command.SET_SPEED,35,20).status.equals("ACKNOWLEDGED"))throw new AssertionError("valid command rejected");
        if(!c.simulate(ElegooCommandInterface.Command.SET_SPEED,101,0).status.equals("REJECTED"))throw new AssertionError("range accepted");
        c.forceStop();
        if(c.snapshot().optInt("left_percent",-1)!=0||!c.emergencyStop())throw new AssertionError("stop failed");
    }
}
