package com.livingschool.os;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight 2D occupancy grid map built from dead-reckoned motion commands,
 * 4-direction ultrasonic history (front/back/left/right), and front-camera labels.
 *
 * Coordinate frame:
 *   - Origin (0, 0) is the robot's starting position at the center of the grid.
 *   - headingRad = 0 faces +Y (up on the minimap).
 *   - Positive headingRad rotates clockwise (turning RIGHT, matching Esp32WebControl).
 */
public final class LocalEnvironmentMap {
    public static final int GRID_SIZE = 60;
    public static final float CELL_CM = 10f; // 60 x 10 cm = 6 m x 6 m local map
    public static final int CENTER = GRID_SIZE / 2;

    public static final byte CELL_UNKNOWN = 0;
    public static final byte CELL_FREE = 1;
    public static final byte CELL_OCCUPIED = 2;
    public static final byte CELL_VISITED = 3;

    // Approximate Elegoo V4 speeds (easy to tune after a floor test):
    // 40% straight power (~0.40) -> ~25 cm/s; 70% turn power (~0.70) -> ~90 deg/s.
    public static final float FULL_STRAIGHT_CM_PER_SEC = 62f;
    public static final float FULL_TURN_RAD_PER_SEC = (float) (Math.PI / 1.40);

    private static final float MAX_SONAR_RANGE_CM = 220f;
    private static final float ROBOT_SENSOR_OFFSET_CM = 14f;
    private static final float HALF_SPAN_CM = (CENTER - 2) * CELL_CM;
    private static final int MAX_TRAIL_POINTS = 240;
    private static final int MAX_LANDMARKS = 16;

    public static final class Landmark {
        public final String label;
        public final float xCm, yCm;
        public final long seenAtMs;

        public Landmark(String label, float xCm, float yCm, long seenAtMs) {
            this.label = label;
            this.xCm = xCm;
            this.yCm = yCm;
            this.seenAtMs = seenAtMs;
        }
    }

    public static final class Snapshot {
        public final int gridSize;
        public final float cellCm;
        public final byte[] cells;
        public final float xCm, yCm, headingRad;
        public final float frontCm, rearCm, leftCm, rightCm;
        public final boolean frontEcho, rearEcho, leftEcho, rightEcho;
        public final float[] trailX, trailY;
        public final List<Landmark> landmarks;
        public final int freeCount, occupiedCount, visitedCount;
        public final int exploredPercent;

        Snapshot(int gridSize, float cellCm, byte[] cells, float xCm, float yCm, float headingRad,
                 float frontCm, float rearCm, float leftCm, float rightCm,
                 boolean frontEcho, boolean rearEcho, boolean leftEcho, boolean rightEcho,
                 float[] trailX, float[] trailY, List<Landmark> landmarks,
                 int freeCount, int occupiedCount, int visitedCount) {
            this.gridSize = gridSize;
            this.cellCm = cellCm;
            this.cells = cells;
            this.xCm = xCm;
            this.yCm = yCm;
            this.headingRad = headingRad;
            this.frontCm = frontCm;
            this.rearCm = rearCm;
            this.leftCm = leftCm;
            this.rightCm = rightCm;
            this.frontEcho = frontEcho;
            this.rearEcho = rearEcho;
            this.leftEcho = leftEcho;
            this.rightEcho = rightEcho;
            this.trailX = trailX;
            this.trailY = trailY;
            this.landmarks = landmarks;
            this.freeCount = freeCount;
            this.occupiedCount = occupiedCount;
            this.visitedCount = visitedCount;
            int known = freeCount + occupiedCount;
            this.exploredPercent = Math.min(100, Math.round((known * 100f) / (gridSize * gridSize)));
        }

        public String summary() {
            int deg = ((Math.round((float) Math.toDegrees(headingRad)) % 360) + 360) % 360;
            return String.format(Locale.US, "Pose (%.0f, %.0f) cm · %d° · Map %d%% (%d walls)",
                    xCm, yCm, deg, exploredPercent, occupiedCount);
        }
    }

    private final float[] logOdds = new float[GRID_SIZE * GRID_SIZE];
    private final int[] visits = new int[GRID_SIZE * GRID_SIZE];
    private final float[] trailX = new float[MAX_TRAIL_POINTS];
    private final float[] trailY = new float[MAX_TRAIL_POINTS];
    private final List<Landmark> landmarks = new ArrayList<>();

    private int trailCount;
    private float xCm, yCm, headingRad;
    private long lastMotionMs;
    private float lastFrontCm = 275f, lastRearCm = 275f, lastLeftCm = 275f, lastRightCm = 275f;
    private boolean lastFrontEcho, lastRearEcho, lastLeftEcho, lastRightEcho;

    public LocalEnvironmentMap() {
        reset();
    }

    public synchronized void reset() {
        Arrays.fill(logOdds, 0f);
        Arrays.fill(visits, 0);
        landmarks.clear();
        xCm = 0f;
        yCm = 0f;
        headingRad = 0f;
        lastMotionMs = 0L;
        trailCount = 0;
        recordTrail(0f, 0f);
        markRobotFootprint();
    }

