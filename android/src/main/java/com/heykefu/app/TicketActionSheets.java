package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.TimePickerDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Shared iOS-aligned bottom sheets for Inbox swipe/context actions and Ticket Detail:
 * - SnoozeSheet (Wake up + 4 presets + custom date/time picker)
 * - AssigneePicker (searchable teammate list with avatars & live availability dots)
 * - TicketContextMenu (long-press actions)
 * - RequiredFieldsSheet (handles 422 field_required on solve in place)
 */
final class TicketActionSheets {
    private TicketActionSheets() {}

    record AssigneeChoice(String id, String name) {}

    interface ContextCallbacks {
        void onSelect();
        void onAssignToMe();
        void onAssignPicker();
        void onSolveOrReopen();
        void onSnooze();
        void onStatus(String status);
        void onPriority(String priority);
        void onToggleSpam();
    }

    interface RequiredSolveHandler {
        void onSubmit(JSONObject fieldsPatch, Runnable onSuccess, Consumer<String> onError);
        void onOpenTicket();
    }

    static boolean isSnoozed(JSONObject ticket) {
        Instant until = parseInstant(value(ticket, "snoozed_until"));
        return until != null && until.isAfter(Instant.now());
    }

    static boolean isDoneStatus(String status) {
        return "solved".equals(status) || "closed".equals(status);
    }

    static boolean isFieldRequiredError(Exception error) {
        if (error instanceof NativeApi.Error apiErr) {
            if ("field_required".equals(apiErr.code)) return true;
            if (apiErr.status == 422 && apiErr.getMessage() != null
                    && apiErr.getMessage().toLowerCase(Locale.ROOT).contains("before solving")) {
                return true;
            }
        }
        return false;
    }

    // --- 1. Snooze Sheet (matching iOS InboxSheets.SnoozeSheet + SnoozePreset) ---

    static void showSnoozeSheet(MainActivity app, JSONObject ticket, Consumer<Instant> onSnooze, Runnable onWake) {
        ShellTheme t = app.theme();
        boolean currentlySnoozed = isSnoozed(ticket);
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());

