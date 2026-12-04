package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

/** Sign-in, registration, password reset, 2FA, and account linking matching iOS AuthScene + AuthFlowView. */
final class AuthScreen {
    private static final String AUTH = "/v1/auth";
    private static final List<String> PROVIDERS = Arrays.asList("google", "microsoft", "github", "x", "oidc");
    private static final long OAUTH_LIFETIME_MS = 10 * 60 * 1000;
    private static final String VERIFIER_STATE = "auth.oauth.verifier";
    private static final String EXPIRY_STATE = "auth.oauth.expiry";

    private enum Scene {
        ROADSIDE("roadside", 0xFF13348C, 0.30f),
        MEADOW("meadow", 0xFF2C5FA8, 0.30f),
        BIG_CLOUD("big-cloud", 0xFF3466B0, 0.04f),
        SKY_FIELDS("sky-fields", 0xFF2F63B4, 0.35f);

        private final String image;
        private final int sky;
        private final float focus;

        Scene(String image, int sky, float focus) {
            this.image = image;
            this.sky = sky;
            this.focus = focus;
        }
    }
    private enum Step { SIGN_IN, REGISTER, FORGOT, MFA, LINK }

    private final MainActivity app;
    private final TurnstileChallenge challenge;
    private JSONObject config;
    private String configError;
    private String pendingVerifier;
    private long pendingExpiry;
    private int view;
    private boolean busy;
    private boolean closed;
    private boolean showingAuth;
    private boolean emailOpen;
    private Step currentStep = Step.SIGN_IN;
    private String draftEmail = "";

    AuthScreen(MainActivity app) {
        this.app = app;
        this.challenge = new TurnstileChallenge(app);
    }

    void restore(Bundle state) {
        if (state != null && state.getLong(EXPIRY_STATE) > System.currentTimeMillis()) {
            pendingVerifier = state.getString(VERIFIER_STATE);
            pendingExpiry = state.getLong(EXPIRY_STATE);
        }
    }

    void save(Bundle state) {
        if (pendingVerifier != null && pendingExpiry > System.currentTimeMillis()) {
            state.putString(VERIFIER_STATE, pendingVerifier);
            state.putLong(EXPIRY_STATE, pendingExpiry);
        }
    }

    void close() {
        closed = true;
        showingAuth = false;
        challenge.close();
        pendingVerifier = null;
    }

    void dismiss() {
        showingAuth = false;
        currentStep = Step.SIGN_IN;
        challenge.close();
    }

    boolean handleBack() {
        if (!showingAuth) return false;
        if (currentStep != Step.SIGN_IN) {
            showLogin();
            return true;
        }
        if (emailOpen && hasOAuthProviders()) {
            emailOpen = false;
            showLogin();
            return true;
        }
        return false;
    }

    void show() {
        showingAuth = true;
        currentStep = Step.SIGN_IN;
        if (config != null) {
            showLogin();
            return;
        }
        configError = null;
        renderSignInLoading();
        request(() -> app.api.get(AUTH + "/config"), result -> {
            config = result;
            configError = null;
            emailOpen = !hasOAuthProviders();
            showLogin();
        }, error -> {
            configError = error.getMessage();
            renderSignInLoading();
        });
    }

    private boolean hasOAuthProviders() {
        return !supportedProviders().isEmpty();
    }

    private List<JSONObject> supportedProviders() {
        List<JSONObject> list = new ArrayList<>();
        JSONArray providers = config == null ? null : config.optJSONArray("providers");
        if (providers == null) return list;
        for (int i = 0; i < providers.length(); i++) {
            JSONObject p = providers.optJSONObject(i);
            if (p != null && PROVIDERS.contains(p.optString("id"))) list.add(p);
        }
        return list;
    }

