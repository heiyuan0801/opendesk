package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.ShellTheme.Tone.*;

import android.text.InputType;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;
import static com.heykefu.app.WorkspaceScreens.*;

final class WorkspaceCommunications {
    private final WorkspaceScreens ui;
    private final MainActivity app;
    private final WorkspaceDesign design;

    WorkspaceCommunications(WorkspaceScreens ui) {
        this.ui = ui;
        app = ui.app;
        design = ui.design;
    }

    void mail(String box, String query, String accountId) {
        mail(box, query, accountId, "", "");
    }

    void mail(String box, String query, String accountId, String folder, String folderName) {
        Runnable refresh = () -> mail(box, query, accountId, folder, folderName);
        LinearLayout page = app.page(first(folderName, string(R.string.ui_collab_mail)), true, refresh);
        design.headerAction("account", string(R.string.ui_mail_accounts_2), false, () -> app.navigate(this::mailAccounts));
        design.search(page, string(R.string.ui_search_mail), query,
                next -> app.replaceScreen(() -> mail(box, next, accountId, folder, folderName)));
        if (folder.isEmpty()) {
            LinearLayout tabs = design.choices(page);
            for (String option : new String[]{"inbox", "unread", "starred", "drafts", "sent", "archive"}) {
                design.choice(tabs, human(option), box.equals(option), () -> {
                    if (!box.equals(option)) app.replaceScreen(() -> mail(option, query, accountId));
                });
            }
        }
        String path = "/v1/collab/threads?limit=25";
        path = param(param(param(param(path, "box", box), "q", query), "account_id", accountId), "folder_id", folder);
        LinearLayout results = design.group(page, "");
        ui.rows(results, path, string(R.string.ui_no_conversations_found), thread -> {
            String id = value(thread, "id");
            if (id.isEmpty()) return;
            String title = first(value(thread, "subject"), string(R.string.ui_no_subject_3));
            JSONObject from = array(thread, "participants").optJSONObject(0);
            String sender = first(value(from, "name"), value(from, "email"));
            String snippet = first(value(thread, "snippet"), date(value(thread, "last_message_at")));
            boolean unread = thread.optBoolean("unread");
            boolean starred = thread.optBoolean("starred");
            String badge = unread ? human("unread") : (starred ? human("starred") : "");
            View mark = sender.isEmpty() ? ShellViews.iconTile(app, app.theme(), "mail", unread ? BLUE : GRAY, 34)
                    : ShellViews.avatar(app, app.theme(), sender, value(from, "email"), 34);
            design.row(results, mark, title, join(sender, snippet), badge, unread ? BLUE : AMBER,
                    () -> app.navigate(() -> thread(id)));
        });
    }

    private void mailAccounts() {
        LinearLayout page = app.page(string(R.string.ui_mail_accounts_2), true, this::mailAccounts);
        LinearLayout all = design.group(page, "");
        design.item(all, "inbox", INDIGO, string(R.string.ui_all_accounts), "", "", GRAY,
                () -> app.navigate(() -> mail("inbox", "", "")));
        LinearLayout accounts = design.group(page, "");
        ui.rows(accounts, "/v1/collab/accounts", string(R.string.ui_no_connected_mail_accounts), account -> {
            String id = value(account, "id");
            if (id.isEmpty()) return;
            String email = value(account, "email");
            String name = first(value(account, "name"), email, string(R.string.ui_mail_account));
            String status = value(account, "status");
            design.item(accounts, "mail", BLUE, name, name.equals(email) ? "" : email, human(status),
                    "active".equals(status) ? GREEN : GRAY, () -> app.navigate(() -> mailAccount(id, name, account)));
        });
    }

