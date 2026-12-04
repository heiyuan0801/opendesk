package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.TicketUi.array;
import static com.heykefu.app.TicketUi.value;
import static com.heykefu.app.WorkspaceAISettings.PROVIDER;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.net.Uri;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;

/** The key edit sheet keeps a draft in the dialog and lets the server test and seal it. */
final class AIProviderEditor {
    private static final String OPENAI = "openai";
    private static final String WEILAI = "https://weilai.chat/v1";
    private static final String DEFAULT_URL = "https://api.openai.com/v1";
    private static final String[] KINDS = {"openrouter", OPENAI, OPENAI, "anthropic"};

    private final MainActivity app;
    private final JSONObject current;
    private final Runnable saved;
    private AlertDialog dialog;
    private Spinner provider;
    private LinearLayout endpoint;
    private EditText key;
    private EditText base;
    private EditText model;
    private EditText fast;
    private TextView result;
    private Button fetch;
    private Button test;
    private Button pickModel;
    private Button pickFastModel;
    private Button save;
    private final List<String> listed = new ArrayList<>();
    private int selectedProvider;
    private boolean busy;

    AIProviderEditor(MainActivity app, JSONObject current, Runnable saved) {
        this.app = app;
        this.current = current;
        this.saved = saved;
    }

    void show() {
        if (!app.canAdmin()) return;
        LinearLayout content = new LinearLayout(app);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(app.dp(20), app.dp(8), app.dp(20), app.dp(14));
        ScrollView scroll = new ScrollView(app);
        scroll.addView(content);
        app.text(content, string(R.string.workspace_ai_secret_hint), 14).setTextColor(app.mutedColor());
        provider = TicketUi.spinner(app, content, string(R.string.workspace_ai_provider),
            Arrays.asList("OpenRouter", string(R.string.workspace_ai_compatible), "WeiLai.Chat", "Anthropic"));
        String currentKind = value(current, "kind");
        boolean isWeiLai = "weilai.chat".equals(value(current, "base_url_host"));
        selectedProvider = OPENAI.equals(currentKind) ? (isWeiLai ? 2 : 1) : "anthropic".equals(currentKind) ? 3 : 0;
        provider.setSelection(selectedProvider, false);
        endpoint = new LinearLayout(app);
        endpoint.setOrientation(LinearLayout.VERTICAL);
        content.addView(endpoint, new LinearLayout.LayoutParams(-1, -2));
        base = field(endpoint, R.string.workspace_ai_base_url, 2000, DEFAULT_URL);
        base.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        base.setText(isWeiLai ? WEILAI : "");
        key = field(content, R.string.workspace_ai_api_key, 500, "");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        key.setSaveEnabled(false);
        key.setFreezesText(false);
        model = field(content, R.string.workspace_ai_model, 200, "");
        model.setText(value(current, "model"));
        pickModel = app.button(content, string(R.string.workspace_ai_choose_model), () -> choose(model, R.string.workspace_ai_model, false));
        fast = field(content, R.string.workspace_ai_fast_model, 200, "");
        fast.setText(value(current, "fast_model"));
        pickFastModel = app.button(content, string(R.string.workspace_ai_choose_fast), () -> choose(fast, R.string.workspace_ai_fast_model, true));
        fetch = app.button(content, string(R.string.workspace_ai_get_models), this::fetch);
        test = app.button(content, string(R.string.workspace_ai_test), this::test);
        result = app.text(content, "", 14);
        result.setVisibility(View.GONE);
        dialog = new AlertDialog.Builder(app)
            .setTitle(string(current == null ? R.string.workspace_ai_own_key : R.string.workspace_ai_replace_key))
            .setView(scroll)
            .setNegativeButton(string(R.string.ui_cancel), null)
            .setPositiveButton(string(R.string.workspace_ai_save_key), null)
            .create();
        dialog.setOnDismissListener(ignored -> key.setText(""));
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        }
        save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setOnClickListener(view -> save());
        watch(base, this::connectionEdited);
        watch(key, this::connectionEdited);
        watch(model, this::selectionEdited);
        watch(fast, this::selectionEdited);
        provider.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View item, int index, long id) {
                endpoint.setVisibility(OPENAI.equals(KINDS[index]) ? View.VISIBLE : View.GONE);
                if (index != selectedProvider) {
                    if (index == 2) base.setText(WEILAI);
                    else if (selectedProvider == 2 && WEILAI.equals(text(base))) base.setText("");
                }
                selectedProvider = index;
                connectionEdited();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        refresh();
    }

    private EditText field(LinearLayout parent, int title, int limit, String placeholder) {
        app.text(parent, string(title), 14);
        EditText edit = app.input(parent, string(title));
        edit.setSingleLine(true);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        if (!placeholder.isEmpty()) edit.setHint(placeholder);
        return edit;
    }

    private void choose(EditText target, int title, boolean optional) {
        List<String> selection = new ArrayList<>(listed);
        if (optional) selection.add(0, string(R.string.workspace_ai_automatic_model));
        new AlertDialog.Builder(app).setTitle(string(title)).setItems(selection.toArray(new String[0]), (selector, index) ->
            target.setText(optional && index == 0 ? "" : selection.get(index))).show();
    }

    private void fetch() {
        if (!canConnect() || !compatible() || busy) return;
        JSONObject request = data("base_url", effectiveBase(), "api_key", text(key));
        probe(() -> app.api.post(PROVIDER + "/models", request), true);
    }

    private void test() {
        if (!ready() || busy) return;
        JSONObject request = payload();
        probe(() -> app.api.post(PROVIDER + "/test", request), false);
    }

    private void probe(Callable<JSONObject> call, boolean lookup) {
        start();
        app.load(call, response -> {
            if (!dialog.isShowing()) return;
            busy = false;
            if (response.optBoolean("ok")) {
                if (lookup) {
                    JSONArray models = array(response, "models");
                    listed.clear();
                    for (int i = 0; i < models.length(); i++) {
                        String id = models.optString(i, "");
                        if (!id.isEmpty() && !listed.contains(id)) listed.add(id);
                    }
                }
                notice(lookup ? string(R.string.workspace_ai_models_loaded, listed.size())
                    : string(R.string.workspace_ai_test_ok), false);
            } else {
                notice(string(problemResource(value(response, "reason"))), true);
            }
            refresh();
        }, this::error);
    }

    private void save() {
        if (!ready() || busy) return;
        JSONObject request = payload();
        start();
        app.load(() -> app.api.put(PROVIDER, request), ignored -> {
            if (!dialog.isShowing()) return;
            dialog.dismiss();
            app.message(string(R.string.workspace_ai_key_saved));
            saved.run();
        }, this::error);
    }

    private JSONObject payload() {
        return data("kind", KINDS[provider.getSelectedItemPosition()], "api_key", text(key),
            "model", text(model), "fast_model", text(fast), "base_url", compatible() ? effectiveBase() : "");
    }

    private String effectiveBase() {
        String url = text(base);
        return url.isEmpty() && provider.getSelectedItemPosition() == 2 ? WEILAI : url;
    }

    private boolean compatible() { return OPENAI.equals(KINDS[provider.getSelectedItemPosition()]); }

    private boolean canConnect() {
        if (text(key).length() < 8) return false;
        if (!compatible()) return true;
        Uri url = Uri.parse(effectiveBase());
        return url.getHost() != null && ("https".equals(url.getScheme()) || (BuildConfig.DEBUG && "http".equals(url.getScheme())));
    }

    private boolean ready() { return canConnect() && (!compatible() || !text(model).isEmpty()); }

    private void start() {
        busy = true;
        InputMethodManager keyboard = (InputMethodManager) app.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(key.getWindowToken(), 0);
        result.setVisibility(View.GONE);
        refresh();
    }

    private void refresh() {
        endpoint.setVisibility(compatible() ? View.VISIBLE : View.GONE);
        fetch.setVisibility(compatible() ? View.VISIBLE : View.GONE);
        pickModel.setVisibility(listed.isEmpty() ? View.GONE : View.VISIBLE);
        pickFastModel.setVisibility(listed.isEmpty() ? View.GONE : View.VISIBLE);
        for (View input : new View[]{provider, key, base, model, fast, pickModel, pickFastModel}) input.setEnabled(!busy);
        fetch.setEnabled(!busy && canConnect());
        test.setEnabled(!busy && ready());
        save.setEnabled(!busy && ready());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!busy);
        dialog.setCancelable(!busy);
    }

    private void connectionEdited() {
        listed.clear();
        if (dialog.getWindow() != null) {
            if (text(key).isEmpty()) dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            else dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        selectionEdited();
    }

    private void selectionEdited() {
        result.setVisibility(View.GONE);
        refresh();
    }

    private void error(Exception error) {
        if (!dialog.isShowing()) return;
        busy = false;
        String detail = error instanceof NativeApi.Error ? error.getMessage() : "";
        notice(detail == null || detail.isEmpty() ? string(R.string.workspace_ai_connect_failed) : detail, true);
        refresh();
    }

    private void notice(String message, boolean failure) {
        boolean dark = (app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        result.setTextColor(failure ? (dark ? 0xFFFCA5A5 : 0xFFB91C1C) : app.mutedColor());
        result.setText(message);
        result.setVisibility(View.VISIBLE);
    }

    private static int problemResource(String reason) {
        return switch (reason) {
            case "invalid_key" -> R.string.workspace_ai_key_rejected;
            case "no_funds" -> R.string.workspace_ai_no_funds;
            case "model_unavailable" -> R.string.workspace_ai_model_unavailable;
            case "model_list_unavailable" -> R.string.workspace_ai_model_list_unavailable;
            case "busy" -> R.string.workspace_ai_rate_limited;
            default -> R.string.workspace_ai_connect_failed;
        };
    }

    private static String text(EditText field) { return field.getText().toString().trim(); }

    private static void watch(EditText field, Runnable edited) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) { edited.run(); }
            @Override public void afterTextChanged(Editable value) { }
        });
    }
}
