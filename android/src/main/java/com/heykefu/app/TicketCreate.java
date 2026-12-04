package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.TicketUi.value;

import android.text.InputType;
import android.util.Patterns;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class TicketCreate {
    private final MainActivity app;
    private final WorkspaceDesign design;
    private final TicketAttachments attachments;
    private final TicketUi.RequestKey createKey = new TicketUi.RequestKey();
    private final List<JSONObject> mailboxes = new ArrayList<>();
    private String workspace;
    private LinearLayout page;
    private LinearLayout delivery;
    private WorkspaceDesign.Selection mode;
    private WorkspaceDesign.Selection mailbox;
    private WorkspaceDesign.Selection priority;
    private boolean email;
    private int mailboxIndex;
    private int priorityIndex;
    private EditText subject;
    private EditText address;
    private EditText contact;
    private EditText body;
    private Button submit;
    private boolean saving;

    TicketCreate(MainActivity app) {
        this.app = app;
        design = new WorkspaceDesign(app);
        attachments = new TicketAttachments(app);
    }

    void show() {
        if (!app.canWrite()) {
            app.message(string(R.string.ui_your_role_cannot_create_tickets));
            return;
        }
        workspace = app.workspaceId();
        if (workspace == null || workspace.isEmpty()) return;
        page = app.page(string(R.string.ui_new_ticket), true, null, false);
        email = false;
        saving = false;
        mailboxIndex = 0;
        priorityIndex = 0;
        mailboxes.clear();
        submit = null;
        LinearLayout summary = design.form(page);
        subject = design.field(summary, string(R.string.ui_subject), "");
        subject.setSingleLine(true);
        String priorityLabel = string(R.string.ui_priority);
        List<String> priorities = new ArrayList<>();
        for (String value : TicketUi.PRIORITIES) priorities.add(TicketUi.priority(value));
        priority = design.selection(summary, priorityLabel, priorities.get(0),
                () -> design.pick(priorityLabel, priorities, priorityIndex, index -> {
                    priorityIndex = index;
                    priority.value().setText(priorities.get(index));
                }));

        delivery = design.form(page);
        String firstMessage = string(R.string.ui_first_message_type);
        List<String> modes = List.of(string(R.string.ui_log_internally), string(R.string.ui_email_the_customer));
        mode = design.selection(delivery, firstMessage, modes.get(0),
                () -> design.pick(firstMessage, modes, email ? 1 : 0, index -> {
                    email = index == 1;
                    mode.value().setText(modes.get(index));
                    updateButton();
                }));
        address = design.field(delivery, string(R.string.ui_customer_email), "");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        address.setSingleLine(true);
        contact = design.field(delivery, string(R.string.ui_customer_name_optional), "");
        contact.setSingleLine(true);
        String from = string(R.string.ui_from_address);
        mailbox = design.selection(delivery, from, string(R.string.ui_no_mailbox_selected), () -> chooseMailbox(from));

        LinearLayout message = design.form(page);
        body = design.field(message, string(R.string.ui_message), "");
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setMinLines(4);
        attachments.show(message, page, workspace, this::updateButton);
        submit = design.footerButton(string(R.string.ui_create_ticket), this::submit);
        updateButton();
        loadMailboxes();
    }

    private void loadMailboxes() {
        TicketUi.load(app, () -> {
            List<JSONObject> found = new ArrayList<>();
            String next = "";
            do {
                JSONObject response = app.api.get("/v1/mailboxes?limit=100" + (next.isEmpty() ? "" : "&cursor=" + NativeApi.enc(next)));
                JSONArray data = TicketUi.array(response, "data");
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item != null && !"disabled".equals(value(item, "status")) && !value(item, "id").isEmpty()) {
                        found.add(item);
                    }
                }
                String cursor = value(response, "next_cursor");
                if (cursor.equals(next)) break;
                next = cursor;
            } while (!next.isEmpty());
            return found;
        }, found -> {
            String selected = mailboxIndex == 0 ? "" : value(mailboxes.get(mailboxIndex - 1), "id");
            mailboxes.clear();
            mailboxes.addAll(found);
            mailboxIndex = 0;
            for (int i = 0; i < mailboxes.size(); i++) {
                if (selected.equals(value(mailboxes.get(i), "id"))) {
                    mailboxIndex = i + 1;
                    break;
                }
            }
            mailbox.value().setText(mailboxLabels().get(mailboxIndex));
            updateButton();
        }, () -> {
            LinearLayout[] retry = new LinearLayout[1];
            retry[0] = design.action(delivery, string(R.string.ui_retry_loading_mailboxes), "refresh", false, () -> {
                delivery.removeView(retry[0]);
                loadMailboxes();
            });
        });
    }

    private List<String> mailboxLabels() {
        List<String> labels = new ArrayList<>();
        labels.add(string(R.string.ui_no_mailbox_selected));
        for (JSONObject item : mailboxes) {
            String name = TicketUi.name(item);
            String address = value(item, "email");
            String label = name.equals(address) ? name : WorkspaceScreens.join(name, address);
            labels.add(label.isEmpty() ? value(item, "id") : label);
        }
        return labels;
    }

    private void chooseMailbox(String title) {
        if (mailboxes.isEmpty()) return;
        List<String> labels = mailboxLabels();
        design.pick(title, labels, mailboxIndex, index -> {
            mailboxIndex = index;
            mailbox.value().setText(labels.get(index));
        });
    }

    private void submit() {
        if (saving || attachments.blocked() || !TicketUi.active(app, page, workspace) || !app.canWrite()) return;
        String name = subject.getText().toString().trim();
        String text = body.getText().toString().trim();
        String recipient = address.getText().toString().trim();
        JSONArray files = attachments.ids();
        JSONObject from = mailboxIndex == 0 ? null : mailboxes.get(mailboxIndex - 1);
        if (name.isEmpty()) {
            app.message(string(R.string.ui_enter_a_subject));
            return;
        }
        if (text.isEmpty() && files.length() == 0) {
            app.message(string(R.string.ui_write_a_message_or_attach_a_file));
            return;
        }
        if ((email || !recipient.isEmpty()) && !Patterns.EMAIL_ADDRESS.matcher(recipient).matches()) {
            app.message(string(R.string.ui_enter_a_valid_customer_email));
            return;
        }
        if (email && (from == null || "system_off".equals(value(from, "sending")))) {
            app.message(string(R.string.ui_choose_a_mailbox_that_can_send_email));
            return;
        }
        String recipientName = contact.getText().toString().trim();
        boolean sendEmail = email;
        JSONObject request = data("subject", name, "channel", from == null ? "api" : "email",
                "kind", sendEmail ? "reply" : "note", "status", sendEmail ? "pending" : "open",
                "priority", TicketUi.PRIORITIES[priorityIndex], "body_html", text.isEmpty() ? "" : TicketUi.html(text),
                "attachment_ids", files, "mailbox_id", from == null ? null : value(from, "id"),
                "contact", recipient.isEmpty() ? null : data("email", recipient, "name", recipientName));
        String idempotencyKey = createKey.forBody(request);
        saving = true;
        updateButton();
        TicketUi.load(app, () -> app.api.post("/v1/tickets", request, idempotencyKey), ticket -> {
            saving = false;
            updateButton();
            String id = value(ticket, "id");
            if (id.isEmpty()) {
                app.message(string(R.string.ui_the_server_did_not_return_the_ticket));
            } else {
                createKey.clear();
                app.message(sendEmail ? string(R.string.ui_ticket_created_and_email_queued) : string(R.string.ui_ticket_created));
                app.openTicket(id);
            }
        }, () -> {
            saving = false;
            updateButton();
        });
    }

    private void updateButton() {
        attachments.enabled(!saving);
        if (submit != null) {
            submit.setEnabled(!saving && !attachments.blocked());
            submit.setText(email
                    ? string(R.string.ui_create_ticket_and_send_email) : string(R.string.ui_create_ticket));
        }
        if (mode != null) mode.control().setEnabled(!saving);
        if (priority != null) priority.control().setEnabled(!saving);
        if (mailbox != null) mailbox.control().setEnabled(!saving && !mailboxes.isEmpty());
        if (subject != null) subject.setEnabled(!saving);
        if (address != null) address.setEnabled(!saving);
        if (contact != null) contact.setEnabled(!saving);
        if (body != null) body.setEnabled(!saving);
    }
}
