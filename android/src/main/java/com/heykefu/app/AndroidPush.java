package com.heykefu.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** FCM registration and alerts belong to the active Android session. */
final class AndroidPush {
    private static final String CHANNEL = "workspace_updates";
    private static final String OPEN = "com.heykefu.app.OPEN_NOTIFICATION";
    private static final int ALERT_ID = 1;
    private static final long CHECK_INTERVAL = TimeUnit.MINUTES.toMillis(15);
    private static final long RETRY_INTERVAL = TimeUnit.SECONDS.toMillis(30);
    private static final Pattern ID = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    record Destination(String account, String workspace, String ticket) { }
    private record Binding(String account, String device, String server) { }

    private final HeyKefuApplication app;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService registration = Executors.newSingleThreadExecutor();
    private String checkedAccount = "";
    private long nextCheck;
    private int status = R.string.android_push_checking;
    private WeakReference<TextView> statusView = new WeakReference<>(null);

    AndroidPush(HeyKefuApplication app) {
        this.app = app;
        prefs = app.getSharedPreferences("android_push", 0);
    }

    void restore() {
        if (permissionEnabled() && !binding().device().isEmpty()) {
            try {
                configure(new JSONObject(prefs.getString("options", "{}")));
            } catch (JSONException | IllegalArgumentException | IllegalStateException ignored) {
                clearBinding();
            }
        }
    }

    void bindStatus(TextView view) {
        statusView = new WeakReference<>(view);
        renderStatus();
    }

