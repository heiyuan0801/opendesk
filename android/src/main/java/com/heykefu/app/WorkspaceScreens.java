package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.ShellTheme.Tone.*;

import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;

final class WorkspaceScreens {
    final MainActivity app;
    final WorkspaceDesign design;
    private final WorkspaceKnowledge knowledge;
    private final WorkspaceCommunications communications;
    private final Set<LinearLayout> saving = Collections.newSetFromMap(new WeakHashMap<>());

    WorkspaceScreens(MainActivity app) {
        this.app = app;
        design = new WorkspaceDesign(app);
        knowledge = new WorkspaceKnowledge(this);
        communications = new WorkspaceCommunications(this);
    }

    void directory() {
        LinearLayout page = app.page(string(R.string.ui_workspace_2), app.hasBackStack(), this::directory);
        LinearLayout support = design.group(page, string(R.string.ui_customer_support));
        route(support, "contacts", BLUE, R.string.ui_contacts, "contacts");
        route(support, "companies", TEAL, R.string.ui_companies, "companies");
        route(support, "mail", INDIGO, R.string.ui_collab_mail, "collab");
        route(support, "bell", AMBER, R.string.ui_notifications, "notifications");
        LinearLayout knowledge = design.group(page, string(R.string.ui_knowledge_and_insights));
        route(knowledge, "book", BLUE, R.string.ui_help_center, "help");
        route(knowledge, "note", TEAL, R.string.ui_changelog, "changelog");
        route(knowledge, "wiki", VIOLET, R.string.ui_wiki, "wiki");
        design.item(knowledge, "space", INDIGO, string(R.string.ui_spaces), "", "", GRAY,
                () -> app.navigate(app::showSpaces));
        route(knowledge, "reports", GREEN, R.string.ui_reports_2, "reports");
        route(knowledge, "ollie", VIOLET, R.string.ui_ollie_assistant, "assistant");
        LinearLayout settings = design.group(page, string(R.string.ui_administration));
        route(settings, "workspace", GRAY, R.string.ui_workspace_settings, "settings");
        route(settings, "chat", TEAL, R.string.ui_support_channels, "channels");
        route(settings, "team", BLUE, R.string.ui_members, "members");
        route(settings, "account", GRAY, R.string.ui_my_profile, "profile");
    }

    void show(String key) {
        if (key == null) {
            directory();
            return;
        }
        switch (key) {
            case "contacts" -> people(false, "", "");
            case "companies" -> people(true, "", "");
            case "help", "knowledge" -> knowledge.articles(false, "", "");
            case "changelog" -> knowledge.articles(true, "", "");
            case "wiki" -> knowledge.wiki("wiki", "");
            case "pages" -> knowledge.wiki("pages", "");
            case "reports" -> new WorkspaceReports(this).show(30);
            case "collab", "mail" -> communications.mail("inbox", "", "");
            case "notifications" -> communications.notifications(false);
            case "assistant", "ollie" -> communications.assistant();
            case "settings" -> settings();
            case "ai" -> new WorkspaceAISettings(app).show();
            case "channels" -> new WorkspaceChannels(app).show();
            case "account" -> new AccountDesign(this).show();
            case "profile" -> profile();
            case "members" -> members();
            default -> directory();
        }
    }

    void openWikiPage(String id) {
        if (id != null && !id.isEmpty()) knowledge.wikiPage(id);
    }

    void openArticle(String id) {
        if (id != null && !id.isEmpty()) app.navigate(() -> knowledge.article(false, id));
    }

    void openContact(String id) {
        if (id != null && !id.isEmpty()) app.navigate(() -> person(false, id));
    }

    void openMailThread(String id) {
        if (id != null && !id.isEmpty()) communications.thread(id);
    }

    void openMailBox(String box, String folder, String accountId) {
        String selectedBox = box == null || box.isEmpty() ? "inbox" : box;
        String selectedFolder = folder == null ? "" : folder;
        String selectedAccount = accountId == null ? "" : accountId;
        communications.mail(selectedBox, "", selectedAccount, selectedFolder, "");
    }

