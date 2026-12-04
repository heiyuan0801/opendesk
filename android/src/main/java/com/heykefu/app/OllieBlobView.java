package com.heykefu.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Ollie, the AI persona mark ported from ios/Opendesk/DesignSystem/Brand.swift (OllieMark):
 * glossy swirling violet blob with two white eyes. Breathes at rest, swirls faster while thinking,
 * hops in amber for approvals, cheers in green when done, and stills cleanly under Reduce Motion.
 */
final class OllieBlobView extends View {
    enum State { IDLE, THINKING, ATTENTION, DONE, MUTED }

    private final boolean dark;
    private final boolean showEyes;
    private final boolean reduceMotion;
    private State state = State.IDLE;

    private final Paint blobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eyePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix shaderMatrix = new Matrix();

    private SweepGradient cachedSweep;
    private State cachedSweepState;
    private float cachedSweepSize = -1f;

    private ValueAnimator ticker;
    private long startMs;
    private double timeSec;

    OllieBlobView(Context context) {
        this(context, false, State.IDLE, true);
    }

    OllieBlobView(Context context, boolean dark, State initialState, boolean showEyes) {
        super(context);
        this.dark = dark;
        this.state = initialState == null ? State.IDLE : initialState;
        this.showEyes = showEyes;
        this.reduceMotion = ShellTheme.reduceMotion(context);
        this.startMs = System.nanoTime() / 1_000_000L;
        rimPaint.setStyle(Paint.Style.STROKE);
        eyePaint.setStyle(Paint.Style.FILL);
        eyePaint.setColor(0xF0FFFFFF);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setState(State next) {
        State resolved = next == null ? State.IDLE : next;
        if (this.state == resolved) return;
        this.state = resolved;
        cachedSweep = null;
        invalidate();
    }

    State state() {
        return state;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!reduceMotion && ticker == null) {
            ticker = ValueAnimator.ofFloat(0f, 1f);
            ticker.setDuration(10_000L);
            ticker.setRepeatCount(ValueAnimator.INFINITE);
            ticker.setInterpolator(new LinearInterpolator());
            ticker.addUpdateListener(anim -> {
                long now = System.nanoTime() / 1_000_000L;
                timeSec = (now - startMs) / 1000.0;
                invalidate();
            });
            ticker.start();
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (ticker != null) {
            ticker.cancel();
            ticker = null;
        }
        super.onDetachedFromWindow();
    }

    private int[] palette() {
        return switch (state) {
            case ATTENTION -> new int[]{0xFFFDE68A, 0xFFF59E0B, 0xFFC2410C};
            case DONE -> new int[]{0xFFA7F3D0, 0xFF10B981, 0xFF047857};
            case MUTED -> dark
                    ? new int[]{0xFF6B6680, 0xFF464157, 0xFF2F2B3C}
                    : new int[]{0xFFE7E3F3, 0xFFA8A1BD, 0xFF7D7792};
            case IDLE, THINKING -> dark
                    ? new int[]{0xFFDDD3FF, 0xFF8B6CF6, 0xFF5131D0}
                    : new int[]{0xFFC9BCFF, 0xFF7048E8, 0xFF3F22A6};
        };
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        if (size <= 0f) return;

        double t = reduceMotion ? 0.0 : timeSec;
        int[] colors = palette();
        int cLight = colors[0];
        int cMid = colors[1];
        int cDeep = colors[2];

        double breathePeriod = state == State.THINKING ? 1.7 : (state == State.MUTED ? 9.0 : 4.8);
        double turnPeriod = state == State.THINKING ? 1.1 : 8.0;
        double phase = (t % breathePeriod) / breathePeriod * 2.0 * Math.PI;
        float sx = reduceMotion ? 1f : (float) (1.0 + 0.035 * Math.sin(phase));
        float sy = reduceMotion ? 1f : (float) (1.0 - 0.035 * Math.sin(phase));
        float turnDeg = reduceMotion ? 0f : (float) (((t % turnPeriod) / turnPeriod) * 360.0);
        float hop = (reduceMotion || state != State.ATTENTION) ? 0f
                : (float) (-Math.abs(Math.sin(t * Math.PI / 1.3)) * size * 0.07);
        double blinkCycle = (t % 5.2) / 5.2;
        float blink = (!reduceMotion && (state == State.IDLE || state == State.MUTED)
                && blinkCycle > 0.44 && blinkCycle < 0.48) ? 0.15f : 1.0f;
        float look = (!reduceMotion && state == State.THINKING)
                ? (float) (Math.sin(t * 2.0 * Math.PI / 1.6) * size * 0.035) : 0f;

        float cx = w / 2f;
        float cy = h / 2f + hop;
        float pad = size * 0.06f;
        float rx = (size / 2f) - pad;
        float ry = rx * 0.96f;

        if (cachedSweep == null || cachedSweepState != state || Math.abs(cachedSweepSize - size) > 0.5f) {
            cachedSweep = new SweepGradient(
                    cx + size * 0.04f, cy + size * 0.05f,
                    new int[]{cLight, cMid, cDeep, cMid, cLight},
                    new float[]{0f, 0.25f, 0.55f, 0.80f, 1f});
            cachedSweepState = state;
            cachedSweepSize = size;
            sheenPaint.setShader(new RadialGradient(
                    cx - size * 0.16f, cy - size * 0.20f, Math.max(1f, size * 0.28f),
                    new int[]{state == State.MUTED ? 0x80FFFFFF : 0xE8FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        }

        shaderMatrix.reset();
        shaderMatrix.setRotate(turnDeg, cx + size * 0.04f, cy + size * 0.05f);
        cachedSweep.setLocalMatrix(shaderMatrix);
        blobPaint.setShader(cachedSweep);

        canvas.save();
        canvas.scale(sx, sy, cx, cy);
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, blobPaint);

        // Soft glossy highlight
        canvas.save();
        canvas.rotate(-22f, cx - size * 0.16f, cy - size * 0.20f);
        canvas.drawOval(cx - size * 0.34f, cy - size * 0.34f, cx + size * 0.04f, cy - size * 0.06f, sheenPaint);
        canvas.restore();

        // Subtle rim
        rimPaint.setStrokeWidth(Math.max(1f, size * 0.03f));
        rimPaint.setColor((cDeep & 0x00FFFFFF) | 0x55000000);
        canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, rimPaint);
        canvas.restore();

        // Two eyes
        if (showEyes) {
            float eyeW = size * 0.105f;
            float baseH = state == State.DONE ? size * 0.06f : (state == State.ATTENTION ? size * 0.17f : size * 0.155f);
            float eyeH = Math.max(1.2f, baseH * blink);
            float gap = size * 0.15f;
            float eyeY = cy + size * 0.02f;
            float leftX = cx - gap * 0.5f - eyeW * 0.5f + look;
            float rightX = cx + gap * 0.5f + eyeW * 0.5f + look;
            float rad = eyeW * 0.5f;
            canvas.drawRoundRect(leftX - eyeW / 2f, eyeY - eyeH / 2f, leftX + eyeW / 2f, eyeY + eyeH / 2f, rad, rad, eyePaint);
            canvas.drawRoundRect(rightX - eyeW / 2f, eyeY - eyeH / 2f, rightX + eyeW / 2f, eyeY + eyeH / 2f, rad, rad, eyePaint);
        }
    }

    /** Crisp 24-unit vector icons specific to the Ollie assistant surface (no edits to UiIcon). */
    static final class Icon extends Drawable {
        private final String name;
        private final int pixels;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

        Icon(String name, int color, int pixels) {
            this.name = name;
            this.pixels = pixels;
            ink.setColor(color);
            ink.setStrokeWidth(1.75f);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            int saved = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f);
            switch (name) {
                case "history" -> {
                    canvas.drawArc(4.5f, 4.5f, 19.5f, 19.5f, -140f, 290f, false, ink);
                    line(canvas, 4.5f, 5.5f, 4.5f, 10f, 9f, 10f);
                    line(canvas, 12f, 8.2f, 12f, 12.2f, 15f, 14f);
                }
                case "compose" -> {
                    line(canvas, 13.5f, 4.5f, 6f, 4.5f, 6f, 18.5f, 19.5f, 18.5f, 19.5f, 11f);
                    line(canvas, 10.5f, 14f, 19f, 5.5f);
                    line(canvas, 17f, 4f, 20.5f, 7.5f);
                }
                case "pencil" -> {
                    line(canvas, 4.5f, 19.5f, 8.5f, 18.5f, 19f, 8f, 16f, 5f, 5.5f, 15.5f, 4.5f, 19.5f);
                    line(canvas, 13.5f, 7.5f, 16.5f, 10.5f);
                }
                case "stop" -> {
                    ink.setStyle(Paint.Style.FILL);
                    canvas.drawRoundRect(7f, 7f, 17f, 17f, 2.2f, 2.2f, ink);
                    ink.setStyle(Paint.Style.STROKE);
                }
                case "share" -> {
                    line(canvas, 12f, 15f, 12f, 4.5f);
                    line(canvas, 8f, 8.5f, 12f, 4.5f, 16f, 8.5f);
                    line(canvas, 5.5f, 12.5f, 5.5f, 19.5f, 18.5f, 19.5f, 18.5f, 12.5f);
                }
                case "flame" -> {
                    Path p = new Path();
                    p.moveTo(12f, 3.5f);
                    p.cubicTo(16f, 7.5f, 18.5f, 10.5f, 18.5f, 14.2f);
                    p.cubicTo(18.5f, 18f, 15.6f, 20.5f, 12f, 20.5f);
                    p.cubicTo(8.4f, 20.5f, 5.5f, 18f, 5.5f, 14.2f);
                    p.cubicTo(5.5f, 11.5f, 7.2f, 9.2f, 9f, 7.4f);
                    p.cubicTo(9.2f, 9.4f, 10.2f, 10.2f, 11f, 10.5f);
                    p.cubicTo(10.8f, 7.8f, 11.4f, 5.4f, 12f, 3.5f);
                    canvas.drawPath(p, ink);
                }
                case "bolt" -> line(canvas, 13.5f, 3.5f, 6f, 13f, 11.5f, 13f, 10.5f, 20.5f, 18f, 11f, 12.5f, 11f, 13.5f, 3.5f);
                case "arrow_right" -> {
                    line(canvas, 4.5f, 12f, 19.5f, 12f);
                    line(canvas, 14f, 6.5f, 19.5f, 12f, 14f, 17.5f);
                }
                case "return_key" -> {
                    line(canvas, 18.5f, 6.5f, 18.5f, 13.5f, 6f, 13.5f);
                    line(canvas, 10f, 9.5f, 6f, 13.5f, 10f, 17.5f);
                }
                case "paperplane" -> {
                    line(canvas, 20f, 4.5f, 3.5f, 11f, 10.5f, 13.5f, 13f, 20.5f, 20f, 4.5f);
                    line(canvas, 10.5f, 13.5f, 20f, 4.5f);
                }
                case "link" -> {
                    line(canvas, 10f, 14f, 14f, 10f);
                    Path p1 = new Path();
                    p1.moveTo(8.5f, 11.5f);
                    p1.lineTo(6.5f, 13.5f);
                    p1.cubicTo(4.5f, 15.5f, 4.5f, 17.5f, 6.5f, 19f);
                    p1.cubicTo(8f, 20.5f, 10.5f, 20f, 12f, 18.5f);
                    p1.lineTo(13.5f, 17f);
                    canvas.drawPath(p1, ink);
                    Path p2 = new Path();
                    p2.moveTo(15.5f, 12.5f);
                    p2.lineTo(17.5f, 10.5f);
                    p2.cubicTo(19.5f, 8.5f, 19.5f, 6.5f, 17.5f, 5f);
                    p2.cubicTo(16f, 3.5f, 13.5f, 4f, 12f, 5.5f);
                    p2.lineTo(10.5f, 7f);
                    canvas.drawPath(p2, ink);
                }
                case "copy" -> {
                    canvas.drawRoundRect(8.5f, 8.5f, 19.5f, 19.5f, 2f, 2f, ink);
                    line(canvas, 15.5f, 8.5f, 15.5f, 4.5f, 4.5f, 4.5f, 4.5f, 15.5f, 8.5f, 15.5f);
                }
                case "arrow_down" -> {
                    line(canvas, 12f, 5f, 12f, 19f);
                    line(canvas, 6.5f, 13.5f, 12f, 19f, 17.5f, 13.5f);
                }
                case "clock" -> {
                    canvas.drawCircle(12f, 12f, 8.5f, ink);
                    line(canvas, 12f, 7.5f, 12f, 12f, 15.5f, 14f);
                }
                default -> {
                    canvas.drawCircle(12f, 12f, 8f, ink);
                }
            }
            canvas.restoreToCount(saved);
        }

        private void line(Canvas canvas, float... pts) {
            Path p = new Path();
            p.moveTo(pts[0], pts[1]);
            for (int i = 2; i < pts.length; i += 2) p.lineTo(pts[i], pts[i + 1]);
            canvas.drawPath(p, ink);
        }

        @Override public int getIntrinsicWidth() { return pixels; }
        @Override public int getIntrinsicHeight() { return pixels; }
        @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); }
        @SuppressWarnings("deprecation")
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
