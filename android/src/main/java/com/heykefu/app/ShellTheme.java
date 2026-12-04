package com.heykefu.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.provider.Settings;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Opendesk / HeyKefu visual tokens ported from ios/Opendesk/DesignSystem/Theme.swift:
 * white-first layered surfaces, brand greys, ink actions, soft semantic tones, and Geist fonts.
 */
final class ShellTheme {
    enum Tone {
        GRAY(0xFF737373, 0xFFA3A3A3),
        RED(0xFFE03131, 0xFFFF6B6B),
        ORANGE(0xFFE8590C, 0xFFFF8A4C),
        AMBER(0xFFD48806, 0xFFF5B53D),
        YELLOW(0xFFD9A404, 0xFFFFD43B),
        LIME(0xFF5C940D, 0xFFA9E34B),
        GREEN(0xFF12A150, 0xFF3DD68C),
        TEAL(0xFF0C9488, 0xFF2DD4BF),
        CYAN(0xFF0C8599, 0xFF66D9E8),
        BLUE(0xFF2B6CF0, 0xFF6B9BFF),
        INDIGO(0xFF4C5FD5, 0xFF91A7FF),
        VIOLET(0xFF7048E8, 0xFF9D85FF),
        PURPLE(0xFF9C36B5, 0xFFDA77F2),
        PINK(0xFFD6336C, 0xFFF472B6),
        ROSE(0xFFE64980, 0xFFFF8FAB);

        final int light;
        final int dark;

        Tone(int light, int dark) {
            this.light = light;
            this.dark = dark;
        }