    private void mailAccount(String id, String name, JSONObject account) {
        LinearLayout page = app.page(name, true, () -> mailAccount(id, name, account));
        design.hero(page, ShellViews.iconTile(app, app.theme(), "mail", INDIGO, 52), name, value(account, "email"));
        if (app.canWrite() && !account.optBoolean("reconnect")) {
            String from = first(value(account, "default_from"), value(account, "email"));
            design.headerAction("plus", string(R.string.ui_compose_mail), true,
                    () -> app.navigate(() -> compose(id, from, "", "", new JSONObject())));
        }
        LinearLayout list = design.group(page, "");
        design.item(list, "inbox", INDIGO, string(R.string.ui_inbox), "", "", GRAY,
                () -> app.navigate(() -> mail("inbox", "", id)));
        ui.rows(list, "/v1/collab/accounts/" + enc(id) + "/folders", string(R.string.ui_no_folders_found), folder -> {
            String folderId = value(folder, "id");
            String label = first(value(folder, "name"), string(R.string.ui_folder));
            if (!folderId.isEmpty()) design.item(list, "stack", GRAY, label, "",
                    folder.optInt("unread") > 0 ? value(folder, "unread") : "", BLUE,
                    () -> app.navigate(() -> mail("", "", id, folderId, label)));
        });
    }

    void thread(String id) {
        String route = "/v1/collab/threads/" + enc(id);
        LinearLayout page = app.page(string(R.string.ui_conversation), true, () -> thread(id), false);
        ui.read(page, route, () -> thread(id), detail -> {
            JSONObject thread = object(detail, "thread");
            design.hero(page, ShellViews.iconTile(app, app.theme(), "mail", INDIGO, 52),
                    first(value(thread, "subject"), string(R.string.ui_no_subject_3)), value(object(detail, "account"), "email"));
            String ticketId = value(object(detail, "ticket"), "id");
            if (!ticketId.isEmpty()) design.item(design.group(page, ""), "inbox", BLUE, string(R.string.ui_open_linked_ticket),
                    "", "", GRAY, () -> app.openTicket(ticketId));
            if (detail.optBoolean("can_act")) {
                design.headerAction("more", string(R.string.ui_more), false, () -> threadActions(page, id, thread));
            }
            JSONArray messages = array(detail, "messages");
            if (messages.length() == 0) design.empty(page, "mail", string(R.string.ui_no_messages_yet), null, null);
            JSONObject account = object(detail, "account");
            String accountId = first(value(account, "id"), value(thread, "account_id"));
            boolean canCompose = detail.optBoolean("can_act") && app.canWrite() && !accountId.isEmpty();
            MailAction latest = null;
            for (int i = 0; i < messages.length(); i++) {
                JSONObject message = messages.optJSONObject(i);
                if (message == null) continue;
                JSONObject from = object(message, "from");
                String sender = first(value(from, "name"), value(from, "email"), string(R.string.ui_unknown_sender));
                LinearLayout messageCard = design.group(page, "");
                String messageText = first(value(message, "body_text"), plain(value(message, "body_html")), value(message, "snippet"));
                String senderEmail = value(from, "email");
                design.comment(messageCard, sender, join(sender.equals(senderEmail) ? "" : senderEmail,
                        date(value(message, "sent_at"))), messageText);
                JSONArray attachments = array(message, "attachments");
                for (int j = 0; j < attachments.length(); j++) {
                    JSONObject attachment = attachments.optJSONObject(j);
                    String filename = first(value(attachment, "name"), value(attachment, "filename"));
                    if (!filename.isEmpty()) design.item(messageCard, "paperclip", GRAY, filename,
                            string(R.string.ui_attachment), "", GRAY, null);
                }
                if (canCompose) {
                    MailAction action = messageAction(accountId, account, message);
                    if (action != null) {
                        design.item(messageCard, action.icon(), "edit".equals(action.icon()) ? AMBER : BLUE,
                                action.label(), "", "", GRAY, action.run());
                        latest = action;
                    }
                }
            }
            JSONArray comments = array(detail, "comments");
            if (comments.length() > 0) {
                LinearLayout conversation = design.group(page, string(R.string.ui_internal_comments));
                for (int i = 0; i < comments.length(); i++) {
                    JSONObject comment = comments.optJSONObject(i);
                    String author = first(value(object(comment, "author"), "name"), string(R.string.ui_member));
                    design.comment(conversation, author, date(value(comment, "created_at")), plain(value(comment, "body_html")));
                }
            }
            if (app.canWrite()) {
                threadFooter(latest, () -> comment(page, id, route));
            }
        });
    }

    private record MailAction(String label, String icon, Runnable run) {}

