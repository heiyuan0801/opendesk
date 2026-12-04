package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSink;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

final class NativeApi {
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_RESPONSE = 16 << 20;
    private static final int MAX_ATTACHMENT = 25 << 20;
    private static final int MAX_ACCOUNTS = 5;
    private static final String REFRESH_PATH = "/v1/auth/refresh";
    private final HttpUrl base = HttpUrl.get(BuildConfig.API_ORIGIN);
    private final SessionVault vault;
    private final Context context;
    private final ThreadLocal<Scope> requestScope = new ThreadLocal<>();
    private final Object refreshLock = new Object();
    final OkHttpClient http = new OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(45, TimeUnit.SECONDS)
        .build();
    private final OkHttpClient streamHttp = http.newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .build();
    private JSONObject state;
    private String active;
    private String workspace;
    private String access;
    private long expiry;
    private long generation;

    NativeApi(Context context) throws IOException {
        this.context = context.getApplicationContext();
        vault = new SessionVault(this.context);
        state = vault.read();
        active = state.optString("active", "");
        workspace = account().optString("workspace", "");
    }

    static final class Error extends IOException {
        final int status;
        final String code;

        Error(int status, String code, String detail) {
            super(detail);
            this.status = status;
            this.code = code;
        }
    }

    record Scope(long generation, String account, String workspace) {}

    synchronized Scope scope() { return new Scope(generation, active, workspace); }
    synchronized boolean current(Scope scope) { return generation == scope.generation(); }
    synchronized String userId() { return active; }
    synchronized String workspaceId() { return workspace; }
    synchronized boolean hasSession() { return !account().optString("refresh").isEmpty(); }
    String origin() { return BuildConfig.API_ORIGIN; }

    <T> T scoped(Scope scope, Callable<T> work) throws Exception {
        check(scope);
        Scope previous = requestScope.get();
        requestScope.set(scope);
        try {
            return work.call();
        } finally {
            if (previous == null) requestScope.remove();
            else requestScope.set(previous);
        }
    }

