package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.ShellTheme.Tone.*;

import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;
import static com.heykefu.app.WorkspaceScreens.*;

final class WorkspaceKnowledge {
    private final WorkspaceScreens ui;
    private final MainActivity app;
    private final WorkspaceDesign design;

    WorkspaceKnowledge(WorkspaceScreens ui) {
        this.ui = ui;
        app = ui.app;
        design = ui.design;
    }

    void articles(boolean changelog, String query, String collection) {
        String title = changelog ? string(R.string.ui_changelog) : string(R.string.ui_help_center);
        String icon = changelog ? "note" : "book";
        LinearLayout page = app.page(title, true, () -> articles(changelog, query, collection));
        design.search(page, string(changelog ? R.string.ui_search_updates : R.string.ui_search_articles), query,
                next -> app.replaceScreen(() -> articles(changelog, next, collection)));
        if (!changelog) {
            LinearLayout filters = design.group(page, "");
            design.item(filters, "stack", TEAL, string(R.string.ui_collections), "", "", GRAY,
                    () -> app.navigate(this::collections));
        }
        if (app.canWrite()) {
            design.headerAction("plus", string(changelog ? R.string.ui_new_update : R.string.ui_new_article), true,
                    () -> app.navigate(() -> newArticle(changelog, collection)));
        }
        String url = param(param(articleEndpoint(changelog) + "?limit=30", "q", query), "collection_id", collection);
        LinearLayout results = design.group(page, "");
        ui.rows(results, url, changelog ? string(R.string.ui_no_updates_found) : string(R.string.ui_no_articles_found), entry -> {
            String id = value(entry, "id");
            String status = value(entry, "status");
            if (!id.isEmpty()) design.item(results, icon, changelog ? TEAL : BLUE,
                    first(value(entry, "title"), string(R.string.ui_untitled)),
                    first(value(entry, "excerpt"), date(value(entry, "updated_at"))), human(status),
                    "published".equals(status) ? GREEN : GRAY, () -> app.navigate(() -> article(changelog, id)));
        });
    }

    private void collections() {
        LinearLayout page = app.page(string(R.string.ui_collections), true, this::collections);
        LinearLayout list = design.group(page, "");
        design.item(list, "book", BLUE, string(R.string.ui_all_articles), "", "", GRAY,
                () -> app.navigate(() -> articles(false, "", "")));
        ui.rows(list, "/v1/kb/collections?limit=40", string(R.string.ui_no_collections_yet), entry -> {
            String id = value(entry, "id");
            if (!id.isEmpty()) design.item(list, "stack", TEAL, value(entry, "name"), value(entry, "description"),
                    value(entry, "article_count"), GRAY, () -> app.navigate(() -> articles(false, "", id)));
        });
    }

    private void newArticle(boolean changelog, String collection) {
        LinearLayout page = app.page(string(changelog ? R.string.ui_new_update : R.string.ui_new_article), true, null, false);
        LinearLayout form = design.form(page);
        EditText title = ui.field(form, string(R.string.ui_title), "");
        EditText body = bodyField(form, string(R.string.ui_text));
        design.footer(string(R.string.ui_save_draft), "check", () -> {
            String name = text(title);
            String contents = text(body);
            if (name.isEmpty()) {
                app.message(string(R.string.ui_enter_a_title));
                return;
            }
            ui.mutate(page, () -> {
                JSONObject request = data("title", name, "body_html", html(contents), "status", "draft");
                if (!changelog && !collection.isEmpty()) request.put("collection_id", collection);
                return app.api.post(articleEndpoint(changelog), request);
            }, response -> {
                String id = value(response, "id");
                if (!id.isEmpty()) app.replaceScreen(() -> article(changelog, id));
            });
        });
    }

    void article(boolean changelog, String id) {
        LinearLayout page = app.page(changelog ? string(R.string.ui_update) : string(R.string.ui_article), true, () -> article(changelog, id));
        String endpoint = articleEndpoint(changelog) + "/" + enc(id);
        ui.read(page, endpoint, () -> article(changelog, id), entry -> {
            String title = first(value(entry, "title"), string(R.string.ui_untitled));
            String status = value(entry, "status");
            design.hero(page, ShellViews.iconTile(app, app.theme(), changelog ? "note" : "book", changelog ? TEAL : BLUE, 52),
                    title, join(human(status), date(value(entry, "updated_at"))));
            String body = plain(value(entry, "body_html"));
            design.body(design.form(page), first(body, value(entry, "excerpt"), string(R.string.ui_no_text_yet)));
            if (app.canWrite()) {
                design.headerAction("edit", string(R.string.ui_edit_text), false,
                        () -> app.navigate(() -> edit(endpoint, entry, true, false)));
                if ("draft".equals(status) || "published".equals(status)) {
                    boolean published = "published".equals(status);
                    design.action(page, string(published ? R.string.ui_move_to_draft : R.string.ui_publish_on_help_center),
                            published ? "reopen" : "check", !published, () ->
                            ui.change(page, () -> app.api.patch(endpoint, data("status", published ? "draft" : "published")),
                                    () -> article(changelog, id)));
                }
            }
        });
    }