    /** Integrates the actual motor command sent to the wheels into estimated (x, y, heading). */
    public synchronized void updateMotion(float leftPower, float rightPower, long nowMs) {
        if (lastMotionMs == 0L) {
            lastMotionMs = nowMs;
            return;
        }
        long dtMs = nowMs - lastMotionMs;
        lastMotionMs = nowMs;
        if (dtMs <= 0L) return;
        float dtSec = Math.min(0.60f, dtMs / 1000f);

        float linear = (leftPower + rightPower) * 0.5f;
        float angular = (leftPower - rightPower) * 0.5f; // + = right turn (clockwise)

        if (Math.abs(angular) > 0.02f) {
            headingRad = wrapAngle(headingRad + angular * FULL_TURN_RAD_PER_SEC * dtSec);
        }
        if (Math.abs(linear) > 0.02f) {
            float distCm = linear * FULL_STRAIGHT_CM_PER_SEC * dtSec;
            xCm = clamp(xCm + (float) Math.sin(headingRad) * distCm, -HALF_SPAN_CM, HALF_SPAN_CM);
            yCm = clamp(yCm + (float) Math.cos(headingRad) * distCm, -HALF_SPAN_CM, HALF_SPAN_CM);
            recordTrail(xCm, yCm);
            markRobotFootprint();
        }
    }

    /** Fuses one 4-way ultrasonic reading into the 2D log-odds occupancy grid. */
    public synchronized void integrateSonar(RobotTelemetry.Sample s, long nowMs) {
        if (s == null) return;
        // Mild decay so old dead-reckoned drift fades naturally while fresh walls stay sharp.
        for (int i = 0; i < logOdds.length; i++) {
            logOdds[i] *= 0.994f;
        }
        lastFrontCm = s.frontCm;
        lastRearCm = s.rearCm;
        lastLeftCm = s.leftCm;
        lastRightCm = s.rightCm;
        lastFrontEcho = s.frontEcho;
        lastRearEcho = s.rearEcho;
        lastLeftEcho = s.leftEcho;
        lastRightEcho = s.rightEcho;

        castRay(headingRad, s.frontCm, s.frontEcho);
        castRay(headingRad + (float) Math.PI, s.rearCm, s.rearEcho);
        castRay(headingRad - (float) (Math.PI * 0.5), s.leftCm, s.leftEcho);
        castRay(headingRad + (float) (Math.PI * 0.5), s.rightCm, s.rightEcho);
        markRobotFootprint();
    }

    /** Projects a front-camera label (e.g. person, chair, door) onto the map in front of the robot. */
    public synchronized void stampCameraObject(String label, float frontCm, boolean frontEcho, long nowMs) {
        if (label == null) return;
        String clean = label.trim();
        if (clean.isEmpty()) return;
        float dist = (frontEcho && frontCm > 20f && frontCm < MAX_SONAR_RANGE_CM) ? frontCm : 110f;
        float ox = clamp(xCm + (float) Math.sin(headingRad) * (dist + ROBOT_SENSOR_OFFSET_CM), -HALF_SPAN_CM, HALF_SPAN_CM);
        float oy = clamp(yCm + (float) Math.cos(headingRad) * (dist + ROBOT_SENSOR_OFFSET_CM), -HALF_SPAN_CM, HALF_SPAN_CM);
        for (int i = 0; i < landmarks.size(); i++) {
            Landmark existing = landmarks.get(i);
            float dx = existing.xCm - ox, dy = existing.yCm - oy;
            if (existing.label.equalsIgnoreCase(clean) && dx * dx + dy * dy < 45f * 45f) {
                landmarks.set(i, new Landmark(clean, 0.6f * existing.xCm + 0.4f * ox, 0.6f * existing.yCm + 0.4f * oy, nowMs));
                return;
            }
        }
        if (landmarks.size() >= MAX_LANDMARKS) landmarks.remove(0);
        landmarks.add(new Landmark(clean, ox, oy, nowMs));
    }

    /**
     * Scores a candidate heading relative to the robot's current heading.
     * Higher scores mean: clear of known obstacles, fewer prior visits, more unexplored space.
     */
    public synchronized float directionScore(float relativeAngleRad, float lookaheadCm) {
        float angle = headingRad + relativeAngleRad;
        float sin = (float) Math.sin(angle);
        float cos = (float) Math.cos(angle);
        float score = 0f;
        int steps = Math.max(2, Math.round(lookaheadCm / CELL_CM));
        for (int step = 2; step <= steps; step++) {
            float d = step * CELL_CM + ROBOT_SENSOR_OFFSET_CM;
            int idx = worldToIndex(xCm + sin * d, yCm + cos * d);
            if (idx < 0) {
                score -= 2.5f;
                break;
            }
            float lo = logOdds[idx];
            if (lo > 0.65f) {
                // Wall remembered in this direction -> penalize strongly and stop marching through wall.
                score -= 4.5f * ((steps - step + 1f) / steps);
                break;
            } else if (lo < -0.35f) {
                // Known free cell: reward open space, but slightly discourage re-treading visited cells.
                int v = visits[idx];
                score += 1.0f - Math.min(0.85f, v * 0.22f);
            } else {
                // Unexplored frontier cell: high bonus to encourage exploring new room areas!
                score += 1.35f;
            }
        }
        return score;
    }

