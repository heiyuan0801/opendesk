package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.ShellTheme.Tone.*;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;

final class SecurityScreen {
    private static final String TOTP = "/v1/auth/totp/";
    private static final String SESSIONS = "/v1/me/sessions";
    private static final String PASSKEYS = "/v1/me/passkeys";

    private final MainActivity app;
    private final WorkspaceDesign design;
    private LinearLayout securityPage;
    private NativeApi.Scope securityScope;

    SecurityScreen(MainActivity app) {
        this.app = app;
        design = new WorkspaceDesign(app);
    }

    void show() {
        LinearLayout page = app.page(string(R.string.ui_security_2), true, this::show);
        securityPage = page;
        securityScope = app.api.scope();
        LinearLayout signIn = design.group(page, "");
        design.item(signIn, "lock", BLUE, string(R.string.ui_change_password), "", "", GRAY, this::password);
        design.item(signIn, "key", INDIGO, string(R.string.ui_passkeys), "", "", GRAY, () -> app.navigate(this::passkeys));
        design.item(signIn, "monitor", GRAY, string(R.string.ui_where_you_re_signed_in), "", "", GRAY,
                () -> app.navigate(this::sessions));
        LinearLayout factor = design.group(page, string(R.string.ui_two_factor_authentication));
        String checking = string(R.string.ui_checking_authenticator_status);
        LinearLayout status = design.item(factor, "lock", GRAY, checking, "", "", GRAY, null);
        app.load(() -> app.api.get("/v1/me"), result -> {
            JSONObject user = result.optJSONObject("user");
            factor.removeView(status);
            if (user == null) {
                factorFailure(factor);
                return;
            }
            boolean enabled = user.optBoolean("totp_enabled");
            design.item(factor, enabled ? "check_circle" : "lock", enabled ? GREEN : AMBER,
                    string(enabled ? R.string.ui_authenticator_enabled : R.string.ui_authenticator_off), "", "", GRAY, null);
            if (enabled) {
                design.item(factor, "ban", RED, string(R.string.ui_turn_off_two_factor_authentication), "", "", GRAY, this::disableTotp);
            } else {
                View[] start = new View[1];
                start[0] = design.item(factor, "plus", BLUE, string(R.string.ui_set_up_an_authenticator), "", "", GRAY,
                        () -> run(start[0], () -> app.api.post(TOTP + "setup", data()), this::enrollTotp));
            }
        }, problem -> {
            factor.removeView(status);
            factorFailure(factor);
        });
    }

    private void factorFailure(LinearLayout factor) {
        design.item(factor, "alert", AMBER, string(R.string.ui_couldn_t_load_authenticator_status_refresh_to_try),
                "", "", GRAY, this::show);
    }

    private void password() {
        LinearLayout body = form();
        app.text(body, string(R.string.ui_changing_your_password_signs_out_your_other_devices), 15);
        EditText current = passwordField(body, string(R.string.ui_current_password_if_you_have_one), false);
        EditText fresh = passwordField(body, string(R.string.ui_new_password), true);
        EditText confirm = passwordField(body, string(R.string.ui_confirm_new_password), true);
        AlertDialog dialog = secureDialog(string(R.string.ui_change_password), body,
            string(R.string.ui_save_password), true);
        Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setOnClickListener(ignored -> {
            String next = value(fresh);
            if (next.isEmpty()) {
                fresh.setError(string(R.string.ui_enter_a_new_password));
                return;
            }
            if (!next.equals(value(confirm))) {
                confirm.setError(string(R.string.ui_the_passwords_don_t_match));
                return;
            }
            JSONObject request = data("current_password", value(current), "new_password", next);
            submit(dialog, () -> app.api.post("/v1/me/password", request), result ->
                app.message(string(R.string.ui_password_updated)));
        });
    }