    private void route(LinearLayout group, String icon, ShellTheme.Tone tone, int title, String key) {
        design.item(group, icon, tone, string(title), "", "", GRAY, () -> app.navigate(() -> show(key)));
    }

    private void people(boolean company, String query, String companyId) {
        String title = company ? string(R.string.ui_companies) : string(R.string.ui_contacts);
        String endpoint = company ? "/v1/companies" : "/v1/contacts";
        LinearLayout page = app.page(title, true, () -> people(company, query, companyId));
        String hint = string(company ? R.string.ui_search_company_name_or_domain : R.string.ui_search_name_or_email);
        design.search(page, hint, query, next -> app.replaceScreen(() -> people(company, next, companyId)));
        if (app.canWrite()) {
            design.headerAction("plus", string(company ? R.string.ui_new_company : R.string.ui_new_contact), true,
                    () -> app.navigate(() -> editPerson(company, "", new JSONObject(), companyId)));
        }
        String url = param(param(endpoint + "?limit=30", "q", query), "company_id", companyId);
        LinearLayout results = design.group(page, "");
        rows(results, url, company ? string(R.string.ui_no_companies_found) : string(R.string.ui_no_contacts_found), item -> {
            String id = value(item, "id");
            if (id.isEmpty()) return;
            String name = first(value(item, "name"), value(item, "email"), string(R.string.ui_unnamed));
            String detail = company ? value(item, "domain") : join(value(item, "email"), value(item, "phone"));
            design.row(results, personMark(company, name, id, 34), name, detail, "", GRAY,
                    () -> app.navigate(() -> person(company, id)));
        });
    }

    private View personMark(boolean company, String title, String id, int size) {
        return company ? ShellViews.iconTile(app, app.theme(), "companies", TEAL, size)
                : ShellViews.avatar(app, app.theme(), title, id, size);
    }

    private void person(boolean company, String id) {
        String route = (company ? "/v1/companies/" : "/v1/contacts/") + enc(id);
        LinearLayout page = app.page(company ? string(R.string.ui_company) : string(R.string.ui_contact), true, () -> person(company, id));
        read(page, route, () -> person(company, id), item -> {
            String name = first(value(item, "name"), value(item, "email"), string(R.string.ui_unnamed));
            String address = value(item, company ? "domain" : "email");
            design.hero(page, personMark(company, name, id, 52), name, address);
            String phone = value(item, "phone");
            String companyId = value(object(item, "company"), "id");
            if (!phone.isEmpty() || !companyId.isEmpty() || company) {
                LinearLayout details = design.group(page, string(R.string.ui_details));
                if (!phone.isEmpty()) design.item(details, "phone", GREEN, string(R.string.ui_phone), phone, "", GRAY, null);
                if (!companyId.isEmpty()) {
                    String companyName = first(value(object(item, "company"), "name"), string(R.string.ui_company));
                    design.item(details, "companies", TEAL, companyName, "", "", GRAY,
                            () -> app.navigate(() -> person(true, companyId)));
                }
                if (company) design.item(details, "contacts", BLUE, string(R.string.ui_browse_company_contacts), "", "", GRAY,
                        () -> app.navigate(() -> people(false, "", id)));
            }
            String notes = value(item, "notes");
            if (!notes.isEmpty()) {
                design.heading(page, string(R.string.ui_notes));
                design.body(design.form(page), notes);
            }
            JSONArray tags = array(item, "tags");
            if (tags.length() > 0) {
                LinearLayout labels = design.group(page, string(R.string.ui_label));
                for (int i = 0; i < tags.length(); i++) {
                    String label = value(tags.optJSONObject(i), "name");
                    if (!label.isEmpty()) design.item(labels, "tag", VIOLET, label, "", "", GRAY, null);
                }
            }
            if (app.canWrite()) {
                design.headerAction("edit", string(company ? R.string.ui_edit_company : R.string.ui_edit_contact), false,
                        () -> app.navigate(() -> editPerson(company, id, item, "")));
            }
            if (!company) {
                LinearLayout tickets = design.group(page, string(R.string.ui_recent_tickets));
                rows(tickets, route + "/tickets?limit=15", string(R.string.ui_no_tickets_for_this_contact), ticket -> {
                    String ticketId = value(ticket, "id");
                    if (!ticketId.isEmpty()) design.item(tickets, "inbox", BLUE,
                            first(value(ticket, "subject"), string(R.string.ui_ticket)), "",
                            human(value(ticket, "status")), BLUE, () -> app.openTicket(ticketId));
                });
            }
        });
    }

