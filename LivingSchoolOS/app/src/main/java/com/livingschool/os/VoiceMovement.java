package com.livingschool.os;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Serial, bounded voice maneuvers with timed turns; keeps HTTP pacing gentle so stops never queue behind turns. */
public final class VoiceMovement {
    public interface Listener { void status(String text); void finished(); }
    private final Esp32WebControl esp;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean active;
    private int direction;
    private long started, durationMs;
    private Runnable tick;
    private static final int SPEED_TURN = 179, SPEED_STRAIGHT = 102;
    private static final long COMMAND_REFRESH_MS = 250;

    public VoiceMovement(Esp32WebControl control, Listener l) { esp = control; listener = l; }

    public boolean start(String phrase) {
        if (active || phrase == null) return false;
        String p = VoicePhrase.parse(phrase);
        if (p.equals("forward")) { beginTimed(1, 1500, "Moving forward at 40%"); return true; }
        if (p.equals("back"))    { beginTimed(2, 1500, "Moving backward at 40%"); return true; }
        if (p.equals("right"))   { beginTurn(4, 90, "Turning right 90°"); return true; }
        if (p.equals("left"))    { beginTurn(3, 90, "Turning left 90°"); return true; }
        if (p.equals("around"))  { beginTurn(3, 180, "Turning around 180°"); return true; }
        if (p.equals("360"))     { beginTurn(3, 360, "Turning 360°"); return true; }
        return false;
    }

    private void beginTimed(int d, long duration, String message) {
        active = true;
        direction = d;
        started = SystemClock.elapsedRealtime();
        listener.status(message);
        command();
        tick = () -> {
            if (!active) return;
            if (SystemClock.elapsedRealtime() - started >= duration) {
                finish("Voice move complete");
                return;
            }
            command();
            main.postDelayed(tick, COMMAND_REFRESH_MS);
        };
        main.postDelayed(tick, COMMAND_REFRESH_MS);
    }

    static long timedTurnDurationMs(float degrees) {
        return Math.min(4800, Math.max(500, Math.round(degrees * 2000f / 180f)));
    }

    private void beginTurn(int d, float wanted, String message) {
        active = true;
        direction = d;
        durationMs = timedTurnDurationMs(wanted);
        started = SystemClock.elapsedRealtime();
        listener.status(message + " · timed turn at 70%");
        command();
        tick = () -> {
            if (!active) return;
            long remaining = durationMs - (SystemClock.elapsedRealtime() - started);
            if (remaining <= 0) {
                finish("Timed turn complete; ready for next command");
                return;
            }
            command();
            main.postDelayed(tick, Math.min(COMMAND_REFRESH_MS, remaining));
        };
        main.postDelayed(tick, Math.min(COMMAND_REFRESH_MS, durationMs));
    }

    private void command() {
        if (esp != null) esp.sendDirection(direction, direction == 1 || direction == 2 ? SPEED_STRAIGHT : SPEED_TURN);
    }

    public void stop(String reason) { if (active) finish(reason); }

    private void finish(String message) {
        active = false;
        if (tick != null) main.removeCallbacks(tick);
        if (esp != null) esp.sendDirection(9, 0);
        listener.status(message);
        listener.finished();
    }
}
