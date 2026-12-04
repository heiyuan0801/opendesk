package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.TicketUi.array;
import static com.heykefu.app.TicketUi.value;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Workspace AI preferences and provider selection, using the same settings as iOS. */
final class WorkspaceAISettings {
    private static final String CONFIG = "/v1/ai/config";
    private static final String SETTINGS = "/v1/ai/settings";
    static final String PROVIDER = "/v1/ai/provider";
    private static final String[] TONES = {"friendly", "professional", "concise", "custom"};
    private static final int[] TONE_LABELS = {R.string.workspace_ai_friendly, R.string.workspace_ai_professional,
        R.string.workspace_ai_concise, R.string.workspace_ai_custom};

    private final MainActivity app;
    private final WorkspaceDesign design;
    private final Map<String, Object> changes = new LinkedHashMap<>();
    private final List<View> inputs = new ArrayList<>();
    private LinearLayout page;
    private JSONObject config;
    private JSONObject features;
    private JSONObject provider;
    private JSONObject modelList;
    private Button save;
    private boolean busy;

    WorkspaceAISettings(MainActivity app) {
        this.app = app;
        design = new WorkspaceDesign(app);
    }

    void show() {
        page = app.page(string(R.string.workspace_ai_title), true, this::show, false);
        load();
    }

    private record Configuration(JSONObject config, JSONObject provider, JSONObject models) {}

    private void load() {
        page.removeAllViews();
        app.pageFooter().removeAllViews();
        save = null;
        View loading = ShellViews.skeletonRows(app, app.theme(), 3);
        design.addBlock(page, loading, 8);
        boolean administrator = app.canAdmin();
        app.load(() -> {
            JSONObject active = app.api.get(CONFIG);
            JSONObject connection = administrator ? app.api.get(PROVIDER) : null;
            JSONObject models = null;
            if (active.optBoolean("enabled")) {
                try {
                    models = app.api.get("/v1/ai/models");
                } catch (IOException unavailable) {
                    // The configured models remain visible if the model catalog is unavailable.
                }
            }
            return new Configuration(active, connection, models);
        }, loaded -> {
            config = loaded.config();
            features = config.optJSONObject("features");
            if (features == null) features = data();
            provider = loaded.provider();
            modelList = loaded.models();
            render();
        }, error -> {
            page.removeView(loading);
            design.empty(page, "alert", string(R.string.workspace_ai_load_failed), string(R.string.ui_try_again), this::load);
        });
    }

    private void render() {
        page.removeAllViews();
        app.pageFooter().removeAllViews();
        inputs.clear();
        boolean enabled = setting("enabled", true);
        LinearLayout general = section(R.string.ui_general);
        toggle(general, R.string.workspace_ai_enable, "enabled", true, this::render);
        if (enabled) {
            LinearLayout automatic = section(R.string.workspace_ai_automatic);
            toggle(automatic, R.string.workspace_ai_assistant, "assistant", true, null);
            toggle(automatic, R.string.workspace_ai_assistant_peer, "assistant_peer", true, null);
            toggle(automatic, R.string.workspace_ai_auto_triage, "auto_triage", false, null);
            toggle(automatic, R.string.workspace_ai_auto_summary, "auto_summarize", false, null);
            toggle(automatic, R.string.workspace_ai_widget_answers, "widget_answers", false, null);
            writing();
        }
        if (provider != null) provider();
        if (enabled && config.optBoolean("enabled")) models();
        if (app.canAdmin()) {
            save = design.footerButton(string(R.string.ui_save_changes), this::save);
            syncSave();
        }
    }

    private void writing() {
        LinearLayout group = section(R.string.workspace_ai_writing);
        String tone = setting("tone", TONES[0]);
        List<String> toneValues = Arrays.asList(TONES);
        boolean isCustom = !toneValues.subList(0, 3).contains(tone);
        choice(group, R.string.workspace_ai_tone, isCustom ? TONES[3] : tone, toneValues, labels(TONE_LABELS),
            picked -> {
                change("tone", "custom".equals(picked) ? (isCustom ? tone : "") : picked);
                render();
            });
        if (isCustom) field(group, R.string.workspace_ai_tone, "tone", "", 200, false);
        String replyLanguage = setting("reply_language", "customer");
        choice(group, R.string.workspace_ai_reply_language, replyLanguage, Arrays.asList("customer", "workspace"),
            labels(R.string.workspace_ai_customer_language, R.string.workspace_ai_workspace_language), picked -> change("reply_language", picked));
        field(group, R.string.workspace_ai_instructions, "instructions", "", 2000, true);
        toggle(group, R.string.workspace_ai_draft_tools, "draft_tools", true, null);

        JSONObject translation = config.optJSONObject("translation");
        if (translation == null) return;
        String selected = setting("translation_provider", "default");
        List<String> channels = Arrays.asList("default", "workspace_ai", "bilibili");
        List<String> titles = labels(R.string.workspace_ai_platform_default, R.string.workspace_ai_workspace_provider,
            R.string.workspace_ai_bilibili);
        choice(group, R.string.workspace_ai_translation_channel, selected, channels, titles, picked -> {
            change("translation_provider", picked);
            render();
        });
        String effective = "default".equals(selected) ? translation.optString("default_provider", "workspace_ai") : selected;
        boolean available = translation.optBoolean("bilibili".equals(effective) ? "bilibili_available" : "workspace_ai_available");
        if (!available) note(group, string(R.string.workspace_ai_translation_unavailable));
        toggle(group, R.string.workspace_ai_auto_incoming, "auto_translate_incoming", false, null).setEnabled(app.canAdmin() && available);
        toggle(group, R.string.workspace_ai_auto_outgoing, "auto_translate_outgoing", false, null).setEnabled(app.canAdmin() && available);
    }