    private void editPerson(boolean company, String id, JSONObject item, String companyId) {
        boolean creating = id.isEmpty();
        String title = company
                ? (creating ? string(R.string.ui_new_company) : string(R.string.ui_edit_company))
                : (creating ? string(R.string.ui_new_contact) : string(R.string.ui_edit_contact));
        LinearLayout page = app.page(title, true, null, false);
        LinearLayout form = design.form(page);
        EditText name = field(form, string(R.string.ui_name), value(item, "name"));
        String key = company ? "domain" : "email";
        EditText primary = field(form, string(company ? R.string.ui_domain : R.string.ui_email_2), value(item, key));
        EditText phone = company ? null : field(form, string(R.string.ui_phone), value(item, "phone"));
        EditText notes = field(form, string(R.string.ui_notes), value(item, "notes"));
        String endpoint = company ? "/v1/companies" : "/v1/contacts";
        design.footer(string(creating ? R.string.ui_create : R.string.ui_save_changes), creating ? "plus" : "check", () -> {
            String n = text(name);
            String p = text(primary);
            String tel = phone == null ? "" : text(phone);
            String note = text(notes);
            if (n.isEmpty() && (company || (creating && p.isEmpty()))) {
                app.message(company ? string(R.string.ui_enter_the_company_name) : string(R.string.ui_enter_a_name_or_an_email));
                return;
            }
            change(page, () -> {
                JSONObject body = data("name", n, key, p, "notes", note);
                if (!company) {
                    body.put("phone", tel);
                    if (creating && !companyId.isEmpty()) body.put("company_id", companyId);
                }
                return creating ? app.api.post(endpoint, body) : app.api.patch(endpoint + "/" + enc(id), body);
            }, app::goBack);
        });
    }

    private void members() {
        LinearLayout page = app.page(string(R.string.ui_members), true, this::members);
        LinearLayout list = design.group(page, "");
        rows(list, "/v1/members?limit=40", string(R.string.ui_no_workspace_members_found), member -> {
            JSONObject user = object(member, "user");
            String name = first(value(user, "name"), value(user, "email"), string(R.string.ui_member));
            String role = value(member, "role");
            design.row(list, ShellViews.avatar(app, app.theme(), name, value(user, "id"), 34), name,
                    value(user, "email"), human(role), role.equals("owner") || role.equals("admin") ? VIOLET : GRAY, null);
        });
    }

    private void settings() {
        LinearLayout page = app.page(string(R.string.ui_workspace_settings), true, this::settings);
        LinearLayout general = section(page);
        LinearLayout routes = design.group(page, string(R.string.ui_settings));
        route(routes, "ollie", VIOLET, R.string.workspace_ai_title, "ai");
        route(routes, "chat", TEAL, R.string.ui_support_channels, "channels");
        route(routes, "team", BLUE, R.string.ui_members, "members");
        route(routes, "account", GRAY, R.string.ui_my_profile, "profile");
        read(general, "/v1/workspace", this::settings, workspace -> {
            String name = value(workspace, "name");
            String title = first(name, string(R.string.ui_workspace_2));
            String slug = value(workspace, "slug");
            design.hero(general, ShellViews.workspaceAvatar(app, app.theme(), title, app.workspaceId(), 52), title, slug);
            LinearLayout details = design.group(general, string(R.string.ui_general));
            line(details, string(R.string.ui_workspace_address), slug);
            JSONObject config = object(workspace, "settings");
            line(details, string(R.string.ui_time_zone), value(config, "timezone"));
            line(details, string(R.string.ui_language), value(config, "locale"));
            boolean mail = workspace.optBoolean("mail_available");
            design.item(details, "mail", INDIGO, string(R.string.ui_collab_mail), "",
                    string(mail ? R.string.ui_available : R.string.ui_unavailable), mail ? GREEN : GRAY, null);
            if (app.canAdmin()) {
                LinearLayout form = design.form(general);
                EditText input = field(form, string(R.string.ui_workspace_name), name);
                design.action(form, string(R.string.ui_save_workspace_name), "check", true, () -> {
                    String value = text(input);
                    if (value.isEmpty()) {
                        app.message(string(R.string.ui_enter_a_workspace_name_2));
                        return;
                    }
                    change(page, () -> app.api.patch("/v1/workspace", data("name", value)), this::settings);
                });
            }
        });
    }

