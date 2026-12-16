package com.livingschool.os;

import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Converts normalized manual/autonomous output to the ELEGOO motor frame schema. */
public final class ElegooManualControl {
    public static final class MotorFrame {
        public final int motor, speed, direction;
        MotorFrame(int motor, int speed, int direction) { this.motor = motor; this.speed = speed; this.direction = direction; }
        public JSONObject toJson() {
            JSONObject j = new JSONObject();
            try { j.put("N", 1); j.put("H", UUID.randomUUID().toString()); j.put("D1", motor); j.put("D2", speed); j.put("D3", direction); j.put("motors_enabled", true); }
            catch (Exception ignored) { }
            return j;
        }
    }

    public List<MotorFrame> frameValues(DualSenseInput.Output o) {
        List<MotorFrame> out = new ArrayList<>();
        out.add(frameValue(1, o.left)); out.add(frameValue(2, o.right));
        return out;
    }

    /** Factory N=1 protocol: D1 selects motor (1=left, 2=right), D2 is speed, D3 is direction. */
    public List<JSONObject> commands(DualSenseInput.Output o){
        List<JSONObject> out=new ArrayList<>();
        for (MotorFrame frame : frameValues(o)) out.add(frame.toJson());
        return out;
    }
    /** Compatibility accessor for diagnostics; operational code should send both frames(). */
    public JSONObject command(DualSenseInput.Output o){return commands(o).get(0);}
    private MotorFrame frameValue(int motor,float value){int speed=pwm(value);return new MotorFrame(motor,speed,speed==0?0:(value>0?1:2));}
    private int pwm(float value){return Math.max(0,Math.min(127,Math.round(Math.abs(value)*127f)));}
}