        static Tone fromName(String raw) {
            if (raw == null || raw.isEmpty()) return GRAY;
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "red" -> RED;
                case "orange" -> ORANGE;
                case "amber" -> AMBER;
                case "yellow" -> YELLOW;
                case "lime" -> LIME;
                case "green" -> GREEN;
                case "teal" -> TEAL;
                case "cyan" -> CYAN;
                case "blue" -> BLUE;
                case "indigo" -> INDIGO;
                case "violet" -> VIOLET;
                case "purple" -> PURPLE;
                case "pink" -> PINK;
                case "rose" -> ROSE;
                default -> GRAY;
            };
        }
    }

    private static final Tone[] AVATAR_TONES = {
        Tone.BLUE, Tone.VIOLET, Tone.TEAL, Tone.ORANGE, Tone.PINK,
        Tone.INDIGO, Tone.GREEN, Tone.AMBER, Tone.CYAN, Tone.ROSE
    };

    static final int RADIUS_PILL = 5;
    static final int RADIUS_CHIP = 7;
    static final int RADIUS_CONTROL = 10;
    static final int RADIUS_CARD = 14;
    static final int RADIUS_SHEET = 22;

    final boolean dark;
    final int chrome;
    final int surface;
    final int raised;
    final int sunken;
    final int hover;
    final int active;
    final int line;
    final int lineSoft;
    final int lineStrong;
    final int fg;
    final int fg2;
    final int fg3;
    final int fg4;
    final int inverse;
    final int inverseFg;
    final int glassFill;
    final int tabActiveFill;
    final int ok;
    final int warn;
    final int danger;
    final float density;

    final Typeface regular;
    final Typeface medium;
    final Typeface semibold;
    final Typeface bold;
    final Typeface mono;
    final Typeface monoMedium;

    ShellTheme(Context context, String appearancePref, Typeface regular, Typeface medium,
               Typeface semibold, Typeface bold, Typeface mono, Typeface monoMedium) {
        boolean systemDark = (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        this.dark = ShellPrefs.APPEARANCE_DARK.equals(appearancePref)
                || (!ShellPrefs.APPEARANCE_LIGHT.equals(appearancePref) && systemDark);
        this.density = context.getResources().getDisplayMetrics().density;

        chrome = dark ? 0xFF141416 : 0xFFF5F5F5;
        surface = dark ? 0xFF1B1C1F : 0xFFFFFFFF;
        raised = dark ? 0xFF232427 : 0xFFFFFFFF;
        sunken = dark ? 0xFF17181A : 0xFFFAFAFA;
        hover = dark ? 0xFF232427 : 0xFFF4F4F4;
        active = dark ? 0xFF2B2C30 : 0xFFEDEDED;

        line = dark ? 0xFF2E2F33 : 0xFFE4E4E4;
        lineSoft = dark ? 0xFF252629 : 0xFFF0F0F0;
        lineStrong = dark ? 0xFF3C3D42 : 0xFFD6D6D6;

        fg = dark ? 0xFFF7F7F7 : 0xFF0A0A0A;
        fg2 = dark ? 0xFFC4C4C4 : 0xFF4A4A4A;
        fg3 = dark ? 0xFF8F8F8F : 0xFF737373;
        fg4 = dark ? 0xFF5F5F5F : 0xFFA3A3A3;
        inverse = fg;
        inverseFg = dark ? 0xFF0A0A0A : 0xFFFFFFFF;

        glassFill = dark ? 0xEB222327 : 0xF2FFFFFF;
        tabActiveFill = dark ? 0x1EFFFFFF : 0x140A0A0A;

        ok = dark ? 0xFF3DD68C : 0xFF16A34A;
        warn = dark ? 0xFFF5B53D : 0xFFD97706;
        danger = dark ? 0xFFFF6B6B : 0xFFDC2626;

        this.regular = regular;
        this.medium = medium;
        this.semibold = semibold;
        this.bold = bold;
        this.mono = mono;
        this.monoMedium = monoMedium;
    }

    int dp(float value) {
        return Math.round(value * density);
    }

    int solid(Tone tone) {
        return dark ? tone.dark : tone.light;
    }

    int soft(Tone tone) {
        return alpha(solid(tone), dark ? 0.16f : 0.10f);
    }

    int tileFill(Tone tone) {
        return tone == Tone.GRAY ? active : mix(surface, solid(tone), dark ? 0.18f : 0.12f);
    }

    int toneLine(Tone tone) {
        return alpha(solid(tone), 0.20f);
    }

    int toneText(Tone tone) {
        return mix(solid(tone), fg, 0.18f);
    }

    static Tone avatarTone(String seed) {
        String input = seed == null ? "" : seed;
        long hash = 5381L;
        for (byte b : input.getBytes(StandardCharsets.UTF_8)) {
            hash = ((hash * 33L) + (b & 0xFFL));
        }
        return AVATAR_TONES[(int) Long.remainderUnsigned(hash, AVATAR_TONES.length)];
    }

    static Tone statusTone(String status) {
        if (status == null) return Tone.GRAY;
        return switch (status) {
            case "open" -> Tone.BLUE;
            case "pending" -> Tone.AMBER;
            case "on_hold" -> Tone.VIOLET;
            case "solved" -> Tone.GREEN;
            default -> Tone.GRAY;
        };
    }

    static Tone priorityTone(String priority) {
        if (priority == null) return Tone.BLUE;
        return switch (priority) {
            case "urgent" -> Tone.RED;
            case "high" -> Tone.ORANGE;
            case "low" -> Tone.GRAY;
            default -> Tone.BLUE;
        };
    }

    static Tone severityTone(String severity) {
        if (severity == null) return Tone.GRAY;
        return switch (severity) {
            case "sev1" -> Tone.RED;
            case "sev2" -> Tone.ORANGE;
            case "sev3" -> Tone.AMBER;
            default -> Tone.GRAY;
        };
    }

    static Tone roleTone(String role) {
        if (role == null) return Tone.GRAY;
        return switch (role) {
            case "owner" -> Tone.VIOLET;
            case "admin" -> Tone.INDIGO;
            case "agent" -> Tone.BLUE;
            default -> Tone.GRAY;
        };
    }

    static int alpha(int color, float factor) {
        int a = Math.max(0, Math.min(255, Math.round(255f * factor)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    static int mix(int from, int to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.rgb(r, g, b);
    }

    static boolean reduceMotion(Context context) {
        try {
            return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    GradientDrawable rounded(int fill, int stroke, float radiusDp) {
        return rounded(fill, stroke, stroke == Color.TRANSPARENT ? 0 : Math.max(1, dp(1)), radiusDp);
    }

    GradientDrawable rounded(int fill, int stroke, int strokePx, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        if (stroke != Color.TRANSPARENT && strokePx > 0) d.setStroke(strokePx, stroke);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    GradientDrawable topRounded(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        if (stroke != Color.TRANSPARENT) d.setStroke(Math.max(1, dp(1)), stroke);
        float r = dp(radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return d;
    }

    RippleDrawable ripple(int fill, int stroke, float radiusDp) {
        return new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x26FFFFFF : 0x160A0A0A),
                rounded(fill, stroke, radiusDp),
                rounded(Color.WHITE, Color.TRANSPARENT, radiusDp)
        );
    }

    RippleDrawable rowRipple() {
        return new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x1EFFFFFF : 0x120A0A0A),
                null,
                rounded(Color.WHITE, Color.TRANSPARENT, 0)
        );
    }
}