    private void enrollTotp(JSONObject setup) {
        String secret = setup.optString("secret", "");
        if (secret.isEmpty()) {
            app.message(string(R.string.ui_the_server_didn_t_return_a_setup_key));
            return;
        }
        LinearLayout body = protectedForm();
        app.text(body, string(R.string.ui_in_your_authenticator_add_a_time_based_account), 15);
        sensitiveText(body, secret);
        EditText field = codeField(body, true);
        AlertDialog dialog = secureDialog(string(R.string.ui_set_up_two_factor_authentication), body, string(R.string.ui_turn_on), true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            String code = value(field).trim();
            if (!code.matches("[0-9]{6}")) {
                field.setError(string(R.string.ui_enter_the_six_digit_code));
                return;
            }
            submit(dialog, () -> app.api.post(TOTP + "enable", data("code", code)), result -> {
                show();
                recoveryCodes(result.optJSONArray("recovery_codes"));
            });
        });
    }

    private void disableTotp() {
        LinearLayout body = protectedForm();
        app.text(body, string(R.string.ui_turning_this_off_removes_your_authenticator_and_any), 15);
        EditText field = codeField(body, false);
        AlertDialog dialog = secureDialog(string(R.string.ui_turn_off_two_factor_authentication), body, string(R.string.ui_turn_off), true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(ignored -> {
            String code = value(field).trim();
            if (code.isEmpty()) {
                field.setError(string(R.string.ui_enter_an_authenticator_or_recovery_code));
                return;
            }
            submit(dialog, () -> app.api.post(TOTP + "disable", data("code", code)), result -> {
                app.message(string(R.string.ui_two_factor_authentication_turned_off));
                show();
            });
        });
    }

    private void recoveryCodes(JSONArray codes) {
        if (codes == null || codes.length() == 0) {
            app.message(string(R.string.ui_two_factor_authentication_is_on_no_recovery_codes));
            return;
        }
        LinearLayout body = protectedForm();
        app.text(body, string(R.string.ui_save_these_codes_somewhere_safe_they_are_shown), 15);
        for (int i = 0; i < codes.length(); i++) {
            sensitiveText(body, codes.optString(i));
        }
        secureDialog(string(R.string.ui_recovery_codes), body, string(R.string.ui_i_ve_saved_my_codes), false);
    }

    private void sessions() {
        LinearLayout page = app.page(string(R.string.ui_where_you_re_signed_in), true, this::sessions);
        LinearLayout devices = design.group(page, "");
        list(devices, SESSIONS, "", null, string(R.string.ui_no_sessions_found), session -> {
            String client = session.optString("client");
            String device = switch (client) {
                case "android" -> "Android";
                case "ios" -> "iPhone";
                case "desktop" -> string(R.string.ui_desktop_app);
                default -> string(R.string.ui_web_browser);
            };
            String icon = switch (client) {
                case "android", "ios" -> "phone";
                case "desktop" -> "monitor";
                default -> "globe";
            };
            boolean current = session.optBoolean("current");
            String lastUsed = date(session, "last_used_at");
            String ip = session.optString("ip", "");
            String detail = WorkspaceScreens.join(lastUsed.isEmpty() ? "" : string(R.string.ui_last_used) + lastUsed, ip);
            String badge = current ? string(R.string.ui_this_device).replaceFirst("^\\s*·\\s*", "") : string(R.string.ui_sign_out);
            View[] trigger = new View[1];
            Runnable revoke = current || session.optString("id").isEmpty() ? null : () -> remove(trigger[0], SESSIONS, session,
                    string(R.string.ui_sign_out), string(R.string.ui_sign_out_this_device), this::sessions);
            trigger[0] = design.item(devices, icon, current ? TEAL : GRAY, device, detail, badge, current ? GREEN : GRAY, revoke);
        });
    }

    private void passkeys() {
        LinearLayout page = app.page(string(R.string.ui_passkeys), true, this::passkeys);
        LinearLayout keys = design.group(page, "");
        list(keys, PASSKEYS, "", null, string(R.string.ui_no_passkeys_found), passkey -> {
            String created = date(passkey, "created_at");
            String lastUsed = date(passkey, "last_used_at");
            String detail = WorkspaceScreens.join(created.isEmpty() ? "" : string(R.string.ui_created) + created,
                    lastUsed.isEmpty() ? "" : string(R.string.ui_last_used) + lastUsed);
            View[] trigger = new View[1];
            Runnable revoke = passkey.optString("id").isEmpty() ? null : () -> remove(trigger[0], PASSKEYS, passkey,
                    string(R.string.ui_remove), string(R.string.ui_remove_this_passkey), this::passkeys);
            trigger[0] = design.item(keys, "key", INDIGO, passkey.optString("name", string(R.string.ui_passkey)),
                    detail, revoke == null ? "" : string(R.string.ui_remove), GRAY, revoke);
        });
    }

    private void list(LinearLayout page, String path, String cursor, View previous, String empty, Consumer<JSONObject> row) {
        String url = cursor.isEmpty() ? path : path + "?cursor=" + enc(cursor);
        View loading = previous == null ? ShellViews.skeletonRows(app, app.theme(), 2) : null;
        if (loading != null) design.addBlock(page, loading, 0);
        else previous.setEnabled(false);
        app.load(() -> app.api.get(url), result -> {
            if (loading != null) page.removeView(loading);
            if (previous != null) page.removeView(previous);
            JSONArray items = result.optJSONArray("data");
            if (cursor.isEmpty() && (items == null || items.length() == 0)) {
                design.empty(page, "lock", empty, null, null);
            }
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject item = items.optJSONObject(i);
                    if (item != null) row.accept(item);
                }
            }
            if (result.isNull("next_cursor")) return;
            String next = result.optString("next_cursor", "");
            if (next.isEmpty() || next.equals(cursor)) return;
            View[] more = new View[1];
            more[0] = design.action(page, string(R.string.ui_load_more), "down", false,
                    () -> list(page, path, next, more[0], empty, row));
        }, error -> {
            if (loading != null) {
                page.removeView(loading);
                View[] retry = new View[1];
                retry[0] = design.action(page, string(R.string.ui_retry), "refresh", false, () -> {
                    page.removeView(retry[0]);
                    list(page, path, cursor, null, empty, row);
                });
            }
            if (previous != null) previous.setEnabled(true);
            showError(error);
        });
    }

    private void remove(View trigger, String path, JSONObject item, String label, String confirm, Runnable reload) {
        String id = item.optString("id", "");
        if (id.isEmpty()) return;
        new AlertDialog.Builder(app).setMessage(confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(label, (dialog, which) -> run(trigger, () -> app.api.delete(path + "/" + enc(id)),
                result -> reload.run()))
            .show();
    }

    private void run(View button, Callable<JSONObject> request, Consumer<JSONObject> done) {
        button.setEnabled(false);
        app.load(request, result -> {
            button.setEnabled(true);
            done.accept(result);
        }, error -> {
            button.setEnabled(true);
            showError(error);
        });
    }

    private void submit(AlertDialog dialog, Callable<JSONObject> request, Consumer<JSONObject> done) {
        if (!app.api.current(securityScope)) {
            dialog.dismiss();
            app.message(string(R.string.ui_your_session_changed_open_security_again));
            return;
        }
        dialog.setCancelable(false);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
        app.load(request, result -> {
            dialog.dismiss();
            done.accept(result);
        }, error -> {
            dialog.setCancelable(true);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
            if (needsSignIn(error)) dialog.dismiss();
            showError(error);
        });
    }

    private void showError(Exception problem) {
        if (needsSignIn(problem)) {
            new AlertDialog.Builder(app)
                .setTitle(string(R.string.ui_sign_in_again))
                .setMessage(string(R.string.ui_open_accounts_and_add_this_same_account_again))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(string(R.string.ui_accounts), (dialog, which) -> app.navigate(app::showAccounts))
                .show();
        } else if (problem instanceof NativeApi.Error error && error.getMessage() != null) {
            app.message(error.getMessage());
        } else {
            app.message(string(R.string.ui_the_security_request_couldn_t_finish_try_again));
        }
    }

    private static boolean needsSignIn(Exception error) {
        return error instanceof NativeApi.Error problem && ("reauth_required".equals(problem.code) || "mfa_required".equals(problem.code));
    }

    private AlertDialog secureDialog(String title, LinearLayout body, String action, boolean cancel) {
        ScrollView scroll = new ScrollView(app);
        scroll.addView(body);
        AlertDialog.Builder builder = new AlertDialog.Builder(app).setTitle(title).setView(scroll)
            .setPositiveButton(action, null).setCancelable(cancel);
        if (cancel) builder.setNegativeButton(android.R.string.cancel, null);
        AlertDialog dialog = builder.create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setCanceledOnTouchOutside(false);
        LinearLayout anchor = securityPage;
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View attached) {}
            @Override public void onViewDetachedFromWindow(View detached) { dialog.dismiss(); }
        };
        anchor.addOnAttachStateChangeListener(listener);
        dialog.setOnDismissListener(ignored -> anchor.removeOnAttachStateChangeListener(listener));
        dialog.show();
        return dialog;
    }

    private LinearLayout form() {
        LinearLayout layout = new LinearLayout(app);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * app.getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding / 2, padding, 0);
        return layout;
    }

    private LinearLayout protectedForm() {
        LinearLayout layout = form();
        layout.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        return layout;
    }

    private EditText passwordField(LinearLayout form, String hint, boolean fresh) {
        EditText field = app.input(form, hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setAutofillHints(fresh ? "newPassword" : "password");
        return field;
    }

    private EditText codeField(LinearLayout form, boolean enrolling) {
        EditText field = app.input(form, enrolling ? string(R.string.ui_six_digit_code) : string(R.string.ui_verification_or_recovery_code));
        field.setInputType(enrolling ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD
            : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSingleLine(true);
        field.setSaveEnabled(false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(enrolling ? 6 : 64)});
        return field;
    }

    private void sensitiveText(LinearLayout body, String value) {
        TextView text = app.text(body, value, 16);
        text.setTypeface(Typeface.MONOSPACE);
        text.setSaveEnabled(false);
        text.setTextIsSelectable(false);
    }

    private static String value(EditText field) { return field.getText().toString(); }

    private static String date(JSONObject item, String field) {
        if (item.isNull(field)) return "";
        try {
            return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date.from(Instant.parse(item.optString(field))));
        } catch (DateTimeParseException invalidOrMissing) {
            return "";
        }
    }

}
