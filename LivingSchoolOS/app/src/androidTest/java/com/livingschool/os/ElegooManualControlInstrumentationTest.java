package com.livingschool.os;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.List;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ElegooManualControlInstrumentationTest {
    private final ElegooManualControl mapper = new ElegooManualControl();

    private DualSenseInput.Output output(float left, float right) {
        return new DualSenseInput.Output(0, 0, 0, left, right, true);
    }

    private void assertMotor(JSONObject frame, int motor, int speed, int direction) {
        assertEquals(1, frame.optInt("N"));
        assertEquals(motor, frame.optInt("D1"));
        assertEquals(speed, frame.optInt("D2"));
        assertEquals(direction, frame.optInt("D3"));
        assertTrue(frame.optBoolean("motors_enabled", false));
    }

    @Test public void forwardReverseAndStopUseFactoryN1Frames() {
        List<JSONObject> forward = mapper.commands(output(.5f, .5f));
        assertMotor(forward.get(0), 1, 64, 1);
        assertMotor(forward.get(1), 2, 64, 1);

        List<JSONObject> reverse = mapper.commands(output(-.5f, -.5f));
        assertMotor(reverse.get(0), 1, 64, 2);
        assertMotor(reverse.get(1), 2, 64, 2);

        List<JSONObject> stop = mapper.commands(output(0, 0));
        assertMotor(stop.get(0), 1, 0, 0);
        assertMotor(stop.get(1), 2, 0, 0);
    }

    @Test public void differentialSteeringUsesIndependentMotorFrames() {
        List<JSONObject> frames = mapper.commands(output(.5f, .25f));
        assertMotor(frames.get(0), 1, 64, 1);
        assertMotor(frames.get(1), 2, 32, 1);
    }

    @Test public void proportionalValuesAreBoundedToFactoryRange() {
        List<JSONObject> frames = mapper.commands(output(1, -1));
        assertEquals(127, frames.get(0).optInt("D2"));
        assertEquals(127, frames.get(1).optInt("D2"));
    }

    @Test public void disconnectedControllerProducesSafeStopFrames() {
        DualSenseInput.Output disconnected = new DualSenseInput().update(.9f, 0, 0, false, .08f, .35f);
        List<JSONObject> frames = mapper.commands(disconnected);
        assertMotor(frames.get(0), 1, 0, 0);
        assertMotor(frames.get(1), 2, 0, 0);
    }
}
