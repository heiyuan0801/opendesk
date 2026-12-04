package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** Dense iOS-aligned inbox list primitives (TicketRow, SummaryStrip, TeamTabs, FilterChips). */
final class InboxDesign {
    private final MainActivity app;

    InboxDesign(MainActivity app) {
        this.app = app;
    }

    private ShellTheme theme() {
        return app.theme();
    }

    TextView label(String text, float size, int color) {
        return ShellViews.text(app, theme(), text, size, color, theme().regular);
    }

    TextView single(String text, float size, int color) {
        return ShellViews.singleLine(app, theme(), text, size, color, theme().regular);
    }

    LinearLayout vertical() {
        return ShellViews.vertical(app);
    }

    LinearLayout panel() {
        ShellTheme t = theme();
        LinearLayout panel = vertical();
        panel.setBackground(t.topRounded(t.surface, Color.TRANSPARENT, ShellTheme.RADIUS_CARD));
        panel.setClipToOutline(true);
        return panel;
    }

    void rule(LinearLayout parent, int start) {
        ShellViews.addHairline(parent, theme(), start);
    }

    TextView action(LinearLayout parent, String text, Runnable click) {
        ShellTheme t = theme();
        TextView view = label(text, 14.5f, t.fg);
        view.setTypeface(t.medium);
        view.setGravity(Gravity.CENTER);
        view.setPadding(t.dp(16), t.dp(13), t.dp(16), t.dp(13));
        view.setMinHeight(t.dp(46));
        ShellViews.press(view, t, click);
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    View row(JSONObject ticket, boolean hideAssignee, boolean selecting, boolean selected, Runnable click) {
        LinearLayout result = rowContent(ticket, hideAssignee, selecting, selected);
        ShellViews.press(result, theme(), click);
        return result;
    }

    LinearLayout rowContent(JSONObject ticket, boolean hideAssignee, boolean selecting, boolean selected) {
        ShellTheme t = theme();
        String status = value(ticket, "status");
        String priority = value(ticket, "priority");
        String channel = value(ticket, "channel");
        boolean awaiting = awaiting(ticket);
        boolean waitingChat = "chat".equals(channel) && awaiting && ticket.optJSONObject("assignee") == null;

        LinearLayout result = vertical();
        result.setBackgroundColor(t.surface);
        LinearLayout outer = new LinearLayout(app);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        if (selected) {
            outer.setBackgroundColor(t.hover);
        } else if (waitingChat) {
            outer.setBackgroundColor(t.soft(ShellTheme.Tone.RED));
            View stripe = new View(app);
            stripe.setBackgroundColor(t.solid(ShellTheme.Tone.RED));
            outer.addView(stripe, new LinearLayout.LayoutParams(Math.max(2, t.dp(2.5f)), -1));
        }

        LinearLayout row = new LinearLayout(app);
        row.setPaddingRelative(t.dp(waitingChat ? 11.5f : 14), t.dp(12), t.dp(14), t.dp(12));
        row.setGravity(Gravity.TOP);
        outer.addView(row, new LinearLayout.LayoutParams(0, -2, 1f));
        result.addView(outer, new LinearLayout.LayoutParams(-1, -2));

        if (selecting) {
            TextView check = single(selected ? "✓" : "", 11.5f, selected ? t.inverseFg : t.fg3);
            check.setTypeface(t.semibold);
            check.setGravity(Gravity.CENTER);
            check.setBackground(t.rounded(selected ? t.inverse : t.surface, selected ? t.inverse : t.lineStrong, 9));
            LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
            pickParams.topMargin = t.dp(2);
            pickParams.setMarginEnd(t.dp(10));
            row.addView(check, pickParams);
        }

        // Left column: status mark + priority mark (+ Ollie dot when AI-triaged)
        LinearLayout marks = vertical();
        marks.setPadding(0, t.dp(2), 0, 0);
        marks.addView(new Mark(status, true), new LinearLayout.LayoutParams(t.dp(15), t.dp(15)));

        FrameLayout priorityWrap = new FrameLayout(app);
        priorityWrap.setClipChildren(false);
        priorityWrap.addView(new Mark(priority, false), new FrameLayout.LayoutParams(t.dp(15), t.dp(15), Gravity.BOTTOM | Gravity.START));
        if (isAiTriaged(ticket)) {
            ImageView ollieDot = ShellViews.glyph(app, t, "ollie", t.dark ? 0xFFB7A3FF : 0xFF7048E8, 9);
            FrameLayout.LayoutParams odLp = new FrameLayout.LayoutParams(t.dp(9), t.dp(9), Gravity.TOP | Gravity.END);
            priorityWrap.addView(ollieDot, odLp);
        }
        LinearLayout.LayoutParams priorityParams = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
        priorityParams.topMargin = t.dp(6);
        marks.addView(priorityWrap, priorityParams);

        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(t.dp(18), -2);
        markParams.setMarginEnd(t.dp(9));
        row.addView(marks, markParams);

        // Main body
        LinearLayout body = vertical();
        row.addView(body, new LinearLayout.LayoutParams(0, -2, 1f));

        // Top line: Contact + Channel + Spacer + Assignee + Time
        LinearLayout nameLine = ShellViews.horizontal(app);
        body.addView(nameLine, new LinearLayout.LayoutParams(-1, -2));

        String contactName = TicketUi.name(ticket.optJSONObject("contact"));
        TextView contact = single(contactName.isEmpty() ? string(R.string.ui_unknown) : contactName,
                14, awaiting ? t.fg : t.fg2);
        if (awaiting) contact.setTypeface(t.semibold);
        nameLine.addView(contact, new LinearLayout.LayoutParams(0, -2, 1f));

        if ("chat".equals(channel)) {
            badge(nameLine, string(R.string.ui_live_chat), waitingChat ? ShellTheme.Tone.RED : ShellTheme.Tone.TEAL, false);
        } else if (!channel.isEmpty() && !"email".equals(channel)) {
            String chanSymbol = switch (channel) {
                case "phone" -> "phone";
                case "api" -> "code";
                case "portal" -> "globe";
                default -> "chat";
            };
            ImageView chanIcon = ShellViews.glyph(app, t, chanSymbol, t.fg3, 11);
            LinearLayout.LayoutParams ciLp = new LinearLayout.LayoutParams(t.dp(11), t.dp(11));
            ciLp.setMarginStart(t.dp(5));
            nameLine.addView(chanIcon, ciLp);
        }

        String assignee = hideAssignee ? "" : TicketUi.name(ticket.optJSONObject("assignee"));
        if (!assignee.isEmpty()) addAssigneeMark(nameLine, ticket.optJSONObject("assignee"), assignee);

        String time = formatAge(value(ticket, "last_message_at"));
        if (!time.isEmpty()) {
            TextView timeLabel = single(time, 11, t.fg3);
            timeLabel.setTypeface(t.mono);
            LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(-2, -2);
            timeParams.setMarginStart(t.dp(6));
            nameLine.addView(timeLabel, timeParams);
        }

        // Subject line
        LinearLayout subjectLine = ShellViews.horizontal(app);
        body.addView(subjectLine, offset(3));
        String severity = value(ticket, "severity");
        if (severity.matches("sev[1-4]")) {
            badge(subjectLine, "S" + severity.charAt(3), ShellTheme.severityTone(severity), true);
        }
        String subject = value(ticket, "subject");
        TextView headline = single(subject.isEmpty() ? string(R.string.ui_no_subject) : subject, 14, t.fg);
        if (awaiting) headline.setTypeface(t.medium);
        if (!severity.isEmpty()) headline.setPaddingRelative(t.dp(6), 0, 0, 0);
        subjectLine.addView(headline, new LinearLayout.LayoutParams(0, -2, 1f));

        // Preview line
        String preview = value(ticket, "last_message_preview");
        if (!preview.isEmpty()) {
            TextView snippet = label(preview, 13, t.fg3);
            snippet.setMaxLines(2);
            snippet.setEllipsize(TextUtils.TruncateAt.END);
            snippet.setLineSpacing(t.dp(1.5f), 1f);
            body.addView(snippet, offset(3));
        }

        // Details line: #number, SLA, Snoozed, Tags
        LinearLayout details = ShellViews.horizontal(app);
        body.addView(details, offset(6));
        String number = value(ticket, "number");
        if (!number.isEmpty()) {
            TextView ticketNumber = single("#" + number, 11.5f, t.fg3);
            ticketNumber.setTypeface(t.mono);
            details.addView(ticketNumber, new LinearLayout.LayoutParams(-2, -2));
        }
        addDueBadge(details, ticket, status);
        addSnoozedBadge(details, ticket);

        JSONArray tags = TicketUi.array(ticket, "tags");
        for (int i = 0; i < Math.min(tags.length(), 2); i++) {
            JSONObject tag = tags.optJSONObject(i);
            String tagName = value(tag, "name");
            if (!tagName.isEmpty()) tagChip(details, tagName, ShellTheme.Tone.fromName(value(tag, "color")));
        }
        if (tags.length() > 2) {
            TextView count = single("+" + (tags.length() - 2), 10.5f, t.fg3);
            count.setTypeface(t.mono);
            count.setPaddingRelative(t.dp(5), 0, 0, 0);
            details.addView(count, new LinearLayout.LayoutParams(-2, -2));
        }

        rule(result, 40);
        result.setSelected(selected);
        return result;
    }

    void summaryItem(LinearLayout row, String label, String color, int count, boolean selected, Runnable click) {
        if (count == 0 && !selected) return;
        ShellTheme t = theme();
        LinearLayout item = ShellViews.horizontal(app);
        item.setPaddingRelative(t.dp(8), 0, t.dp(8), 0);
        if (selected) item.setBackground(t.rounded(t.active, Color.TRANSPARENT, 7));
        if (click != null) ShellViews.press(item, t, click);

        ShellTheme.Tone tone = ShellTheme.Tone.fromName(color);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(t.solid(tone));
        View marker = new View(app);
        marker.setBackground(dot);
        item.addView(marker, new LinearLayout.LayoutParams(t.dp(6), t.dp(6)));

        TextView countView = single(Integer.toString(count), 12, t.fg2);
        countView.setTypeface(t.monoMedium);
        countView.setPaddingRelative(t.dp(5), 0, 0, 0);
        item.addView(countView, new LinearLayout.LayoutParams(-2, -2));

        TextView text = single(label, 12.5f, selected ? t.fg : t.fg3);
        text.setPaddingRelative(t.dp(4), 0, 0, 0);
        item.addView(text, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, t.dp(28));
        lp.setMarginEnd(t.dp(2));
        row.addView(item, lp);
    }

    /** Removable active filter chip matching iOS InboxActiveFilters. */
    LinearLayout filterChip(String label, Runnable onRemove) {
        ShellTheme t = theme();
        LinearLayout chip = ShellViews.horizontal(app);
        chip.setPaddingRelative(t.dp(9), 0, t.dp(4), 0);
        chip.setBackground(t.rounded(t.hover, t.line, 7));
        chip.addView(single(label, 12.5f, t.fg2), new LinearLayout.LayoutParams(-2, -2));
        ImageView close = ShellViews.glyph(app, t, "close", t.fg3, 10);
        close.setPadding(t.dp(5), t.dp(6), t.dp(5), t.dp(6));
        close.setOnClickListener(v -> onRemove.run());
        chip.addView(close, new LinearLayout.LayoutParams(t.dp(22), t.dp(26)));
        chip.setOnClickListener(v -> onRemove.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, t.dp(28));
        lp.setMarginEnd(t.dp(6));
        chip.setLayoutParams(lp);
        return chip;
    }

    static boolean awaiting(JSONObject ticket) {
        String status = value(ticket, "status");
        if (!"open".equals(status) && !"pending".equals(status)) return false;
        Instant inbound = date(value(ticket, "last_customer_message_at"));
        Instant last = date(value(ticket, "last_message_at"));
        return inbound != null && last != null && !inbound.isBefore(last.minusSeconds(1));
    }

    private static boolean isAiTriaged(JSONObject ticket) {
        JSONObject custom = ticket == null ? null : ticket.optJSONObject("custom");
        if (custom == null) return false;
        if (!custom.isNull("ai_triaged_at") && !custom.optString("ai_triaged_at").isEmpty()) return true;
        JSONObject decisions = custom.optJSONObject("ai_decisions");
        JSONObject fields = decisions == null ? null : decisions.optJSONObject("fields");
        JSONObject prio = fields == null ? null : fields.optJSONObject("priority");
        return prio != null && prio.optBoolean("applied", false);
    }

    private LinearLayout.LayoutParams offset(int top) {
        LinearLayout.LayoutParams parameters = new LinearLayout.LayoutParams(-1, -2);
        parameters.topMargin = theme().dp(top);
        return parameters;
    }

    private void addAssigneeMark(LinearLayout parent, JSONObject assigneeObj, String name) {
        String mode = app.shellPrefs().assigneeDisplay();
        if (ShellPrefs.ASSIGNEE_NONE.equals(mode)) return;
        ShellTheme t = theme();
        if (ShellPrefs.ASSIGNEE_NAME.equals(mode)) {
            String first = name.trim().split("\\s+")[0];
            TextView pill = single(first, 11, t.fg2);
            pill.setTypeface(t.medium);
            pill.setGravity(Gravity.CENTER);
            pill.setMaxWidth(t.dp(92));
            pill.setPaddingRelative(t.dp(7), 0, t.dp(7), 0);
            pill.setBackground(t.rounded(t.active, Color.TRANSPARENT, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, t.dp(19));
            lp.setMarginStart(t.dp(6));
            parent.addView(pill, lp);
            return;
        }
        String seed = assigneeObj != null ? value(assigneeObj, "id") : name;
        TextView avatar = ShellViews.avatar(app, t, name, seed, 18);
        avatar.setContentDescription(name);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
        params.setMarginStart(t.dp(6));
        parent.addView(avatar, params);
    }

    private void badge(LinearLayout parent, String value, ShellTheme.Tone tone, boolean first) {
        ShellTheme t = theme();
        TextView badge = ShellViews.tonePill(app, t, value, tone);
        badge.setMaxWidth(t.dp(116));
        LinearLayout.LayoutParams parameters = new LinearLayout.LayoutParams(-2, -2);
        if (!first) parameters.setMarginStart(t.dp(5));
        parent.addView(badge, parameters);
    }

    private void tagChip(LinearLayout parent, String tagName, ShellTheme.Tone tone) {
        ShellTheme t = theme();
        LinearLayout chip = ShellViews.horizontal(app);
        chip.setPaddingRelative(t.dp(6), 0, t.dp(6), 0);
        chip.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_PILL));
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(t.solid(tone));
        View marker = new View(app);
        marker.setBackground(dot);
        chip.addView(marker, new LinearLayout.LayoutParams(t.dp(6.5f), t.dp(6.5f)));
        TextView name = single(tagName, 11.5f, t.fg2);
        name.setTypeface(t.medium);
        name.setMaxWidth(t.dp(78));
        name.setPaddingRelative(t.dp(5), 0, 0, 0);
        chip.addView(name, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams parameters = new LinearLayout.LayoutParams(-2, t.dp(20));
        parameters.setMarginStart(t.dp(5));
        parent.addView(chip, parameters);
    }

    private void addDueBadge(LinearLayout parent, JSONObject ticket, String status) {
        JSONObject sla = ticket.optJSONObject("sla");
        if (sla == null || status.equals("solved") || status.equals("closed")) return;
        String dueKey = value(ticket, "first_responded_at").isEmpty() ? "first_response_due_at" : "resolution_due_at";
        Instant due = date(value(sla, dueKey));
        if (due == null) return;
        long minutes = Duration.between(Instant.now(), due).toMinutes();
        if (minutes > 60 && !sla.optBoolean("breached")) return;
        boolean overdue = minutes < 0 || sla.optBoolean("breached");
        long absolute = Math.abs(minutes);
        String time = absolute < 60 ? string(R.string.age_minutes, absolute)
                : string(R.string.age_hours, Math.round(absolute / 60d));
        String label = overdue ? string(R.string.ui_over, time) : string(R.string.ui_due_in, time);
        badge(parent, label, overdue ? ShellTheme.Tone.RED : ShellTheme.Tone.AMBER, false);
    }

    private void addSnoozedBadge(LinearLayout parent, JSONObject ticket) {
        Instant until = date(value(ticket, "snoozed_until"));
        if (until == null || !until.isAfter(Instant.now())) return;
        ShellTheme t = theme();
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime target = until.atZone(zone);
        ZonedDateTime now = ZonedDateTime.now(zone);
        String fields = target.toLocalDate().equals(now.toLocalDate()) ? "Hm" : "MMMd";
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), fields);
        String formatted = target.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
        LinearLayout pill = ShellViews.horizontal(app);
        pill.setPaddingRelative(t.dp(6), t.dp(2), t.dp(7), t.dp(2));
        pill.setBackground(t.rounded(t.soft(ShellTheme.Tone.VIOLET), Color.TRANSPARENT, ShellTheme.RADIUS_PILL));
        ImageView icon = ShellViews.glyph(app, t, "alarm", t.toneText(ShellTheme.Tone.VIOLET), 10);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(10), t.dp(10));
        iLp.setMarginEnd(t.dp(4));
        pill.addView(icon, iLp);
        pill.addView(single(string(R.string.shell_until_date, formatted), 11, t.toneText(ShellTheme.Tone.VIOLET)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(t.dp(5));
        parent.addView(pill, lp);
    }

    private static Instant date(String input) {
        if (input == null || input.isEmpty()) return null;
        try { return Instant.parse(input); }
        catch (DateTimeParseException ignored) { return null; }
    }

    static String formatAge(String raw) {
        Instant date = date(raw);
        if (date == null) return "";
        Instant now = Instant.now();
        long seconds = Math.max(0, Duration.between(date, now).getSeconds());
        if (seconds < 45) return string(R.string.ui_now);
        long minutes = Math.round(seconds / 60d);
        if (minutes < 60) return string(R.string.age_minutes, minutes);
        long hours = Math.round(minutes / 60d);
        if (hours < 24) return string(R.string.age_hours, hours);
        long days = Math.round(hours / 24d);
        if (days < 7) return string(R.string.age_days, days);
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime displayed = date.atZone(zone);
        Locale locale = Locale.getDefault();
        String dateFields = displayed.getYear() == now.atZone(zone).getYear() ? "MMMd" : "yMMMd";
        String pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, dateFields);
        return displayed.format(DateTimeFormatter.ofPattern(pattern, locale));
    }

    private final class Mark extends View {
        private final String kind;
        private final boolean status;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Mark(String kind, boolean status) {
            super(app);
            this.kind = kind;
            this.status = status;
            setContentDescription(status ? TicketUi.status(kind) : TicketUi.priority(kind));
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 16f, getHeight() / 16f);
            if (status) drawStatus(canvas);
            else drawPriority(canvas);
            canvas.restore();
        }

        private void drawStatus(Canvas canvas) {
            ShellTheme t = theme();
            paint.setColor(t.solid(ShellTheme.statusTone(kind)));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f);
            if ("on_hold".equals(kind)) paint.setPathEffect(new DashPathEffect(new float[]{2.4f, 1.9f}, 0));
            canvas.drawCircle(8, 8, 5.75f, paint);
            paint.setPathEffect(null);
            paint.setStyle(Paint.Style.FILL);
            switch (kind) {
                case "open" -> canvas.drawCircle(8, 8, 2.25f, paint);
                case "pending" -> canvas.drawArc(4.25f, 4.25f, 11.75f, 11.75f, -90, 180, true, paint);
                case "on_hold" -> {
                    canvas.drawRect(6.1f, 6, 7.3f, 10, paint);
                    canvas.drawRect(8.7f, 6, 9.9f, 10, paint);
                }
                case "solved", "closed" -> {
                    canvas.drawCircle(8, 8, 6.5f, paint);
                    paint.setColor(t.surface);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeCap(Paint.Cap.ROUND);
                    Path check = new Path();
                    check.moveTo(5.4f, 8.2f);
                    check.lineTo(7.2f, 9.95f);
                    check.lineTo(10.7f, 6.25f);
                    canvas.drawPath(check, paint);
                }
            }
        }

        private void drawPriority(Canvas canvas) {
            ShellTheme t = theme();
            paint.setStyle(Paint.Style.FILL);
            if ("urgent".equals(kind)) {
                paint.setColor(t.solid(ShellTheme.Tone.RED));
                canvas.drawRoundRect(1.5f, 1.5f, 14.5f, 14.5f, 3, 3, paint);
                paint.setColor(Color.WHITE);
                canvas.drawRoundRect(7.15f, 4.5f, 8.85f, 9.2f, 0.85f, 0.85f, paint);
                canvas.drawCircle(8, 11.1f, 1, paint);
                return;
            }
            int level = "high".equals(kind) ? 3 : "low".equals(kind) ? 1 : 2;
            int selected = t.solid(ShellTheme.priorityTone(kind));
            for (int i = 0; i < 3; i++) {
                paint.setColor(i < level ? selected : t.line);
                float x = 2.25f + i * 4.25f;
                canvas.drawRoundRect(x, 10 - i * 3.5f, x + 3, 14, 0.9f, 0.9f, paint);
            }
        }
    }
}