    public synchronized float xCm() { return xCm; }
    public synchronized float yCm() { return yCm; }
    public synchronized float headingRad() { return headingRad; }

    public synchronized Snapshot snapshot() {
        byte[] cells = new byte[GRID_SIZE * GRID_SIZE];
        int free = 0, occ = 0, vis = 0;
        for (int i = 0; i < logOdds.length; i++) {
            if (logOdds[i] > 0.65f) {
                cells[i] = CELL_OCCUPIED;
                occ++;
            } else if (visits[i] > 0) {
                cells[i] = CELL_VISITED;
                vis++;
                free++;
            } else if (logOdds[i] < -0.35f) {
                cells[i] = CELL_FREE;
                free++;
            } else {
                cells[i] = CELL_UNKNOWN;
            }
        }
        return new Snapshot(
                GRID_SIZE, CELL_CM, cells, xCm, yCm, headingRad,
                lastFrontCm, lastRearCm, lastLeftCm, lastRightCm,
                lastFrontEcho, lastRearEcho, lastLeftEcho, lastRightEcho,
                Arrays.copyOf(trailX, trailCount),
                Arrays.copyOf(trailY, trailCount),
                Collections.unmodifiableList(new ArrayList<>(landmarks)),
                free, occ, vis);
    }

    private void castRay(float angle, float measuredCm, boolean hasEcho) {
        if (measuredCm <= 1f || Float.isNaN(measuredCm)) return;
        float clamped = Math.min(measuredCm, MAX_SONAR_RANGE_CM);
        float sin = (float) Math.sin(angle);
        float cos = (float) Math.cos(angle);
        // Mark clear corridor cells along the sonar beam.
        float freeLimit = hasEcho ? Math.max(0f, clamped - CELL_CM * 0.7f) : Math.min(clamped, 140f);
        for (float d = CELL_CM; d <= freeLimit; d += CELL_CM * 0.75f) {
            int idx = worldToIndex(xCm + sin * (d + ROBOT_SENSOR_OFFSET_CM), yCm + cos * (d + ROBOT_SENSOR_OFFSET_CM));
            if (idx < 0) break;
            logOdds[idx] = Math.max(-3.0f, logOdds[idx] - 0.42f);
        }
        // Mark obstacle hit cell if a genuine echo returned inside reliable range.
        if (hasEcho && measuredCm <= MAX_SONAR_RANGE_CM) {
            int hitIdx = worldToIndex(xCm + sin * (measuredCm + ROBOT_SENSOR_OFFSET_CM), yCm + cos * (measuredCm + ROBOT_SENSOR_OFFSET_CM));
            if (hitIdx >= 0) {
                logOdds[hitIdx] = Math.min(4.0f, logOdds[hitIdx] + 1.45f);
            }
        }
    }

    private void markRobotFootprint() {
        int idx = worldToIndex(xCm, yCm);
        if (idx >= 0) {
            logOdds[idx] = Math.max(-3.0f, logOdds[idx] - 0.8f);
            visits[idx] = Math.min(visits[idx] + 1, 50);
        }
    }

    private void recordTrail(float x, float y) {
        if (trailCount > 0) {
            float dx = x - trailX[trailCount - 1], dy = y - trailY[trailCount - 1];
            if (dx * dx + dy * dy < 16f) return; // record every ~4 cm moved
        }
        if (trailCount == MAX_TRAIL_POINTS) {
            System.arraycopy(trailX, 1, trailX, 0, MAX_TRAIL_POINTS - 1);
            System.arraycopy(trailY, 1, trailY, 0, MAX_TRAIL_POINTS - 1);
            trailCount--;
        }
        trailX[trailCount] = x;
        trailY[trailCount] = y;
        trailCount++;
    }

    public static int worldToGridX(float xCm) {
        return CENTER + Math.round(xCm / CELL_CM);
    }

    public static int worldToGridY(float yCm) {
        return CENTER - Math.round(yCm / CELL_CM); // +Y faces up on screen
    }

    private static int worldToIndex(float xCm, float yCm) {
        int gx = worldToGridX(xCm);
        int gy = worldToGridY(yCm);
        if (gx < 0 || gx >= GRID_SIZE || gy < 0 || gy >= GRID_SIZE) return -1;
        return gy * GRID_SIZE + gx;
    }

    private static float wrapAngle(float a) {
        while (a > Math.PI) a -= (float) (2.0 * Math.PI);
        while (a < -Math.PI) a += (float) (2.0 * Math.PI);
        return a;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
