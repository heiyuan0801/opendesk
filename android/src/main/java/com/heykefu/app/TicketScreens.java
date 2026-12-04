package com.heykefu.app;

final class TicketScreens {
    private final MainActivity app;
    private final TicketInbox inbox;
    private final TicketInbox search;

    TicketScreens(MainActivity app) {
        this.app = app;
        inbox = new TicketInbox(app, this, false);
        search = new TicketInbox(app, this, true);
    }

    void inbox() {
        inbox.show();
    }

    void search() {
        search.show();
    }

    void filter(String key, String value, String title) {
        switch (key) {
            case "view_id", "team_id", "mailbox_id", "received_at", "tag", "channel", "brand_id", "widget_id",
                    "contact_id", "status", "assignee", "spam" -> new TicketInbox(app, this, key, value, title).show();
            default -> app.message(AndroidStrings.string(R.string.ui_ticket_filter_is_unavailable));
        }
    }

    void detail(String id) {
        new TicketDetail(app, id).show();
    }

    void create() {
        new TicketCreate(app).show();
    }
}
