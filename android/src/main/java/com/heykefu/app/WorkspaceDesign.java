package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class WorkspaceDesign {
    private final MainActivity app;

    WorkspaceDesign(MainActivity app) { this.app = app; }

    LinearLayout group(LinearLayout parent, String title) {
        if (!title.isEmpty()) heading(parent, title);
        LinearLayout panel = ShellViews.panel(app, app.theme());
        addBlock(parent, panel, 14);
        return panel;
    }

    void heading(LinearLayout parent, String title) {
        TextView heading = ShellViews.sectionLabel(app, app.theme(), title);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        addBlock(parent, heading, 7);
    }

    LinearLayout form(LinearLayout parent) {
        LinearLayout panel = group(parent, "");
        int padding = app.dp(14);
        panel.setPaddingRelative(padding, padding, padding, padding);
        return panel;
    }

    EditText field(LinearLayout parent, String label, String initial) {
        ShellTheme t = app.theme();
        TextView caption = ShellViews.text(app, t, label, 13, t.fg2, t.semibold);
        addBlock(parent, caption, 6);
        EditText input = app.input(parent, "");
        input.setId(View.generateViewId());
        caption.setLabelFor(input.getId());
        input.setText(initial);
        return input;
    }

    void search(LinearLayout parent, String hint, String value, Consumer<String> submit) {
        ShellTheme t = app.theme();
        LinearLayout bar = ShellViews.horizontal(app);
        bar.setPaddingRelative(t.dp(12), 0, t.dp(4), 0);
        bar.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
        addBlock(parent, bar, 12);
        bar.addView(ShellViews.glyph(app, t, "search", t.fg3, 18), new LinearLayout.LayoutParams(t.dp(20), t.dp(20)));
        EditText input = new EditText(app);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setText(value);
        input.setHint(hint);
        input.setTextColor(t.fg);
        input.setHintTextColor(t.fg3);
        input.setTypeface(t.regular);
        input.setTextSize(15);
        input.setBackground(null);
        input.setMinHeight(t.dp(46));
        input.setPaddingRelative(t.dp(8), t.dp(7), t.dp(5), t.dp(7));
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Runnable search = () -> {
            InputMethodManager ime = (InputMethodManager) app.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (ime != null) ime.hideSoftInputFromWindow(input.getWindowToken(), 0);
            submit.accept(WorkspaceScreens.text(input));
        };
        TextView button = ShellViews.text(app, t, string(R.string.ui_search), 13, t.fg, t.semibold);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(t.dp(44));
        button.setMinimumWidth(t.dp(48));
        button.setPaddingRelative(t.dp(8), 0, t.dp(8), 0);
        ShellViews.press(button, t, search);
        bar.addView(button, new LinearLayout.LayoutParams(-2, -2));
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            search.run();
            return true;
        });
    }

    void headerAction(String icon, String label, boolean primary, Runnable action) {
        ShellTheme t = app.theme();
        ImageButton button = app.iconButton(app.pageHeader(), icon, label, action);
        LinearLayout.LayoutParams layout = (LinearLayout.LayoutParams) button.getLayoutParams();
        layout.setMarginStart(t.dp(7));
        button.setLayoutParams(layout);
        if (primary) {
            button.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, 22));
            button.setImageDrawable(new UiIcon(icon, t.inverseFg, t.dp(19)));
        }
    }

    LinearLayout action(LinearLayout parent, String label, String icon, boolean primary, Runnable action) {
        ShellTheme t = app.theme();
        LinearLayout button = primary ? ShellViews.inkButton(app, t, label, icon, action)
                : ShellViews.outlineButton(app, t, label, icon, t.fg, action);
        addBlock(parent, button, 10);
        return button;
    }

    void footer(String label, String icon, Runnable action) {
        LinearLayout footer = app.pageFooter();
        footer.setPaddingRelative(app.dp(16), app.dp(8), app.dp(16), app.dp(2));
        action(footer, label, icon, true, action);
    }

    Button footerButton(String label, Runnable action) {
        ShellTheme t = app.theme();
        LinearLayout footer = app.pageFooter();
        footer.setPaddingRelative(t.dp(16), t.dp(8), t.dp(16), t.dp(6));
        Button button = app.button(footer, label, action);
        button.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        button.setMinHeight(t.dp(48));
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{t.fg3, t.inverseFg}));
        android.graphics.drawable.StateListDrawable background = new android.graphics.drawable.StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled}, t.rounded(t.active, t.line, ShellTheme.RADIUS_CONTROL));
        background.addState(new int[0], t.ripple(t.inverse, Color.TRANSPARENT, ShellTheme.RADIUS_CONTROL));
        button.setBackground(background);
        return button;
    }

    record Selection(View control, TextView value) {}

    Selection selection(LinearLayout parent, String title, String current, Runnable open) {
        ShellTheme t = app.theme();
        LinearLayout control = ShellViews.horizontal(app);
        control.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
        control.setClipToOutline(true);
        control.setMinimumHeight(t.dp(50));
        control.setPaddingRelative(t.dp(12), t.dp(7), t.dp(12), t.dp(7));
        LinearLayout description = ShellViews.vertical(app);
        description.addView(ShellViews.text(app, t, title, 12, t.fg3, t.medium));
        TextView value = ShellViews.text(app, t, current, 15, t.fg, t.medium);
        value.setPaddingRelative(0, t.dp(3), 0, 0);
        description.addView(value);
        control.addView(description, new LinearLayout.LayoutParams(0, -2, 1));
        control.addView(ShellViews.glyph(app, t, "down", t.fg3, 16), new LinearLayout.LayoutParams(t.dp(20), t.dp(20)));
        ShellViews.press(control, t, open);
        if (Build.VERSION.SDK_INT >= 28) control.setScreenReaderFocusable(true);
        addBlock(parent, control, 9);
        return new Selection(control, value);
    }

    void pick(String title, List<String> options, int selected, IntConsumer onPick) {
        ShellViews.showSheet(app, title, null, null, true, (sheet, dialog) -> {
            LinearLayout list = group(sheet, "");
            ShellTheme t = app.theme();
            for (int i = 0; i < options.size(); i++) {
                int index = i;
                boolean current = i == selected;
                LinearLayout option = row(list, null, options.get(i), "", "", ShellTheme.Tone.GRAY, null);
                View check = ShellViews.glyph(app, t, "check", t.toneText(ShellTheme.Tone.BLUE), 17);
                if (!current) check.setVisibility(View.INVISIBLE);
                option.addView(check, new LinearLayout.LayoutParams(t.dp(24), t.dp(21)));
                option.setSelected(current);
                ShellViews.press(option, t, () -> {
                    dialog.dismiss();
                    onPick.accept(index);
                });
            }
        });
    }

    LinearLayout choices(LinearLayout parent) {
        HorizontalScrollView scroll = new HorizontalScrollView(app);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = ShellViews.horizontal(app);
        scroll.addView(bar, new HorizontalScrollView.LayoutParams(-2, -2));
        addBlock(parent, scroll, 12);
        return bar;
    }

    void choice(LinearLayout bar, String label, boolean selected, Runnable action) {
        ShellTheme t = app.theme();
        TextView chip = ShellViews.singleLine(app, t, label, 13, selected ? t.inverseFg : t.fg2, t.medium);
        chip.setGravity(Gravity.CENTER);
        chip.setSelected(selected);
        chip.setPaddingRelative(t.dp(12), 0, t.dp(12), 0);
        chip.setBackground(t.ripple(selected ? t.inverse : t.surface, selected ? Color.TRANSPARENT : t.line, 10));
        chip.setFocusable(true);
        chip.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2, t.dp(44));
        layout.setMarginEnd(t.dp(7));
        bar.addView(chip, layout);
    }

    LinearLayout item(LinearLayout parent, String icon, ShellTheme.Tone tone, String title, String subtitle,
                      String badge, ShellTheme.Tone badgeTone, Runnable open) {
        ShellTheme t = app.theme();
        View leading = icon.isEmpty() ? null : ShellViews.iconTile(app, t, icon, tone, 34);
        return row(parent, leading, title, subtitle, badge, badgeTone, open);
    }

    LinearLayout row(LinearLayout parent, View leading, String title, String subtitle, String badge,
                     ShellTheme.Tone badgeTone, Runnable open) {
        ShellTheme t = app.theme();
        if (parent.getChildCount() > 0) ShellViews.addHairline(parent, t, 14);
        LinearLayout row = ShellViews.horizontal(app);
        row.setMinimumHeight(t.dp(52));
        row.setPaddingRelative(t.dp(13), t.dp(10), t.dp(12), t.dp(10));
        if (leading != null) {
            LinearLayout.LayoutParams icon = new LinearLayout.LayoutParams(t.dp(34), t.dp(34));
            icon.setMarginEnd(t.dp(11));
            leading.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(leading, icon);
        }
        LinearLayout copy = ShellViews.vertical(app);
        copy.addView(ShellViews.text(app, t, title, 15, t.fg, t.semibold));
        if (!subtitle.isEmpty()) {
            TextView secondary = ShellViews.text(app, t, subtitle, 13, t.fg3, t.regular);
            secondary.setPaddingRelative(0, t.dp(3), 0, 0);
            secondary.setMaxLines(3);
            secondary.setEllipsize(android.text.TextUtils.TruncateAt.END);
            copy.addView(secondary);
        }
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        if (!badge.isEmpty()) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginStart(t.dp(6));
            TextView pill = ShellViews.tonePill(app, t, badge, badgeTone);
            pill.setMaxWidth(t.dp(110));
            row.addView(pill, params);
        }
        if (open != null) {
            row.addView(ShellViews.glyph(app, t, "chevron", t.fg3, 16), new LinearLayout.LayoutParams(t.dp(20), t.dp(18)));
            ShellViews.press(row, t, open);
            if (Build.VERSION.SDK_INT >= 28) row.setScreenReaderFocusable(true);
        }
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    void hero(LinearLayout parent, View mark, String title, String detail) {
        ShellTheme t = app.theme();
        LinearLayout card = group(parent, "");
        LinearLayout identity = ShellViews.horizontal(app);
        identity.setPaddingRelative(t.dp(14), t.dp(16), t.dp(14), t.dp(16));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams markLayout = new LinearLayout.LayoutParams(t.dp(52), t.dp(52));
        markLayout.setMarginEnd(t.dp(12));
        identity.addView(mark, markLayout);
        LinearLayout copy = ShellViews.vertical(app);
        TextView name = ShellViews.text(app, t, title, 22, t.fg, t.semibold);
        if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        copy.addView(name);
        if (!detail.isEmpty()) {
            TextView subtitle = ShellViews.text(app, t, detail, 13, t.fg3, t.regular);
            subtitle.setPaddingRelative(0, t.dp(4), 0, 0);
            copy.addView(subtitle);
        }
        identity.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(identity, new LinearLayout.LayoutParams(-1, -2));
    }

    void body(LinearLayout parent, String value) {
        ShellTheme t = app.theme();
        TextView text = ShellViews.text(app, t, value, 15, t.fg2, t.regular);
        text.setLineSpacing(t.dp(4), 1);
        parent.addView(text, new LinearLayout.LayoutParams(-1, -2));
    }

    void comment(LinearLayout parent, String author, String detail, String message) {
        ShellTheme t = app.theme();
        row(parent, ShellViews.avatar(app, t, author, author, 34), author, detail, "", ShellTheme.Tone.GRAY, null);
        if (!message.isEmpty()) {
            LinearLayout copy = ShellViews.vertical(app);
            copy.setPaddingRelative(t.dp(14), 0, t.dp(14), t.dp(14));
            body(copy, message);
            parent.addView(copy, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    void empty(LinearLayout parent, String icon, String title, String retry, Runnable action) {
        addBlock(parent, ShellViews.emptyState(app, app.theme(), icon, title, "", retry, action), 4);
    }

    void addBlock(LinearLayout parent, View content, int bottomDp) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.bottomMargin = app.dp(bottomDp);
        parent.addView(content, layout);
    }
}
