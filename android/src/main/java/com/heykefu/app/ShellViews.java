package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/** Reusable iOS-aligned native Android shell components (DesignSystem/Components + Sheets). */
final class ShellViews {
    private ShellViews() {}

    static LinearLayout vertical(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    static LinearLayout horizontal(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    static TextView text(Context context, ShellTheme t, String value, float sp, int color, Typeface font) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(font);
        view.setIncludeFontPadding(false);
        return view;
    }

    static TextView singleLine(Context context, ShellTheme t, String value, float sp, int color, Typeface font) {
        TextView view = text(context, t, value, sp, color, font);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    static TextView sectionLabel(Context context, ShellTheme t, String value) {
        TextView label = text(context, t, value, 12.5f, t.fg3, t.medium);
        label.setPaddingRelative(t.dp(4), 0, t.dp(4), 0);
        return label;
    }

    static LinearLayout panel(Context context, ShellTheme t) {
        LinearLayout card = vertical(context);
        card.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CARD));
        card.setClipToOutline(true);
        return card;
    }

    static View hairline(Context context, ShellTheme t, int startDp) {
        View line = new View(context);
        line.setBackgroundColor(t.lineSoft);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, t.dp(0.75f)));
        lp.setMarginStart(t.dp(startDp));
        line.setLayoutParams(lp);
        return line;
    }

    static void addHairline(LinearLayout parent, ShellTheme t, int startDp) {
        parent.addView(hairline(parent.getContext(), t, startDp));
    }

    static void press(View view, ShellTheme t, Runnable action) {
        view.setForeground(t.rowRipple());
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(v -> action.run());
    }

    static ImageView glyph(Context context, ShellTheme t, String symbol, int color, int dp) {
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(new UiIcon(symbol, color, t.dp(dp)));
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    static FrameLayout iconTile(Context context, ShellTheme t, String symbol, ShellTheme.Tone tone, int sizeDp) {
        FrameLayout tile = new FrameLayout(context);
        boolean neutral = tone == ShellTheme.Tone.GRAY;
        int fill = neutral ? t.active : t.tileFill(tone);
        int stroke = neutral ? t.line : t.toneLine(tone);
        int fg = neutral ? t.fg2 : t.toneText(tone);
        tile.setBackground(t.rounded(fill, stroke, 1, sizeDp * 0.28f));
        int glyphDp = Math.round(sizeDp * 0.54f);
        tile.addView(glyph(context, t, symbol, fg, glyphDp), new FrameLayout.LayoutParams(t.dp(glyphDp), t.dp(glyphDp), Gravity.CENTER));
        return tile;
    }

    /** Soft tinted avatar circle with initials (matching iOS DesignSystem Avatar). */
    static TextView avatar(Context context, ShellTheme t, String name, String seed, int sizeDp) {
        ShellTheme.Tone tone = ShellTheme.avatarTone(seed == null || seed.isEmpty() ? name : seed);
        TextView view = text(context, t, initials(name), sizeDp * 0.37f, t.toneText(tone), t.semibold);
        view.setGravity(Gravity.CENTER);
        view.setBackground(t.rounded(t.soft(tone), t.toneLine(tone), 1, sizeDp / 2f));
        view.setLayoutParams(new LinearLayout.LayoutParams(t.dp(sizeDp), t.dp(sizeDp)));
        return view;
    }

    /** Rounded square badge for a Workspace (matching iOS WorkspaceAvatar). */
    static TextView workspaceAvatar(Context context, ShellTheme t, String name, String id, int sizeDp) {
        ShellTheme.Tone tone = ShellTheme.avatarTone(id == null || id.isEmpty() ? name : id);
        TextView view = text(context, t, firstLetter(name), sizeDp * 0.44f, t.toneText(tone), t.semibold);
        view.setGravity(Gravity.CENTER);
        view.setBackground(t.rounded(t.soft(tone), t.toneLine(tone), 1, sizeDp * 0.26f));
        view.setLayoutParams(new LinearLayout.LayoutParams(t.dp(sizeDp), t.dp(sizeDp)));
        return view;
    }

    /** Rounded colored badge for a Space (matching iOS SpaceMark). */
    static TextView spaceMark(Context context, ShellTheme t, String name, String colorName, int sizeDp) {
        ShellTheme.Tone tone = ShellTheme.Tone.fromName(colorName);
        if (tone == ShellTheme.Tone.GRAY) tone = ShellTheme.Tone.BLUE;
        TextView view = text(context, t, firstLetter(name), sizeDp * 0.44f, t.toneText(tone), t.semibold);
        view.setGravity(Gravity.CENTER);
        view.setBackground(t.rounded(t.soft(tone), t.toneLine(tone), 1, sizeDp * 0.26f));
        view.setLayoutParams(new LinearLayout.LayoutParams(t.dp(sizeDp), t.dp(sizeDp)));
        return view;
    }

    /** Soft semantic pill (status, severity, label, role). */
    static TextView tonePill(Context context, ShellTheme t, String label, ShellTheme.Tone tone) {
        boolean neutral = tone == ShellTheme.Tone.GRAY;
        TextView pill = singleLine(context, t, label, 11, neutral ? t.fg2 : t.toneText(tone), t.medium);
        pill.setGravity(Gravity.CENTER);
        pill.setPaddingRelative(t.dp(7), t.dp(2), t.dp(7), t.dp(2));
        pill.setBackground(t.rounded(neutral ? t.active : t.soft(tone), Color.TRANSPARENT, ShellTheme.RADIUS_PILL));
        return pill;
    }

    /** Small socket status dot + label matching iOS RealtimeDot. */
    static LinearLayout realtimeDot(Context context, ShellTheme t, String status) {
        LinearLayout row = horizontal(context);
        int dotColor;
        String label;
        switch (status) {
            case "live" -> { dotColor = t.solid(ShellTheme.Tone.GREEN); label = string(R.string.shell_live); }
            case "offline" -> { dotColor = t.solid(ShellTheme.Tone.RED); label = string(R.string.shell_offline_dot); }
            default -> { dotColor = t.solid(ShellTheme.Tone.AMBER); label = string(R.string.shell_connecting_dot); }
        }
        View dot = new View(context);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(dotColor);
        dot.setBackground(circle);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(t.dp(7), t.dp(7));
        dotLp.setMarginEnd(t.dp(5));
        row.addView(dot, dotLp);
        row.addView(text(context, t, label, 12, t.fg3, t.medium));
        return row;
    }

    /** Primary solid ink button (matching iOS InkButtonStyle). */
    static LinearLayout inkButton(Context context, ShellTheme t, String label, String symbol, Runnable action) {
        LinearLayout btn = horizontal(context);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(t.dp(48));
        btn.setPaddingRelative(t.dp(16), t.dp(11), t.dp(16), t.dp(11));
        btn.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, ShellTheme.RADIUS_CONTROL));
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setOnClickListener(v -> action.run());
        if (symbol != null && !symbol.isEmpty()) {
            ImageView icon = glyph(context, t, symbol, t.inverseFg, 17);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(t.dp(17), t.dp(17));
            iconLp.setMarginEnd(t.dp(8));
            btn.addView(icon, iconLp);
        }
        btn.addView(text(context, t, label, 15, t.inverseFg, t.semibold));
        return btn;
    }

    /** Outline surface button (matching iOS OutlineButtonStyle). */
    static LinearLayout outlineButton(Context context, ShellTheme t, String label, String symbol, int textColor, Runnable action) {
        LinearLayout btn = horizontal(context);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(t.dp(48));
        btn.setPaddingRelative(t.dp(16), t.dp(11), t.dp(16), t.dp(11));
        btn.setBackground(t.ripple(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setOnClickListener(v -> action.run());
        if (symbol != null && !symbol.isEmpty()) {
            ImageView icon = glyph(context, t, symbol, textColor, 17);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(t.dp(17), t.dp(17));
            iconLp.setMarginEnd(t.dp(8));
            btn.addView(icon, iconLp);
        }
        btn.addView(text(context, t, label, 15, textColor, t.medium));
        return btn;
    }

    /** Shared EmptyState (56dp rounded icon box + title + message + optional outline action). */
    static LinearLayout emptyState(Context context, ShellTheme t, String symbol, String title,
                                   String message, String actionLabel, Runnable action) {
        LinearLayout root = vertical(context);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(t.dp(28), t.dp(36), t.dp(28), t.dp(32));

        FrameLayout badge = new FrameLayout(context);
        badge.setBackground(t.rounded(t.surface, t.line, 16));
        badge.addView(glyph(context, t, symbol, t.fg3, 22), new FrameLayout.LayoutParams(t.dp(22), t.dp(22), Gravity.CENTER));
        root.addView(badge, new LinearLayout.LayoutParams(t.dp(56), t.dp(56)));

        TextView titleView = text(context, t, title, 17, t.fg, t.semibold);
        titleView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-2, -2);
        titleLp.topMargin = t.dp(14);
        root.addView(titleView, titleLp);

        if (message != null && !message.isEmpty()) {
            TextView msgView = text(context, t, message, 14, t.fg3, t.regular);
            msgView.setGravity(Gravity.CENTER);
            msgView.setLineSpacing(t.dp(2), 1f);
            msgView.setMaxWidth(t.dp(296));
            LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(-2, -2);
            msgLp.topMargin = t.dp(6);
            root.addView(msgView, msgLp);
        }

        if (actionLabel != null && !actionLabel.isEmpty() && action != null) {
            LinearLayout btn = outlineButton(context, t, actionLabel, null, t.fg, action);
            btn.setMinimumHeight(t.dp(38));
            btn.setPaddingRelative(t.dp(16), t.dp(8), t.dp(16), t.dp(8));
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-2, -2);
            btnLp.topMargin = t.dp(16);
            root.addView(btn, btnLp);
        }
        return root;
    }

    /** Ticket-shaped skeleton placeholder rows (matching iOS SkeletonRows). */
    static LinearLayout skeletonRows(Context context, ShellTheme t, int count) {
        LinearLayout list = vertical(context);
        int[] widths = {120, 150, 96, 170};
        int[] tails = {40, 80, 20, 60};
        for (int i = 0; i < count; i++) {
            LinearLayout row = horizontal(context);
            row.setGravity(Gravity.TOP);
            row.setPaddingRelative(t.dp(16), t.dp(14), t.dp(16), t.dp(14));

            View dot = new View(context);
            dot.setBackground(t.rounded(t.active, Color.TRANSPARENT, 7));
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(t.dp(14), t.dp(14));
            dotLp.topMargin = t.dp(2);
            dotLp.setMarginEnd(t.dp(12));
            row.addView(dot, dotLp);

            LinearLayout lines = vertical(context);
            View topBar = new View(context);
            topBar.setBackground(t.rounded(t.active, Color.TRANSPARENT, 4));
            lines.addView(topBar, new LinearLayout.LayoutParams(t.dp(widths[i % widths.length]), t.dp(11)));

            View subBar = new View(context);
            subBar.setBackground(t.rounded(t.hover, Color.TRANSPARENT, 4));
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, t.dp(11));
            subLp.topMargin = t.dp(8);
            subLp.setMarginEnd(t.dp(tails[i % tails.length]));
            lines.addView(subBar, subLp);

            row.addView(lines, new LinearLayout.LayoutParams(0, -2, 1f));
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
            addHairline(list, t, 42);
        }
        if (!ShellTheme.reduceMotion(context)) {
            ObjectAnimator pulse = ObjectAnimator.ofFloat(list, View.ALPHA, 1f, 0.55f);
            pulse.setDuration(850);
            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.setRepeatMode(ValueAnimator.REVERSE);
            list.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { pulse.start(); }
                @Override public void onViewDetachedFromWindow(View v) { pulse.cancel(); }
            });
        }
        return list;
    }

    /** Labelled input field matching iOS ODTextField, with focus ring and optional password eye toggle. */
    static final class Field {
        final LinearLayout container;
        final EditText input;

        Field(Context context, ShellTheme t, String label, String prompt, boolean secure) {
            container = vertical(context);
            if (label != null && !label.isEmpty()) {
                TextView heading = text(context, t, label, 13, t.fg2, t.medium);
                LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
                labelLp.bottomMargin = t.dp(6);
                container.addView(heading, labelLp);
            }
            LinearLayout box = horizontal(context);
            box.setMinimumHeight(t.dp(46));
            box.setPaddingRelative(t.dp(13), 0, t.dp(secure ? 6 : 13), 0);
            box.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CONTROL));

            input = new EditText(context);
            input.setHint(prompt);
            input.setTextColor(t.fg);
            input.setHintTextColor(t.fg4);
            input.setTextSize(15.5f);
            input.setTypeface(t.regular);
            input.setBackground(null);
            input.setSingleLine(true);
            input.setPadding(0, t.dp(11), 0, t.dp(11));
            box.addView(input, new LinearLayout.LayoutParams(0, -2, 1f));

            if (secure) {
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                final boolean[] revealed = {false};
                ImageButton toggle = new ImageButton(context);
                toggle.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 16));
                toggle.setImageDrawable(new UiIcon("eye", t.fg3, t.dp(17)));
                toggle.setContentDescription(string(R.string.shell_show_password));
                toggle.setOnClickListener(v -> {
                    revealed[0] = !revealed[0];
                    int pos = input.getSelectionEnd();
                    input.setInputType(InputType.TYPE_CLASS_TEXT | (revealed[0]
                            ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                            : InputType.TYPE_TEXT_VARIATION_PASSWORD));
                    input.setTypeface(t.regular);
                    if (pos >= 0) input.setSelection(Math.min(pos, input.length()));
                    toggle.setImageDrawable(new UiIcon(revealed[0] ? "eye_off" : "eye", t.fg3, t.dp(17)));
                    toggle.setContentDescription(string(revealed[0] ? R.string.shell_hide_password : R.string.shell_show_password));
                });
                box.addView(toggle, new LinearLayout.LayoutParams(t.dp(36), t.dp(36)));
            }

            input.setOnFocusChangeListener((v, hasFocus) -> box.setBackground(
                    t.rounded(t.surface, hasFocus ? t.lineStrong : t.line,
                            hasFocus ? Math.max(2, t.dp(1.5f)) : Math.max(1, t.dp(1)), ShellTheme.RADIUS_CONTROL)));

            container.addView(box, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    /** Inline red error message under a form (matching iOS FormError). */
    static LinearLayout formError(Context context, ShellTheme t) {
        LinearLayout row = horizontal(context);
        row.setGravity(Gravity.TOP);
        row.setVisibility(View.GONE);
        int errColor = t.toneText(ShellTheme.Tone.RED);
        ImageView icon = glyph(context, t, "alert", errColor, 14);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(t.dp(14), t.dp(14));
        iconLp.topMargin = t.dp(2);
        iconLp.setMarginEnd(t.dp(6));
        row.addView(icon, iconLp);
        TextView msg = text(context, t, "", 13, errColor, t.regular);
        msg.setLineSpacing(t.dp(2), 1f);
        row.addView(msg, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setTag(msg);
        return row;
    }

    static void setFormError(LinearLayout banner, String message) {
        if (banner == null) return;
        TextView msg = (TextView) banner.getTag();
        if (message == null || message.trim().isEmpty()) {
            banner.setVisibility(View.GONE);
            if (msg != null) msg.setText("");
        } else {
            if (msg != null) msg.setText(message);
            banner.setVisibility(View.VISIBLE);
        }
    }

    /** Soft notice box matching iOS Notice. */
    static LinearLayout notice(Context context, ShellTheme t, String message, ShellTheme.Tone tone) {
        LinearLayout box = horizontal(context);
        box.setGravity(Gravity.TOP);
        box.setPaddingRelative(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        boolean neutral = tone == ShellTheme.Tone.GRAY;
        box.setBackground(t.rounded(neutral ? t.sunken : t.soft(tone), neutral ? t.line : t.toneLine(tone), ShellTheme.RADIUS_CONTROL));
        int fg = neutral ? t.fg2 : t.toneText(tone);
        ImageView icon = glyph(context, t, "alert", fg, 14);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(t.dp(14), t.dp(14));
        iconLp.topMargin = t.dp(2);
        iconLp.setMarginEnd(t.dp(8));
        box.addView(icon, iconLp);
        TextView text = text(context, t, message, 13, fg, t.regular);
        text.setLineSpacing(t.dp(2), 1f);
        box.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        return box;
    }

    /** Provider mark matching iOS ProviderGlyph (Google 4-color, Microsoft 4-square, GitHub, X, OIDC). */
    static View providerGlyph(Context context, ShellTheme t, String providerId) {
        return new ProviderGlyphView(context, t, providerId == null ? "" : providerId.toLowerCase(Locale.ROOT));
    }

    private static final class ProviderGlyphView extends View {
        private final String id;
        private final ShellTheme t;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ProviderGlyphView(Context context, ShellTheme t, String id) {
            super(context);
            this.t = t;
            this.id = id;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            canvas.save();
            canvas.scale(w / 18f, h / 18f);
            switch (id) {
                case "microsoft" -> {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xFFF25022); canvas.drawRect(1.5f, 1.5f, 8.3f, 8.3f, paint);
                    paint.setColor(0xFF7FBA00); canvas.drawRect(9.7f, 1.5f, 16.5f, 8.3f, paint);
                    paint.setColor(0xFF00A4EF); canvas.drawRect(1.5f, 9.7f, 8.3f, 16.5f, paint);
                    paint.setColor(0xFFFFB900); canvas.drawRect(9.7f, 9.7f, 16.5f, 16.5f, paint);
                }
                case "google" -> {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(2.6f);
                    paint.setStrokeCap(Paint.Cap.BUTT);
                    RectF r = new RectF(2.5f, 2.5f, 15.5f, 15.5f);
                    paint.setColor(0xFFEA4335); canvas.drawArc(r, 215, 95, false, paint);
                    paint.setColor(0xFFFBBC05); canvas.drawArc(r, 145, 70, false, paint);
                    paint.setColor(0xFF34A853); canvas.drawArc(r, 40, 105, false, paint);
                    paint.setColor(0xFF4285F4); canvas.drawArc(r, -5, 50, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    canvas.drawRect(9.2f, 7.8f, 16.2f, 10.2f, paint);
                }
                case "github" -> {
                    UiIcon icon = new UiIcon("code", t.fg, 18);
                    icon.setBounds(0, 0, 18, 18);
                    icon.draw(canvas);
                }
                case "oidc" -> {
                    UiIcon icon = new UiIcon("companies", t.fg, 18);
                    icon.setBounds(0, 0, 18, 18);
                    icon.draw(canvas);
                }
                default -> {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(t.fg);
                    paint.setTypeface(t.bold);
                    paint.setTextSize(13f);
                    paint.setTextAlign(Paint.Align.CENTER);
                    String ch = id.isEmpty() ? "?" : id.substring(0, 1).toUpperCase(Locale.ROOT);
                    canvas.drawText(ch, 9f, 13.5f, paint);
                }
            }
            canvas.restore();
        }
    }

    /** iOS-style bottom sheet dialog with grabber, inline navigation title, optional left button, Done/Close button. */
    interface SheetBuilder {
        void build(LinearLayout body, Dialog dialog);
    }

    static Dialog showSheet(MainActivity app, String title, String leftLabel, Runnable leftAction,
                            boolean chromeBg, SheetBuilder builder) {
        ShellTheme t = app.theme();
        Dialog dialog = new Dialog(app);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout container = vertical(app);
        int bg = chromeBg ? t.chrome : t.surface;
        container.setBackground(t.topRounded(bg, t.line, ShellTheme.RADIUS_SHEET));
        container.setClipToOutline(true);

        // Grabber handle
        View grabber = new View(app);
        grabber.setBackground(t.rounded(t.lineStrong, Color.TRANSPARENT, 3));
        LinearLayout.LayoutParams grabLp = new LinearLayout.LayoutParams(t.dp(36), t.dp(4));
        grabLp.gravity = Gravity.CENTER_HORIZONTAL;
        grabLp.topMargin = t.dp(8);
        grabLp.bottomMargin = t.dp(4);
        container.addView(grabber, grabLp);

        // Inline sheet header
        FrameLayout header = new FrameLayout(app);
        header.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(10));
        if (leftLabel != null && !leftLabel.isEmpty() && leftAction != null) {
            TextView left = text(app, t, leftLabel, 14.5f, t.fg2, t.medium);
            left.setPadding(t.dp(8), t.dp(6), t.dp(8), t.dp(6));
            left.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 12));
            left.setOnClickListener(v -> leftAction.run());
            header.addView(left, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        }

        TextView titleView = singleLine(app, t, title, 16.5f, t.fg, t.semibold);
        titleView.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        titleLp.setMargins(t.dp(72), 0, t.dp(72), 0);
        header.addView(titleView, titleLp);

        TextView done = text(app, t, string(R.string.shell_done), 14, t.fg, t.semibold);
        done.setPadding(t.dp(12), t.dp(6), t.dp(12), t.dp(6));
        done.setBackground(t.ripple(t.surface, t.line, 16));
        done.setOnClickListener(v -> dialog.dismiss());
        header.addView(done, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));

        container.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(app);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout body = vertical(app);
        body.setPadding(t.dp(16), t.dp(6), t.dp(16), t.dp(24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        int maxHeight = Math.round(app.getResources().getDisplayMetrics().heightPixels * 0.84f);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, -2);
        container.addView(scroll, scrollLp);
        builder.build(body, dialog);

        dialog.setContentView(container);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            container.post(() -> {
                if (container.getHeight() > maxHeight) {
                    window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight);
                }
            });
        }
        return dialog;
    }

    /** Flow-wrapping horizontal chip container (matching iOS FlowLayout in FilterSheet). */
    static final class FlowLayout extends ViewGroup {
        private final int hSpacing;
        private final int vSpacing;

        FlowLayout(Context context, int hSpacingPx, int vSpacingPx) {
            super(context);
            this.hSpacing = hSpacingPx;
            this.vSpacing = vSpacingPx;
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE : MeasureSpec.getSize(widthMeasureSpec);
            int widthLimit = maxWidth - getPaddingLeft() - getPaddingRight();
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int usedWidth = 0;
            int childWidthSpec = MeasureSpec.makeMeasureSpec(Math.max(0, widthLimit), MeasureSpec.AT_MOST);
            int childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(childWidthSpec, childHeightSpec);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > widthLimit) {
                    usedWidth = Math.max(usedWidth, x - hSpacing);
                    x = 0;
                    y += rowHeight + vSpacing;
                    rowHeight = 0;
                }
                x += cw + hSpacing;
                rowHeight = Math.max(rowHeight, ch);
            }
            if (x > 0) usedWidth = Math.max(usedWidth, x - hSpacing);
            int totalHeight = y + rowHeight + getPaddingTop() + getPaddingBottom();
            int finalWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                    ? maxWidth : Math.min(maxWidth, usedWidth + getPaddingLeft() + getPaddingRight());
            setMeasuredDimension(finalWidth, resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int widthLimit = (r - l) - getPaddingLeft() - getPaddingRight();
            int x = getPaddingLeft();
            int y = getPaddingTop();
            int rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > getPaddingLeft() && x - getPaddingLeft() + cw > widthLimit) {
                    x = getPaddingLeft();
                    y += rowHeight + vSpacing;
                    rowHeight = 0;
                }
                child.layout(x, y, x + cw, y + ch);
                x += cw + hSpacing;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }

    /** Floating iOS-style toast banner with optional Undo button above the bottom bar. */
    static void showToast(MainActivity app, String message, String kind, String actionLabel, Runnable action, int bottomOffsetDp) {
        FrameLayout host = app.screenBody();
        if (host == null) {
            app.message(message);
            return;
        }
        View existing = host.findViewWithTag("shell_toast_banner");
        if (existing != null) host.removeView(existing);

        ShellTheme t = app.theme();
        LinearLayout toast = horizontal(app);
        toast.setTag("shell_toast_banner");
        toast.setPaddingRelative(t.dp(15), t.dp(11), t.dp(14), t.dp(11));
        toast.setMinimumHeight(t.dp(48));
        toast.setBackground(t.rounded(t.glassFill, t.line, 16));
        toast.setElevation(t.dp(8));

        if ("success".equals(kind)) {
            ImageView icon = glyph(app, t, "check_circle", t.solid(ShellTheme.Tone.GREEN), 18);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
            iLp.setMarginEnd(t.dp(9));
            toast.addView(icon, iLp);
        } else if ("error".equals(kind)) {
            ImageView icon = glyph(app, t, "alert", t.solid(ShellTheme.Tone.RED), 18);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
            iLp.setMarginEnd(t.dp(9));
            toast.addView(icon, iLp);
        }

        TextView msgView = text(app, t, message, 14, t.fg, t.medium);
        msgView.setMaxLines(2);
        msgView.setEllipsize(TextUtils.TruncateAt.END);
        toast.addView(msgView, new LinearLayout.LayoutParams(0, -2, 1f));

        Runnable dismiss = () -> {
            if (toast.getParent() == host) {
                if (ShellTheme.reduceMotion(app)) {
                    host.removeView(toast);
                } else {
                    toast.animate().alpha(0f).translationY(t.dp(10)).setDuration(160)
                            .withEndAction(() -> { if (toast.getParent() == host) host.removeView(toast); })
                            .start();
                }
            }
        };

        if (actionLabel != null && !actionLabel.isEmpty() && action != null) {
            TextView act = text(app, t, actionLabel, 14, t.fg, t.semibold);
            act.setPaddingRelative(t.dp(12), t.dp(6), t.dp(8), t.dp(6));
            act.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 10));
            act.setOnClickListener(v -> {
                toast.removeCallbacks(dismiss);
                dismiss.run();
                action.run();
            });
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-2, -2);
            aLp.setMarginStart(t.dp(6));
            toast.addView(act, aLp);
        }

        toast.setOnClickListener(v -> {
            toast.removeCallbacks(dismiss);
            dismiss.run();
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMarginStart(t.dp(16));
        lp.setMarginEnd(t.dp(16));
        lp.bottomMargin = t.dp(bottomOffsetDp);
        host.addView(toast, lp);
        toast.announceForAccessibility(message);

        if (!ShellTheme.reduceMotion(app)) {
            toast.setAlpha(0f);
            toast.setTranslationY(t.dp(12));
            toast.animate().alpha(1f).translationY(0f).setDuration(180).start();
        }
        toast.postDelayed(dismiss, action != null ? 4600L : ("error".equals(kind) ? 4500L : 3200L));
    }

    static String initials(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "?";
        String[] parts = raw.trim().split("[\\s@._-]+");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                out.append(firstLetter(part));
                if (out.length() >= 2) break;
            }
        }
        return out.length() == 0 ? "?" : out.toString().toUpperCase(Locale.getDefault());
    }

    static String firstLetter(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "?";
        String trimmed = raw.trim();
        return trimmed.substring(0, Character.charCount(trimmed.codePointAt(0))).toUpperCase(Locale.getDefault());
    }
}
