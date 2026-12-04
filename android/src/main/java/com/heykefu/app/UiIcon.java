package com.heykefu.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;

/** Crisp monochrome workspace glyphs + Ollie violet blob on a 24-unit grid. */
final class UiIcon extends Drawable {
    private final String symbol;
    private final int color;
    private final int pixels;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

    UiIcon(String symbol, int color, int pixels) {
        this.symbol = symbol;
        this.color = color;
        this.pixels = pixels;
        ink.setColor(color);
        ink.setStrokeWidth(1.7f);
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
        switch (symbol) {
            case "menu" -> {
                line(canvas, 3.5f, 6, 20.5f, 6);
                line(canvas, 3.5f, 12, 16.5f, 12);
                line(canvas, 3.5f, 18, 12.5f, 18);
            }
            case "back" -> line(canvas, 15, 5, 8, 12, 15, 19);
            case "chevron" -> line(canvas, 9.5f, 5.5f, 15.5f, 12, 9.5f, 18.5f);
            case "down" -> line(canvas, 6.5f, 9.5f, 12, 15, 17.5f, 9.5f);
            case "up" -> line(canvas, 6.5f, 14.5f, 12, 9, 17.5f, 14.5f);
            case "chevron_up_down" -> {
                line(canvas, 8, 9, 12, 5, 16, 9);
                line(canvas, 8, 15, 12, 19, 16, 15);
            }
            case "plus" -> { line(canvas, 12, 4.5f, 12, 19.5f); line(canvas, 4.5f, 12, 19.5f, 12); }
            case "check" -> line(canvas, 4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f);
            case "filter" -> {
                line(canvas, 3.5f, 6.5f, 20.5f, 6.5f);
                line(canvas, 6.5f, 12, 17.5f, 12);
                line(canvas, 9.5f, 17.5f, 14.5f, 17.5f);
            }
            case "more" -> dots(canvas);
            case "search" -> { canvas.drawCircle(10.5f, 10.5f, 6, ink); line(canvas, 15, 15, 20, 20); }
            case "inbox" -> inbox(canvas, false);
            case "inbox_fill" -> inbox(canvas, true);
            case "mail" -> mail(canvas, false);
            case "mail_fill" -> mail(canvas, true);
            case "bell" -> bell(canvas, false);
            case "bell_fill" -> bell(canvas, true);
            case "account" -> account(canvas, false);
            case "account_fill" -> account(canvas, true);
            case "ollie" -> ollie(canvas);
            case "logo" -> logo(canvas);
            case "refresh" -> {
                canvas.drawArc(4.5f, 4.5f, 19.5f, 19.5f, 25, 300, false, ink);
                line(canvas, 19.5f, 4.5f, 19.5f, 9.5f, 14.5f, 9.5f);
            }
            case "reply" -> {
                line(canvas, 9, 6, 3.5f, 11, 9, 16);
                Path curve = new Path();
                curve.moveTo(4, 11);
                curve.cubicTo(13, 10, 19, 11, 20, 18);
                canvas.drawPath(curve, ink);
            }
            case "note" -> {
                canvas.drawRoundRect(5, 3.5f, 19, 20.5f, 2.2f, 2.2f, ink);
                line(canvas, 8, 8.5f, 16, 8.5f);
                line(canvas, 8, 12.5f, 16, 12.5f);
            }
            case "paperclip" -> {
                Path clip = new Path();
                clip.moveTo(8.7f, 13.7f);
                clip.lineTo(14.8f, 7.6f);
                clip.cubicTo(17.1f, 5.3f, 20.3f, 8.4f, 18f, 10.7f);
                clip.lineTo(10.5f, 18.2f);
                clip.cubicTo(6.7f, 22f, 1.5f, 16.7f, 5.3f, 12.9f);
                clip.lineTo(13.5f, 4.7f);
                canvas.drawPath(clip, ink);
            }
            case "photo" -> {
                canvas.drawRoundRect(3.5f, 4.5f, 20.5f, 19.5f, 2.3f, 2.3f, ink);
                canvas.drawCircle(9, 9, 1.5f, ink);
                line(canvas, 4, 16.5f, 8, 12.5f, 12.5f, 17, 16.5f, 12, 20.5f, 16);
            }
            case "video" -> {
                canvas.drawRoundRect(3.5f, 5, 20.5f, 19, 2.5f, 2.5f, ink);
                line(canvas, 10, 9, 15, 12, 10, 15, 10, 9);
            }
            case "send" -> {
                line(canvas, 12, 19.5f, 12, 4.5f);
                line(canvas, 5.5f, 11, 12, 4.5f, 18.5f, 11);
            }
            case "close" -> { line(canvas, 6.5f, 6.5f, 17.5f, 17.5f); line(canvas, 6.5f, 17.5f, 17.5f, 6.5f); }
            case "eye" -> {
                Path p = new Path();
                p.moveTo(2.5f, 12);
                p.cubicTo(5.5f, 6.5f, 18.5f, 6.5f, 21.5f, 12);
                p.cubicTo(18.5f, 17.5f, 5.5f, 17.5f, 2.5f, 12);
                canvas.drawPath(p, ink);
                canvas.drawCircle(12, 12, 2.7f, ink);
            }
            case "eye_off" -> {
                Path p = new Path();
                p.moveTo(2.5f, 12);
                p.cubicTo(5.5f, 6.5f, 18.5f, 6.5f, 21.5f, 12);
                p.cubicTo(18.5f, 17.5f, 5.5f, 17.5f, 2.5f, 12);
                canvas.drawPath(p, ink);
                line(canvas, 4, 20, 20, 4);
            }
            case "external" -> {
                line(canvas, 7.5f, 16.5f, 17.5f, 6.5f);
                line(canvas, 9.5f, 6.5f, 17.5f, 6.5f, 17.5f, 14.5f);
            }
            case "sign_out" -> {
                line(canvas, 10, 4.5f, 5.5f, 4.5f, 5.5f, 19.5f, 10, 19.5f);
                line(canvas, 10.5f, 12, 19, 12);
                line(canvas, 15.5f, 8.5f, 19, 12, 15.5f, 15.5f);
            }
            case "trash" -> {
                line(canvas, 4.5f, 6.5f, 19.5f, 6.5f);
                line(canvas, 9, 6.5f, 9, 4.5f, 15, 4.5f, 15, 6.5f);
                line(canvas, 6.5f, 6.5f, 7.5f, 19.5f, 16.5f, 19.5f, 17.5f, 6.5f);
            }
            case "space", "stack" -> {
                line(canvas, 3.5f, 8, 12, 3.5f, 20.5f, 8, 12, 12.5f, 3.5f, 8);
                line(canvas, 3.5f, 12.5f, 12, 17, 20.5f, 12.5f);
                line(canvas, 3.5f, 16.5f, 12, 21, 20.5f, 16.5f);
            }
            case "team", "contacts" -> {
                canvas.drawCircle(9.5f, 8.5f, 3, ink);
                Path p1 = new Path();
                p1.moveTo(3.5f, 19);
                p1.cubicTo(4, 14.2f, 15, 14.2f, 15.5f, 19);
                canvas.drawPath(p1, ink);
                canvas.drawCircle(16.5f, 9.5f, 2.2f, ink);
                Path p2 = new Path();
                p2.moveTo(16.5f, 14.6f);
                p2.cubicTo(19, 14.8f, 20.5f, 16.5f, 20.8f, 19);
                canvas.drawPath(p2, ink);
            }
            case "companies" -> {
                canvas.drawRoundRect(4.5f, 4, 14.5f, 20, 1.5f, 1.5f, ink);
                canvas.drawRoundRect(14.5f, 9, 19.5f, 20, 1.2f, 1.2f, ink);
                line(canvas, 8, 8, 11, 8);
                line(canvas, 8, 12, 11, 12);
                line(canvas, 8, 16, 11, 16);
            }
            case "chat" -> {
                Path p = new Path();
                p.moveTo(4.5f, 5.5f);
                p.lineTo(19.5f, 5.5f);
                p.lineTo(19.5f, 16);
                p.lineTo(10, 16);
                p.lineTo(5.5f, 19.5f);
                p.lineTo(5.5f, 16);
                p.lineTo(4.5f, 16);
                p.close();
                canvas.drawPath(p, ink);
            }
            case "phone" -> {
                canvas.drawRoundRect(7, 3, 17, 21, 2.5f, 2.5f, ink);
                line(canvas, 10.5f, 18, 13.5f, 18);
            }
            case "monitor" -> {
                canvas.drawRoundRect(3.5f, 4.5f, 20.5f, 16.5f, 2, 2, ink);
                line(canvas, 12, 16.5f, 12, 20);
                line(canvas, 8, 20, 16, 20);
            }
            case "lock" -> {
                canvas.drawRoundRect(5, 10, 19, 20.5f, 2, 2, ink);
                canvas.drawArc(8.5f, 3.5f, 15.5f, 10.5f, 180, 180, false, ink);
                line(canvas, 8.5f, 7, 8.5f, 10);
                line(canvas, 15.5f, 7, 15.5f, 10);
                line(canvas, 12, 14, 12, 16.5f);
            }
            case "key" -> {
                canvas.drawCircle(8, 8, 4.25f, ink);
                line(canvas, 11, 11, 20.5f, 20.5f);
                line(canvas, 15, 15, 18, 12);
                line(canvas, 17.7f, 17.7f, 20.7f, 14.7f);
            }
            case "edit" -> {
                line(canvas, 4.5f, 19.5f, 5.5f, 15, 16.5f, 4, 20, 7.5f, 9, 18.5f, 4.5f, 19.5f);
                line(canvas, 14.5f, 6, 18, 9.5f);
            }
            case "globe" -> {
                canvas.drawCircle(12, 12, 8.5f, ink);
                canvas.drawOval(8, 3.5f, 16, 20.5f, ink);
                line(canvas, 4, 12, 20, 12);
            }
            case "code" -> {
                line(canvas, 8.5f, 7.5f, 4, 12, 8.5f, 16.5f);
                line(canvas, 15.5f, 7.5f, 20, 12, 15.5f, 16.5f);
                line(canvas, 13.5f, 5.5f, 10.5f, 18.5f);
            }
            case "book" -> {
                line(canvas, 3.5f, 5.5f, 8.5f, 5.5f, 12, 8, 15.5f, 5.5f, 20.5f, 5.5f,
                        20.5f, 18.5f, 15.5f, 18.5f, 12, 20.5f, 8.5f, 18.5f, 3.5f, 18.5f, 3.5f, 5.5f);
                line(canvas, 12, 8, 12, 20);
            }
            case "wiki", "pages" -> {
                canvas.drawRoundRect(5, 3.5f, 19, 20.5f, 2, 2, ink);
                line(canvas, 8.5f, 8, 15.5f, 8);
                line(canvas, 8.5f, 12, 15.5f, 12);
                line(canvas, 8.5f, 16, 12.5f, 16);
            }
            case "reports" -> {
                line(canvas, 4.5f, 19, 19.5f, 19);
                line(canvas, 7.5f, 19, 7.5f, 13);
                line(canvas, 12, 19, 12, 8.5f);
                line(canvas, 16.5f, 19, 16.5f, 5.5f);
            }
            case "tag" -> {
                line(canvas, 4.5f, 5.5f, 12, 5.5f, 20, 13.5f, 13.5f, 20, 5.5f, 12, 5.5f, 5.5f);
                canvas.drawCircle(9, 9, 1.1f, ink);
            }
            case "alarm" -> {
                canvas.drawCircle(12, 13, 7, ink);
                line(canvas, 12, 9.5f, 12, 13, 14.5f, 14.5f);
                line(canvas, 5.5f, 5.5f, 8, 4);
                line(canvas, 18.5f, 5.5f, 16, 4);
            }
            case "sidebar" -> {
                canvas.drawRoundRect(3.5f, 5, 20.5f, 19, 2.2f, 2.2f, ink);
                line(canvas, 9.5f, 5, 9.5f, 19);
            }
            case "priority" -> {
                line(canvas, 6.5f, 18, 6.5f, 13.5f);
                line(canvas, 12, 18, 12, 9.5f);
                line(canvas, 17.5f, 18, 17.5f, 6);
            }
            case "status" -> {
                canvas.drawCircle(12, 12, 7.5f, ink);
                ink.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 12, 2.5f, ink);
                ink.setStyle(Paint.Style.STROKE);
            }
            case "alert" -> {
                canvas.drawCircle(12, 12, 8.5f, ink);
                line(canvas, 12, 8, 12, 13);
                ink.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 16.2f, 1.1f, ink);
                ink.setStyle(Paint.Style.STROKE);
            }
            case "wifi_off" -> {
                canvas.drawArc(4, 7, 20, 23, -135, 90, false, ink);
                canvas.drawArc(7.5f, 10.5f, 16.5f, 19.5f, -135, 90, false, ink);
                ink.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 17.5f, 1.3f, ink);
                ink.setStyle(Paint.Style.STROKE);
                line(canvas, 5, 19, 19, 5);
            }
            case "duplicate" -> {
                canvas.drawRoundRect(8, 8, 19.5f, 19.5f, 2, 2, ink);
                line(canvas, 15.5f, 8, 15.5f, 4.5f, 4.5f, 4.5f, 4.5f, 15.5f, 8, 15.5f);
            }
            case "grid", "workspace" -> {
                canvas.drawRoundRect(4, 4, 10.5f, 10.5f, 2, 2, ink);
                canvas.drawRoundRect(13.5f, 4, 20, 10.5f, 2, 2, ink);
                canvas.drawRoundRect(4, 13.5f, 10.5f, 20, 2, 2, ink);
                canvas.drawRoundRect(13.5f, 13.5f, 20, 20, 2, 2, ink);
            }
            case "reopen", "undo" -> {
                line(canvas, 8.5f, 6, 4.5f, 10, 8.5f, 14);
                Path arc = new Path();
                arc.moveTo(5, 10);
                arc.lineTo(14.5f, 10);
                arc.cubicTo(19, 10, 19.5f, 18, 14.5f, 18);
                arc.lineTo(8, 18);
                canvas.drawPath(arc, ink);
            }
            case "assign_me" -> {
                canvas.drawCircle(9.5f, 8.5f, 3.2f, ink);
                Path sh = new Path();
                sh.moveTo(3.5f, 19);
                sh.cubicTo(4, 14, 15, 14, 15.5f, 19);
                canvas.drawPath(sh, ink);
                line(canvas, 18.5f, 9, 18.5f, 15);
                line(canvas, 15.5f, 12, 21.5f, 12);
            }
            case "calendar" -> {
                canvas.drawRoundRect(4, 5.5f, 20, 19.5f, 2.2f, 2.2f, ink);
                line(canvas, 4, 10, 20, 10);
                line(canvas, 8.5f, 3.5f, 8.5f, 7);
                line(canvas, 15.5f, 3.5f, 15.5f, 7);
            }
            case "check_circle" -> {
                canvas.drawCircle(12, 12, 8.5f, ink);
                line(canvas, 8.2f, 12.2f, 10.8f, 14.8f, 16, 9.4f);
            }
            case "ban" -> {
                canvas.drawCircle(12, 12, 8.5f, ink);
                line(canvas, 6.2f, 6.2f, 17.8f, 17.8f);
            }
            default -> dots(canvas);
        }
        canvas.restoreToCount(saved);
    }

    private void line(Canvas canvas, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        canvas.drawPath(path, ink);
    }

    private void dots(Canvas canvas) {
        ink.setStyle(Paint.Style.FILL);
        for (int x = 5; x <= 19; x += 7) canvas.drawCircle(x, 12, 1.55f, ink);
        ink.setStyle(Paint.Style.STROKE);
    }

    private void inbox(Canvas canvas, boolean filled) {
        if (filled) {
            ink.setStyle(Paint.Style.FILL);
            Path outer = new Path();
            outer.moveTo(3.5f, 13);
            outer.lineTo(6.3f, 6);
            outer.lineTo(17.7f, 6);
            outer.lineTo(20.5f, 13);
            outer.lineTo(20.5f, 19);
            outer.lineTo(3.5f, 19);
            outer.close();
            canvas.drawPath(outer, ink);
            int savedColor = ink.getColor();
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(1.9f);
            // Cut a clean bright tray lip inside using contrasting light/dark stroke
            int lum = (Color.red(savedColor) * 299 + Color.green(savedColor) * 587 + Color.blue(savedColor) * 114) / 1000;
            ink.setColor(lum > 140 ? 0xFF1B1C1F : Color.WHITE);
            line(canvas, 4.8f, 13, 8.6f, 13, 9.6f, 15.3f, 14.4f, 15.3f, 15.4f, 13, 19.2f, 13);
            ink.setColor(savedColor);
            ink.setStrokeWidth(1.7f);
            return;
        }
        line(canvas, 3.5f, 13, 6.5f, 6, 17.5f, 6, 20.5f, 13, 20.5f, 19, 3.5f, 19, 3.5f, 13);
        line(canvas, 3.5f, 13, 8.5f, 13, 9.5f, 15.3f, 14.5f, 15.3f, 15.5f, 13, 20.5f, 13);
    }

    private void mail(Canvas canvas, boolean filled) {
        if (filled) {
            ink.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(3.5f, 5.5f, 20.5f, 18.5f, 2.4f, 2.4f, ink);
            int savedColor = ink.getColor();
            int lum = (Color.red(savedColor) * 299 + Color.green(savedColor) * 587 + Color.blue(savedColor) * 114) / 1000;
            ink.setStyle(Paint.Style.STROKE);
            ink.setColor(lum > 140 ? 0xFF1B1C1F : Color.WHITE);
            line(canvas, 5, 7.5f, 12, 13, 19, 7.5f);
            ink.setColor(savedColor);
            return;
        }
        canvas.drawRoundRect(3.5f, 5.5f, 20.5f, 18.5f, 2.4f, 2.4f, ink);
        line(canvas, 4.5f, 7.5f, 12, 13, 19.5f, 7.5f);
    }

    private void bell(Canvas canvas, boolean filled) {
        Path path = new Path();
        path.moveTo(5, 16.8f);
        path.cubicTo(7, 14.8f, 7, 12.6f, 7, 10);
        path.cubicTo(7, 6.8f, 9, 4.8f, 12, 4.8f);
        path.cubicTo(15, 4.8f, 17, 6.8f, 17, 10);
        path.cubicTo(17, 12.6f, 17, 14.8f, 19, 16.8f);
        path.close();
        if (filled) {
            ink.setStyle(Paint.Style.FILL);
            canvas.drawPath(path, ink);
            ink.setStyle(Paint.Style.STROKE);
        } else {
            canvas.drawPath(path, ink);
        }
        canvas.drawArc(9.4f, 16.8f, 14.6f, 20.8f, 0, 180, false, ink);
    }

    private void account(Canvas canvas, boolean filled) {
        if (filled) {
            ink.setStyle(Paint.Style.FILL);
            canvas.drawCircle(12, 12, 9.0f, ink);
            int savedColor = ink.getColor();
            int lum = (Color.red(savedColor) * 299 + Color.green(savedColor) * 587 + Color.blue(savedColor) * 114) / 1000;
            ink.setColor(lum > 140 ? 0xFF1B1C1F : Color.WHITE);
            canvas.drawCircle(12, 9.2f, 2.65f, ink);
            Path shoulders = new Path();
            shoulders.moveTo(6.6f, 18.2f);
            shoulders.cubicTo(7.4f, 13.4f, 16.6f, 13.4f, 17.4f, 18.2f);
            shoulders.close();
            canvas.drawPath(shoulders, ink);
            ink.setColor(savedColor);
            ink.setStyle(Paint.Style.STROKE);
            return;
        }
        canvas.drawCircle(12, 12, 8.8f, ink);
        canvas.drawCircle(12, 9.25f, 2.55f, ink);
        Path shoulders = new Path();
        shoulders.moveTo(6.75f, 18.1f);
        shoulders.cubicTo(7.15f, 13.4f, 16.85f, 13.4f, 17.25f, 18.1f);
        canvas.drawPath(shoulders, ink);
    }

    /** Opendesk "Module" mark (brand/): three rounded squares + one round circle. */
    private void logo(Canvas canvas) {
        ink.setStyle(Paint.Style.FILL);
        float s = 24f / 64f;
        float r = 7f * s;
        canvas.drawRoundRect(4f * s, 4f * s, 30f * s, 30f * s, r, r, ink);
        canvas.drawRoundRect(4f * s, 34f * s, 30f * s, 60f * s, r, r, ink);
        canvas.drawRoundRect(34f * s, 34f * s, 60f * s, 60f * s, r, r, ink);
        canvas.drawOval(34f * s, 4f * s, 60f * s, 30f * s, ink);
        ink.setStyle(Paint.Style.STROKE);
    }

    /** Ollie's glossy violet swirling blob with soft highlight and two white eyes (iOS Brand.swift). */
    private void ollie(Canvas canvas) {
        Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean bright = Color.red(color) > 155;
        int cLight = bright ? 0xFFDDD3FF : 0xFFC9BCFF;
        int cMid = bright ? 0xFF8B6CF6 : 0xFF7048E8;
        int cDeep = bright ? 0xFF5131D0 : 0xFF3F22A6;
        blob.setShader(new SweepGradient(12.8f, 13.2f,
                new int[]{cLight, cMid, cDeep, cMid, cLight},
                new float[]{0f, 0.25f, 0.55f, 0.8f, 1f}));
        canvas.drawOval(1.5f, 1.8f, 22.5f, 22.2f, blob);

        Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        sheen.setShader(new RadialGradient(8.4f, 7.2f, 6.2f,
                new int[]{0xE8FFFFFF, 0x00FFFFFF}, new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.save();
        canvas.rotate(-22f, 8.4f, 7.2f);
        canvas.drawOval(4.2f, 4.0f, 12.6f, 9.8f, sheen);
        canvas.restore();

        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(0.75f);
        rim.setColor((cDeep & 0x00FFFFFF) | 0x55000000);
        canvas.drawOval(1.6f, 1.9f, 22.4f, 22.1f, rim);

        Paint eye = new Paint(Paint.ANTI_ALIAS_FLAG);
        eye.setStyle(Paint.Style.FILL);
        eye.setColor(0xF2FFFFFF);
        canvas.drawRoundRect(8.3f, 10.1f, 10.6f, 14.0f, 1.15f, 1.15f, eye);
        canvas.drawRoundRect(13.4f, 10.1f, 15.7f, 14.0f, 1.15f, 1.15f, eye);
    }

    @Override public int getIntrinsicWidth() { return pixels; }
    @Override public int getIntrinsicHeight() { return pixels; }
    @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