    private MailAction messageAction(String accountId, JSONObject account, JSONObject message) {
        if (message.optBoolean("draft")) {
            String draftId = value(message, "draft_id");
            if (draftId.isEmpty()) return null;
            return new MailAction(string(R.string.ui_edit_draft), "edit", () -> app.navigate(() ->
                    compose(accountId, value(object(message, "from"), "email"), "", draftId, message)));
        }
        if (value(message, "id").isEmpty()) return null;
        return new MailAction(string(R.string.ui_reply), "reply", () -> app.navigate(() -> reply(accountId, account, message)));
    }

    private void threadFooter(MailAction action, Runnable comment) {
        String label = string(R.string.ui_internal_comment);
        if (action == null) {
            design.footer(label, "note", comment);
            return;
        }
        ShellTheme t = app.theme();
        LinearLayout bar = ShellViews.horizontal(app);
        bar.setPaddingRelative(t.dp(16), t.dp(8), t.dp(16), t.dp(8));
        LinearLayout.LayoutParams secondary = new LinearLayout.LayoutParams(0, -2, 1);
        secondary.setMarginEnd(t.dp(8));
        bar.addView(ShellViews.outlineButton(app, t, label, "note", t.fg, comment), secondary);
        bar.addView(ShellViews.inkButton(app, t, action.label(), action.icon(), action.run()),
                new LinearLayout.LayoutParams(0, -2, 1));
        app.pageFooter().addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    private void reply(String accountId, JSONObject account, JSONObject message) {
        boolean outgoing = message.optBoolean("outgoing");
        JSONArray suggested = array(message, outgoing ? "to" : "reply_to");
        if (!outgoing && suggested.length() == 0) suggested.put(object(message, "from"));
        String subject = value(message, "subject");
        if (!subject.regionMatches(true, 0, "Re:", 0, 3)) subject = "Re: " + subject;
        String from = first(value(message, "own_address"), value(account, "default_from"), value(account, "email"));
        compose(accountId, from, value(message, "id"), "", data("to", suggested, "subject", subject));
    }

    private void compose(String accountId, String from, String messageId, String draftId, JSONObject draft) {
        LinearLayout page = app.page(string(R.string.ui_compose_mail), true, null, false);
        if (!from.isEmpty()) ui.line(design.group(page, ""), string(R.string.ui_from), from);
        LinearLayout form = design.form(page);
        EditText to = ui.field(form, string(R.string.ui_to_addresses_separated_by_commas),
                addressText(draft, "to"));
        EditText cc = ui.field(form, string(R.string.ui_cc_addresses), addressText(draft, "cc"));
        EditText bcc = ui.field(form, string(R.string.ui_bcc_addresses), addressText(draft, "bcc"));
        EditText subject = ui.field(form, string(R.string.ui_subject), value(draft, "subject"));
        String original = value(draft, "body_html");
        String originalText = plain(original);
        boolean plainDraft = original.isEmpty() || original.equals(html(originalText));
        if (!plainDraft) design.body(design.form(page), originalText);
        EditText body = multiline(design.form(page), string(plainDraft ? R.string.ui_message_3 : R.string.ui_append_a_paragraph));
        if (plainDraft) body.setText(originalText);
        design.footer(string(R.string.ui_save_draft_and_review), "check", () -> {
            JSONArray toAddresses = inputAddresses(to);
            JSONArray ccAddresses = inputAddresses(cc);
            JSONArray bccAddresses = inputAddresses(bcc);
            if (toAddresses == null || ccAddresses == null || bccAddresses == null) {
                app.message(string(R.string.ui_enter_valid_email_addresses_separated_by_commas));
                return;
            }
            String contents = text(body);
            String bodyHtml = plainDraft ? html(contents) : original + (contents.isEmpty() ? "" : html(contents));
            String title = text(subject);
            ui.mutate(page, () -> {
                JSONObject request = data("to", toAddresses, "cc", ccAddresses, "bcc", bccAddresses,
                        "subject", title, "body_html", bodyHtml);
                if (!from.isEmpty()) request.put("from_email", from);
                if (!draftId.isEmpty()) return app.api.put("/v1/collab/drafts/" + enc(draftId), request);
                request.put("account_id", accountId);
                request.put("mode", messageId.isEmpty() ? "new" : "reply");
                if (!messageId.isEmpty()) request.put("message_id", messageId);
                return app.api.post("/v1/collab/drafts", request);
            }, saved -> app.replaceScreen(() -> reviewDraft(accountId, saved)));
        });
    }

    private void reviewDraft(String accountId, JSONObject draft) {
        LinearLayout page = app.page(string(R.string.ui_review_mail_draft), true, null, false);
        String from = value(object(draft, "from"), "email");
        design.hero(page, ShellViews.iconTile(app, app.theme(), "note", AMBER, 52),
                first(value(draft, "subject"), string(R.string.ui_no_subject_3)), human("draft"));
        LinearLayout details = design.group(page, "");
        ui.line(details, string(R.string.ui_from), from);
        ui.line(details, string(R.string.ui_to_2), addressText(draft, "to"));
        ui.line(details, string(R.string.ui_cc), addressText(draft, "cc"));
        ui.line(details, string(R.string.ui_bcc), addressText(draft, "bcc"));
        String contents = plain(value(draft, "body_html"));
        if (!contents.isEmpty()) design.body(design.form(page), contents);
        JSONArray files = array(draft, "attachments");
        if (files.length() > 0) {
            LinearLayout attachments = design.group(page, string(R.string.ui_attachment));
            for (int i = 0; i < files.length(); i++) {
                String filename = first(value(files.optJSONObject(i), "name"), value(files.optJSONObject(i), "filename"));
                if (!filename.isEmpty()) design.item(attachments, "paperclip", GRAY, filename, "", "", GRAY, null);
            }
        }
        String id = value(draft, "draft_id");
        if (id.isEmpty()) return;
        design.headerAction("edit", string(R.string.ui_continue_editing), false,
                () -> app.replaceScreen(() -> compose(accountId, from, "", id, draft)));
        if (!addressText(draft, "to").isEmpty() || !addressText(draft, "cc").isEmpty() || !addressText(draft, "bcc").isEmpty()) {
            design.footer(string(R.string.ui_send_this_email), "send", () -> ui.mutate(page,
                    () -> app.api.post("/v1/collab/drafts/" + enc(id) + "/send", data(
                            "from_email", from, "to", emails(draft, "to"),
                            "cc", emails(draft, "cc"), "bcc", emails(draft, "bcc"),
                            "subject", value(draft, "subject"), "body_html", value(draft, "body_html"))),
                    sent -> {
                        app.message(string(R.string.ui_email_sent));
                        String threadId = value(sent, "thread_id");
                        app.replaceScreen(threadId.isEmpty() ? () -> mail("sent", "", accountId) : () -> thread(threadId));
                    }));
        }
    }

    private static JSONArray emails(JSONObject message, String key) {
        JSONArray addresses = array(message, key);
        JSONArray result = new JSONArray();
        for (int i = 0; i < addresses.length(); i++) {
            String email = value(addresses.optJSONObject(i), "email");
            if (!email.isEmpty()) result.put(email);
        }
        return result;
    }

    private static String addressText(JSONObject message, String key) {
        JSONArray emails = emails(message, key);
        List<String> addresses = new ArrayList<>();
        for (int i = 0; i < emails.length(); i++) addresses.add(emails.optString(i));
        return String.join(", ", addresses);
    }

    private static JSONArray inputAddresses(EditText input) {
        JSONArray addresses = new JSONArray();
        for (String candidate : text(input).split("[,;，；\\n]")) {
            String email = candidate.trim();
            if (email.isEmpty()) continue;
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches() || addresses.length() == 100) return null;
            addresses.put(email);
        }
        return addresses;
    }