    private void renderSignInLoading() {
        ShellTheme t = app.theme();
        SceneHost host = openScene(true);
        if (configError != null && !configError.isEmpty()) {
            host.panel.addView(ShellViews.emptyState(app, t, "wifi_off",
                    string(R.string.shell_cannot_reach, app.displayHost()),
                    configError,
                    label(R.string.auth_try_again),
                    () -> { if (!busy) show(); }));
        } else {
            LinearLayout wrap = ShellViews.vertical(app);
            wrap.setGravity(Gravity.CENTER_HORIZONTAL);
            wrap.setPadding(0, t.dp(24), 0, t.dp(28));
            ProgressBar spinner = new ProgressBar(app);
            wrap.addView(spinner, new LinearLayout.LayoutParams(t.dp(32), t.dp(32)));
            TextView loading = ShellViews.text(app, t, label(R.string.auth_loading), 14, t.fg3, t.regular);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = t.dp(12);
            wrap.addView(loading, lp);
            host.panel.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void showLogin() {
        showingAuth = true;
        currentStep = Step.SIGN_IN;
        ShellTheme t = app.theme();
        boolean hasChoices = hasOAuthProviders();
        boolean passwordLogin = config != null && config.optBoolean("password_login");
        if (!passwordLogin) emailOpen = false;
        boolean showChoices = hasChoices && !emailOpen;
        SceneHost host = openScene(showChoices);

        if (hasChoices && emailOpen) {
            LinearLayout backRow = ShellViews.horizontal(app);
            backRow.setPadding(0, t.dp(2), t.dp(8), t.dp(6));
            backRow.setOnClickListener(v -> {
                emailOpen = false;
                showLogin();
            });
            ImageView chev = ShellViews.glyph(app, t, "back", t.fg3, 14);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(t.dp(14), t.dp(14));
            cLp.setMarginEnd(t.dp(4));
            backRow.addView(chev, cLp);
            backRow.addView(ShellViews.text(app, t, string(R.string.shell_all_sign_in_options), 13.5f, t.fg3, t.medium));
            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(-2, -2);
            brLp.bottomMargin = t.dp(6);
            host.panel.addView(backRow, brLp);
        }

        TextView heading = ShellViews.text(app, t, label(R.string.auth_title), 21, t.fg, t.semibold);
        heading.setLetterSpacing(-0.02f);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.bottomMargin = t.dp(14);
        host.panel.addView(heading, hLp);

        LinearLayout errorBanner = ShellViews.formError(app, t);

        if (showChoices) {
            for (JSONObject provider : supportedProviders()) {
                String id = provider.optString("id");
                String name = provider.optString("name", id);
                LinearLayout btn = providerButton(t, id, label(R.string.auth_oauth, name), () -> startOAuth(id, errorBanner));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, t.dp(50));
                lp.bottomMargin = t.dp(10);
                host.panel.addView(btn, lp);
            }
            if (config.optBoolean("password_login")) {
                LinearLayout emailBtn = ShellViews.inkButton(app, t, string(R.string.shell_continue_with_email), "mail", () -> {
                    emailOpen = true;
                    showLogin();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, t.dp(50));
                lp.bottomMargin = t.dp(6);
                host.panel.addView(emailBtn, lp);
            }
        } else if (config.optBoolean("password_login")) {
            ShellViews.Field emailField = new ShellViews.Field(app, t, label(R.string.auth_email), "you@company.com", false);
            configureEmail(emailField.input);
            emailField.input.setText(draftEmail);
            emailField.input.setSelection(emailField.input.length());
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
            eLp.bottomMargin = t.dp(12);
            host.panel.addView(emailField.container, eLp);

            ShellViews.Field passField = new ShellViews.Field(app, t, label(R.string.auth_password), "", true);
            configurePassword(passField.input, false);
            passField.input.setImeOptions(EditorInfo.IME_ACTION_GO);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
            pLp.bottomMargin = t.dp(8);
            host.panel.addView(passField.container, pLp);

            LinearLayout forgotWrap = ShellViews.horizontal(app);
            forgotWrap.setGravity(Gravity.END);
            TextView forgot = ShellViews.text(app, t, string(R.string.shell_forgot_question), 13.5f, t.fg3, t.medium);
            forgot.setPadding(t.dp(4), t.dp(4), t.dp(4), t.dp(8));
            forgot.setOnClickListener(v -> {
                draftEmail = value(emailField.input).trim();
                showForgot(draftEmail);
            });
            forgotWrap.addView(forgot);
            host.panel.addView(forgotWrap, new LinearLayout.LayoutParams(-1, -2));

            Runnable doLogin = () -> {
                String address = value(emailField.input).trim();
                String secret = value(passField.input);
                draftEmail = address;
                if (address.isEmpty() || secret.isEmpty()) {
                    ShellViews.setFormError(errorBanner, label(R.string.auth_required));
                    return;
                }
                ShellViews.setFormError(errorBanner, null);
                submitWithChallenge("login", AUTH + "/login",
                        NativeApi.data("email", address, "password", secret), this::complete, errorBanner);
            };

            passField.input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    doLogin.run();
                    return true;
                }
                return false;
            });

            LinearLayout signInBtn = ShellViews.inkButton(app, t, label(R.string.auth_title), null, doLogin);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, t.dp(48));
            sLp.topMargin = t.dp(4);
            sLp.bottomMargin = t.dp(6);
            host.panel.addView(signInBtn, sLp);
        }

        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.topMargin = t.dp(6);
        host.panel.addView(errorBanner, errLp);

        if (config.optBoolean("signup_enabled")) {
            LinearLayout signupRow = ShellViews.horizontal(app);
            signupRow.setGravity(Gravity.CENTER);
            signupRow.setPadding(0, t.dp(12), 0, t.dp(4));
            signupRow.addView(ShellViews.text(app, t, string(R.string.shell_new_here) + " ", 14, t.fg3, t.regular));
            TextView createLink = ShellViews.text(app, t, label(R.string.auth_register), 14, t.fg, t.semibold);
            createLink.setPadding(t.dp(4), t.dp(4), t.dp(4), t.dp(4));
            createLink.setOnClickListener(v -> showRegister());
            signupRow.addView(createLink);
            host.panel.addView(signupRow, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void showRegister() {
        showingAuth = true;
        currentStep = Step.REGISTER;
        ShellTheme t = app.theme();
        SceneHost host = openSubScene(Scene.MEADOW,
                string(R.string.shell_create_your_account),
                string(R.string.shell_create_account_subtitle, app.displayHost()));

        ShellViews.Field nameField = new ShellViews.Field(app, t, label(R.string.auth_name), "Ada Lovelace", false);
        nameField.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameField.input.setAutofillHints("name");
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
        nLp.bottomMargin = t.dp(12);
        host.panel.addView(nameField.container, nLp);

        ShellViews.Field emailField = new ShellViews.Field(app, t, string(R.string.shell_work_email), "you@company.com", false);
        configureEmail(emailField.input);
        emailField.input.setText(draftEmail);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
        eLp.bottomMargin = t.dp(12);
        host.panel.addView(emailField.container, eLp);

        ShellViews.Field passField = new ShellViews.Field(app, t, label(R.string.auth_password), "", true);
        configurePassword(passField.input, true);
        host.panel.addView(passField.container, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = ShellViews.text(app, t, string(R.string.shell_password_min), 12.5f, t.fg3, t.regular);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = t.dp(6);
        hLp.bottomMargin = t.dp(10);
        host.panel.addView(hint, hLp);

        passField.input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                int len = s == null ? 0 : s.length();
                if (len == 0) {
                    hint.setText(string(R.string.shell_password_min));
                    hint.setVisibility(View.VISIBLE);
                } else if (len < 12) {
                    hint.setText(string(R.string.shell_password_more, 12 - len));
                    hint.setVisibility(View.VISIBLE);
                } else if (len > 128) {
                    hint.setText(string(R.string.shell_password_max));
                    hint.setVisibility(View.VISIBLE);
                } else {
                    hint.setVisibility(View.GONE);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        LinearLayout errorBanner = ShellViews.formError(app, t);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.bottomMargin = t.dp(10);
        host.panel.addView(errorBanner, errLp);

        LinearLayout submit = ShellViews.inkButton(app, t, label(R.string.auth_register), null, () -> {
            String displayName = value(nameField.input).trim();
            String address = value(emailField.input).trim();
            String secret = value(passField.input);
            if (displayName.isEmpty() || address.isEmpty() || secret.isEmpty()) {
                ShellViews.setFormError(errorBanner, label(R.string.auth_required));
                return;
            }
            if (secret.length() < 12) {
                ShellViews.setFormError(errorBanner, string(R.string.shell_password_min));
                return;
            }
            ShellViews.setFormError(errorBanner, null);
            submitWithChallenge("register", AUTH + "/register",
                    NativeApi.data("email", address, "name", displayName, "password", secret), this::complete, errorBanner);
        });
        host.panel.addView(submit, new LinearLayout.LayoutParams(-1, t.dp(48)));
    }

    private void showForgot(String address) {
        showForgotStep(address, false);
    }

    private void showForgotStep(String address, boolean sent) {
        showingAuth = true;
        currentStep = Step.FORGOT;
        ShellTheme t = app.theme();
        String title = sent ? string(R.string.shell_check_your_email) : string(R.string.shell_reset_password_title);
        String subtitle = sent
                ? string(R.string.shell_reset_sent_detail, address)
                : string(R.string.shell_reset_password_subtitle);
        SceneHost host = openSubScene(Scene.BIG_CLOUD, title, subtitle);

        if (sent) {
            LinearLayout notice = ShellViews.notice(app, t, label(R.string.auth_reset_sent), ShellTheme.Tone.GREEN);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
            nLp.bottomMargin = t.dp(16);
            host.panel.addView(notice, nLp);
            host.panel.addView(ShellViews.inkButton(app, t, label(R.string.auth_back), null, this::showLogin),
                    new LinearLayout.LayoutParams(-1, t.dp(48)));
            return;
        }

        ShellViews.Field emailField = new ShellViews.Field(app, t, label(R.string.auth_email), "you@company.com", false);
        configureEmail(emailField.input);
        emailField.input.setText(address);
        emailField.input.setSelection(emailField.input.length());
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
        eLp.bottomMargin = t.dp(12);
        host.panel.addView(emailField.container, eLp);

        LinearLayout errorBanner = ShellViews.formError(app, t);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.bottomMargin = t.dp(10);
        host.panel.addView(errorBanner, errLp);

        host.panel.addView(ShellViews.inkButton(app, t, label(R.string.auth_send_reset), null, () -> {
            String target = value(emailField.input).trim();
            if (target.isEmpty()) {
                ShellViews.setFormError(errorBanner, label(R.string.auth_required));
                return;
            }
            ShellViews.setFormError(errorBanner, null);
            submitWithChallenge("password_forgot", AUTH + "/password/forgot",
                    NativeApi.data("email", target), ignored -> showForgotStep(target, true), errorBanner);
        }), new LinearLayout.LayoutParams(-1, t.dp(48)));
    }

    private void showMfa(String token) {
        showMfaStep(token, false);
    }

    private void showMfaStep(String token, boolean recovery) {
        showingAuth = true;
        currentStep = Step.MFA;
        ShellTheme t = app.theme();
        SceneHost host = openSubScene(Scene.SKY_FIELDS,
                string(R.string.shell_two_factor_title),
                recovery ? string(R.string.shell_recovery_subtitle) : string(R.string.shell_two_factor_subtitle));

        ShellViews.Field codeField = new ShellViews.Field(app, t,
                recovery ? string(R.string.shell_recovery_code) : string(R.string.shell_code),
                recovery ? "xxxx-xxxx-xxxx-xxxx" : "123456", false);
        codeField.input.setInputType(recovery
                ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                : InputType.TYPE_CLASS_NUMBER);
        codeField.input.setTypeface(t.mono);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
        cLp.bottomMargin = t.dp(12);
        host.panel.addView(codeField.container, cLp);

        LinearLayout errorBanner = ShellViews.formError(app, t);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.bottomMargin = t.dp(10);
        host.panel.addView(errorBanner, errLp);

        Runnable submitCode = () -> {
            String entered = value(codeField.input).trim();
            if (entered.isEmpty()) {
                ShellViews.setFormError(errorBanner, label(R.string.auth_required));
                return;
            }
            ShellViews.setFormError(errorBanner, null);
            request(() -> app.api.post(AUTH + "/mfa", NativeApi.data("mfa_token", token, "code", entered)),
                    this::complete,
                    error -> {
                        ShellViews.setFormError(errorBanner, error.getMessage());
                        codeField.input.setText("");
                    });
        };

        if (!recovery) {
            codeField.input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (s != null && s.length() == 6 && s.toString().matches("\\d{6}") && !busy) {
                        submitCode.run();
                    }
                }
                @Override public void afterTextChanged(Editable s) {}
            });
        }

        LinearLayout verifyBtn = ShellViews.inkButton(app, t, string(R.string.shell_verify), null, submitCode);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(-1, t.dp(48));
        vLp.bottomMargin = t.dp(12);
        host.panel.addView(verifyBtn, vLp);

        TextView toggleMode = ShellViews.text(app, t,
                recovery ? string(R.string.shell_use_authenticator_code) : string(R.string.shell_use_recovery_code),
                14, t.fg3, t.medium);
        toggleMode.setGravity(Gravity.CENTER);
        toggleMode.setPadding(t.dp(8), t.dp(8), t.dp(8), t.dp(8));
        toggleMode.setOnClickListener(v -> showMfaStep(token, !recovery));
        host.panel.addView(toggleMode, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showLink(String token, String email) {
        showingAuth = true;
        currentStep = Step.LINK;
        ShellTheme t = app.theme();
        SceneHost host = openSubScene(Scene.SKY_FIELDS,
                string(R.string.shell_link_account_title),
                string(R.string.shell_link_account_subtitle, email));

        ShellViews.Field passField = new ShellViews.Field(app, t, label(R.string.auth_password), "", true);
        configurePassword(passField.input, false);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
        pLp.bottomMargin = t.dp(12);
        host.panel.addView(passField.container, pLp);

        LinearLayout errorBanner = ShellViews.formError(app, t);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
        errLp.bottomMargin = t.dp(10);
        host.panel.addView(errorBanner, errLp);

        host.panel.addView(ShellViews.inkButton(app, t, string(R.string.shell_link_and_sign_in), null, () -> {
            String secret = value(passField.input);
            if (secret.isEmpty()) {
                ShellViews.setFormError(errorBanner, label(R.string.auth_required));
                return;
            }
            ShellViews.setFormError(errorBanner, null);
            request(() -> app.api.post(AUTH + "/oauth/link", NativeApi.data("link_token", token, "password", secret)),
                    this::complete,
                    error -> ShellViews.setFormError(errorBanner, error.getMessage()));
        }), new LinearLayout.LayoutParams(-1, t.dp(48)));
    }

    // --- Scene scaffold (iOS AuthScene + AuthPanel + HeroCards) ---

    private SceneHost openScene(boolean showHeroCards) {
        view++;
        busy = false;
        boolean adding = app.isAddingAccount();

        String heroTitle = adding ? string(R.string.shell_add_account_title) : string(R.string.shell_hero_title);
        String heroSub = emailOpen ? null : string(adding ? R.string.shell_add_account_subtitle : R.string.shell_hero_subtitle);
        return buildScene(Scene.ROADSIDE, true, false, showHeroCards, heroTitle, heroSub);
    }

    private SceneHost openSubScene(Scene scene, String title, String subtitle) {
        view++;
        busy = false;
        return buildScene(scene, false, true, false, title, subtitle);
    }

    private SceneHost buildScene(Scene scene, boolean isRootSignIn, boolean showBack,
                                 boolean showHeroCards, String title, String subtitle) {
        ShellTheme t = app.theme();
        app.setLightStatusBar(true);

        final LinearLayout[] topInsetTarget = new LinearLayout[1];
        final LinearLayout[] bottomInsetTarget = new LinearLayout[1];
        final View[] heroCardHolder = new View[1];

        FrameLayout root = app.fullBleedHost(insets -> {
            if (topInsetTarget[0] != null) {
                topInsetTarget[0].setPadding(insets[0] + t.dp(24), insets[1] + t.dp(12), insets[2] + t.dp(24), t.dp(20));
            }
            if (bottomInsetTarget[0] != null) {
                bottomInsetTarget[0].setPadding(insets[0] + t.dp(24), t.dp(26), insets[2] + t.dp(24), insets[3] + t.dp(18));
            }
            if (heroCardHolder[0] != null) {
                heroCardHolder[0].setVisibility(insets[4] == 1 ? View.GONE : View.VISIBLE);
            }
        });

        SkyBackdropView backdrop = new SkyBackdropView(app, scene, t.dark);
        FrameLayout.LayoutParams paintingSize = new FrameLayout.LayoutParams(-1, t.dp(240), Gravity.TOP);
        root.addView(backdrop, paintingSize);

        ScrollView scroll = new ScrollView(app);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout column = ShellViews.vertical(app);

        // Hero block over sky
        LinearLayout hero = ShellViews.vertical(app);
        hero.setPadding(t.dp(24), t.dp(36), t.dp(24), t.dp(20));
        topInsetTarget[0] = hero;

        LinearLayout topRow = ShellViews.horizontal(app);
        if (showBack) {
            ImageButton backBtn = new ImageButton(app);
            backBtn.setImageDrawable(new UiIcon("back", Color.WHITE, t.dp(18)));
            backBtn.setBackground(t.ripple(0x2EFFFFFF, 0x38FFFFFF, 19));
            backBtn.setContentDescription(label(R.string.auth_back));
            backBtn.setOnClickListener(v -> showLogin());
            topRow.addView(backBtn, new LinearLayout.LayoutParams(t.dp(38), t.dp(38)));
        } else {
            // Host pill matching iOS ServerChip
            LinearLayout chip = ShellViews.horizontal(app);
            chip.setPaddingRelative(t.dp(12), 0, t.dp(12), 0);
            chip.setBackground(t.rounded(0x28FFFFFF, 0x38FFFFFF, 19));
            ImageView mark = ShellViews.glyph(app, t, "logo", Color.WHITE, 14);
            LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(t.dp(14), t.dp(14));
            mLp.setMarginEnd(t.dp(7));
            chip.addView(mark, mLp);
            chip.addView(ShellViews.singleLine(app, t, app.displayHost(), 13.5f, Color.WHITE, t.medium));
            if (BuildConfig.API_ORIGIN.startsWith("https://")) {
                TextView hosted = ShellViews.text(app, t, " · " + string(R.string.shell_hosted), 11.5f, 0xC8FFFFFF, t.medium);
                chip.addView(hosted);
            }
            topRow.addView(chip, new LinearLayout.LayoutParams(-2, t.dp(36)));
        }
        topRow.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
        if (isRootSignIn && app.isAddingAccount()) {
            ImageButton closeBtn = new ImageButton(app);
            closeBtn.setImageDrawable(new UiIcon("close", Color.WHITE, t.dp(16)));
            closeBtn.setBackground(t.ripple(0x2EFFFFFF, 0x38FFFFFF, 19));
            closeBtn.setContentDescription(string(R.string.ui_close));
            closeBtn.setOnClickListener(v -> app.cancelAddAccount());
            topRow.addView(closeBtn, new LinearLayout.LayoutParams(t.dp(38), t.dp(38)));
        }
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, -2);
        trLp.bottomMargin = t.dp(isRootSignIn ? 22 : 16);
        hero.addView(topRow, trLp);

        if (isRootSignIn) {
            LinearLayout wordmark = ShellViews.horizontal(app);
            ImageView logo = ShellViews.glyph(app, t, "logo", Color.WHITE, 22);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(t.dp(22), t.dp(22));
            lLp.setMarginEnd(t.dp(8));
            wordmark.addView(logo, lLp);
            TextView brand = ShellViews.text(app, t, "HeyKefu", 20.5f, Color.WHITE, t.semibold);
            brand.setLetterSpacing(-0.03f);
            wordmark.addView(brand);
            LinearLayout.LayoutParams wmLp = new LinearLayout.LayoutParams(-2, -2);
            wmLp.bottomMargin = t.dp(12);
            hero.addView(wordmark, wmLp);
        }

        TextView heroTitleView = ShellViews.text(app, t, title, 29, Color.WHITE, t.semibold);
        heroTitleView.setLetterSpacing(-0.028f);
        heroTitleView.setLineSpacing(t.dp(2), 1.04f);
        heroTitleView.setShadowLayer(t.dp(10), 0, t.dp(2), 0x550A1F55);
        hero.addView(heroTitleView, new LinearLayout.LayoutParams(-1, -2));

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subView = ShellViews.text(app, t, subtitle, 15, 0xDBFFFFFF, t.regular);
            subView.setLineSpacing(t.dp(2), 1.08f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = t.dp(8);
            hero.addView(subView, sLp);
        }
        column.addView(hero, new LinearLayout.LayoutParams(-1, -2));

        // Flexible spacer + optional HeroCards decoration
        FrameLayout middle = new FrameLayout(app);
        if (showHeroCards) {
            View cards = buildHeroCards(t);
            heroCardHolder[0] = cards;
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
            cLp.setMargins(t.dp(22), t.dp(4), t.dp(22), t.dp(18));
            middle.addView(cards, cLp);
        }
        column.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1f));

        // Bottom rounded white sheet (iOS AuthPanel: 30dp top radii)
        LinearLayout panel = ShellViews.vertical(app);
        panel.setBackground(t.topRounded(t.surface, Color.TRANSPARENT, 30));
        panel.setElevation(t.dp(12));
        panel.setPadding(t.dp(24), t.dp(26), t.dp(24), t.dp(24));
        bottomInsetTarget[0] = panel;
        column.addView(panel, new LinearLayout.LayoutParams(-1, -2));

        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        View.OnLayoutChangeListener fitPainting = (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int height = Math.max(hero.getBottom() + t.dp(24), root.getHeight() - panel.getHeight() + t.dp(40));
            height = Math.min(root.getHeight(), Math.max(t.dp(240), height));
            if (height != paintingSize.height) {
                paintingSize.height = height;
                backdrop.setLayoutParams(paintingSize);
            }
        };
        root.addOnLayoutChangeListener(fitPainting);
        panel.addOnLayoutChangeListener(fitPainting);
        return new SceneHost(panel);
    }

    /** Floating sample ticket card + Ollie draft reply card matching iOS HeroCards. */
    private View buildHeroCards(ShellTheme t) {
        FrameLayout stack = new FrameLayout(app);
        stack.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int cardBg = t.dark ? 0xD8202228 : 0xE8FFFFFF;
        int cardStroke = t.dark ? 0x40FFFFFF : 0x66FFFFFF;

        // Customer ticket card
        LinearLayout ticketCard = ShellViews.horizontal(app);
        ticketCard.setGravity(Gravity.TOP);
        ticketCard.setPadding(t.dp(12), t.dp(11), t.dp(12), t.dp(11));
        ticketCard.setBackground(t.rounded(cardBg, cardStroke, 18));
        ticketCard.setElevation(t.dp(4));

        TextView av = ShellViews.avatar(app, t, string(R.string.shell_hero_sample_customer), "dana", 30);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(t.dp(30), t.dp(30));
        avLp.setMarginEnd(t.dp(10));
        ticketCard.addView(av, avLp);

        LinearLayout info = ShellViews.vertical(app);
        LinearLayout top = ShellViews.horizontal(app);
        top.addView(ShellViews.singleLine(app, t, string(R.string.shell_hero_sample_customer), 13, t.fg, t.semibold),
                new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(ShellViews.text(app, t, "2m", 11, t.fg3, t.mono));
        info.addView(top, new LinearLayout.LayoutParams(-1, -2));

        TextView subj = ShellViews.singleLine(app, t, string(R.string.shell_hero_sample_subject), 12.5f, t.fg2, t.regular);
        LinearLayout.LayoutParams subjLp = new LinearLayout.LayoutParams(-1, -2);
        subjLp.topMargin = t.dp(3);
        info.addView(subj, subjLp);

        LinearLayout pills = ShellViews.horizontal(app);
        pills.addView(ShellViews.tonePill(app, t, string(R.string.ui_open), ShellTheme.Tone.BLUE));
        TextView billPill = ShellViews.tonePill(app, t, string(R.string.shell_hero_sample_tag), ShellTheme.Tone.INDIGO);
        LinearLayout.LayoutParams bpLp = new LinearLayout.LayoutParams(-2, -2);
        bpLp.setMarginStart(t.dp(6));
        pills.addView(billPill, bpLp);
        LinearLayout.LayoutParams pillsLp = new LinearLayout.LayoutParams(-1, -2);
        pillsLp.topMargin = t.dp(6);
        info.addView(pills, pillsLp);

        ticketCard.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        FrameLayout.LayoutParams tcLp = new FrameLayout.LayoutParams(t.dp(274), -2, Gravity.TOP | Gravity.START);
        stack.addView(ticketCard, tcLp);

        // Ollie drafted reply card
        LinearLayout ollieCard = ShellViews.horizontal(app);
        ollieCard.setPadding(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        ollieCard.setBackground(t.rounded(cardBg, cardStroke, 16));
        ollieCard.setElevation(t.dp(6));
        ImageView ollieIcon = ShellViews.glyph(app, t, "ollie", t.dark ? 0xFFB7A3FF : 0xFF7048E8, 24);
        LinearLayout.LayoutParams oiLp = new LinearLayout.LayoutParams(t.dp(24), t.dp(24));
        oiLp.setMarginEnd(t.dp(10));
        ollieCard.addView(ollieIcon, oiLp);
        LinearLayout ollieCopy = ShellViews.vertical(app);
        ollieCopy.addView(ShellViews.singleLine(app, t, string(R.string.shell_hero_ollie_title), 12.5f, t.fg, t.semibold));
        TextView reply = ShellViews.singleLine(app, t, string(R.string.shell_hero_ollie_preview), 12, t.fg2, t.regular);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
        rLp.topMargin = t.dp(2);
        ollieCopy.addView(reply, rLp);
        ollieCard.addView(ollieCopy, new LinearLayout.LayoutParams(0, -2, 1f));

        FrameLayout.LayoutParams ocLp = new FrameLayout.LayoutParams(t.dp(256), -2, Gravity.TOP | Gravity.END);
        ocLp.topMargin = t.dp(86);
        stack.addView(ollieCard, ocLp);

        if (!ShellTheme.reduceMotion(app)) {
            floatCard(ticketCard, 0);
            floatCard(ollieCard, 1200);
        }
        return stack;
    }

    private void floatCard(View card, long delayMs) {
        ObjectAnimator anim = ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, -app.dp(3), app.dp(3));
        anim.setDuration(3000);
        anim.setStartDelay(delayMs);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { anim.start(); }
            @Override public void onViewDetachedFromWindow(View v) { anim.cancel(); }
        });
    }

    private LinearLayout providerButton(ShellTheme t, String id, String label, Runnable action) {
        LinearLayout btn = ShellViews.horizontal(app);
        btn.setGravity(Gravity.CENTER);
        btn.setPaddingRelative(t.dp(16), t.dp(10), t.dp(16), t.dp(10));
        btn.setBackground(t.ripple(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setOnClickListener(v -> action.run());
        View glyph = ShellViews.providerGlyph(app, t, id);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
        gLp.setMarginEnd(t.dp(10));
        btn.addView(glyph, gLp);
        btn.addView(ShellViews.text(app, t, label, 15, t.fg, t.medium));
        return btn;
    }

    // --- Auth protocol (preserved identically) ---

    private void submitWithChallenge(String action, String endpoint, JSONObject body,
                                     Consumer<JSONObject> success, LinearLayout errorBanner) {
        if (busy || challenge.isOpen()) return;
        if (config == null || config.isNull("turnstile_site_key") || config.optString("turnstile_site_key").isEmpty()) {
            request(() -> app.api.post(endpoint, body), success, error -> ShellViews.setFormError(errorBanner, error.getMessage()));
            return;
        }
        challenge.show(action, token -> request(() -> {
            body.put("turnstile_token", token);
            return app.api.post(endpoint, body);
        }, success, error -> ShellViews.setFormError(errorBanner, error.getMessage())));
    }

    private void startOAuth(String provider, LinearLayout errorBanner) {
        if (busy || challenge.isOpen()) return;
        byte[] entropy = new byte[32];
        new SecureRandom().nextBytes(entropy);
        String verifier = encode(entropy);
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            ShellViews.setFormError(errorBanner, label(R.string.auth_oauth_failed));
            return;
        }
        pendingVerifier = verifier;
        pendingExpiry = System.currentTimeMillis() + OAUTH_LIFETIME_MS;
        Uri url = Uri.parse(app.api.origin() + AUTH + "/oauth/" + provider + "/start").buildUpon()
                .appendQueryParameter("client", "native")
                .appendQueryParameter("code_challenge", encode(digest))
                .appendQueryParameter("redirect_to", "/app/")
                .build();
        app.openBrowser(url.toString());
    }

    void handleCallback(Uri uri) {
        if (closed || uri == null || !"opendesk".equals(uri.getScheme()) || !"auth".equals(uri.getEncodedAuthority())
                || !"/callback".equals(uri.getEncodedPath()) || uri.getEncodedFragment() != null) return;
        if (pendingVerifier == null || pendingExpiry < System.currentTimeMillis()) {
            app.message(label(R.string.auth_oauth_expired));
            return;
        }
        String verifier = pendingVerifier;
        pendingVerifier = null;
        pendingExpiry = 0;
        String code = uri.getQueryParameter("code");
        if (uri.getQueryParameter("error") != null || code == null || !code.matches("[A-Za-z0-9_-]{1,200}")) {
            app.message(label(R.string.auth_oauth_failed));
            return;
        }
        view++;
        busy = false;
        challenge.close();
        request(() -> app.api.post(AUTH + "/oauth/exchange",
                NativeApi.data("code", code, "code_verifier", verifier)), this::complete, error -> app.message(error.getMessage()));
    }

    private void complete(JSONObject result) {
        if (result.optBoolean("link_required") && !result.optString("link_token").isEmpty()) {
            showLink(result.optString("link_token"), result.optString("email"));
        } else if (result.optBoolean("mfa_required") && !result.optString("mfa_token").isEmpty()) {
            showMfa(result.optString("mfa_token"));
        } else if (!result.optString("access_token").isEmpty() && !result.optString("refresh_token").isEmpty()) {
            config = null;
            pendingVerifier = null;
            showingAuth = false;
            app.signedIn(result);
            JSONObject user = result.optJSONObject("user");
            if (result.optBoolean("change_password")) {
                app.message(label(R.string.auth_change_password));
            } else if (user != null && !user.optBoolean("email_verified")) {
                app.message(label(R.string.auth_verify_email));
            }
        } else {
            app.message(label(R.string.auth_unavailable));
        }
    }

    private void request(Callable<JSONObject> work, Consumer<JSONObject> success, Consumer<Exception> onError) {
        if (busy || closed) return;
        int requestView = view;
        busy = true;
        app.load(() -> {
            try {
                return work.call();
            } catch (Exception error) {
                app.runOnUiThread(() -> {
                    if (view == requestView) busy = false;
                });
                throw error;
            }
        }, result -> {
            if (closed || view != requestView) return;
            busy = false;
            success.accept(result);
        }, error -> {
            if (closed || view != requestView) return;
            busy = false;
            if (onError != null) onError.accept(error);
            else app.message(error.getMessage());
        });
    }

    private static void configureEmail(EditText field) {
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        field.setAutofillHints("emailAddress", "username");
    }

    private static void configurePassword(EditText field, boolean fresh) {
        field.setAutofillHints(fresh ? "newPassword" : "password");
    }

    private String label(int id, Object... values) {
        return app.getString(id, values);
    }

    private static String value(EditText field) {
        return field.getText().toString();
    }

    private static String encode(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private record SceneHost(LinearLayout panel) {}

    /** The shared iOS painting, cropped around the open sky behind the white title. */
    private static final class SkyBackdropView extends View {
        private final Scene scene;
        private final boolean dark;
        private final Bitmap painting;
        private final RectF frame = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Shader veilShader;

        SkyBackdropView(Context context, Scene scene, boolean dark) {
            super(context);
            this.scene = scene;
            this.dark = dark;
            painting = loadPainting(context, scene.image);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private static Bitmap loadPainting(Context context, String image) {
            try (InputStream stream = context.getAssets().open("painting-" + image + ".imageset/" + image + ".jpg")) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 2;
                return BitmapFactory.decodeStream(stream, null, options);
            } catch (IOException missing) {
                return null;
            }
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w <= 0 || h <= 0) return;
            if (painting != null) {
                float scale = Math.max((float) w / painting.getWidth(), (float) h / painting.getHeight());
                float width = painting.getWidth() * scale;
                float left = (w - width) * scene.focus;
                frame.set(left, 0, left + width, painting.getHeight() * scale);
            }
            veilShader = new LinearGradient(0, 0, 0, h,
                    new int[]{0xB8102E74, 0x6B102E74, 0x1A102E74, 0x00102E74},
                    new float[]{0f, 0.32f, 0.55f, 0.72f}, Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(scene.sky);
            paint.setShader(null);
            paint.setColor(Color.WHITE);
            if (painting != null) canvas.drawBitmap(painting, null, frame, paint);
            if (veilShader == null) return;
            paint.setShader(veilShader);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
            if (dark) canvas.drawColor(0x42000000);
        }
    }
}
