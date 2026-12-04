package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Persistent Ollie assistant state scoped per (account, workspace), matching iOS
 * AssistantHolder, AssistantStore, AssistantHistoryStore, AssistantTipsStore, and AssistantPrompts.
 */
final class AssistantState {
    enum Outcome { NONE, DONE, FAILED }
    enum Availability { UNKNOWN, AVAILABLE, AI_DISABLED, AI_OFF, ASSISTANT_OFF, FORBIDDEN, ERROR }

    static final class Session {
        String id;
        String title;
        String createdAt;
        String updatedAt;

        Session(String id, String title, String createdAt, String updatedAt) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.createdAt = createdAt == null ? "" : createdAt;
            this.updatedAt = updatedAt == null ? "" : updatedAt;
        }

        static Session fromJson(JSONObject obj) {
            if (obj == null) return null;
            String id = obj.optString("id", "").trim();
            if (id.isEmpty()) return null;
            return new Session(
                    id,
                    obj.isNull("title") ? "" : obj.optString("title", ""),
                    obj.isNull("created_at") ? "" : obj.optString("created_at", ""),
                    obj.isNull("updated_at") ? "" : obj.optString("updated_at", ""));
        }

        Instant sortInstant() {
            Instant u = parseInstant(updatedAt);
            if (u != null) return u;
            Instant c = parseInstant(createdAt);
            return c != null ? c : Instant.EPOCH;
        }

