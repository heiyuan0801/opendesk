package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;
import static com.heykefu.app.WorkspaceScreens.array;
import static com.heykefu.app.WorkspaceScreens.first;
import static com.heykefu.app.WorkspaceScreens.human;
import static com.heykefu.app.WorkspaceScreens.object;
import static com.heykefu.app.WorkspaceScreens.value;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Account tab aligned with iOS AccountView, AccountSwitcher, AccountAppearanceView, and AccountAboutView. */
final class AccountDesign {
    private static final String[] AVAILABILITY = {"online", "away", "offline"};

    private final MainActivity app;
    private final WorkspaceScreens screens;

    AccountDesign(WorkspaceScreens screens) {
        this.screens = screens;
        this.app = screens.app;
    }

    private ShellTheme theme() {
        return app.theme();
    }

    void show() {
        ShellTheme t = theme();
        LinearLayout page = app.page("", false, null);
        LinearLayout header = app.pageHeader();
        TextView title = ShellViews.text(app, t, string(R.string.ui_account), 26, t.fg, t.semibold);
        title.setLetterSpacing(-0.024f);
        header.setPadding(dp(20), dp(10), dp(20), dp(10));
        header.addView(title, size(-1, -2));
        page.setBackgroundColor(t.chrome);
        page.setPadding(dp(16), dp(8), dp(16), dp(48));

        List<JSONObject> accounts = app.api.accounts();
        String userId = app.userId();
        JSONObject account = accounts.stream().filter(item -> userId.equals(value(item, "id")))
                .findFirst().orElseGet(JSONObject::new);
        JSONObject workspace = app.memberships().stream().map(MainActivity::workspace)
                .filter(item -> app.workspaceId().equals(value(item, "id"))).findFirst().orElseGet(JSONObject::new);
        String workspaceName = value(workspace, "name");

        Profile profile = profile(page, account, userId, workspaceName);
        accountSwitcher(page, accounts, userId);

        TextView[] securitySubRef = new TextView[1];
        personal(page, securitySubRef);

        TextView[] savedRepliesCountRef = new TextView[1];
        TextView[] viewsCountRef = new TextView[1];
        inWorkspace(page, workspaceName, savedRepliesCountRef, viewsCountRef);

        workspaceSettings(page, workspace);
        helpAndEnding(page);

        app.load(() -> app.api.get("/v1/me"), me -> {
            JSONObject user = object(me, "user");
            profile.setUser(user);
            if (securitySubRef[0] != null && user.optBoolean("totp_enabled")) {
                securitySubRef[0].setText(string(R.string.shell_security_2fa_on));
            }
        }, ignored -> { });

        if (!app.workspaceId().isEmpty()) {
            app.load(() -> loadAvailability(userId), profile::setAvailability, ignored -> profile.showUnavailable());
            app.load(() -> app.api.get("/v1/saved-replies?limit=100"), resp -> {
                int count = array(resp, "data").length();
                if (savedRepliesCountRef[0] != null && count > 0) {
                    savedRepliesCountRef[0].setText(Integer.toString(count));
                    savedRepliesCountRef[0].setVisibility(View.VISIBLE);
                }
            }, ignored -> { });
            app.load(() -> app.api.get("/v1/views?limit=100"), resp -> {
                int count = array(resp, "data").length();
                if (viewsCountRef[0] != null && count > 0) {
                    viewsCountRef[0].setText(Integer.toString(count));
                    viewsCountRef[0].setVisibility(View.VISIBLE);
                }
            }, ignored -> { });
        }
    }

    private Profile profile(LinearLayout page, JSONObject initialUser, String userId, String workspaceName) {
        ShellTheme t = theme();
        LinearLayout card = panel(page, 0);
        LinearLayout identity = horizontal();
        identity.setPadding(dp(16), dp(16), dp(16), dp(16));
        identity.setMinimumHeight(dp(100));
        ShellViews.press(identity, t, () -> app.navigate(screens::profile));
        card.addView(identity, size(-1, -2));

        ShellTheme.Tone avTone = ShellTheme.avatarTone(userId.isEmpty() ? value(initialUser, "email") : userId);
        FrameLayout photo = new FrameLayout(app);
        identity.addView(photo, size(dp(58), dp(58)));
        TextView avatar = ShellViews.text(app, t, "", 19, t.toneText(avTone), t.semibold);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(t.rounded(t.soft(avTone), t.toneLine(avTone), 1, 29));
        photo.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        View dot = new View(app);
        FrameLayout.LayoutParams dotSize = new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.END | Gravity.BOTTOM);
        photo.addView(dot, dotSize);

        LinearLayout details = vertical();
        LinearLayout.LayoutParams detailsSize = new LinearLayout.LayoutParams(0, -2, 1f);
        detailsSize.setMarginStart(dp(14));
        identity.addView(details, detailsSize);
        TextView name = ShellViews.singleLine(app, t, "", 18, t.fg, t.semibold);
        details.addView(name, size(-1, -2));
        TextView email = ShellViews.singleLine(app, t, "", 14, t.fg3, t.regular);
        LinearLayout.LayoutParams emailSize = size(-1, -2);
        emailSize.topMargin = dp(3);
        details.addView(email, emailSize);

        if (!workspaceName.isEmpty()) {
            LinearLayout badges = horizontal();
            LinearLayout.LayoutParams badgesSize = size(-1, -2);
            badgesSize.topMargin = dp(7);
            details.addView(badges, badgesSize);
            badges.addView(workspacePill(workspaceName), size(-2, dp(22)));
            TextView rolePill = ShellViews.tonePill(app, t, human(app.workspaceRole()), ShellTheme.roleTone(app.workspaceRole()));
            LinearLayout.LayoutParams roleSize = size(-2, dp(22));
            roleSize.setMarginStart(dp(6));
            badges.addView(rolePill, roleSize);
        }
        identity.addView(ShellViews.glyph(app, t, "chevron", t.fg4, 15), size(dp(15), dp(15)));

