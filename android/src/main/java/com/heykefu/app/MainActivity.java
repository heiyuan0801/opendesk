package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Native workspace shell aligned with iOS MainTabView, TabBar, and navigation hierarchy. */
public final class MainActivity extends Activity {
    private static final int PICK_FILE = 71;
    private static final int REQUEST_NOTIFICATIONS = 72;

    private final ExecutorService calls = Executors.newSingleThreadExecutor();
    private final ArrayDeque<Runnable> backstack = new ArrayDeque<>();

    NativeApi api;
    private RealtimeClient realtime;
    private TicketScreens tickets;
    private WorkspaceScreens modules;
    private AuthScreen auth;
    private SpacesScreen spaces;
    private ShellPrefs shellPrefs;
    private ShellTheme theme;

    private LinearLayout pageHeader;
    private LinearLayout footer;
    private FrameLayout screenBody;
    private ScrollView pageScroll;
    private LinearLayout visibleDock;
    private Button liveRefresh;
    private ImageButton assistantShortcut;
    private TextView notificationBadge;

    private JSONObject me = new JSONObject();
    private JSONObject membership;
    private Runnable screen;
    private Runnable screenRefresh;
    private Runnable ticketUpdate;
    private Runnable inboxUpdate;
    private java.util.function.BooleanSupplier backInterceptor;
    private String watchedTicket = "";
    private String tab = "inbox";
    private String realtimeStatus = "connecting";
    private int viewRevision;
    private boolean destroyed;
    private boolean foreground;
    private boolean addingAccount;
    private boolean pendingNotifications;
    private AndroidPush.Destination pendingPush;
    private boolean tabBarRequested = true;
    private boolean keyboardOpen;
    private boolean assistantAvailable;
    private int unreadNotifications;

    private Consumer<List<Uri>> fileCallback;
    private int fileRevision;
    private NativeApi.Scope fileScope;

    private Typeface regular;
    private Typeface medium;
    private Typeface semibold;
    private Typeface bold;
    private Typeface mono;
    private Typeface monoMedium;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        shellPrefs = new ShellPrefs(this);
        regular = font("Geist-Regular", Typeface.DEFAULT);
        medium = font("Geist-Medium", Typeface.DEFAULT);
        semibold = font("Geist-SemiBold", Typeface.DEFAULT_BOLD);
        bold = font("Geist-Bold", Typeface.DEFAULT_BOLD);
        mono = font("GeistMono-Regular", Typeface.MONOSPACE);
        monoMedium = font("GeistMono-Medium", Typeface.MONOSPACE);
        rebuildTheme();