    void profile() {
        LinearLayout page = app.page(string(R.string.ui_profile), true, this::profile);
        read(page, "/v1/me", this::profile, profile -> {
            JSONObject user = object(profile, "user");
            boolean verified = user.optBoolean("email_verified");
            String email = value(user, "email");
            String name = first(value(user, "name"), email, string(R.string.ui_profile));
            design.hero(page, ShellViews.avatar(app, app.theme(), name, value(user, "id"), 52), name, email);
            LinearLayout identity = design.group(page, "");
            design.item(identity, "mail", INDIGO, string(R.string.ui_email_2), email,
                    string(verified ? R.string.ui_verified : R.string.ui_unverified), verified ? GREEN : AMBER, null);
            if (!verified) {
                design.item(identity, "refresh", BLUE, string(R.string.ui_resend_verification_email), "", "", GRAY, () ->
                        change(page, () -> app.api.post("/v1/auth/email/resend", data()), () ->
                                app.message(string(R.string.ui_verification_email_requested))));
            }
            LinearLayout form = design.form(page);
            EditText input = field(form, string(R.string.ui_display_name), value(user, "name"));
            design.action(form, string(R.string.ui_save_profile), "check", true, () -> {
                String n = text(input);
                if (n.isEmpty()) {
                    app.message(string(R.string.ui_enter_your_display_name));
                    return;
                }
                change(page, () -> app.api.patch("/v1/me", data("name", n)), this::profile);
            });
            JSONArray memberships = array(profile, "memberships");
            if (memberships.length() == 0) return;
            LinearLayout workspaces = design.group(page, string(R.string.ui_workspaces));
            for (int i = 0; i < memberships.length(); i++) {
                JSONObject m = memberships.optJSONObject(i);
                JSONObject workspace = object(m, "workspace");
                String title = value(workspace, "name");
                design.row(workspaces, ShellViews.workspaceAvatar(app, app.theme(), title, value(workspace, "id"), 34), title,
                        "", human(value(m, "role")), GRAY, null);
            }
        });
    }

    void read(LinearLayout parent, String path, Runnable retry, Consumer<JSONObject> draw) {
        View loading = ShellViews.skeletonRows(app, app.theme(), 3);
        design.addBlock(parent, loading, 8);
        app.load(() -> app.api.get(path), result -> {
            parent.removeView(loading);
            draw.accept(result);
        }, error -> {
            parent.removeView(loading);
            if (unavailable(parent, error)) return;
            design.empty(parent, "alert", string(R.string.ui_unable_to_complete_the_action_try_again),
                    string(R.string.ui_retry), retry);
            app.showError(error);
        });
    }

    void rows(LinearLayout parent, String path, String empty, Consumer<JSONObject> row) {
        rows(parent, path, row, () -> design.empty(parent, "inbox", empty, null, null));
    }

    void rows(LinearLayout parent, String path, Consumer<JSONObject> row, Runnable empty) {
        appendRows(parent, path, path, row, empty, null);
    }

