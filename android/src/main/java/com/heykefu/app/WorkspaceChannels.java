package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.ShellTheme.Tone.*;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

final class WorkspaceChannels {
    private final MainActivity app;
    private final WorkspaceDesign design;

    WorkspaceChannels(MainActivity app) {
        this.app = app;
        design = new WorkspaceDesign(app);
    }

    void show() {
        LinearLayout page = app.page(string(R.string.ui_channels_2), true, this::show);
        LinearLayout mail = section(page, string(R.string.ui_email_inboxes), "/settings/mailboxes");
        if (app.canWrite()) {
            mailboxes(mail, "", null);
        } else {
            state(mail, string(R.string.ui_available_to_agents_and_administrators));
        }

        LinearLayout chat = section(page, string(R.string.ui_website_chat), "/settings/brands");
        list(chat, "/v1/widgets/summary", string(R.string.ui_no_chat_widgets_configured),
            widget -> row(chat, "chat", BLUE, field(widget, "name"), "", ""));

        LinearLayout whatsapp = section(page, string(R.string.ui_whatsapp_business), "/settings/whatsapp");
        list(whatsapp, "/v1/whatsapp/connections", string(R.string.ui_no_whatsapp_numbers_connected),
            connection -> row(whatsapp, "phone", GREEN, first(field(connection, "name"), field(connection, "verified_name")),
                field(connection, "display_phone_number"), field(connection, "status")));

        LinearLayout support = section(page, string(R.string.ui_team_chat_integrations), "/settings/support-channels");
        support(support);
    }

    private LinearLayout section(LinearLayout parent, String title, String webPath) {
        LinearLayout body = design.group(parent, title);
        if (app.canAdmin()) {
            String workspace = app.workspaceId();
            if (!workspace.isEmpty()) {
                design.item(body, "external", GRAY, string(R.string.ui_manage_in_browser_2), "", "", GRAY,
                        () -> app.openBrowser(webPath + "?ws=" + NativeApi.enc(workspace)));
            }
        }
        return body;
    }

    private void list(LinearLayout body, String path, String empty, Consumer<JSONObject> draw) {
        TextView state = state(body, string(R.string.ui_loading));
        app.load(() -> app.api.get(path), result -> {
            List<JSONObject> items = items(result);
            if (items.isEmpty()) state.setText(empty);
            else {
                body.removeView(state);
                items.forEach(draw);
            }
        }, error -> state.setText(loadError(error)));
    }

    private void mailboxes(LinearLayout body, String cursor, View more) {
        TextView state = more == null ? state(body, string(R.string.ui_loading)) : null;
        if (more != null) more.setEnabled(false);
        String url = "/v1/mailboxes" + (cursor.isEmpty() ? "" : "?cursor=" + NativeApi.enc(cursor));
        app.load(() -> app.api.get(url), result -> {
            List<JSONObject> mailboxes = items(result);
            if (state != null && mailboxes.isEmpty()) {
                state.setText(string(R.string.ui_no_email_inboxes_configured));
                return;
            }
            if (state != null) body.removeView(state);
            if (more != null) body.removeView(more);
            for (JSONObject mailbox : mailboxes) {
                String health = field(mailbox, "status");
                if ("active".equals(health) && ("imap_off".equals(field(mailbox, "receiving"))
                        || "system_off".equals(field(mailbox, "sending")))) health = "action_required";
                row(body, "mail", INDIGO, field(mailbox, "name"), field(mailbox, "email"), health);
            }
            String next = field(result, "next_cursor");
            if (next.isEmpty() || next.equals(cursor)) return;
            View[] button = new View[1];
            button[0] = design.action(body, string(R.string.ui_load_more), "down", false,
                    () -> mailboxes(body, next, button[0]));
        }, error -> {
            if (state != null) state.setText(loadError(error));
            else {
                more.setEnabled(true);
                app.message(loadError(error));
            }
        });
    }

