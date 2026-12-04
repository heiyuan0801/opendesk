package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Unified Space/Workspace switcher, ScopeSheet sidebar, Spaces management, and Everywhere lists,
 * aligned with ios/Opendesk/Features/Spaces/{SpaceSwitcher,SpaceSidebar,WorkspaceSidebar,EverywhereView}.
 */
final class SpacesScreen {
    interface ScopeDelegate {
        String currentFolderId();
        String currentMailboxId();
        void onSelectFolder(String folderId);
        void onSelectMailbox(String mailboxId);
        void onRefresh();
    }

    private static final String SPACES = "/v1/me/spaces";
    private static final String[] SPACE_COLORS = {"blue", "violet", "teal", "orange", "pink", "indigo", "green", "amber"};

    private final MainActivity app;
    private final WorkspaceScreens modules;
    private final TicketScreens tickets;
    private List<JSONObject> cachedSpaces = new ArrayList<>();
    private boolean spacesLoaded;

    SpacesScreen(MainActivity app, WorkspaceScreens modules, TicketScreens tickets) {
        this.app = app;
        this.modules = modules;
        this.tickets = tickets;
    }

    String pickedSpaceId() {
        return app.shellPrefs().pickedSpace(app.userId());
    }

    void pickSpace(String id) {
        app.shellPrefs().setPickedSpace(app.userId(), id);
    }

    JSONObject pickedSpace() {
        String id = pickedSpaceId();
        if (id.isEmpty()) return null;
        for (JSONObject space : cachedSpaces) {
            if (id.equals(space.optString("id"))) return space;
        }
        return null;
    }