        try {
            api = ((HeyKefuApplication) getApplication()).api();
        } catch (IOException error) {
            LinearLayout body = page("HeyKefu", false, null, false);
            body.addView(ShellViews.emptyState(this, theme, "alert",
                    "HeyKefu",
                    string(R.string.ui_the_saved_sign_in_could_not_be_opened),
                    string(R.string.ui_retry),
                    this::recreate));
            LinearLayout clearBtn = ShellViews.outlineButton(this, theme,
                    string(R.string.ui_clear_saved_sign_ins), null, theme.toneText(ShellTheme.Tone.RED),
                    () -> new AlertDialog.Builder(this)
                            .setMessage(string(R.string.ui_clear_this_device_s_saved_accounts_and_return))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok, (dialog, which) -> mutate(() -> {
                                if (!new SessionVault(this).clear()) throw new IOException(string(R.string.ui_could_not_clear_saved_sign_ins));
                            }, this::recreate)).show());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(8);
            body.addView(clearBtn, lp);
            return;
        }

        tickets = new TicketScreens(this);
        modules = new WorkspaceScreens(this);
        spaces = new SpacesScreen(this, modules, tickets);
        auth = new AuthScreen(this);
        auth.restore(state);
        realtime = new RealtimeClient(api, (type, envelope) -> runOnUiThread(() -> received(type, envelope)));

        Uri callback = getIntent().getData();
        if (isCallback(callback)) {
            getIntent().setData(null);
            showAuth(false);
            auth.handleCallback(callback);
        } else if (api.hasSession()) {
            pendingPush = push().destination(getIntent(), api);
            pendingNotifications = getIntent().getBooleanExtra("notifications", false);
            loadWorkspace();
        } else {
            showAuth(false);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        Uri callback = intent.getData();
        if (auth != null && isCallback(callback)) {
            intent.setData(null);
            auth.handleCallback(callback);
        } else if (api != null && api.hasSession()) {
            AndroidPush.Destination target = push().destination(intent, api);
            if (target != null) openNotification(target);
            else if (intent.getBooleanExtra("notifications", false)) {
                if (membership == null) pendingNotifications = true;
                else selectTab("notifications");
            }
        }
    }

    @Override protected void onStart() {
        super.onStart();
        foreground = true;
        startRealtime();
        if (api != null) push().refresh(api, false);
    }

    @Override protected void onStop() {
        foreground = false;
        realtimeStatus = "offline";
        if (realtime != null) realtime.stop();
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (auth != null) auth.save(state);
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        calls.shutdownNow();
        if (realtime != null) realtime.close();
        if (auth != null) auth.close();
        super.onDestroy();
    }

    @Override public void onBackPressed() { back(); }

    private void back() {
        if (auth != null && auth.handleBack()) return;
        if (backInterceptor != null && backInterceptor.getAsBoolean()) return;
        if (!backstack.isEmpty()) {
            screen = backstack.pop();
            screen.run();
        } else if (addingAccount && api.hasSession()) {
            cancelAddAccount();
        } else if (!tab.equals("inbox") && membership != null) {
            selectTab("inbox");
        } else {
            finish();
        }
    }

    void goBack() { back(); }
    boolean hasBackStack() { return !backstack.isEmpty(); }

    private static boolean isCallback(Uri uri) {
        return uri != null && "opendesk".equals(uri.getScheme()) && "auth".equals(uri.getHost())
                && "/callback".equals(uri.getPath());
    }

    private void showAuth(boolean add) {
        addingAccount = add;
        realtimeStatus = "offline";
        if (realtime != null) realtime.stop();
        setRoot(auth::show);
    }

    boolean isAddingAccount() { return addingAccount; }

    void setBackInterceptor(java.util.function.BooleanSupplier interceptor) {
        backInterceptor = interceptor;
    }

    void cancelAddAccount() {
        if (!addingAccount || !api.hasSession()) return;
        addingAccount = false;
        if (auth != null) auth.dismiss();
        loadWorkspace();
    }

    void signedIn(JSONObject result) {
        mutate(() -> api.adopt(result), () -> {
            addingAccount = false;
            push().resetSession();
            push().refresh(api, false);
            if (auth != null) auth.dismiss();
            loadWorkspace();
        });
    }

    private void loadWorkspace() {
        membership = null;
        if (auth != null) auth.dismiss();
        setRoot(() -> {
            LinearLayout content = page("", false, this::loadWorkspace, false);
            content.setGravity(Gravity.CENTER_HORIZONTAL);
            content.setPadding(dp(24), dp(88), dp(24), dp(32));

            LinearLayout brand = ShellViews.horizontal(this);
            brand.setGravity(Gravity.CENTER);
            ImageView mark = ShellViews.glyph(this, theme, "logo", theme.fg, 28);
            LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(28), dp(28));
            markLp.setMarginEnd(dp(10));
            brand.addView(mark, markLp);
            TextView wordmark = ShellViews.text(this, theme, "HeyKefu", 24, theme.fg, semibold);
            wordmark.setLetterSpacing(-0.03f);
            brand.addView(wordmark);
            content.addView(brand, new LinearLayout.LayoutParams(-2, -2));

            TextView status = ShellViews.text(this, theme, string(R.string.ui_loading_your_account_and_workspaces), 14.5f, theme.fg3, regular);
            status.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(-2, -2);
            statusLp.topMargin = dp(14);
            content.addView(status, statusLp);

            LinearLayout accountBtn = ShellViews.outlineButton(this, theme, string(R.string.ui_account), "account", theme.fg, this::showAccounts);
            accountBtn.setMinimumHeight(dp(40));
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-2, -2);
            btnLp.topMargin = dp(24);
            content.addView(accountBtn, btnLp);

            load(() -> api.get("/v1/me"), result -> {
                me = result;
                List<JSONObject> workspaces = memberships();
                JSONObject chosen = null;
                if (pendingPush != null) {
                    for (JSONObject candidate : workspaces) {
                        if (workspace(candidate).optString("id").equals(pendingPush.workspace()) &&
                                !candidate.optBoolean("suspended")) {
                            chosen = candidate;
                            break;
                        }
                    }
                    if (chosen == null) pendingPush = null;
                }
                for (JSONObject candidate : workspaces) {
                    if (chosen == null && workspace(candidate).optString("id").equals(api.workspaceId())) chosen = candidate;
                }
                if (chosen == null && workspaces.size() == 1 && !workspaces.get(0).optBoolean("suspended")) {
                    chosen = workspaces.get(0);
                }
                if (chosen == null || chosen.optBoolean("suspended")) setRoot(this::showWorkspaces);
                else activateWorkspace(chosen);
            });
        });
    }

    JSONObject me() { return me; }
    JSONObject activeMembership() { return membership; }

    List<JSONObject> memberships() {
        List<JSONObject> list = new ArrayList<>();
        JSONArray data = me.optJSONArray("memberships");
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item != null && !workspace(item).optString("id").isEmpty()) list.add(item);
            }
        }
        return list;
    }

    static JSONObject workspace(JSONObject membership) {
        JSONObject workspace = membership == null ? null : membership.optJSONObject("workspace");
        return workspace == null ? new JSONObject() : workspace;
    }

    boolean ticketsEnabled() {
        JSONObject ws = workspace(membership);
        JSONObject settings = ws.optJSONObject("settings");
        return settings == null || settings.optBoolean("tickets_enabled", true);
    }

    boolean mailAvailable() {
        return workspace(membership).optBoolean("mail_available", true);
    }

    String displayHost() {
        Uri uri = Uri.parse(api.origin());
        return uri.getHost() == null || uri.getHost().isEmpty() ? api.origin() : uri.getHost();
    }

    /** Workspaces screen matching iOS AccountWorkspacesView.swift. */
    void showWorkspaces() {
        LinearLayout content = page(string(R.string.ui_workspaces), membership != null, this::showWorkspaces);
        List<JSONObject> list = memberships();

        if (list.isEmpty()) {
            content.addView(ShellViews.emptyState(this, theme, "workspace",
                    string(R.string.ui_workspaces),
                    string(R.string.ui_you_do_not_have_any_workspaces_yet),
                    string(R.string.ui_create_workspace),
                    this::openCreateWorkspaceSheet));
        } else {
            TextView heading = ShellViews.sectionLabel(this, theme, string(R.string.ui_workspaces));
            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
            hLp.bottomMargin = dp(8);
            content.addView(heading, hLp);

            LinearLayout card = ShellViews.panel(this, theme);
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) ShellViews.addHairline(card, theme, 58);
                JSONObject member = list.get(i);
                JSONObject ws = workspace(member);
                String wsId = ws.optString("id");
                String wsName = ws.optString("name", string(R.string.ui_workspace_2));
                boolean suspended = member.optBoolean("suspended");
                boolean active = wsId.equals(workspaceId());

                LinearLayout row = ShellViews.horizontal(this);
                row.setPaddingRelative(dp(14), dp(11), dp(14), dp(11));
                row.setMinimumHeight(dp(58));
                if (!suspended) {
                    ShellViews.press(row, theme, () -> {
                        spaces.pickSpace("");
                        activateWorkspace(member);
                    });
                } else {
                    row.setAlpha(0.55f);
                }
                TextView badge = ShellViews.workspaceAvatar(this, theme, wsName, wsId, 34);
                row.addView(badge);

                LinearLayout info = ShellViews.vertical(this);
                LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(0, -2, 1f);
                infoLp.setMarginStart(dp(12));
                infoLp.setMarginEnd(dp(8));
                info.addView(ShellViews.singleLine(this, theme, wsName, 15.5f, theme.fg, active ? semibold : medium));
                String role = AndroidStrings.label(member.optString("role", "member"));
                String detail = suspended ? role + string(R.string.ui_suspended) : role;
                TextView sub = ShellViews.singleLine(this, theme, detail, 12.5f, theme.fg3, regular);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
                subLp.topMargin = dp(2);
                info.addView(sub, subLp);
                row.addView(info, infoLp);

                if (active) {
                    row.addView(ShellViews.glyph(this, theme, "check", theme.fg, 16), new LinearLayout.LayoutParams(dp(16), dp(16)));
                }
                card.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            content.addView(card, new LinearLayout.LayoutParams(-1, -2));

            TextView footnote = ShellViews.text(this, theme, string(R.string.shell_workspaces_footnote), 12.5f, theme.fg3, regular);
            footnote.setLineSpacing(dp(2), 1f);
            footnote.setPaddingRelative(dp(4), dp(8), dp(4), 0);
            content.addView(footnote, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout createPanel = ShellViews.panel(this, theme);
            LinearLayout createRow = ShellViews.horizontal(this);
            createRow.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
            createRow.setMinimumHeight(dp(54));
            ShellViews.press(createRow, theme, this::openCreateWorkspaceSheet);
            createRow.addView(ShellViews.iconTile(this, theme, "plus", ShellTheme.Tone.ORANGE, 30),
                    new LinearLayout.LayoutParams(dp(30), dp(30)));
            LinearLayout createCopy = ShellViews.vertical(this);
            LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(0, -2, 1f);
            ccLp.setMarginStart(dp(12));
            ccLp.setMarginEnd(dp(8));
            createCopy.addView(ShellViews.text(this, theme, string(R.string.ui_create_workspace), 15.5f, theme.fg, regular));
            TextView createSub = ShellViews.text(this, theme, string(R.string.shell_create_workspace_sub), 12.5f, theme.fg3, regular);
            LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(-1, -2);
            csLp.topMargin = dp(2);
            createCopy.addView(createSub, csLp);
            createRow.addView(createCopy, ccLp);
            createRow.addView(ShellViews.glyph(this, theme, "chevron", theme.fg4, 14), new LinearLayout.LayoutParams(dp(14), dp(14)));
            createPanel.addView(createRow, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-1, -2);
            cpLp.topMargin = dp(20);
            content.addView(createPanel, cpLp);
        }

        if (membership == null) {
            LinearLayout switchBtn = ShellViews.outlineButton(this, theme, string(R.string.ui_switch_accounts), "account", theme.fg,
                    () -> navigate(this::showAccounts));
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
            swLp.topMargin = dp(20);
            content.addView(switchBtn, swLp);
        }
    }

    private void openCreateWorkspaceSheet() {
        ShellViews.showSheet(this, string(R.string.shell_new_workspace_title), null, null, false, (body, dialog) -> {
            TextView sub = ShellViews.text(this, theme, string(R.string.shell_new_workspace_sub), 13.5f, theme.fg3, regular);
            sub.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
            subLp.bottomMargin = dp(16);
            body.addView(sub, subLp);

            ShellViews.Field nameField = new ShellViews.Field(this, theme, string(R.string.ui_workspace_name),
                    string(R.string.ui_new_workspace_name), false);
            body.addView(nameField.container, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout err = ShellViews.formError(this, theme);
            LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(-1, -2);
            errLp.topMargin = dp(10);
            body.addView(err, errLp);

            LinearLayout createBtn = ShellViews.inkButton(this, theme, string(R.string.ui_create_workspace), null, () -> {
                String value = nameField.input.getText().toString().trim();
                if (value.isEmpty()) {
                    ShellViews.setFormError(err, string(R.string.ui_enter_a_workspace_name));
                    return;
                }
                ShellViews.setFormError(err, null);
                load(() -> api.post("/v1/workspaces", NativeApi.data("name", value)), created -> {
                    dialog.dismiss();
                    if (!created.optString("id").isEmpty()) {
                        mutate(() -> api.setWorkspace(created.optString("id")), this::loadWorkspace);
                    } else loadWorkspace();
                }, problem -> ShellViews.setFormError(err, problem.getMessage()));
            });
            LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, -2);
            btnLp.topMargin = dp(16);
            body.addView(createBtn, btnLp);
        });
    }

    void activateWorkspace(JSONObject member) {
        activateWorkspace(member, () -> {
            if (pendingPush != null) {
                AndroidPush.Destination target = pendingPush;
                pendingPush = null;
                pendingNotifications = false;
                if (target.account().equals(api.userId()) && target.workspace().equals(workspaceId())) {
                    showNotificationTarget(target);
                    return;
                }
            }
            String first = pendingNotifications ? "notifications" : "inbox";
            pendingNotifications = false;
            selectTab(first);
        });
    }

    private void activateWorkspace(JSONObject member, Runnable destination) {
        if (member.optBoolean("suspended")) { message(string(R.string.ui_this_workspace_is_suspended)); return; }
        String id = workspace(member).optString("id");
        if (id.isEmpty()) return;
        mutate(() -> api.setWorkspace(id), () -> {
            membership = member;
            assistantAvailable = false;
            unreadNotifications = 0;
            realtimeStatus = "connecting";
            startRealtime();
            push().refresh(api, false);
            destination.run();
            fetchAssistantAvailability();
            fetchUnreadNotifications();
        });
    }

    void openInWorkspace(String id, Runnable destination) {
        if (id.isEmpty() || id.equals(workspaceId())) {
            navigate(destination);
            return;
        }
        for (JSONObject candidate : memberships()) {
            if (workspace(candidate).optString("id").equals(id)) {
                activateWorkspace(candidate, () -> setRoot(destination));
                return;
            }
        }
        message(string(R.string.ui_you_no_longer_have_access_to_this_workspace));
    }

    private void openNotification(AndroidPush.Destination target) {
        if (membership == null) {
            pendingPush = target;
        } else if (target.workspace().equals(workspaceId())) {
            showNotificationTarget(target);
        } else {
            openInWorkspace(target.workspace(), () -> showNotificationTarget(target));
        }
    }

    private void showNotificationTarget(AndroidPush.Destination target) {
        selectTab("notifications");
        if (!target.ticket().isEmpty()) openTicket(target.ticket());
    }

    private void startRealtime() {
        if (foreground && membership != null && api.hasSession()) {
            realtimeStatus = "live";
            realtime.start(api.scope());
        }
    }

    String realtimeStatus() { return realtimeStatus; }

    /** Standalone Accounts screen (pushed or fallback) matching iOS AccountSwitcher. */
    void showAccounts() {
        LinearLayout content = page(string(R.string.ui_accounts), membership != null, this::showAccounts);
        renderAccountsContent(content, null);
    }

    /** Bottom sheet opened by long-pressing the Account tab (matching iOS AccountSwitcherSheet). */
    void showAccountSwitcherSheet() {
        ShellViews.showSheet(this, string(R.string.ui_accounts), null, null, true, (body, dialog) -> {
            TextView sub = ShellViews.text(this, theme, string(R.string.shell_accounts_subtitle), 13.5f, theme.fg3, regular);
            sub.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
            subLp.bottomMargin = dp(14);
            body.addView(sub, subLp);
            renderAccountsContent(body, dialog);
        });
    }

    private void renderAccountsContent(LinearLayout parent, Dialog sheet) {
        List<JSONObject> accounts = api.accounts();
        String activeId = api.userId();
        String host = displayHost();

        LinearLayout card = ShellViews.panel(this, theme);
        for (int i = 0; i < accounts.size(); i++) {
            if (i > 0) ShellViews.addHairline(card, theme, 58);
            JSONObject account = accounts.get(i);
            String id = account.optString("id");
            String email = account.optString("email", "");
            String name = account.optString("name", "").trim();
            if (name.isEmpty()) name = email.isEmpty() ? string(R.string.ui_your_account) : email;
            boolean active = id.equals(activeId);

            LinearLayout row = ShellViews.horizontal(this);
            row.setMinimumHeight(dp(58));

            LinearLayout mainArea = ShellViews.horizontal(this);
            mainArea.setPaddingRelative(dp(14), dp(10), dp(8), dp(10));
            ShellViews.press(mainArea, theme, () -> {
                if (sheet != null) sheet.dismiss();
                if (!active) changeAccount(id);
            });
            mainArea.addView(ShellViews.avatar(this, theme, name, id, 34));

            LinearLayout copy = ShellViews.vertical(this);
            LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1f);
            copyLp.setMarginStart(dp(12));
            copyLp.setMarginEnd(dp(8));
            copy.addView(ShellViews.singleLine(this, theme, name, 15, theme.fg, active ? semibold : regular));
            String detail = email.isEmpty() ? host : email + " · " + host;
            TextView sub = ShellViews.singleLine(this, theme, detail, 12.5f, theme.fg3, regular);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
            subLp.topMargin = dp(2);
            copy.addView(sub, subLp);
            mainArea.addView(copy, copyLp);

            if (active) {
                mainArea.addView(ShellViews.glyph(this, theme, "check", theme.fg, 16), new LinearLayout.LayoutParams(dp(16), dp(16)));
            }
            row.addView(mainArea, new LinearLayout.LayoutParams(0, -1, 1f));

            ImageButton more = new ImageButton(this);
            more.setImageDrawable(new UiIcon("more", theme.fg3, dp(16)));
            more.setBackground(theme.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 20));
            more.setContentDescription(string(R.string.ui_account));
            final String displayEmail = email.isEmpty() ? name : email;
            more.setOnClickListener(anchor -> {
                PopupMenu menu = new PopupMenu(this, anchor);
                if (!active) menu.getMenu().add(0, 1, 0, string(R.string.shell_switch_to_account));
                menu.getMenu().add(0, 2, 1, string(R.string.ui_sign_out_2));
                menu.setOnMenuItemClickListener(item -> {
                    if (sheet != null) sheet.dismiss();
                    if (item.getItemId() == 1) changeAccount(id);
                    else if (item.getItemId() == 2) confirmSignOutAccount(id, displayEmail);
                    return true;
                });
                menu.show();
            });
            row.addView(more, new LinearLayout.LayoutParams(dp(44), dp(54)));
            card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        if (!accounts.isEmpty()) ShellViews.addHairline(card, theme, 58);
        LinearLayout addRow = ShellViews.horizontal(this);
        addRow.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        addRow.setMinimumHeight(dp(54));
        boolean canAdd = accounts.size() < 5;
        if (canAdd) {
            ShellViews.press(addRow, theme, () -> {
                if (sheet != null) sheet.dismiss();
                addAccount();
            });
        } else {
            addRow.setAlpha(0.5f);
        }
        addRow.addView(ShellViews.iconTile(this, theme, "plus", ShellTheme.Tone.GRAY, 30),
                new LinearLayout.LayoutParams(dp(30), dp(30)));
        LinearLayout addCopy = ShellViews.vertical(this);
        LinearLayout.LayoutParams acLp = new LinearLayout.LayoutParams(0, -2, 1f);
        acLp.setMarginStart(dp(12));
        addCopy.addView(ShellViews.text(this, theme, string(R.string.ui_add_another_account), 15, theme.fg, regular));
        if (accounts.size() <= 1) {
            TextView addSub = ShellViews.text(this, theme, string(R.string.ui_stay_signed_in_to_both_and_switch_here), 12.5f, theme.fg3, regular);
            LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(-1, -2);
            asLp.topMargin = dp(2);
            addCopy.addView(addSub, asLp);
        }
        addRow.addView(addCopy, acLp);
        card.addView(addRow, new LinearLayout.LayoutParams(-1, -2));

        parent.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    void addAccount() { showAuth(true); }

    void changeAccount(String id) {
        if (id.equals(api.userId())) loadWorkspace();
        else mutate(() -> api.switchAccount(id), () -> {
            push().refresh(api, false);
            loadWorkspace();
        });
    }

    void confirmSignOutAccount(String id, String email) {
        String target = email == null || email.isEmpty() ? string(R.string.ui_your_account) : email;
        new AlertDialog.Builder(this)
                .setTitle(string(R.string.shell_sign_out_title))
                .setMessage(string(R.string.shell_sign_out_message, target))
                .setNegativeButton(string(R.string.ui_cancel), null)
                .setPositiveButton(string(R.string.ui_sign_out_2), (dialog, which) -> {
                    String previous = api.userId();
                    boolean signingOutCurrent = id.equals(previous);
                    mutate(() -> {
                        if (!signingOutCurrent) api.switchAccount(id);
                        api.logout();
                        if (!signingOutCurrent && !previous.isEmpty()) api.switchAccount(previous);
                    }, () -> {
                        if (signingOutCurrent) {
                            push().resetSession();
                            push().refresh(api, false);
                        }
                        if (api.hasSession()) {
                            if (signingOutCurrent) loadWorkspace();
                            else if (screen != null) screen.run();
                        } else {
                            membership = null;
                            me = new JSONObject();
                            showAuth(false);
                            if (!api.accounts().isEmpty()) navigate(this::showAccounts);
                        }
                    });
                }).show();
    }

    void signOutCurrentAccount() {
        if (!api.hasSession()) return;
        String email = me.optJSONObject("user") != null ? me.optJSONObject("user").optString("email", "") : "";
        confirmSignOutAccount(api.userId(), email);
    }

    String userId() { return api.userId(); }
    String workspaceId() { return api.workspaceId(); }
    String workspaceRole() { return membership == null ? "viewer" : membership.optString("role", "viewer"); }
    boolean canAdmin() { return "admin".equals(workspaceRole()) || "owner".equals(workspaceRole()); }
    boolean canWrite() { return "agent".equals(workspaceRole()) || canAdmin(); }

    void openTicket(String id) { navigate(() -> tickets.detail(id)); }
    void showSpaces() { spaces.show(); }
    SpacesScreen spacesScreen() { return spaces; }
    void showSecurity() { new SecurityScreen(this).show(); }
    void openDirectory() { navigate(modules::directory); }
    void openSearch() { navigate(tickets::search); }
    void showModule(String key) { navigate(() -> modules.show(key)); }
    void openMailBox(String box, String folder, String accountId) { navigate(() -> modules.openMailBox(box, folder, accountId)); }
    void openWikiPage(String id) { navigate(() -> modules.openWikiPage(id)); }
    void filterTickets(String key, String value, String title) { navigate(() -> tickets.filter(key, value, title)); }
    String workspaceName() { return workspace(membership).optString("name", string(R.string.ui_workspace_2)); }

    void navigate(Runnable next) {
        if (screen != null) backstack.push(screen);
        replaceScreen(next);
    }

    void replaceScreen(Runnable next) {
        screen = next;
        next.run();
    }

    private void setRoot(Runnable next) {
        backstack.clear();
        screen = next;
        next.run();
    }

    private void selectTab(String destination) {
        boolean sameTab = destination.equals(tab);
        tab = destination;
        if (sameTab && !backstack.isEmpty()) {
            // Reselecting active tab returns cleanly to its root (matching iOS MainTabView.onReselect)
            openTabRoot(destination);
            return;
        }
        openTabRoot(destination);
    }

    private void openTabRoot(String destination) {
        switch (destination) {
            case "notifications" -> setRoot(() -> modules.show("notifications"));
            case "account" -> setRoot(() -> modules.show("account"));
            default -> {
                if (!ticketsEnabled()) {
                    setRoot(mailAvailable() ? () -> modules.show("mail") : modules::directory);
                } else {
                    setRoot(tickets::inbox);
                }
            }
        }
    }

    void setTabBarVisible(boolean visible) {
        tabBarRequested = visible;
        syncDockVisibility();
    }

    private void syncDockVisibility() {
        if (visibleDock == null) return;
        boolean show = tabBarRequested && !keyboardOpen;
        visibleDock.setVisibility(show ? View.VISIBLE : View.GONE);
        if (pageScroll != null) pageScroll.setPadding(0, 0, 0, show ? dp(74) : 0);
    }

    FrameLayout screenBody() { return screenBody; }

    /** Full-bleed edge-to-edge host for AuthScene (paints behind status bar cleanly). */
    FrameLayout fullBleedHost(Consumer<int[]> onInsets) {
        viewRevision++;
        screenRefresh = null;
        ticketUpdate = null;
        inboxUpdate = null;
        backInterceptor = null;
        watchedTicket = "";
        assistantShortcut = null;
        notificationBadge = null;
        visibleDock = null;
        pageScroll = null;
        pageHeader = null;
        footer = null;
        liveRefresh = null;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(theme.surface);
        screenBody = root;
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                if (onInsets != null) onInsets.accept(new int[]{bars.left, bars.top, bars.right, Math.max(bars.bottom, ime), ime > bars.bottom ? 1 : 0});
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setFitsSystemWindows(true);
            if (onInsets != null) onInsets.accept(new int[]{0, dp(24), 0, 0, 0});
        }
        setContentView(root);
        root.requestApplyInsets();
        return root;
    }

    LinearLayout page(String title, boolean back, Runnable refresh) {
        return page(title, back, refresh, true);
    }

    LinearLayout page(String title, boolean back, Runnable refresh, boolean showTabs) {
        viewRevision++;
        setLightStatusBar(theme.dark);
        screenRefresh = refresh;
        ticketUpdate = null;
        inboxUpdate = null;
        backInterceptor = null;
        watchedTicket = "";
        assistantShortcut = null;
        notificationBadge = null;
        tabBarRequested = true;
        keyboardOpen = false;
        boolean customHeader = title.isEmpty();

        LinearLayout root = vertical();
        root.setBackgroundColor(theme.chrome);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        pageHeader = header;
        header.setBackgroundColor(theme.chrome);
        if (!customHeader) {
            header.setPadding(dp(16), dp(8), dp(16), dp(8));
            if (back) {
                ImageButton backBtn = iconButton(header, "back", string(R.string.ui_back), this::back);
                if (backBtn.getLayoutParams() instanceof LinearLayout.LayoutParams lp) {
                    lp.setMarginEnd(dp(10));
                    backBtn.setLayoutParams(lp);
                }
            }
            TextView label = new TextView(this);
            label.setText(title);
            label.setTextColor(theme.fg);
            label.setTextSize(back ? 19 : 25);
            label.setLetterSpacing(back ? -0.02f : -0.025f);
            label.setTypeface(semibold);
            label.setIncludeFontPadding(false);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            header.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            if (refresh != null) iconButton(header, "refresh", string(R.string.ui_refresh), refresh);
        }
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        liveRefresh = button(root, string(R.string.ui_updates_available_tap_to_refresh), () -> {
            if (screenRefresh != null) screenRefresh.run();
        });
        liveRefresh.setVisibility(View.GONE);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        pageScroll = scroll;
        LinearLayout content = vertical();
        if (!customHeader) content.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        FrameLayout bodyFrame = new FrameLayout(this);
        screenBody = bodyFrame;
        bodyFrame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.addView(bodyFrame, new LinearLayout.LayoutParams(-1, 0, 1));

        footer = vertical();
        footer.setBackgroundColor(theme.chrome);
        root.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        visibleDock = showTabs && membership != null && !addingAccount ? navigation(bodyFrame) : null;
        if (visibleDock != null) scroll.setPadding(0, 0, 0, dp(74));

        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom;
                root.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, keyboard));
                keyboardOpen = keyboard > bars.bottom;
                syncDockVisibility();
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setFitsSystemWindows(true);
        }
        setContentView(root);
        root.requestApplyInsets();
        return content;
    }

    LinearLayout pageFooter() { return footer; }
    LinearLayout pageHeader() { return pageHeader; }

    TextView text(LinearLayout parent, String value, int sp) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(theme.fg);
        text.setTextSize(sp);
        text.setTypeface(regular);
        text.setIncludeFontPadding(false);
        text.setLineSpacing(dp(2), 1);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                parent.getOrientation() == LinearLayout.VERTICAL ? -1 : -2, -2);
        lp.bottomMargin = dp(8);
        parent.addView(text, lp);
        return text;
    }

    EditText input(LinearLayout parent, String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextColor(theme.fg);
        input.setHintTextColor(theme.fg4);
        input.setTextSize(16);
        input.setTypeface(regular);
        input.setMinHeight(dp(48));
        input.setPadding(dp(13), dp(10), dp(13), dp(10));
        input.setBackground(shape(theme.surface, theme.line, 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        parent.addView(input, params);
        return input;
    }

    Button button(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(theme.fg);
        button.setTextSize(14);
        button.setTypeface(medium);
        button.setMinHeight(dp(44));
        button.setPadding(dp(13), dp(8), dp(13), dp(8));
        button.setStateListAnimator(null);
        button.setBackground(ripple(theme.raised, theme.line, 10));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        if (parent.getOrientation() == LinearLayout.VERTICAL) params.bottomMargin = dp(6);
        parent.addView(button, params);
        return button;
    }

    ImageButton iconButton(LinearLayout parent, String symbol, String description, Runnable action) {
        ImageButton button = icon(symbol, description, theme.fg, 19, action);
        button.setBackground(ripple(theme.glassFill, theme.line, 22));
        button.setElevation(dp(1));
        parent.addView(button, new LinearLayout.LayoutParams(dp(44), dp(44)));
        return button;
    }

    ImageButton iconButton(FrameLayout parent, String symbol, String description, Runnable action) {
        ImageButton button = icon(symbol, description, theme.fg, 19, action);
        button.setBackground(ripple(theme.glassFill, theme.line, 22));
        button.setElevation(dp(1));
        parent.addView(button, new FrameLayout.LayoutParams(dp(44), dp(44)));
        return button;
    }

    private ImageButton icon(String symbol, String description, int color, int size, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageDrawable(new UiIcon(symbol, color, dp(size)));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setContentDescription(description);
        button.setTooltipText(description);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(view -> action.run());
        return button;
    }

    /** Floating bottom capsule + Ollie round button matching iOS ODTabBar (DesignSystem/TabBar.swift). */
    private LinearLayout navigation(FrameLayout root) {
        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER);
        dock.setPadding(dp(16), dp(4), dp(16), dp(8));

        LinearLayout capsule = new LinearLayout(this);
        capsule.setGravity(Gravity.CENTER);
        capsule.setPadding(dp(5), dp(5), dp(5), dp(5));
        capsule.setBackground(theme.rounded(theme.glassFill, theme.line, 29));
        capsule.setElevation(dp(4));

        String homeSymbol = ticketsEnabled() ? "inbox" : (mailAvailable() ? "mail" : "workspace");
        String homeLabel = ticketsEnabled() ? string(R.string.ui_inbox)
                : (mailAvailable() ? string(R.string.ui_mail) : string(R.string.ui_workspace_2));
        nav(capsule, homeSymbol, homeLabel, "inbox");
        nav(capsule, "bell", string(R.string.ui_notifications), "notifications");
        nav(capsule, "account", string(R.string.ui_account), "account");
        dock.addView(capsule, new LinearLayout.LayoutParams(-2, dp(56)));

        assistantShortcut = icon("ollie", string(R.string.ui_ask_ollie), theme.dark ? 0xFFB7A3FF : 0xFF7048E8, 28,
                () -> navigate(() -> modules.show("assistant")));
        assistantShortcut.setBackground(ripple(theme.glassFill, theme.line, 28));
        assistantShortcut.setElevation(dp(4));
        assistantShortcut.setVisibility(assistantAvailable ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams shortcutLayout = new LinearLayout.LayoutParams(dp(56), dp(56));
        shortcutLayout.setMarginStart(dp(10));
        dock.addView(assistantShortcut, shortcutLayout);

        root.addView(dock, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        return dock;
    }

    private void nav(LinearLayout row, String symbol, String label, String id) {
        boolean selected = id.equals(tab);
        String resolvedSymbol = selected ? filledSymbol(symbol) : symbol;
        ImageButton button = icon(resolvedSymbol, label, selected ? theme.fg : theme.fg3, 20, () -> selectTab(id));
        button.setBackground(ripple(selected ? theme.tabActiveFill : Color.TRANSPARENT, Color.TRANSPARENT, 23));
        button.setSelected(selected);
        if (id.equals("account")) {
            button.setOnLongClickListener(view -> {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showAccountSwitcherSheet();
                return true;
            });
        }
        LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(dp(74), dp(46));
        if (!id.equals("notifications")) {
            row.addView(button, itemLp);
            return;
        }
        FrameLayout withBadge = new FrameLayout(this);
        withBadge.addView(button, new FrameLayout.LayoutParams(-1, -1));
        notificationBadge = new TextView(this);
        notificationBadge.setTypeface(monoMedium);
        notificationBadge.setIncludeFontPadding(false);
        notificationBadge.setTextSize(9.5f);
        notificationBadge.setGravity(Gravity.CENTER);
        notificationBadge.setTextColor(Color.WHITE);
        notificationBadge.setMinWidth(dp(17));
        notificationBadge.setMinHeight(dp(17));
        notificationBadge.setPadding(dp(4), 0, dp(4), 0);
        notificationBadge.setBackground(theme.rounded(theme.solid(ShellTheme.Tone.BLUE), theme.surface, Math.max(2, theme.dp(1.5f)), 9));
        notificationBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(-2, dp(17), Gravity.TOP | Gravity.END);
        badgeLp.setMarginEnd(dp(14));
        badgeLp.topMargin = dp(4);
        withBadge.addView(notificationBadge, badgeLp);
        row.addView(withBadge, itemLp);
        updateNotificationBadge(unreadNotifications);
    }

    private static String filledSymbol(String symbol) {
        return switch (symbol) {
            case "inbox" -> "inbox_fill";
            case "mail" -> "mail_fill";
            case "bell" -> "bell_fill";
            case "account" -> "account_fill";
            default -> symbol;
        };
    }

    void updateNotificationBadge(int count) {
        unreadNotifications = count;
        if (notificationBadge == null) return;
        notificationBadge.setText(count >= 100 ? "99+" : Integer.toString(count));
        notificationBadge.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
    }

    private void fetchUnreadNotifications() {
        load(() -> api.get("/v1/notifications?unread=true&limit=100"), result -> {
            JSONArray list = result.optJSONArray("data");
            updateNotificationBadge(list == null ? 0 : list.length());
        }, ignored -> { });
    }

    private void fetchAssistantAvailability() {
        load(() -> api.get("/v1/ai/config"), result -> {
            JSONObject features = result.optJSONObject("features");
            assistantAvailable = result.optBoolean("enabled") && (features == null
                    || (features.optBoolean("enabled", true) && features.optBoolean("assistant", true)));
            if (assistantShortcut != null) assistantShortcut.setVisibility(assistantAvailable ? View.VISIBLE : View.GONE);
        }, ignored -> { });
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    GradientDrawable shape(int background, int stroke, int radius) {
        return theme.rounded(background, stroke, radius);
    }

    RippleDrawable ripple(int background, int stroke, int radius) {
        return theme.ripple(background, stroke, radius);
    }

    ShellPrefs shellPrefs() { return shellPrefs; }
    ShellTheme theme() { return theme; }
    boolean isDark() { return theme.dark; }

    void applyAppearance(String mode) {
        shellPrefs.setAppearance(mode);
        rebuildTheme();
        if (screen != null) screen.run();
    }

    int inkColor() { return theme.fg; }
    int mutedColor() { return theme.fg3; }
    int lineColor() { return theme.line; }
    int surfaceColor() { return theme.surface; }
    int chromeColor() { return theme.chrome; }
    Typeface regularFont() { return regular; }
    Typeface mediumFont() { return medium; }
    Typeface semiboldFont() { return semibold; }
    Typeface boldFont() { return bold; }
    Typeface monoFont() { return mono; }
    Typeface monoMediumFont() { return monoMedium; }

    private Typeface font(String file, Typeface fallback) {
        try { return Typeface.createFromAsset(getAssets(), file + ".ttf"); }
        catch (RuntimeException missing) { return fallback; }
    }

    int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void rebuildTheme() {
        theme = new ShellTheme(this, shellPrefs.appearance(), regular, medium, semibold, bold, mono, monoMedium);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(theme.chrome);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
            if (controller != null) {
                int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(theme.dark ? 0 : flags, flags);
            }
        }
    }

    void setLightStatusBar(boolean lightIcons) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
            if (controller != null) {
                int flag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                controller.setSystemBarsAppearance(lightIcons ? 0 : flag, flag);
            }
        }
    }

    <T> void load(Callable<T> work, Consumer<T> success) { load(work, success, this::showError); }

    <T> void load(Callable<T> work, Consumer<T> success, Consumer<Exception> fail) {
        int view = viewRevision;
        NativeApi.Scope scope = api.scope();
        calls.execute(() -> {
            try {
                T value = api.scoped(scope, work);
                runOnUiThread(() -> {
                    if (!destroyed && viewRevision == view && api.current(scope)) success.accept(value);
                });
            } catch (CancellationException ignored) {
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (destroyed || viewRevision != view) return;
                    if (error instanceof NativeApi.Error problem && "signed_out".equals(problem.code) && !api.hasSession()) {
                        push().resetSession();
                        push().refresh(api, false);
                        membership = null;
                        showAuth(false);
                    } else if (api.current(scope)) fail.accept(error);
                });
            }
        });
    }

    private void mutate(IoAction work, Runnable success) {
        int view = viewRevision;
        calls.execute(() -> {
            try {
                work.run();
                runOnUiThread(() -> { if (!destroyed) success.run(); });
            } catch (CancellationException ignored) {
            } catch (Exception error) {
                runOnUiThread(() -> { if (!destroyed && view == viewRevision) showError(error); });
            }
        });
    }

    private interface IoAction { void run() throws IOException; }

    void showError(Exception error) {
        if (error instanceof java.net.SocketTimeoutException || error instanceof java.net.UnknownHostException
                || error instanceof java.net.ConnectException) {
            message(string(R.string.ui_unable_to_connect_to_heykefu_check_your_connection));
        } else {
            message(error.getMessage() == null ? string(R.string.ui_unable_to_complete_the_action_try_again) : error.getMessage());
        }
    }

    void message(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    void openBrowser(String value) {
        Uri url = Uri.parse(value.startsWith("/") && !value.startsWith("//") ? api.origin() + value : value);
        if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null) {
            message(string(R.string.ui_unable_to_open_this_link));
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException missing) {
            message(getString(R.string.browser_missing));
        }
    }

    void chooseFiles(boolean mediaOnly, Consumer<List<Uri>> callback) {
        fileCallback = callback;
        fileRevision = viewRevision;
        fileScope = api.scope();
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        if (mediaOnly) picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        try {
            startActivityForResult(picker, PICK_FILE);
        } catch (ActivityNotFoundException unavailable) {
            fileCallback = null;
            message(string(R.string.ui_unable_to_open_the_file_picker));
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE) return;
        Consumer<List<Uri>> callback = fileCallback;
        fileCallback = null;
        if (result != RESULT_OK || data == null || callback == null ||
                fileRevision != viewRevision || !api.current(fileScope)) return;

        LinkedHashSet<Uri> files = new LinkedHashSet<>();
        ClipData selection = data.getClipData();
        if (selection != null) {
            for (int i = 0; i < selection.getItemCount(); i++) {
                Uri uri = selection.getItemAt(i).getUri();
                if (uri != null && "content".equals(uri.getScheme())) files.add(uri);
            }
        }
        Uri single = data.getData();
        if (single != null && "content".equals(single.getScheme())) files.add(single);
        if (!files.isEmpty()) callback.accept(new ArrayList<>(files));
    }

    void watchTicket(String id, Runnable onChange) {
        watchedTicket = id;
        ticketUpdate = onChange;
    }

    void watchInbox(Runnable onChange) { inboxUpdate = onChange; }

    void showUpdateAvailable() {
        if (liveRefresh != null && screenRefresh != null) liveRefresh.setVisibility(View.VISIBLE);
    }

    private void received(String type, JSONObject envelope) {
        if (destroyed || !foreground || membership == null || type.isEmpty()) return;
        realtimeStatus = "live";
        String workspace = envelope.optString("workspace_id", "");
        if (!workspace.isEmpty() && !workspace.equals(workspaceId())) return;
        if (type.equals("notification.created") || type.equals("notification.read")) {
            if (type.equals("notification.created")) push().realtime(api, envelope);
            fetchUnreadNotifications();
        }
        if (type.equals("event.hidden") || type.equals("presence.diff")) return;
        boolean resync = type.equals("resync");
        boolean ticketEvent = type.startsWith("ticket.") || type.startsWith("message.") || type.startsWith("activity.");
        if (inboxUpdate != null && (ticketEvent || resync)) {
            inboxUpdate.run();
            return;
        }
        JSONObject data = envelope.optJSONObject("data");
        String ticketId = envelope.optString("ticket_id", data == null ? "" : data.optString("ticket_id"));
        JSONObject ticket = data == null ? null : data.optJSONObject("ticket");
        if (ticketId.isEmpty() && ticket != null) ticketId = ticket.optString("id");
        if (ticketUpdate != null && (resync || watchedTicket.equals(ticketId))) ticketUpdate.run();
        else if (inboxUpdate == null && ticketUpdate == null) showUpdateAvailable();
    }

    void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        } else if (api != null) push().refresh(api, true);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_NOTIFICATIONS && api != null) push().refresh(api, true);
    }

    AndroidPush push() { return ((HeyKefuApplication) getApplication()).push(); }
}
