package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Call;

/**
 * Dedicated SSE streaming engine for Ollie (/v1/assistant/sessions/{id}/messages and
 * /v1/assistant/actions/{id}/decision). Runs off MainActivity's single-thread executor,
 * enforces workspace scope, prevents duplicate sends, and supports immediate cancellation.
 */
final class AssistantStream {
    interface Listener {
        void onStateChanged(boolean textDeltaOnly);
        void onRunFinished(AssistantState.Outcome outcome, boolean hasApproval);
        void onApprovalArrived();
        void onSessionsChanged();
    }

    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ollie-sse");
        t.setDaemon(true);
        return t;
    });

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger runToken = new AtomicInteger();
    private final AtomicReference<Call> activeCall = new AtomicReference<>();
    private volatile Listener listener;

    void setListener(Listener listener) {
        this.listener = listener;
    }

    void cancel() {
        runToken.incrementAndGet();
        Call call = activeCall.getAndSet(null);
        if (call != null) call.cancel();
    }

    void send(NativeApi api, AssistantState state, String rawPrompt, JSONObject pageContext) {
        String trimmed = trimToCodePoints(rawPrompt == null ? "" : rawPrompt.trim(), 8000);
        if (trimmed.isEmpty() || state.running || state.loading || state.deciding) return;

        // A new message expires any waiting proposal on the server.
        state.approval = null;
        state.turns.add(new AssistantState.Turn(true, trimmed));
        state.turns.add(new AssistantState.Turn(false, ""));

        int token = beginRun(state, false);
        NativeApi.Scope scope = api.scope();
        String existingSessionId = state.session == null ? "" : state.session.id;

        notifyChange(false);

        POOL.execute(() -> {
            boolean failed = false;
            try {
                String sessionId = existingSessionId;
                if (sessionId.isEmpty()) {
                    JSONObject created = api.scoped(scope, () -> api.post("/v1/assistant/sessions", data()));
                    if (!isActive(api, scope, token)) return;
                    AssistantState.Session sess = AssistantState.Session.fromJson(created);
                    if (sess == null || sess.id.isEmpty()) {
                        throw new IOException(string(R.string.assistant_could_not_start_session));
                    }
                    sessionId = sess.id;
                    final AssistantState.Session createdSess = sess;
                    main.post(() -> {
                        if (!isActive(api, scope, token)) return;
                        state.session = createdSess;
                        upsertHistorySession(state, createdSess);
                        notifySessionsChanged();
                        notifyChange(false);
                    });
                }

                JSONObject body = data("text", trimmed);
                if (pageContext != null && pageContext.length() > 0) body.put("context", pageContext);
                String path = "/v1/assistant/sessions/" + enc(sessionId) + "/messages";
                api.streamPost(path, body, scope,
                        call -> registerCall(token, call),
                        (event, payload) -> handleEvent(api, scope, token, state, event, payload));
            } catch (CancellationException ignored) {
                return;
            } catch (Exception err) {
                if (!isActive(api, scope, token) || isCancelException(err)) return;
                failed = true;
                String msg = userMessage(err);
                main.post(() -> {
                    if (!isActive(api, scope, token)) return;
                    failLastTurn(state, msg);
                });
            } finally {
                clearCallIfToken(token);
            }

            final boolean runFailed = failed;
            main.post(() -> finishRun(api, scope, token, state, runFailed));
        });
    }

    void retry(NativeApi api, AssistantState state, JSONObject pageContext) {
        if (state.running || state.loading || state.deciding) return;
        int failedIdx = -1;
        for (int i = state.turns.size() - 1; i >= 0; i--) {
            if (state.turns.get(i).error != null) {
                failedIdx = i;
                break;
            }
        }
        if (failedIdx < 0) return;
        String question = null;
        int removeFrom = failedIdx;
        for (int i = failedIdx - 1; i >= 0; i--) {
            if (state.turns.get(i).user) {
                question = state.turns.get(i).text;
                removeFrom = i;
                break;
            }
        }
        while (state.turns.size() > removeFrom) {
            state.turns.remove(state.turns.size() - 1);
        }
        if (question != null && !question.isEmpty()) {
            send(api, state, question, pageContext);
        } else {
            notifyChange(false);
        }
    }

    void decide(NativeApi api, AssistantState state, boolean approve) {
        AssistantState.Approval pending = state.approval;
        if (pending == null || state.running || state.deciding) return;

        state.approval = null;
        AssistantState.Turn turn = ensureAssistantTurn(state);
        AssistantState.Block decisionBlock = AssistantState.Block.decision(new AssistantState.Decision(pending, approve));
        int insertAt = -1;
        for (int i = turn.blocks.size() - 1; i >= 0; i--) {
            AssistantState.Step st = turn.blocks.get(i).step;
            if (st != null && pending.actionId.equals(st.actionId)) {
                insertAt = i + 1;
                break;
            }
        }
        if (insertAt >= 0) turn.blocks.add(insertAt, decisionBlock);
        else turn.blocks.add(decisionBlock);

        int token = beginRun(state, true);
        NativeApi.Scope scope = api.scope();
        notifyChange(false);

        POOL.execute(() -> {
            boolean failed = false;
            try {
                String path = "/v1/assistant/actions/" + enc(pending.actionId) + "/decision";
                JSONObject body = data("decision", approve ? "approve" : "deny", "token", pending.token);
                api.streamPost(path, body, scope,
                        call -> registerCall(token, call),
                        (event, payload) -> handleEvent(api, scope, token, state, event, payload));
            } catch (CancellationException ignored) {
                return;
            } catch (Exception err) {
                if (!isActive(api, scope, token) || isCancelException(err)) return;
                failed = true;
                String msg = userMessage(err);
                main.post(() -> {
                    if (!isActive(api, scope, token)) return;
                    failLastTurn(state, msg);
                });
            } finally {
                clearCallIfToken(token);
            }

            final boolean runFailed = failed;
            main.post(() -> finishRun(api, scope, token, state, runFailed));
        });
    }

    void stop(AssistantState state) {
        if (!state.running) return;
        cancel();
        state.running = false;
        state.deciding = false;
        if (!state.turns.isEmpty()) {
            AssistantState.Turn last = state.turns.get(state.turns.size() - 1);
            if (!last.user && last.blocks.isEmpty() && last.error == null) {
                state.turns.remove(state.turns.size() - 1);
            }
        }
        notifyChange(false);
    }

    private int beginRun(AssistantState state, boolean deciding) {
        cancel();
        int token = runToken.incrementAndGet();
        state.running = true;
        state.deciding = deciding;
        state.outcome = AssistantState.Outcome.NONE;
        return token;
    }

    private void registerCall(int token, Call call) {
        if (runToken.get() != token) {
            call.cancel();
            return;
        }
        Call prev = activeCall.getAndSet(call);
        if (prev != null && prev != call) prev.cancel();
        if (runToken.get() != token) {
            activeCall.compareAndSet(call, null);
            call.cancel();
        }
    }

    private void clearCallIfToken(int token) {
        if (runToken.get() == token) activeCall.set(null);
    }

    private boolean isActive(NativeApi api, NativeApi.Scope scope, int token) {
        return runToken.get() == token && api.current(scope);
    }

    private void handleEvent(NativeApi api, NativeApi.Scope scope, int token,
                             AssistantState state, String event, String payload) {
        if (!isActive(api, scope, token)) return;
        JSONObject json;
        try {
            json = new JSONObject(payload);
        } catch (JSONException ignored) {
            return;
        }
        main.post(() -> {
            if (!isActive(api, scope, token)) return;
            switch (event) {
                case "session" -> {
                    AssistantState.Session sess = AssistantState.Session.fromJson(json);
                    if (sess != null) {
                        state.session = sess;
                        upsertHistorySession(state, sess);
                        notifySessionsChanged();
                        notifyChange(false);
                    }
                }
                case "text" -> {
                    String delta = json.optString("text", "");
                    if (delta.isEmpty()) return;
                    AssistantState.Turn turn = ensureAssistantTurn(state);
                    if (!turn.blocks.isEmpty()) {
                        AssistantState.Block last = turn.blocks.get(turn.blocks.size() - 1);
                        if (last.kind == AssistantState.Block.Kind.TEXT) {
                            last.text = (last.text == null ? "" : last.text) + delta;
                            notifyChange(true);
                            return;
                        }
                    }
                    turn.blocks.add(AssistantState.Block.text(delta));
                    notifyChange(false);
                }
                case "tool" -> {
                    AssistantState.Step step = AssistantState.Step.fromJson(json);
                    if (step == null) return;
                    AssistantState.Turn turn = ensureAssistantTurn(state);
                    for (int i = 0; i < turn.blocks.size(); i++) {
                        AssistantState.Block b = turn.blocks.get(i);
                        if (b.kind == AssistantState.Block.Kind.STEP && step.id.equals(b.id)) {
                            b.step = step;
                            notifyChange(false);
                            return;
                        }
                    }
                    turn.blocks.add(AssistantState.Block.step(step));
                    notifyChange(false);
                }
                case "approval" -> {
                    AssistantState.Approval approval = AssistantState.Approval.fromJson(json);
                    if (approval != null) {
                        state.approval = approval;
                        notifyApprovalArrived();
                        notifyChange(false);
                    }
                }
                case "error" -> {
                    int status = json.optInt("status", 500);
                    String code = json.optString("code", "request_failed");
                    String msg = AndroidStrings.problem(status, code, json);
                    failLastTurn(state, msg);
                    notifyChange(false);
                }
                case "result" -> {
                    AssistantState.Session sess = AssistantState.Session.fromJson(json.optJSONObject("session"));
                    if (sess != null) {
                        state.session = sess;
                        upsertHistorySession(state, sess);
                    }
                    AssistantState.Turn turn = ensureAssistantTurn(state);
                    turn.blocks.clear();
                    String text = json.isNull("text") ? "" : json.optString("text", "");
                    if (!text.isEmpty()) turn.blocks.add(AssistantState.Block.text(text));
                    JSONArray steps = json.optJSONArray("steps");
                    if (steps != null) {
                        for (int i = 0; i < steps.length(); i++) {
                            AssistantState.Step step = AssistantState.Step.fromJson(steps.optJSONObject(i));
                            if (step != null) turn.blocks.add(AssistantState.Block.step(step));
                        }
                    }
                    AssistantState.Approval approval = AssistantState.Approval.fromJson(json.optJSONObject("approval"));
                    state.approval = approval;
                    if (approval != null) notifyApprovalArrived();
                    notifyChange(false);
                }
                default -> { }
            }
        });
    }

    private void finishRun(NativeApi api, NativeApi.Scope scope, int token, AssistantState state, boolean runFailed) {
        if (!isActive(api, scope, token)) return;
        boolean failed = runFailed;
        if (!state.turns.isEmpty()) {
            AssistantState.Turn last = state.turns.get(state.turns.size() - 1);
            if (last.error != null) failed = true;
            if (!last.user && last.blocks.isEmpty() && last.error == null && state.approval == null) {
                state.turns.remove(state.turns.size() - 1);
            }
        }
        state.running = false;
        state.deciding = false;
        state.outcome = failed
                ? AssistantState.Outcome.FAILED
                : (state.approval == null ? AssistantState.Outcome.DONE : AssistantState.Outcome.NONE);
        notifySessionsChanged();
        notifyChange(false);
        Listener l = listener;
        if (l != null) l.onRunFinished(state.outcome, state.approval != null);
    }

    private static AssistantState.Turn ensureAssistantTurn(AssistantState state) {
        if (state.turns.isEmpty() || state.turns.get(state.turns.size() - 1).user) {
            state.turns.add(new AssistantState.Turn(false, ""));
        }
        return state.turns.get(state.turns.size() - 1);
    }

    private static void failLastTurn(AssistantState state, String message) {
        AssistantState.Turn turn = ensureAssistantTurn(state);
        turn.error = message == null || message.trim().isEmpty()
                ? string(R.string.ui_unable_to_complete_the_action_try_again)
                : message;
    }

    private static void upsertHistorySession(AssistantState state, AssistantState.Session sess) {
        if (sess == null || sess.id.isEmpty()) return;
        for (int i = 0; i < state.history.size(); i++) {
            if (sess.id.equals(state.history.get(i).id)) {
                state.history.set(i, sess);
                state.sortHistory();
                return;
            }
        }
        state.history.add(0, sess);
        state.sortHistory();
    }

    private void notifyChange(boolean textDeltaOnly) {
        Listener l = listener;
        if (l != null) l.onStateChanged(textDeltaOnly);
    }

    private void notifyApprovalArrived() {
        Listener l = listener;
        if (l != null) l.onApprovalArrived();
    }

    private void notifySessionsChanged() {
        Listener l = listener;
        if (l != null) l.onSessionsChanged();
    }

    private static boolean isCancelException(Exception err) {
        if (err instanceof CancellationException) return true;
        if (err instanceof InterruptedIOException && !(err instanceof SocketTimeoutException)) return true;
        String msg = err.getMessage();
        return err instanceof IOException && msg != null && "Canceled".equalsIgnoreCase(msg);
    }

    static String userMessage(Exception error) {
        if (error instanceof SocketTimeoutException || error instanceof UnknownHostException
                || error instanceof ConnectException) {
            return string(R.string.ui_unable_to_connect_to_heykefu_check_your_connection);
        }
        String msg = error.getMessage();
        return msg == null || msg.trim().isEmpty()
                ? string(R.string.ui_unable_to_complete_the_action_try_again)
                : msg;
    }

    private static String trimToCodePoints(String input, int maxCodePoints) {
        if (input.codePointCount(0, input.length()) <= maxCodePoints) return input;
        return input.substring(0, input.offsetByCodePoints(0, maxCodePoints));
    }
}