        ShellViews.addHairline(card, t, 0);
        LinearLayout status = vertical();
        status.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.addView(status, size(-1, -2));
        LinearLayout statusHeading = horizontal();
        status.addView(statusHeading, size(-1, -2));
        statusHeading.addView(ShellViews.text(app, t, string(R.string.ui_availability), 13.5f, t.fg, t.semibold),
                new LinearLayout.LayoutParams(0, -2, 1f));
        TextView hint = ShellViews.text(app, t, "", 12, t.fg3, t.regular);
        statusHeading.addView(hint, size(-2, -2));
        LinearLayout options = horizontal();
        options.setPadding(dp(3), dp(3), dp(3), dp(3));
        options.setBackground(t.rounded(t.active, Color.TRANSPARENT, 9));
        LinearLayout.LayoutParams track = size(-1, dp(36));
        track.topMargin = dp(10);
        status.addView(options, track);

        Profile profile = new Profile(name, email, avatar, dot, hint, options);
        profile.setUser(initialUser);
        profile.drawAvailability(false);
        return profile;
    }

    private String loadAvailability(String userId) throws Exception {
        if (userId.isEmpty()) return "";
        String cursor = "";
        do {
            JSONObject response = app.api.get("/v1/members?limit=100" + (cursor.isEmpty() ? "" : "&cursor=" + enc(cursor)));
            JSONArray members = array(response, "data");
            for (int i = 0; i < members.length(); i++) {
                JSONObject item = members.optJSONObject(i);
                if (userId.equals(value(object(item, "user"), "id"))) return value(item, "availability");
            }
            String next = value(response, "next_cursor");
            if (next.equals(cursor)) break;
            cursor = next;
        } while (!cursor.isEmpty());
        return "";
    }

    /** Multi-account switcher panel matching iOS AccountSwitcherPanel (with per-account overflow menu). */
    private void accountSwitcher(LinearLayout page, List<JSONObject> accounts, String userId) {
        ShellTheme t = theme();
        LinearLayout group = accounts.size() > 1 ? group(page, string(R.string.ui_accounts), 14) : panel(page, 10);
        String host = app.displayHost();
        if (accounts.size() > 1) {
            for (int i = 0; i < accounts.size(); i++) {
                if (i > 0) ShellViews.addHairline(group, t, 58);
                JSONObject account = accounts.get(i);
                String id = value(account, "id");
                String email = value(account, "email");
                String name = first(value(account, "name"), email, string(R.string.ui_your_account));
                boolean active = id.equals(userId);

                LinearLayout row = horizontal();
                row.setMinimumHeight(dp(56));

                LinearLayout main = horizontal();
                main.setPaddingRelative(dp(14), dp(10), dp(8), dp(10));
                ShellViews.press(main, t, () -> {
                    if (!active) app.changeAccount(id);
                });
                main.addView(ShellViews.avatar(app, t, name, id, 34));

                LinearLayout copy = vertical();
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
                cLp.setMarginStart(dp(12));
                cLp.setMarginEnd(dp(8));
                copy.addView(ShellViews.singleLine(app, t, name, 15, t.fg, active ? t.semibold : t.regular));
                String detail = email.isEmpty() ? host : email + " · " + host;
                TextView sub = ShellViews.singleLine(app, t, detail, 12.5f, t.fg3, t.regular);
                LinearLayout.LayoutParams sLp = size(-1, -2);
                sLp.topMargin = dp(2);
                copy.addView(sub, sLp);
                main.addView(copy, cLp);

                if (active) {
                    main.addView(ShellViews.glyph(app, t, "check", t.fg, 15), size(dp(15), dp(15)));
                }
                row.addView(main, new LinearLayout.LayoutParams(0, -1, 1f));

                ImageButton more = new ImageButton(app);
                more.setImageDrawable(new UiIcon("more", t.fg3, dp(16)));
                more.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 20));
                more.setContentDescription(name);
                final String targetEmail = email.isEmpty() ? name : email;
                more.setOnClickListener(anchor -> {
                    PopupMenu menu = new PopupMenu(app, anchor);
                    if (!active) menu.getMenu().add(0, 1, 0, string(R.string.shell_switch_to_account));
                    menu.getMenu().add(0, 2, 1, string(R.string.ui_sign_out_2));
                    menu.setOnMenuItemClickListener(item -> {
                        if (item.getItemId() == 1) app.changeAccount(id);
                        else if (item.getItemId() == 2) app.confirmSignOutAccount(id, targetEmail);
                        return true;
                    });
                    menu.show();
                });
                row.addView(more, size(dp(44), dp(54)));
                group.addView(row, size(-1, -2));
            }
        }
        Runnable addAccount = accounts.size() < 5 ? app::addAccount : null;
        row(group, "plus", ShellTheme.Tone.GRAY, string(R.string.ui_add_another_account),
                accounts.size() <= 1 ? string(R.string.ui_stay_signed_in_to_both_and_switch_here) : "",
                "", addAccount, false, false, null, null);
    }

    private void personal(LinearLayout page, TextView[] securitySubRef) {
        LinearLayout group = group(page, string(R.string.ui_your_settings), 24);
        row(group, "profile", ShellTheme.Tone.INDIGO, string(R.string.ui_profile),
                string(R.string.ui_name_photo_and_what_customers_see), "", () -> app.navigate(screens::profile));
        row(group, "bell", ShellTheme.Tone.ROSE, string(R.string.ui_notifications),
                string(R.string.ui_what_reaches_your_email_phone_and_desktop), "", () -> webSettings("notifications"));
        boolean notifications = app.push().permissionEnabled() && app.push().registeredFor(app.userId());
        row(group, "phone", ShellTheme.Tone.GRAY, string(R.string.ui_this_phone), "",
                notifications ? string(R.string.ui_on) : string(R.string.ui_not_set_up), () -> app.navigate(this::phone));
        row(group, "security", ShellTheme.Tone.GREEN, string(R.string.ui_security),
                string(R.string.ui_password_two_factor_sessions), "", () -> app.navigate(app::showSecurity),
                true, false, securitySubRef, null);
        row(group, "mode", ShellTheme.Tone.AMBER, string(R.string.ui_appearance), "", appearanceLabel(),
                () -> app.navigate(this::appearance));
        row(group, "keyboard", ShellTheme.Tone.VIOLET, string(R.string.ui_keyboard_shortcuts),
                string(R.string.ui_with_a_keyboard_connected), "", () -> app.navigate(this::keyboard));
    }

    private String appearanceLabel() {
        return switch (app.shellPrefs().appearance()) {
            case ShellPrefs.APPEARANCE_LIGHT -> string(R.string.shell_appearance_light);
            case ShellPrefs.APPEARANCE_DARK -> string(R.string.shell_appearance_dark);
            default -> string(R.string.shell_appearance_auto);
        };
    }

    private void inWorkspace(LinearLayout page, String workspaceName,
                             TextView[] savedRepliesCountRef, TextView[] viewsCountRef) {
        String title = workspaceName.isEmpty() ? string(R.string.ui_workspaces) : string(R.string.ui_in, workspaceName);
        LinearLayout group = group(page, title, 24);
        row(group, "message", ShellTheme.Tone.TEAL, string(R.string.ui_saved_replies), "", "",
                () -> app.navigate(() -> browseSaved(false)), true, false, null, savedRepliesCountRef);
        row(group, "filter", ShellTheme.Tone.BLUE, string(R.string.ui_views), "", "",
                () -> app.navigate(() -> browseSaved(true)), true, false, null, viewsCountRef);
        row(group, "sidebar", ShellTheme.Tone.TEAL, string(R.string.ui_sidebar),
                string(R.string.ui_organize_sections_and_workspace_spaces), "", () -> app.navigate(app::showSpaces));
        int wsCount = app.memberships().size();
        row(group, "stack", ShellTheme.Tone.ORANGE, string(R.string.ui_workspaces),
                string(R.string.ui_switch_or_create_a_workspace), wsCount > 1 ? Integer.toString(wsCount) : "",
                () -> app.navigate(app::showWorkspaces));
    }

    private void workspaceSettings(LinearLayout page, JSONObject workspace) {
        LinearLayout general = group(page, string(R.string.ui_workspace), 24);
        row(general, "stack", ShellTheme.Tone.GRAY, string(R.string.ui_general), "", "", route("settings"));
        row(general, "profile", ShellTheme.Tone.GRAY, string(R.string.ui_members), "", "", route("members"));
        setting(general, "profile", string(R.string.ui_teams), "teams");
        setting(general, "card", string(R.string.ui_plan_and_billing), "billing");
        row(general, "mode", ShellTheme.Tone.VIOLET, string(R.string.ui_ai), "", "", route("ai"));
        setting(general, "sidebar", string(R.string.ui_integrations), "integrations");
        setting(general, "stack", string(R.string.ui_import), "import");

        boolean tickets = object(workspace, "settings").optBoolean("tickets_enabled", true);
        if (tickets) {
            LinearLayout inbox = group(page, string(R.string.ui_inbox), 24);
            setting(inbox, "tag", string(R.string.ui_labels), "tags");
            setting(inbox, "filter", string(R.string.ui_custom_fields), "custom-fields");
            setting(inbox, "filter", string(R.string.ui_assignment), "assignment");
            setting(inbox, "bell", string(R.string.ui_triage), "triage");
            setting(inbox, "clock", string(R.string.ui_business_hours), "business-hours");
            setting(inbox, "clock", string(R.string.ui_sla_policies), "sla");
            setting(inbox, "filter", string(R.string.ui_automations), "automations");
        }
        if (tickets || workspace.optBoolean("mail_available")) {
            LinearLayout channels = group(page, string(R.string.ui_channels), 24);
            if (tickets) {
                setting(channels, "message", string(R.string.ui_mailboxes), "mailboxes");
                setting(channels, "phone", string(R.string.ui_phone), "phone");
                row(channels, "message", ShellTheme.Tone.GRAY, string(R.string.ui_support_channels), "", "", route("channels"));
                setting(channels, "filter", string(R.string.ui_routing), "routing");
                setting(channels, "message", string(R.string.ui_brands_and_widgets), "brands");
            }
            if (workspace.optBoolean("mail_available")) {
                setting(channels, "message", string(R.string.ui_mail_accounts), "mail-accounts");
                setting(channels, "filter", string(R.string.ui_inbox_categories), "mail-categories");
            }
        }

        if (app.canAdmin()) {
            LinearLayout developers = group(page, string(R.string.ui_developers), 24);
            setting(developers, "security", string(R.string.ui_api_keys), "api-keys");
            setting(developers, "stack", string(R.string.ui_ai_clients), "ai-clients");
            setting(developers, "message", string(R.string.ui_webhooks), "webhooks");
            LinearLayout admin = group(page, string(R.string.ui_admin), 24);
            setting(admin, "tag", string(R.string.ui_audit_log), "audit-log");
        }

        LinearLayout workspaceApps = group(page, string(R.string.ui_workspace_apps), 24);
        row(workspaceApps, "stack", ShellTheme.Tone.GRAY, string(R.string.ui_browse_workspace_apps), "", "",
                () -> app.navigate(screens::directory));
    }

    private void helpAndEnding(LinearLayout page) {
        ShellTheme t = theme();
        LinearLayout group = group(page, string(R.string.ui_help), 24);
        row(group, "book", ShellTheme.Tone.VIOLET, string(R.string.ui_help_and_documentation), "", "",
                () -> app.openBrowser("/docs/"), false, true, null, null);
        row(group, "info", ShellTheme.Tone.CYAN, string(R.string.ui_about), "",
                string(R.string.ui_version_2) + BuildConfig.VERSION_NAME, () -> app.navigate(this::about));

        LinearLayout signOut = ShellViews.outlineButton(app, t, string(R.string.ui_sign_out), "sign_out",
                t.toneText(ShellTheme.Tone.RED), app::signOutCurrentAccount);
        LinearLayout.LayoutParams signOutLp = size(-1, dp(48));
        signOutLp.topMargin = dp(24);
        page.addView(signOut, signOutLp);

        // AccountFootnote matching iOS AccountView
        String footText = "HeyKefu " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ") · " + app.displayHost();
        TextView footnote = ShellViews.text(app, t, footText, 11.5f, t.fg4, t.mono);
        footnote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fLp = size(-1, -2);
        fLp.topMargin = dp(16);
        page.addView(footnote, fLp);
    }

    // --- Native sub-screens ---

    /** Native Appearance screen matching iOS AccountAppearanceView (theme mini-previews + AssigneeDisplay). */
    private void appearance() {
        ShellTheme t = theme();
        LinearLayout page = app.page(string(R.string.ui_appearance), true, null);

        String currentMode = app.shellPrefs().appearance();
        LinearLayout tiles = horizontal();
        String[][] modes = {
            {ShellPrefs.APPEARANCE_SYSTEM, string(R.string.shell_appearance_auto)},
            {ShellPrefs.APPEARANCE_LIGHT, string(R.string.shell_appearance_light)},
            {ShellPrefs.APPEARANCE_DARK, string(R.string.shell_appearance_dark)}
        };
        for (int i = 0; i < modes.length; i++) {
            String key = modes[i][0];
            String label = modes[i][1];
            boolean chosen = key.equals(currentMode);
            LinearLayout tile = appearanceTile(key, label, chosen, () -> {
                if (!chosen) app.applyAppearance(key);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i < modes.length - 1) lp.setMarginEnd(dp(12));
            tiles.addView(tile, lp);
        }
        LinearLayout.LayoutParams tilesLp = size(-1, -2);
        tilesLp.topMargin = dp(4);
        page.addView(tiles, tilesLp);

        String desc = switch (currentMode) {
            case ShellPrefs.APPEARANCE_LIGHT -> string(R.string.shell_appearance_light_desc);
            case ShellPrefs.APPEARANCE_DARK -> string(R.string.shell_appearance_dark_desc);
            default -> string(R.string.shell_appearance_auto_desc);
        };
        TextView footer = ShellViews.text(app, t, desc, 12.5f, t.fg3, t.regular);
        footer.setLineSpacing(dp(2), 1f);
        footer.setPaddingRelative(dp(4), dp(12), dp(4), 0);
        page.addView(footer, size(-1, -2));

        // Assignee in ticket list segmented control
        TextView assigneeHeading = ShellViews.sectionLabel(app, t, string(R.string.shell_assignee_in_list));
        LinearLayout.LayoutParams ahLp = size(-1, -2);
        ahLp.topMargin = dp(24);
        ahLp.bottomMargin = dp(8);
        page.addView(assigneeHeading, ahLp);

        LinearLayout segTrack = horizontal();
        segTrack.setPadding(dp(3), dp(3), dp(3), dp(3));
        segTrack.setBackground(t.rounded(t.active, Color.TRANSPARENT, 9));
        page.addView(segTrack, size(-1, dp(38)));
        drawAssigneeSegment(segTrack);

        TextView assigneeHint = ShellViews.text(app, t, string(R.string.shell_assignee_hint), 12.5f, t.fg3, t.regular);
        assigneeHint.setLineSpacing(dp(2), 1f);
        assigneeHint.setPaddingRelative(dp(4), dp(8), dp(4), 0);
        page.addView(assigneeHint, size(-1, -2));
    }

    private void drawAssigneeSegment(LinearLayout track) {
        ShellTheme t = theme();
        track.removeAllViews();
        String chosen = app.shellPrefs().assigneeDisplay();
        String[][] options = {
            {ShellPrefs.ASSIGNEE_PHOTO, string(R.string.shell_assignee_photo)},
            {ShellPrefs.ASSIGNEE_NAME, string(R.string.shell_assignee_name)},
            {ShellPrefs.ASSIGNEE_NONE, string(R.string.shell_assignee_none)}
        };
        for (String[] opt : options) {
            String key = opt[0];
            String label = opt[1];
            boolean selected = key.equals(chosen);
            TextView item = ShellViews.singleLine(app, t, label, 13.5f, selected ? t.fg : t.fg3, selected ? t.semibold : t.medium);
            item.setGravity(Gravity.CENTER);
            if (selected) item.setBackground(t.rounded(t.raised, t.line, 7));
            item.setOnClickListener(v -> {
                if (key.equals(app.shellPrefs().assigneeDisplay())) return;
                app.shellPrefs().setAssigneeDisplay(key);
                drawAssigneeSegment(track);
            });
            track.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
        }
    }

    private LinearLayout appearanceTile(String mode, String label, boolean chosen, Runnable onPick) {
        ShellTheme t = theme();
        LinearLayout col = vertical();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setOnClickListener(v -> onPick.run());

        FrameLayout frame = new FrameLayout(app);
        frame.setBackground(t.rounded(t.chrome, chosen ? t.fg : t.line, chosen ? Math.max(2, dp(2)) : Math.max(1, dp(1)), 12));
        frame.setClipToOutline(true);
        frame.setPadding(dp(2), dp(2), dp(2), dp(2));

        if (ShellPrefs.APPEARANCE_SYSTEM.equals(mode)) {
            LinearLayout split = horizontal();
            split.addView(miniAppPreview(false), new LinearLayout.LayoutParams(0, -1, 1f));
            split.addView(miniAppPreview(true), new LinearLayout.LayoutParams(0, -1, 1f));
            frame.addView(split, new FrameLayout.LayoutParams(-1, -1));
        } else {
            frame.addView(miniAppPreview(ShellPrefs.APPEARANCE_DARK.equals(mode)), new FrameLayout.LayoutParams(-1, -1));
        }
        col.addView(frame, size(-1, dp(138)));

        LinearLayout radioRow = horizontal();
        radioRow.setGravity(Gravity.CENTER);
        FrameLayout radio = new FrameLayout(app);
        radio.setBackground(t.rounded(Color.TRANSPARENT, chosen ? t.fg : t.lineStrong, Math.max(2, t.dp(1.5f)), 8));
        if (chosen) {
            View inner = new View(app);
            inner.setBackground(t.rounded(t.fg, Color.TRANSPARENT, 4));
            radio.addView(inner, new FrameLayout.LayoutParams(dp(8), dp(8), Gravity.CENTER));
        }
        LinearLayout.LayoutParams rLp = size(dp(16), dp(16));
        rLp.setMarginEnd(dp(6));
        radioRow.addView(radio, rLp);
        radioRow.addView(ShellViews.singleLine(app, t, label, 13.5f, chosen ? t.fg : t.fg2, chosen ? t.semibold : t.medium));

        LinearLayout.LayoutParams rrLp = size(-2, -2);
        rrLp.topMargin = dp(10);
        col.addView(radioRow, rrLp);
        return col;
    }

    /** Tiny inbox preview drawn in fixed Light or Dark colours (matching iOS AccountMiniApp). */
    private View miniAppPreview(boolean darkPreview) {
        int bg = darkPreview ? 0xFF141416 : 0xFFF5F5F5;
        int card = darkPreview ? 0xFF1B1C1F : Color.WHITE;
        int ink = darkPreview ? 0xFFE6E6E6 : 0xFF191919;
        int faint = darkPreview ? 0xFF3D3D42 : 0xFFE0E0E0;
        int[] dots = {0xFF2B6CF0, 0xFFD48806, 0xFF12A150, 0xFF7048E8};

        ShellTheme t = theme();
        LinearLayout root = vertical();
        root.setBackgroundColor(bg);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout header = horizontal();
        View circle = new View(app);
        circle.setBackground(t.rounded(faint, Color.TRANSPARENT, 6));
        header.addView(circle, size(dp(10), dp(10)));
        View bar = new View(app);
        bar.setBackground(t.rounded(ink, Color.TRANSPARENT, 2));
        LinearLayout.LayoutParams bLp = size(dp(28), dp(5));
        bLp.setMarginStart(dp(5));
        header.addView(bar, bLp);
        root.addView(header, size(-1, -2));

        LinearLayout list = vertical();
        list.setBackground(t.rounded(card, Color.TRANSPARENT, 6));
        list.setPadding(dp(5), dp(4), dp(5), dp(4));
        for (int i = 0; i < 4; i++) {
            LinearLayout row = horizontal();
            row.setPadding(0, dp(4), 0, dp(4));
            View dot = new View(app);
            dot.setBackground(t.rounded(dots[i], Color.TRANSPARENT, 3));
            row.addView(dot, size(dp(5), dp(5)));
            LinearLayout lines = vertical();
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, -2, 1f);
            lLp.setMarginStart(dp(4));
            View l1 = new View(app);
            l1.setBackground(t.rounded(ink, Color.TRANSPARENT, 2));
            lines.addView(l1, size(dp(28 + (i % 2) * 10), dp(3)));
            View l2 = new View(app);
            l2.setBackground(t.rounded(faint, Color.TRANSPARENT, 2));
            LinearLayout.LayoutParams l2Lp = size(-1, dp(3));
            l2Lp.topMargin = dp(3);
            lines.addView(l2, l2Lp);
            row.addView(lines, lLp);
            list.addView(row, size(-1, -2));
        }
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        listLp.topMargin = dp(6);
        root.addView(list, listLp);

        View dock = new View(app);
        dock.setBackground(t.rounded(card, faint, 1, 6));
        LinearLayout.LayoutParams dockLp = size(dp(40), dp(10));
        dockLp.gravity = Gravity.CENTER_HORIZONTAL;
        dockLp.topMargin = dp(6);
        root.addView(dock, dockLp);
        return root;
    }

    /** Native This Phone notification screen with iOS-style PushPrimer card. */
    private void phone() {
        ShellTheme t = theme();
        LinearLayout page = app.page(string(R.string.ui_this_phone), true, this::phone);

        LinearLayout primer = panel(page, 0);
        primer.setPadding(dp(18), dp(18), dp(18), dp(18));
        primer.addView(ShellViews.iconTile(app, t, "bell", ShellTheme.Tone.ROSE, 46), size(dp(46), dp(46)));
        TextView heading = ShellViews.text(app, t, string(R.string.shell_phone_primer_title), 18, t.fg, t.semibold);
        LinearLayout.LayoutParams hLp = size(-1, -2);
        hLp.topMargin = dp(14);
        primer.addView(heading, hLp);
        TextView body = ShellViews.text(app, t, string(R.string.shell_phone_primer_body), 14, t.fg2, t.regular);
        body.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams bLp = size(-1, -2);
        bLp.topMargin = dp(6);
        bLp.bottomMargin = dp(16);
        primer.addView(body, bLp);

        TextView pushStatus = ShellViews.text(app, t, "", 14, t.fg, t.medium);
        LinearLayout.LayoutParams statusLp = size(-1, -2);
        statusLp.bottomMargin = dp(14);
        primer.addView(pushStatus, statusLp);
        app.push().bindStatus(pushStatus);
        app.push().refresh(app.api, false);
        int action = app.push().permissionEnabled() ? R.string.android_push_retry : R.string.ui_allow_system_notifications;
        primer.addView(ShellViews.inkButton(app, t, string(action), null, app::requestNotifications),
                size(-1, dp(46)));

        LinearLayout group = group(page, string(R.string.ui_notifications), 20);
        row(group, "phone", ShellTheme.Tone.GRAY, string(R.string.shell_open_system_settings), "", "", () -> {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, app.getPackageName());
            try {
                app.startActivity(intent);
            } catch (RuntimeException fallback) {
                app.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", app.getPackageName(), null)));
            }
        }, false, true, null, null);
    }

    private void keyboard() {
        LinearLayout page = app.page(string(R.string.ui_keyboard_shortcuts), true, null);
        LinearLayout group = group(page, string(R.string.ui_navigation), 0);
        row(group, "keyboard", ShellTheme.Tone.VIOLET, "Tab", string(R.string.ui_move_to_the_next_control), "", null);
        row(group, "keyboard", ShellTheme.Tone.VIOLET, "Shift + Tab", string(R.string.ui_move_to_the_previous_control), "", null);
        row(group, "keyboard", ShellTheme.Tone.VIOLET, "Enter", string(R.string.ui_activate_the_focused_control), "", null);
    }

    private void about() {
        ShellTheme t = theme();
        LinearLayout page = app.page(string(R.string.ui_about), true, null);

        LinearLayout hero = vertical();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(16), dp(16), dp(16), dp(20));
        FrameLayout logoCard = new FrameLayout(app);
        logoCard.setBackground(t.rounded(t.surface, t.line, 18));
        logoCard.addView(ShellViews.glyph(app, t, "logo", t.fg, 30), new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
        hero.addView(logoCard, size(dp(64), dp(64)));
        TextView appTitle = ShellViews.text(app, t, "HeyKefu", 20, t.fg, t.semibold);
        LinearLayout.LayoutParams atLp = size(-2, -2);
        atLp.topMargin = dp(12);
        hero.addView(appTitle, atLp);
        TextView ver = ShellViews.text(app, t,
                string(R.string.ui_version_2) + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")",
                13, t.fg3, t.mono);
        LinearLayout.LayoutParams vLp = size(-2, -2);
        vLp.topMargin = dp(4);
        hero.addView(ver, vLp);
        page.addView(hero, size(-1, -2));

        LinearLayout group = group(page, "HeyKefu", 0);
        row(group, "info", ShellTheme.Tone.CYAN, string(R.string.ui_version), "", BuildConfig.VERSION_NAME, null);
        row(group, "globe", ShellTheme.Tone.BLUE, app.displayHost(), "", "",
                () -> app.openBrowser("/"), false, true, null, null);
    }

    private void browseSaved(boolean views) {
        String title = views ? string(R.string.ui_views) : string(R.string.ui_saved_replies);
        LinearLayout page = app.page(title, true, () -> browseSaved(views));
        LinearLayout group = group(page, title, 0);
        String path = views ? "views" : "saved-replies";
        row(group, "filter", ShellTheme.Tone.GRAY, string(R.string.ui_manage_in_browser), "", "",
                () -> webSettings(path), false, true, null, null);
        screens.rows(group, "/v1/" + path + "?limit=40", string(R.string.ui_nothing_here_yet), item -> {
            String name = first(value(item, "name"), value(item, "title"));
            String id = value(item, "id");
            Runnable click = views && !id.isEmpty() ? () -> app.filterTickets("view_id", id, name) : null;
            row(group, views ? "filter" : "message", views ? ShellTheme.Tone.BLUE : ShellTheme.Tone.TEAL,
                    name, "", value(item, "shortcut"), click);
        });
    }

    private Runnable route(String endpoint) {
        return () -> app.navigate(() -> screens.show(endpoint));
    }

    private void setting(LinearLayout parent, String symbol, String title, String endpoint) {
        row(parent, symbol, ShellTheme.Tone.GRAY, title, "", "", () -> webSettings(endpoint));
    }

    private void webSettings(String endpoint) {
        app.openBrowser("/settings/" + endpoint + "?ws=" + enc(app.workspaceId()));
    }

    private LinearLayout group(LinearLayout page, String title, int topMargin) {
        ShellTheme t = theme();
        TextView heading = ShellViews.sectionLabel(app, t, title);
        LinearLayout.LayoutParams size = size(-1, -2);
        size.topMargin = dp(topMargin);
        page.addView(heading, size);
        return panel(page, 8);
    }

    private LinearLayout panel(LinearLayout page, int topMargin) {
        ShellTheme t = theme();
        LinearLayout panel = ShellViews.panel(app, t);
        LinearLayout.LayoutParams size = size(-1, -2);
        size.topMargin = dp(topMargin);
        page.addView(panel, size);
        return panel;
    }

    private void row(LinearLayout group, String symbol, ShellTheme.Tone tone, String title,
                     String subtitle, String accessory, Runnable action) {
        row(group, symbol, tone, title, subtitle, accessory, action, true, false, null, null);
    }

    private void row(LinearLayout group, String symbol, ShellTheme.Tone tone, String title,
                     String subtitle, String accessory, Runnable action, boolean disclosure,
                     boolean external, TextView[] subtitleRef, TextView[] accessoryRef) {
        ShellTheme t = theme();
        if (group.getChildCount() > 0) ShellViews.addHairline(group, t, 56);
        LinearLayout row = horizontal();
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        row.setMinimumHeight(dp(52));
        if (action != null) ShellViews.press(row, t, action);
        group.addView(row, size(-1, -2));

        FrameLayout tile = new FrameLayout(app);
        boolean neutral = tone == ShellTheme.Tone.GRAY;
        tile.setBackground(t.rounded(neutral ? t.active : t.tileFill(tone), neutral ? t.line : t.toneLine(tone), 1, 8));
        tile.addView(new AccountIcon(symbol, neutral ? t.fg2 : t.toneText(tone)),
                new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        row.addView(tile, size(dp(30), dp(30)));

        LinearLayout copy = vertical();
        LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(0, -2, 1f);
        fill.setMarginStart(dp(12));
        fill.setMarginEnd(dp(8));
        row.addView(copy, fill);
        copy.addView(ShellViews.text(app, t, title, 15.5f, t.fg, t.regular), size(-1, -2));
        if (!subtitle.isEmpty() || subtitleRef != null) {
            TextView subView = ShellViews.text(app, t, subtitle, 12.5f, t.fg3, t.regular);
            LinearLayout.LayoutParams textSize = size(-1, -2);
            textSize.topMargin = dp(2);
            copy.addView(subView, textSize);
            if (subtitleRef != null) subtitleRef[0] = subView;
        }

        TextView accessoryView = ShellViews.singleLine(app, t, accessory, 14, t.fg3, t.regular);
        accessoryView.setMaxWidth(dp(110));
        LinearLayout.LayoutParams accLp = size(-2, -2);
        accLp.setMarginEnd(dp(6));
        accessoryView.setVisibility(accessory.isEmpty() ? View.GONE : View.VISIBLE);
        row.addView(accessoryView, accLp);
        if (accessoryRef != null) accessoryRef[0] = accessoryView;

        if (action != null && external) {
            row.addView(ShellViews.glyph(app, t, "external", t.fg4, 13), size(dp(13), dp(13)));
        } else if (action != null && disclosure) {
            row.addView(ShellViews.glyph(app, t, "chevron", t.fg4, 13), size(dp(13), dp(13)));
        }
    }

    private LinearLayout workspacePill(String label) {
        ShellTheme t = theme();
        LinearLayout capsule = horizontal();
        capsule.setBackground(t.rounded(t.active, Color.TRANSPARENT, 5));
        capsule.setPadding(dp(5), 0, dp(7), 0);
        TextView initial = ShellViews.workspaceAvatar(app, t, label, app.workspaceId(), 14);
        capsule.addView(initial, size(dp(14), dp(14)));
        TextView name = ShellViews.singleLine(app, t, label, 11, t.fg2, t.semibold);
        name.setMaxWidth(dp(124));
        LinearLayout.LayoutParams labelSize = size(-2, -2);
        labelSize.setMarginStart(dp(5));
        capsule.addView(name, labelSize);
        return capsule;
    }

    private int dp(int value) { return app.dp(value); }

    private LinearLayout horizontal() { return ShellViews.horizontal(app); }
    private LinearLayout vertical() { return ShellViews.vertical(app); }
    private static LinearLayout.LayoutParams size(int width, int height) { return new LinearLayout.LayoutParams(width, height); }

    private final class Profile {
        private final TextView name;
        private final TextView email;
        private final TextView avatar;
        private final View presence;
        private final TextView hint;
        private final LinearLayout options;
        private String availability = "";

        Profile(TextView name, TextView email, TextView avatar, View presence, TextView hint, LinearLayout options) {
            this.name = name;
            this.email = email;
            this.avatar = avatar;
            this.presence = presence;
            this.hint = hint;
            this.options = options;
        }

        void setUser(JSONObject user) {
            String address = value(user, "email");
            String display = first(value(user, "name"), address, string(R.string.ui_your_account));
            name.setText(display);
            email.setText(address);
            avatar.setText(ShellViews.initials(display));
        }

        void setAvailability(String value) {
            availability = value;
            drawAvailability(false);
            if (value.isEmpty()) showUnavailable();
        }

        void showUnavailable() {
            hint.setText(string(R.string.ui_status_unavailable));
        }

        private void drawAvailability(boolean updating) {
            ShellTheme t = theme();
            hint.setText(switch (availability) {
                case "online" -> string(R.string.ui_you_get_new_tickets_and_chats);
                case "away" -> string(R.string.ui_assignment_skips_you_for_now);
                case "offline" -> string(R.string.ui_assignment_skips_you_until_you_re_back);
                default -> string(R.string.ui_checking_status);
            });
            presence.setBackground(t.rounded(availabilityColor(availability), t.surface, Math.max(2, dp(2)), 7));
            options.removeAllViews();
            for (String state : AVAILABILITY) {
                LinearLayout part = horizontal();
                part.setGravity(Gravity.CENTER);
                boolean selected = state.equals(availability);
                part.setSelected(selected);
                if (selected) part.setBackground(t.rounded(t.raised, t.line, 7));
                View dot = new View(app);
                dot.setBackground(t.rounded(availabilityColor(state), Color.TRANSPARENT, 4));
                LinearLayout.LayoutParams dotSize = size(dp(7), dp(7));
                dotSize.setMarginEnd(dp(6));
                part.addView(dot, dotSize);
                String label = switch (state) {
                    case "online" -> string(R.string.ui_online);
                    case "away" -> string(R.string.ui_away);
                    default -> string(R.string.ui_offline);
                };
                part.addView(ShellViews.text(app, t, label, 13, selected ? t.fg : t.fg3, selected ? t.semibold : t.medium),
                        size(-2, -2));
                part.setContentDescription(label);
                if (!updating && !availability.isEmpty()) {
                    ShellViews.press(part, t, () -> {
                        if (state.equals(availability)) return;
                        drawAvailability(true);
                        app.load(() -> app.api.patch("/v1/members/me/availability", data("availability", state)),
                                response -> setAvailability(value(response, "availability")), problem -> {
                                    drawAvailability(false);
                                    app.message(problem.getMessage());
                                });
                    });
                }
                LinearLayout.LayoutParams segment = new LinearLayout.LayoutParams(0, -1, 1f);
                segment.setMarginEnd(dp(1));
                options.addView(part, segment);
            }
        }

        private int availabilityColor(String state) {
            ShellTheme t = theme();
            return switch (state) {
                case "online" -> t.solid(ShellTheme.Tone.GREEN);
                case "away" -> t.solid(ShellTheme.Tone.AMBER);
                default -> t.fg4;
            };
        }
    }

    private final class AccountIcon extends View {
        private final String icon;
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);

        AccountIcon(String icon, int color) {
            super(app);
            this.icon = icon;
            pen.setColor(color);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(1.55f);
            pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setStrokeJoin(Paint.Join.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 24f, getHeight() / 24f);
            switch (icon) {
                case "chevron" -> points(canvas, 9, 5, 15, 12, 9, 19);
                case "plus" -> { points(canvas, 12, 5, 12, 19); points(canvas, 5, 12, 19, 12); }
                case "profile" -> {
                    canvas.drawRoundRect(2, 5, 22, 19, 2, 2, pen);
                    canvas.drawCircle(8, 10, 2, pen);
                    canvas.drawArc(4.5f, 13, 11.5f, 18, 180, 180, false, pen);
                    points(canvas, 14, 10, 19, 10);
                    points(canvas, 14, 14, 18, 14);
                }
                case "bell" -> {
                    Path bell = new Path();
                    bell.moveTo(5, 17); bell.cubicTo(7, 15, 7, 12, 7, 9);
                    bell.cubicTo(7, 2, 17, 2, 17, 9); bell.cubicTo(17, 12, 17, 15, 19, 17);
                    bell.close();
                    canvas.drawPath(bell, pen);
                    canvas.drawArc(9, 17, 15, 21, 20, 140, false, pen);
                }
                case "phone" -> {
                    canvas.drawRoundRect(7, 2, 17, 22, 2.5f, 2.5f, pen);
                    points(canvas, 10, 18.5f, 14, 18.5f);
                }
                case "security" -> {
                    canvas.drawRoundRect(6, 10, 18, 21, 2, 2, pen);
                    canvas.drawArc(8.5f, 3, 15.5f, 13, 180, 180, false, pen);
                    points(canvas, 8.5f, 8, 8.5f, 10);
                    points(canvas, 15.5f, 8, 15.5f, 10);
                    points(canvas, 12, 14, 12, 17);
                }
                case "mode" -> {
                    canvas.drawCircle(12, 12, 8, pen);
                    pen.setStyle(Paint.Style.FILL);
                    canvas.drawArc(4, 4, 20, 20, 90, 180, true, pen);
                    pen.setStyle(Paint.Style.STROKE);
                }
                case "keyboard" -> {
                    canvas.drawRoundRect(2, 6, 22, 18, 2, 2, pen);
                    for (int x = 6; x <= 18; x += 4) {
                        canvas.drawPoint(x, 10, pen);
                        canvas.drawPoint(x, 13, pen);
                    }
                    points(canvas, 9, 15.5f, 15, 15.5f);
                }
                case "message" -> {
                    points(canvas, 5, 4, 20, 4, 20, 16, 10, 16, 5, 20, 5, 4);
                    points(canvas, 8, 8, 17, 8); points(canvas, 8, 12, 14, 12);
                }
                case "filter" -> {
                    canvas.drawCircle(12, 12, 9, pen);
                    points(canvas, 7, 9, 17, 9);
                    points(canvas, 8.5f, 12, 15.5f, 12);
                    points(canvas, 10.5f, 15, 13.5f, 15);
                }
                case "sidebar", "card" -> {
                    canvas.drawRoundRect(3, 5, 21, 19, 2, 2, pen);
                    if (icon.equals("sidebar")) points(canvas, 9, 5, 9, 19);
                    else { points(canvas, 3, 9, 21, 9); points(canvas, 7, 15, 11, 15); }
                }
                case "stack" -> {
                    points(canvas, 3, 8, 12, 3, 21, 8, 12, 13, 3, 8);
                    points(canvas, 3, 12, 12, 17, 21, 12);
                    points(canvas, 3, 16, 12, 21, 21, 16);
                }
                case "tag" -> {
                    points(canvas, 4, 5, 12, 5, 21, 14, 14, 21, 4, 11, 4, 5);
                    canvas.drawCircle(8, 9, 1, pen);
                }
                case "clock" -> {
                    canvas.drawCircle(12, 12, 9, pen);
                    points(canvas, 12, 7, 12, 12, 15, 14);
                }
                case "book" -> {
                    points(canvas, 3, 5, 8, 5, 12, 8, 16, 5, 21, 5, 21, 18, 16, 18, 12, 21, 8, 18, 3, 18, 3, 5);
                    points(canvas, 12, 8, 12, 20);
                }
                default -> {
                    canvas.drawCircle(12, 12, 9, pen);
                    canvas.drawPoint(12, 7, pen);
                    points(canvas, 12, 10, 12, 17);
                }
            }
            canvas.restore();
        }

        private void points(Canvas canvas, float... points) {
            Path path = new Path();
            path.moveTo(points[0], points[1]);
            for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
            canvas.drawPath(path, pen);
        }
    }
}
