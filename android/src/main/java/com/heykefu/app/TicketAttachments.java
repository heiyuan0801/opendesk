package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;

import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

final class TicketAttachments {
    private static final int MAX_FILES = 20;

    private enum State { WAITING, UPLOADING, READY, FAILED }

    private static final class Entry {
        final Uri uri;
        State state = State.WAITING;
        JSONObject file;
        Bitmap thumbnail;
        String error;

        Entry(Uri uri) { this.uri = uri; }
    }

    private record Uploaded(JSONObject file, Bitmap thumbnail) {}

    private final MainActivity app;
    private final List<Entry> files = new ArrayList<>();
    private LinearLayout section;
    private View page;
    private Button media;
    private Button documents;
    private Runnable changed;
    private String workspace;
    private boolean enabled = true;

    TicketAttachments(MainActivity app) {
        this.app = app;
    }

    void show(LinearLayout parent, View owner, String workspaceId, Runnable changed) {
        page = owner;
        workspace = workspaceId;
        this.changed = changed;
        LinearLayout actions = ShellViews.horizontal(app);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        media = app.button(actions, string(R.string.ticket_media_photos_videos), () -> choose(true));
        documents = app.button(actions, string(R.string.ticket_media_files), () -> choose(false));
        LinearLayout.LayoutParams mediaSize = new LinearLayout.LayoutParams(0, -2, 1);
        mediaSize.setMarginEnd(app.dp(8));
        media.setLayoutParams(mediaSize);
        documents.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        section = ShellViews.vertical(app);
        parent.addView(section, new LinearLayout.LayoutParams(-1, -2));
        render();
    }

    private void choose(boolean mediaOnly) {
        if (!enabled || uploading()) return;
        app.chooseFiles(mediaOnly, selected -> {
            if (!TicketUi.active(app, page, workspace)) return;
            List<Uri> additions = new ArrayList<>();
            for (Uri uri : selected) {
                if (files.stream().noneMatch(entry -> entry.uri.equals(uri))) additions.add(uri);
            }
            if (files.size() + additions.size() > MAX_FILES) {
                app.message(string(R.string.ticket_media_limit, MAX_FILES));
                return;
            }
            for (Uri uri : additions) files.add(new Entry(uri));
            uploadNext();
        });
    }

    private void uploadNext() {
        if (!TicketUi.active(app, page, workspace)) return;
        Entry entry = files.stream().filter(file -> file.state == State.WAITING).findFirst().orElse(null);
        if (entry == null) {
            update();
            return;
        }
        entry.state = State.UPLOADING;
        update();
        app.load(() -> {
            JSONObject file = app.api.upload(entry.uri);
            if (value(file, "id").isEmpty()) {
                throw new IOException(string(R.string.ui_the_server_did_not_return_an_attachment));
            }
            Bitmap thumbnail = TicketMedia.photo(file) ? TicketMedia.thumbnail(app.getContentResolver(), entry.uri) : null;
            return new Uploaded(file, thumbnail);
        }, uploaded -> {
            entry.file = uploaded.file();
            entry.thumbnail = uploaded.thumbnail();
            entry.state = State.READY;
            uploadNext();
        }, error -> {
            entry.state = State.FAILED;
            String limit = string(R.string.ui_files_can_be_at_most_25_mb);
            entry.error = limit.equals(error.getMessage()) ? limit : string(R.string.ticket_media_upload_failed);
            if (error instanceof NativeApi.Error) TicketUi.report(app, error);
            uploadNext();
        });
    }

    private void update() {
        render();
        changed.run();
    }

    private void render() {
        if (section == null) return;
        boolean canChoose = enabled && !uploading() && files.size() < MAX_FILES;
        media.setEnabled(canChoose);
        documents.setEnabled(canChoose);
        section.removeAllViews();
        ShellTheme theme = app.theme();
        for (Entry entry : files) {
            boolean ready = entry.state == State.READY;
            boolean failed = entry.state == State.FAILED;
            String filename = TicketMedia.name(entry.file);
            LinearLayout row = ShellViews.horizontal(app);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(app.dp(8), app.dp(4), app.dp(4), app.dp(4));
            row.setMinimumHeight(app.dp(44));
            row.setBackground(theme.rounded(theme.surface, theme.line, 11));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = app.dp(6);
            section.addView(row, size);
            ImageView icon = ShellViews.glyph(app, theme, TicketMedia.symbol(entry.file), theme.fg3, 20);
            if (entry.thumbnail != null) {
                icon.setImageBitmap(entry.thumbnail);
                icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
                icon.setBackground(theme.rounded(theme.chrome, theme.line, 6));
                icon.setClipToOutline(true);
            }
            LinearLayout.LayoutParams imageSize = new LinearLayout.LayoutParams(app.dp(32), app.dp(32));
            imageSize.setMarginEnd(app.dp(8));
            row.addView(icon, imageSize);
            String title = ready ? filename : failed ? entry.error : string(R.string.ui_uploading);
            TextView name = ShellViews.singleLine(app, theme, title, 13, theme.fg, theme.medium);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (ready) {
                name.setOnClickListener(view -> TicketMedia.open(app, entry.file));
                name.setFocusable(true);
                icon.setOnClickListener(view -> TicketMedia.open(app, entry.file));
            }
            if (failed) {
                Button retry = app.button(row, string(R.string.ui_try_again), () -> {
                    entry.state = State.WAITING;
                    uploadNext();
                });
                retry.setEnabled(enabled && !uploading());
            }
            if (ready || failed) {
                ImageButton remove = app.iconButton(row, "close", string(R.string.ticket_media_remove, filename), () -> {
                    files.remove(entry);
                    update();
                });
                remove.setLayoutParams(new LinearLayout.LayoutParams(app.dp(40), app.dp(40)));
                remove.setEnabled(enabled);
            }
        }
    }

    JSONArray ids() {
        JSONArray ids = new JSONArray();
        for (Entry entry : files) if (entry.state == State.READY) ids.put(value(entry.file, "id"));
        return ids;
    }

    int count() { return files.size(); }

    boolean uploading() {
        return files.stream().anyMatch(entry -> entry.state == State.WAITING || entry.state == State.UPLOADING);
    }

    boolean blocked() {
        return uploading() || files.stream().anyMatch(entry -> entry.state == State.FAILED);
    }

    void enabled(boolean allowed) {
        if (enabled != allowed) {
            enabled = allowed;
            render();
        }
    }

    void clear() {
        files.clear();
        render();
    }
}