    private void provider() {
        LinearLayout group = section(R.string.workspace_ai_provider);
        String instance = value(provider, "instance_provider");
        boolean platform = !instance.isEmpty() && !"none".equals(instance);
        JSONObject own = provider.optJSONObject("key");
        if (platform) {
            LinearLayout modes = new LinearLayout(app);
            modes.setGravity(Gravity.CENTER);
            modes.setBackground(app.shape(app.chromeColor(), app.lineColor(), 13));
            modes.setPadding(app.dp(3), 0, app.dp(3), 0);
            group.addView(modes, new LinearLayout.LayoutParams(-1, -2));
            mode(modes, provider.optBoolean("billing") ? R.string.workspace_ai_platform_balance : R.string.workspace_ai_platform_models,
                own == null, () -> { if (own != null) removeKey(); });
            mode(modes, R.string.workspace_ai_own_key, own != null, () -> new AIProviderEditor(app, own, this::providerChanged).show());
        }
        if (own == null) {
            if (platform) {
                note(group, provider.optBoolean("billing") ? string(R.string.workspace_ai_platform_billing) : providerName(instance));
            } else {
                note(group, string(R.string.workspace_ai_no_provider));
                inputs.add(app.button(group, string(R.string.workspace_ai_own_key),
                    () -> new AIProviderEditor(app, null, this::providerChanged).show()));
            }
            return;
        }
        String host = value(own, "base_url_host");
        String model = value(own, "model");
        note(group, string(R.string.workspace_ai_key_ending, providerName(value(own, "kind")), value(own, "last4")));
        if (!host.isEmpty() || !model.isEmpty()) note(group, host.isEmpty() ? model : model.isEmpty() ? host : host + " · " + model);
        String state = value(own, "status");
        if ("rejected".equals(state)) note(group, string(R.string.workspace_ai_key_rejected));
        if ("no_funds".equals(state)) note(group, string(R.string.workspace_ai_no_funds));
        note(group, string(R.string.workspace_ai_own_billing));
        inputs.add(app.button(group, string(R.string.workspace_ai_replace_key),
            () -> new AIProviderEditor(app, own, this::providerChanged).show()));
        inputs.add(app.button(group, string(R.string.workspace_ai_remove_key), this::removeKey));
    }

    private void providerChanged() {
        changes.remove("model");
        changes.remove("fast_model");
        load();
    }

    private void removeKey() {
        new AlertDialog.Builder(app)
            .setTitle(string(R.string.workspace_ai_remove_key))
            .setMessage(string(R.string.workspace_ai_remove_confirm))
            .setNegativeButton(string(R.string.ui_cancel), null)
            .setPositiveButton(string(R.string.workspace_ai_remove_key), (dialog, button) -> {
                if (busy) return;
                setBusy(true);
                app.load(() -> app.api.delete(PROVIDER), ignored -> {
                    busy = false;
                    providerChanged();
                }, this::failure);
            }).show();
    }

    private void models() {
        LinearLayout group = section(R.string.workspace_ai_models);
        JSONObject active = config.optJSONObject("models");
        JSONArray available = array(modelList, "data");
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        ids.add("");
        for (int i = 0; i < available.length(); i++) {
            JSONObject model = available.optJSONObject(i);
            String id = value(model, "id");
            if (id.isEmpty() || ids.contains(id)) continue;
            ids.add(id);
            String name = value(model, "name");
            names.add(name.isEmpty() ? id : name);
        }
        model(group, R.string.workspace_ai_model, "model", value(active, "default"), ids, names);
        model(group, R.string.workspace_ai_fast_model, "fast_model", value(active, "fast"), ids, names);

        JSONObject costs = config.optJSONObject("costs");
        if (costs == null || costs.length() == 0 || !config.optBoolean("metered") || config.optBoolean("own_key")) return;
        LinearLayout prices = section(R.string.workspace_ai_usage_costs);
        NumberFormat money = NumberFormat.getCurrencyInstance();
        money.setCurrency(Currency.getInstance("USD"));
        money.setMaximumFractionDigits(6);
        price(prices, costs, money, "draft_reply", R.string.ui_draft_reply);
        price(prices, costs, money, "summarize", R.string.ui_summary);
        price(prices, costs, money, "translate", R.string.ui_translate);
        price(prices, costs, money, "assistant", R.string.workspace_ai_assistant);
    }

