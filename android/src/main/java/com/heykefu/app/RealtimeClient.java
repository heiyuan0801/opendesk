package com.heykefu.app;

import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Owns one foreground Phoenix socket for the active account and workspace. */
final class RealtimeClient implements AutoCloseable {
    private final NativeApi api;
    private final BiConsumer<String, JSONObject> events;
    private final ScheduledExecutorService queue = Executors.newSingleThreadScheduledExecutor();
    private final Set<String> topics = new HashSet<>();
    private NativeApi.Scope scope;
    private WebSocket socket;
    private ScheduledFuture<?> timer;
    private int attempt;
    private long ref;
    private boolean open;
    private boolean closed;
    private String pendingHeartbeat;

    RealtimeClient(NativeApi api, BiConsumer<String, JSONObject> events) {
        this.api = api;
        this.events = events;
    }

    void start(NativeApi.Scope scope) {
        queue.execute(() -> {
            if (scope.equals(this.scope) || closed) return;
            disconnect();
            this.scope = scope;
            attempt = 0;
            connect();
        });
    }

    void stop() { queue.execute(this::disconnect); }

    @Override public void close() {
        queue.execute(() -> {
            closed = true;
            disconnect();
            queue.shutdown();
        });
    }

    private void connect() {
        NativeApi.Scope current = scope;
        if (current == null || !api.current(current) || current.workspace().isEmpty() || current.account().isEmpty()) return;
        try {
            JSONObject result = api.scoped(current, () -> api.post("/v1/realtime/token", new JSONObject()));
            String token = result.optString("token", "");
            if (token.isEmpty()) throw new IllegalStateException("Missing realtime token");
            // Same-instance gateway only. Never send a session's token to another origin.
            String gateway = api.origin().replaceFirst("^https:", "wss:").replaceFirst("^http:", "ws:");
            Request request = new Request.Builder().url(gateway + "/socket/websocket?vsn=2.0.0")
                .header("Origin", api.origin())
                .header("Sec-WebSocket-Protocol", NativeApi.socketProtocols(token)).build();
            socket = api.http.newWebSocket(request, new WebSocketListener() {
                @Override public void onOpen(WebSocket ws, Response response) { post(() -> opened(ws, current, token)); }
                @Override public void onMessage(WebSocket ws, String text) { post(() -> receive(ws, text)); }
                @Override public void onClosed(WebSocket ws, int code, String reason) { post(() -> lost(ws)); }
                @Override public void onFailure(WebSocket ws, Throwable error, Response response) { post(() -> lost(ws)); }
            });
        } catch (Exception error) {
            if (api.current(current)) retry();
        }
    }

    private void opened(WebSocket ws, NativeApi.Scope current, String token) {
        if (socket != ws || !api.current(current)) return;
        open = true;
        pendingHeartbeat = null;
        boolean reconnected = attempt > 0;
        attempt = 0;
        join("workspace:" + current.workspace());
        join("user:" + current.account());
        joinTeams(token, current.workspace());
        timer = queue.scheduleWithFixedDelay(this::heartbeat, 25, 25, TimeUnit.SECONDS);
        if (reconnected) events.accept("resync", new JSONObject());
    }

    private void join(String topic) {
        if (!topics.add(topic)) return;
        String id = Long.toString(++ref);
        send(id, id, topic, "phx_join");
    }

    private void joinTeams(String token, String workspace) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) return;
        try {
            // These claims select subscriptions. The gateway independently verifies access at join time.
            byte[] decoded = Base64.decode(parts[1], Base64.URL_SAFE | Base64.NO_WRAP);
            JSONObject claims = new JSONObject(new String(decoded, StandardCharsets.UTF_8));
            JSONArray teams = claims.optJSONArray("teams");
            if (teams == null) return;
            for (int i = 0; i < teams.length(); i++) {
                String id = teams.optString(i);
                if (id.length() == 36) join("team:" + workspace + ":" + UUID.fromString(id));
            }
        } catch (IllegalArgumentException | JSONException ignored) {
            // A malformed claim leaves the ordinary workspace and user subscriptions active.
        }
    }

    private void heartbeat() {
        if (pendingHeartbeat != null) {
            lost(socket);
            return;
        }
        pendingHeartbeat = Long.toString(++ref);
        if (!send(null, pendingHeartbeat, "phoenix", "heartbeat")) lost(socket);
    }

    private boolean send(String joinRef, String id, String topic, String event) {
        return socket != null && socket.send(new JSONArray().put(joinRef == null ? JSONObject.NULL : joinRef)
            .put(id).put(topic).put(event).put(new JSONObject()).toString());
    }

    private void receive(WebSocket ws, String text) {
        NativeApi.Scope current = scope;
        if (ws != socket || current == null || !api.current(current) || text.length() > 4 << 20) return;
        try {
            JSONArray frame = new JSONArray(text);
            if (frame.length() != 5) return;
            String topic = frame.optString(2, "");
            String event = frame.optString(3, "");
            if ("phx_reply".equals(event) && "phoenix".equals(topic) && frame.optString(1).equals(pendingHeartbeat)) {
                pendingHeartbeat = null;
                return;
            }
            if (!topics.contains(topic)) return;
            if (event.equals("phx_error") || event.equals("phx_close")) {
                lost(ws);
                return;
            }
            if (!event.equals("event")) return;
            JSONObject envelope = frame.optJSONObject(4);
            if (envelope != null) events.accept(envelope.optString("type", ""), envelope);
        } catch (JSONException ignored) {
            // An unrecognized frame does not change the current view.
        }
    }

    private void lost(WebSocket ws) {
        if (socket != ws || scope == null) return;
        stopSocket();
        retry();
    }

    private void retry() {
        if (closed || scope == null || !api.current(scope)) return;
        if (timer != null) timer.cancel(false);
        int seconds = 1 << Math.min(attempt++, 5);
        timer = queue.schedule(this::connect, seconds, TimeUnit.SECONDS);
    }

    private void disconnect() {
        stopSocket();
        scope = null;
    }

    private void stopSocket() {
        if (timer != null) timer.cancel(false);
        timer = null;
        WebSocket old = socket;
        socket = null;
        topics.clear();
        if (old != null) {
            if (open) old.close(1000, null);
            else old.cancel();
        }
        open = false;
        pendingHeartbeat = null;
    }

    private void post(Runnable work) {
        try { queue.execute(work); }
        catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }
}
