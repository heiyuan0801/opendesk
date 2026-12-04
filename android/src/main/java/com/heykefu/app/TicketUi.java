package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Html;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

final class TicketUi {
    static final String[] STATUSES = {"open", "pending", "on_hold", "solved", "closed"};
    static final String[] PRIORITIES = {"normal", "low", "high", "urgent"};

    private TicketUi() {}


    static String value(JSONObject json, String field) {
        return json == null || json.isNull(field) ? "" : json.optString(field, "");
    }

    static JSONArray array(JSONObject json, String field) {
        JSONArray result = json == null ? null : json.optJSONArray(field);
        return result == null ? new JSONArray() : result;
    }

    static String name(JSONObject person) {
        String name = value(person, "name");
        return name.isEmpty() ? value(person, "email") : name;
    }

    static String title(JSONObject ticket) {
        String subject = value(ticket, "subject");
        String number = value(ticket, "number");
        if (subject.isEmpty()) subject = string(R.string.ui_untitled_ticket);
        return number.isEmpty() ? subject : "#" + number + " " + subject;
    }

    static String status(String value) {
        switch (value) {
            case "open": return string(R.string.ui_open);
            case "pending": return string(R.string.ui_pending);
            case "on_hold": return string(R.string.ui_on_hold);
            case "solved": return string(R.string.ui_solved);
            case "closed": return string(R.string.ui_closed);
            default: return value;
        }
    }

    static String priority(String value) {
        switch (value) {
            case "normal": return string(R.string.ui_normal);
            case "low": return string(R.string.ui_low);
            case "high": return string(R.string.ui_high);
            case "urgent": return string(R.string.ui_urgent_2);
            default: return value;
        }
    }

    static String html(String text) {
        return "<p>" + TextUtils.htmlEncode(text).replace("\r\n", "\n").replace("\r", "\n")
                .replace("\n", "<br>") + "</p>";
    }

    static String plain(String html) {
        return Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().trim();
    }

    static String content(JSONObject message, String textField, String htmlField) {
        String text = value(message, textField);
        return text.isEmpty() ? plain(value(message, htmlField)) : text;
    }

    static TextView heading(MainActivity app, LinearLayout parent, String title) {
        TextView view = app.text(parent, title, 17);
        view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    static Spinner spinner(Context context, LinearLayout parent, String name, List<String> labels) {
        Spinner spinner = new Spinner(context);
        spinner.setContentDescription(name);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        parent.addView(spinner, new LinearLayout.LayoutParams(-1, -2));
        return spinner;
    }

    static void clickable(Context context, View view, Runnable action) {
        TypedValue selection = new TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selection, true)) {
            view.setBackgroundResource(selection.resourceId);
        }
        view.setFocusable(true);
        view.setOnClickListener(ignored -> action.run());
    }

    static boolean active(MainActivity app, View page, String workspace) {
        return page.isAttachedToWindow() && workspace.equals(app.workspaceId());
    }

    static <T> void load(MainActivity app, Callable<T> work, Consumer<T> success, Runnable onError) {
        app.load(work, success, error -> {
            onError.run();
            report(app, error);
        });
    }

    static void report(MainActivity app, Exception error) {
        String message = error instanceof NativeApi.Error ? error.getMessage() : null;
        app.message(message == null || message.trim().isEmpty() ? string(R.string.ui_try_again_2) : message);
    }

    static void openAttachment(MainActivity app, JSONObject attachment) {
        String address = value(attachment, "url");
        String origin = app.api.origin().replaceFirst("/$", "");
        if (address.startsWith("/") && !address.startsWith("//")) address = origin + address;
        Uri base = Uri.parse(origin);
        Uri parsed = Uri.parse(address);
        String path = parsed.getPath();
        boolean sameOrigin = base.getScheme() != null && base.getScheme().equalsIgnoreCase(parsed.getScheme())
                && base.getHost() != null && base.getHost().equalsIgnoreCase(parsed.getHost())
                && effectivePort(base) == effectivePort(parsed);
        if (sameOrigin && parsed.getUserInfo() == null && path != null && path.startsWith("/v1/attachments/")) {
            app.openBrowser(address);
        } else {
            app.message(string(R.string.ui_the_attachment_link_is_unavailable));
        }
    }

    private static int effectivePort(Uri address) {
        int port = address.getPort();
        return port == -1 ? ("https".equalsIgnoreCase(address.getScheme()) ? 443 : 80) : port;
    }

    static final class RequestKey {
        private String payload;
        private String key;

        String forBody(JSONObject body) {
            String current = body.toString();
            if (!current.equals(payload)) {
                payload = current;
                key = UUID.randomUUID().toString();
            }
            return key;
        }

        void clear() {
            payload = null;
            key = null;
        }
    }

}
