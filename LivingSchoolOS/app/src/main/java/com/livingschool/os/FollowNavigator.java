package com.livingschool.os;

/** Person-size follow controller; range sensors remain the near-obstacle safety layer. */
public final class FollowNavigator {
    // Approximate range from apparent body height; 170 cm is the assumed human height.
    // Sonar still enforces a hard 30 cm obstacle stop and protects turns.
    private static final float TARGET_FOLLOW_DISTANCE_CM = 135f;
    private static final float RESUME_APPROACH_DISTANCE_CM = 160f;
    private static final float TOO_CLOSE_DISTANCE_CM = 55f;
    private static final float RESUME_APPROACH_COVERAGE = 0.38f;
    private static final float STOP_APPROACH_COVERAGE = 0.54f;
    private static final float CENTER_TOLERANCE = 0.085f; // 8.5% deadzone prevents micro-stall jitter
    private static final float MIN_TURN_POWER = 0.70f;    // overcomes heavy chassis static friction
    private static final float MAX_TURN_POWER = 0.70f;

    public static final class Output {
        public final float left, right;
        public final String reason;
        public Output(float l, float r, String why) { left = l; right = r; reason = why; }
        public boolean stopped() { return left == 0f && right == 0f; }
    }

    /** Scales active follow outputs to 40% straight power and 55–70% while turning so motors never stall. */
    public static Output atConfiguredPower(Output output) {
        float peak = Math.max(Math.abs(output.left), Math.abs(output.right));
        if (peak <= 0.001f) return output;
        boolean turning = (output.left * output.right < 0f) || Math.abs(output.left - output.right) > 0.035f;
        float target;
        if (turning) {
            target = Math.max(MIN_TURN_POWER, Math.min(MAX_TURN_POWER, peak));
        } else {
            target = 0.40f;
        }
        float scale = target / peak;
        return new Output(output.left * scale, output.right * scale, output.reason);
    }

    private boolean active, locked, lost, approaching;
    private int acquireCount;
    private float candidateX, lastX;
    private long candidateAt, lastPoseAt;
    private float filteredX = 0.5f;

    public void start() { active = true; locked = false; lost = false; approaching = false; acquireCount = 0; candidateAt = lastPoseAt = 0; filteredX = 0.5f; }
    public void reset() { active = false; locked = false; lost = false; approaching = false; acquireCount = 0; candidateAt = lastPoseAt = 0; }

    public Output update(RobotTelemetry.Sample s, TabletVision.PersonPose p, long now) {
        if (!active) return stop("follow disarmed");
        if (s == null || !s.fresh(now)) return stop("waiting for fresh range sensors");
        if (lost) { start(); return stop("looking for a person again"); }
        boolean poseFresh = p != null && p.confidence >= 0.45f && now - p.atMs <= 700;
        if (!locked) {
            if (!poseFresh) { acquireCount = 0; candidateAt = 0; return stop("looking for a person to lock onto"); }
            if (candidateAt == 0 || p.atMs - candidateAt > 1000 || Math.abs(p.centerX - candidateX) > 0.28f) {
                acquireCount = 1; candidateX = p.centerX; candidateAt = p.atMs;
                return stop("person seen; confirming target");
            }
            if (p.atMs == candidateAt) return stop("person seen; waiting for another camera frame");
            candidateX = 0.5f * candidateX + 0.5f * p.centerX;
            candidateAt = p.atMs;
            acquireCount++;
            if (acquireCount < 3) return stop("confirming person target");
            locked = true;
            lastPoseAt = p.atMs;
            lastX = p.centerX;
            filteredX = p.centerX;
            approaching = p.estimatedDistanceCm > 0 ? p.estimatedDistanceCm > TARGET_FOLLOW_DISTANCE_CM : p.bodyCoverage < STOP_APPROACH_COVERAGE;
            return stop("person locked; estimating distance from body size");
        }
        if (!poseFresh) {
            if (lastPoseAt == 0 || now - lastPoseAt > 1800) lost = true;
            return stop(lost ? "person lost; confirming again" : "person temporarily out of view; stopped");
        }
        if (Math.abs(p.centerX - lastX) > 0.48f) { lost = true; return stop("target changed abruptly; stopped for reacquisition"); }
        lastX = p.centerX;
        lastPoseAt = p.atMs;
        filteredX = 0.55f * filteredX + 0.45f * p.centerX;

        if (s.frontEcho && s.frontCm <= 30f) return stop("front obstacle inside 30 cm safety margin");
        if ((s.leftEcho && s.leftCm < 24f) || (s.rightEcho && s.rightCm < 24f)) return stop("nearby side obstacle; holding position");

        float error = filteredX - 0.5f;
        if (Math.abs(error) > CENTER_TOLERANCE) {
            boolean right = error > 0;
            float side = right ? s.rightCm : s.leftCm;
            boolean sideEcho = right ? s.rightEcho : s.leftEcho;
            if ((sideEcho && side < 30f) || (s.rearEcho && s.rearCm < 22f))
                return stop("target off-center; nearby turn obstacle");
            float turn = Math.max(MIN_TURN_POWER, Math.min(MAX_TURN_POWER, Math.abs(error) * 2.5f));
            return right ? new Output(turn, -turn, "turning right to center person")
                         : new Output(-turn, turn, "turning left to center person");
        }

        float coverage = p.bodyCoverage, distance = p.estimatedDistanceCm;
        if (distance > 0) {
            if (distance <= TOO_CLOSE_DISTANCE_CM) return stop("person is very close by camera size; holding position");
            if (approaching && distance <= TARGET_FOLLOW_DISTANCE_CM) approaching = false;
            else if (!approaching && distance >= RESUME_APPROACH_DISTANCE_CM) approaching = true;
        } else {
            if (approaching && coverage >= STOP_APPROACH_COVERAGE) approaching = false;
            else if (!approaching && coverage <= RESUME_APPROACH_COVERAGE) approaching = true;
        }
        if (!approaching) {
            return stop("following distance reached · estimated " + Math.round(distance > 0 ? distance : 0)
                    + " cm · body height " + Math.round(coverage * 100) + "% of camera view");
        }
        float speed = 0.18f;
        float steer = Math.max(-0.35f, Math.min(0.35f, error * 1.25f));
        if ((steer < -0.04f && s.leftEcho && s.leftCm < 35f) || (steer > 0.04f && s.rightEcho && s.rightCm < 35f))
            return stop("steering side too close");
        float left = speed * (1f + steer), right = speed * (1f - steer), peak = Math.max(left, right);
        if (peak > 0.18f) { left *= 0.18f / peak; right *= 0.18f / peak; }
        return new Output(left, right, "approaching person · estimated " + Math.round(distance > 0 ? distance : 0)
                + " cm · 40% forward speed");
    }

    private Output stop(String reason) { return new Output(0f, 0f, reason); }
}