    void refresh(NativeApi api, boolean force) {
        String account = api.userId();
        Binding current = binding();
        if (!current.account().isEmpty() && !current.account().equals(account)) clearBinding();
        if (!api.hasSession() || !permissionEnabled()) {
            // The Android setting itself decides whether any alert can appear.
            updateStatus(R.string.android_push_permission);
            registration.execute(() -> {
                if (!api.hasSession() || !permissionEnabled()) setAutoInit(false);
            });
            return;
        }
        NativeApi.Scope scope = api.scope();
        synchronized (this) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (!force && scope.account().equals(checkedAccount) && now < nextCheck) return;
            checkedAccount = scope.account();
            nextCheck = now + RETRY_INTERVAL;
        }
        if (!registeredFor(account)) updateStatus(R.string.android_push_checking);
        registration.execute(() -> {
            int result;
            try {
                // Device registration is account-wide, regardless of the selected workspace.
                NativeApi.Scope accountScope = new NativeApi.Scope(scope.generation(), scope.account(), "");
                result = api.scoped(accountScope, () -> register(api, accountScope, force));
                if (!api.current(scope)) return;
                synchronized (this) {
                    nextCheck = android.os.SystemClock.elapsedRealtime() + CHECK_INTERVAL;
                }
            } catch (CancellationException changed) {
                retryChangedScope(api, scope);
                return;
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception unavailable) {
                result = registeredFor(scope.account()) ? R.string.android_push_active : R.string.android_push_failed;
            }
            if (api.current(scope)) updateStatus(result);
            else retryChangedScope(api, scope);
        });
    }

    private void retryChangedScope(NativeApi api, NativeApi.Scope previous) {
        // Selecting a workspace can race the account-wide request during startup.
        if (api.hasSession() && previous.account().equals(api.userId())) refresh(api, true);
    }

    private int register(NativeApi api, NativeApi.Scope scope, boolean force) throws Exception {
        JSONObject nativeConfig = api.get("/v1/auth/config").optJSONObject("native");
        JSONObject config = nativeConfig == null ? null : nativeConfig.optJSONObject("android_push");
        JSONObject options = optionsForPackage(config);
        if (!api.current(scope)) throw new CancellationException();
        if (options == null) {
            clearBinding();
            setAutoInit(false);
            return R.string.android_push_unavailable;
        }
        String token = Tasks.await(configure(options).getToken(), 15, TimeUnit.SECONDS);
        if (token == null || token.isEmpty()) return R.string.android_push_failed;
        String fingerprint = android.util.Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)), android.util.Base64.NO_WRAP);
        if (!permissionEnabled() || !api.current(scope)) throw new CancellationException();
        if (!force && registeredFor(scope.account()) && fingerprint.equals(prefs.getString("fingerprint", "")) &&
                System.currentTimeMillis() - prefs.getLong("registered_at", 0) < TimeUnit.DAYS.toMillis(1)) {
            return R.string.android_push_active;
        }
        JSONObject device = api.post("/v1/me/devices", NativeApi.data("platform", "android", "token", token,
            "environment", "production", "name", Build.MODEL, "app_version", BuildConfig.VERSION_NAME));
        String id = device.optString("id");
        if (!validId(id) || !device.optBoolean("current")) return R.string.android_push_failed;
        if (!api.current(scope)) throw new CancellationException();
        synchronized (this) {
            prefs.edit().putString("account", scope.account()).putString("device", id)
                .putString("server", options.getString("server")).putString("options", options.toString())
                .putString("fingerprint", fingerprint).putLong("registered_at", System.currentTimeMillis()).apply();
        }
        return R.string.android_push_active;
    }

    private JSONObject optionsForPackage(JSONObject config) throws JSONException {
        if (config == null || config.optString("server").isEmpty()) return null;
        JSONArray entries = config.optJSONArray("apps");
        if (entries == null) return null;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null && app.getPackageName().equals(entry.optString("package_name"))) {
                return new JSONObject(entry.toString()).put("server", config.getString("server"));
            }
        }
        return null;
    }

    private synchronized FirebaseMessaging configure(JSONObject options) throws JSONException {
        FirebaseOptions desired = new FirebaseOptions.Builder()
            .setApplicationId(options.getString("app_id")).setApiKey(options.getString("api_key"))
            .setProjectId(options.getString("project_id")).setGcmSenderId(options.getString("sender_id")).build();
        FirebaseApp existing = defaultFirebase();
        if (existing != null && !existing.getOptions().equals(desired)) {
            clearBinding();
            existing.delete();
            existing = null;
        }
        if (existing == null) FirebaseApp.initializeApp(app, desired);
        FirebaseMessaging messaging = FirebaseMessaging.getInstance();
        if (!messaging.isAutoInitEnabled()) messaging.setAutoInitEnabled(true);
        return messaging;
    }

    private static FirebaseApp defaultFirebase() {
        try {
            return FirebaseApp.getInstance();
        } catch (IllegalStateException notInitialized) {
            return null;
        }
    }

    private synchronized void setAutoInit(boolean enabled) {
        if (defaultFirebase() != null) FirebaseMessaging.getInstance().setAutoInitEnabled(enabled);
    }

    boolean permissionEnabled() {
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    boolean registeredFor(String account) {
        Binding current = binding();
        return !current.device().isEmpty() && current.account().equals(account);
    }

    void resetSession() {
        clearBinding();
        synchronized (this) {
            nextCheck = 0;
        }
    }

    private synchronized void clearBinding() {
        prefs.edit().remove("account").remove("device").remove("server").remove("options")
            .remove("fingerprint").remove("registered_at").apply();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager != null) manager.cancelAll();
    }

    private synchronized Binding binding() {
        return new Binding(prefs.getString("account", ""), prefs.getString("device", ""), prefs.getString("server", ""));
    }

    private void updateStatus(int resource) {
        main.post(() -> {
            status = resource;
            renderStatus();
        });
    }

    private void renderStatus() {
        TextView view = statusView.get();
        if (view != null) view.setText(permissionEnabled() ? status : R.string.android_push_permission);
    }

    void tokenChanged() {
        try {
            refresh(app.api(), true);
        } catch (IOException ignored) {
            // A locked or cleared local sign-in cannot register a device.
        }
    }

    void receive(Map<String, String> data) {
        Binding current = binding();
        if (current.device().isEmpty() || !current.device().equals(data.get("device_id")) ||
                !current.server().equals(data.get("server")) || !permissionEnabled()) return;
        try {
            NativeApi api = app.api();
            if (!api.hasSession() || !current.account().equals(api.userId())) return;
            if ("badge".equals(data.get("kind"))) {
                NotificationManager manager = app.getSystemService(NotificationManager.class);
                if (manager != null && "0".equals(data.get("badge"))) manager.cancelAll();
                return;
            }
            String id = data.get("notification_id");
            String workspace = data.get("workspace_id");
            if (!"alert".equals(data.get("kind")) || !validId(id) || !validId(workspace)) return;
            display(id, new Destination(current.account(), workspace, safeId(data.get("ticket_id"))),
                current.device(), data.get("type"), badge(data.get("badge")));
        } catch (IOException ignored) {
            // The current sign-in cannot be opened on the device.
        }
    }

    void realtime(NativeApi api, JSONObject envelope) {
        if (registeredFor(api.userId()) || !permissionEnabled()) return;
        JSONObject data = envelope.optJSONObject("data");
        JSONObject notice = data == null ? null : data.optJSONObject("notification");
        if (notice == null || !validId(notice.optString("id")) || !validId(api.workspaceId())) return;
        JSONObject ticket = notice.optJSONObject("ticket");
        display(notice.optString("id"), new Destination(api.userId(), api.workspaceId(),
            ticket == null ? "" : safeId(ticket.optString("id"))), "", notice.optString("type"), 0);
    }

    private void display(String id, Destination target, String device, String type, int badge) {
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
            app.getString(R.string.ui_workspace_notifications), NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(app, MainActivity.class).setAction(OPEN)
            .setData(Uri.parse("heykefu-notification://open/" + id))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("account", target.account()).putExtra("workspace", target.workspace())
            .putExtra("ticket", target.ticket()).putExtra("device", device);
        PendingIntent tap = PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(id, ALERT_ID, new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(app.getString(R.string.app_name)).setContentText(app.getString(alertText(type)))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(tap).setNumber(badge)
            .setOnlyAlertOnce(true).setAutoCancel(true).build());
    }

    Destination destination(Intent intent, NativeApi api) {
        if (intent == null || !OPEN.equals(intent.getAction())) return null;
        intent.setAction(null);
        intent.setData(null);
        String account = intent.getStringExtra("account");
        String workspace = intent.getStringExtra("workspace");
        String device = intent.getStringExtra("device");
        if (!api.hasSession() || !api.userId().equals(account) || !validId(workspace) ||
                (device != null && !device.isEmpty() && !binding().device().equals(device))) return null;
        return new Destination(account, workspace, safeId(intent.getStringExtra("ticket")));
    }

    private static int alertText(String type) {
        return switch (type == null ? "" : type) {
            case "assigned" -> R.string.ui_a_ticket_was_assigned_to_you;
            case "customer_replied" -> R.string.ui_the_customer_replied;
            case "new_ticket" -> R.string.ui_a_new_ticket_came_in;
            case "mentioned" -> R.string.ui_you_were_mentioned;
            default -> R.string.ui_you_have_a_new_notification;
        };
    }

    private static boolean validId(String value) { return value != null && ID.matcher(value).matches(); }
    private static String safeId(String value) { return validId(value) ? value : ""; }

    private static int badge(String value) {
        try {
            return Math.max(0, Math.min(1_000_000, Integer.parseInt(value)));
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }
}
