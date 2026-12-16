package com.livingschool.os;

import org.json.JSONObject;
import java.util.Locale;
import java.util.UUID;

/** Logical ELEGOO command contract. Simulation only until supervised actuator approval. */
public final class ElegooCommandInterface {
    public enum Command { STOP, SET_SPEED, STATUS, TELEMETRY }
    public static final class Result {
        public final String requestId, status, error;
        public final int leftPercent, rightPercent;
        Result(String id,String s,String e,int l,int r){requestId=id;status=s;error=e;leftPercent=l;rightPercent=r;}
        public JSONObject json(){JSONObject j=new JSONObject();try{j.put("request_id",requestId);j.put("status",status);j.put("error",error);j.put("left_percent",leftPercent);j.put("right_percent",rightPercent);j.put("motors_enabled",false);}catch(Exception ignored){}return j;}
    }
    private int left,right; private boolean emergencyStop=true;
    public synchronized Result simulate(Command command,int leftPercent,int rightPercent){String id=UUID.randomUUID().toString();if(command==Command.SET_SPEED){if(leftPercent<0||leftPercent>100||rightPercent<0||rightPercent>100)return new Result(id,"REJECTED","percentage_out_of_range",left,right);if(emergencyStop)return new Result(id,"REJECTED","emergency_stop_active",left,right);left=leftPercent;right=rightPercent;}else if(command==Command.STOP){left=right=0;emergencyStop=true;}else if(command==Command.STATUS||command==Command.TELEMETRY){}return new Result(id,"ACKNOWLEDGED","",left,right);}
    public synchronized void releaseSimulationStop(){emergencyStop=false;}
    public synchronized void forceStop(){left=right=0;emergencyStop=true;}
    public synchronized boolean emergencyStop(){return emergencyStop;}
    public synchronized JSONObject snapshot(){JSONObject j=new JSONObject();try{j.put("left_percent",left);j.put("right_percent",right);j.put("emergency_stop",emergencyStop);j.put("motors_enabled",false);}catch(Exception ignored){}return j;}
}