    /**
     * Opens the iOS ScopeSheet from the Inbox menu button:
     * SpaceSwitcherButton + Search everywhere + picked Space sidebar OR Workspace sidebar.
     */
    void openScopeSheet(ScopeDelegate delegate) {
        ShellTheme t = app.theme();
        JSONObject picked = pickedSpace();
        String sheetTitle = picked != null
                ? picked.optString("name", string(R.string.ui_space))
                : (app.ticketsEnabled() ? string(R.string.ui_inbox) : string(R.string.ui_workspace_2));

        ShellViews.showSheet(app, sheetTitle, null, null, true, (body, dialog) -> {
            LinearLayout headerHost = ShellViews.vertical(app);
            body.addView(headerHost, new LinearLayout.LayoutParams(-1, -2));

            // Search everywhere bar
            LinearLayout searchBar = ShellViews.horizontal(app);
            searchBar.setPaddingRelative(t.dp(14), 0, t.dp(14), 0);
            searchBar.setBackground(t.ripple(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
            searchBar.setOnClickListener(v -> {
                dialog.dismiss();
                app.openSearch();
            });
            ImageView lens = ShellViews.glyph(app, t, "search", t.fg3, 16);
            LinearLayout.LayoutParams lensLp = new LinearLayout.LayoutParams(t.dp(16), t.dp(16));
            lensLp.setMarginEnd(t.dp(10));
            searchBar.addView(lens, lensLp);
            searchBar.addView(ShellViews.text(app, t, string(R.string.shell_search_everywhere), 15, t.fg3, t.regular));
            LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, t.dp(44));
            searchLp.topMargin = t.dp(14);
            searchLp.bottomMargin = t.dp(18);
            body.addView(searchBar, searchLp);

            LinearLayout sidebarHost = ShellViews.vertical(app);
            body.addView(sidebarHost, new LinearLayout.LayoutParams(-1, -2));

            Runnable render = () -> {
                headerHost.removeAllViews();
                sidebarHost.removeAllViews();
                JSONObject activeSpace = pickedSpace();
                renderSpaceSwitcherButton(headerHost, activeSpace, () ->
                        openSwitcherSheet(() -> {
                            dialog.dismiss();
                            openScopeSheet(delegate);
                        }, dialog::dismiss));
                if (activeSpace != null) {
                    renderPickedSpaceSidebar(sidebarHost, activeSpace, dialog);
                } else {
                    renderWorkspaceSidebar(sidebarHost, delegate, dialog);
                }
            };
            render.run();

            if (!spacesLoaded) {
                app.load(() -> app.api.get(SPACES), result -> {
                    cacheSpaces(result);
                    if (dialog.isShowing()) render.run();
                }, ignored -> { });
            }
        });
    }

    private void renderSpaceSwitcherButton(LinearLayout parent, JSONObject picked, Runnable onTap) {
        ShellTheme t = app.theme();
        LinearLayout btn = ShellViews.horizontal(app);
        btn.setPaddingRelative(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        btn.setBackground(t.ripple(t.surface, t.line, ShellTheme.RADIUS_CARD));
        btn.setOnClickListener(v -> onTap.run());

        if (picked != null) {
            String name = picked.optString("name", string(R.string.ui_space));
            btn.addView(ShellViews.spaceMark(app, t, name, picked.optString("color", "blue"), 28));
            TextView title = ShellViews.singleLine(app, t, name, 16, t.fg, t.semibold);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
            tLp.setMarginStart(t.dp(10));
            btn.addView(title, tLp);
        } else {
            String wsName = app.workspaceName();
            btn.addView(ShellViews.workspaceAvatar(app, t, wsName, app.workspaceId(), 28));
            TextView title = ShellViews.singleLine(app, t, wsName, 16, t.fg, t.semibold);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
            tLp.setMarginStart(t.dp(10));
            btn.addView(title, tLp);
        }

        ImageView chev = ShellViews.glyph(app, t, "chevron_up_down", t.fg3, 13);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
        cLp.setMarginStart(t.dp(6));
        btn.addView(chev, cLp);

        btn.addView(new View(app), new LinearLayout.LayoutParams(0, 1, 1f));
        btn.addView(ShellViews.realtimeDot(app, t, app.realtimeStatus()));
        parent.addView(btn, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderPickedSpaceSidebar(LinearLayout host, JSONObject space, Dialog sheet) {
        ShellTheme t = app.theme();
        JSONArray sections = array(space, "sections");
        if (sections.length() == 0) {
            host.addView(ShellViews.emptyState(app, t, "space",
                    space.optString("name", string(R.string.ui_space)),
                    string(R.string.ui_this_space_has_no_content_yet),
                    string(R.string.ui_add_workspace),
                    () -> {
                        sheet.dismiss();
                        app.navigate(() -> display(space));
                    }));
        } else {
            for (int i = 0; i < sections.length(); i++) {
                JSONObject section = sections.optJSONObject(i);
                if (section == null) continue;
                JSONArray items = array(section, "items");
                if (items.length() == 0) continue;
                String title = section.optString("title", "");
                if (!title.isEmpty()) {
                    TextView label = ShellViews.sectionLabel(app, t, title);
                    LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-1, -2);
                    if (host.getChildCount() > 0) lLp.topMargin = t.dp(16);
                    lLp.bottomMargin = t.dp(8);
                    host.addView(label, lLp);
                }
                LinearLayout panel = ShellViews.panel(app, t);
                int added = 0;
                for (int j = 0; j < items.length(); j++) {
                    JSONObject item = items.optJSONObject(j);
                    if (item == null) continue;
                    Runnable route = itemRoute(item);
                    if (route == null) continue;
                    if (added > 0) ShellViews.addHairline(panel, t, 46);
                    String kind = item.optString("kind");
                    String id = item.optString("id");
                    String wsId = item.optString("workspace_id");
                    String label = item.optString("name", "").isEmpty() ? itemLabel(kind, id) : item.optString("name");
                    String wsName = workspaceNameById(wsId);
                    String sub = (!wsId.isEmpty() && !wsId.equals(app.workspaceId()) && !wsName.isEmpty()) ? wsName : "";
                    sidebarRow(panel, itemSymbol(kind, id), itemTone(kind, id), label, sub, "", false, () -> {
                        sheet.dismiss();
                        app.openInWorkspace(wsId, route);
                    });
                    added++;
                }
                if (added > 0) host.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            }
        }

        LinearLayout editRow = ShellViews.horizontal(app);
        editRow.setPaddingRelative(t.dp(6), t.dp(14), t.dp(6), t.dp(4));
        editRow.setOnClickListener(v -> {
            sheet.dismiss();
            app.navigate(() -> display(space));
        });
        ImageView editIcon = ShellViews.glyph(app, t, "sidebar", t.fg3, 15);
        LinearLayout.LayoutParams eiLp = new LinearLayout.LayoutParams(t.dp(15), t.dp(15));
        eiLp.setMarginEnd(t.dp(8));
        editRow.addView(editIcon, eiLp);
        editRow.addView(ShellViews.text(app, t, string(R.string.shell_edit_space), 14.5f, t.fg3, t.medium));
        host.addView(editRow, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderWorkspaceSidebar(LinearLayout host, ScopeDelegate delegate, Dialog sheet) {
        ShellTheme t = app.theme();
        String currentFolder = delegate == null ? "" : delegate.currentFolderId();
        String currentMailbox = delegate == null ? "" : delegate.currentMailboxId();

        // 1. Inbox / Tickets section
        LinearLayout countsSlot = null;
        if (app.ticketsEnabled()) {
            String inboxTitle = app.mailAvailable() ? string(R.string.ui_tickets) : string(R.string.ui_inbox);
            LinearLayout inboxPanel = addSidebarGroup(host, inboxTitle, 0);
            countsSlot = inboxPanel;
            renderFolderRows(inboxPanel, currentFolder, currentMailbox, null, delegate, sheet);

            // Dynamic sections: Ticket inboxes, Teams, Saved Views
            LinearLayout dynamicHost = ShellViews.vertical(app);
            host.addView(dynamicHost, new LinearLayout.LayoutParams(-1, -2));
            final LinearLayout folderPanelRef = countsSlot;

            app.load(() -> app.api.get("/v1/tickets/counts"), counts -> {
                if (!sheet.isShowing()) return;
                folderPanelRef.removeAllViews();
                renderFolderRows(folderPanelRef, currentFolder, currentMailbox, counts, delegate, sheet);
            }, ignored -> { });

            app.load(() -> {
                JSONObject bundle = new JSONObject();
                try { bundle.put("mailboxes", array(app.api.get("/v1/mailboxes?limit=100"), "data")); } catch (Exception ignored) { }
                try { bundle.put("teams", array(app.api.get("/v1/teams?limit=100"), "data")); } catch (Exception ignored) { }
                try { bundle.put("views", array(app.api.get("/v1/views?limit=100"), "data")); } catch (Exception ignored) { }
                return bundle;
            }, bundle -> {
                if (!sheet.isShowing()) return;
                dynamicHost.removeAllViews();

                JSONArray mailboxes = array(bundle, "mailboxes");
                if (mailboxes.length() > 1) {
                    LinearLayout mbPanel = addSidebarGroup(dynamicHost, string(R.string.shell_ticket_inboxes), 16);
                    for (int i = 0; i < mailboxes.length(); i++) {
                        JSONObject mb = mailboxes.optJSONObject(i);
                        if (mb == null) continue;
                        String id = mb.optString("id");
                        String name = mb.optString("name");
                        String email = mb.optString("email");
                        String label = name.isEmpty() ? email : name;
                        if (id.isEmpty() || label.isEmpty()) continue;
                        if (mbPanel.getChildCount() > 0) ShellViews.addHairline(mbPanel, t, 46);
                        boolean active = id.equals(currentMailbox);
                        sidebarRow(mbPanel, "inbox", ShellTheme.Tone.BLUE, label, name.isEmpty() ? "" : email, "", active, () -> {
                            sheet.dismiss();
                            if (delegate != null) delegate.onSelectMailbox(id);
                            else app.filterTickets("mailbox_id", id, label);
                        });
                    }
                }

                JSONArray teams = array(bundle, "teams");
                List<JSONObject> myTeams = new ArrayList<>();
                String meId = app.userId();
                for (int i = 0; i < teams.length(); i++) {
                    JSONObject team = teams.optJSONObject(i);
                    if (team == null || team.optString("id").isEmpty()) continue;
                    JSONArray memberIds = team.optJSONArray("member_ids");
                    if (memberIds == null) {
                        myTeams.add(team);
                    } else {
                        for (int m = 0; m < memberIds.length(); m++) {
                            if (meId.equals(memberIds.optString(m))) {
                                myTeams.add(team);
                                break;
                            }
                        }
                    }
                }
                if (!myTeams.isEmpty()) {
                    LinearLayout teamPanel = addSidebarGroup(dynamicHost, string(R.string.ui_teams), 16);
                    sidebarRow(teamPanel, "team", ShellTheme.Tone.INDIGO, string(R.string.ui_my_teams), "", "", false, () -> {
                        sheet.dismiss();
                        app.filterTickets("team_id", "mine", string(R.string.ui_my_teams));
                    });
                    for (JSONObject team : myTeams) {
                        String id = team.optString("id");
                        String name = team.optString("name", string(R.string.ui_teams));
                        ShellViews.addHairline(teamPanel, t, 46);
                        sidebarRow(teamPanel, "team", ShellTheme.avatarTone(id), name, "", "", false, () -> {
                            sheet.dismiss();
                            app.filterTickets("team_id", id, name);
                        });
                    }
                }

                JSONArray views = array(bundle, "views");
                if (views.length() > 0) {
                    LinearLayout viewPanel = addSidebarGroup(dynamicHost, string(R.string.ui_views), 16);
                    for (int i = 0; i < views.length(); i++) {
                        JSONObject view = views.optJSONObject(i);
                        if (view == null) continue;
                        String id = view.optString("id");
                        String name = view.optString("name");
                        if (id.isEmpty() || name.isEmpty()) continue;
                        if (viewPanel.getChildCount() > 0) ShellViews.addHairline(viewPanel, t, 46);
                        sidebarRow(viewPanel, "filter", ShellTheme.Tone.TEAL, name, "", "", false, () -> {
                            sheet.dismiss();
                            app.filterTickets("view_id", id, name);
                        });
                    }
                }
            }, ignored -> { });
        }

        // 2. Mail section
        if (app.mailAvailable()) {
            LinearLayout mailPanel = addSidebarGroup(host, string(R.string.ui_mail), host.getChildCount() == 0 ? 0 : 16);
            sidebarRow(mailPanel, "mail", ShellTheme.Tone.BLUE, string(R.string.shell_all_mail_boxes), "", "", false, () -> {
                sheet.dismiss();
                app.openMailBox("inbox", "", "");
            });
            ShellViews.addHairline(mailPanel, t, 46);
            sidebarRow(mailPanel, "team", ShellTheme.Tone.TEAL, string(R.string.shell_shared_mail), "", "", false, () -> {
                sheet.dismiss();
                app.openMailBox("shared", "", "");
            });
            ShellViews.addHairline(mailPanel, t, 46);
            sidebarRow(mailPanel, "account", ShellTheme.Tone.INDIGO, string(R.string.shell_assigned_mail), "", "", false, () -> {
                sheet.dismiss();
                app.openMailBox("assigned", "", "");
            });
        }

        // 3. Workspace section
        LinearLayout wsPanel = addSidebarGroup(host, string(R.string.ui_workspace_2), 16);
        sidebarRow(wsPanel, "contacts", ShellTheme.Tone.BLUE, string(R.string.ui_contacts), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("contacts");
        });
        ShellViews.addHairline(wsPanel, t, 46);
        sidebarRow(wsPanel, "companies", ShellTheme.Tone.INDIGO, string(R.string.ui_companies), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("companies");
        });
        ShellViews.addHairline(wsPanel, t, 46);
        sidebarRow(wsPanel, "book", ShellTheme.Tone.VIOLET, string(R.string.ui_help_center), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("help");
        });
        ShellViews.addHairline(wsPanel, t, 46);
        sidebarRow(wsPanel, "wiki", ShellTheme.Tone.TEAL, string(R.string.ui_wiki), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("wiki");
        });
        ShellViews.addHairline(wsPanel, t, 46);
        sidebarRow(wsPanel, "pages", ShellTheme.Tone.CYAN, string(R.string.ui_pages), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("pages");
        });
        if (app.ticketsEnabled()) {
            ShellViews.addHairline(wsPanel, t, 46);
            sidebarRow(wsPanel, "reports", ShellTheme.Tone.ORANGE, string(R.string.ui_reports_2), "", "", false, () -> {
                sheet.dismiss();
                app.showModule("reports");
            });
        }
        ShellViews.addHairline(wsPanel, t, 46);
        sidebarRow(wsPanel, "chat", ShellTheme.Tone.GREEN, string(R.string.ui_support_channels), "", "", false, () -> {
            sheet.dismiss();
            app.showModule("channels");
        });
        if (delegate != null) {
            ShellViews.addHairline(wsPanel, t, 46);
            sidebarRow(wsPanel, "refresh", ShellTheme.Tone.GRAY, string(R.string.ui_refresh_inbox), "", "", false, () -> {
                sheet.dismiss();
                delegate.onRefresh();
            });
        }
    }