    void wiki(String area, String query) {
        boolean pages = "pages".equals(area);
        LinearLayout page = app.page(pages ? string(R.string.ui_pages) : string(R.string.ui_wiki), true, () -> wiki(area, query));
        design.search(page, string(R.string.ui_search_pages), query, next -> app.replaceScreen(() -> wiki(area, next)));
        LinearLayout tabs = design.choices(page);
        design.choice(tabs, string(R.string.ui_wiki), !pages, () -> app.replaceScreen(() -> wiki("wiki", "")));
        design.choice(tabs, string(R.string.ui_pages), pages, () -> app.replaceScreen(() -> wiki("pages", "")));
        design.choice(tabs, string(R.string.ui_trash), false, () -> app.navigate(() -> trash(area)));
        if (app.canWrite()) {
            design.headerAction("plus", string(R.string.ui_new_page), true, () -> app.navigate(() -> newWikiPage(area)));
        }
        String route = query.isEmpty() ? "/v1/wiki/pages?area=" + area
                : param("/v1/wiki/search?area=" + area + "&limit=30", "q", query);
        LinearLayout results = design.group(page, "");
        ui.rows(results, route, string(R.string.ui_no_pages_found), node -> {
            String id = value(node, "id");
            if (id.isEmpty()) return;
            String name = first(value(node, "title"), string(R.string.ui_untitled));
            String detail = first(value(node, "snippet"), join(scope(node), date(value(node, "updated_at"))));
            String icon = switch (value(node, "kind")) {
                case "database" -> "grid";
                case "canvas" -> "space";
                default -> "pages";
            };
            design.item(results, icon, VIOLET, name, detail, "", GRAY, () -> app.navigate(() -> wikiPage(id)));
        });
    }

    private void newWikiPage(String area) {
        LinearLayout page = app.page(string(R.string.ui_new_page), true, null, false);
        LinearLayout form = design.form(page);
        EditText title = ui.field(form, string(R.string.ui_title), "");
        EditText body = bodyField(form, string(R.string.ui_text));
        design.footer(string(R.string.ui_create_workspace_page), "plus", () -> {
            String name = text(title);
            String contents = text(body);
            if (name.isEmpty()) {
                app.message(string(R.string.ui_enter_a_title));
                return;
            }
            ui.mutate(page, () -> app.api.post("/v1/wiki/pages",
                    data("area", area, "space", "workspace", "title", name, "body_html", html(contents))), result -> {
                String id = value(result, "id");
                if (!id.isEmpty()) app.replaceScreen(() -> wikiPage(id));
            });
        });
    }

    void wikiPage(String id) {
        String route = "/v1/wiki/pages/" + enc(id);
        LinearLayout page = app.page(string(R.string.ui_page), true, () -> wikiPage(id));
        ui.read(page, route, () -> wikiPage(id), entry -> {
            String title = first(value(entry, "title"), string(R.string.ui_untitled));
            design.hero(page, ShellViews.iconTile(app, app.theme(), "wiki", VIOLET, 52), title,
                    join(scope(entry), date(value(entry, "updated_at"))));
            String body = plain(value(entry, "body_html"));
            if (!body.isEmpty()) design.body(design.form(page), body);
            if ("database".equals(value(entry, "kind"))) {
                LinearLayout rows = design.group(page, string(R.string.ui_database_rows));
                ui.rows(rows, "/v1/wiki/databases/" + enc(id) + "/rows", string(R.string.ui_no_rows_yet), item -> {
                    String rowId = value(item, "id");
                    if (!rowId.isEmpty()) design.item(rows, "pages", VIOLET, first(value(item, "title"), string(R.string.ui_untitled)),
                            "", "", GRAY, () -> app.navigate(() -> wikiPage(rowId)));
                });
            } else if ("canvas".equals(value(entry, "kind"))) {
                renderCanvas(page, object(entry, "canvas"));
            } else if (body.isEmpty()) {
                design.body(design.form(page), string(R.string.ui_no_text_yet));
            }
            LinearLayout links = design.group(page, "");
            design.item(links, "chat", BLUE, string(R.string.ui_comments), "", "", GRAY, () -> app.navigate(() -> comments(id)));
            if (app.canWrite() && !entry.optBoolean("locked")) {
                boolean canEditText = "page".equals(value(entry, "kind"));
                design.headerAction("edit", string(canEditText ? R.string.ui_edit_text : R.string.ui_title), false,
                        () -> app.navigate(() -> edit(route, entry, canEditText, true)));
            }
        });
    }

