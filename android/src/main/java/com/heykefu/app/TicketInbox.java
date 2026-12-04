package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.TicketUi.value;

import android.app.Dialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Ticket inbox list aligned with iOS InboxView, GlassHeaderBar, InboxTeamTabs, InboxSwitcherBar,
 * InboxActiveFilters, InboxSummaryStrip, FilterSheet, ScopeSheet, and floating InboxBulkBar.
 */
final class TicketInbox {
    private enum Folder {
        UNASSIGNED("unassigned", R.string.ui_unassigned, "open,pending,on_hold", "none", false),
        MINE("mine", R.string.ui_my_tickets, "open,pending,on_hold", "me", false),
        OPEN("open", R.string.ui_all_open, "open", "", false),
        PENDING("pending", R.string.ui_pending, "pending,on_hold", "", false),
        SOLVED("solved", R.string.ui_solved, "solved,closed", "", false),
        SPAM("spam", R.string.ui_spam, "", "", true);

        final String id;
        final int title;
        final String status;
        final String assignee;
        final boolean spam;

        Folder(String id, int title, String status, String assignee, boolean spam) {
            this.id = id;
            this.title = title;
            this.status = status;
            this.assignee = assignee;
            this.spam = spam;
        }

        String title() { return string(title); }

        static Folder byId(String id) {
            for (Folder f : values()) {
                if (f.id.equals(id)) return f;
            }
            return MINE;
        }
    }

    private enum TeamTab {
        UNASSIGNED(R.string.ui_unassigned, "open,pending,on_hold", "none"),
        OPEN(R.string.ui_open, "open", ""),
        PENDING(R.string.ui_pending, "pending,on_hold", ""),
        ALL(R.string.shell_all_tab, "", "");

        final int title;
        final String status;
        final String assignee;

        TeamTab(int title, String status, String assignee) {
            this.title = title;
            this.status = status;
            this.assignee = assignee;
        }

        String title() { return string(title); }
    }

    private final MainActivity app;
    private final TicketScreens tickets;
    private final InboxDesign design;
    private final boolean searching;
    private final String fixedKey;
    private final String fixedValue;
    private final String fixedTitle;

    private String workspace = "";
    private Folder folder = Folder.MINE;
    private TeamTab teamTab = TeamTab.UNASSIGNED;
    private String filterText = "";
    private String statusOverride;
    private String assignmentOverride;
    private String channelFilter = "";
    private String sort = "";
    private String mailbox = "";
    private boolean urgentOnly;
    private boolean searchOpen;

    TicketInbox(MainActivity app, TicketScreens tickets, boolean searching) {
        this.app = app;
        this.tickets = tickets;
        this.design = new InboxDesign(app);
        this.searching = searching;
        this.fixedKey = "";
        this.fixedValue = "";
        this.fixedTitle = "";
    }

    TicketInbox(MainActivity app, TicketScreens tickets, String key, String value, String title) {
        this.app = app;
        this.tickets = tickets;
        this.design = new InboxDesign(app);
        this.searching = false;
        this.fixedKey = key;
        this.fixedValue = value;
        this.fixedTitle = title;
    }

