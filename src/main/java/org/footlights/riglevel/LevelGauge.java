package org.footlights.riglevel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Two-axis inclinometer. Both axes use the selected tolerance as the target size. */
final class LevelGauge extends View {
    private static final int TRACK = 0xff30454e;
    private static final int RING = 0xff527080;
    private static final int GOOD = 0xff63ddba;
    private static final int AMBER = 0xffffc981;
    private static final int PREVIEW = 0xffa2bec7;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float pitch;
    private float roll;
    private float tolerance = 3f;
    private boolean hasSample;
    private boolean confirmed;
    private boolean aligned;

    LevelGauge(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void update(float pitch, float roll, float tolerance, boolean confirmed, boolean aligned) {
        if (hasSample && this.pitch == pitch && this.roll == roll && this.tolerance == tolerance
                && this.confirmed == confirmed && this.aligned == aligned) return;
        this.pitch = pitch;
        this.roll = roll;
        this.tolerance = tolerance;
        this.confirmed = confirmed;
        this.aligned = aligned;
        hasSample = true;
        invalidate();
    }

    void clear() {
        if (!hasSample) return;
        hasSample = false;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() * 0.5f;
        float cy = getHeight() * 0.5f;
        float radius = Math.min(cx, cy) * 0.87f;
        if (radius <= 0) return;
        float unit = radius / (tolerance * 3f);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff101b23);
        canvas.drawCircle(cx, cy, radius, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(TRACK);
        canvas.drawCircle(cx, cy, radius * 0.68f, paint);
        canvas.drawLine(cx - radius, cy, cx + radius, cy, paint);
        canvas.drawLine(cx, cy - radius, cx, cy + radius, paint);
        paint.setColor(RING);
        canvas.drawCircle(cx, cy, radius, paint);

        float target = unit * tolerance;
        paint.setColor(hasSample && confirmed && aligned ? GOOD : RING);
        canvas.drawRoundRect(cx - target, cy - target, cx + target, cy + target, dp(4), dp(4), paint);

        float notch = dp(5);
        for (int i = -2; i <= 2; i++) {
            float tick = i * target;
            canvas.drawLine(cx + tick, cy - notch, cx + tick, cy + notch, paint);
            canvas.drawLine(cx - notch, cy + tick, cx + notch, cy + tick, paint);
        }
        if (!hasSample) return;

        float dx = roll * unit;
        float dy = -pitch * unit;
        float magnitude = (float) Math.hypot(dx, dy);
        float clamp = radius - dp(9);
        if (magnitude > clamp && clamp > 0) {
            dx *= clamp / magnitude;
            dy *= clamp / magnitude;
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(confirmed ? (aligned ? GOOD : AMBER) : PREVIEW);
        canvas.drawCircle(cx + dx, cy + dy, dp(8), paint);
        paint.setColor(0xff142a30);
        canvas.drawCircle(cx + dx, cy + dy, dp(2), paint);
    }

    private float dp(int dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