    synchronized List<JSONObject> accounts() {
        List<JSONObject> list = new ArrayList<>();
        JSONArray items = items();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) {
                list.add(data("id", item.optString("id"), "name", item.optString("name"), "email", item.optString("email")));
            }
        }
        return list;
    }

    synchronized void switchAccount(String id) throws IOException {
        if (id.equals(active) || find(id) == null) return;
        save(data("active", id, "accounts", items()));
        active = id;
        workspace = account().optString("workspace", "");
        access = null;
        generation++;
    }

    synchronized void setWorkspace(String id) throws IOException {
        if (Objects.equals(workspace, id) || active.isEmpty()) return;
        replace(data("id", active, "workspace", id, "refresh", account().optString("refresh"),
            "name", account().optString("name"), "email", account().optString("email")), active);
        workspace = id;
        generation++;
    }

    void adopt(JSONObject tokens) throws IOException {
        JSONObject user = tokens.optJSONObject("user");
        String accessToken = tokens.optString("access_token", "");
        String refreshToken = tokens.optString("refresh_token", "");
        if (user == null || user.optString("id").isEmpty() || accessToken.isEmpty() || refreshToken.isEmpty()) {
            throw new IOException(string(R.string.ui_sign_in_could_not_finish_this_server_needs));
        }
        String id = user.optString("id");
        Scope scope = callingScope();
        synchronized (refreshLock) {
            String oldRefresh;
            synchronized (this) {
                check(scope);
                JSONObject existing = find(id);
                if (existing == null && items().length() >= MAX_ACCOUNTS) {
                    throw new IOException(string(R.string.ui_this_device_can_hold_five_accounts_sign_out));
                }
                String remembered = existing == null ? "" : existing.optString("workspace", "");
                oldRefresh = existing == null ? "" : existing.optString("refresh", "");
                replace(data("id", id, "name", user.optString("name"), "email", user.optString("email"),
                    "workspace", remembered, "refresh", refreshToken), id);
                access = accessToken;
                expiry = expiry(tokens);
                active = id;
                workspace = remembered;
                generation++;
            }
            if (!oldRefresh.equals(refreshToken)) revokeRefresh(oldRefresh);
        }
    }

    void logout() throws IOException {
        Scope scope = callingScope();
        synchronized (refreshLock) {
            String refresh;
            synchronized (this) {
                check(scope);
                refresh = account().optString("refresh", "");
            }
            revokeRefresh(refresh);
            synchronized (this) {
                JSONObject previous = find(scope.account());
                if (previous != null && previous.optString("refresh").equals(refresh)) removeAccount(scope.account());
            }
        }
    }

    private void revokeRefresh(String refresh) {
        if (refresh.isEmpty()) return;
        try {
            Request request = baseRequest("/v1/auth/logout").post(json(data("refresh_token", refresh))).build();
            response(http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build(), request);
        } catch (IOException ignored) {
            // Clearing the local session is available when the server is offline.
        }
    }

    JSONObject get(String path) throws IOException { return call("GET", path, null); }
    JSONObject getInWorkspace(String path, String workspaceId) throws IOException {
        Scope current = callingScope();
        Scope scoped = new Scope(current.generation(), current.account(), workspaceId);
        try {
            return scoped(scoped, () -> get(path));
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(string(R.string.ui_the_workspace_request_failed), e);
        }
    }
    JSONObject post(String path, JSONObject body) throws IOException { return call("POST", path, json(body)); }
    JSONObject post(String path, JSONObject body, String idempotencyKey) throws IOException {
        return call("POST", path, json(body), idempotencyKey);
    }
    JSONObject patch(String path, JSONObject body) throws IOException { return call("PATCH", path, json(body)); }
    JSONObject put(String path, JSONObject body) throws IOException { return call("PUT", path, json(body)); }
    JSONObject delete(String path) throws IOException { return call("DELETE", path, null); }

    interface StreamListener {
        void onEvent(String event, String data);
    }

    /** Authenticated POST streaming text/event-stream (or single JSON fallback) scoped to the active workspace. */
    void streamPost(String path, JSONObject body, Scope scope, Consumer<Call> onCall, StreamListener listener)
            throws IOException {
        Scope target = scope == null ? callingScope() : scope;
        check(target);
        Request.Builder baseBuilder = baseRequest(path)
            .header("Accept", "text/event-stream")
            .post(json(body));
        if (!target.workspace().isEmpty()) {
            baseBuilder.header("OD-Workspace", target.workspace());
        }
        String accessToken = token(target, null);
        executeStream(target, baseBuilder, accessToken, onCall, listener, true);
    }

    private void executeStream(Scope scope, Request.Builder baseBuilder, String accessToken,
                               Consumer<Call> onCall, StreamListener listener, boolean allowRefresh)
            throws IOException {
        check(scope);
        Request request = baseBuilder.build().newBuilder()
            .header("Authorization", "Bearer " + accessToken)
            .build();
        Call call = streamHttp.newCall(request);
        if (onCall != null) onCall.accept(call);
        try (Response result = call.execute()) {
            if (!result.isSuccessful()) {
                String text = result.body() == null ? "" : limitedString(result.body());
                JSONObject problem;
                try { problem = new JSONObject(text); }
                catch (JSONException ignored) { problem = new JSONObject(); }
                String code = problem.optString("code", "request_failed");
                if (allowRefresh && result.code() == 401 && !"invalid_credentials".equals(code)) {
                    check(scope);
                    String refreshed = token(scope, accessToken);
                    executeStream(scope, baseBuilder, refreshed, onCall, listener, false);
                    return;
                }
                throw new Error(result.code(), code, AndroidStrings.problem(result.code(), code, problem));
            }
            ResponseBody body = result.body();
            if (body == null) return;
            String contentType = result.header("Content-Type", "");
            if (contentType != null && contentType.contains("application/json")) {
                String text = limitedString(body);
                check(scope);
                if (!text.trim().isEmpty()) listener.onEvent("result", text);
                return;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(body.byteStream(), StandardCharsets.UTF_8))) {
                String eventName = "message";
                StringBuilder data = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    check(scope);
                    if (line.isEmpty()) {
                        if (data.length() > 0) {
                            listener.onEvent(eventName, data.toString());
                            data.setLength(0);
                            eventName = "message";
                        }
                        continue;
                    }
                    if (line.startsWith(":")) continue;
                    if (line.startsWith("event:")) {
                        eventName = line.substring(6).trim();
                        if (eventName.isEmpty()) eventName = "message";
                    } else if (line.startsWith("data:")) {
                        String value = line.substring(5);
                        if (value.startsWith(" ")) value = value.substring(1);
                        if (data.length() > 0) data.append('\n');
                        if (data.length() + value.length() > MAX_RESPONSE) {
                            throw new IOException(string(R.string.ui_the_server_response_is_too_large));
                        }
                        data.append(value);
                    }
                }
                if (data.length() > 0) {
                    check(scope);
                    listener.onEvent(eventName, data.toString());
                }
            }
        }
    }

    JSONObject upload(Uri uri) throws IOException {
        if (!"content".equals(uri.getScheme())) throw new IOException(string(R.string.ui_choose_a_file_from_this_device));
        final var resolver = context.getContentResolver();
        String filename = "attachment";
        long length = -1;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                if (!cursor.isNull(0)) filename = cursor.getString(0);
                if (!cursor.isNull(1)) length = cursor.getLong(1);
            }
        }
        if (length > MAX_ATTACHMENT) throw new IOException(string(R.string.ui_files_can_be_at_most_25_mb));
        final long size = length;
        String mime = resolver.getType(uri);
        MediaType type = mime == null ? null : MediaType.parse(mime);
        RequestBody file = new RequestBody() {
            @Override public MediaType contentType() { return type; }
            @Override public long contentLength() { return size; }
            @Override public void writeTo(BufferedSink sink) throws IOException {
                try (InputStream stream = resolver.openInputStream(uri)) {
                    if (stream == null) throw new IOException(string(R.string.ui_could_not_read_the_attachment));
                    byte[] buffer = new byte[32 << 10];
                    int total = 0;
                    for (int n; (n = stream.read(buffer)) != -1;) {
                        total += n;
                        if (total > MAX_ATTACHMENT) throw new IOException(string(R.string.ui_files_can_be_at_most_25_mb));
                        sink.write(buffer, 0, n);
                    }
                }
            }
        };
        return call("POST", "/v1/attachments", new MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, file).build());
    }

    /** Reads the file through the workspace's authenticated API, including on object-storage deployments. */
    void readAttachment(String id, File destination) throws IOException {
        Scope scope = callingScope();
        check(scope);
        Request.Builder request = baseRequest("/v1/attachments/" + enc(id) + "?stream=1")
                .header("Accept", "*/*").header("OD-Workspace", scope.workspace()).get();
        String accessToken = token(scope, null);
        try (Response first = http.newCall(request.header("Authorization", "Bearer " + accessToken).build()).execute()) {
            if (first.code() != 401) {
                copyAttachment(first, destination, scope);
                return;
            }
        }
        try (Response next = http.newCall(request.header("Authorization", "Bearer " + token(scope, accessToken)).build()).execute()) {
            copyAttachment(next, destination, scope);
        }
    }

    private void copyAttachment(Response response, File destination, Scope scope) throws IOException {
        ResponseBody body = response.body();
        if (!response.isSuccessful() || body == null) {
            throw new Error(response.code(), "attachment_unavailable", string(R.string.ticket_media_preview_unavailable));
        }
        if (body.contentLength() > MAX_ATTACHMENT) {
            throw new IOException(string(R.string.ui_files_can_be_at_most_25_mb));
        }
        check(scope);
        try (InputStream input = body.byteStream(); FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[32 << 10];
            int total = 0;
            for (int count; (count = input.read(buffer)) != -1;) {
                total += count;
                if (total > MAX_ATTACHMENT) throw new IOException(string(R.string.ui_files_can_be_at_most_25_mb));
                output.write(buffer, 0, count);
            }
        }
        check(scope);
    }

    private JSONObject call(String method, String path, RequestBody body) throws IOException {
        return call(method, path, body, null);
    }

    private JSONObject call(String method, String path, RequestBody body, String idempotencyKey) throws IOException {
        Scope scope = callingScope();
        check(scope);
        Request.Builder request = baseRequest(path).method(method, body);
        if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey);
        if ((path.startsWith("/v1/auth/") && !path.equals("/v1/auth/email/resend")
                && !path.startsWith("/v1/auth/totp/")) || path.equals("/config.json")) {
            return response(http, request.build());
        }
        if (!scope.workspace().isEmpty() && !path.equals("/v1/me") && !path.equals("/v1/workspaces")) {
            request.header("OD-Workspace", scope.workspace());
        }
        String token = token(scope, null);
        try {
            return response(http, request.header("Authorization", "Bearer " + token).build());
        } catch (Error error) {
            if (error.status != 401 || error.code.equals("invalid_credentials")) throw error;
            check(scope);
            return response(http, request.header("Authorization", "Bearer " + token(scope, token)).build());
        }
    }

    private Request.Builder baseRequest(String path) throws IOException {
        if (!path.startsWith("/v1/") && !path.equals("/config.json")) throw new IOException(string(R.string.ui_the_api_address_is_invalid));
        HttpUrl url = base.resolve(path);
        if (url == null || !url.host().equals(base.host()) || url.port() != base.port() || !url.scheme().equals(base.scheme())
                || url.fragment() != null || (!url.encodedPath().startsWith("/v1/") && !path.equals("/config.json"))) {
            throw new IOException(string(R.string.ui_the_api_address_is_invalid));
        }
        return new Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "HeyKefu/" + BuildConfig.VERSION_NAME + " (Android; Mobile)")
            .header("OD-Client", "android/" + BuildConfig.VERSION_NAME);
    }

    private String token(Scope scope, String rejected) throws IOException {
        synchronized (refreshLock) {
            String refresh;
            synchronized (this) {
                check(scope);
                if (access != null && expiry > System.currentTimeMillis() && !access.equals(rejected)) return access;
                refresh = account().optString("refresh", "");
            }
            if (refresh.isEmpty()) throw new Error(401, "signed_out", string(R.string.ui_sign_in_first));
            JSONObject answer;
            try {
                answer = response(http, baseRequest(REFRESH_PATH).post(json(data("refresh_token", refresh))).build());
            } catch (Error error) {
                if (error.status == 401 || error.status == 403) {
                    synchronized (this) {
                        JSONObject previous = find(scope.account());
                        if (previous != null && previous.optString("refresh").equals(refresh)) removeAccount(scope.account());
                    }
                    throw new Error(401, "signed_out", string(R.string.ui_your_session_has_expired_sign_in_again));
                }
                throw error;
            }
            String next = answer.optString("refresh_token", "");
            String newAccess = answer.optString("access_token", "");
            if (next.isEmpty() || newAccess.isEmpty()) {
                throw new IOException(string(R.string.ui_the_server_did_not_return_a_valid_android));
            }
            synchronized (this) {
                // The rotation belongs to this account even when it changed workspace while we waited.
                // When an account switch happened, only store the token under its original account.
                JSONObject previous = find(scope.account());
                if (previous == null || !previous.optString("refresh").equals(refresh)) throw new CancellationException();
                replace(data("id", scope.account(), "name", previous.optString("name"), "email", previous.optString("email"),
                    "workspace", previous.optString("workspace"), "refresh", next), active);
                if (active.equals(scope.account())) {
                    access = newAccess;
                    expiry = expiry(answer);
                }
                check(scope);
                return newAccess;
            }
        }
    }

    private void removeAccount(String id) throws IOException {
        JSONArray keep = new JSONArray();
        JSONArray prior = items();
        for (int i = 0; i < prior.length(); i++) {
            JSONObject entry = prior.optJSONObject(i);
            if (entry != null && !entry.optString("id").equals(id)) keep.put(entry);
        }
        boolean wasActive = active.equals(id);
        save(data("active", wasActive ? "" : active, "accounts", keep));
        if (wasActive) {
            active = "";
            workspace = "";
            access = null;
            generation++;
        }
    }



    private static long expiry(JSONObject tokens) {
        return System.currentTimeMillis() + Math.max(tokens.optInt("expires_in", 900) - 30L, 10L) * 1000;
    }

    private Scope callingScope() {
        Scope scope = requestScope.get();
        return scope == null ? scope() : scope;
    }

    private void check(Scope scope) {
        if (!current(scope)) throw new CancellationException();
    }

    private JSONObject account() {
        JSONObject value = find(active);
        return value == null ? new JSONObject() : value;
    }

    private JSONObject find(String id) {
        JSONArray list = items();
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && item.optString("id").equals(id)) return item;
        }
        return null;
    }

    private JSONArray items() {
        JSONArray list = state.optJSONArray("accounts");
        return list == null ? new JSONArray() : list;
    }

    private void replace(JSONObject account, String newActive) throws IOException {
        JSONArray result = new JSONArray().put(account);
        JSONArray prior = items();
        for (int i = 0; i < prior.length(); i++) {
            JSONObject item = prior.optJSONObject(i);
            if (item != null && !item.optString("id").equals(account.optString("id"))) result.put(item);
        }
        save(data("active", newActive, "accounts", result));
    }

    private void save(JSONObject update) throws IOException {
        vault.save(update);
        state = update;
    }

    private static RequestBody json(JSONObject value) {
        return RequestBody.create(value == null ? "{}" : value.toString(), JSON);
    }

    private JSONObject response(OkHttpClient http, Request request) throws IOException {
        try (Response result = http.newCall(request).execute()) {
            String text = result.body() == null ? "" : limitedString(result.body());
            if (!result.isSuccessful()) {
                JSONObject problem;
                try { problem = new JSONObject(text); }
                catch (JSONException ignored) { problem = new JSONObject(); }
                String code = problem.optString("code", "request_failed");
                throw new Error(result.code(), code, AndroidStrings.problem(result.code(), code, problem));
            }
            if (text.trim().isEmpty()) return new JSONObject();
            try {
                Object value = new JSONTokener(text).nextValue();
                return value instanceof JSONObject object ? object : data("data", value);
            } catch (JSONException e) {
                throw new IOException(string(R.string.ui_the_server_response_could_not_be_read), e);
            }
        }
    }

    private String limitedString(ResponseBody body) throws IOException {
        try (InputStream stream = body.byteStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 << 10];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (bytes.size() + n > MAX_RESPONSE) {
                    throw new IOException(string(R.string.ui_the_server_response_is_too_large));
                }
                bytes.write(buffer, 0, n);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static JSONObject data(Object... pairs) {
        JSONObject result = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException impossible) {
            throw new IllegalArgumentException("Invalid JSON data", impossible);
        }
        return result;
    }

    static String enc(String value) { return Uri.encode(value); }

    static String socketProtocols(String token) {
        return "phoenix, base64url.bearer.phx." + Base64.encodeToString(token.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.NO_PADDING);
    }
}