    private void threadActions(LinearLayout page, String id, JSONObject thread) {
        boolean unread = thread.optBoolean("unread");
        boolean starred = thread.optBoolean("starred");
        ShellViews.showSheet(app, string(R.string.ui_conversation), null, null, true, (body, dialog) -> {
            LinearLayout group = design.group(body, "");
            design.item(group, "mail", BLUE, string(unread ? R.string.ui_mark_read : R.string.ui_mark_unread),
                    "", "", GRAY, () -> { dialog.dismiss(); mailAction(page, id, unread ? "read" : "unread"); });
            design.item(group, "tag", AMBER, string(starred ? R.string.ui_remove_star : R.string.ui_star),
                    "", "", GRAY, () -> { dialog.dismiss(); mailAction(page, id, starred ? "unstar" : "star"); });
            design.item(group, "inbox", GRAY, string(R.string.ui_archive), "", "", GRAY,
                    () -> { dialog.dismiss(); mailAction(page, id, "archive"); });
        });
    }

    private void mailAction(LinearLayout page, String id, String action) {
        ui.change(page,
                () -> app.api.post("/v1/collab/threads/actions", data("thread_ids", new JSONArray().put(id), "action", action)),
                () -> thread(id));
    }

    private void comment(LinearLayout page, String id, String route) {
        ShellViews.showSheet(app, string(R.string.ui_internal_comment), null, null, true, (body, dialog) -> {
            EditText field = multiline(body, string(R.string.ui_internal_comment));
            design.action(body, string(R.string.ui_post_internal_comment), "send", true, () -> {
                String contents = text(field);
                if (contents.isEmpty()) return;
                ui.change(page, () -> app.api.post(route + "/comments", data("body_html", html(contents))), () -> {
                    dialog.dismiss();
                    thread(id);
                });
            });
        });
    }