    private void edit(String route, JSONObject entry, boolean canEditText, boolean wiki) {
        LinearLayout page = app.page(string(canEditText ? R.string.ui_edit_text : R.string.ui_title), true, null, false);
        String oldTitle = value(entry, "title");
        String original = value(entry, "body_html");
        String oldBody = plain(original);
        boolean plainBody = original.isEmpty() || original.equals(html(oldBody));
        LinearLayout form = design.form(page);
        EditText title = ui.field(form, string(R.string.ui_title), oldTitle);
        EditText body = canEditText ? bodyField(form, string(plainBody ? R.string.ui_text : R.string.ui_append_a_paragraph)) : null;
        if (body != null && plainBody) body.setText(oldBody);
        design.footer(string(R.string.ui_save_changes), "check", () -> {
            String nextTitle = text(title);
            if (nextTitle.isEmpty()) {
                title.setError(string(R.string.ui_enter_a_title));
                return;
            }
            String nextBody = body == null ? "" : text(body);
            boolean changedTitle = !nextTitle.equals(oldTitle);
            boolean changedBody = body != null && (plainBody ? !nextBody.equals(oldBody) : !nextBody.isEmpty());
            if (!changedTitle && !changedBody) {
                app.goBack();
                return;
            }
            ui.change(page, () -> {
                JSONObject request = new JSONObject();
                if (changedTitle) request.put("title", nextTitle);
                if (changedBody) request.put("body_html", plainBody ? (nextBody.isEmpty() ? "" : html(nextBody)) : original + html(nextBody));
                if (wiki) request.put("version", entry.optInt("version", 1));
                return app.api.patch(route, request);
            }, app::goBack);
        });
    }

    private void renderCanvas(LinearLayout page, JSONObject canvas) {
        JSONArray cards = array(canvas, "nodes");
        LinearLayout list = design.group(page, "");
        if (cards.length() == 0) design.empty(list, "space", string(R.string.ui_no_canvas_cards), null, null);
        for (int i = 0; i < cards.length(); i++) {
            JSONObject card = cards.optJSONObject(i);
            String title = first(value(card, "title"), value(card, "name"), value(card, "label"));
            String detail = first(plain(value(card, "html")), value(card, "description"), value(card, "url"));
            String linkedPage = value(card, "page_id");
            if (!linkedPage.isEmpty()) {
                design.item(list, "pages", VIOLET, first(title, string(R.string.ui_linked_page)), detail, "", GRAY,
                        () -> app.navigate(() -> wikiPage(linkedPage)));
            } else if (!title.isEmpty() || !detail.isEmpty()) {
                design.item(list, "note", GRAY, first(title, detail), title.isEmpty() ? "" : detail, "", GRAY, null);
            }
        }
    }

    private void comments(String id) {
        String route = "/v1/wiki/pages/" + enc(id) + "/comments";
        LinearLayout page = app.page(string(R.string.ui_comments), true, () -> comments(id), false);
        ui.rows(page, route, string(R.string.ui_no_comments_yet), thread -> {
            JSONArray comments = array(thread, "comments");
            if (comments.length() == 0) return;
            LinearLayout discussion = design.group(page, string(thread.isNull("resolved_at") ? R.string.ui_discussion : R.string.ui_resolved_discussion));
            for (int i = 0; i < comments.length(); i++) {
                JSONObject reply = comments.optJSONObject(i);
                String name = first(value(object(reply, "user"), "name"),
                        value(object(reply, "author"), "name"), string(R.string.ui_member));
                design.comment(discussion, name, date(value(reply, "created_at")), plain(value(reply, "body_html")));
            }
        });
        if (app.canWrite()) {
            LinearLayout footer = app.pageFooter();
            footer.setPaddingRelative(app.dp(16), app.dp(8), app.dp(16), app.dp(2));
            EditText comment = bodyField(footer, string(R.string.ui_new_comment));
            comment.setMinLines(1);
            comment.setMaxLines(4);
            design.action(footer, string(R.string.ui_post_comment), "send", true, () -> {
                String content = text(comment);
                if (content.isEmpty()) return;
                ui.change(page, () -> app.api.post(route, data("body_html", html(content))), () -> comments(id));
            });
        }
    }

    private void trash(String area) {
        LinearLayout page = app.page(string(R.string.ui_trash), true, () -> trash(area));
        LinearLayout list = design.group(page, "");
        ui.rows(list, "/v1/wiki/trash?area=" + area, string(R.string.ui_the_trash_is_empty), item -> {
            String id = value(item, "id");
            String title = first(value(item, "title"), string(R.string.ui_untitled));
            boolean restore = app.canWrite() && !id.isEmpty();
            design.item(list, "pages", GRAY, title, "", restore ? string(R.string.ui_restore).trim() : "", BLUE, restore ? () ->
                    ui.change(page, () -> app.api.post("/v1/wiki/pages/" + enc(id) + "/restore", data()), () -> trash(area)) : null);
        });
    }

    private EditText bodyField(LinearLayout page, String label) {
        EditText edit = ui.field(page, label, "");
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edit.setMinLines(4);
        return edit;
    }

    private static String articleEndpoint(boolean changelog) {
        return changelog ? "/v1/changelog/entries" : "/v1/kb/articles";
    }

    private static String scope(JSONObject page) {
        if (page.optBoolean("private")) return string(R.string.ui_private);
        if (!value(page, "team_id").isEmpty()) return string(R.string.ui_team);
        return string(R.string.ui_workspace_2);
    }
}
