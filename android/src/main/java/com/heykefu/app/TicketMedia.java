package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Native previews use the ticket's workspace permissions and keep temporary files in app storage. */
final class TicketMedia {
    private TicketMedia() {}

    static boolean photo(JSONObject file) {
        String mime = value(file, "content_type");
        return mime.startsWith("image/") && !mime.startsWith("image/svg");
    }

    static boolean video(JSONObject file) {
        return value(file, "content_type").startsWith("video/");
    }

    static String name(JSONObject file) {
        String filename = value(file, "filename");
        return filename.isEmpty() ? string(R.string.ui_attachment) : filename;
    }

    static String symbol(JSONObject file) {
        return photo(file) ? "photo" : video(file) ? "video" : "paperclip";
    }

    static Bitmap thumbnail(ContentResolver resolver, Uri uri) {
        try {
            BitmapFactory.Options size = new BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null) return null;
                BitmapFactory.decodeStream(input, null, size);
            }
            try (InputStream input = resolver.openInputStream(uri)) {
                return input == null ? null : BitmapFactory.decodeStream(input, null, sample(size, 256));
            }
        } catch (IOException | SecurityException unavailable) {
            return null;
        }
    }

    private static BitmapFactory.Options sample(BitmapFactory.Options size, int limit) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        int axis = Math.max(size.outWidth, size.outHeight);
        while (axis / options.inSampleSize > limit) options.inSampleSize *= 2;
        return options;
    }

    static View messageFile(MainActivity app, JSONObject file) {
        ShellTheme theme = app.theme();
        LinearLayout row = ShellViews.horizontal(app);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(app.dp(9), app.dp(8), app.dp(9), app.dp(8));
        row.setMinimumHeight(app.dp(45));
        row.setBackground(theme.ripple(theme.chrome, theme.line, 11));
        int kind = photo(file) ? R.string.ticket_media_photo : video(file) ? R.string.ticket_media_video : R.string.ui_attachment;
        ImageView icon = ShellViews.glyph(app, theme, symbol(file), theme.fg, 19);
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(app.dp(24), app.dp(24));
        iconSize.setMarginEnd(app.dp(8));
        row.addView(icon, iconSize);
        TextView title = ShellViews.singleLine(app, theme, name(file), 13, theme.fg, theme.medium);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(ShellViews.glyph(app, theme, "chevron", theme.fg3, 14), new LinearLayout.LayoutParams(app.dp(18), app.dp(18)));
        row.setContentDescription(name(file) + " · " + string(kind));
        row.setFocusable(true);
        row.setOnClickListener(view -> open(app, file));
        return row;
    }

    static void open(MainActivity app, JSONObject attachment) {
        boolean image = photo(attachment);
        if (!image && !video(attachment)) {
            TicketUi.openAttachment(app, attachment);
            return;
        }
        String id = value(attachment, "id");
        if (id.isEmpty()) return;
        FrameLayout frame = new FrameLayout(app);
        int height = Math.min(app.dp(420), app.getResources().getDisplayMetrics().heightPixels / 2);
        frame.setMinimumHeight(height);
        TextView status = new TextView(app);
        status.setText(string(R.string.ui_loading));
        status.setTextColor(app.mutedColor());
        status.setGravity(Gravity.CENTER);
        frame.addView(status, new FrameLayout.LayoutParams(-1, height));
        AlertDialog preview = new AlertDialog.Builder(app).setTitle(name(attachment)).setView(frame)
                .setPositiveButton(R.string.ui_close, null).create();
        AtomicBoolean closed = new AtomicBoolean();
        AtomicReference<File> temporary = new AtomicReference<>();
        VideoView player = image ? null : new VideoView(app);
        preview.setOnDismissListener(dialog -> {
            closed.set(true);
            if (player != null) player.stopPlayback();
            File cached = temporary.getAndSet(null);
            if (cached != null) cached.delete();
        });
        preview.show();
        app.load(() -> {
            File cached = File.createTempFile("ticket-media-", image ? ".image" : ".video", app.getCacheDir());
            temporary.set(cached);
            boolean retain = false;
            try {
                if (closed.get()) throw new CancellationException();
                app.api.readAttachment(id, cached);
                if (closed.get()) throw new CancellationException();
                if (image) {
                    BitmapFactory.Options size = new BitmapFactory.Options();
                    size.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(cached.getPath(), size);
                    Bitmap bitmap = BitmapFactory.decodeFile(cached.getPath(), sample(size, 1600));
                    if (bitmap == null) throw new IOException();
                    return new Preview(bitmap, null);
                }
                retain = true;
                return new Preview(null, cached);
            } finally {
                if (!retain || closed.get()) cached.delete();
            }
        }, result -> {
            if (!preview.isShowing()) return;
            if (image) {
                ImageView photo = new ImageView(app);
                photo.setContentDescription(name(attachment));
                photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                photo.setImageBitmap(result.image());
                frame.addView(photo, new FrameLayout.LayoutParams(-1, height));
                status.setVisibility(View.GONE);
                return;
            }
            frame.addView(player, 0, new FrameLayout.LayoutParams(-1, height, Gravity.CENTER));
            MediaController controls = new MediaController(app);
            controls.setAnchorView(player);
            player.setMediaController(controls);
            player.setOnPreparedListener(media -> {
                status.setVisibility(View.GONE);
                player.start();
            });
            player.setOnErrorListener((media, what, extra) -> {
                status.setText(string(R.string.ticket_media_preview_unavailable));
                status.setVisibility(View.VISIBLE);
                return true;
            });
            player.setVideoPath(result.path().getPath());
        }, unavailable -> {
            if (preview.isShowing()) status.setText(string(R.string.ticket_media_preview_unavailable));
        });
    }

    private record Preview(Bitmap image, File path) {}
}