    void notifications(boolean unreadOnly) {
        LinearLayout page = app.page("", false, () -> notifications(unreadOnly), true);
        LinearLayout header = app.pageHeader();
        header.setPadding(app.dp(20), app.dp(8), app.dp(16), app.dp(9));
        LinearLayout heading = new LinearLayout(app);
        heading.setOrientation(LinearLayout.VERTICAL);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView titleView = app.text(heading, string(R.string.ui_notifications), 20);
        titleView.setTypeface(app.semiboldFont());
        titleView.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        TextView subtitleView = app.text(heading, " ", 13);
        subtitleView.setTextColor(app.mutedColor());
        subtitleView.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        View markAll = app.iconButton(header, "check", string(R.string.ui_mark_all_as_read), () -> ui.change(page,
                () -> app.api.post("/v1/notifications/read", data("all", true)), () -> notifications(unreadOnly)));
        markAll.setVisibility(View.GONE);
        LinearLayout.LayoutParams markLayout = (LinearLayout.LayoutParams) markAll.getLayoutParams();
        markLayout.setMarginEnd(app.dp(8));
        app.iconButton(header, "filter", string(R.string.ui_notification_settings),
            () -> app.openBrowser("/settings/notifications?ws=" + enc(app.workspaceId())));

        LinearLayout segments = new LinearLayout(app);
        segments.setPadding(app.dp(3), app.dp(3), app.dp(3), app.dp(3));
        segments.setBackground(app.shape(app.lineColor(), 0, 10));
        LinearLayout.LayoutParams tabLayout = new LinearLayout.LayoutParams(-1, app.dp(34));
        tabLayout.setMargins(app.dp(16), 0, app.dp(16), app.dp(12));
        page.addView(segments, tabLayout);
        notifySegment(segments, string(R.string.ui_all), !unreadOnly, () -> notifications(false));
        TextView unread = notifySegment(segments, string(R.string.ui_unread_2), unreadOnly, () -> notifications(true));
        app.load(() -> app.api.get("/v1/notifications?unread=true&limit=100"), counts -> {
            int count = array(counts, "data").length();
            app.updateNotificationBadge(count);
            subtitleView.setText(count == 0 ? string(R.string.ui_all_caught_up) : string(R.string.ui_unread_3, count));
            unread.setText(count == 0 ? string(R.string.ui_unread_2) : string(R.string.ui_unread, count));
            markAll.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        }, error -> { });

        LinearLayout results = ui.section(page);
        results.setBackground(app.shape(app.surfaceColor(), 0, 16));
        results.setPadding(0, app.dp(13), 0, app.dp(14));
        results.setMinimumHeight(app.dp(560));
        String route = "/v1/notifications?limit=30" + (unreadOnly ? "&unread=true" : "");
        String[] shownDate = {""};
        ui.rows(results, route, notice -> {
            String id = value(notice, "id");
            JSONObject ticket = object(notice, "ticket");
            JSONObject details = object(notice, "data");
            String type = value(notice, "type");
            boolean unreadNotice = notice.isNull("read_at");
            Runnable open = noticeDestination(type, ticket, details);
            String stamp = value(notice, "created_at");
            String day = date(stamp);
            if (!day.equals(shownDate[0])) {
                shownDate[0] = day;
                TextView dayTitle = app.text(results, day.equals(LocalDate.now().toString()) ? string(R.string.ui_today) : day, 13);
                dayTitle.setTextColor(app.mutedColor());
                dayTitle.setPadding(app.dp(22), app.dp(6), 0, 0);
            }
            Runnable readOnly = unreadNotice && !id.isEmpty()
                ? () -> markRead(page, id, () -> notifications(unreadOnly)) : null;
            Runnable action = readOnly != null && open != null ? () -> markRead(page, id, open)
                : open != null ? open : readOnly;
            notificationRow(results, type, ticket, details, stamp, unreadNotice, action, open == null ? null : readOnly);
        }, () -> {
            LinearLayout empty = ui.section(results);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(app.dp(20), app.dp(50), app.dp(20), app.dp(45));
            app.iconButton(empty, unreadOnly ? "check" : "bell", string(R.string.ui_notifications),
                () -> notifications(false)).setClickable(false);
            TextView emptyTitle = app.text(empty, unreadOnly ? string(R.string.ui_you_re_all_caught_up)
                : string(R.string.ui_no_notifications_yet), 17);
            emptyTitle.setGravity(Gravity.CENTER);
            emptyTitle.setTypeface(app.semiboldFont());
            TextView detail = app.text(empty, string(R.string.ui_assignments_mentions_and_replies_appear_here), 14);
            detail.setGravity(Gravity.CENTER);
            detail.setTextColor(app.mutedColor());
        });
    }