    private void renderFolderRows(LinearLayout panel, String currentFolder, String currentMailbox,
                                  JSONObject counts, ScopeDelegate delegate, Dialog sheet) {
        ShellTheme t = app.theme();
        String[][] folders = {
            {"unassigned", string(R.string.ui_unassigned), "inbox", "orange"},
            {"mine", string(R.string.ui_my_tickets), "account", "blue"},
            {"open", string(R.string.ui_all_open), "status", "blue"},
            {"pending", string(R.string.ui_pending), "alarm", "amber"},
            {"solved", string(R.string.ui_solved), "check", "green"},
            {"spam", string(R.string.ui_spam), "alert", "gray"}
        };
        for (int i = 0; i < folders.length; i++) {
            if (i > 0) ShellViews.addHairline(panel, t, 46);
            String id = folders[i][0];
            String title = folders[i][1];
            String symbol = folders[i][2];
            ShellTheme.Tone tone = ShellTheme.Tone.fromName(folders[i][3]);
            boolean selected = currentMailbox.isEmpty() && id.equals(currentFolder);
            String countText = folderCount(counts, id);
            sidebarRow(panel, symbol, tone, title, "", countText, selected, () -> {
                sheet.dismiss();
                if (delegate != null) delegate.onSelectFolder(id);
                else ticketFolder(id, title);
            });
        }
    }

    private static String folderCount(JSONObject counts, String id) {
        if (counts == null) return "";
        int value = switch (id) {
            case "unassigned" -> counts.optInt("unassigned", 0);
            case "mine" -> counts.optInt("mine", 0);
            case "open" -> counts.optInt("open", 0);
            case "pending" -> counts.optInt("pending", 0);
            case "solved" -> counts.optInt("solved", 0);
            case "spam" -> counts.optInt("spam", 0);
            default -> 0;
        };
        return value > 0 ? Integer.toString(value) : "";
    }

    /** Space & Workspace Switcher sheet matching iOS SpaceSwitcherSheet. */
    void openSwitcherSheet(Runnable onPicked, Runnable onLeave) {
        ShellTheme t = app.theme();
        ShellViews.showSheet(app, string(R.string.shell_switch_title), null, null, true, (body, dialog) -> {
            LinearLayout contentHost = ShellViews.vertical(app);
            body.addView(contentHost, new LinearLayout.LayoutParams(-1, -2));

            Runnable render = () -> {
                contentHost.removeAllViews();
                renderSwitcherBody(contentHost, dialog, onPicked, onLeave);
            };
            render.run();

            app.load(() -> app.api.get(SPACES), result -> {
                cacheSpaces(result);
                if (dialog.isShowing()) render.run();
            }, ignored -> { });
        });
    }

    private void renderSwitcherBody(LinearLayout host, Dialog sheet, Runnable onPicked, Runnable onLeave) {
        ShellTheme t = app.theme();
        List<JSONObject> memberships = app.memberships();
        String pickedId = pickedSpaceId();

        // 1. Everywhere entries (when user belongs to > 1 workspace)
        if (memberships.size() > 1) {
            LinearLayout everywherePanel = ShellViews.panel(app, t);
            sidebarRow(everywherePanel, "inbox", ShellTheme.Tone.BLUE, string(R.string.shell_everywhere_mine), "", "", false, () -> {
                if (sheet != null) sheet.dismiss();
                if (onLeave != null) onLeave.run();
                app.navigate(() -> everywhere(false));
            });
            ShellViews.addHairline(everywherePanel, t, 46);
            sidebarRow(everywherePanel, "mail", ShellTheme.Tone.TEAL, string(R.string.shell_everywhere_mail), "", "", false, () -> {
                if (sheet != null) sheet.dismiss();
                if (onLeave != null) onLeave.run();
                app.navigate(() -> everywhere(true));
            });
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
            eLp.bottomMargin = t.dp(18);
            host.addView(everywherePanel, eLp);
        }

        // 2. Spaces header + "+ New Space" menu
        LinearLayout spacesHeader = ShellViews.horizontal(app);
        spacesHeader.setPaddingRelative(t.dp(4), 0, t.dp(4), t.dp(8));
        spacesHeader.addView(ShellViews.text(app, t, string(R.string.ui_spaces), 12.5f, t.fg3, t.medium),
                new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout newSpaceBtn = ShellViews.horizontal(app);
        newSpaceBtn.setPaddingRelative(t.dp(8), t.dp(4), t.dp(8), t.dp(4));
        newSpaceBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 8));
        ImageView plus = ShellViews.glyph(app, t, "plus", t.fg, 13);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
        pLp.setMarginEnd(t.dp(4));
        newSpaceBtn.addView(plus, pLp);
        newSpaceBtn.addView(ShellViews.text(app, t, string(R.string.ui_new_space), 13, t.fg, t.semibold));
        newSpaceBtn.setOnClickListener(anchor -> showNewSpaceMenu(anchor, () -> {
            if (sheet != null) sheet.dismiss();
            if (onPicked != null) onPicked.run();
            else show();
        }));
        spacesHeader.addView(newSpaceBtn, new LinearLayout.LayoutParams(-2, -2));
        host.addView(spacesHeader, new LinearLayout.LayoutParams(-1, -2));