        ShellViews.showSheet(app, string(R.string.swipe_snooze_until), null, null, true, (body, dialog) -> {
            if (currentlySnoozed && onWake != null) {
                LinearLayout wakePanel = ShellViews.panel(app, t);
                sheetRow(app, wakePanel, "alarm", ShellTheme.Tone.VIOLET,
                        string(R.string.swipe_unsnooze), "", false, () -> {
                            dialog.dismiss();
                            onWake.run();
                        });
                LinearLayout.LayoutParams wpLp = new LinearLayout.LayoutParams(-1, -2);
                wpLp.bottomMargin = t.dp(14);
                body.addView(wakePanel, wpLp);
            }

            // 4 presets matching iOS SnoozePreset (In 1 hour, In 4 hours, Tomorrow 9:00, Next week Mon 9:00)
            ZonedDateTime hourStart = now.truncatedTo(ChronoUnit.HOURS);
            ZonedDateTime oneHour = hourStart.plusHours(2);
            ZonedDateTime fourHours = hourStart.plusHours(5);
            ZonedDateTime tomorrow = now.toLocalDate().plusDays(1).atTime(LocalTime.of(9, 0)).atZone(now.getZone());
            ZonedDateTime nextWeek = now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                    .atTime(LocalTime.of(9, 0)).atZone(now.getZone());

            Object[][] presets = {
                {string(R.string.swipe_in_1_hour), oneHour},
                {string(R.string.swipe_in_4_hours), fourHours},
                {string(R.string.swipe_tomorrow), tomorrow},
                {string(R.string.swipe_next_week), nextWeek}
            };

            LinearLayout presetsPanel = ShellViews.panel(app, t);
            for (int i = 0; i < presets.length; i++) {
                if (i > 0) ShellViews.addHairline(presetsPanel, t, 14);
                String title = (String) presets[i][0];
                ZonedDateTime target = (ZonedDateTime) presets[i][1];
                String sub = formatSnoozeSubtitle(app, now, target);
                sheetRow(app, presetsPanel, null, ShellTheme.Tone.GRAY, title, sub, false, () -> {
                    dialog.dismiss();
                    onSnooze.accept(target.toInstant());
                });
            }
            body.addView(presetsPanel, new LinearLayout.LayoutParams(-1, -2));

            // Custom date & time picker row
            LinearLayout customPanel = ShellViews.panel(app, t);
            sheetRow(app, customPanel, "calendar", ShellTheme.Tone.BLUE,
                    string(R.string.swipe_pick_date_time), "", false, () ->
                            pickCustomSnoozeDateTime(app, chosen -> {
                                dialog.dismiss();
                                onSnooze.accept(chosen);
                            }));
            LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-1, -2);
            cpLp.topMargin = t.dp(14);
            body.addView(customPanel, cpLp);

            TextView footnote = ShellViews.text(app, t, string(R.string.swipe_snooze_footnote), 12.5f, t.fg3, t.regular);
            footnote.setLineSpacing(t.dp(2), 1f);
            footnote.setPaddingRelative(t.dp(4), t.dp(12), t.dp(4), 0);
            body.addView(footnote, new LinearLayout.LayoutParams(-1, -2));
        });
    }

    private static void pickCustomSnoozeDateTime(MainActivity app, Consumer<Instant> onPicked) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_MONTH, 1);
        cal.set(Calendar.HOUR_OF_DAY, 9);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        DatePickerDialog dateDialog = new DatePickerDialog(app, (view, year, month, day) -> {
            TimePickerDialog timeDialog = new TimePickerDialog(app, (tv, hour, minute) -> {
                ZonedDateTime picked = ZonedDateTime.of(year, month + 1, day, hour, minute, 0, 0, ZoneId.systemDefault());
                if (!picked.toInstant().isAfter(Instant.now().plusSeconds(30))) {
                    ShellViews.showToast(app, string(R.string.swipe_snooze_future_error), "error", null, null, 76);
                    return;
                }
                onPicked.accept(picked.toInstant());
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(app));
            timeDialog.show();
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
        dateDialog.getDatePicker().setMinDate(System.currentTimeMillis() - 1000L);
        dateDialog.show();
    }

    private static String formatSnoozeSubtitle(MainActivity app, ZonedDateTime now, ZonedDateTime target) {
        Locale locale = Locale.getDefault();
        String fields = target.toLocalDate().equals(now.toLocalDate())
                ? (DateFormat.is24HourFormat(app) ? "Hm" : "jm")
                : "E Hm";
        try {
            String pattern = DateFormat.getBestDateTimePattern(locale, fields);
            return target.format(DateTimeFormatter.ofPattern(pattern, locale));
        } catch (RuntimeException fallback) {
            return target.toLocalTime().truncatedTo(ChronoUnit.MINUTES).toString();
        }
    }

    // --- 2. Searchable Assignee Picker (matching iOS Pickers.AssigneePicker) ---

    static void showAssigneePicker(MainActivity app, String currentAssigneeId,
                                   List<JSONObject> initialMembers,
                                   Consumer<List<JSONObject>> onMembersLoaded,
                                   Consumer<AssigneeChoice> onPick) {
        ShellTheme t = app.theme();
        String current = currentAssigneeId == null ? "" : currentAssigneeId;

        ShellViews.showSheet(app, string(R.string.swipe_assign_to_title), null, null, true, (body, dialog) -> {
            // Search box
            LinearLayout searchBox = ShellViews.horizontal(app);
            searchBox.setPaddingRelative(t.dp(12), 0, t.dp(12), 0);
            searchBox.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
            ImageView lens = ShellViews.glyph(app, t, "search", t.fg3, 15);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(t.dp(15), t.dp(15));
            lLp.setMarginEnd(t.dp(8));
            searchBox.addView(lens, lLp);
            EditText searchInput = new EditText(app);
            searchInput.setSingleLine(true);
            searchInput.setBackground(null);
            searchInput.setHint(string(R.string.swipe_search_people));
            searchInput.setTextColor(t.fg);
            searchInput.setHintTextColor(t.fg4);
            searchInput.setTextSize(15);
            searchInput.setTypeface(t.regular);
            searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, t.dp(42), 1f));
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(-1, t.dp(42));
            sbLp.bottomMargin = t.dp(14);
            body.addView(searchBox, sbLp);

            LinearLayout listHost = ShellViews.vertical(app);
            body.addView(listHost, new LinearLayout.LayoutParams(-1, -2));

            List<JSONObject> members = new ArrayList<>();
            if (initialMembers != null) members.addAll(initialMembers);
            final boolean[] loaded = {initialMembers != null && !initialMembers.isEmpty()};

            Runnable render = () -> renderAssigneeList(app, listHost, members, loaded[0],
                    searchInput.getText().toString().trim(), current, dialog, onPick);
            render.run();

            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render.run(); }
                @Override public void afterTextChanged(Editable s) {}
            });

            app.load(() -> fetchAssignableMembers(app), fetched -> {
                members.clear();
                members.addAll(fetched);
                loaded[0] = true;
                if (onMembersLoaded != null) onMembersLoaded.accept(fetched);
                if (dialog.isShowing()) render.run();
            }, error -> {
                loaded[0] = true;
                if (dialog.isShowing()) render.run();
            });
        });
    }

    private static void renderAssigneeList(MainActivity app, LinearLayout host, List<JSONObject> members,
                                           boolean loaded, String query, String currentId,
                                           Dialog dialog, Consumer<AssigneeChoice> onPick) {
        ShellTheme t = app.theme();
        host.removeAllViews();
        String q = query.toLowerCase(Locale.ROOT);
        String meId = app.userId();

        List<JSONObject> filtered = new ArrayList<>();
        for (JSONObject member : members) {
            JSONObject user = member.optJSONObject("user");
            String name = TicketUi.name(user);
            String email = value(user, "email");
            if (q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q) || email.toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(member);
            }
        }
        filtered.sort((a, b) -> {
            String aid = value(a.optJSONObject("user"), "id");
            String bid = value(b.optJSONObject("user"), "id");
            if (aid.equals(meId) && !bid.equals(meId)) return -1;
            if (!aid.equals(meId) && bid.equals(meId)) return 1;
            return TicketUi.name(a.optJSONObject("user")).compareToIgnoreCase(TicketUi.name(b.optJSONObject("user")));
        });

        LinearLayout panel = ShellViews.panel(app, t);
        int rows = 0;

        if (q.isEmpty()) {
            LinearLayout unRow = ShellViews.horizontal(app);
            unRow.setPaddingRelative(t.dp(14), t.dp(10), t.dp(14), t.dp(10));
            unRow.setMinimumHeight(t.dp(50));
            ShellViews.press(unRow, t, () -> {
                dialog.dismiss();
                onPick.accept(new AssigneeChoice("", ""));
            });
            FrameLayout iconWrap = new FrameLayout(app);
            iconWrap.setBackground(t.rounded(t.active, t.line, 15));
            iconWrap.addView(ShellViews.glyph(app, t, "account", t.fg3, 16),
                    new FrameLayout.LayoutParams(t.dp(16), t.dp(16), Gravity.CENTER));
            unRow.addView(iconWrap, new LinearLayout.LayoutParams(t.dp(30), t.dp(30)));
            TextView unLabel = ShellViews.singleLine(app, t, string(R.string.ui_unassigned), 15, t.fg, t.regular);
            LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(0, -2, 1f);
            uLp.setMarginStart(t.dp(12));
            unRow.addView(unLabel, uLp);
            if (currentId.isEmpty()) {
                unRow.addView(ShellViews.glyph(app, t, "check", t.fg, 15), new LinearLayout.LayoutParams(t.dp(15), t.dp(15)));
            }
            panel.addView(unRow, new LinearLayout.LayoutParams(-1, -2));
            rows++;
        }

        if (!loaded && filtered.isEmpty()) {
            if (rows > 0) ShellViews.addHairline(panel, t, 56);
            TextView loading = ShellViews.text(app, t, string(R.string.ui_loading), 14, t.fg3, t.regular);
            loading.setPadding(t.dp(16), t.dp(14), t.dp(16), t.dp(14));
            panel.addView(loading, new LinearLayout.LayoutParams(-1, -2));
            host.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        if (filtered.isEmpty() && !q.isEmpty()) {
            host.addView(ShellViews.emptyState(app, t, "search", string(R.string.swipe_no_people_found), null, null, null));
            return;
        }

        for (JSONObject member : filtered) {
            if (rows > 0) ShellViews.addHairline(panel, t, 56);
            JSONObject user = member.optJSONObject("user");
            String uid = value(user, "id");
            String rawName = TicketUi.name(user);
            String displayName = uid.equals(meId) ? string(R.string.swipe_you_suffix, rawName) : rawName;
            String availability = value(member, "availability");
            String email = value(user, "email");
            StringBuilder sub = new StringBuilder();
            if (!availability.isEmpty()) sub.append(AndroidStrings.label(availability));
            if (!email.isEmpty() && !email.equals(rawName)) {
                if (sub.length() > 0) sub.append(" · ");
                sub.append(email);
            }

            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(14), t.dp(9), t.dp(14), t.dp(9));
            row.setMinimumHeight(t.dp(52));
            ShellViews.press(row, t, () -> {
                dialog.dismiss();
                onPick.accept(new AssigneeChoice(uid, rawName));
            });

            // Avatar + availability dot
            FrameLayout avWrap = new FrameLayout(app);
            avWrap.addView(ShellViews.avatar(app, t, rawName, uid, 30), new FrameLayout.LayoutParams(t.dp(30), t.dp(30)));
            View dot = new View(app);
            int dotColor = "online".equals(availability) ? t.solid(ShellTheme.Tone.GREEN)
                    : "away".equals(availability) ? t.solid(ShellTheme.Tone.AMBER) : t.fg4;
            dot.setBackground(t.rounded(dotColor, t.surface, Math.max(2, t.dp(1.5f)), 5));
            avWrap.addView(dot, new FrameLayout.LayoutParams(t.dp(10), t.dp(10), Gravity.END | Gravity.BOTTOM));
            row.addView(avWrap, new LinearLayout.LayoutParams(t.dp(30), t.dp(30)));

            LinearLayout copy = ShellViews.vertical(app);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            cLp.setMarginStart(t.dp(12));
            cLp.setMarginEnd(t.dp(8));
            copy.addView(ShellViews.singleLine(app, t, displayName, 15, t.fg, uid.equals(currentId) ? t.semibold : t.regular));
            if (sub.length() > 0) {
                TextView subView = ShellViews.singleLine(app, t, sub.toString(), 12, t.fg3, t.regular);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
                sLp.topMargin = t.dp(2);
                copy.addView(subView, sLp);
            }
            row.addView(copy, cLp);

            if (uid.equals(currentId)) {
                row.addView(ShellViews.glyph(app, t, "check", t.fg, 15), new LinearLayout.LayoutParams(t.dp(15), t.dp(15)));
            }
            panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            rows++;
        }
        host.addView(panel, new LinearLayout.LayoutParams(-1, -2));
    }

    static List<JSONObject> fetchAssignableMembers(MainActivity app) throws Exception {
        List<JSONObject> list = new ArrayList<>();
        String cursor = "";
        do {
            JSONObject resp = app.api.get("/v1/members?limit=100" + (cursor.isEmpty() ? "" : "&cursor=" + NativeApi.enc(cursor)));
            JSONArray data = TicketUi.array(resp, "data");
            for (int i = 0; i < data.length(); i++) {
                JSONObject member = data.optJSONObject(i);
                if (member == null || "viewer".equals(value(member, "role"))) continue;
                JSONObject user = member.optJSONObject("user");
                if (user != null && !value(user, "id").isEmpty()) list.add(member);
            }
            String next = value(resp, "next_cursor");
            if (next.equals(cursor)) break;
            cursor = next;
        } while (!cursor.isEmpty());
        return list;
    }

    // --- 3. Context Menu Sheet (long-press / accessibility menu matching iOS InboxView.menu) ---

    static void showTicketContextMenu(MainActivity app, JSONObject ticket, ContextCallbacks cb) {
        ShellTheme t = app.theme();
        String number = value(ticket, "number");
        String title = number.isEmpty() ? string(R.string.swipe_ticket_actions) : "#" + number;
        String status = value(ticket, "status");
        boolean done = isDoneStatus(status);
        boolean snoozed = isSnoozed(ticket);
        boolean spam = ticket.optBoolean("spam", false);
        String assigneeId = value(ticket.optJSONObject("assignee"), "id");
        boolean isMine = !app.userId().isEmpty() && app.userId().equals(assigneeId);

        ShellViews.showSheet(app, title, null, null, true, (body, dialog) -> {
            LinearLayout primary = ShellViews.panel(app, t);
            sheetRow(app, primary, "check_circle", ShellTheme.Tone.GRAY, string(R.string.ui_select), "", false, () -> {
                dialog.dismiss();
                cb.onSelect();
            });
            ShellViews.addHairline(primary, t, 46);
            if (!isMine) {
                sheetRow(app, primary, "assign_me", ShellTheme.Tone.BLUE, string(R.string.swipe_assign_me), "", false, () -> {
                    dialog.dismiss();
                    cb.onAssignToMe();
                });
                ShellViews.addHairline(primary, t, 46);
            }
            sheetRow(app, primary, "team", ShellTheme.Tone.INDIGO, string(R.string.swipe_assign_ellipsis), "", false, () -> {
                dialog.dismiss();
                cb.onAssignPicker();
            });
            ShellViews.addHairline(primary, t, 46);
            sheetRow(app, primary, done ? "reopen" : "check", done ? ShellTheme.Tone.BLUE : ShellTheme.Tone.GREEN,
                    done ? string(R.string.swipe_reopen) : string(R.string.swipe_solve), "", false, () -> {
                        dialog.dismiss();
                        cb.onSolveOrReopen();
                    });
            ShellViews.addHairline(primary, t, 46);
            sheetRow(app, primary, "alarm", ShellTheme.Tone.VIOLET,
                    snoozed ? string(R.string.swipe_unsnooze) : string(R.string.swipe_snooze), "", false, () -> {
                        dialog.dismiss();
                        cb.onSnooze();
                    });
            body.addView(primary, new LinearLayout.LayoutParams(-1, -2));

            // Status & Priority pickers
            LinearLayout props = ShellViews.panel(app, t);
            sheetRow(app, props, "status", ShellTheme.statusTone(status),
                    string(R.string.ui_status), TicketUi.status(status), false, () -> {
                        dialog.dismiss();
                        showStatusSheet(app, status, cb::onStatus);
                    });
            ShellViews.addHairline(props, t, 46);
            String priority = value(ticket, "priority");
            sheetRow(app, props, "priority", ShellTheme.priorityTone(priority),
                    string(R.string.ui_priority), TicketUi.priority(priority), false, () -> {
                        dialog.dismiss();
                        showPrioritySheet(app, priority, cb::onPriority);
                    });
            LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(-1, -2);
            ppLp.topMargin = t.dp(14);
            body.addView(props, ppLp);

            // Spam toggle
            LinearLayout danger = ShellViews.panel(app, t);
            sheetRow(app, danger, "ban", spam ? ShellTheme.Tone.GRAY : ShellTheme.Tone.RED,
                    spam ? string(R.string.swipe_not_spam) : string(R.string.shell_mark_spam), "", false, () -> {
                        dialog.dismiss();
                        cb.onToggleSpam();
                    });
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
            dLp.topMargin = t.dp(14);
            body.addView(danger, dLp);
        });
    }

    static void showStatusSheet(MainActivity app, String currentStatus, Consumer<String> onPick) {
        ShellTheme t = app.theme();
        ShellViews.showSheet(app, string(R.string.ui_ticket_status), null, null, true, (body, dialog) -> {
            LinearLayout panel = ShellViews.panel(app, t);
            for (int i = 0; i < TicketUi.STATUSES.length; i++) {
                if (i > 0) ShellViews.addHairline(panel, t, 46);
                String st = TicketUi.STATUSES[i];
                sheetRow(app, panel, "status", ShellTheme.statusTone(st),
                        TicketUi.status(st), "", st.equals(currentStatus), () -> {
                            dialog.dismiss();
                            if (!st.equals(currentStatus)) onPick.accept(st);
                        });
            }
            body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        });
    }

    static void showPrioritySheet(MainActivity app, String currentPriority, Consumer<String> onPick) {
        ShellTheme t = app.theme();
        ShellViews.showSheet(app, string(R.string.ui_ticket_priority), null, null, true, (body, dialog) -> {
            LinearLayout panel = ShellViews.panel(app, t);
            for (int i = 0; i < TicketUi.PRIORITIES.length; i++) {
                if (i > 0) ShellViews.addHairline(panel, t, 46);
                String pr = TicketUi.PRIORITIES[i];
                sheetRow(app, panel, "priority", ShellTheme.priorityTone(pr),
                        TicketUi.priority(pr), "", pr.equals(currentPriority), () -> {
                            dialog.dismiss();
                            if (!pr.equals(currentPriority)) onPick.accept(pr);
                        });
            }
            body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        });
    }

    // --- 4. Required Fields on Solve Sheet (matching iOS TicketFieldEditor.RequiredFieldsSheet) ---

    static void showRequiredFieldsSheet(MainActivity app, JSONObject ticket, String serverDetail, RequiredSolveHandler handler) {
        ShellTheme t = app.theme();
        ShellViews.showSheet(app, string(R.string.swipe_required_title), null, null, true, (body, dialog) -> {
            LinearLayout host = ShellViews.vertical(app);
            body.addView(host, new LinearLayout.LayoutParams(-1, -2));
            host.addView(ShellViews.skeletonRows(app, t, 3));

            app.load(() -> {
                JSONObject fieldsResp = app.api.get("/v1/custom-fields?entity=ticket");
                List<JSONObject> members = new ArrayList<>();
                JSONArray rawFields = TicketUi.array(fieldsResp, "data");
                boolean needsMembers = false;
                for (int i = 0; i < rawFields.length(); i++) {
                    JSONObject f = rawFields.optJSONObject(i);
                    if (f != null && f.optBoolean("required_on_solve") && !f.optBoolean("archived")
                            && "user".equals(value(f, "type"))) {
                        needsMembers = true;
                    }
                }
                if (needsMembers) {
                    try { members = fetchAssignableMembers(app); } catch (Exception ignored) {}
                }
                return new Object[]{rawFields, members};
            }, bundle -> {
                if (!dialog.isShowing()) return;
                JSONArray rawFields = (JSONArray) bundle[0];
                @SuppressWarnings("unchecked")
                List<JSONObject> members = (List<JSONObject>) bundle[1];
                JSONObject existing = ticket.optJSONObject("fields");
                if (existing == null) existing = new JSONObject();

                List<JSONObject> required = new ArrayList<>();
                List<JSONObject> missing = new ArrayList<>();
                for (int i = 0; i < rawFields.length(); i++) {
                    JSONObject f = rawFields.optJSONObject(i);
                    if (f == null || f.optBoolean("archived") || !f.optBoolean("required_on_solve")) continue;
                    required.add(f);
                    if (isFieldValueEmpty(existing.opt(value(f, "key")), value(f, "type"))) missing.add(f);
                }
                List<JSONObject> toShow = missing.isEmpty() ? required : missing;
                host.removeAllViews();

                if (toShow.isEmpty()) {
                    host.addView(ShellViews.notice(app, t,
                            serverDetail == null || serverDetail.isEmpty()
                                    ? string(R.string.swipe_needed_before_solving) : serverDetail,
                            ShellTheme.Tone.AMBER));
                    if (handler != null) {
                        LinearLayout openBtn = ShellViews.inkButton(app, t, string(R.string.swipe_open_ticket_to_edit), null, () -> {
                            dialog.dismiss();
                            handler.onOpenTicket();
                        });
                        LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(-1, t.dp(48));
                        oLp.topMargin = t.dp(14);
                        host.addView(openBtn, oLp);
                    }
                    return;
                }

                renderRequiredFieldsForm(app, host, toShow, existing, members, dialog, handler);
            }, error -> {
                if (!dialog.isShowing()) return;
                host.removeAllViews();
                host.addView(ShellViews.notice(app, t,
                        serverDetail == null || serverDetail.isEmpty() ? error.getMessage() : serverDetail,
                        ShellTheme.Tone.AMBER));
                if (handler != null) {
                    LinearLayout openBtn = ShellViews.inkButton(app, t, string(R.string.swipe_open_ticket_to_edit), null, () -> {
                        dialog.dismiss();
                        handler.onOpenTicket();
                    });
                    LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(-1, t.dp(48));
                    oLp.topMargin = t.dp(14);
                    host.addView(openBtn, oLp);
                }
            });
        });
    }

    private static void renderRequiredFieldsForm(MainActivity app, LinearLayout host, List<JSONObject> fields,
                                                 JSONObject initial, List<JSONObject> members,
                                                 Dialog dialog, RequiredSolveHandler handler) {
        ShellTheme t = app.theme();
        String intro = fields.size() == 1
                ? string(R.string.swipe_required_hint_one, value(fields.get(0), "name"))
                : string(R.string.swipe_required_hint_many, fields.size());
        LinearLayout notice = ShellViews.notice(app, t, intro, ShellTheme.Tone.AMBER);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
        nLp.bottomMargin = t.dp(16);
        host.addView(notice, nLp);

        Map<String, Object> values = new LinkedHashMap<>();
        for (JSONObject f : fields) {
            String key = value(f, "key");
            if (initial.has(key) && !initial.isNull(key)) values.put(key, initial.opt(key));
        }

        LinearLayout errorBanner = ShellViews.formError(app, t);
        LinearLayout[] submitBtnRef = new LinearLayout[1];
        boolean[] saving = {false};

        Runnable syncSubmit = () -> {
            if (submitBtnRef[0] == null) return;
            boolean ready = !saving[0];
            for (JSONObject f : fields) {
                if (isFieldValueEmpty(values.get(value(f, "key")), value(f, "type"))) {
                    ready = false;
                    break;
                }
            }
            submitBtnRef[0].setEnabled(ready);
            submitBtnRef[0].setAlpha(ready ? 1f : 0.45f);
        };

        for (JSONObject field : fields) {
            String key = value(field, "key");
            String name = value(field, "name");
            String type = value(field, "type");
            String desc = value(field, "description");

            TextView heading = ShellViews.sectionLabel(app, t, name);
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
            hLp.bottomMargin = t.dp(6);
            host.addView(heading, hLp);

            View editor = buildFieldEditor(app, field, values, members, syncSubmit);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
            eLp.bottomMargin = t.dp(desc.isEmpty() ? 14 : 4);
            host.addView(editor, eLp);

            if (!desc.isEmpty()) {
                TextView help = ShellViews.text(app, t, desc, 12, t.fg3, t.regular);
                help.setPaddingRelative(t.dp(4), 0, t.dp(4), t.dp(12));
                host.addView(help, new LinearLayout.LayoutParams(-1, -2));
            }
        }

        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.bottomMargin = t.dp(10);
        host.addView(errorBanner, errLp);

        LinearLayout submit = ShellViews.inkButton(app, t, string(R.string.swipe_fill_and_solve), "check", () -> {
            if (saving[0]) return;
            JSONObject patch = new JSONObject();
            try {
                for (JSONObject f : fields) {
                    String key = value(f, "key");
                    Object val = values.get(key);
                    if (val != null) patch.put(key, val);
                }
            } catch (Exception ignored) {}
            saving[0] = true;
            ShellViews.setFormError(errorBanner, null);
            syncSubmit.run();
            handler.onSubmit(patch, dialog::dismiss, errMsg -> {
                saving[0] = false;
                ShellViews.setFormError(errorBanner, errMsg);
                syncSubmit.run();
            });
        });
        submitBtnRef[0] = submit;
        host.addView(submit, new LinearLayout.LayoutParams(-1, t.dp(48)));
        syncSubmit.run();
    }

    private static View buildFieldEditor(MainActivity app, JSONObject field, Map<String, Object> values,
                                         List<JSONObject> members, Runnable onChange) {
        ShellTheme t = app.theme();
        String key = value(field, "key");
        String type = value(field, "type");
        String name = value(field, "name");

        switch (type) {
            case "select", "multi_select" -> {
                boolean multi = "multi_select".equals(type);
                JSONArray options = TicketUi.array(field, "options");
                LinearLayout panel = ShellViews.panel(app, t);
                Runnable[] rebuild = new Runnable[1];
                rebuild[0] = () -> {
                    panel.removeAllViews();
                    for (int i = 0; i < options.length(); i++) {
                        if (i > 0) ShellViews.addHairline(panel, t, 40);
                        JSONObject opt = options.optJSONObject(i);
                        String optId = value(opt, "id");
                        String optLabel = value(opt, "label");
                        if (optLabel.isEmpty()) optLabel = optId;
                        ShellTheme.Tone dotTone = ShellTheme.Tone.fromName(value(opt, "color"));
                        boolean selected = isOptionSelected(values.get(key), optId, multi);

                        LinearLayout row = ShellViews.horizontal(app);
                        row.setPaddingRelative(t.dp(14), t.dp(11), t.dp(14), t.dp(11));
                        row.setMinimumHeight(t.dp(46));
                        ShellViews.press(row, t, () -> {
                            toggleOption(values, key, optId, multi);
                            rebuild[0].run();
                            onChange.run();
                        });
                        GradientDrawable dot = new GradientDrawable();
                        dot.setShape(GradientDrawable.OVAL);
                        dot.setColor(t.solid(dotTone));
                        View dotView = new View(app);
                        dotView.setBackground(dot);
                        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(9), t.dp(9));
                        dLp.setMarginEnd(t.dp(12));
                        row.addView(dotView, dLp);
                        row.addView(ShellViews.singleLine(app, t, optLabel, 15, t.fg, selected ? t.semibold : t.regular),
                                new LinearLayout.LayoutParams(0, -2, 1f));
                        if (selected) {
                            row.addView(ShellViews.glyph(app, t, "check", t.fg, 15), new LinearLayout.LayoutParams(t.dp(15), t.dp(15)));
                        }
                        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
                    }
                };
                rebuild[0].run();
                return panel;
            }
            case "checkbox" -> {
                LinearLayout panel = ShellViews.panel(app, t);
                Runnable[] rebuild = new Runnable[1];
                rebuild[0] = () -> {
                    panel.removeAllViews();
                    boolean checked = Boolean.TRUE.equals(values.get(key));
                    sheetRow(app, panel, checked ? "check_circle" : "status",
                            checked ? ShellTheme.Tone.GREEN : ShellTheme.Tone.GRAY,
                            name, checked ? string(R.string.swipe_yes) : string(R.string.swipe_no), checked, () -> {
                                values.put(key, !checked);
                                rebuild[0].run();
                                onChange.run();
                            });
                };
                rebuild[0].run();
                return panel;
            }
            case "date" -> {
                LinearLayout panel = ShellViews.panel(app, t);
                Runnable[] rebuild = new Runnable[1];
                rebuild[0] = () -> {
                    panel.removeAllViews();
                    String cur = values.get(key) instanceof String s ? s : "";
                    sheetRow(app, panel, "calendar", ShellTheme.Tone.BLUE,
                            cur.isEmpty() ? string(R.string.swipe_pick_date) : cur, "", false, () -> {
                                LocalDate init = LocalDate.now();
                                if (!cur.isEmpty()) {
                                    try { init = LocalDate.parse(cur.substring(0, Math.min(10, cur.length()))); }
                                    catch (Exception ignored) {}
                                }
                                new DatePickerDialog(app, (v, y, m, d) -> {
                                    values.put(key, String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d));
                                    rebuild[0].run();
                                    onChange.run();
                                }, init.getYear(), init.getMonthValue() - 1, init.getDayOfMonth()).show();
                            });
                    if (!cur.isEmpty()) {
                        ShellViews.addHairline(panel, t, 46);
                        sheetRow(app, panel, "close", ShellTheme.Tone.GRAY, string(R.string.swipe_clear_date), "", false, () -> {
                            values.remove(key);
                            rebuild[0].run();
                            onChange.run();
                        });
                    }
                };
                rebuild[0].run();
                return panel;
            }
            case "user" -> {
                LinearLayout panel = ShellViews.panel(app, t);
                Runnable[] rebuild = new Runnable[1];
                rebuild[0] = () -> {
                    panel.removeAllViews();
                    String cur = values.get(key) instanceof String s ? s : "";
                    sheetRow(app, panel, "account", ShellTheme.Tone.GRAY, string(R.string.swipe_nobody), "", cur.isEmpty(), () -> {
                        values.remove(key);
                        rebuild[0].run();
                        onChange.run();
                    });
                    for (JSONObject member : members) {
                        ShellViews.addHairline(panel, t, 46);
                        JSONObject user = member.optJSONObject("user");
                        String uid = value(user, "id");
                        String uName = TicketUi.name(user);
                        sheetRow(app, panel, "account", ShellTheme.avatarTone(uid), uName, "", uid.equals(cur), () -> {
                            values.put(key, uid);
                            rebuild[0].run();
                            onChange.run();
                        });
                    }
                };
                rebuild[0].run();
                return panel;
            }
            default -> {
                boolean longText = "long_text".equals(type);
                String prompt = switch (type) {
                    case "url" -> "https://";
                    case "email" -> "name@company.com";
                    case "number" -> "0";
                    default -> name;
                };
                ShellViews.Field inputField = new ShellViews.Field(app, t, null, prompt, false);
                EditText et = inputField.input;
                if (longText) {
                    et.setSingleLine(false);
                    et.setMinLines(3);
                    et.setMaxLines(6);
                    et.setGravity(Gravity.TOP | Gravity.START);
                    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                } else if ("number".equals(type)) {
                    et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
                } else if ("email".equals(type)) {
                    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                } else if ("url".equals(type)) {
                    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                }
                if (values.get(key) != null) et.setText(String.valueOf(values.get(key)));
                et.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        String raw = s == null ? "" : s.toString();
                        String trimmed = raw.trim();
                        if (trimmed.isEmpty()) {
                            values.remove(key);
                        } else if ("number".equals(type)) {
                            try { values.put(key, Double.parseDouble(trimmed.replace(',', '.'))); }
                            catch (NumberFormatException ignored) { values.put(key, trimmed); }
                        } else {
                            values.put(key, longText ? raw : trimmed);
                        }
                        onChange.run();
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                return inputField.container;
            }
        }
    }

    private static boolean isOptionSelected(Object val, String optId, boolean multi) {
        if (val == null) return false;
        if (!multi) return optId.equals(String.valueOf(val));
        if (val instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) {
                if (optId.equals(arr.optString(i))) return true;
            }
        }
        return false;
    }

    private static void toggleOption(Map<String, Object> values, String key, String optId, boolean multi) {
        if (!multi) {
            if (optId.equals(String.valueOf(values.get(key)))) values.remove(key);
            else values.put(key, optId);
            return;
        }
        List<String> current = new ArrayList<>();
        if (values.get(key) instanceof JSONArray arr) {
            for (int i = 0; i < arr.length(); i++) current.add(arr.optString(i));
        }
        if (!current.remove(optId)) current.add(optId);
        if (current.isEmpty()) values.remove(key);
        else values.put(key, new JSONArray(current));
    }

    private static boolean isFieldValueEmpty(Object val, String type) {
        if (val == null || val == JSONObject.NULL) return true;
        if ("checkbox".equals(type)) return !Boolean.TRUE.equals(val);
        if ("multi_select".equals(type)) return !(val instanceof JSONArray arr) || arr.length() == 0;
        if ("number".equals(type)) return !(val instanceof Number) && String.valueOf(val).trim().isEmpty();
        return String.valueOf(val).trim().isEmpty();
    }

    private static void sheetRow(MainActivity app, LinearLayout panel, String symbol, ShellTheme.Tone tone,
                                 String title, String trailingText, boolean selected, Runnable action) {
        ShellTheme t = app.theme();
        LinearLayout row = ShellViews.horizontal(app);
        row.setPaddingRelative(t.dp(14), t.dp(11), t.dp(14), t.dp(11));
        row.setMinimumHeight(t.dp(46));
        ShellViews.press(row, t, action);

        if (symbol != null) {
            ImageView icon = ShellViews.glyph(app, t, symbol,
                    tone == ShellTheme.Tone.GRAY ? t.fg2 : t.toneText(tone), 17);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
            iLp.setMarginEnd(t.dp(12));
            row.addView(icon, iLp);
        }
        row.addView(ShellViews.singleLine(app, t, title, 15, t.fg, selected ? t.semibold : t.regular),
                new LinearLayout.LayoutParams(0, -2, 1f));
        if (trailingText != null && !trailingText.isEmpty()) {
            TextView sub = ShellViews.singleLine(app, t, trailingText, 13.5f, t.fg3, t.regular);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
            sLp.setMarginStart(t.dp(8));
            row.addView(sub, sLp);
        }
        if (selected) {
            ImageView ck = ShellViews.glyph(app, t, "check", t.fg, 15);
            LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(t.dp(15), t.dp(15));
            ckLp.setMarginStart(t.dp(8));
            row.addView(ck, ckLp);
        }
        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private static Instant parseInstant(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try { return Instant.parse(raw); }
        catch (DateTimeParseException ignored) { return null; }
    }
}