    private void notificationRow(LinearLayout parent, String type, JSONObject ticket, JSONObject detail,
                                 String stamp, boolean unread, Runnable action, Runnable readOnly) {
        LinearLayout row = new LinearLayout(app);
        row.setGravity(Gravity.TOP);
        row.setPadding(app.dp(8), app.dp(12), app.dp(15), app.dp(12));
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        int blue = 0xFF2B6CFF;
        View dot = new View(app);
        dot.setBackground(app.shape(unread ? blue : 0, 0, 10));
        LinearLayout.LayoutParams dotLayout = new LinearLayout.LayoutParams(app.dp(7), app.dp(7));
        dotLayout.setMargins(0, app.dp(15), app.dp(7), 0);
        row.addView(dot, dotLayout);

        String person = first(value(object(detail, "actor"), "name"), value(object(detail, "contact"), "name"), value(detail, "by"));
        TextView avatar = new TextView(app);
        StringBuilder initials = new StringBuilder(2);
        for (String name : person.split("\\s+", 3)) {
            if (!name.isEmpty() && initials.length() < 2) initials.appendCodePoint(name.codePointAt(0));
        }
        avatar.setText(initials.length() == 0 ? "•" : initials.toString().toUpperCase(Locale.ROOT));
        avatar.setTextSize(13);
        avatar.setGravity(Gravity.CENTER);
        avatar.setTypeface(app.semiboldFont());
        avatar.setTextColor(blue);
        avatar.setBackground(app.shape(0x222B6CFF, 0x332B6CFF, 20));
        LinearLayout.LayoutParams avatarLayout = new LinearLayout.LayoutParams(app.dp(35), app.dp(35));
        avatarLayout.setMarginEnd(app.dp(12));
        row.addView(avatar, avatarLayout);

        LinearLayout body = new LinearLayout(app);
        body.setOrientation(LinearLayout.VERTICAL);
        row.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        String title = switch (type) {
            case "assigned" -> person.isEmpty() ? string(R.string.ui_a_ticket_was_assigned_to_you) : string(R.string.ui_assigned_you_a_ticket, person);
            case "customer_replied" -> person.isEmpty() ? string(R.string.ui_the_customer_replied) : string(R.string.ui_replied, person);
            case "new_ticket" -> person.isEmpty() ? string(R.string.ui_a_new_ticket_came_in) : string(R.string.ui_new_ticket_from, person);
            case "mentioned" -> person.isEmpty() ? string(R.string.ui_you_were_mentioned) : string(R.string.ui_mentioned_you, person);
            default -> first(value(detail, "title"), human(type.replace('.', ' ')), string(R.string.ui_notification));
        };
        TextView headline = notificationLine(body, title, 15, app.inkColor(), 2);
        headline.setTypeface(unread ? app.semiboldFont() : app.regularFont());
        String subject = value(ticket, "subject");
        if (!subject.isEmpty()) {
            String number = value(ticket, "number");
            notificationLine(body, number.isEmpty() ? subject : "#" + number + " " + subject, 13, app.mutedColor(), 1);
        }
        String preview = value(detail, "preview");
        if (!preview.trim().isEmpty()) notificationLine(body, preview, 13, app.mutedColor(), 2);
        TextView time = app.text(row, shortNotificationTime(stamp), 12);
        time.setTextColor(unread ? blue : app.mutedColor());
        time.setPadding(app.dp(8), 0, 0, 0);
        if (action != null) {
            row.setBackground(app.ripple(0, 0, 0));
            row.setFocusable(true);
            row.setOnClickListener(view -> action.run());
        }
        if (readOnly != null) {
            row.setOnLongClickListener(view -> {
                PopupMenu menu = new PopupMenu(app, view, Gravity.END);
                menu.getMenu().add(R.string.ui_open_notification).setOnMenuItemClickListener(item -> {
                    action.run();
                    return true;
                });
                menu.getMenu().add(R.string.ui_mark_read).setOnMenuItemClickListener(item -> {
                    readOnly.run();
                    return true;
                });
                menu.show();
                return true;
            });
        }
    }