        String displayTitle() {
            String trimmed = title == null ? "" : title.trim();
            return trimmed.isEmpty() ? string(R.string.assistant_new_conversation) : trimmed;
        }
    }

    static final class Ref {
        final String kind;
        final String id;
        final String label;
        final Integer number;

        Ref(String kind, String id, String label, Integer number) {
            this.kind = kind == null ? "" : kind;
            this.id = id == null ? "" : id;
            this.label = label == null ? "" : label;
            this.number = number;
        }

        static Ref fromJson(JSONObject obj) {
            if (obj == null) return null;
            String kind = obj.optString("kind", "");
            String id = obj.optString("id", "");
            String label = obj.optString("label", "");
            Integer number = obj.has("number") && !obj.isNull("number") ? obj.optInt("number") : null;
            if (kind.isEmpty() && id.isEmpty() && label.isEmpty()) return null;
            return new Ref(kind, id, label, number);
        }

        static List<Ref> listFromJson(JSONArray arr) {
            List<Ref> out = new ArrayList<>();
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                Ref r = fromJson(arr.optJSONObject(i));
                if (r != null) out.add(r);
            }
            return out;
        }
    }

    static final class PeerInfo {
        final String userId;
        final String userName;
        final String result;
        final int sources;

        PeerInfo(String userId, String userName, String result, int sources) {
            this.userId = userId == null ? "" : userId;
            this.userName = userName == null ? "" : userName;
            this.result = result == null ? "" : result;
            this.sources = sources;
        }

        static PeerInfo fromJson(JSONObject obj) {
            if (obj == null) return null;
            JSONObject user = obj.optJSONObject("user");
            return new PeerInfo(
                    user == null ? "" : user.optString("id", ""),
                    user == null ? "" : user.optString("name", ""),
                    obj.optString("result", ""),
                    obj.optInt("sources", 0));
        }
    }

    static final class Step {
        final String id;
        final String tool;
        final String label;
        final String status;
        final String summary;
        final List<Ref> refs;
        final String actionId;
        final boolean auto;
        final PeerInfo peer;

        Step(String id, String tool, String label, String status, String summary,
             List<Ref> refs, String actionId, boolean auto, PeerInfo peer) {
            this.id = id == null || id.isEmpty() ? UUID.randomUUID().toString() : id;
            this.tool = tool == null ? "" : tool;
            this.label = label == null ? "" : label;
            this.status = status == null ? "" : status;
            this.summary = summary == null ? "" : summary;
            this.refs = refs == null ? new ArrayList<>() : refs;
            this.actionId = actionId == null ? "" : actionId;
            this.auto = auto;
            this.peer = peer;
        }

        static Step fromJson(JSONObject obj) {
            if (obj == null) return null;
            return new Step(
                    obj.optString("id", ""),
                    obj.isNull("tool") ? "" : obj.optString("tool", ""),
                    obj.isNull("label") ? "" : obj.optString("label", ""),
                    obj.optString("status", ""),
                    obj.isNull("summary") ? "" : obj.optString("summary", ""),
                    Ref.listFromJson(obj.optJSONArray("refs")),
                    obj.isNull("action_id") ? "" : obj.optString("action_id", ""),
                    obj.optBoolean("auto", false),
                    PeerInfo.fromJson(obj.optJSONObject("peer")));
        }
    }

    static final class PreviewChange {
        final String field;
        final String from;
        final String to;

        PreviewChange(String field, String from, String to) {
            this.field = field == null ? "" : field;
            this.from = from == null ? "" : from;
            this.to = to == null ? "" : to;
        }
    }

    static final class Preview {
        final String title;
        final String summary;
        final List<PreviewChange> changes;
        final String body;
        final List<Ref> targets;
        final int total;
        final boolean external;
        final String system;
        final String arguments;

        Preview(String title, String summary, List<PreviewChange> changes, String body,
                List<Ref> targets, int total, boolean external, String system, String arguments) {
            this.title = title == null ? "" : title;
            this.summary = summary == null ? "" : summary;
            this.changes = changes == null ? new ArrayList<>() : changes;
            this.body = body == null ? "" : body;
            this.targets = targets == null ? new ArrayList<>() : targets;
            this.total = total;
            this.external = external;
            this.system = system == null ? "" : system;
            this.arguments = arguments == null ? "" : arguments;
        }

        static Preview fromJson(JSONObject obj) {
            if (obj == null) return new Preview("", "", null, "", null, 0, false, "", "");
            List<PreviewChange> changes = new ArrayList<>();
            JSONArray cArr = obj.optJSONArray("changes");
            if (cArr != null) {
                for (int i = 0; i < cArr.length(); i++) {
                    JSONObject c = cArr.optJSONObject(i);
                    if (c != null) {
                        changes.add(new PreviewChange(
                                c.optString("field", ""),
                                c.isNull("from") ? "" : c.optString("from", ""),
                                c.isNull("to") ? "" : c.optString("to", "")));
                    }
                }
            }
            return new Preview(
                    obj.isNull("title") ? "" : obj.optString("title", ""),
                    obj.isNull("summary") ? "" : obj.optString("summary", ""),
                    changes,
                    obj.isNull("body") ? "" : obj.optString("body", ""),
                    Ref.listFromJson(obj.optJSONArray("targets")),
                    obj.optInt("total", 0),
                    obj.optBoolean("external", false),
                    obj.isNull("system") ? "" : obj.optString("system", ""),
                    obj.isNull("arguments") ? "" : obj.optString("arguments", ""));
        }
    }

    static final class Approval {
        final String actionId;
        final String callId;
        final String tool;
        final Preview preview;
        final String token;
        final Instant expiresAt;

        Approval(String actionId, String callId, String tool, Preview preview, String token, Instant expiresAt) {
            this.actionId = actionId == null ? "" : actionId;
            this.callId = callId == null ? "" : callId;
            this.tool = tool == null ? "" : tool;
            this.preview = preview;
            this.token = token == null ? "" : token;
            this.expiresAt = expiresAt;
        }

        static Approval fromJson(JSONObject obj) {
            if (obj == null) return null;
            String actionId = obj.optString("action_id", "").trim();
            String token = obj.optString("token", "").trim();
            if (actionId.isEmpty() || token.isEmpty()) return null;
            return new Approval(
                    actionId,
                    obj.optString("call_id", ""),
                    obj.optString("tool", ""),
                    Preview.fromJson(obj.optJSONObject("preview")),
                    token,
                    parseInstant(obj.isNull("expires_at") ? "" : obj.optString("expires_at", "")));
        }
    }

    static final class Decision {
        final Approval approval;
        final boolean approved;

        Decision(Approval approval, boolean approved) {
            this.approval = approval;
            this.approved = approved;
        }
    }

    static final class Block {
        enum Kind { TEXT, STEP, DECISION }
        final String id;
        final Kind kind;
        String text;
        Step step;
        Decision decision;

        private Block(String id, Kind kind) {
            this.id = id;
            this.kind = kind;
        }

        static Block text(String value) {
            Block b = new Block(UUID.randomUUID().toString(), Kind.TEXT);
            b.text = value;
            return b;
        }

        static Block step(Step step) {
            Block b = new Block(step.id, Kind.STEP);
            b.step = step;
            return b;
        }

        static Block decision(Decision decision) {
            Block b = new Block("decision-" + decision.approval.actionId, Kind.DECISION);
            b.decision = decision;
            return b;
        }
    }

    static final class Turn {
        final String id = UUID.randomUUID().toString();
        final boolean user;
        String text = "";
        final List<Block> blocks = new ArrayList<>();
        String error;

        Turn(boolean user, String text) {
            this.user = user;
            this.text = text == null ? "" : text;
        }

        String answer() {
            StringBuilder out = new StringBuilder();
            for (Block b : blocks) {
                if (b.kind == Block.Kind.TEXT && b.text != null && !b.text.isEmpty()) {
                    if (out.length() > 0) out.append("\n\n");
                    out.append(b.text);
                }
            }
            return out.toString();
        }

        boolean awaitingApproval() {
            for (Block b : blocks) {
                if (b.step != null && "awaiting_approval".equals(b.step.status)) return true;
            }
            return false;
        }
    }

    static final class Tip {
        final String key;
        final String text;
        final String prompt;
        final String severity;
        final int count;

        Tip(String key, String text, String prompt, String severity, int count) {
            this.key = key == null ? "" : key;
            this.text = text == null ? "" : text;
            this.prompt = prompt == null ? "" : prompt;
            this.severity = severity == null ? "low" : severity;
            this.count = count;
        }

        static Tip fromJson(JSONObject obj) {
            if (obj == null) return null;
            String key = obj.optString("key", "").trim();
            String text = obj.optString("text", "").trim();
            String prompt = obj.optString("prompt", "").trim();
            if (key.isEmpty() || text.isEmpty() || prompt.isEmpty()) return null;
            return new Tip(key, text, prompt, obj.optString("severity", "low"), obj.optInt("count", 0));
        }
    }

    /** Quick asks matching ios/Opendesk/Features/Assistant/AssistantPrompts.swift. */
    enum Prompt {
        TRIAGE("triage", "flame", R.string.assistant_prompt_triage_chip, R.string.assistant_prompt_triage_hint,
                R.string.assistant_prompt_triage_body),
        UNASSIGNED("unassigned", "inbox", R.string.assistant_prompt_unassigned_chip, R.string.assistant_prompt_unassigned_hint,
                R.string.assistant_prompt_unassigned_body),
        BREACH("breach", "alarm", R.string.assistant_prompt_breach_chip, R.string.assistant_prompt_breach_hint,
                R.string.assistant_prompt_breach_body),
        MINE("mine", "account", R.string.assistant_prompt_mine_chip, R.string.assistant_prompt_mine_hint,
                R.string.assistant_prompt_mine_body),
        REPORT("report", "reports", R.string.assistant_prompt_report_chip, R.string.assistant_prompt_report_hint,
                R.string.assistant_prompt_report_body),
        KB("kb", "book", R.string.assistant_prompt_kb_chip, R.string.assistant_prompt_kb_hint,
                R.string.assistant_prompt_kb_body),
        LABEL("label", "tag", R.string.assistant_prompt_label_chip, R.string.assistant_prompt_label_hint,
                R.string.assistant_prompt_label_body);

        final String key;
        final String icon;
        final int chipRes;
        final int hintRes;
        final int promptRes;

        Prompt(String key, String icon, int chipRes, int hintRes, int promptRes) {
            this.key = key;
            this.icon = icon;
            this.chipRes = chipRes;
            this.hintRes = hintRes;
            this.promptRes = promptRes;
        }

        String chip() { return string(chipRes); }
        String hint() { return string(hintRes); }
        String prompt() { return string(promptRes); }

        static List<Prompt> greetingDefaults() {
            return List.of(TRIAGE, BREACH, MINE, REPORT);
        }

        static List<Prompt> slashList() {
            return List.of(TRIAGE, UNASSIGNED, BREACH, MINE, REPORT, KB, LABEL);
        }

        static List<Prompt> slashMatches(String raw) {
            if (raw == null || !raw.startsWith("/") || raw.contains(" ") || raw.contains("\n")) {
                return List.of();
            }
            String word = raw.substring(1).toLowerCase(Locale.ROOT);
            List<Prompt> out = new ArrayList<>();
            for (Prompt p : slashList()) {
                if (p.key.startsWith(word)) out.add(p);
            }
            return out;
        }
    }

    static final class SessionGroup {
        final String title;
        final List<Session> sessions = new ArrayList<>();

        SessionGroup(String title) {
            this.title = title;
        }
    }

    // Singleton holder keyed by active (account, workspace) just like iOS AssistantHolder.shared.
    private static AssistantState shared;

    static synchronized AssistantState forScope(String accountId, String workspaceId) {
        String key = (accountId == null ? "" : accountId) + "::" + (workspaceId == null ? "" : workspaceId);
        if (shared == null || !shared.scopeKey.equals(key)) {
            if (shared != null) shared.cancelActiveStream();
            shared = new AssistantState(key);
        }
        return shared;
    }

    final String scopeKey;
    final AssistantStream stream = new AssistantStream();

    Availability availability = Availability.UNKNOWN;
    String availabilityError = "";
    String assistantName = "Ollie";

    Session session;
    final List<Turn> turns = new ArrayList<>();
    Approval approval;
    boolean running;
    boolean deciding;
    boolean loading;
    String loadError;
    Outcome outcome = Outcome.NONE;

    // History cache
    final List<Session> history = new ArrayList<>();
    boolean historyLoaded;
    boolean historyLoading;
    String historyError;

    // Tips cache
    final List<Tip> rawTips = new ArrayList<>();
    long tipsFetchedMs;
    Tip activeTip;

    private AssistantState(String scopeKey) {
        this.scopeKey = scopeKey;
    }

    void cancelActiveStream() {
        stream.cancel();
        running = false;
        deciding = false;
    }

    boolean isEmpty() {
        return turns.isEmpty() && session == null;
    }

    String title() {
        if (session == null || session.title == null) return "";
        return session.title.trim();
    }

    void resetForNewChat() {
        cancelActiveStream();
        session = null;
        turns.clear();
        approval = null;
        loading = false;
        loadError = null;
        outcome = Outcome.NONE;
    }

    static List<Turn> turnsFromTranscript(JSONObject transcript) {
        List<Turn> out = new ArrayList<>();
        if (transcript == null) return out;
        JSONArray items = transcript.optJSONArray("items");
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String role = item.optString("role", "");
            String text = item.isNull("text") ? "" : item.optString("text", "");
            if ("user".equals(role)) {
                out.add(new Turn(true, text));
                continue;
            }
            Turn assistant;
            if (!out.isEmpty() && !out.get(out.size() - 1).user) {
                assistant = out.get(out.size() - 1);
            } else {
                assistant = new Turn(false, "");
                out.add(assistant);
            }
            if (!text.isEmpty()) {
                assistant.blocks.add(Block.text(text));
            }
            JSONArray steps = item.optJSONArray("steps");
            if (steps != null) {
                for (int j = 0; j < steps.length(); j++) {
                    Step step = Step.fromJson(steps.optJSONObject(j));
                    if (step != null) assistant.blocks.add(Block.step(step));
                }
            }
        }
        return out;
    }

    void sortHistory() {
        history.sort(Comparator.comparing(Session::sortInstant).reversed());
    }

    List<SessionGroup> groupedHistory(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.getDefault());
        ZoneId zone = ZoneId.systemDefault();
        Instant now = Instant.now();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        DateTimeFormatter monthYear = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault());

        List<SessionGroup> groups = new ArrayList<>();
        for (Session s : history) {
            if (!needle.isEmpty() && !s.displayTitle().toLowerCase(Locale.getDefault()).contains(needle)) {
                continue;
            }
            Instant ts = s.sortInstant();
            LocalDate day = ts.equals(Instant.EPOCH) ? today : ts.atZone(zone).toLocalDate();
            long ageSeconds = Math.max(0, Duration.between(ts, now).getSeconds());
            String bucket;
            if (day.equals(today)) {
                bucket = string(R.string.assistant_group_today);
            } else if (day.equals(yesterday)) {
                bucket = string(R.string.assistant_group_yesterday);
            } else if (ageSeconds < 7L * 86400L) {
                bucket = string(R.string.assistant_group_this_week);
            } else if (ageSeconds < 30L * 86400L) {
                bucket = string(R.string.assistant_group_last_30_days);
            } else {
                bucket = day.format(monthYear);
            }
            if (groups.isEmpty() || !groups.get(groups.size() - 1).title.equals(bucket)) {
                groups.add(new SessionGroup(bucket));
            }
            groups.get(groups.size() - 1).sessions.add(s);
        }
        return groups;
    }

    // Tips persistence (24h per tip, 7d pause)
    private static final long TIP_AGAIN_MS = 24L * 3600L * 1000L;
    private static final long TIP_PAUSE_MS = 7L * 24L * 3600L * 1000L;

    private SharedPreferences tipPrefs(Context context) {
        return context.getSharedPreferences("heykefu_assistant_tips", Context.MODE_PRIVATE);
    }

    void pickTip(Context context) {
        SharedPreferences prefs = tipPrefs(context);
        long now = System.currentTimeMillis();
        long pausedUntil = prefs.getLong("pause_" + scopeKey, 0L);
        if (now < pausedUntil) {
            activeTip = null;
            return;
        }
        activeTip = null;
        for (Tip tip : rawTips) {
            long seen = prefs.getLong("seen_" + scopeKey + "_" + tip.key, 0L);
            if (seen == 0L || now - seen >= TIP_AGAIN_MS) {
                activeTip = tip;
                return;
            }
        }
    }

    void dismissTip(Context context) {
        if (activeTip == null) return;
        tipPrefs(context).edit()
                .putLong("seen_" + scopeKey + "_" + activeTip.key, System.currentTimeMillis())
                .apply();
        activeTip = null;
    }

    void pauseTipsForAWeek(Context context) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor ed = tipPrefs(context).edit()
                .putLong("pause_" + scopeKey, now + TIP_PAUSE_MS);
        if (activeTip != null) ed.putLong("seen_" + scopeKey + "_" + activeTip.key, now);
        ed.apply();
        activeTip = null;
    }

    static Instant parseInstant(String iso) {
        if (iso == null || iso.trim().isEmpty()) return null;
        try {
            return Instant.parse(iso.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    static String relativeShort(String iso) {
        Instant ts = parseInstant(iso);
        if (ts == null) return "";
        long minutes = Math.max(0, Duration.between(ts, Instant.now()).toMinutes());
        if (minutes < 1) return string(R.string.ui_now);
        if (minutes < 60) return string(R.string.age_minutes, minutes);
        if (minutes < 1440) return string(R.string.age_hours, minutes / 60);
        return string(R.string.age_days, minutes / 1440);
    }
}
