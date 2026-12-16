package com.livingschool.os;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * Live 2D occupancy grid radar view for AI driving mode.
 * Renders explored free space, remembered ultrasonic walls, robot trajectory,
 * live 4-way sonar beams, and front-camera semantic landmarks.
 */
public final class LocalMapView extends View {
    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint freePaint = new Paint();
    private final Paint visitedPaint = new Paint();
    private final Paint occupiedPaint = new Paint();
    private final Paint trailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint robotFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint robotStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint landmarkDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint landmarkText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBg = new Paint();
    private final Paint hudText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path robotArrow = new Path();

    private volatile LocalEnvironmentMap.Snapshot snapshot;
    private final float density;

    public LocalMapView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);

        bgPaint.setColor(0xFF0A120F);
        gridPaint.setColor(0x2839FF88);
        gridPaint.setStrokeWidth(1f * density);

        freePaint.setColor(0xFF154735);
        visitedPaint.setColor(0xFF1E6B50);
        occupiedPaint.setColor(0xFFFF5252);

        trailPaint.setColor(0xCC39FF88);
        trailPaint.setStyle(Paint.Style.STROKE);
        trailPaint.setStrokeWidth(2.2f * density);
        trailPaint.setStrokeCap(Paint.Cap.ROUND);
        trailPaint.setStrokeJoin(Paint.Join.ROUND);

        rayPaint.setColor(0x6680FFE0);
        rayPaint.setStrokeWidth(1.4f * density);

        robotFill.setColor(0xFF39FF88);
        robotFill.setStyle(Paint.Style.FILL);
        robotStroke.setColor(Color.WHITE);
        robotStroke.setStyle(Paint.Style.STROKE);
        robotStroke.setStrokeWidth(1.5f * density);

        landmarkDot.setColor(0xFFFFD54F);
        landmarkText.setColor(0xFFFFF3C4);
        landmarkText.setTextSize(8.5f * density);

        hudBg.setColor(0xAA060C09);
        hudText.setColor(0xFFE6FFF0);
        hudText.setTextSize(9.5f * density);
        hudText.setFakeBoldText(true);
    }

    public void setSnapshot(LocalEnvironmentMap.Snapshot value) {
        snapshot = value;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        canvas.drawRect(0, 0, w, h, bgPaint);

        float hudH = 22f * density;
        float mapTop = hudH;
        float availW = w;
        float availH = Math.max(1f, h - mapTop);
        float side = Math.min(availW, availH);
        float left = (availW - side) * 0.5f;
        float top = mapTop + (availH - side) * 0.5f;

        LocalEnvironmentMap.Snapshot s = snapshot;
        if (s == null) {
            canvas.drawRect(0, 0, w, hudH, hudBg);
            canvas.drawText("2D ENVIRONMENT MAP · WAITING FOR SENSORS", 8f * density, 15f * density, hudText);
            return;
        }

        int n = s.gridSize;
        float cellPx = side / n;

        // Draw subtle 50 cm gridlines (every 5 cells).
        for (int i = 0; i <= n; i += 5) {
            float x = left + i * cellPx;
            float y = top + i * cellPx;
            canvas.drawLine(x, top, x, top + side, gridPaint);
            canvas.drawLine(left, y, left + side, y, gridPaint);
        }

        // Draw occupancy grid cells.
        for (int gy = 0; gy < n; gy++) {
            float cy = top + gy * cellPx;
            int row = gy * n;
            for (int gx = 0; gx < n; gx++) {
                byte v = s.cells[row + gx];
                if (v == LocalEnvironmentMap.CELL_UNKNOWN) continue;
                float cx = left + gx * cellPx;
                Paint p = v == LocalEnvironmentMap.CELL_OCCUPIED ? occupiedPaint
                        : v == LocalEnvironmentMap.CELL_VISITED ? visitedPaint : freePaint;
                canvas.drawRect(cx, cy, cx + cellPx + 0.5f, cy + cellPx + 0.5f, p);
            }
        }

        // Draw breadcrumb path.
        if (s.trailX != null && s.trailX.length >= 2) {
            for (int i = 1; i < s.trailX.length; i++) {
                float x1 = worldXToScreen(s.trailX[i - 1], left, cellPx);
                float y1 = worldYToScreen(s.trailY[i - 1], top, cellPx);
                float x2 = worldXToScreen(s.trailX[i], left, cellPx);
                float y2 = worldYToScreen(s.trailY[i], top, cellPx);
                canvas.drawLine(x1, y1, x2, y2, trailPaint);
            }
        }

        // Draw live 4-way sonar beams from robot center.
        float rx = worldXToScreen(s.xCm, left, cellPx);
        float ry = worldYToScreen(s.yCm, top, cellPx);
        drawRay(canvas, rx, ry, s.headingRad, s.frontCm, s.frontEcho, cellPx, s.cellCm);
        drawRay(canvas, rx, ry, s.headingRad + (float) Math.PI, s.rearCm, s.rearEcho, cellPx, s.cellCm);
        drawRay(canvas, rx, ry, s.headingRad - (float) (Math.PI * 0.5), s.leftCm, s.leftEcho, cellPx, s.cellCm);
        drawRay(canvas, rx, ry, s.headingRad + (float) (Math.PI * 0.5), s.rightCm, s.rightEcho, cellPx, s.cellCm);

        // Draw camera-detected object landmarks.
        if (s.landmarks != null) {
            for (LocalEnvironmentMap.Landmark lm : s.landmarks) {
                float lx = worldXToScreen(lm.xCm, left, cellPx);
                float ly = worldYToScreen(lm.yCm, top, cellPx);
                canvas.drawCircle(lx, ly, 3.2f * density, landmarkDot);
                canvas.drawText(lm.label, lx + 4.5f * density, ly + 3f * density, landmarkText);
            }
        }

        // Draw robot triangle pointing along headingRad.
        float rSize = Math.max(6f * density, cellPx * 1.9f);
        float sin = (float) Math.sin(s.headingRad);
        float cos = (float) Math.cos(s.headingRad);
        float tipX = rx + sin * rSize;
        float tipY = ry - cos * rSize;
        float backX = rx - sin * (rSize * 0.65f);
        float backY = ry + cos * (rSize * 0.65f);
        float perpX = cos * (rSize * 0.65f);
        float perpY = sin * (rSize * 0.65f);

        robotArrow.reset();
        robotArrow.moveTo(tipX, tipY);
        robotArrow.lineTo(backX + perpX, backY + perpY);
        robotArrow.lineTo(backX - perpX, backY - perpY);
        robotArrow.close();
        canvas.drawPath(robotArrow, robotFill);
        canvas.drawPath(robotArrow, robotStroke);

        // Top HUD bar.
        canvas.drawRect(0, 0, w, hudH, hudBg);
        canvas.drawText("2D MAP · " + s.summary(), 8f * density, 15f * density, hudText);
    }

    private void drawRay(Canvas canvas, float rx, float ry, float angle, float cm, boolean echo, float cellPx, float cellCm) {
        float dist = Math.min(cm, echo ? 220f : 110f);
        float px = (dist / cellCm) * cellPx;
        float ex = rx + (float) Math.sin(angle) * px;
        float ey = ry - (float) Math.cos(angle) * px;
        canvas.drawLine(rx, ry, ex, ey, rayPaint);
    }

    private static float worldXToScreen(float xCm, float left, float cellPx) {
        return left + (LocalEnvironmentMap.CENTER + xCm / LocalEnvironmentMap.CELL_CM + 0.5f) * cellPx;
    }

    private static float worldYToScreen(float yCm, float top, float cellPx) {
        return top + (LocalEnvironmentMap.CENTER - yCm / LocalEnvironmentMap.CELL_CM + 0.5f) * cellPx;
    }
}