    private TextView notificationLine(LinearLayout body, String label, int sp, int color, int lines) {
        TextView line = app.text(body, label, sp);
        line.setTextColor(color);
        line.setMaxLines(lines);
        line.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) line.getLayoutParams();
        params.bottomMargin = app.dp(3);
        return line;
    }

    private static String shortNotificationTime(String stamp) {
        try {
            long minutes = Math.max(0, Duration.between(Instant.parse(stamp), Instant.now()).toMinutes());
            if (minutes < 60) return minutes == 0 ? string(R.string.ui_now) : string(R.string.age_minutes, minutes);
            if (minutes < 1440) return string(R.string.age_hours, minutes / 60);
            return string(R.string.age_days, minutes / 1440);
        } catch (java.time.format.DateTimeParseException invalid) {
            return "";
        }
    }

    private TextView notifySegment(LinearLayout parent, String label, boolean selected, Runnable click) {
        TextView segment = new TextView(app);
        segment.setText(label);
        segment.setTextSize(13);
        segment.setTypeface(selected ? app.semiboldFont() : app.mediumFont());
        segment.setTextColor(selected ? app.inkColor() : app.mutedColor());
        segment.setGravity(Gravity.CENTER);
        segment.setBackground(app.ripple(selected ? app.surfaceColor() : 0, 0, 8));
        segment.setSelected(selected);
        segment.setOnClickListener(view -> click.run());
        parent.addView(segment, new LinearLayout.LayoutParams(0, -1, 1));
        return segment;
    }

    private Runnable noticeDestination(String type, JSONObject ticket, JSONObject details) {
        String ticketId = value(ticket, "id");
        if (!ticketId.isEmpty()) return () -> app.openTicket(ticketId);
        String wikiId = value(details, "page_id");
        if (type.startsWith("wiki_") && !wikiId.isEmpty()) return () -> app.navigate(() -> ui.openWikiPage(wikiId));
        String threadId = value(details, "thread_id");
        if (type.startsWith("collab_") && !threadId.isEmpty()) return () -> app.navigate(() -> ui.openMailThread(threadId));
        return null;
    }

    private void markRead(LinearLayout page, String id, Runnable done) {
        ui.change(page, () -> app.api.post("/v1/notifications/read", data("ids", new JSONArray().put(id))), done);
    }

    void assistant() {
        new AssistantScreen(ui).show();
    }

    private EditText multiline(LinearLayout page, String label) {
        EditText text = ui.field(page, label, "");
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        text.setMinLines(3);
        return text;
    }
}
