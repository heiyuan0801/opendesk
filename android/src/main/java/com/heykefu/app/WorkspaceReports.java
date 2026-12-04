package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.WorkspaceScreens.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Arrays;
import java.util.Locale;

final class WorkspaceReports {
    private final MainActivity app;
    private final WorkspaceDesign design;
    private final WorkspaceScreens screens;

    WorkspaceReports(WorkspaceScreens screens) {
        this.screens = screens;
        app = screens.app;
        design = screens.design;
    }

    void show(int days) {
        LinearLayout page = app.page(string(R.string.ui_reports_2), true, () -> show(days));
        LinearLayout ranges = design.choices(page);
        design.choice(ranges, string(R.string.ui_last_days, 7), days == 7, () -> app.replaceScreen(() -> show(7)));
        design.choice(ranges, string(R.string.ui_last_days, 30), days == 30, () -> app.replaceScreen(() -> show(30)));
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(days - 1);
        screens.read(page, "/v1/reports/overview?from=" + start + "&to=" + today, () -> show(days), report -> {
            metrics(page, R.string.ui_created_3, amount(report, "created"),
                    R.string.ui_solved, amount(report, "solved"));
            metrics(page, R.string.ui_open_now, amount(report, "open_now"),
                    R.string.ui_sla_breaches, amount(report, "sla_breached"));
            metrics(page, R.string.ui_median_first_response, minutes(report, "first_response_p50_minutes"),
                    R.string.ui_median_resolution, minutes(report, "resolution_p50_minutes"));
            metrics(page, R.string.ui_average_customer_rating, amount(report, "csat_avg"),
                    R.string.ui_ratings_received, amount(report, "csat_count"));
            JSONObject counts = object(report, "by_channel");
            if (counts.length() > 0) {
                LinearLayout channels = design.group(page, string(R.string.ui_by_channel));
                counts.keys().forEachRemaining(key -> design.item(channels, "chat", ShellTheme.Tone.GRAY, human(key), "",
                        amount(counts, key), ShellTheme.Tone.GRAY, null));
            }
            activity(page, array(report, "by_day"));
        });
    }

    private void metrics(LinearLayout page, int firstLabel, String firstValue, int secondLabel, String secondValue) {
        LinearLayout pair = ShellViews.horizontal(app);
        pair.setGravity(android.view.Gravity.TOP);
        metric(pair, firstLabel, firstValue, true);
        metric(pair, secondLabel, secondValue, false);
        design.addBlock(page, pair, 9);
    }

    private void metric(LinearLayout pair, int label, String amount, boolean leading) {
        ShellTheme t = app.theme();
        LinearLayout card = ShellViews.panel(app, t);
        int padding = t.dp(12);
        card.setMinimumHeight(t.dp(83));
        card.setPaddingRelative(padding, padding, padding, padding);
        TextView name = ShellViews.text(app, t, string(label), 12, t.fg3, t.medium);
        name.setMinLines(2);
        card.addView(name);
        card.addView(ShellViews.text(app, t, amount, 23, t.fg, t.monoMedium));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -2, 1);
        if (leading) layout.setMarginEnd(t.dp(9));
        pair.addView(card, layout);
    }

    private void activity(LinearLayout page, JSONArray days) {
        if (days.length() == 0) return;
        int[][] series = new int[2][days.length()];
        for (int i = 0; i < days.length(); i++) {
            JSONObject day = days.optJSONObject(i);
            if (day != null) {
                series[0][i] = day.optInt("created");
                series[1][i] = day.optInt("solved");
            }
        }
        ShellTheme t = app.theme();
        design.heading(page, string(R.string.ui_daily_activity));
        LinearLayout card = design.form(page);
        LinearLayout legend = ShellViews.horizontal(app);
        TextView created = ShellViews.tonePill(app, t, string(R.string.ui_created_3), ShellTheme.Tone.BLUE);
        TextView solved = ShellViews.tonePill(app, t, string(R.string.ui_solved), ShellTheme.Tone.TEAL);
        LinearLayout.LayoutParams key = new LinearLayout.LayoutParams(-2, -2);
        key.setMarginEnd(t.dp(8));
        legend.addView(created, key);
        legend.addView(solved);
        design.addBlock(card, legend, 12);
        card.addView(new ActivityChart(t, series), new LinearLayout.LayoutParams(-1, t.dp(91)));
        DateTimeFormatter dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale());
        for (int i = 0; i < days.length(); i++) {
            JSONObject day = days.optJSONObject(i);
            if (day == null) continue;
            String dayLabel = date(first(value(day, "date"), value(day, "day")));
            if (dayLabel.isEmpty()) continue;
            try {
                dayLabel = LocalDate.parse(dayLabel).format(dates);
            } catch (java.time.format.DateTimeParseException ignored) { }
            design.row(card, null, dayLabel, join(string(R.string.ui_created_3) + " " + amount(day, "created"),
                    string(R.string.ui_solved) + " " + amount(day, "solved")), "", ShellTheme.Tone.GRAY, null);
        }
    }

    private String amount(JSONObject source, String key) {
        double value = source.optDouble(key, Double.NaN);
        return Double.isNaN(value) ? "–" : NumberFormat.getNumberInstance(locale()).format(value);
    }

    private String minutes(JSONObject source, String key) {
        double value = source.optDouble(key, Double.NaN);
        if (Double.isNaN(value)) return "–";
        return MeasureFormat.getInstance(locale(), MeasureFormat.FormatWidth.SHORT).formatMeasures(new Measure(value, MeasureUnit.MINUTE));
    }

    private Locale locale() {
        return app.getResources().getConfiguration().getLocales().get(0);
    }

    private final class ActivityChart extends View {
        private final ShellTheme theme;
        private final int[][] series;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int peak;

        ActivityChart(ShellTheme theme, int[][] series) {
            super(app);
            this.theme = theme;
            this.series = series;
            peak = Math.max(1, Arrays.stream(series).flatMapToInt(Arrays::stream).max().orElse(0));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            float bottom = getHeight() - theme.dp(4);
            float top = theme.dp(4);
            paint.setColor(theme.line);
            paint.setStrokeWidth(theme.dp(1));
            canvas.drawLine(0, bottom, getWidth(), bottom, paint);
            canvas.drawLine(0, (bottom + top) / 2, getWidth(), (bottom + top) / 2, paint);
            canvas.drawLine(0, top, getWidth(), top, paint);
            float step = (float) getWidth() / series[0].length;
            float width = Math.min(theme.dp(12), step / 3);
            int[] colors = {theme.toneText(ShellTheme.Tone.BLUE), theme.toneText(ShellTheme.Tone.TEAL)};
            for (int metric = 0; metric < series.length; metric++) {
                paint.setColor(colors[metric]);
                for (int day = 0; day < series[metric].length; day++) {
                    if (series[metric][day] == 0) continue;
                    float x = (day + 0.5f) * step + (metric == 0 ? -width * 1.1f : width * 0.1f);
                    float y = bottom - (bottom - top) * series[metric][day] / peak;
                    canvas.drawRoundRect(x, y, x + width, bottom, width / 4, width / 4, paint);
                }
            }
        }
    }
}