    private void model(LinearLayout group, int title, String field, String effective, List<String> ids, List<String> names) {
        if (ids.size() == 1 || !app.canAdmin()) {
            if (!effective.isEmpty()) note(group, string(title) + " · " + effective);
            return;
        }
        String fallback = value(modelList, "fast_model".equals(field) ? "fast" : "default");
        List<String> labels = new ArrayList<>(names.size() + 1);
        labels.add(string(R.string.workspace_ai_model_default, fallback.isEmpty() ? effective : fallback));
        labels.addAll(names);
        choice(group, title, setting(field, ""), ids, labels, picked -> change(field, picked));
    }

    private void price(LinearLayout group, JSONObject costs, NumberFormat money, String key, int title) {
        if (costs.has(key)) note(group, string(title) + " · " + money.format(costs.optDouble(key, 0)));
    }

    private void save() {
        if (changes.isEmpty() || busy || !app.canAdmin()) return;
        JSONObject request = new JSONObject(changes);
        setBusy(true);
        app.load(() -> app.api.patch(SETTINGS, request), ignored -> {
            busy = false;
            changes.clear();
            app.message(string(R.string.workspace_ai_saved));
            load();
        }, this::failure);
    }

    private void failure(Exception error) {
        setBusy(false);
        TicketUi.report(app, error);
    }

    private void setBusy(boolean busy) {
        this.busy = busy;
        if (busy) {
            for (View input : inputs) input.setEnabled(false);
            syncSave();
        } else render();
    }

    private void change(String field, Object next) {
        Object previous = features.opt(field);
        if (Objects.equals(previous, next)) changes.remove(field);
        else changes.put(field, next);
        syncSave();
    }

    private void syncSave() {
        if (save != null) save.setEnabled(!busy && !changes.isEmpty() && !setting("tone", TONES[0]).trim().isEmpty());
    }

    private String setting(String field, String fallback) {
        return String.valueOf(changes.getOrDefault(field, features.optString(field, fallback)));
    }

    private boolean setting(String field, boolean fallback) {
        return (Boolean) changes.getOrDefault(field, features.optBoolean(field, fallback));
    }

    private LinearLayout section(int heading) {
        design.heading(page, string(heading));
        return design.form(page);
    }

    private void note(LinearLayout card, String detail) {
        TextView text = app.text(card, detail, 14);
        text.setTextColor(app.mutedColor());
    }

    private Switch toggle(LinearLayout group, int label, String field, boolean fallback, Runnable after) {
        Switch control = new Switch(app);
        control.setText(string(label));
        control.setTextColor(app.inkColor());
        control.setTypeface(app.regularFont());
        control.setTextSize(15);
        control.setMinHeight(app.dp(49));
        control.setChecked(setting(field, fallback));
        control.setEnabled(app.canAdmin() && !busy);
        control.setOnCheckedChangeListener((view, checked) -> {
            change(field, checked);
            if (after != null) after.run();
        });
        group.addView(control, new LinearLayout.LayoutParams(-1, -2));
        inputs.add(control);
        return control;
    }

    private void mode(LinearLayout row, int label, boolean selected, Runnable pick) {
        Button button = app.button(row, string(label), pick);
        button.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        button.setSelected(selected);
        button.setBackground(app.ripple(selected ? app.surfaceColor() : Color.TRANSPARENT, Color.TRANSPARENT, 11));
        button.setEnabled(!busy);
        inputs.add(button);
    }

    private void choice(LinearLayout group, int label, String chosen, List<String> values, List<String> labels,
                        java.util.function.Consumer<String> pick) {
        int index = Math.max(0, values.indexOf(chosen));
        String title = string(label);
        WorkspaceDesign.Selection[] field = new WorkspaceDesign.Selection[1];
        field[0] = design.selection(group, title, labels.get(index), () -> {
            View control = field[0].control();
            int current = control.getTag() instanceof Integer selected ? selected : index;
            design.pick(title, labels, current, selection -> {
                control.setTag(selection);
                field[0].value().setText(labels.get(selection));
                pick.accept(values.get(selection));
            });
        });
        field[0].control().setEnabled(app.canAdmin() && !busy);
        inputs.add(field[0].control());
    }

    private void field(LinearLayout group, int label, String field, String fallback, int max, boolean multiline) {
        EditText input = design.field(group, string(label), setting(field, fallback));
        input.setSingleLine(!multiline);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        input.setEnabled(app.canAdmin() && !busy);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { change(field, text.toString().trim()); }
            @Override public void afterTextChanged(Editable text) { }
        });
        inputs.add(input);
    }

    private static List<String> labels(int... ids) {
        List<String> labels = new ArrayList<>(ids.length);
        for (int id : ids) labels.add(string(id));
        return labels;
    }

    private static String providerName(String value) {
        return switch (value) {
            case "openrouter" -> "OpenRouter";
            case "openai" -> string(R.string.workspace_ai_compatible);
            case "anthropic" -> "Anthropic";
            default -> value;
        };
    }
}