    void show() {
        String current = app.workspaceId();
        if (current == null || current.isEmpty()) return;
        if (!workspace.equals(current)) {
            workspace = current;
            folder = Folder.MINE;
            teamTab = TeamTab.UNASSIGNED;
            filterText = "";
            mailbox = "";
            searchOpen = searching;
            resetFilters();
        }
        LinearLayout page = app.page("", searching || isFixed(), this::show, true);
        LinearLayout panel = design.panel();
        page.addView(panel, new LinearLayout.LayoutParams(-1, -2, 1f));

        LinearLayout mailboxViews = design.vertical();
        panel.addView(mailboxViews, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout teamTabViews = design.vertical();
        panel.addView(teamTabViews, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout activeFilterViews = design.vertical();
        panel.addView(activeFilterViews, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout summaryViews = design.vertical();
        panel.addView(summaryViews, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout rows = design.vertical();
        panel.addView(rows, new LinearLayout.LayoutParams(-1, -2));

        ListPage list = new ListPage(page, mailboxViews, teamTabViews, activeFilterViews, summaryViews, rows);
        list.header(false);
        list.renderTeamTabs();
        list.renderActiveFilters();
        list.loadMailboxes();
        if (searching && filterText.isEmpty()) {
            rows.addView(ShellViews.emptyState(app, app.theme(), "search",
                    string(R.string.ui_search_tickets),
                    string(R.string.shell_search_everywhere),
                    null, null));
        } else {
            list.fetch(false);
        }
        app.watchInbox(list::refreshLive);
        app.setBackInterceptor(list::handleBack);
    }

    private boolean isFixed() { return !fixedKey.isEmpty(); }
    private boolean isTeamScope() { return "team_id".equals(fixedKey); }

    private String title() {
        if (searching) return string(R.string.ui_search_tickets);
        return isFixed() ? fixedTitle : folder.title();
    }

    private void resetFilters() {
        statusOverride = null;
        assignmentOverride = null;
        channelFilter = "";
        sort = "";
        urgentOnly = false;
    }

    private int activeFilterCount() {
        int count = 0;
        if (statusOverride != null) count++;
        if (assignmentOverride != null) count++;
        if (!channelFilter.isEmpty()) count++;
        if (urgentOnly) count++;
        if (!sort.isEmpty()) count++;
        return count;
    }

    private final class ListPage {
        private final LinearLayout page;
        private final LinearLayout mailboxViews;
        private final LinearLayout teamTabViews;
        private final LinearLayout activeFilterViews;
        private final LinearLayout summaryViews;
        private final LinearLayout rows;
        private final String pageWorkspace = workspace;
        private final List<JSONObject> loaded = new ArrayList<>();
        private final List<JSONObject> mailboxes = new ArrayList<>();
        private final Set<String> selected = new LinkedHashSet<>();
        private final TicketSwipeRow.SwipeCoordinator swipeCoordinator = new TicketSwipeRow.SwipeCoordinator();
        private final List<JSONObject> cachedMembers = new ArrayList<>();

        private JSONObject summary;
        private TextView subtitle;
        private TextView more;
        private LinearLayout floatingBulkBar;
        private int generation;
        private String cursor = "";
        private String path;
        private boolean paginating;
        private boolean refreshQueued;
        private boolean selecting;
        private boolean submitting;

        ListPage(LinearLayout page, LinearLayout mailboxViews, LinearLayout teamTabViews,
                 LinearLayout activeFilterViews, LinearLayout summaryViews, LinearLayout rows) {
            this.page = page;
            this.mailboxViews = mailboxViews;
            this.teamTabViews = teamTabViews;
            this.activeFilterViews = activeFilterViews;
            this.summaryViews = summaryViews;
            this.rows = rows;
            ViewTreeObserver vto = rows.getViewTreeObserver();
            ViewTreeObserver.OnScrollChangedListener scrollCloser = swipeCoordinator::closeIfOpen;
            vto.addOnScrollChangedListener(scrollCloser);
            rows.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {}
                @Override public void onViewDetachedFromWindow(View v) {
                    if (vto.isAlive()) vto.removeOnScrollChangedListener(scrollCloser);
                }
            });
        }

        boolean handleBack() {
            if (swipeCoordinator.closeIfOpen()) return true;
            if (selecting) {
                selectMode(false);
                return true;
            }
            if (searchOpen && !searching) {
                searchOpen = false;
                boolean hadQuery = !filterText.isEmpty();
                filterText = "";
                header(false);
                if (hadQuery) fetch(false);
                return true;
            }
            return false;
        }

        void header(boolean focus) {
            ShellTheme t = app.theme();
            LinearLayout bar = app.pageHeader();
            bar.removeAllViews();
            bar.setMinimumHeight(t.dp(58));
            bar.setPaddingRelative(t.dp(16), t.dp(6), t.dp(16), t.dp(8));
            bar.setGravity(Gravity.CENTER_VERTICAL);
            subtitle = null;

            if (selecting) {
                selectionHeader(bar);
                return;
            }
            if (searchOpen) {
                searchField(bar, focus);
                return;
            }

            ImageButton menu = app.iconButton(bar, searching || isFixed() ? "back" : "menu",
                    searching || isFixed() ? string(R.string.ui_back) : string(R.string.ui_folders_teams_and_views),
                    searching || isFixed() ? app::goBack : this::openScopeSheet);
            spaceAfter(menu, 10);

            LinearLayout titles = design.vertical();
            if (!searching && !isFixed()) {
                titles.setOnClickListener(v -> openScopeSheet());
            }
            bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView titleView = design.single(title(), 19, t.fg);
            titleView.setLetterSpacing(-0.022f);
            titleView.setTypeface(t.semibold);
            titles.addView(titleView, new LinearLayout.LayoutParams(-1, -2));

            subtitle = design.single("", 13, t.fg3);
            titles.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));
            updateSubtitle();

            ImageButton searchBtn = app.iconButton(bar, "search", string(R.string.ui_search), () -> {
                searchOpen = true;
                header(true);
            });
            spaceAfter(searchBtn, 8);

            // Filter button with numeric blue badge when filters/sort are active (iOS GlassCircleButton)
            int filterCount = activeFilterCount();
            FrameLayout filterWrap = new FrameLayout(app);
            ImageButton filterBtn = app.iconButton(filterWrap, "filter",
                    filterCount > 0 ? string(R.string.ui_filter_and_sort_filters_active) : string(R.string.ui_filter_and_sort),
                    this::filterSheet);
            filterBtn.setSelected(filterCount > 0);
            if (filterCount > 0) {
                TextView badge = ShellViews.text(app, t, Integer.toString(filterCount), 9.5f, Color.WHITE, t.monoMedium);
                badge.setGravity(Gravity.CENTER);
                badge.setMinWidth(t.dp(16));
                badge.setMinHeight(t.dp(16));
                badge.setPadding(t.dp(4), 0, t.dp(4), 0);
                badge.setBackground(t.rounded(t.solid(ShellTheme.Tone.BLUE), t.chrome, Math.max(2, t.dp(1.5f)), 8));
                FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(-2, t.dp(16), Gravity.TOP | Gravity.END);
                filterWrap.addView(badge, bLp);
            }
            LinearLayout.LayoutParams fwLp = new LinearLayout.LayoutParams(t.dp(44), t.dp(44));
            if (app.canWrite()) fwLp.setMarginEnd(t.dp(8));
            bar.addView(filterWrap, fwLp);

            if (app.canWrite()) {
                ImageButton create = app.iconButton(bar, "plus", string(R.string.ui_new_ticket),
                        () -> app.navigate(tickets::create));
                create.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, 22));
                create.setImageDrawable(new UiIcon("plus", t.inverseFg, t.dp(20)));
            }
        }

        private void spaceAfter(View button, int dpWidth) {
            if (button.getLayoutParams() instanceof LinearLayout.LayoutParams parameters) {
                parameters.setMarginEnd(app.dp(dpWidth));
                button.setLayoutParams(parameters);
            }
        }

        /** Selection header matching iOS InboxSelectHeader (close, count, capsule Select all / Deselect all). */
        private void selectionHeader(LinearLayout bar) {
            ShellTheme t = app.theme();
            ImageButton close = app.iconButton(bar, "close", string(R.string.ui_cancel_selection), () -> selectMode(false));
            close.setEnabled(!submitting);
            spaceAfter(close, 10);

            String label = selected.isEmpty()
                    ? string(R.string.shell_select_tickets)
                    : string(R.string.ui_selected, selected.size());
            TextView count = design.single(label, 19, t.fg);
            count.setTypeface(t.semibold);
            bar.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));

            boolean allSelected = !loaded.isEmpty() && selected.size() == loaded.size();
            TextView allBtn = ShellViews.text(app, t,
                    allSelected ? string(R.string.shell_deselect_all) : string(R.string.shell_select_all),
                    14, t.fg, t.medium);
            allBtn.setGravity(Gravity.CENTER);
            allBtn.setPaddingRelative(t.dp(14), 0, t.dp(14), 0);
            allBtn.setBackground(t.ripple(t.glassFill, t.line, 22));
            allBtn.setEnabled(!submitting && !loaded.isEmpty());
            allBtn.setOnClickListener(v -> {
                if (allSelected) {
                    selected.clear();
                } else {
                    selected.clear();
                    for (int i = 0; i < Math.min(loaded.size(), 100); i++) {
                        String id = value(loaded.get(i), "id");
                        if (!id.isEmpty()) selected.add(id);
                    }
                }
                header(false);
                redrawRows();
                syncBulkBar();
            });
            bar.addView(allBtn, new LinearLayout.LayoutParams(-2, t.dp(42)));
        }

        private void selectMode(boolean enabled) {
            selectMode(enabled, null);
        }

        private void selectMode(boolean enabled, String preselectId) {
            swipeCoordinator.closeAllImmediate();
            selected.clear();
            if (enabled && preselectId != null && !preselectId.isEmpty()) selected.add(preselectId);
            selecting = enabled;
            mailboxViews.setVisibility(enabled ? View.GONE : View.VISIBLE);
            teamTabViews.setVisibility(enabled ? View.GONE : View.VISIBLE);
            activeFilterViews.setVisibility(enabled ? View.GONE : View.VISIBLE);
            app.setTabBarVisible(!enabled);
            header(false);
            redrawRows();
            renderSummary();
            syncBulkBar();
        }

        /** Floating glass capsule bulk bar matching iOS InboxBulkBar. */
        private void syncBulkBar() {
            FrameLayout host = app.screenBody();
            if (host == null) return;
            if (floatingBulkBar != null) {
                host.removeView(floatingBulkBar);
                floatingBulkBar = null;
            }
            if (!selecting) return;

            ShellTheme t = app.theme();
            LinearLayout capsule = ShellViews.horizontal(app);
            capsule.setGravity(Gravity.CENTER);
            capsule.setPaddingRelative(t.dp(8), t.dp(6), t.dp(8), t.dp(6));
            capsule.setBackground(t.rounded(t.glassFill, t.line, 30));
            capsule.setElevation(t.dp(6));
            boolean enabled = !selected.isEmpty() && !submitting;
            capsule.setAlpha(enabled ? 1f : 0.45f);

            addBulkAction(capsule, "account", string(R.string.shell_bulk_assign), enabled, this::bulkAssignSheet);
            addBulkAction(capsule, "status", string(R.string.shell_bulk_status), enabled, this::bulkStatusSheet);
            addBulkAction(capsule, "priority", string(R.string.shell_bulk_priority), enabled, this::bulkPrioritySheet);
            addBulkAction(capsule, "more", string(R.string.shell_bulk_more), enabled, this::bulkMoreSheet);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, t.dp(60), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin = t.dp(12);
            host.addView(capsule, lp);
            floatingBulkBar = capsule;
        }

        private void addBulkAction(LinearLayout capsule, String symbol, String title, boolean enabled, Runnable action) {
            ShellTheme t = app.theme();
            LinearLayout item = ShellViews.vertical(app);
            item.setGravity(Gravity.CENTER);
            item.setPaddingRelative(t.dp(12), t.dp(4), t.dp(12), t.dp(4));
            item.setMinimumWidth(t.dp(64));
            if (enabled) {
                item.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 20));
                item.setOnClickListener(v -> action.run());
            }
            item.addView(ShellViews.glyph(app, t, symbol, t.fg, 17), new LinearLayout.LayoutParams(t.dp(17), t.dp(17)));
            TextView lbl = ShellViews.singleLine(app, t, title, 10.5f, t.fg2, t.medium);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-2, -2);
            lLp.topMargin = t.dp(3);
            item.addView(lbl, lLp);
            capsule.addView(item, new LinearLayout.LayoutParams(-2, -1));
        }

        private void bulkAssignSheet() {
            TicketActionSheets.showAssigneePicker(app, "", cachedMembers, fetched -> {
                cachedMembers.clear();
                cachedMembers.addAll(fetched);
            }, choice -> {
                Object val = choice.id().isEmpty() ? JSONObject.NULL : choice.id();
                bulkPatch(NativeApi.data("assignee_id", val));
            });
        }

        private void bulkPatch(JSONObject patch) {
            if (submitting || selected.isEmpty()) return;
            submitting = true;
            header(false);
            syncBulkBar();
            JSONObject body = NativeApi.data("ids", new JSONArray(selected), "patch", patch);
            app.load(() -> app.api.post("/v1/tickets/bulk", body), ignored -> {
                submitting = false;
                selectMode(false);
                fetch(false);
            }, error -> {
                submitting = false;
                header(false);
                syncBulkBar();
                TicketUi.report(app, error);
            });
        }

        private void bulkStatusSheet() {
            ShellTheme t = app.theme();
            ShellViews.showSheet(app, string(R.string.shell_bulk_status), null, null, true, (body, dialog) -> {
                LinearLayout panel = ShellViews.panel(app, t);
                for (int i = 0; i < TicketUi.STATUSES.length; i++) {
                    if (i > 0) ShellViews.addHairline(panel, t, 46);
                    String st = TicketUi.STATUSES[i];
                    sheetChoiceRow(panel, "status", ShellTheme.statusTone(st), TicketUi.status(st), false,
                            () -> bulk(dialog, NativeApi.data("status", st)));
                }
                body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            });
        }

        private void bulkPrioritySheet() {
            ShellTheme t = app.theme();
            ShellViews.showSheet(app, string(R.string.shell_bulk_priority), null, null, true, (body, dialog) -> {
                LinearLayout panel = ShellViews.panel(app, t);
                for (int i = 0; i < TicketUi.PRIORITIES.length; i++) {
                    if (i > 0) ShellViews.addHairline(panel, t, 46);
                    String pr = TicketUi.PRIORITIES[i];
                    sheetChoiceRow(panel, "priority", ShellTheme.priorityTone(pr), TicketUi.priority(pr), false,
                            () -> bulk(dialog, NativeApi.data("priority", pr)));
                }
                body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            });
        }

        private void bulkMoreSheet() {
            ShellTheme t = app.theme();
            ShellViews.showSheet(app, string(R.string.ui_ticket_actions), null, null, true, (body, dialog) -> {
                LinearLayout panel = ShellViews.panel(app, t);
                sheetChoiceRow(panel, "alert", ShellTheme.Tone.RED, string(R.string.shell_mark_spam), false,
                        () -> bulk(dialog, NativeApi.data("is_spam", true)));
                body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            });
        }

        private void bulk(Dialog dialog, JSONObject patch) {
            if (submitting || selected.isEmpty()) return;
            dialog.dismiss();
            submitting = true;
            header(false);
            syncBulkBar();
            JSONObject body = NativeApi.data("ids", new JSONArray(selected), "patch", patch);
            app.load(() -> app.api.post("/v1/tickets/bulk", body), ignored -> {
                submitting = false;
                selectMode(false);
                fetch(false);
            }, error -> {
                submitting = false;
                header(false);
                syncBulkBar();
                TicketUi.report(app, error);
            });
        }

        private void toggleRow(String id) {
            if (submitting) return;
            if (!selected.remove(id)) {
                if (selected.size() >= 100) {
                    app.message(string(R.string.ui_select_up_to_100_tickets));
                    return;
                }
                selected.add(id);
            }
            header(false);
            redrawRows();
            syncBulkBar();
        }

        /** Morphing capsule search bar matching iOS GlassHeaderBar. */
        private void searchField(LinearLayout bar, boolean focus) {
            ShellTheme t = app.theme();
            LinearLayout pill = ShellViews.horizontal(app);
            pill.setPaddingRelative(t.dp(14), 0, t.dp(8), 0);
            pill.setBackground(t.rounded(t.glassFill, t.line, 22));
            pill.setElevation(t.dp(1));

            ImageView lens = ShellViews.glyph(app, t, "search", t.fg2, 16);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(t.dp(16), t.dp(16));
            lLp.setMarginEnd(t.dp(8));
            pill.addView(lens, lLp);

            EditText field = new EditText(app);
            field.setSingleLine(true);
            field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            field.setTextColor(t.fg);
            field.setHintTextColor(t.fg4);
            field.setTextSize(15.5f);
            field.setTypeface(t.regular);
            field.setBackground(null);
            field.setSelectAllOnFocus(false);
            field.setHint(searching ? string(R.string.ui_search_tickets) : string(R.string.ui_search_this_inbox));
            field.setText(filterText);
            field.setSelection(field.length());
            pill.addView(field, new LinearLayout.LayoutParams(0, -1, 1f));

            ImageButton clearBtn = new ImageButton(app);
            clearBtn.setImageDrawable(new UiIcon("close", t.fg4, t.dp(14)));
            clearBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 14));
            clearBtn.setContentDescription(string(R.string.shell_clear));
            clearBtn.setVisibility(filterText.isEmpty() ? View.GONE : View.VISIBLE);
            clearBtn.setOnClickListener(v -> field.setText(""));
            pill.addView(clearBtn, new LinearLayout.LayoutParams(t.dp(28), t.dp(28)));

            bar.addView(pill, new LinearLayout.LayoutParams(0, t.dp(44), 1f));

            ImageButton close = app.iconButton(bar, "close", string(R.string.ui_close_search), () -> {
                keyboard(field, false);
                if (searching) {
                    app.goBack();
                    return;
                }
                searchOpen = false;
                filterText = "";
                header(false);
                fetch(false);
            });
            if (close.getLayoutParams() instanceof LinearLayout.LayoutParams parameters) {
                parameters.setMarginStart(t.dp(10));
                close.setLayoutParams(parameters);
            }

            Runnable apply = () -> {
                if (searchOpen && TicketUi.active(app, page, pageWorkspace)) {
                    updateSearch(field.getText().toString().trim());
                }
            };
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence text, int start, int before, int count) {
                    clearBtn.setVisibility(text == null || text.length() == 0 ? View.GONE : View.VISIBLE);
                    field.removeCallbacks(apply);
                    field.postDelayed(apply, 280);
                }
                @Override public void afterTextChanged(Editable text) { }
            });
            field.setOnEditorActionListener((view, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH
                        && (event == null || event.getKeyCode() != KeyEvent.KEYCODE_ENTER || event.getAction() != KeyEvent.ACTION_DOWN)) {
                    return false;
                }
                field.removeCallbacks(apply);
                apply.run();
                keyboard(field, false);
                return true;
            });
            if (focus) field.post(() -> keyboard(field, true));
        }

        private void keyboard(EditText field, boolean show) {
            InputMethodManager keyboard = app.getSystemService(InputMethodManager.class);
            if (keyboard == null) return;
            if (show) {
                field.requestFocus();
                keyboard.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            } else {
                keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
                field.clearFocus();
            }
        }

        private void updateSearch(String query) {
            if (filterText.equals(query)) return;
            filterText = query;
            fetch(false);
        }

        private void openScopeSheet() {
            app.spacesScreen().openScopeSheet(new SpacesScreen.ScopeDelegate() {
                @Override public String currentFolderId() { return folder.id; }
                @Override public String currentMailboxId() { return mailbox; }
                @Override public void onSelectFolder(String folderId) {
                    folder = Folder.byId(folderId);
                    mailbox = "";
                    filterText = "";
                    searchOpen = false;
                    resetFilters();
                    header(false);
                    renderMailboxes();
                    renderActiveFilters();
                    fetch(false);
                }
                @Override public void onSelectMailbox(String mailboxId) {
                    mailbox = mailboxId;
                    header(false);
                    renderMailboxes();
                    fetch(false);
                }
                @Override public void onRefresh() { fetch(false); }
            });
        }

        /** iOS FilterSheet: grouped Sort panel + flow-wrapped toggle chips for Priority, Status, Assignment, Channel. */
        private void filterSheet() {
            ShellTheme t = app.theme();
            final String[] pendingStatus = {statusOverride};
            final String[] pendingAssign = {assignmentOverride};
            final String[] pendingChannel = {channelFilter};
            final String[] pendingSort = {sort};
            final boolean[] pendingUrgent = {urgentOnly};

            final Runnable[] rerender = new Runnable[1];
            ShellViews.showSheet(app, string(R.string.ui_filter_and_sort), string(R.string.shell_clear), () -> {
                pendingStatus[0] = null;
                pendingAssign[0] = null;
                pendingChannel[0] = "";
                pendingSort[0] = "";
                pendingUrgent[0] = false;
                if (rerender[0] != null) rerender[0].run();
            }, true, (body, dialog) -> {
                LinearLayout content = ShellViews.vertical(app);
                body.addView(content, new LinearLayout.LayoutParams(-1, -2));

                rerender[0] = () -> {
                    content.removeAllViews();

                    // Sort section (grouped white Panel)
                    TextView sortLbl = ShellViews.sectionLabel(app, t, string(R.string.ui_sort_by));
                    LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(-1, -2);
                    slLp.bottomMargin = t.dp(8);
                    content.addView(sortLbl, slLp);

                    String[][] sorts = {
                        {"", string(R.string.ui_latest_activity)},
                        {"created_at", string(R.string.ui_date_created)},
                        {"priority", string(R.string.ui_priority)},
                        {"due", string(R.string.ui_sla_due)}
                    };
                    LinearLayout sortPanel = ShellViews.panel(app, t);
                    for (int i = 0; i < sorts.length; i++) {
                        if (i > 0) ShellViews.addHairline(sortPanel, t, 14);
                        String key = sorts[i][0];
                        String label = sorts[i][1];
                        boolean chosen = key.equals(pendingSort[0]);
                        sheetChoiceRow(sortPanel, null, ShellTheme.Tone.GRAY, label, chosen, () -> {
                            pendingSort[0] = key;
                            rerender[0].run();
                        });
                    }
                    content.addView(sortPanel, new LinearLayout.LayoutParams(-1, -2));

                    // Priority chips
                    addFilterChipGroup(content, string(R.string.ui_priority), flow -> {
                        flow.addView(toggleChip(string(R.string.ui_all_priorities), !pendingUrgent[0], () -> {
                            pendingUrgent[0] = false;
                            rerender[0].run();
                        }));
                        flow.addView(toggleChip(string(R.string.ui_urgent_only), pendingUrgent[0], () -> {
                            pendingUrgent[0] = !pendingUrgent[0];
                            rerender[0].run();
                        }));
                    });

                    // Status chips
                    if (!"status".equals(fixedKey)) {
                        addFilterChipGroup(content, string(R.string.ui_status), flow -> {
                            flow.addView(toggleChip(string(R.string.ui_folder_default), pendingStatus[0] == null, () -> {
                                pendingStatus[0] = null;
                                rerender[0].run();
                            }));
                            flow.addView(toggleChip(string(R.string.ui_all_statuses), "".equals(pendingStatus[0]), () -> {
                                pendingStatus[0] = "";
                                rerender[0].run();
                            }));
                            for (String st : TicketUi.STATUSES) {
                                flow.addView(toggleChip(TicketUi.status(st), st.equals(pendingStatus[0]), () -> {
                                    pendingStatus[0] = st.equals(pendingStatus[0]) ? null : st;
                                    rerender[0].run();
                                }));
                            }
                        });
                    }

                    // Assignment chips
                    if (!"assignee".equals(fixedKey)) {
                        addFilterChipGroup(content, string(R.string.ui_assignment), flow -> {
                            String[][] options = {
                                {null, string(R.string.ui_folder_default)},
                                {"", string(R.string.ui_all_assignments)},
                                {"me", string(R.string.ui_assigned_to_me)},
                                {"none", string(R.string.ui_unassigned)}
                            };
                            for (String[] opt : options) {
                                String val = opt[0];
                                boolean on = (val == null && pendingAssign[0] == null) || (val != null && val.equals(pendingAssign[0]));
                                flow.addView(toggleChip(opt[1], on, () -> {
                                    pendingAssign[0] = val;
                                    rerender[0].run();
                                }));
                            }
                            if (!"team_id".equals(fixedKey)) {
                                flow.addView(toggleChip(string(R.string.ui_my_teams), "mine".equals(pendingAssign[0]), () -> {
                                    pendingAssign[0] = "mine".equals(pendingAssign[0]) ? null : "mine";
                                    rerender[0].run();
                                }));
                            }
                        });
                    }

                    // Channel chips
                    if (!"channel".equals(fixedKey)) {
                        addFilterChipGroup(content, string(R.string.shell_channel), flow -> {
                            flow.addView(toggleChip(string(R.string.shell_all_channels), pendingChannel[0].isEmpty(), () -> {
                                pendingChannel[0] = "";
                                rerender[0].run();
                            }));
                            String[] channels = {"email", "chat", "phone", "portal", "api"};
                            for (String ch : channels) {
                                flow.addView(toggleChip(AndroidStrings.label(ch), ch.equals(pendingChannel[0]), () -> {
                                    pendingChannel[0] = ch.equals(pendingChannel[0]) ? "" : ch;
                                    rerender[0].run();
                                }));
                            }
                        });
                    }

                    // Apply CTA
                    LinearLayout applyBtn = ShellViews.inkButton(app, t, string(R.string.ui_apply_filters), null, () -> {
                        statusOverride = pendingStatus[0];
                        assignmentOverride = pendingAssign[0];
                        channelFilter = pendingChannel[0];
                        sort = pendingSort[0];
                        urgentOnly = pendingUrgent[0];
                        dialog.dismiss();
                        header(false);
                        renderActiveFilters();
                        fetch(false);
                    });
                    LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, t.dp(48));
                    aLp.topMargin = t.dp(20);
                    content.addView(applyBtn, aLp);
                };
                rerender[0].run();
            });
        }

        private void addFilterChipGroup(LinearLayout parent, String heading, java.util.function.Consumer<ShellViews.FlowLayout> build) {
            ShellTheme t = app.theme();
            TextView lbl = ShellViews.sectionLabel(app, t, heading);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-1, -2);
            lLp.topMargin = t.dp(18);
            lLp.bottomMargin = t.dp(8);
            parent.addView(lbl, lLp);
            ShellViews.FlowLayout flow = new ShellViews.FlowLayout(app, t.dp(7), t.dp(7));
            build.accept(flow);
            parent.addView(flow, new LinearLayout.LayoutParams(-1, -2));
        }

        private TextView toggleChip(String title, boolean selected, Runnable onClick) {
            ShellTheme t = app.theme();
            TextView chip = ShellViews.singleLine(app, t, title, 13.5f, selected ? t.inverseFg : t.fg2, selected ? t.semibold : t.medium);
            chip.setGravity(Gravity.CENTER);
            chip.setPaddingRelative(t.dp(12), t.dp(7), t.dp(12), t.dp(7));
            chip.setBackground(t.ripple(selected ? t.inverse : t.surface, selected ? t.inverse : t.line, 9));
            chip.setOnClickListener(v -> onClick.run());
            return chip;
        }

        private void sheetChoiceRow(LinearLayout panel, String symbol, ShellTheme.Tone tone,
                                    String title, boolean selected, Runnable action) {
            ShellTheme t = app.theme();
            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(14), t.dp(11), t.dp(14), t.dp(11));
            row.setMinimumHeight(t.dp(46));
            ShellViews.press(row, t, action);
            if (symbol != null) {
                ImageView icon = ShellViews.glyph(app, t, symbol,
                        tone == ShellTheme.Tone.GRAY ? t.fg2 : t.toneText(tone), 16);
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
                iLp.setMarginEnd(t.dp(12));
                row.addView(icon, iLp);
            }
            row.addView(ShellViews.singleLine(app, t, title, 15, t.fg, selected ? t.semibold : t.regular),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            if (selected) {
                row.addView(ShellViews.glyph(app, t, "check", t.fg, 15), new LinearLayout.LayoutParams(t.dp(15), t.dp(15)));
            }
            panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        /** Team inbox underline tabs matching iOS InboxTeamTabs. */
        void renderTeamTabs() {
            teamTabViews.removeAllViews();
            if (!isTeamScope()) return;
            ShellTheme t = app.theme();
            HorizontalScrollView scroll = new HorizontalScrollView(app);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = ShellViews.horizontal(app);
            strip.setPaddingRelative(t.dp(12), 0, t.dp(12), 0);
            for (TeamTab item : TeamTab.values()) {
                boolean active = item == teamTab;
                LinearLayout tabCol = ShellViews.vertical(app);
                tabCol.setGravity(Gravity.CENTER_HORIZONTAL);
                tabCol.setPaddingRelative(t.dp(10), t.dp(8), t.dp(10), 0);
                tabCol.setOnClickListener(v -> {
                    if (teamTab == item) return;
                    teamTab = item;
                    renderTeamTabs();
                    fetch(false);
                });
                TextView lbl = ShellViews.singleLine(app, t, item.title(), 14, active ? t.fg : t.fg3, active ? t.semibold : t.regular);
                tabCol.addView(lbl, new LinearLayout.LayoutParams(-2, -2));
                View bar = new View(app);
                bar.setBackground(t.rounded(active ? t.fg : Color.TRANSPARENT, Color.TRANSPARENT, 2));
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-1, t.dp(2));
                bLp.topMargin = t.dp(7);
                tabCol.addView(bar, bLp);
                strip.addView(tabCol, new LinearLayout.LayoutParams(-2, t.dp(38)));
            }
            scroll.addView(strip, new HorizontalScrollView.LayoutParams(-2, -2));
            teamTabViews.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
            design.rule(teamTabViews, 0);
        }

        /** Removable active filter chips strip matching iOS InboxActiveFilters. */
        void renderActiveFilters() {
            activeFilterViews.removeAllViews();
            if (activeFilterCount() == 0) return;
            ShellTheme t = app.theme();
            HorizontalScrollView scroll = new HorizontalScrollView(app);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(14), t.dp(7), t.dp(14), t.dp(7));

            if (urgentOnly) {
                row.addView(design.filterChip(string(R.string.ui_urgent_only), () -> {
                    urgentOnly = false;
                    header(false);
                    renderActiveFilters();
                    fetch(false);
                }));
            }
            if (statusOverride != null) {
                String lbl = statusOverride.isEmpty() ? string(R.string.ui_all_statuses) : TicketUi.status(statusOverride);
                row.addView(design.filterChip(lbl, () -> {
                    statusOverride = null;
                    header(false);
                    renderActiveFilters();
                    fetch(false);
                }));
            }
            if (assignmentOverride != null) {
                String lbl = switch (assignmentOverride) {
                    case "" -> string(R.string.ui_all_assignments);
                    case "me" -> string(R.string.ui_assigned_to_me);
                    case "none" -> string(R.string.ui_unassigned);
                    case "mine" -> string(R.string.ui_my_teams);
                    default -> assignmentOverride;
                };
                row.addView(design.filterChip(lbl, () -> {
                    assignmentOverride = null;
                    header(false);
                    renderActiveFilters();
                    fetch(false);
                }));
            }
            if (!channelFilter.isEmpty()) {
                row.addView(design.filterChip(AndroidStrings.label(channelFilter), () -> {
                    channelFilter = "";
                    header(false);
                    renderActiveFilters();
                    fetch(false);
                }));
            }
            if (!sort.isEmpty()) {
                String lbl = switch (sort) {
                    case "created_at" -> string(R.string.ui_date_created);
                    case "priority" -> string(R.string.ui_priority);
                    case "due" -> string(R.string.ui_sla_due);
                    default -> sort;
                };
                row.addView(design.filterChip(lbl, () -> {
                    sort = "";
                    header(false);
                    renderActiveFilters();
                    fetch(false);
                }));
            }

            TextView clear = ShellViews.text(app, t, string(R.string.shell_clear), 12.5f, t.fg3, t.medium);
            clear.setPaddingRelative(t.dp(6), t.dp(4), t.dp(6), t.dp(4));
            clear.setOnClickListener(v -> {
                resetFilters();
                header(false);
                renderActiveFilters();
                fetch(false);
            });
            row.addView(clear, new LinearLayout.LayoutParams(-2, -2));

            scroll.addView(row, new HorizontalScrollView.LayoutParams(-2, -2));
            activeFilterViews.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
            design.rule(activeFilterViews, 0);
        }

        void loadMailboxes() {
            if (!app.canWrite() || searching || (isFixed() && !fixedKey.equals("mailbox_id"))) return;
            app.load(() -> app.api.get("/v1/mailboxes?limit=100"), response -> {
                mailboxes.clear();
                JSONArray inboxes = TicketUi.array(response, "data");
                for (int i = 0; i < inboxes.length(); i++) {
                    JSONObject item = inboxes.optJSONObject(i);
                    if (!value(item, "id").isEmpty()) mailboxes.add(item);
                }
                mailboxes.sort(Comparator.comparing(this::mailboxTitle, String.CASE_INSENSITIVE_ORDER));
                renderMailboxes();
            }, ignored -> { });
        }

        private String mailboxTitle(JSONObject item) {
            String name = value(item, "name");
            return name.isEmpty() ? value(item, "email") : name;
        }

        private void renderMailboxes() {
            mailboxViews.removeAllViews();
            if (mailboxes.size() < 2 && !fixedKey.equals("mailbox_id")) return;
            ShellTheme t = app.theme();
            String chosen = fixedKey.equals("mailbox_id") ? fixedValue : mailbox;
            String name = string(R.string.ui_all_inboxes);
            for (JSONObject item : mailboxes) {
                if (value(item, "id").equals(chosen)) name = mailboxTitle(item);
            }
            boolean filteredMailbox = !chosen.isEmpty();
            LinearLayout pill = ShellViews.horizontal(app);
            pill.setPaddingRelative(t.dp(10), 0, t.dp(10), 0);
            pill.setBackground(t.ripple(t.surface, filteredMailbox ? t.fg4 : t.line, 8));
            pill.setOnClickListener(v -> mailboxSheet());

            ImageView tray = ShellViews.glyph(app, t, "inbox", t.fg3, 13);
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
            trLp.setMarginEnd(t.dp(6));
            pill.addView(tray, trLp);

            pill.addView(ShellViews.singleLine(app, t, name, 13, filteredMailbox ? t.fg : t.fg2, t.medium));

            ImageView down = ShellViews.glyph(app, t, "down", t.fg4, 11);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(11), t.dp(11));
            dLp.setMarginStart(t.dp(6));
            pill.addView(down, dLp);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, t.dp(28));
            params.setMarginStart(t.dp(16));
            params.topMargin = t.dp(8);
            params.bottomMargin = t.dp(8);
            mailboxViews.addView(pill, params);
            design.rule(mailboxViews, 0);
        }

        private void mailboxSheet() {
            ShellTheme t = app.theme();
            String chosen = fixedKey.equals("mailbox_id") ? fixedValue : mailbox;
            ShellViews.showSheet(app, string(R.string.ui_ticket_inbox), null, null, true, (body, dialog) -> {
                LinearLayout panel = ShellViews.panel(app, t);
                sheetChoiceRow(panel, "inbox", ShellTheme.Tone.GRAY, string(R.string.ui_all_inboxes), chosen.isEmpty(),
                        () -> pickMailbox("", dialog));
                for (JSONObject item : mailboxes) {
                    ShellViews.addHairline(panel, t, 46);
                    String id = value(item, "id");
                    sheetChoiceRow(panel, "inbox", ShellTheme.Tone.BLUE, mailboxTitle(item), id.equals(chosen),
                            () -> pickMailbox(id, dialog));
                }
                body.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            });
        }

        private void pickMailbox(String id, Dialog dialog) {
            dialog.dismiss();
            if (fixedKey.equals("mailbox_id")) {
                if (id.isEmpty()) app.goBack();
                else app.navigate(() -> tickets.filter("mailbox_id", id, string(R.string.ui_ticket_inbox)));
                return;
            }
            if (mailbox.equals(id)) return;
            mailbox = id;
            renderMailboxes();
            fetch(false);
        }

        void fetch(boolean next) {
            if (next && cursor.isEmpty()) return;
            paginating = next;
            if (!next) {
                rows.removeAllViews();
                summaryViews.removeAllViews();
                loaded.clear();
                summary = null;
                more = null;
                cursor = "";
                path = listPath();
                updateSubtitle();
            }
            if (searching && filterText.isEmpty()) {
                rows.addView(ShellViews.emptyState(app, app.theme(), "search",
                        string(R.string.ui_search_tickets),
                        string(R.string.shell_search_everywhere), null, null));
                return;
            }
            if (more != null) more.setEnabled(false);
            int request = ++generation;
            String requestPath = next ? path + "&cursor=" + NativeApi.enc(cursor) : path;
            View placeholder = next
                    ? design.label(string(R.string.ui_loading), 13.5f, app.theme().fg3)
                    : ShellViews.skeletonRows(app, app.theme(), 7);
            if (next && placeholder instanceof TextView tv) {
                tv.setGravity(Gravity.CENTER);
                tv.setPadding(app.dp(16), app.dp(16), app.dp(16), app.dp(16));
            }
            rows.addView(placeholder);

            TicketUi.load(app, () -> app.api.get(requestPath), response -> {
                if (!valid(request)) return;
                rows.removeView(placeholder);
                if (more != null) rows.removeView(more);
                renderItems(response);
                if (!next) loadSummary(request, requestPath);
            }, () -> {
                if (!valid(request)) return;
                rows.removeView(placeholder);
                if (more == null) {
                    rows.addView(ShellViews.emptyState(app, app.theme(), "wifi_off",
                            string(R.string.shell_load_error_title),
                            string(R.string.ui_unable_to_connect_to_heykefu_check_your_connection),
                            string(R.string.ui_try_again),
                            () -> fetch(false)));
                } else {
                    more.setEnabled(true);
                }
            });
        }

        void refreshLive() {
            if (path == null || refreshQueued || (searching && filterText.isEmpty())) return;
            if (selecting || paginating || swipeCoordinator.isOpen()) {
                app.showUpdateAvailable();
                return;
            }
            refreshQueued = true;
            rows.postDelayed(() -> {
                refreshQueued = false;
                if (!TicketUi.active(app, page, pageWorkspace) || paginating) return;
                int request = ++generation;
                String requestPath = path;
                app.load(() -> app.api.get(requestPath), response -> {
                    if (!valid(request)) return;
                    rows.removeAllViews();
                    loaded.clear();
                    renderItems(response);
                    loadSummary(request, requestPath);
                }, error -> {
                    if (valid(request)) app.showUpdateAvailable();
                });
            }, 350);
        }

        private boolean valid(int request) { return request == generation && TicketUi.active(app, page, pageWorkspace); }

        private void renderItems(JSONObject response) {
            more = null;
            JSONArray items = TicketUi.array(response, "data");
            for (int i = 0; i < items.length(); i++) {
                JSONObject ticket = items.optJSONObject(i);
                String id = value(ticket, "id");
                if (!id.isEmpty()) loaded.add(ticket);
            }
            cursor = value(response, "next_cursor");
            redrawRows();
            updateSubtitle();
            renderSummary();
        }

        private void redrawRows() {
            swipeCoordinator.closeAllImmediate();
            rows.removeAllViews();
            more = null;
            boolean hideAssignee = !searching && !isFixed() && folder == Folder.MINE && assignmentOverride == null;
            boolean canSwipe = app.canWrite() && !selecting;
            String meId = app.userId();
            for (JSONObject ticket : loaded) {
                String id = value(ticket, "id");
                if (canSwipe) {
                    LinearLayout rowView = design.rowContent(ticket, hideAssignee, false, false);
                    boolean done = TicketActionSheets.isDoneStatus(value(ticket, "status"));
                    boolean mine = !meId.isEmpty() && meId.equals(value(ticket.optJSONObject("assignee"), "id"));
                    boolean snoozed = TicketActionSheets.isSnoozed(ticket);
                    TicketSwipeRow swipeRow = new TicketSwipeRow(app, app.theme(), swipeCoordinator,
                            rowView, true, done, mine, snoozed, new TicketSwipeRow.Callbacks() {
                        @Override public void onTap() { app.openTicket(id); }
                        @Override public void onLongPress() { openContextMenu(ticket); }
                        @Override public void onSolveOrReopen() { solveOrReopen(ticket); }
                        @Override public void onSnooze() { openSnooze(ticket); }
                        @Override public void onTakeOrAssign() { assignToMe(ticket); }
                        @Override public void onAssignPicker() { openAssignPicker(ticket); }
                    });
                    rows.addView(swipeRow, new LinearLayout.LayoutParams(-1, -2));
                } else {
                    rows.addView(design.row(ticket, hideAssignee, selecting, selected.contains(id), () -> {
                        if (selecting) toggleRow(id);
                        else app.openTicket(id);
                    }), new LinearLayout.LayoutParams(-1, -2));
                }
            }
            if (loaded.isEmpty()) {
                boolean hasFilter = activeFilterCount() > 0 || !filterText.isEmpty();
                rows.addView(ShellViews.emptyState(app, app.theme(), hasFilter ? "filter" : "inbox",
                        hasFilter ? string(R.string.shell_empty_filtered_title) : string(R.string.ui_no_tickets_in_this_inbox),
                        hasFilter ? string(R.string.shell_empty_filtered_msg) : string(R.string.shell_empty_inbox_msg),
                        hasFilter ? string(R.string.ui_clear_filters) : null,
                        hasFilter ? () -> {
                            resetFilters();
                            filterText = "";
                            searchOpen = false;
                            header(false);
                            renderActiveFilters();
                            fetch(false);
                        } : null));
            }
            if (!cursor.isEmpty()) more = design.action(rows, string(R.string.ui_load_more), () -> fetch(true));
        }

        // --- Swipe, long-press, optimistic patch, Undo & required-fields-on-solve ---

        private void openContextMenu(JSONObject ticket) {
            if (!app.canWrite() || selecting) return;
            String id = value(ticket, "id");
            TicketActionSheets.showTicketContextMenu(app, ticket, new TicketActionSheets.ContextCallbacks() {
                @Override public void onSelect() { selectMode(true, id); }
                @Override public void onAssignToMe() { assignToMe(ticket); }
                @Override public void onAssignPicker() { openAssignPicker(ticket); }
                @Override public void onSolveOrReopen() { solveOrReopen(ticket); }
                @Override public void onSnooze() { openSnooze(ticket); }
                @Override public void onStatus(String st) { changeStatus(ticket, st); }
                @Override public void onPriority(String pr) { changePriority(ticket, pr); }
                @Override public void onToggleSpam() { toggleSpam(ticket); }
            });
        }

        private void solveOrReopen(JSONObject ticket) {
            String prevStatus = value(ticket, "status");
            boolean done = TicketActionSheets.isDoneStatus(prevStatus);
            String target = done ? "open" : "solved";
            String num = value(ticket, "number");
            String toast = done ? string(R.string.swipe_reopened_toast, num) : string(R.string.swipe_solved_toast, num);
            JSONObject patch = NativeApi.data("status", target);
            JSONObject undoPatch = NativeApi.data("status", prevStatus.isEmpty() ? "open" : prevStatus);
            patchTicketOptimistically(ticket, patch, undoPatch, toast, !done);
        }

        private void changeStatus(JSONObject ticket, String targetStatus) {
            String prevStatus = value(ticket, "status");
            if (targetStatus.equals(prevStatus)) return;
            String num = value(ticket, "number");
            boolean closing = TicketActionSheets.isDoneStatus(targetStatus);
            String toast = closing ? string(R.string.swipe_solved_toast, num)
                    : ("#" + num + " · " + TicketUi.status(targetStatus));
            patchTicketOptimistically(ticket, NativeApi.data("status", targetStatus),
                    NativeApi.data("status", prevStatus.isEmpty() ? "open" : prevStatus), toast, closing);
        }

        private void changePriority(JSONObject ticket, String targetPriority) {
            String prevPriority = value(ticket, "priority");
            if (targetPriority.equals(prevPriority)) return;
            String num = value(ticket, "number");
            patchTicketOptimistically(ticket, NativeApi.data("priority", targetPriority),
                    NativeApi.data("priority", prevPriority.isEmpty() ? "normal" : prevPriority),
                    "#" + num + " · " + TicketUi.priority(targetPriority), false);
        }

        private void toggleSpam(JSONObject ticket) {
            boolean wasSpam = ticket.optBoolean("spam", false);
            boolean nextSpam = !wasSpam;
            String num = value(ticket, "number");
            String toast = nextSpam ? string(R.string.swipe_marked_spam_toast, num)
                    : string(R.string.swipe_unmarked_spam_toast, num);
            patchTicketOptimistically(ticket, NativeApi.data("spam", nextSpam),
                    NativeApi.data("spam", wasSpam), toast, false);
        }

        private void openSnooze(JSONObject ticket) {
            String prevUntil = value(ticket, "snoozed_until");
            String prevStatus = value(ticket, "status");
            String num = value(ticket, "number");
            TicketActionSheets.showSnoozeSheet(app, ticket, until -> {
                JSONObject patch = NativeApi.data("snoozed_until", until.toString());
                JSONObject undo = NativeApi.data("snoozed_until", prevUntil.isEmpty() ? JSONObject.NULL : prevUntil);
                if (!prevStatus.isEmpty()) {
                    try { undo.put("status", prevStatus); } catch (Exception ignored) {}
                }
                patchTicketOptimistically(ticket, patch, undo, string(R.string.swipe_snoozed_toast, num), false);
            }, () -> {
                JSONObject patch = NativeApi.data("snoozed_until", JSONObject.NULL);
                JSONObject undo = NativeApi.data("snoozed_until", prevUntil.isEmpty() ? JSONObject.NULL : prevUntil);
                patchTicketOptimistically(ticket, patch, undo, string(R.string.swipe_unsnoozed_toast, num), false);
            });
        }

        private void assignToMe(JSONObject ticket) {
            String meId = app.userId();
            if (meId == null || meId.isEmpty()) return;
            String prevId = value(ticket.optJSONObject("assignee"), "id");
            if (meId.equals(prevId)) return;
            String num = value(ticket, "number");
            JSONObject meUser = app.me().optJSONObject("user");
            String myName = meUser != null ? TicketUi.name(meUser) : string(R.string.ui_you);
            JSONObject patch = NativeApi.data("assignee_id", meId);
            JSONObject undo = NativeApi.data("assignee_id", prevId.isEmpty() ? JSONObject.NULL : prevId);
            patchTicketOptimistically(ticket, patch, undo, string(R.string.swipe_assigned_me_toast, num),
                    false, meId, myName);
        }

        private void openAssignPicker(JSONObject ticket) {
            String prevId = value(ticket.optJSONObject("assignee"), "id");
            String num = value(ticket, "number");
            TicketActionSheets.showAssigneePicker(app, prevId, cachedMembers, fetched -> {
                cachedMembers.clear();
                cachedMembers.addAll(fetched);
            }, choice -> {
                if (choice.id().equals(prevId)) return;
                Object nextVal = choice.id().isEmpty() ? JSONObject.NULL : choice.id();
                JSONObject patch = NativeApi.data("assignee_id", nextVal);
                JSONObject undo = NativeApi.data("assignee_id", prevId.isEmpty() ? JSONObject.NULL : prevId);
                String toast = choice.id().isEmpty() ? string(R.string.swipe_unassigned_toast, num)
                        : choice.id().equals(app.userId()) ? string(R.string.swipe_assigned_me_toast, num)
                        : string(R.string.swipe_assigned_to_toast, num, choice.name());
                patchTicketOptimistically(ticket, patch, undo, toast, false, choice.id(), choice.name());
            });
        }

        private void patchTicketOptimistically(JSONObject ticket, JSONObject patch, JSONObject undoPatch,
                                               String toastMessage, boolean isSolveAttempt) {
            patchTicketOptimistically(ticket, patch, undoPatch, toastMessage, isSolveAttempt, null, null);
        }

        private void patchTicketOptimistically(JSONObject ticket, JSONObject patch, JSONObject undoPatch,
                                               String toastMessage, boolean isSolveAttempt,
                                               String optimisticAssigneeId, String optimisticAssigneeName) {
            String id = value(ticket, "id");
            if (id.isEmpty() || !app.canWrite()) return;

            String requestPath = path;
            int originalIndex = indexOfTicket(loaded, id);
            JSONObject optimistic = cloneJson(ticket);
            applyPatchLocally(optimistic, patch, optimisticAssigneeId, optimisticAssigneeName);
            updateTicketRow(optimistic, originalIndex);

            String endpoint = "/v1/tickets/" + NativeApi.enc(id);
            app.load(() -> app.api.patch(endpoint, patch), serverTicket -> {
                if (requestPath.equals(path)) {
                    updateTicketRow(serverTicket, originalIndex);
                    loadSummary(generation, path);
                }
                showTicketUpdate(toastMessage, endpoint, undoPatch, requestPath, originalIndex);
            }, error -> {
                if (requestPath.equals(path)) updateTicketRow(ticket, originalIndex);
                if (isSolveAttempt && TicketActionSheets.isFieldRequiredError(error)) {
                    openRequiredFieldsSolve(ticket, error.getMessage(), patch, undoPatch, toastMessage);
                } else {
                    ShellViews.showToast(app, errorDetail(error), "error", null, null, 78);
                }
            });
        }

        private void showTicketUpdate(String message, String endpoint, JSONObject undoPatch, String requestPath, int originalIndex) {
            if (message == null || message.isEmpty()) return;
            Runnable undo = undoPatch == null ? null : () -> app.load(() -> app.api.patch(endpoint, undoPatch), reverted -> {
                if (requestPath.equals(path)) {
                    updateTicketRow(reverted, originalIndex);
                    loadSummary(generation, path);
                }
            }, error -> ShellViews.showToast(app, errorDetail(error), "error", null, null, 78));
            ShellViews.showToast(app, message, "success", undo == null ? null : string(R.string.swipe_undo), undo, 78);
        }

        private void updateTicketRow(JSONObject ticket, int originalIndex) {
            String id = value(ticket, "id");
            if (id.isEmpty()) return;
            int index = indexOfTicket(loaded, id);
            if (matchesCurrentScope(ticket)) {
                if (index >= 0) loaded.set(index, ticket);
                else if (originalIndex >= 0) loaded.add(Math.min(originalIndex, loaded.size()), ticket);
            } else if (index >= 0) {
                loaded.remove(index);
            }
            redrawRows();
            updateSubtitle();
            renderSummary();
        }

        private void openRequiredFieldsSolve(JSONObject ticket, String serverDetail,
                                             JSONObject statusPatch, JSONObject undoPatch, String toastMessage) {
            String id = value(ticket, "id");
            String endpoint = "/v1/tickets/" + NativeApi.enc(id);
            TicketActionSheets.showRequiredFieldsSheet(app, ticket, serverDetail, new TicketActionSheets.RequiredSolveHandler() {
                @Override public void onSubmit(JSONObject fieldsPatch, Runnable onSuccess, java.util.function.Consumer<String> onError) {
                    JSONObject combined = cloneJson(statusPatch);
                    try { combined.put("fields", fieldsPatch); } catch (Exception ignored) {}
                    String requestPath = path;
                    int originalIndex = indexOfTicket(loaded, id);
                    app.load(() -> app.api.patch(endpoint, combined), updated -> {
                        onSuccess.run();
                        if (requestPath.equals(path)) {
                            updateTicketRow(updated, originalIndex);
                            loadSummary(generation, path);
                        }
                        showTicketUpdate(toastMessage, endpoint, undoPatch, requestPath, originalIndex);
                    }, err -> onError.accept(errorDetail(err)));
                }

                @Override public void onOpenTicket() {
                    app.openTicket(id);
                }
            });
        }

        private void applyPatchLocally(JSONObject target, JSONObject patch, String assigneeId, String assigneeName) {
            try {
                if (patch.has("status")) target.put("status", patch.optString("status"));
                if (patch.has("priority")) target.put("priority", patch.optString("priority"));
                if (patch.has("spam")) target.put("spam", patch.optBoolean("spam"));
                if (patch.has("snoozed_until")) {
                    if (patch.isNull("snoozed_until")) {
                        target.put("snoozed_until", JSONObject.NULL);
                        if ("on_hold".equals(value(target, "status"))) target.put("status", "open");
                    } else {
                        target.put("snoozed_until", patch.optString("snoozed_until"));
                        target.put("status", "on_hold");
                    }
                }
                if (patch.has("assignee_id")) {
                    if (patch.isNull("assignee_id") || assigneeId == null || assigneeId.isEmpty()) {
                        target.put("assignee", JSONObject.NULL);
                    } else {
                        target.put("assignee", NativeApi.data("id", assigneeId,
                                "name", assigneeName == null ? "" : assigneeName));
                    }
                }
            } catch (Exception ignored) {}
        }

        private boolean matchesCurrentScope(JSONObject ticket) {
            boolean spam = ticket.optBoolean("spam", false);
            if (!searching && !isFixed()) {
                if (folder.spam != spam) return false;
            } else if ("spam".equals(fixedKey)) {
                if ("true".equals(fixedValue) != spam) return false;
            } else if (spam) {
                return false;
            }

            String effectiveStatus = "status".equals(fixedKey) ? fixedValue : statusOverride != null ? statusOverride
                    : isTeamScope() ? teamTab.status
                    : (isFixed() || searching ? "" : folder.status);
            if (!effectiveStatus.isEmpty()) {
                String st = value(ticket, "status");
                boolean matched = false;
                for (String allowed : effectiveStatus.split(",")) {
                    if (allowed.equals(st)) { matched = true; break; }
                }
                if (!matched) return false;
            }

            String effectiveAssign = "assignee".equals(fixedKey) ? fixedValue : assignmentOverride != null ? assignmentOverride
                    : isTeamScope() ? teamTab.assignee
                    : (isFixed() || searching ? "" : folder.assignee);
            if (!effectiveAssign.isEmpty()) {
                String assignedId = value(ticket.optJSONObject("assignee"), "id");
                if ("me".equals(effectiveAssign) && !app.userId().equals(assignedId)) return false;
                if ("none".equals(effectiveAssign) && !assignedId.isEmpty()) return false;
                if ("assignee".equals(fixedKey) && !"me".equals(effectiveAssign) && !"none".equals(effectiveAssign) &&
                        !effectiveAssign.equals(assignedId)) return false;
            }

            if (urgentOnly && !"urgent".equals(value(ticket, "priority"))) return false;
            return true;
        }

        private int indexOfTicket(List<JSONObject> list, String id) {
            for (int i = 0; i < list.size(); i++) {
                if (id.equals(value(list.get(i), "id"))) return i;
            }
            return -1;
        }

        private JSONObject cloneJson(JSONObject source) {
            try { return new JSONObject(source.toString()); }
            catch (Exception ignored) { return source; }
        }

        private String errorDetail(Exception error) {
            String msg = error instanceof NativeApi.Error ? error.getMessage() : null;
            return msg == null || msg.trim().isEmpty() ? string(R.string.ui_try_again_2) : msg;
        }

        private void loadSummary(int request, String requestPath) {
            if (!filterText.isEmpty()) return;
            String summaryPath = requestPath.replace("/v1/tickets?", "/v1/tickets/summary?");
            app.load(() -> app.api.get(summaryPath), data -> {
                if (!valid(request)) return;
                summary = data.optBoolean("complete") ? data : null;
                updateSubtitle();
                renderSummary();
            }, ignored -> { });
        }

        private void updateSubtitle() {
            if (subtitle == null) return;
            int total = summary == null ? loaded.size() : summary.optInt("total", loaded.size());
            String countLabel = null;
            if (total > 0) {
                String count = NumberFormat.getIntegerInstance().format(total)
                        + (summary == null && !cursor.isEmpty() ? "+" : "");
                countLabel = AndroidStrings.quantity(R.plurals.ticket_count, total, count);
            }
            String text;
            if (isTeamScope()) {
                text = countLabel == null ? string(R.string.shell_team_inbox_sub)
                        : string(R.string.shell_team_inbox_sub) + " · " + countLabel;
            } else {
                text = countLabel == null ? "" : countLabel;
            }
            subtitle.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
            subtitle.setText(text);
        }

        private void renderSummary() {
            summaryViews.removeAllViews();
            if (selecting) return;
            if (loaded.isEmpty() && !urgentOnly && !sort.equals("due")) return;
            int awaiting = 0;
            int urgent = 0;
            for (JSONObject ticket : loaded) {
                if (InboxDesign.awaiting(ticket)) awaiting++;
                if ("urgent".equals(value(ticket, "priority"))) urgent++;
            }
            if (summary != null) {
                awaiting = summary.optInt("awaiting");
                urgent = summary.optInt("urgent");
            }
            int overdue = summary == null ? 0 : summary.optInt("overdue");
            int due = summary == null ? 0 : summary.optInt("due_soon");
            boolean canSelect = app.canWrite() && !loaded.isEmpty();
            if (!canSelect && awaiting + urgent + overdue + due == 0 && !urgentOnly && !sort.equals("due")) return;

            ShellTheme t = app.theme();
            LinearLayout stripRow = ShellViews.horizontal(app);
            HorizontalScrollView strip = new HorizontalScrollView(app);
            strip.setHorizontalScrollBarEnabled(false);
            LinearLayout items = ShellViews.horizontal(app);
            items.setPaddingRelative(t.dp(10), 0, t.dp(8), 0);
            strip.addView(items, new HorizontalScrollView.LayoutParams(-2, -1));
            stripRow.addView(strip, new LinearLayout.LayoutParams(0, t.dp(40), 1f));

            design.summaryItem(items, string(R.string.ui_awaiting_reply), "blue", awaiting, false, null);
            design.summaryItem(items, string(R.string.ui_urgent), "red", urgent, urgentOnly, () -> {
                urgentOnly = !urgentOnly;
                header(false);
                renderActiveFilters();
                fetch(false);
            });
            Runnable dueAction = () -> {
                sort = sort.equals("due") ? "" : "due";
                header(false);
                renderActiveFilters();
                fetch(false);
            };
            design.summaryItem(items, string(R.string.ui_overdue), "red", overdue, sort.equals("due") && due == 0, dueAction);
            design.summaryItem(items, string(R.string.ui_due_soon), "amber", due, sort.equals("due") && due > 0, dueAction);

            if (canSelect) {
                TextView select = design.label(string(R.string.ui_select), 13, t.fg2);
                select.setTypeface(t.medium);
                select.setGravity(Gravity.CENTER);
                select.setPaddingRelative(t.dp(12), 0, t.dp(14), 0);
                ShellViews.press(select, t, () -> selectMode(true));
                stripRow.addView(select, new LinearLayout.LayoutParams(-2, t.dp(40)));
            }
            summaryViews.addView(stripRow, new LinearLayout.LayoutParams(-1, -2));
            design.rule(summaryViews, 0);
        }
    }

    private String listPath() {
        StringBuilder path = new StringBuilder("/v1/tickets?limit=30");
        if (isFixed()) addParameter(path, fixedKey, fixedValue);
        else if (!searching) addParameter(path, "mailbox_id", mailbox);
        if (!searching && !isFixed() && folder.spam) addParameter(path, "spam", "true");

        String status;
        if (statusOverride != null) status = statusOverride;
        else if (isTeamScope()) status = teamTab.status;
        else if (isFixed() || searching) status = "";
        else status = folder.status;
        if (!fixedKey.equals("status")) addParameter(path, "status", status);

        String assignment;
        if (assignmentOverride != null) assignment = assignmentOverride;
        else if (isTeamScope()) assignment = teamTab.assignee;
        else if (isFixed() || searching) assignment = "";
        else assignment = folder.assignee;

        if (!fixedKey.equals("assignee") && !assignment.equals("mine")) addParameter(path, "assignee", assignment);
        if (assignment.equals("mine") && !fixedKey.equals("team_id")) addParameter(path, "team_id", assignment);
        if (!channelFilter.isEmpty() && !fixedKey.equals("channel")) addParameter(path, "channel", channelFilter);
        if (urgentOnly) addParameter(path, "priority", "urgent");
        addParameter(path, "sort", sort);
        addParameter(path, "q", filterText);
        return path.toString();
    }

    private static void addParameter(StringBuilder path, String key, String value) {
        if (value != null && !value.isEmpty()) path.append('&').append(key).append('=').append(NativeApi.enc(value));
    }
}