    private void support(LinearLayout body) {
        TextView state = state(body, string(R.string.ui_loading));
        app.load(() -> {
            var providers = app.api.get("/v1/support-channels/providers");
            var connections = app.api.get("/v1/support-channels/connections");
            return new Support(items(providers), items(connections));
        }, support -> {
            Map<String, String> names = new LinkedHashMap<>();
            for (JSONObject provider : support.providers()) {
                String key = field(provider, "key");
                if (!key.isEmpty()) names.put(key, providerName(key, field(provider, "name")));
            }
            Map<String, List<JSONObject>> byProvider = new LinkedHashMap<>();
            for (JSONObject connection : support.connections()) {
                String key = field(connection, "provider");
                if (key.isEmpty()) continue;
                names.putIfAbsent(key, providerName(key, key));
                byProvider.computeIfAbsent(key, ignored -> new ArrayList<>()).add(connection);
            }
            if (names.isEmpty()) {
                state.setText(string(R.string.ui_no_team_chat_providers_available));
                return;
            }
            body.removeView(state);
            names.forEach((key, name) -> {
                List<JSONObject> connections = byProvider.get(key);
                if (connections == null) {
                    row(body, "chat", TEAL, name, "", "not_configured");
                    return;
                }
                for (JSONObject connection : connections) {
                    String setup = field(connection, "status");
                    String health = field(connection, "health_status");
                    String stateKey = "error".equals(setup) || health.isEmpty() || "unknown".equals(health) ? setup : health;
                    row(body, "chat", TEAL, name, first(field(connection, "name"), field(connection, "external_account_name")), stateKey);
                }
            });
        }, error -> state.setText(loadError(error)));
    }

    private TextView state(LinearLayout group, String label) {
        ShellTheme t = app.theme();
        TextView state = ShellViews.text(app, t, label, 13, t.fg3, t.regular);
        state.setPaddingRelative(t.dp(14), t.dp(12), t.dp(14), t.dp(14));
        group.addView(state, new LinearLayout.LayoutParams(-1, -2));
        return state;
    }

    private void row(LinearLayout section, String icon, ShellTheme.Tone tone, String title, String detail, String statusKey) {
        String name = first(title, detail);
        if (name.isEmpty()) return;
        ShellTheme.Tone statusTone = switch (statusKey) {
            case "active", "healthy", "connected" -> GREEN;
            case "action_required" -> AMBER;
            case "error" -> RED;
            default -> GRAY;
        };
        design.item(section, icon, tone, name, detail.equals(name) ? "" : detail, status(statusKey), statusTone, null);
    }

    private static List<JSONObject> items(JSONObject result) {
        List<JSONObject> items = new ArrayList<>();
        JSONArray data = result.optJSONArray("data");
        if (data == null) return items;
        for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item != null) items.add(item);
        }
        return items;
    }

    private static String field(JSONObject json, String key) { return json.isNull(key) ? "" : json.optString(key); }
    private static String first(String value, String fallback) { return value.isEmpty() ? fallback : value; }

    private static String status(String key) {
        return switch (key) {
            case "connected" -> string(R.string.ui_connected);
            case "healthy", "active" -> string(R.string.ui_active_2);
            case "action_required" -> string(R.string.ui_action_required);
            case "error" -> string(R.string.ui_connection_error);
            case "disabled" -> string(R.string.ui_disabled);
            case "not_configured" -> string(R.string.ui_not_configured);
            default -> "";
        };
    }

    private static String providerName(String key, String name) {
        return switch (key) {
            case "feishu" -> string(R.string.ui_feishu);
            case "dingtalk" -> string(R.string.ui_dingtalk);
            case "wecom" -> string(R.string.ui_wecom);
            default -> first(name, key);
        };
    }

    private static String loadError(Exception error) {
        if (error instanceof NativeApi.Error problem && problem.status == 403) {
            return string(R.string.ui_your_role_can_t_view_this_section);
        }
        return string(R.string.ui_couldn_t_load_this_section_refresh_to_try);
    }


    private record Support(List<JSONObject> providers, List<JSONObject> connections) {}
}
