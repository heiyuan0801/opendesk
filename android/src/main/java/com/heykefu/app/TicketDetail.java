package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;
import static com.heykefu.app.NativeApi.data;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.SearchView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class TicketDetail {
    private static final int MAX_SAVED_REPLIES = 10;
    private static final String[] REPLY_LANGUAGES = {"", "zh-Hans", "zh-Hant", "en", "es", "fr", "de", "pt", "ja", "ko"};
    private final MainActivity app;
    private final String reference;
    private final TicketAttachments attachments;
    private final TicketUi.RequestKey sendKey = new TicketUi.RequestKey();
    private final Map<String, JSONObject> messages = new LinkedHashMap<>();
    private final Map<String, MessageTranslation> translations = new LinkedHashMap<>();
    private final Map<String, View> visibleIncoming = new LinkedHashMap<>();
    private final Set<String> attemptedIncoming = new HashSet<>();
    private final Set<String> originalMessages = new HashSet<>();
    private final Map<String, SavedReply> usedReplies = new LinkedHashMap<>();
    private final List<String> translating = new ArrayList<>();
    private final List<JSONObject> cachedMembers = new ArrayList<>();
    private String workspace;
    private String teamId = "";
    private String teamName = "";
    private JSONObject ticket;
    private int changes;
    private boolean refreshing;
    private boolean refreshPending;
    private boolean working;
    private boolean drafting;
    private boolean loadingSavedReplies;
    private boolean incomingCache;
    private boolean translationAvailable = true;
    private boolean autoTranslateIncoming;
    private boolean autoTranslateOutgoing;
    private boolean autoTranslating;
    private LinearLayout page;
    private LinearLayout header;
    private LinearLayout details;
    private LinearLayout timeline;
    private LinearLayout compactComposer;
    private ImageButton compactReplyMode;
    private ImageButton compactNoteMode;
    private ImageButton compactAttach;
    private ImageButton compactSend;
    private TextView compactDraft;
    private int messageMode;
    private LinearLayout editorPanel;
    private AlertDialog composeDialog;
    private AlertDialog replyPreview;
    private EditText composer;
    private Spinner kind;
    private Button send;
    private Button draft;
    private Button translateReply;
    private Button savedReplies;
    private Button savedReplyActions;

    private record MessageTranslation(String original, String translated) {}

    TicketDetail(MainActivity app, String reference) {
        this.app = app;
        this.reference = reference;
        attachments = new TicketAttachments(app);
    }

    void show() {
        String current = app.workspaceId();
        if (current == null || current.isEmpty()) return;
        workspace = current;
        openPage(this::requestRefresh);
        View loading = ShellViews.skeletonRows(app, app.theme(), 5);
        page.addView(loading, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout openPage = page;
        String ref = "/v1/tickets/" + NativeApi.enc(reference);
        TicketUi.load(app, () -> {
            JSONObject info = app.api.get(ref);
            String id = value(info, "id");
            JSONObject thread = app.api.get(path(id) + "/messages");
            return new JSONObject[]{info, thread};
        }, result -> {
            openPage.removeView(loading);
            ticket = result[0];
            messages.clear();
            merge(result[1]);
            render();
            app.watchTicket(value(ticket, "id"), this::refreshLive);
            if (app.canWrite()) loadTranslationPolicy();
        }, () -> {
            openPage.removeView(loading);
            openPage.addView(ShellViews.emptyState(app, app.theme(), "wifi_off",
                    string(R.string.shell_load_error_title),
                    string(R.string.ui_unable_to_connect_to_heykefu_check_your_connection),
                    string(R.string.ui_try_again), this::show));
        });
    }

    private void openPage(Runnable refresh) {
        page = app.page("", true, refresh, false);
        page.setBackgroundColor(app.chromeColor());
        page.setPadding(app.dp(14), app.dp(10), app.dp(14), app.dp(14));
        header = app.pageHeader();
        header.setBackgroundColor(app.chromeColor());
        header.setPadding(app.dp(12), app.dp(2), app.dp(12), app.dp(6));
        renderHeader();
    }

    private String path(String id) {
        return "/v1/tickets/" + NativeApi.enc(id);
    }

    private String ticketPath() {
        return path(value(ticket, "id"));
    }

    private void requestRefresh() {
        if (ticket != null && timeline != null) {
            refreshLive();
            if (app.canWrite()) loadTranslationPolicy();
        }
        else show();
    }

    private void loadTranslationPolicy() {
        app.load(() -> app.api.get("/v1/ai/config"), config -> {
            JSONObject translation = config.optJSONObject("translation");
            JSONObject features = config.optJSONObject("features");
            translationAvailable = translation == null ? config.optBoolean("enabled") : translation.optBoolean("enabled");
            incomingCache = translation != null && translation.optBoolean("incoming_cache");
            autoTranslateIncoming = translationAvailable && features != null && features.optBoolean("auto_translate_incoming");
            autoTranslateOutgoing = translationAvailable && features != null && features.optBoolean("auto_translate_outgoing");
            renderTimeline();
            updateSendButton();
        }, ignored -> {});
    }

    private void refreshLive() {
        if (ticket == null || !TicketUi.active(app, page, workspace)) return;
        if (refreshing || working) {
            refreshPending = true;
            return;
        }
        refreshing = true;
        refreshPending = false;
        int generation = changes;
        String endpoint = ticketPath();
        app.load(() -> new JSONObject[]{app.api.get(endpoint), app.api.get(endpoint + "/messages")}, snapshot -> {
            if (changes == generation) {
                ticket = snapshot[0];
                messages.clear();
                merge(snapshot[1]);
                renderHeader();
                renderDetails();
                renderTimeline();
                styleCompactComposer();
                updateTeam();
            } else {
                refreshPending = true;
            }
            finishRefresh();
        }, error -> {
            if (error instanceof NativeApi.Error denied && (denied.status == 403 || denied.status == 404)) {
                showUnavailable();
                return;
            }
            finishRefresh();
            TicketUi.report(app, error);
        });
    }

    private void showUnavailable() {
        if (replyPreview != null) replyPreview.dismiss();
        if (composeDialog != null) composeDialog.dismiss();
        ticket = null;
        messages.clear();
        translations.clear();
        openPage(null);
        app.text(page, string(R.string.ui_this_ticket_is_no_longer_available), 15);
    }

    private void finishRefresh() {
        refreshing = false;
        if (refreshPending && !working) refreshLive();
    }

    private void render() {
        renderHeader();
        details = new LinearLayout(app);
        details.setOrientation(LinearLayout.VERTICAL);
        page.addView(details, new LinearLayout.LayoutParams(-1, -2));
        renderDetails();
        updateTeam();
        timeline = new LinearLayout(app);
        timeline.setOrientation(LinearLayout.VERTICAL);
        page.addView(timeline, new LinearLayout.LayoutParams(-1, -2));
        ViewTreeObserver observer = timeline.getViewTreeObserver();
        ViewTreeObserver.OnScrollChangedListener scrolled = this::translateVisibleIncoming;
        observer.addOnScrollChangedListener(scrolled);
        timeline.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                if (observer.isAlive()) observer.removeOnScrollChangedListener(scrolled);
            }
        });
        renderTimeline();
        renderFooter();
    }

    private void renderHeader() {
        header.removeAllViews();
        header.setGravity(Gravity.CENTER_VERTICAL);
        headerButton("back", string(R.string.ui_back), app::goBack);
        ShellTheme t = app.theme();
        LinearLayout contact = new LinearLayout(app);
        contact.setGravity(Gravity.CENTER_VERTICAL);
        contact.setPadding(app.dp(9), 0, app.dp(10), 0);
        contact.setBackground(t.ripple(t.glassFill, t.line, 22));
        contact.setElevation(app.dp(1));
        LinearLayout.LayoutParams contactParams = new LinearLayout.LayoutParams(0, app.dp(44), 1);
        contactParams.setMarginStart(app.dp(8));
        contactParams.setMarginEnd(app.dp(8));
        header.addView(contact, contactParams);
        if (ticket == null) {
            contact.addView(label(string(R.string.ui_ticket), 14, app.inkColor(), true));
            return;
        }
        JSONObject person = ticket.optJSONObject("contact");
        String contactName = contactName();
        if (person != null) {
            TextView initials = avatar(contactName, value(person, "id"), 28);
            LinearLayout.LayoutParams initialsParams = new LinearLayout.LayoutParams(app.dp(28), app.dp(28));
            initialsParams.setMarginEnd(app.dp(8));
            contact.addView(initials, initialsParams);
        }
        LinearLayout identity = new LinearLayout(app);
        identity.setOrientation(LinearLayout.VERTICAL);
        contact.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));
        TextView name = label(contactName, 14.5f, app.inkColor(), true);
        oneLine(name);
        identity.addView(name);
        String number = value(ticket, "number");
        TextView meta = label((number.isEmpty() ? "" : "#" + number + " · ") + channelName(), 11.5f, app.mutedColor(), false);
        meta.setTypeface(app.monoFont());
        oneLine(meta);
        identity.addView(meta);
        contact.setContentDescription(contactName + ", " + string(R.string.ui_ticket_details));
        contact.setOnClickListener(view -> showDetails());
        contact.setFocusable(true);

        ImageButton more = headerButton("more", string(R.string.ui_more), () -> {});
        more.setOnClickListener(view -> showMore(more));
        if (app.canWrite()) {
            String current = value(ticket, "status");
            boolean done = TicketActionSheets.isDoneStatus(current);
            String action = done ? string(R.string.ui_reopen) : string(R.string.ui_solve);
            ImageButton resolve = headerButton(done ? "reopen" : "check", action,
                    () -> updateWithFeedback("status", done ? "open" : "solved",
                            done ? string(R.string.swipe_reopened_toast, number)
                                    : string(R.string.swipe_solved_toast, number),
                            current.isEmpty() ? "open" : current, !done));
            LinearLayout.LayoutParams actionParams = (LinearLayout.LayoutParams) resolve.getLayoutParams();
            actionParams.setMarginStart(app.dp(8));
            if (!done) {
                resolve.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, 22));
                resolve.setImageDrawable(new UiIcon("check", t.inverseFg, app.dp(19)));
            }
        }
    }

    private ImageButton headerButton(String symbol, String description, Runnable onClick) {
        ImageButton button = app.iconButton(header, symbol, description, onClick);
        button.setLayoutParams(new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));
        return button;
    }

    private void showMore(View anchor) {
        PopupMenu menu = new PopupMenu(app, anchor);
        if (app.canWrite() && ticket != null) {
            boolean snoozed = TicketActionSheets.isSnoozed(ticket);
            menu.getMenu().add(snoozed ? string(R.string.swipe_unsnooze) : string(R.string.swipe_snooze))
                    .setOnMenuItemClickListener(item -> { openSnooze(); return true; });
            menu.getMenu().add(string(R.string.swipe_assign_ellipsis))
                    .setOnMenuItemClickListener(item -> { chooseAssignee(); return true; });
        }
        menu.getMenu().add(string(R.string.ui_details)).setOnMenuItemClickListener(item -> { showDetails(); return true; });
        menu.getMenu().add(string(R.string.ui_refresh)).setOnMenuItemClickListener(item -> { requestRefresh(); return true; });
        menu.show();
    }

    private void showDetails() {
        if (ticket == null) return;
        JSONObject person = ticket.optJSONObject("contact");
        String email = value(person, "email");
        String assignee = TicketUi.name(ticket.optJSONObject("assignee"));
        StringBuilder meta = new StringBuilder(contactName());
        if (!email.isEmpty() && !email.equals(contactName())) meta.append('\n').append(email);
        meta.append("\n\n").append(channelName()).append(" · ").append(TicketUi.status(value(ticket, "status")));
        if (!assignee.isEmpty()) meta.append('\n').append(string(R.string.ui_assignee)).append(" · ").append(assignee);
        new AlertDialog.Builder(app).setTitle(TicketUi.title(ticket)).setMessage(meta)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private String contactName() {
        String name = TicketUi.name(ticket.optJSONObject("contact"));
        return name.isEmpty() ? string(R.string.ui_unknown) : name;
    }

    private String channelName() {
        return switch (value(ticket, "channel")) {
            case "chat" -> string(R.string.ui_chat);
            case "email" -> {
                String address = value(ticket, "received_at");
                yield address.isEmpty() ? string(R.string.ui_email) : address;
            }
            case "phone" -> string(R.string.ui_phone);
            case "portal" -> string(R.string.ui_portal);
            case "whatsapp" -> "WhatsApp";
            default -> "API";
        };
    }

    private void renderDetails() {
        details.removeAllViews();
        String subject = value(ticket, "subject");
        TextView title = label(subject.isEmpty() ? string(R.string.ui_untitled_ticket) : subject, 20, app.inkColor(), true);
        title.setTextIsSelectable(true);
        details.setPadding(app.dp(4), 0, app.dp(4), app.dp(6));
        details.addView(title, new LinearLayout.LayoutParams(-1, -2));
        ChipFlow properties = new ChipFlow();
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-1, -2);
        chipParams.topMargin = app.dp(12);
        details.addView(properties, chipParams);
        boolean write = app.canWrite();
        String status = value(ticket, "status");
        addChip(properties, statusMark(status), TicketUi.status(status), tone(status),
                write ? () -> choose(string(R.string.ui_ticket_status), TicketUi.STATUSES, "status") : null);
        String priority = value(ticket, "priority");
        addChip(properties, "▥", TicketUi.priority(priority), tone(priority),
                write ? () -> choose(string(R.string.ui_ticket_priority), TicketUi.PRIORITIES, "priority") : null);
        String severity = value(ticket, "severity");
        if (!severity.isEmpty()) addChip(properties, "", severity.toUpperCase(Locale.ROOT), tone(severity), null);
        JSONObject assigned = ticket.optJSONObject("assignee");
        String assignee = TicketUi.name(assigned);
        if (!assignee.isEmpty() && value(assigned, "id").equals(app.userId())) assignee = string(R.string.ui_you);
        addChip(properties, "", assignee.isEmpty() ? string(R.string.ui_unassigned) : assignee, 0,
                write ? this::chooseAssignee : null);
        String currentTeam = value(ticket, "team_id");
        String team = currentTeam.isEmpty() ? string(R.string.ui_no_team) :
                currentTeam.equals(teamId) && !teamName.isEmpty() ? teamName : string(R.string.ui_team);
        addChip(properties, "", team, 0, null);
        if (TicketActionSheets.isSnoozed(ticket)) {
            String snoozedLabel = formatSnoozedChip(value(ticket, "snoozed_until"));
            if (!snoozedLabel.isEmpty()) {
                addChip(properties, "⏰", snoozedLabel, tone("violet"), write ? this::openSnooze : null);
            }
        }
        JSONArray tags = TicketUi.array(ticket, "tags");
        for (int i = 0; i < tags.length(); i++) {
            JSONObject tag = tags.optJSONObject(i);
            String tagName = value(tag, "name");
            if (!tagName.isEmpty()) addChip(properties, "", tagName, tone(value(tag, "color")), null);
        }
    }

    private void updateTeam() {
        String currentTeam = value(ticket, "team_id");
        if (currentTeam.equals(teamId)) return;
        teamId = currentTeam;
        teamName = "";
        if (currentTeam.isEmpty()) return;
        app.load(() -> app.api.get("/v1/teams/" + NativeApi.enc(currentTeam)), team -> {
            if (!teamId.equals(currentTeam) || ticket == null) return;
            teamName = value(team, "name");
            renderDetails();
        }, ignored -> {});
    }

    private void addChip(ChipFlow flow, String mark, String text, int tone, Runnable action) {
        if (text.isEmpty()) return;
        TextView chip = label(mark.isEmpty() ? text : mark + "  " + text, 12.5f,
                tone == 0 ? tint(0x4A4A4A, 0xC4C4C4) : mix(tone, app.inkColor(), 0.18f), true);
        oneLine(chip);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(app.dp(8), app.dp(5), app.dp(8), app.dp(5));
        int background = tone == 0 ? app.surfaceColor() : mix(app.chromeColor(), tone, 0.10f);
        int border = tone == 0 ? app.lineColor() : mix(app.chromeColor(), tone, 0.18f);
        chip.setBackground(action == null ? app.shape(background, border, 6) : app.ripple(background, border, 6));
        if (action != null) {
            chip.setFocusable(true);
            chip.setOnClickListener(view -> action.run());
        }
        flow.addView(chip, new ViewGroup.LayoutParams(-2, -2));
    }

    private static String statusMark(String state) {
        return switch (state) {
            case "solved" -> "✓";
            case "on_hold" -> "Ⅱ";
            case "closed" -> "●";
            default -> "○";
        };
    }

    private int tone(String key) {
        return switch (key) {
            case "open", "blue" -> tint(0x2B6CF0, 0x6B9BFF);
            case "pending", "amber", "yellow", "sev3" -> tint(0xD48806, 0xF5B53D);
            case "on_hold", "violet", "purple" -> tint(0x7048E8, 0x9D85FF);
            case "solved", "green", "lime" -> tint(0x12A150, 0x3DD68C);
            case "urgent", "red", "sev1" -> tint(0xE03131, 0xFF6B6B);
            case "high", "orange", "sev2" -> tint(0xE8590C, 0xFF8A4C);
            case "teal", "cyan" -> tint(0x0C9488, 0x2DD4BF);
            case "pink", "rose" -> tint(0xD6336C, 0xF472B6);
            case "indigo" -> tint(0x4C5FD5, 0x91A7FF);
            default -> 0;
        };
    }

    private int tint(int light, int dark) {
        return 0xFF000000 | (app.theme().dark ? dark : light);
    }

    private static int mix(int background, int ink, float amount) {
        return Color.rgb(Math.round(Color.red(background) * (1 - amount) + Color.red(ink) * amount),
                Math.round(Color.green(background) * (1 - amount) + Color.green(ink) * amount),
                Math.round(Color.blue(background) * (1 - amount) + Color.blue(ink) * amount));
    }

    private TextView label(CharSequence text, float size, int color, boolean strong) {
        TextView view = new TextView(app);
        view.setIncludeFontPadding(false);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (strong) view.setTypeface(app.semiboldFont());
        return view;
    }

    private static void oneLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
    }

    private TextView avatar(String name, String seed, int size) {
        int[] colors = {tone("blue"), tone("violet"), tone("teal"), tone("orange"), tone("pink"), tone("indigo"), tone("green"), tone("amber")};
        int hash = seed.isEmpty() ? name.hashCode() : seed.hashCode();
        int tone = colors[Math.floorMod(hash, colors.length)];
        StringBuilder initials = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (part.isEmpty()) continue;
            initials.appendCodePoint(part.codePointAt(0));
            if (initials.codePointCount(0, initials.length()) == 2) break;
        }
        TextView view = label(initials.length() == 0 ? "?" : initials.toString().toUpperCase(Locale.getDefault()),
                size == 28 ? 10 : 11, mix(tone, app.inkColor(), 0.15f), true);
        view.setGravity(Gravity.CENTER);
        int fill = mix(app.surfaceColor(), tone, 0.13f);
        view.setBackground(app.shape(fill, fill, size / 2));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private void renderFooter() {
        LinearLayout footer = app.pageFooter();
        footer.setBackgroundColor(app.chromeColor());
        footer.setPadding(app.dp(10), app.dp(3), app.dp(10), app.dp(6));
        if (!app.canWrite()) {
            TextView readOnly = label(string(R.string.ui_you_can_read_this_ticket_replying_needs_an),
                    13, app.mutedColor(), false);
            readOnly.setGravity(Gravity.CENTER);
            readOnly.setPadding(app.dp(12), app.dp(10), app.dp(12), app.dp(10));
            readOnly.setBackground(app.shape(app.surfaceColor(), app.lineColor(), 20));
            footer.addView(readOnly, new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        compactComposer = new LinearLayout(app);
        compactComposer.setGravity(Gravity.CENTER_VERTICAL);
        compactComposer.setPadding(app.dp(3), app.dp(1), app.dp(4), app.dp(1));
        footer.addView(compactComposer, new LinearLayout.LayoutParams(-1, -2));
        compactReplyMode = app.iconButton(compactComposer, "reply", string(R.string.ui_writing_a_reply_switch_to_note),
                () -> changeMessageMode(1));
        compactNoteMode = app.iconButton(compactComposer, "note", string(R.string.ui_writing_a_note_switch_to_reply),
                () -> changeMessageMode(0));
        for (ImageButton mode : new ImageButton[]{compactReplyMode, compactNoteMode}) {
            mode.setBackground(app.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 22));
            mode.setLayoutParams(new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));
        }
        compactDraft = label("", 15.5f, app.mutedColor(), false);
        oneLine(compactDraft);
        compactDraft.setGravity(Gravity.CENTER_VERTICAL);
        compactDraft.setOnClickListener(view -> showComposer(messageMode));
        compactDraft.setFocusable(true);
        compactComposer.addView(compactDraft, new LinearLayout.LayoutParams(0, app.dp(44), 1));
        compactAttach = app.iconButton(compactComposer, "paperclip", string(R.string.ui_attach_a_file),
                () -> showComposer(messageMode, false));
        compactAttach.setBackground(app.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 22));
        compactAttach.setLayoutParams(new LinearLayout.LayoutParams(app.dp(44), app.dp(44)));
        compactSend = app.iconButton(compactComposer, "send", string(R.string.ui_send_reply), this::send);
        compactSend.setLayoutParams(new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
        styleCompactComposer();
    }

    private void changeMessageMode(int mode) {
        messageMode = mode;
        if (kind != null) {
            kind.setSelection(mode);
            updateComposer();
        } else styleCompactComposer();
    }

    private String composerHint() {
        if (messageMode == 1) return string(R.string.ui_write_an_internal_note);
        if ("chat".equals(value(ticket, "channel"))) return string(R.string.ui_reply_in_the_chat);
        if (ticket.optJSONObject("contact") == null) return string(R.string.ui_write_a_reply);
        String name = contactName().split("\\s+", 2)[0];
        return string(R.string.ui_reply_to, name);
    }

    private void styleCompactComposer() {
        if (compactComposer == null || ticket == null) return;
        boolean note = messageMode == 1;
        compactReplyMode.setVisibility(note ? View.GONE : View.VISIBLE);
        compactNoteMode.setVisibility(note ? View.VISIBLE : View.GONE);
        compactComposer.setBackground(note ? noteFrame(22) : app.shape(app.surfaceColor(), app.lineColor(), 22));
        String draft = composer == null ? "" : composer.getText().toString().trim();
        String count = attachments.count() == 0 ? "" : string(R.string.ticket_media_count, attachments.count());
        compactDraft.setText(draft.isEmpty() ? (count.isEmpty() ? composerHint() : count) : draft);
        compactDraft.setTextColor(draft.isEmpty() ? app.mutedColor() : app.inkColor());
        compactAttach.setContentDescription(count.isEmpty() ? string(R.string.ui_attach_a_file) : count);
        compactSend.setContentDescription(note ? string(R.string.ui_add_internal_note) : string(R.string.ui_send_reply));
        boolean editable = !working && !drafting && !loadingSavedReplies && !attachments.uploading();
        compactReplyMode.setEnabled(editable);
        compactNoteMode.setEnabled(editable);
        compactAttach.setEnabled(!working && !drafting && !loadingSavedReplies);
        boolean enabled = editable && !attachments.blocked() && (!draft.isEmpty() || attachments.ids().length() != 0);
        compactSend.setEnabled(enabled);
        int fill = enabled ? app.inkColor() : tint(0xF0F0F0, 0x2E2F33);
        compactSend.setBackground(app.shape(fill, fill, 20));
        compactSend.setColorFilter(enabled ? app.surfaceColor() : app.mutedColor());
    }

    private GradientDrawable noteFrame(int rounding) {
        GradientDrawable frame = app.shape(tint(0xFBF3EA, 0x2F2B26), tint(0xE7B882, 0x7F6437), rounding);
        frame.setStroke(app.dp(1), tint(0xE7B882, 0x7F6437), app.dp(4), app.dp(3));
        return frame;
    }

    private void choose(String title, String[] options, String field) {
        if (working || ticket == null) return;
        String current = value(ticket, field);
        String num = value(ticket, "number");
        if ("status".equals(field)) {
            TicketActionSheets.showStatusSheet(app, current, picked -> {
                boolean closing = TicketActionSheets.isDoneStatus(picked);
                String toast = closing ? string(R.string.swipe_solved_toast, num)
                        : ("#" + num + " · " + TicketUi.status(picked));
                updateWithFeedback("status", picked, toast, current.isEmpty() ? "open" : current, closing);
            });
        } else if ("priority".equals(field)) {
            TicketActionSheets.showPrioritySheet(app, current, picked ->
                    updateWithFeedback("priority", picked, "#" + num + " · " + TicketUi.priority(picked),
                            current.isEmpty() ? "normal" : current, false));
        } else {
            String[] labels = Arrays.stream(options)
                    .map(item -> field.equals("status") ? TicketUi.status(item) : TicketUi.priority(item)).toArray(String[]::new);
            new AlertDialog.Builder(app).setTitle(title).setItems(labels, (dialog, index) -> {
                if (!value(ticket, field).equals(options[index])) update(field, options[index]);
            }).setNegativeButton(android.R.string.cancel, null).show();
        }
    }

    private void chooseAssignee() {
        if (working || ticket == null) return;
        String prevId = value(ticket.optJSONObject("assignee"), "id");
        String num = value(ticket, "number");
        TicketActionSheets.showAssigneePicker(app, prevId, cachedMembers, fetched -> {
            cachedMembers.clear();
            cachedMembers.addAll(fetched);
        }, choice -> {
            if (choice.id().equals(prevId)) return;
            Object nextVal = choice.id().isEmpty() ? JSONObject.NULL : choice.id();
            Object prevVal = prevId.isEmpty() ? JSONObject.NULL : prevId;
            String toast = choice.id().isEmpty() ? string(R.string.swipe_unassigned_toast, num)
                    : choice.id().equals(app.userId()) ? string(R.string.swipe_assigned_me_toast, num)
                    : string(R.string.swipe_assigned_to_toast, num, choice.name());
            updateWithFeedback("assignee_id", nextVal, toast, prevVal, false);
        });
    }

    private void openSnooze() {
        if (working || ticket == null) return;
        String prevUntil = value(ticket, "snoozed_until");
        String num = value(ticket, "number");
        Object prevVal = prevUntil.isEmpty() ? JSONObject.NULL : prevUntil;
        TicketActionSheets.showSnoozeSheet(app, ticket,
                until -> updateWithFeedback("snoozed_until", until.toString(),
                        string(R.string.swipe_snoozed_toast, num), prevVal, false),
                () -> updateWithFeedback("snoozed_until", JSONObject.NULL,
                        string(R.string.swipe_unsnoozed_toast, num), prevVal, false));
    }

    private String formatSnoozedChip(String raw) {
        try {
            Instant until = Instant.parse(raw);
            ZoneId zone = ZoneId.systemDefault();
            var target = until.atZone(zone);
            var now = Instant.now().atZone(zone);
            String fields = target.toLocalDate().equals(now.toLocalDate()) ? "Hm" : "MMMd";
            String pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), fields);
            return string(R.string.shell_until_date, target.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())));
        } catch (Exception ignored) {
            return "";
        }
    }

    private void update(String field, Object newValue) {
        updateWithFeedback(field, newValue, null, null, false);
    }

    private void updateWithFeedback(String field, Object newValue, String toastMessage,
                                    Object undoValue, boolean isSolveAttempt) {
        if (working || ticket == null || !TicketUi.active(app, page, workspace)) return;
        changes++;
        working = true;
        updateComposer();
        String endpoint = ticketPath();
        app.load(() -> app.api.patch(endpoint, data(field, newValue)), updated -> {
            if (updated != null && !value(updated, "id").isEmpty()) {
                ticket = updated;
                renderHeader();
                renderDetails();
            }
            refreshPending = true;
            finishWork();
            if (toastMessage != null && !toastMessage.isEmpty()) {
                Runnable undo = undoValue == null ? null : () -> updateWithFeedback(field, undoValue, null, null, false);
                ShellViews.showToast(app, toastMessage, "success",
                        undo == null ? null : string(R.string.swipe_undo), undo, 16);
            }
        }, error -> {
            finishWork();
            if (isSolveAttempt && TicketActionSheets.isFieldRequiredError(error)) {
                TicketActionSheets.showRequiredFieldsSheet(app, ticket, error.getMessage(),
                        new TicketActionSheets.RequiredSolveHandler() {
                            @Override public void onSubmit(JSONObject fieldsPatch, Runnable onSuccess,
                                                           java.util.function.Consumer<String> onError) {
                                JSONObject combined = data(field, newValue, "fields", fieldsPatch);
                                app.load(() -> app.api.patch(endpoint, combined), updated -> {
                                    onSuccess.run();
                                    if (updated != null && !value(updated, "id").isEmpty()) {
                                        ticket = updated;
                                        renderHeader();
                                        renderDetails();
                                    }
                                    refreshPending = true;
                                    finishWork();
                                    if (toastMessage != null && !toastMessage.isEmpty()) {
                                        Runnable undo = undoValue == null ? null : () -> updateWithFeedback(field, undoValue, null, null, false);
                                        ShellViews.showToast(app, toastMessage, "success",
                                                undo == null ? null : string(R.string.swipe_undo), undo, 16);
                                    }
                                }, err -> onError.accept(err.getMessage() == null ? string(R.string.ui_try_again_2) : err.getMessage()));
                            }

                            @Override public void onOpenTicket() {}
                        });
            } else {
                String msg = error instanceof NativeApi.Error && error.getMessage() != null && !error.getMessage().isEmpty()
                        ? error.getMessage() : string(R.string.ui_try_again_2);
                ShellViews.showToast(app, msg, "error", null, null, 16);
            }
        });
    }

    private void merge(JSONObject response) {
        JSONArray data = TicketUi.array(response, "data");
        for (int i = 0; i < data.length(); i++) {
            JSONObject message = data.optJSONObject(i);
            String id = value(message, "id");
            if (!id.isEmpty()) messages.put(id, message);
        }
    }

    private void renderTimeline() {
        visibleIncoming.clear();
        timeline.removeAllViews();
        List<JSONObject> ordered = new ArrayList<>(messages.values());
        ordered.removeIf(message -> !value(message, "thread_id").isEmpty());
        ordered.sort(Comparator.comparing(TicketDetail::created));
        if (ordered.isEmpty()) app.text(timeline, string(R.string.ui_no_messages_yet), 14);
        LocalDate current = null;
        for (JSONObject message : ordered) {
            Instant timestamp = created(message);
            if (!Instant.EPOCH.equals(timestamp)) {
                LocalDate date = timestamp.atZone(ZoneId.systemDefault()).toLocalDate();
                if (!date.equals(current)) {
                    current = date;
                    daySeparator(date);
                }
            }
            renderMessage(message, timestamp);
        }
        if (autoTranslateIncoming) timeline.post(this::translateVisibleIncoming);
    }

    private void daySeparator(LocalDate day) {
        LinearLayout row = new LinearLayout(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, app.dp(6), 0, app.dp(6));
        timeline.addView(row, new LinearLayout.LayoutParams(-1, -2));
        dateLine(row);
        LocalDate today = LocalDate.now();
        String text = day.equals(today) ? string(R.string.ui_today) : day.equals(today.minusDays(1)) ? string(R.string.ui_yesterday)
                : DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(day);
        TextView date = label(text, 11.5f, app.mutedColor(), true);
        date.setPadding(app.dp(10), 0, app.dp(10), 0);
        if (Build.VERSION.SDK_INT >= 28) date.setAccessibilityHeading(true);
        row.addView(date);
        dateLine(row);
    }

    private void dateLine(LinearLayout row) {
        View line = new View(app);
        line.setBackgroundColor(app.lineColor());
        row.addView(line, new LinearLayout.LayoutParams(0, app.dp(1), 1));
    }

    private static Instant created(JSONObject message) {
        try {
            return Instant.parse(value(message, "created_at"));
        } catch (DateTimeParseException ignored) {
            return Instant.EPOCH;
        }
    }

    private void renderMessage(JSONObject message, Instant timestamp) {
        boolean note = "note".equals(value(message, "kind"));
        boolean incoming = "inbound".equals(value(message, "direction"));
        String delivery = value(message, "delivery_status");
        boolean failed = "failed".equals(delivery) || "bounced".equals(delivery);
        LinearLayout card = new LinearLayout(app);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(app.dp(14), app.dp(12), app.dp(14), app.dp(14));
        if (note) card.setBackground(noteFrame(14));
        else {
            int surface = incoming ? app.surfaceColor() : tint(0xF4F8FF, 0x222630);
            int line = incoming ? app.lineColor() : tint(0xBED5FF, 0x364565);
            card.setBackground(app.shape(surface, failed ? tint(0xFFE3E3, 0x6D3B40) : line, 14));
        }
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = app.dp(6);
        layout.bottomMargin = app.dp(4);
        timeline.addView(card, layout);
        if (removed(message)) {
            card.addView(label(string(R.string.ui_message_removed), 13, app.mutedColor(), false));
            return;
        }
        String id = value(message, "id");
        String body = TicketUi.content(message, "body_text", "body_html");
        MessageTranslation memo = translations.get(id);
        if (memo != null && !memo.original().equals(body)) {
            translations.remove(id);
            originalMessages.remove(id);
            attemptedIncoming.remove(id);
            memo = null;
        }
        boolean showingTranslation = memo != null && !originalMessages.contains(id);
        messageHeader(card, message, timestamp, body, note, incoming);
        if (message.optBoolean("auth_failed")) addLine(card, string(R.string.ui_unverified_sender), 12, app.mutedColor(), 8);
        if (!body.isEmpty()) {
            TextView paragraph = addLine(card, showingTranslation ? memo.translated() : body, 15, app.inkColor(), 10);
            paragraph.setLineSpacing(app.dp(3), 1);
            paragraph.setTextIsSelectable(true);
        }
        if ("pending".equals(delivery)) addLine(card, string(R.string.ui_delivery_pending), 12, app.mutedColor(), 8);
        if (failed) {
            String error = value(message, "delivery_error");
            addLine(card, (AndroidStrings.isEnglish() && !error.isEmpty() ? error : string(R.string.ui_delivery_failed)), 12, tone("red"), 8);
        }
        JSONArray files = TicketUi.array(message, "attachments");
        for (int i = 0; i < files.length(); i++) {
            JSONObject file = files.optJSONObject(i);
            if (file == null) continue;
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = app.dp(8);
            card.addView(TicketMedia.messageFile(app, file), size);
        }
        if (!body.isEmpty() && !id.isEmpty() && app.canWrite()) {
            if (incoming || memo != null) addTranslationAction(card, message, id);
            if (autoTranslateIncoming && customerReply(message) && !value(message, "body_text").trim().isEmpty()) {
                String detected = value(message.optJSONObject("custom"), "language");
                if (!sameLanguage(detected)) visibleIncoming.put(id, card);
            }
        }
    }

    private void addTranslationAction(LinearLayout card, JSONObject message, String id) {
        ShellTheme theme = app.theme();
        LinearLayout row = ShellViews.horizontal(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(app.dp(40));
        row.setPaddingRelative(app.dp(8), 0, app.dp(9), 0);
        row.setBackground(theme.ripple(theme.chrome, theme.line, 10));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
        size.topMargin = app.dp(9);
        card.addView(row, size);
        int violet = tone("violet");
        row.addView(ShellViews.glyph(app, theme, "globe", violet, 15), new LinearLayout.LayoutParams(app.dp(22), app.dp(18)));
        boolean pending = translating.contains(id);
        String action = pending ? string(R.string.ui_preparing_translation) : showTranslationLabel(id);
        row.addView(ShellViews.singleLine(app, theme, action, 13, violet, theme.medium));
        row.setContentDescription(action);
        row.setFocusable(true);
        row.setEnabled(!pending);
        row.setOnClickListener(view -> toggleTranslation(message));
    }

    private TextView addLine(LinearLayout parent, String text, float size, int color, int topMargin) {
        TextView line = label(text, size, color, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = app.dp(topMargin);
        parent.addView(line, params);
        return line;
    }

    private void messageHeader(LinearLayout card, JSONObject message, Instant timestamp, String content, boolean note, boolean incoming) {
        LinearLayout row = new LinearLayout(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        String author = authorName(message);
        JSONObject metadata = message.optJSONObject("author");
        JSONObject user = metadata == null ? null : metadata.optJSONObject("user");
        boolean mine = value(user, "id").equals(app.userId());
        LinearLayout.LayoutParams image = new LinearLayout.LayoutParams(app.dp(30), app.dp(30));
        image.setMarginEnd(app.dp(10));
        row.addView(avatar(author, value(user, "id"), 30), image);

        LinearLayout person = new LinearLayout(app);
        person.setOrientation(LinearLayout.VERTICAL);
        row.addView(person, new LinearLayout.LayoutParams(0, -2, 1));
        TextView name = label(mine ? string(R.string.ui_you) : author, 14, app.inkColor(), true);
        oneLine(name);
        if (note) {
            LinearLayout byline = new LinearLayout(app);
            byline.setGravity(Gravity.CENTER_VERTICAL);
            person.addView(byline, new LinearLayout.LayoutParams(-1, -2));
            name.setMaxWidth(app.dp(105));
            byline.addView(name);
            TextView badge = label(string(R.string.ui_internal_note), 10.5f, tint(0x8A540A, 0xF5B53D), true);
            badge.setGravity(Gravity.CENTER);
            oneLine(badge);
            badge.setPadding(app.dp(5), app.dp(3), app.dp(5), app.dp(3));
            badge.setBackground(app.shape(tint(0xF8E9D8, 0x493B25), tint(0xF8E9D8, 0x493B25), 5));
            LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(-2, -2);
            badgeParams.setMarginStart(app.dp(6));
            byline.addView(badge, badgeParams);
        } else person.addView(name);
        String secondary = messageSecondary(message, note, incoming);
        if (!secondary.isEmpty()) oneLine(addLine(person, secondary, 12, app.mutedColor(), 2));
        if (!Instant.EPOCH.equals(timestamp)) {
            String time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())
                    .withZone(ZoneId.systemDefault()).format(timestamp);
            TextView clock = label(time, 11, app.mutedColor(), false);
            clock.setTypeface(app.monoFont());
            row.addView(clock);
        }
        if (!content.isEmpty()) {
            ImageButton more = app.iconButton(row, "more", string(R.string.ui_message_actions), () -> {});
            more.setLayoutParams(new LinearLayout.LayoutParams(app.dp(28), app.dp(32)));
            more.setBackground(app.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 10));
            more.setOnClickListener(view -> showMessageActions(more, message, content));
        }
    }

    private String messageSecondary(JSONObject message, boolean note, boolean incoming) {
        if (note) return "";
        boolean chat = "chat".equals(value(ticket, "channel"));
        if (incoming) return chat ? string(R.string.ui_live_chat) : value(message, "from_email");
        JSONArray recipients = TicketUi.array(message, "to");
        String first = recipients.optString(0, "");
        if (!first.isEmpty()) return string(R.string.ui_to) + first;
        return chat ? string(R.string.ui_replied_in_the_chat) : "";
    }

    private void showMessageActions(View anchor, JSONObject message, String body) {
        String id = value(message, "id");
        PopupMenu menu = new PopupMenu(app, anchor);
        menu.getMenu().add(string(R.string.ui_copy_text)).setOnMenuItemClickListener(item -> {
            ClipboardManager clipboard = app.getSystemService(ClipboardManager.class);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(string(R.string.ui_message_2), body));
            return true;
        });
        if (app.canWrite() && !id.isEmpty()) {
            menu.getMenu().add(showTranslationLabel(id)).setEnabled(!translating.contains(id)).setOnMenuItemClickListener(item -> {
                toggleTranslation(message);
                return true;
            });
        }
        menu.show();
    }

    private String showTranslationLabel(String id) {
        if (!translations.containsKey(id)) return string(R.string.ui_translate);
        return originalMessages.contains(id) ? string(R.string.ui_show_translation) : string(R.string.ui_show_original);
    }

    private void toggleTranslation(JSONObject message) {
        String id = value(message, "id");
        if (!translations.containsKey(id)) {
            if (!translationAvailable) {
                app.message(string(R.string.ticket_media_translation_unavailable));
                return;
            }
            translate(message, false);
        }
        else if (!originalMessages.remove(id)) originalMessages.add(id);
        renderTimeline();
    }

    private String authorName(JSONObject message) {
        JSONObject author = message.optJSONObject("author");
        if (author != null) {
            for (String key : new String[]{"user", "contact", "bot", "api_key"}) {
                String name = TicketUi.name(author.optJSONObject(key));
                if (!name.isEmpty()) return name;
            }
            if ("system".equals(value(author, "type"))) return string(R.string.ui_system);
        }
        String from = value(message, "from_name");
        if (from.isEmpty()) from = value(message, "from_email");
        return from.isEmpty() ? string(R.string.ui_unknown_sender) : from;
    }

    private static boolean removed(JSONObject message) {
        return !message.isNull("deleted_at") || !message.isNull("purged_at") || !message.isNull("sent_as_reply_id");
    }

    private static boolean customerReply(JSONObject message) {
        return "reply".equals(value(message, "kind")) && "inbound".equals(value(message, "direction"))
                && "contact".equals(value(message.optJSONObject("author"), "type")) && value(message, "thread_id").isEmpty()
                && !message.optBoolean("auth_failed") && !removed(message) && !value(message, "ticket_id").isEmpty();
    }

    private Locale interfaceLocale() {
        Locale locale = app.getResources().getConfiguration().getLocales().get(0);
        return locale == null ? Locale.getDefault() : locale;
    }

    private boolean sameLanguage(String language) {
        return !language.isEmpty() && interfaceLocale().getLanguage().equalsIgnoreCase(
                Locale.forLanguageTag(language.replace('_', '-')).getLanguage());
    }

    private void translateVisibleIncoming() {
        if (!autoTranslateIncoming || autoTranslating || ticket == null || !TicketUi.active(app, page, workspace)
                || timeline.getWindowVisibility() != View.VISIBLE
                || (composeDialog != null && composeDialog.isShowing())) return;
        Rect bounds = new Rect();
        for (Map.Entry<String, View> candidate : visibleIncoming.entrySet()) {
            String id = candidate.getKey();
            if (attemptedIncoming.contains(id) || !candidate.getValue().getGlobalVisibleRect(bounds)) continue;
            JSONObject message = messages.get(id);
            if (message != null) translate(message, true);
            return;
        }
    }

    private void translate(JSONObject message, boolean automatic) {
        String id = value(message, "id");
        if (translating.contains(id) || translations.containsKey(id)) return;
        attemptedIncoming.add(id);
        if (automatic) autoTranslating = true;
        translating.add(id);
        boolean cacheable = incomingCache && customerReply(message);
        String html = cacheable ? value(message, "body_html") : "";
        String text = TicketUi.content(message, "body_text", "body_html");
        JSONObject request = data("html", html.isEmpty() ? null : html, "text", html.isEmpty() ? text : null,
                "target", interfaceLocale().toLanguageTag(),
                "ticket_id", cacheable ? value(message, "ticket_id") : null, "message_id", cacheable ? id : null);
        app.load(() -> app.api.post("/v1/ai/translate", request), response -> {
            String translated = TicketUi.content(response, "text", "html");
            JSONObject current = messages.get(id);
            if (current != null && text.equals(TicketUi.content(current, "body_text", "body_html")) &&
                    !translated.isEmpty() && (!automatic || !sameLanguage(value(response, "source_language")))) {
                translations.put(id, new MessageTranslation(text, translated));
            }
            translating.remove(id);
            if (automatic) autoTranslating = false;
            renderTimeline();
        }, error -> {
            translating.remove(id);
            if (automatic) autoTranslating = false;
            else TicketUi.report(app, error);
            renderTimeline();
        });
    }

    private void showComposer(int messageType) {
        showComposer(messageType, true);
    }

    private void showComposer(int messageType, boolean focusInput) {
        if (composeDialog == null) createComposer();
        changeMessageMode(messageType);
        if (composeDialog.getWindow() != null) {
            composeDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (focusInput ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN));
        }
        if (focusInput) composer.requestFocus();
        else editorPanel.requestFocus();
        composeDialog.show();
        if (composeDialog.getWindow() != null) {
            composeDialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            composeDialog.getWindow().setLayout(-1, -2);
            composeDialog.getWindow().setGravity(Gravity.BOTTOM);
            composeDialog.getWindow().setDimAmount(0.12f);
        }
    }

    private void createComposer() {
        ScrollView scroll = new ScrollView(app);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusableInTouchMode(true);
        content.setPadding(app.dp(14), app.dp(10), app.dp(14), app.dp(12));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        editorPanel = content;
        LinearLayout wrapper = new LinearLayout(app);
        wrapper.setPadding(app.dp(10), 0, app.dp(10), app.dp(6));
        wrapper.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        composeDialog = new AlertDialog.Builder(app).create();
        composeDialog.setView(wrapper, 0, 0, 0, 0);
        composeDialog.setOnDismissListener(ignored -> translateVisibleIncoming());
        LinearLayout modeRow = new LinearLayout(app);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(modeRow, new LinearLayout.LayoutParams(-1, -2));
        kind = TicketUi.spinner(app, modeRow, string(R.string.ui_message_type),
                Arrays.asList(string(R.string.ui_reply), string(R.string.ui_internal_note)));
        kind.setLayoutParams(new LinearLayout.LayoutParams(0, app.dp(42), 1));
        Button close = app.button(modeRow, string(R.string.ui_close), () -> composeDialog.dismiss());
        styleEditorButton(close, false);
        composer = app.input(content, string(R.string.ui_message));
        composer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        composer.setMinLines(2);
        composer.setMaxLines(6);
        composer.setBackgroundColor(Color.TRANSPARENT);
        composer.setPadding(app.dp(2), app.dp(8), app.dp(2), app.dp(8));
        attachments.show(content, page, workspace, this::updateComposer);
        translateReply = app.button(content, string(R.string.ticket_media_translate_reply), this::previewDraft);
        styleEditorButton(translateReply, false);
        LinearLayout toolbar = new LinearLayout(app);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));
        draft = app.button(toolbar, string(R.string.ui_ollie), this::draft);
        draft.setContentDescription(string(R.string.ui_draft_with_ollie));
        styleEditorButton(draft, false);
        savedReplies = app.button(toolbar, string(R.string.ui_saved_replies), this::loadSavedReplies);
        styleEditorButton(savedReplies, false);
        toolbar.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1));
        send = app.button(toolbar, string(R.string.ui_send_reply), this::send);
        styleEditorButton(send, true);
        savedReplyActions = app.button(content, string(R.string.ui_review_saved_reply_actions), this::showSavedReplyActions);
        styleEditorButton(savedReplyActions, false);
        composer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (!usedReplies.isEmpty() && text.toString().trim().isEmpty()) clearSavedReplies();
                updateSendButton();
                styleCompactComposer();
            }
        });
        kind.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                messageMode = position;
                updateComposer();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                updateComposer();
            }
        });
        updateComposer();
    }

    private void styleEditorButton(Button button, boolean primary) {
        int background = primary ? app.inkColor() : Color.TRANSPARENT;
        button.setTextSize(13);
        button.setTextColor(primary ? app.surfaceColor() : app.inkColor());
        button.setPadding(app.dp(8), 0, app.dp(8), 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setBackground(app.ripple(background, background, 22));
    }

    private void loadSavedReplies() {
        if (working || drafting || loadingSavedReplies || attachments.uploading()) return;
        loadingSavedReplies = true;
        updateComposer();
        String endpoint = "/v1/saved-replies?limit=100&ticket_id=" + NativeApi.enc(value(ticket, "id"));
        TicketUi.load(app, () -> {
            List<SavedReply> replies = new ArrayList<>();
            String cursor = "";
            do {
                JSONObject response = app.api.get(endpoint + (cursor.isEmpty() ? "" : "&cursor=" + NativeApi.enc(cursor)));
                JSONArray rows = TicketUi.array(response, "data");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    String id = value(row, "id");
                    if (!id.isEmpty()) replies.add(new SavedReply(id, value(row, "title"), value(row, "shortcut"),
                            value(row, "body_html"), row.optJSONObject("actions")));
                }
                String next = value(response, "next_cursor");
                if (cursor.equals(next)) break;
                cursor = next;
            } while (!cursor.isEmpty());
            return replies;
        }, replies -> {
            finishLoadingSavedReplies();
            if (composeDialog.isShowing()) showSavedReplyPicker(replies);
        }, this::finishLoadingSavedReplies);
    }

    private void showSavedReplyPicker(List<SavedReply> replies) {
        AlertDialog.Builder builder = new AlertDialog.Builder(app).setTitle(string(R.string.ui_saved_replies))
                .setNegativeButton(android.R.string.cancel, null);
        if (replies.isEmpty()) {
            builder.setMessage(string(R.string.ui_there_are_no_saved_replies_for_this_ticket));
            builder.show();
            return;
        }
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        SearchView search = new SearchView(app);
        search.setIconifiedByDefault(false);
        search.setQueryHint(string(R.string.ui_search_title_or_shortcut));
        content.addView(search);
        ListView list = new ListView(app);
        ArrayAdapter<SavedReply> adapter = new ArrayAdapter<>(app, android.R.layout.simple_list_item_1, new ArrayList<>(replies));
        list.setAdapter(adapter);
        content.addView(list, new LinearLayout.LayoutParams(-1, app.dp(260)));
        TextView empty = app.text(content, string(R.string.ui_no_matching_saved_replies), 14);
        list.setEmptyView(empty);
        AlertDialog picker = builder.setView(content).create();
        list.setOnItemClickListener((parent, row, position, id) -> {
            SavedReply selected = adapter.getItem(position);
            if (selected == null) return;
            picker.dismiss();
            insertSavedReply(selected);
        });
        search.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextSubmit(String query) {
                search.clearFocus();
                return true;
            }
            @Override public boolean onQueryTextChange(String query) {
                String words = query.trim().toLowerCase(Locale.ROOT);
                String shortcut = words.startsWith("/") ? words.substring(1) : words;
                adapter.setNotifyOnChange(false);
                adapter.clear();
                for (SavedReply reply : replies) {
                    if (reply.title().toLowerCase(Locale.ROOT).contains(words)
                            || reply.shortcut().toLowerCase(Locale.ROOT).contains(shortcut)) adapter.add(reply);
                }
                adapter.notifyDataSetChanged();
                return true;
            }
        });
        picker.show();
    }

    private void insertSavedReply(SavedReply reply) {
        if (ticket == null || !composeDialog.isShowing()) return;
        if (!usedReplies.containsKey(reply.id()) && usedReplies.size() >= MAX_SAVED_REPLIES) {
            app.message(string(R.string.ui_a_message_can_use_up_to_10_saved));
            return;
        }
        String html = reply.html();
        if (kind.getSelectedItemPosition() == 1 || (!html.contains("{{") && !html.contains("{%"))) {
            appendSavedReply(reply, html);
            return;
        }
        loadingSavedReplies = true;
        updateComposer();
        String endpoint = ticketPath() + "/render";
        TicketUi.load(app, () -> app.api.post(endpoint, data("body_html", html)), rendered -> {
            finishLoadingSavedReplies();
            if (composeDialog.isShowing()) appendSavedReply(reply, value(rendered, "body_html"));
        }, this::finishLoadingSavedReplies);
    }

    private void appendSavedReply(SavedReply reply, String html) {
        String snippet = TicketUi.plain(html);
        if (snippet.isEmpty()) {
            app.message(string(R.string.ui_this_saved_reply_has_no_text_to_insert));
            return;
        }
        String before = composer.getText().toString();
        if (before.trim().isEmpty()) composer.setText(snippet);
        else composer.append((before.endsWith("\n") ? "" : "\n\n") + snippet);
        composer.setSelection(composer.length());
        composer.requestFocus();
        usedReplies.putIfAbsent(reply.id(), reply);
        updateSavedReplyActions();
    }

    private void showSavedReplyActions() {
        List<String> lines = new ArrayList<>();
        for (SavedReply reply : usedReplies.values()) {
            JSONObject actions = reply.actions();
            List<String> names = new ArrayList<>();
            if (TicketUi.array(actions, "add_tags").length() > 0) names.add(string(R.string.ui_add_labels));
            if (TicketUi.array(actions, "remove_tags").length() > 0) names.add(string(R.string.ui_remove_labels));
            if (!value(actions, "team_id").isEmpty()) names.add(string(R.string.ui_change_team));
            if (!value(actions, "assignee_id").isEmpty()) names.add(string(R.string.ui_change_assignee));
            if (!names.isEmpty()) lines.add(reply.title() + " · " + String.join(", ", names));
        }
        String description = lines.isEmpty() ? string(R.string.ui_these_saved_replies_have_no_ticket_actions)
                : string(R.string.ui_sending_will_apply_these_ticket_actions) + "\n\n" + String.join("\n", lines);
        new AlertDialog.Builder(app).setTitle(string(R.string.ui_saved_reply_actions))
                .setMessage(description).setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(string(R.string.ui_remove_actions), (dialog, which) -> clearSavedReplies()).show();
    }

    private void finishLoadingSavedReplies() {
        loadingSavedReplies = false;
        updateComposer();
    }

    private void clearSavedReplies() {
        usedReplies.clear();
        updateSavedReplyActions();
    }

    private void updateSavedReplyActions() {
        savedReplyActions.setVisibility(usedReplies.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void send() {
        if (composer == null || working || drafting || loadingSavedReplies || attachments.blocked()) return;
        String text = composer.getText().toString().trim();
        JSONArray files = attachments.ids();
        if (text.isEmpty() && files.length() == 0) {
            app.message(string(R.string.ui_write_a_message_or_attach_a_file));
            return;
        }
        String type = messageMode == 1 ? "note" : "reply";
        JSONArray replyIds = usedReplies.isEmpty() ? null : new JSONArray(usedReplies.keySet());
        String html = text.isEmpty() ? "" : TicketUi.html(text);
        if (autoTranslateOutgoing && type.equals("reply") && !html.isEmpty()) {
            showReplyPreview(html, files, replyIds, true);
            return;
        }
        submit(type, html, files, replyIds);
    }

    private void previewDraft() {
        if (composer == null || messageMode != 0 || working || drafting || attachments.blocked()) return;
        if (!translationAvailable) {
            app.message(string(R.string.ticket_media_translation_unavailable));
            return;
        }
        String text = composer.getText().toString().trim();
        if (text.isEmpty()) return;
        JSONArray replies = usedReplies.isEmpty() ? null : new JSONArray(usedReplies.keySet());
        showReplyPreview(TicketUi.html(text), attachments.ids(), replies, false);
    }

    private void showReplyPreview(String original, JSONArray files, JSONArray replyIds, boolean automatic) {
        if (replyPreview != null) return;
        ScrollView scroll = new ScrollView(app);
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(app.dp(16), app.dp(12), app.dp(16), app.dp(8));
        scroll.addView(content);
        int firstLanguage = autoTranslateOutgoing ? 0 : 1;
        List<String> languages = new ArrayList<>();
        for (int i = firstLanguage; i < REPLY_LANGUAGES.length; i++) {
            String code = REPLY_LANGUAGES[i];
            languages.add(code.isEmpty() ? string(R.string.ticket_media_customer_language)
                    : Locale.forLanguageTag(code).getDisplayName(interfaceLocale()));
        }
        Spinner target = TicketUi.spinner(app, content, string(R.string.ui_language), languages);
        EditText previewText = app.input(content, string(R.string.ui_show_translation));
        previewText.setMinLines(3);
        previewText.setMaxLines(8);
        previewText.setVisibility(View.GONE);
        TextView status = app.text(content, string(R.string.ticket_media_choose_reply_language), 14);
        String[] translated = {""};
        AlertDialog preview = new AlertDialog.Builder(app).setTitle(string(R.string.ui_review_reply_translation))
                .setView(scroll).setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(string(R.string.ui_send_original), (dialog, which) -> submit("reply", original, files, replyIds))
                .setPositiveButton(string(R.string.ui_send_translation), (dialog, which) -> {
                    String edited = previewText.getText().toString().trim();
                    if (!edited.isEmpty() && !translated[0].isEmpty()) {
                        submit("reply", edited.equals(TicketUi.plain(translated[0])) ? translated[0] : TicketUi.html(edited), files, replyIds);
                    }
                })
                .create();
        Runnable renderPreview = () -> {
            if (!target.isEnabled()) return;
            String targetCode = REPLY_LANGUAGES[firstLanguage + Math.max(0, target.getSelectedItemPosition())];
            String endpoint = targetCode.isEmpty() || automatic
                    ? "/v1/ai/tickets/" + NativeApi.enc(value(ticket, "id")) + "/translate-reply"
                    : "/v1/ai/translate";
            translated[0] = "";
            preview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            target.setEnabled(false);
            previewText.setVisibility(View.GONE);
            status.setVisibility(View.VISIBLE);
            status.setText(string(R.string.ui_preparing_translation));
            JSONObject request = data("html", original, "target", targetCode.isEmpty() ? null : targetCode);
            app.load(() -> app.api.post(endpoint, request), response -> {
                if (!preview.isShowing()) return;
                String html = value(response, "html");
                String text = TicketUi.plain(html);
                String language = response.optString("target_language", targetCode);
                translated[0] = text.isEmpty() ? "" : html;
                target.setEnabled(true);
                if (text.isEmpty()) {
                    status.setText(string(R.string.ui_no_translation_was_returned));
                } else {
                    status.setText(language.isEmpty() ? "" : Locale.forLanguageTag(language).getDisplayName(interfaceLocale()));
                    status.setVisibility(language.isEmpty() ? View.GONE : View.VISIBLE);
                    previewText.setVisibility(View.VISIBLE);
                    previewText.setText(text);
                }
                preview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!translated[0].isEmpty());
            }, error -> {
                if (!preview.isShowing()) return;
                target.setEnabled(true);
                boolean unknown = error instanceof NativeApi.Error apiError && "translation_language_unknown".equals(apiError.code);
                status.setText(unknown ? string(R.string.ticket_media_choose_reply_language)
                        : string(R.string.ui_translation_failed_try_again_or_send_the_original));
            });
        };
        app.button(content, string(R.string.ui_translate), renderPreview);
        preview.setOnDismissListener(ignored -> replyPreview = null);
        replyPreview = preview;
        if (preview.getWindow() != null) {
            preview.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        preview.show();
        preview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        previewText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                preview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!translated[0].isEmpty() && !text.toString().trim().isEmpty());
            }
            @Override public void afterTextChanged(Editable text) {}
        });
        target.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int previous = target.getSelectedItemPosition();
            @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                if (index == previous) return;
                previous = index;
                translated[0] = "";
                previewText.setVisibility(View.GONE);
                status.setVisibility(View.VISIBLE);
                status.setText(string(R.string.ticket_media_choose_reply_language));
                preview.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        if (automatic) renderPreview.run();
    }

    private void submit(String type, String html, JSONArray files, JSONArray replyIds) {
        if (working || attachments.blocked() || ticket == null || !TicketUi.active(app, page, workspace)) return;
        JSONObject request = data("kind", type, "body_html", html, "attachment_ids", files, "saved_reply_ids", replyIds);
        String endpoint = ticketPath() + "/messages";
        String idempotencyKey = sendKey.forBody(request);
        changes++;
        working = true;
        updateComposer();
        TicketUi.load(app, () -> app.api.post(endpoint, request, idempotencyKey), message -> {
            String id = value(message, "id");
            if (id.isEmpty()) {
                finishWork();
                app.message(string(R.string.ui_the_server_did_not_return_the_message));
                return;
            }
            messages.put(id, message);
            sendKey.clear();
            clearSavedReplies();
            composer.setText("");
            attachments.clear();
            composeDialog.dismiss();
            finishWork();
            renderTimeline();
            app.message(type.equals("note") ? string(R.string.ui_note_added) : string(R.string.ui_reply_submitted));
        }, this::finishWork);
    }

    private void draft() {
        if (working || drafting || attachments.uploading()) return;
        String before = composer.getText().toString();
        if (before.isEmpty()) requestDraft();
        else new AlertDialog.Builder(app).setTitle(string(R.string.ui_replace_your_draft))
                .setMessage(string(R.string.ui_ollie_will_prepare_a_new_reply_for_this))
                .setPositiveButton(string(R.string.ui_draft_reply), (dialog, which) -> requestDraft())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void requestDraft() {
        drafting = true;
        updateComposer();
        String endpoint = ticketPath() + "/ai/draft";
        String before = composer.getText().toString();
        TicketUi.load(app, () -> app.api.post(endpoint, data()), response -> {
            drafting = false;
            String text = TicketUi.content(response, "body_text", "body_html");
            if (!text.isEmpty() && before.equals(composer.getText().toString())) {
                clearSavedReplies();
                composer.setText(text);
                kind.setSelection(0);
            }
            updateComposer();
        }, () -> {
            drafting = false;
            updateComposer();
        });
    }

    private void finishWork() {
        working = false;
        updateComposer();
        if (refreshPending && !refreshing) refreshLive();
    }

    private void updateComposer() {
        boolean ready = !working && !drafting && !loadingSavedReplies;
        attachments.enabled(ready);
        boolean note = messageMode == 1;
        if (editorPanel != null) editorPanel.setBackground(note ? noteFrame(22) : app.shape(app.surfaceColor(), app.lineColor(), 22));
        updateSendButton();
        if (draft != null) {
            draft.setVisibility(note ? View.GONE : View.VISIBLE);
            draft.setEnabled(ready && !attachments.uploading());
        }
        if (savedReplies != null) savedReplies.setEnabled(ready && !attachments.uploading());
        if (savedReplyActions != null) {
            savedReplyActions.setEnabled(ready);
            updateSavedReplyActions();
        }
        if (composer != null) {
            composer.setEnabled(ready);
            if (ticket != null) composer.setHint(composerHint());
        }
        if (kind != null) kind.setEnabled(ready);
        styleCompactComposer();
    }

    private void updateSendButton() {
        if (send == null || composer == null) return;
        boolean hasText = !composer.getText().toString().trim().isEmpty();
        boolean hasMessage = hasText || attachments.ids().length() != 0;
        boolean ready = !working && !drafting && !loadingSavedReplies && !attachments.blocked();
        boolean enabled = hasMessage && ready;
        send.setEnabled(enabled);
        send.setAlpha(enabled ? 1f : 0.45f);
        send.setText(messageMode == 1 ? string(R.string.ui_add_internal_note) : string(R.string.ui_send_reply));
        if (translateReply != null) {
            translateReply.setVisibility(messageMode == 0 && hasText ? View.VISIBLE : View.GONE);
            translateReply.setEnabled(ready);
        }
    }

    private final class ChipFlow extends ViewGroup {
        ChipFlow() { super(app); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            for (int index = 0; index < getChildCount(); index++) {
                getChildAt(index).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
            setMeasuredDimension(width, resolveSize(rows(width, false), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            rows(right - left, true);
        }

        private int rows(int width, boolean place) {
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int gap = app.dp(6);
            for (int index = 0; index < getChildCount(); index++) {
                View child = getChildAt(index);
                int childWidth = child.getMeasuredWidth();
                int childHeight = child.getMeasuredHeight();
                if (x != 0 && x + childWidth > width) {
                    x = 0;
                    y += rowHeight + gap;
                    rowHeight = 0;
                }
                if (place) child.layout(x, y, x + childWidth, y + childHeight);
                x += childWidth + gap;
                rowHeight = Math.max(rowHeight, childHeight);
            }
            return y + rowHeight;
        }
    }

    private record SavedReply(String id, String title, String shortcut, String html, JSONObject actions) {
        @Override public String toString() {
            return shortcut.isEmpty() ? title : title + " · /" + shortcut;
        }
    }
}
