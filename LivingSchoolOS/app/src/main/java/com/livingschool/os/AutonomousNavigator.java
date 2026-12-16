package com.livingschool.os;

/**
 * Memory-assisted obstacle avoidance & exploration navigator.
 * Fuses previous 4-way ultrasonic readings into LocalEnvironmentMap so the robot
 * chooses open, unexplored routes instead of bouncing in corners.
 */
public final class AutonomousNavigator {
    private enum Maneuver { NONE, REVERSE, LEFT, RIGHT }

    private final LocalEnvironmentMap envMap = new LocalEnvironmentMap();
    private Maneuver committed = Maneuver.NONE;
    private Maneuver lastTurn = Maneuver.NONE;
    private long commitUntilMs;
    private boolean reverseThenTurn;
    private float appliedLeft, appliedRight;

    private static final long MANEUVER_HOLD_MS = 1200;

    public static final class Output {
        public final float left, right;
        public final String reason;
        private Output(float l, float r, String why) { left = l; right = r; reason = why; }
        public boolean stopped() { return left == 0f && right == 0f; }
    }

    public LocalEnvironmentMap map() { return envMap; }

    public void resetMap() { envMap.reset(); }

    /** Call after scaling motor commands so dead-reckoning integrates real wheel power. */
    public void noteAppliedCommand(float leftPower, float rightPower, long nowMs) {
        appliedLeft = leftPower;
        appliedRight = rightPower;
        envMap.updateMotion(leftPower, rightPower, nowMs);
    }

    public Output update(RobotTelemetry.Sample s, long now, boolean personPresent) {
        return update(s, now, personPresent, false);
    }

    public Output update(RobotTelemetry.Sample s, long now, boolean personPresent, boolean visualStuck) {
        if (s == null || !s.fresh(now)) {
            reset();
            return stop("sensor sample stale");
        }
        envMap.updateMotion(appliedLeft, appliedRight, now);
        envMap.integrateSonar(s, now);

        if (personPresent) {
            reset();
            return stop("person detected; greeting");
        }

        if (committed != Maneuver.NONE && now < commitUntilMs) {
            if (!maneuverStillClear(s)) {
                reset();
                return stop("committed route became unsafe");
            }
            return maneuverOutput(committed, "continue committed " + committed.name().toLowerCase());
        }

        if (committed == Maneuver.REVERSE && reverseThenTurn) {
            reverseThenTurn = false;
            Maneuver turn = bestTurn(s);
            if (turn == Maneuver.NONE) {
                committed = Maneuver.NONE;
                return stop("reverse complete; no clear turn");
            }
            committed = turn;
            lastTurn = turn;
            commitUntilMs = now + MANEUVER_HOLD_MS;
            return stop("reverse complete; pause before committed turn");
        }
        committed = Maneuver.NONE;

        if (s.frontCm < 60f || visualStuck) {
            Maneuver choice = chooseEscape(s);
            if (choice == Maneuver.NONE) return stop("front blocked; no clear escape route");
            reverseThenTurn = choice == Maneuver.REVERSE && (bestTurn(s) != Maneuver.NONE);
            committed = choice;
            if (choice == Maneuver.LEFT || choice == Maneuver.RIGHT) lastTurn = choice;
            commitUntilMs = now + MANEUVER_HOLD_MS;
            return maneuverOutput(choice, visualStuck
                    ? "camera scene stalled; turning toward open mapped space"
                    : "front blocked; turning toward clearest unexplored route");
        }

        float speed = s.frontCm < 90f ? 0.10f : 0.18f;
        if (s.leftCm < 38f) {
            if (s.rightCm < 38f) return stop("both sides close");
            return new Output(speed, speed * 0.45f, "left obstacle; arc right");
        }
        if (s.rightCm < 38f) {
            return new Output(speed * 0.45f, speed, "right obstacle; arc left");
        }

        // Gentle frontier-exploration bias when corridor is wide open.
        float leftScore = envMap.directionScore((float) (-Math.PI * 0.22), 120f);
        float rightScore = envMap.directionScore((float) (Math.PI * 0.22), 120f);
        float diff = rightScore - leftScore;
        if (Math.abs(diff) > 3.5f && s.leftCm > 65f && s.rightCm > 65f) {
            if (diff > 0f) return new Output(speed, speed * 0.80f, "exploring open right sector");
            return new Output(speed * 0.80f, speed, "exploring open left sector");
        }
        return new Output(speed, speed, "path clear · mapping environment");
    }

    private Maneuver chooseEscape(RobotTelemetry.Sample s) {
        float bestScore = -1e6f;
        Maneuver choice = Maneuver.NONE;

        boolean canLeft = s.leftCm >= 45f && s.rightCm >= 18f;
        boolean canRight = s.rightCm >= 45f && s.leftCm >= 18f;
        boolean canReverse = s.rearCm >= 45f;

        if (canLeft) {
            float score = s.leftCm * 0.08f + envMap.directionScore((float) (-Math.PI * 0.5), 140f);
            if (lastTurn == Maneuver.RIGHT) score -= 1.2f; // anti-oscillation damping
            if (score > bestScore) { bestScore = score; choice = Maneuver.LEFT; }
        }
        if (canRight) {
            float score = s.rightCm * 0.08f + envMap.directionScore((float) (Math.PI * 0.5), 140f);
            if (lastTurn == Maneuver.LEFT) score -= 1.2f;
            if (score > bestScore) { bestScore = score; choice = Maneuver.RIGHT; }
        }
        if (canReverse && choice == Maneuver.NONE) {
            choice = Maneuver.REVERSE;
        } else if (canReverse && s.leftCm < 55f && s.rightCm < 55f) {
            float revScore = s.rearCm * 0.06f + envMap.directionScore((float) Math.PI, 120f);
            if (revScore > bestScore) choice = Maneuver.REVERSE;
        }
        return choice;
    }

    private Maneuver bestTurn(RobotTelemetry.Sample s) {
        boolean canLeft = s.leftCm >= 45f && s.rightCm >= 18f;
        boolean canRight = s.rightCm >= 45f && s.leftCm >= 18f;
        if (canLeft && canRight) {
            float leftScore = s.leftCm * 0.08f + envMap.directionScore((float) (-Math.PI * 0.5), 140f);
            float rightScore = s.rightCm * 0.08f + envMap.directionScore((float) (Math.PI * 0.5), 140f);
            return leftScore >= rightScore ? Maneuver.LEFT : Maneuver.RIGHT;
        }
        if (canLeft) return Maneuver.LEFT;
        if (canRight) return Maneuver.RIGHT;
        return Maneuver.NONE;
    }

    private boolean maneuverStillClear(RobotTelemetry.Sample s) {
        switch (committed) {
            case REVERSE:
                return s.rearCm >= 30f;
            case LEFT:
                return s.leftCm >= 20f && s.rightCm >= 15f;
            case RIGHT:
                return s.rightCm >= 20f && s.leftCm >= 15f;
            default:
                return true;
        }
    }

    private Output maneuverOutput(Maneuver m, String reason) {
        switch (m) {
            case REVERSE: return new Output(-0.18f, -0.18f, reason);
            case LEFT:    return new Output(-0.14f, 0.14f, reason);
            case RIGHT:   return new Output(0.14f, -0.14f, reason);
            default:      return stop(reason);
        }
    }

    public void reset() {
        committed = Maneuver.NONE;
        commitUntilMs = 0L;
        reverseThenTurn = false;
        appliedLeft = 0f;
        appliedRight = 0f;
    }

    private Output stop(String reason) { return new Output(0f, 0f, reason); }
}