        if (!spacesLoaded) {
            LinearLayout loadingPanel = ShellViews.panel(app, t);
            TextView loading = ShellViews.text(app, t, string(R.string.ui_loading), 14, t.fg3, t.regular);
            loading.setGravity(Gravity.CENTER);
            loading.setPadding(t.dp(16), t.dp(20), t.dp(16), t.dp(20));
            loadingPanel.addView(loading, new LinearLayout.LayoutParams(-1, -2));
            host.addView(loadingPanel, new LinearLayout.LayoutParams(-1, -2));
        } else if (cachedSpaces.isEmpty()) {
            LinearLayout emptyPanel = ShellViews.panel(app, t);
            emptyPanel.addView(ShellViews.emptyState(app, t, "space",
                    string(R.string.shell_make_space_title),
                    string(R.string.shell_make_space_message),
                    string(R.string.ui_new_space),
                    () -> nameDialog("", "", () -> {
                        if (sheet != null) sheet.dismiss();
                        if (onPicked != null) onPicked.run();
                        else show();
                    })));
            host.addView(emptyPanel, new LinearLayout.LayoutParams(-1, -2));
        } else {
            LinearLayout spacesPanel = ShellViews.panel(app, t);
            for (int i = 0; i < cachedSpaces.size(); i++) {
                if (i > 0) ShellViews.addHairline(spacesPanel, t, 54);
                JSONObject space = cachedSpaces.get(i);
                String id = space.optString("id");
                String name = space.optString("name", string(R.string.ui_space));
                boolean isPicked = id.equals(pickedId);
                int index = i;

                LinearLayout row = ShellViews.horizontal(app);
                row.setMinimumHeight(dp(54));

                LinearLayout main = ShellViews.horizontal(app);
                main.setPaddingRelative(t.dp(14), t.dp(10), t.dp(8), t.dp(10));
                ShellViews.press(main, t, () -> {
                    pickSpace(id);
                    if (sheet != null) sheet.dismiss();
                    if (onPicked != null) onPicked.run();
                    else app.navigate(() -> display(space));
                });
                main.addView(ShellViews.spaceMark(app, t, name, space.optString("color", "blue"), 30));

                LinearLayout copy = ShellViews.vertical(app);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
                cLp.setMarginStart(t.dp(12));
                cLp.setMarginEnd(t.dp(6));
                copy.addView(ShellViews.singleLine(app, t, name, 15.5f, t.fg, t.medium));
                TextView sub = ShellViews.singleLine(app, t, spaceSummary(space), 12.5f, t.fg3, t.regular);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
                sLp.topMargin = t.dp(2);
                copy.addView(sub, sLp);
                main.addView(copy, cLp);

                if (isPicked) {
                    main.addView(ShellViews.glyph(app, t, "check", t.fg, 16), new LinearLayout.LayoutParams(t.dp(16), t.dp(16)));
                }
                row.addView(main, new LinearLayout.LayoutParams(0, -1, 1f));

                ImageButton more = new ImageButton(app);
                more.setImageDrawable(new UiIcon("more", t.fg3, t.dp(16)));
                more.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 18));
                more.setContentDescription(name);
                more.setOnClickListener(anchor -> showSpaceRowMenu(anchor, space, index, sheet, onPicked));
                row.addView(more, new LinearLayout.LayoutParams(t.dp(44), t.dp(48)));
                spacesPanel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            host.addView(spacesPanel, new LinearLayout.LayoutParams(-1, -2));
        }

        // 3. Workspaces section
        TextView wsHeading = ShellViews.sectionLabel(app, t,
                memberships.size() == 1 ? string(R.string.ui_workspace_2) : string(R.string.ui_workspaces));
        LinearLayout.LayoutParams whLp = new LinearLayout.LayoutParams(-1, -2);
        whLp.topMargin = t.dp(18);
        whLp.bottomMargin = t.dp(8);
        host.addView(wsHeading, whLp);

        LinearLayout wsPanel = ShellViews.panel(app, t);
        for (int i = 0; i < memberships.size(); i++) {
            if (i > 0) ShellViews.addHairline(wsPanel, t, 58);
            JSONObject member = memberships.get(i);
            JSONObject ws = MainActivity.workspace(member);
            String wsId = ws.optString("id");
            String wsName = ws.optString("name", string(R.string.ui_workspace_2));
            boolean suspended = member.optBoolean("suspended");
            boolean isOpenWs = wsId.equals(app.workspaceId());
            boolean checked = pickedId.isEmpty() && isOpenWs;

            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(14), t.dp(11), t.dp(14), t.dp(11));
            row.setMinimumHeight(t.dp(56));
            if (!suspended) {
                ShellViews.press(row, t, () -> {
                    pickSpace("");
                    if (sheet != null) sheet.dismiss();
                    if (!isOpenWs) {
                        if (onLeave != null) onLeave.run();
                        app.activateWorkspace(member);
                    } else if (onPicked != null) {
                        onPicked.run();
                    }
                });
            } else {
                row.setAlpha(0.55f);
            }
            row.addView(ShellViews.workspaceAvatar(app, t, wsName, wsId, 32));

            LinearLayout copy = ShellViews.vertical(app);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, -2, 1f);
            cLp.setMarginStart(t.dp(12));
            cLp.setMarginEnd(t.dp(8));
            copy.addView(ShellViews.singleLine(app, t, wsName, 15.5f, t.fg, t.medium));
            String role = AndroidStrings.label(member.optString("role", "member"));
            String detail = suspended ? role + string(R.string.ui_suspended) : role;
            TextView sub = ShellViews.singleLine(app, t, detail, 12.5f, t.fg3, t.regular);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = t.dp(2);
            copy.addView(sub, sLp);
            row.addView(copy, cLp);

            if (checked) {
                row.addView(ShellViews.glyph(app, t, "check", t.fg, 16), new LinearLayout.LayoutParams(t.dp(16), t.dp(16)));
            } else if (isOpenWs) {
                row.addView(ShellViews.text(app, t, string(R.string.shell_open_badge), 12, t.fg3, t.medium));
            }
            wsPanel.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        host.addView(wsPanel, new LinearLayout.LayoutParams(-1, -2));

        TextView note = ShellViews.text(app, t, string(R.string.shell_spaces_footnote), 12.5f, t.fg3, t.regular);
        note.setLineSpacing(t.dp(2), 1f);
        note.setPaddingRelative(t.dp(4), t.dp(14), t.dp(4), 0);
        host.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showNewSpaceMenu(View anchor, Runnable afterCreate) {
        PopupMenu menu = new PopupMenu(app, anchor);
        menu.getMenu().add(0, 1, 0, string(R.string.shell_blank_space));
        List<JSONObject> memberships = app.memberships();
        for (int i = 0; i < memberships.size(); i++) {
            JSONObject ws = MainActivity.workspace(memberships.get(i));
            String wsName = ws.optString("name", string(R.string.ui_workspace_2));
            menu.getMenu().add(1, 100 + i, i + 1, string(R.string.shell_copy_workspace_sidebar, wsName));
        }
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                nameDialog("", "", afterCreate);
            } else {
                int idx = item.getItemId() - 100;
                if (idx >= 0 && idx < memberships.size()) {
                    JSONObject ws = MainActivity.workspace(memberships.get(idx));
                    createCopySpace(ws, afterCreate);
                }
            }
            return true;
        });
        menu.show();
    }

    private void showSpaceRowMenu(View anchor, JSONObject space, int index, Dialog sheet, Runnable onChanged) {
        String id = space.optString("id");
        String title = space.optString("name", string(R.string.ui_space));
        PopupMenu menu = new PopupMenu(app, anchor);
        menu.getMenu().add(0, 1, 0, string(R.string.shell_edit_space));
        menu.getMenu().add(0, 2, 1, string(R.string.ui_rename));
        menu.getMenu().add(0, 3, 2, string(R.string.shell_duplicate));
        if (index > 0) menu.getMenu().add(0, 4, 3, string(R.string.shell_move_up));
        if (index < cachedSpaces.size() - 1) menu.getMenu().add(0, 5, 4, string(R.string.shell_move_down));
        menu.getMenu().add(1, 6, 5, string(R.string.ui_delete_space));
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1 -> {
                    if (sheet != null) sheet.dismiss();
                    app.navigate(() -> display(space));
                }
                case 2 -> nameDialog(id, title, () -> {
                    if (sheet != null) sheet.dismiss();
                    if (onChanged != null) onChanged.run();
                });
                case 3 -> duplicateSpace(id, () -> {
                    if (sheet != null) sheet.dismiss();
                    if (onChanged != null) onChanged.run();
                });
                case 4 -> moveSpace(id, -1, () -> {
                    if (sheet != null) sheet.dismiss();
                    if (onChanged != null) onChanged.run();
                });
                case 5 -> moveSpace(id, 1, () -> {
                    if (sheet != null) sheet.dismiss();
                    if (onChanged != null) onChanged.run();
                });
                case 6 -> confirmDeleteSpace(id, () -> {
                    if (sheet != null) sheet.dismiss();
                    if (onChanged != null) onChanged.run();
                });
            }
            return true;
        });
        menu.show();
    }

    /** Dedicated Spaces screen (entered from Account -> Sidebar / Spaces or Workspace directory). */
    void show() {
        LinearLayout page = app.page(string(R.string.ui_spaces), true, this::show);
        renderSwitcherBody(page, null, null, null);
        app.load(() -> app.api.get(SPACES), result -> {
            cacheSpaces(result);
            page.removeAllViews();
            renderSwitcherBody(page, null, null, null);
        }, ignored -> { });
    }

    private void display(JSONObject space) {
        String id = space.optString("id");
        String title = space.optString("name", string(R.string.ui_space));
        ShellTheme t = app.theme();
        LinearLayout page = app.page(title, true, () -> loadSpace(id));

        // Action row panel
        LinearLayout actions = ShellViews.panel(app, t);
        sidebarRow(actions, "sidebar", ShellTheme.Tone.BLUE, string(R.string.ui_rename), "", "", false,
                () -> nameDialog(id, title, () -> loadSpace(id)));
        ShellViews.addHairline(actions, t, 46);
        sidebarRow(actions, "plus", ShellTheme.Tone.TEAL, string(R.string.ui_add_workspace), "", "", false,
                () -> addWorkspace(id));
        ShellViews.addHairline(actions, t, 46);
        sidebarRow(actions, "trash", ShellTheme.Tone.RED, string(R.string.ui_delete_space), "", "", false,
                () -> confirmDeleteSpace(id, this::show));
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.bottomMargin = t.dp(20);
        page.addView(actions, actLp);

        JSONArray sections = array(space, "sections");
        if (sections.length() == 0) {
            page.addView(ShellViews.emptyState(app, t, "space",
                    title,
                    string(R.string.ui_this_space_has_no_content_yet),
                    string(R.string.ui_add_workspace),
                    () -> addWorkspace(id)));
            return;
        }
        for (int i = 0; i < sections.length(); i++) {
            JSONObject section = sections.optJSONObject(i);
            if (section == null) continue;
            JSONArray items = array(section, "items");
            if (items.length() == 0) continue;
            String sectionTitle = section.optString("title", "");
            LinearLayout group = addSidebarGroup(page, sectionTitle.isEmpty() ? string(R.string.ui_workspace_2) : sectionTitle, i == 0 ? 0 : 18);
            for (int j = 0; j < items.length(); j++) {
                JSONObject item = items.optJSONObject(j);
                if (item == null) continue;
                Runnable route = itemRoute(item);
                if (route == null) continue;
                if (group.getChildCount() > 0) ShellViews.addHairline(group, t, 46);
                String kind = item.optString("kind");
                String itemId = item.optString("id");
                String wsId = item.optString("workspace_id");
                String label = item.optString("name", "").isEmpty() ? itemLabel(kind, itemId) : item.optString("name");
                sidebarRow(group, itemSymbol(kind, itemId), itemTone(kind, itemId), label, workspaceNameById(wsId), "", false,
                        () -> app.openInWorkspace(wsId, route));
            }
        }
    }

    private void loadSpace(String id) {
        app.load(() -> app.api.get(SPACES), result -> {
            cacheSpaces(result);
            for (JSONObject candidate : cachedSpaces) {
                if (candidate.optString("id").equals(id)) {
                    display(candidate);
                    return;
                }
            }
            show();
        });
    }

    private Runnable itemRoute(JSONObject item) {
        String kind = item.optString("kind");
        String id = item.optString("id");
        String name = item.optString("name", "");
        String label = name.isEmpty() ? itemLabel(kind, id) : name;
        return switch (kind) {
            case "everywhere" -> () -> everywhere("mail".equals(id));
            case "team" -> () -> tickets.filter("team_id", id, label);
            case "view" -> () -> tickets.filter("view_id", id, label);
            case "mailbox" -> () -> tickets.filter("mailbox_id", id, label);
            case "ticket_folder" -> () -> ticketFolder(id, label);
            case "box" -> () -> modules.openMailBox(id, "", "");
            case "account" -> () -> modules.openMailBox("inbox", "", id);
            case "folder" -> () -> modules.openMailBox("", id, "");
            case "wiki_page" -> () -> modules.openWikiPage(id);
            case "wiki_space" -> () -> modules.show("wiki");
            case "page", "section" -> moduleRoute(id);
            default -> null;
        };
    }

    private Runnable moduleRoute(String id) {
        return switch (id) {
            case "mail", "favorites" -> () -> modules.show("mail");
            case "kb", "knowledge", "help" -> () -> modules.show("help");
            case "contacts", "companies", "changelog", "wiki", "pages", "reports", "notifications", "settings" ->
                    () -> modules.show(id);
            case "inbox", "tickets", "teams", "views" -> tickets::inbox;
            default -> null;
        };
    }

    private void ticketFolder(String id, String title) {
        switch (id) {
            case "mine", "assigned" -> tickets.filter("assignee", "me", title);
            case "unassigned" -> tickets.filter("assignee", "none", title);
            case "spam" -> tickets.filter("spam", "true", title);
            case "solved", "pending", "on_hold", "open", "closed" -> tickets.filter("status", id, title);
            default -> tickets.inbox();
        }
    }

    private static String itemLabel(String kind, String id) {
        return switch (id) {
            case "inbox" -> string(R.string.ui_inbox);
            case "mine", "assigned" -> string(R.string.ui_assigned_to_me);
            case "unassigned" -> string(R.string.ui_unassigned);
            case "open", "pending", "on_hold", "solved", "closed" -> TicketUi.status(id);
            case "spam" -> string(R.string.ui_spam);
            case "mail" -> kind.equals("everywhere") ? string(R.string.ui_mail_across_workspaces) : string(R.string.ui_mail);
            case "favorites" -> string(R.string.ui_favorites);
            case "kb", "knowledge", "help" -> string(R.string.ui_help_center);
            case "wiki" -> "Wiki";
            case "pages" -> string(R.string.ui_pages);
            case "reports" -> string(R.string.ui_reports);
            case "contacts" -> string(R.string.ui_contacts);
            case "companies" -> string(R.string.ui_companies);
            case "changelog" -> string(R.string.ui_changelog);
            case "tickets" -> string(R.string.ui_tickets);
            case "teams" -> string(R.string.ui_teams);
            case "views" -> string(R.string.ui_views);
            case "notifications" -> string(R.string.ui_notifications);
            case "settings" -> string(R.string.ui_settings);
            default -> id;
        };
    }

    private static String itemSymbol(String kind, String id) {
        return switch (id) {
            case "mail", "box", "account" -> "mail";
            case "teams", "team", "contacts" -> "team";
            case "companies" -> "companies";
            case "kb", "knowledge", "help" -> "book";
            case "wiki", "pages" -> "wiki";
            case "reports" -> "reports";
            case "views", "view" -> "filter";
            case "notifications" -> "bell";
            default -> "mail".equals(kind) || "box".equals(kind) ? "mail" : "inbox";
        };
    }

    private static ShellTheme.Tone itemTone(String kind, String id) {
        return switch (id) {
            case "mail", "kb", "help", "wiki" -> ShellTheme.Tone.TEAL;
            case "reports" -> ShellTheme.Tone.ORANGE;
            case "teams", "team", "companies" -> ShellTheme.Tone.INDIGO;
            case "views", "view" -> ShellTheme.Tone.VIOLET;
            default -> ShellTheme.Tone.BLUE;
        };
    }

    private void nameDialog(String id, String existing, Runnable onDone) {
        LinearLayout wrap = new LinearLayout(app);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(app.dp(20), app.dp(8), app.dp(20), 0);
        EditText input = app.input(wrap, string(R.string.ui_space_name));
        input.setSingleLine(true);
        input.setText(existing);
        AlertDialog prompt = new AlertDialog.Builder(app)
                .setTitle(id.isEmpty() ? string(R.string.ui_new_space) : string(R.string.ui_rename_space))
                .setView(wrap)
                .setNegativeButton(string(R.string.ui_cancel), null)
                .setPositiveButton(string(R.string.ui_save), null)
                .create();
        prompt.setOnShowListener(ignored -> prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) { input.setError(string(R.string.ui_enter_a_name)); return; }
            prompt.dismiss();
            update(id, name, null, false, onDone);
        }));
        prompt.show();
    }

    private void confirmDeleteSpace(String id, Runnable onDone) {
        new AlertDialog.Builder(app)
                .setMessage(string(R.string.ui_delete_this_space_its_tickets_and_mail_will))
                .setNegativeButton(string(R.string.ui_cancel), null)
                .setPositiveButton(string(R.string.ui_delete), (dialog, which) -> {
                    if (id.equals(pickedSpaceId())) pickSpace("");
                    update(id, "", null, true, onDone);
                }).show();
    }

    private void addWorkspace(String id) {
        List<JSONObject> memberships = app.memberships();
        List<JSONObject> workspaces = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (JSONObject member : memberships) {
            if (!member.optBoolean("suspended")) {
                JSONObject workspace = MainActivity.workspace(member);
                workspaces.add(workspace);
                names.add(workspace.optString("name", string(R.string.ui_workspace_2)));
            }
        }
        new AlertDialog.Builder(app).setTitle(string(R.string.ui_add_workspace))
                .setItems(names.toArray(new String[0]),
                        (dialog, which) -> update(id, "", workspaces.get(which), false, () -> loadSpace(id)))
                .setNegativeButton(string(R.string.ui_cancel), null).show();
    }

    private void createCopySpace(JSONObject workspace, Runnable onDone) {
        String name = workspace.optString("name", string(R.string.ui_workspace_2));
        app.load(() -> {
            JSONArray before = array(app.api.get(SPACES), "spaces");
            JSONArray sections = new JSONArray();
            sections.put(starterSection(workspace));
            String color = SPACE_COLORS[before.length() % SPACE_COLORS.length];
            String newId = UUID.randomUUID().toString();
            before.put(NativeApi.data("id", newId, "name", name, "marks", true, "color", color, "sections", sections));
            JSONObject saved = app.api.put(SPACES, NativeApi.data("spaces", before));
            pickSpace(newId);
            return saved;
        }, saved -> {
            cacheSpaces(saved);
            if (onDone != null) onDone.run();
            else show();
        });
    }

    private void duplicateSpace(String id, Runnable onDone) {
        app.load(() -> {
            JSONArray before = array(app.api.get(SPACES), "spaces");
            for (int i = 0; i < before.length(); i++) {
                JSONObject candidate = before.optJSONObject(i);
                if (candidate != null && id.equals(candidate.optString("id"))) {
                    JSONObject copy = new JSONObject(candidate.toString());
                    copy.put("id", UUID.randomUUID().toString());
                    copy.put("name", candidate.optString("name", string(R.string.ui_space)) + " 2");
                    before.put(copy);
                    break;
                }
            }
            return app.api.put(SPACES, NativeApi.data("spaces", before));
        }, saved -> {
            cacheSpaces(saved);
            if (onDone != null) onDone.run();
        });
    }

    private void moveSpace(String id, int delta, Runnable onDone) {
        app.load(() -> {
            JSONArray before = array(app.api.get(SPACES), "spaces");
            List<JSONObject> list = new ArrayList<>();
            int idx = -1;
            for (int i = 0; i < before.length(); i++) {
                JSONObject s = before.optJSONObject(i);
                if (s != null) {
                    if (id.equals(s.optString("id"))) idx = list.size();
                    list.add(s);
                }
            }
            int target = idx + delta;
            if (idx >= 0 && target >= 0 && target < list.size()) {
                JSONObject moved = list.remove(idx);
                list.add(target, moved);
            }
            JSONArray next = new JSONArray();
            for (JSONObject s : list) next.put(s);
            return app.api.put(SPACES, NativeApi.data("spaces", next));
        }, saved -> {
            cacheSpaces(saved);
            if (onDone != null) onDone.run();
        });
    }

    private void update(String id, String name, JSONObject workspace, boolean remove, Runnable onDone) {
        app.load(() -> {
            JSONArray before = array(app.api.get(SPACES), "spaces");
            JSONArray next = new JSONArray();
            boolean found = false;
            for (int i = 0; i < before.length(); i++) {
                JSONObject space = before.getJSONObject(i);
                if (!space.optString("id").equals(id)) {
                    next.put(space);
                    continue;
                }
                found = true;
                if (remove) continue;
                if (!name.isEmpty()) space.put("name", name);
                if (workspace != null) {
                    JSONArray sections = array(space, "sections");
                    sections.put(starterSection(workspace));
                    space.put("sections", sections);
                }
                next.put(space);
            }
            if (id.isEmpty()) {
                String color = SPACE_COLORS[next.length() % SPACE_COLORS.length];
                next.put(NativeApi.data("id", UUID.randomUUID().toString(), "name", name, "marks", true,
                        "color", color, "sections", new JSONArray()));
            } else if (!found) {
                throw new IOException(string(R.string.ui_this_space_was_deleted_on_another_device));
            }
            return app.api.put(SPACES, NativeApi.data("spaces", next));
        }, saved -> {
            cacheSpaces(saved);
            if (onDone != null) onDone.run();
            else if (id.isEmpty() || remove) show();
            else loadSpace(id);
        });
    }

    private static JSONObject starterSection(JSONObject workspace) {
        String id = workspace.optString("id");
        JSONArray items = new JSONArray();
        items.put(NativeApi.data("workspace_id", id, "kind", "section", "id", "inbox"));
        items.put(NativeApi.data("workspace_id", id, "kind", "section", "id", "mail"));
        items.put(NativeApi.data("workspace_id", id, "kind", "page", "id", "wiki"));
        items.put(NativeApi.data("workspace_id", id, "kind", "page", "id", "reports"));
        return NativeApi.data("id", UUID.randomUUID().toString(), "title", workspace.optString("name"), "items", items);
    }

    /** Cross-workspace Everywhere list matching iOS EverywhereListView. */
    void everywhere(boolean mail) {
        ShellTheme t = app.theme();
        String title = mail ? string(R.string.shell_everywhere_mail) : string(R.string.shell_everywhere_mine);
        LinearLayout page = app.page("", true, () -> everywhere(mail));
        LinearLayout bar = app.pageHeader();
        bar.setPaddingRelative(t.dp(16), t.dp(6), t.dp(16), t.dp(8));
        bar.setMinimumHeight(t.dp(58));
        ImageButton back = app.iconButton(bar, "back", string(R.string.ui_back), app::goBack);
        if (back.getLayoutParams() instanceof LinearLayout.LayoutParams lp) {
            lp.setMarginEnd(t.dp(10));
            back.setLayoutParams(lp);
        }
        LinearLayout titles = ShellViews.vertical(app);
        TextView heading = ShellViews.singleLine(app, t, title, 19, t.fg, t.semibold);
        heading.setLetterSpacing(-0.02f);
        titles.addView(heading);
        List<JSONObject> memberships = app.memberships();
        String subText = workspaceNamesSummary(memberships);
        if (!subText.isEmpty()) {
            titles.addView(ShellViews.singleLine(app, t, subText, 13, t.fg3, t.regular));
        }
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        app.iconButton(bar, mail ? "inbox" : "mail",
                mail ? string(R.string.shell_everywhere_mine) : string(R.string.shell_everywhere_mail),
                () -> everywhere(!mail));

        LinearLayout panel = ShellViews.vertical(app);
        panel.setBackground(t.topRounded(t.surface, Color.TRANSPARENT, ShellTheme.RADIUS_CARD));
        panel.setClipToOutline(true);
        page.addView(panel, new LinearLayout.LayoutParams(-1, -2, 1f));
        panel.addView(ShellViews.skeletonRows(app, t, 6));

        app.load(() -> overview(memberships, mail), rows -> {
            panel.removeAllViews();
            if (rows.isEmpty()) {
                panel.addView(ShellViews.emptyState(app, t, mail ? "mail" : "check",
                        mail ? string(R.string.shell_everywhere_mail_empty_title) : string(R.string.shell_everywhere_mine_empty_title),
                        mail ? string(R.string.shell_everywhere_mail_empty_msg) : string(R.string.shell_everywhere_mine_empty_msg),
                        null, null));
                return;
            }
            for (int i = 0; i < rows.size(); i++) {
                if (i > 0) ShellViews.addHairline(panel, t, 54);
                EverywhereRow row = rows.get(i);
                if (row.error) {
                    LinearLayout fail = ShellViews.horizontal(app);
                    fail.setPaddingRelative(t.dp(16), t.dp(10), t.dp(16), t.dp(10));
                    fail.setBackgroundColor(t.soft(ShellTheme.Tone.AMBER));
                    fail.addView(ShellViews.text(app, t, row.subject, 13, t.toneText(ShellTheme.Tone.AMBER), t.medium));
                    panel.addView(fail, new LinearLayout.LayoutParams(-1, -2));
                    continue;
                }
                LinearLayout itemRow = ShellViews.horizontal(app);
                itemRow.setGravity(Gravity.TOP);
                itemRow.setPaddingRelative(t.dp(16), t.dp(12), t.dp(16), t.dp(12));
                ShellViews.press(itemRow, t, () -> app.openInWorkspace(row.workspaceId,
                        mail ? () -> modules.openMailThread(row.id) : () -> tickets.detail(row.id)));

                TextView wsBadge = ShellViews.workspaceAvatar(app, t, row.workspaceName, row.workspaceId, 26);
                LinearLayout.LayoutParams wbLp = new LinearLayout.LayoutParams(t.dp(26), t.dp(26));
                wbLp.topMargin = t.dp(2);
                wbLp.setMarginEnd(t.dp(12));
                itemRow.addView(wsBadge, wbLp);

                LinearLayout info = ShellViews.vertical(app);
                info.addView(ShellViews.singleLine(app, t, row.subject, 15, t.fg, t.medium));
                TextView meta = ShellViews.singleLine(app, t, row.meta, 12.5f, t.fg3, t.regular);
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
                mLp.topMargin = t.dp(3);
                info.addView(meta, mLp);
                itemRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

                LinearLayout trailing = ShellViews.vertical(app);
                trailing.setGravity(Gravity.END);
                if (!row.age.isEmpty()) {
                    trailing.addView(ShellViews.text(app, t, row.age, 11, t.fg4, t.mono));
                }
                if (!row.status.isEmpty()) {
                    TextView pill = ShellViews.tonePill(app, t, TicketUi.status(row.status), ShellTheme.statusTone(row.status));
                    LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(-2, -2);
                    spLp.topMargin = t.dp(5);
                    trailing.addView(pill, spLp);
                }
                LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-2, -2);
                trLp.setMarginStart(t.dp(8));
                itemRow.addView(trailing, trLp);
                panel.addView(itemRow, new LinearLayout.LayoutParams(-1, -2));
            }
        });
    }

    private List<EverywhereRow> overview(List<JSONObject> memberships, boolean mail) throws IOException {
        Set<String> hidden = new HashSet<>();
        try {
            JSONArray hiddenIds = array(app.api.get("/v1/me/workspace-prefs"), "hidden");
            for (int i = 0; i < hiddenIds.length(); i++) hidden.add(hiddenIds.optString(i));
        } catch (IOException ignored) { }

        List<EverywhereRow> rows = new ArrayList<>();
        for (JSONObject member : memberships) {
            JSONObject ws = MainActivity.workspace(member);
            JSONObject config = ws.optJSONObject("settings");
            String id = ws.optString("id");
            String name = ws.optString("name", string(R.string.ui_workspace_2));
            if (hidden.contains(id) || member.optBoolean("suspended")) continue;
            if (mail && !ws.optBoolean("mail_available", true)) continue;
            if (!mail && config != null && !config.optBoolean("tickets_enabled", true)) continue;
            String path = mail
                    ? "/v1/collab/threads?box=inbox&limit=25"
                    : "/v1/tickets?status=open,pending,on_hold&assignee=me&sort=last_message_at&order=desc&limit=25";
            try {
                JSONArray records = array(app.api.getInWorkspace(path, id), "data");
                for (int i = 0; i < records.length(); i++) {
                    JSONObject record = records.optJSONObject(i);
                    if (record == null || record.optString("id").isEmpty()) continue;
                    String subject = record.optString("subject", "").trim();
                    if (subject.isEmpty()) subject = string(R.string.ui_no_subject_2);
                    String number = record.optString("number", "");
                    String contact = TicketUi.name(record.optJSONObject("contact"));
                    StringBuilder meta = new StringBuilder();
                    if (!number.isEmpty()) meta.append('#').append(number).append(" · ");
                    meta.append(name);
                    if (!contact.isEmpty()) meta.append(" · ").append(contact);
                    String status = mail ? "" : record.optString("status", "");
                    String age = InboxDesign.formatAge(record.optString("last_message_at", ""));
                    rows.add(new EverywhereRow(id, name, record.optString("id"), subject, meta.toString(), status, age, false));
                }
            } catch (IOException error) {
                rows.add(new EverywhereRow(id, name, "", name + string(R.string.ui_unable_to_load), "", "", "", true));
            }
        }
        return rows;
    }

    // --- Helpers ---

    private LinearLayout addSidebarGroup(LinearLayout parent, String title, int topMarginDp) {
        ShellTheme t = app.theme();
        TextView heading = ShellViews.sectionLabel(app, t, title);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-1, -2);
        hLp.topMargin = t.dp(topMarginDp);
        hLp.bottomMargin = t.dp(8);
        parent.addView(heading, hLp);
        LinearLayout panel = ShellViews.panel(app, t);
        parent.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        return panel;
    }

    private void sidebarRow(LinearLayout panel, String symbol, ShellTheme.Tone tone,
                            String title, String subtitle, String count, boolean selected, Runnable action) {
        ShellTheme t = app.theme();
        LinearLayout row = ShellViews.horizontal(app);
        row.setPaddingRelative(t.dp(14), t.dp(10), t.dp(14), t.dp(10));
        row.setMinimumHeight(t.dp(46));
        if (selected) row.setBackgroundColor(t.hover);
        ShellViews.press(row, t, action);

        ImageView icon = ShellViews.glyph(app, t, symbol,
                tone == ShellTheme.Tone.GRAY ? t.fg3 : t.toneText(tone), 17);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(20), t.dp(20));
        iLp.setMarginEnd(t.dp(12));
        row.addView(icon, iLp);

        LinearLayout copy = ShellViews.vertical(app);
        copy.addView(ShellViews.singleLine(app, t, title, 15, t.fg, selected ? t.semibold : t.regular));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = ShellViews.singleLine(app, t, subtitle, 12, t.fg3, t.regular);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = t.dp(2);
            copy.addView(sub, sLp);
        }
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        if (count != null && !count.isEmpty()) {
            TextView badge = ShellViews.text(app, t, count, 12.5f, t.fg3, t.mono);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.setMarginStart(t.dp(8));
            row.addView(badge, bLp);
        }
        if (selected) {
            ImageView check = ShellViews.glyph(app, t, "check", t.fg, 15);
            LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(t.dp(15), t.dp(15));
            ckLp.setMarginStart(t.dp(8));
            row.addView(check, ckLp);
        }
        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void cacheSpaces(JSONObject response) {
        JSONArray arr = array(response, "spaces");
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject s = arr.optJSONObject(i);
            if (s != null && !s.optString("id").isEmpty()) list.add(s);
        }
        cachedSpaces = list;
        spacesLoaded = true;
    }

    private String spaceSummary(JSONObject space) {
        int rows = 0;
        Set<String> wsNames = new HashSet<>();
        JSONArray sections = array(space, "sections");
        for (int i = 0; i < sections.length(); i++) {
            JSONObject sec = sections.optJSONObject(i);
            JSONArray items = array(sec, "items");
            rows += items.length();
            for (int j = 0; j < items.length(); j++) {
                JSONObject it = items.optJSONObject(j);
                if (it != null) {
                    String name = workspaceNameById(it.optString("workspace_id"));
                    if (!name.isEmpty()) wsNames.add(name);
                }
            }
        }
        String countLabel = rows == 1 ? string(R.string.shell_row_count_one) : string(R.string.shell_rows_count, rows);
        if (wsNames.isEmpty()) return countLabel;
        return countLabel + " · " + String.join(" · ", wsNames);
    }

    private String workspaceNameById(String wsId) {
        if (wsId == null || wsId.isEmpty()) return "";
        for (JSONObject m : app.memberships()) {
            JSONObject ws = MainActivity.workspace(m);
            if (wsId.equals(ws.optString("id"))) return ws.optString("name", "");
        }
        return "";
    }

    private String workspaceNamesSummary(List<JSONObject> memberships) {
        List<String> names = new ArrayList<>();
        for (JSONObject m : memberships) {
            if (!m.optBoolean("suspended")) {
                String n = MainActivity.workspace(m).optString("name", "");
                if (!n.isEmpty()) names.add(n);
            }
        }
        if (names.isEmpty()) return "";
        return names.size() <= 3 ? String.join(", ", names) : names.size() + " " + string(R.string.ui_workspaces);
    }

    private int dp(int v) { return app.dp(v); }

    private static JSONArray array(JSONObject object, String key) {
        JSONArray value = object == null ? null : object.optJSONArray(key);
        return value == null ? new JSONArray() : value;
    }

    private record EverywhereRow(String workspaceId, String workspaceName, String id,
                                 String subject, String meta, String status, String age, boolean error) {}
}