    private void appendRows(LinearLayout parent, String initial, String path, Consumer<JSONObject> row,
                            Runnable empty, View more) {
        View loading = more == null ? ShellViews.skeletonRows(app, app.theme(), 3) : null;
        if (loading != null) design.addBlock(parent, loading, 0);
        else more.setEnabled(false);
        app.load(() -> app.api.get(path), response -> {
            if (loading != null) parent.removeView(loading);
            if (more != null) parent.removeView(more);
            JSONArray items = array(response, "data");
            if (items.length() == 0 && more == null) empty.run();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) row.accept(item);
            }
            String cursor = value(response, "next_cursor");
            String nextPath = param(initial, "cursor", cursor);
            if (!cursor.isEmpty() && !path.equals(nextPath)) {
                View[] next = new View[1];
                next[0] = design.action(parent, string(R.string.ui_load_more), "down", false,
                        () -> appendRows(parent, initial, nextPath, row, empty, next[0]));
            }
        }, error -> {
            if (more != null) more.setEnabled(true);
            if (loading != null) {
                parent.removeView(loading);
                if (unavailable(parent, error)) return;
                View[] retry = new View[1];
                retry[0] = design.action(parent, string(R.string.ui_retry), "refresh", false, () -> {
                    parent.removeView(retry[0]);
                    rows(parent, initial, row, empty);
                });
            }
            app.showError(error);
        });
    }

    private boolean unavailable(LinearLayout parent, Exception error) {
        if (!(error instanceof NativeApi.Error problem)
                || !("feature_disabled".equals(problem.code) || "collab_required".equals(problem.code))) return false;
        design.empty(parent, "lock", problem.getMessage(), null, null);
        return true;
    }

    void change(LinearLayout page, Callable<JSONObject> work, Runnable updated) {
        mutate(page, work, ignored -> updated.run());
    }

    void mutate(LinearLayout page, Callable<JSONObject> work, Consumer<JSONObject> updated) {
        if (!saving.add(page)) return;
        app.load(() -> {
            try {
                return work.call();
            } catch (Exception error) {
                app.runOnUiThread(() -> saving.remove(page));
                throw error;
            }
        }, response -> {
            saving.remove(page);
            if (page.isAttachedToWindow()) updated.accept(response);
        });
    }

    LinearLayout section(LinearLayout parent) {
        LinearLayout section = new LinearLayout(app);
        section.setOrientation(LinearLayout.VERTICAL);
        parent.addView(section, new LinearLayout.LayoutParams(-1, -2));
        return section;
    }

    EditText field(LinearLayout page, String label, String initial) {
        return design.field(page, label, initial);
    }

    void line(LinearLayout page, String label, String detail) {
        if (!detail.isEmpty()) design.row(page, null, label.isEmpty() ? detail : label,
                label.isEmpty() ? "" : detail, "", GRAY, null);
    }

    static String param(String path, String name, String value) {
        if (value == null || value.isEmpty()) return path;
        return path + (path.contains("?") ? "&" : "?") + name + "=" + enc(value);
    }

    static String text(EditText field) {
        return field.getText().toString().trim();
    }

    static String value(JSONObject object, String key) {
        if (object == null || object.isNull(key)) return "";
        return object.optString(key, "");
    }

    static JSONObject object(JSONObject object, String key) {
        JSONObject nested = object == null ? null : object.optJSONObject(key);
        return nested == null ? new JSONObject() : nested;
    }

    static JSONArray array(JSONObject object, String key) {
        JSONArray nested = object == null ? null : object.optJSONArray(key);
        return nested == null ? new JSONArray() : nested;
    }

    static String first(String... values) {
        for (String value : values) if (!value.isEmpty()) return value;
        return "";
    }

    static String join(String one, String two) {
        if (one.isEmpty()) return two;
        if (two.isEmpty()) return one;
        return one + "  ·  " + two;
    }

    static String date(String value) {
        int separator = value.indexOf('T');
        return separator < 0 ? value : value.substring(0, separator);
    }

    static String human(String value) {
        return AndroidStrings.label(value);
    }


    static String plain(String html) {
        return android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim();
    }

    static String html(String input) {
        return "<p>" + TextUtils.htmlEncode(input).replace("\n", "<br>") + "</p>";
    }

}
