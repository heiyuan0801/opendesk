package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Native Android markdown renderer ported from ios/Opendesk/DesignSystem/MarkdownText.swift:
 * headings, paragraphs, nested bullet/numbered lists, quotes, rules, fenced code blocks,
 * pipe tables, inline bold/italic/strike/code/links, and #123 ticket references.
 */
final class AssistantMarkdown {
    interface LinkHandler {
        void onTicket(String number);
        void onExternalUrl(String url);
    }

    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*#*$");
    private static final Pattern RULE = Pattern.compile("^(?:[-*_]\\s*){3,}$");
    private static final Pattern BULLET = Pattern.compile("^[-*+\\u2022]\\s+(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,4})[.)]\\s+(.*)$");
    private static final Pattern TABLE_SEP = Pattern.compile("^\\|?(?:\\s*:?-{2,}:?\\s*\\|)+\\s*:?-{2,}:?\\s*\\|?$");
    private static final Pattern TICKET_REF = Pattern.compile("(?<![\\w/])#(\\d{1,7})(?!\\w)");

    private AssistantMarkdown() {}

    static LinearLayout render(MainActivity app, ShellTheme t, String markdown, float baseSp,
                               int textColor, boolean liveCaret, LinkHandler links) {
        LinearLayout container = ShellViews.vertical(app);
        List<Block> blocks = parseBlocks(markdown == null ? "" : markdown);
        int gap = t.dp(baseSp * 0.56f);

        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            boolean last = i == blocks.size() - 1;
            View v = buildBlockView(app, t, block, baseSp, textColor, liveCaret && last, !liveCaret, links);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) lp.topMargin = gap;
            container.addView(v, lp);
        }

        if (blocks.isEmpty() && liveCaret) {
            TextView tv = makeTextView(app, t, baseSp, textColor, false);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            appendCaret(sb, t);
            tv.setText(sb);
            container.addView(tv, new LinearLayout.LayoutParams(-1, -2));
        }
        return container;
    }

    private static View buildBlockView(MainActivity app, ShellTheme t, Block block, float baseSp,
                                       int textColor, boolean withCaret, boolean selectable, LinkHandler links) {
        return switch (block.kind) {
            case HEADING -> {
                float size = baseSp + (block.level == 1 ? 3f : (block.level == 2 ? 1.5f : 0f));
                TextView tv = makeTextView(app, t, size, textColor, selectable);
                tv.setTypeface(t.semibold);
                tv.setLetterSpacing(-0.015f);
                if (block.level <= 2) tv.setPadding(0, t.dp(4), 0, 0);
                tv.setText(renderInline(t, block.text, textColor, withCaret, links));
                yield tv;
            }
            case PARAGRAPH -> {
                TextView tv = makeTextView(app, t, baseSp, textColor, selectable);
                tv.setLineSpacing(t.dp(3), 1f);
                tv.setText(renderInline(t, block.text, textColor, withCaret, links));
                yield tv;
            }
            case LIST -> {
                LinearLayout list = ShellViews.vertical(app);
                for (int i = 0; i < block.items.size(); i++) {
                    ListItem item = block.items.get(i);
                    LinearLayout row = ShellViews.horizontal(app);
                    row.setGravity(Gravity.TOP);
                    row.setPaddingRelative(t.dp(item.level * 16), 0, 0, 0);

                    if (item.number != null) {
                        TextView num = ShellViews.text(app, t, item.number + ".", baseSp * 0.86f, t.fg3, t.monoMedium);
                        num.setGravity(Gravity.END);
                        num.setMinWidth(t.dp(20));
                        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-2, -2);
                        nLp.topMargin = t.dp(2);
                        nLp.setMarginEnd(t.dp(8));
                        row.addView(num, nLp);
                    } else {
                        View dot = new View(app);
                        dot.setBackground(t.rounded(item.level == 0 ? t.fg3 : t.fg4, Color.TRANSPARENT, 3));
                        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(5), t.dp(5));
                        dLp.topMargin = t.dp(8);
                        dLp.setMarginStart(t.dp(4));
                        dLp.setMarginEnd(t.dp(10));
                        row.addView(dot, dLp);
                    }

                    TextView tv = makeTextView(app, t, baseSp, textColor, selectable);
                    tv.setLineSpacing(t.dp(3), 1f);
                    tv.setText(renderInline(t, item.text, textColor, withCaret && i == block.items.size() - 1, links));
                    row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));

                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                    if (i > 0) rLp.topMargin = t.dp(5);
                    list.addView(row, rLp);
                }
                yield list;
            }
            case QUOTE -> {
                LinearLayout row = ShellViews.horizontal(app);
                row.setGravity(Gravity.TOP);
                View bar = new View(app);
                bar.setBackground(t.rounded(t.lineStrong, Color.TRANSPARENT, 2));
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(t.dp(3), -1);
                barLp.setMarginEnd(t.dp(10));
                row.addView(bar, barLp);

                TextView tv = makeTextView(app, t, baseSp, t.fg2, selectable);
                tv.setLineSpacing(t.dp(3), 1f);
                tv.setText(renderInline(t, block.text, t.fg2, withCaret, links));
                row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
                yield row;
            }
            case RULE -> {
                View rule = new View(app);
                rule.setBackgroundColor(t.line);
                LinearLayout wrap = ShellViews.vertical(app);
                wrap.setPadding(0, t.dp(4), 0, t.dp(4));
                wrap.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, t.dp(1))));
                yield wrap;
            }
            case CODE -> buildCodeBlock(app, t, block.language, block.text, baseSp);
            case TABLE -> buildTable(app, t, block.header, block.rows, baseSp, textColor, links);
        };
    }

    private static View buildCodeBlock(MainActivity app, ShellTheme t, String language, String code, float baseSp) {
        LinearLayout box = ShellViews.vertical(app);
        box.setBackground(t.rounded(t.sunken, t.line, ShellTheme.RADIUS_CONTROL));
        box.setClipToOutline(true);

        LinearLayout bar = ShellViews.horizontal(app);
        bar.setPaddingRelative(t.dp(12), t.dp(6), t.dp(8), t.dp(6));
        bar.setBackgroundColor(t.hover);
        TextView lang = ShellViews.singleLine(app, t,
                language == null || language.isEmpty() ? string(R.string.assistant_code_label) : language,
                11.5f, t.fg3, t.monoMedium);
        bar.addView(lang, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout copyBtn = ShellViews.horizontal(app);
        copyBtn.setPaddingRelative(t.dp(8), t.dp(4), t.dp(8), t.dp(4));
        copyBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 6));
        ImageView copyIcon = new ImageView(app);
        copyIcon.setImageDrawable(new OllieBlobView.Icon("copy", t.fg3, t.dp(13)));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
        iLp.setMarginEnd(t.dp(4));
        copyBtn.addView(copyIcon, iLp);
        TextView copyLabel = ShellViews.text(app, t, string(R.string.assistant_copy), 11.5f, t.fg3, t.medium);
        copyBtn.addView(copyLabel);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", code));
            copyLabel.setText(string(R.string.assistant_copied));
            copyLabel.setTextColor(t.toneText(ShellTheme.Tone.GREEN));
            copyBtn.postDelayed(() -> {
                copyLabel.setText(string(R.string.assistant_copy));
                copyLabel.setTextColor(t.fg3);
            }, 1500L);
        });
        bar.addView(copyBtn, new LinearLayout.LayoutParams(-2, -2));
        box.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView scroll = new HorizontalScrollView(app);
        scroll.setHorizontalScrollBarEnabled(false);
        TextView body = new TextView(app);
        body.setText(code);
        body.setTextSize(Math.max(12f, baseSp - 2.5f));
        body.setTextColor(t.fg);
        body.setTypeface(t.mono);
        body.setIncludeFontPadding(false);
        body.setLineSpacing(t.dp(2), 1f);
        body.setPadding(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
        body.setTextIsSelectable(true);
        scroll.addView(body, new HorizontalScrollView.LayoutParams(-2, -2));
        box.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private static View buildTable(MainActivity app, ShellTheme t, List<String> header, List<List<String>> rows,
                                   float baseSp, int textColor, LinkHandler links) {
        HorizontalScrollView scroll = new HorizontalScrollView(app);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackground(t.rounded(t.surface, t.line, ShellTheme.RADIUS_CONTROL));
        scroll.setClipToOutline(true);

        LinearLayout table = ShellViews.vertical(app);
        int cols = header.size();
        for (List<String> r : rows) cols = Math.max(cols, r.size());

        LinearLayout headerRow = ShellViews.horizontal(app);
        headerRow.setBackgroundColor(t.sunken);
        for (int c = 0; c < cols; c++) {
            String cell = c < header.size() ? header.get(c) : "";
            TextView tv = makeTextView(app, t, baseSp - 2f, t.fg2, false);
            tv.setTypeface(t.semibold);
            tv.setText(renderInline(t, cell, t.fg2, false, links));
            tv.setPadding(t.dp(10), t.dp(8), t.dp(10), t.dp(8));
            tv.setMinWidth(t.dp(88));
            tv.setMaxWidth(t.dp(210));
            headerRow.addView(tv, new LinearLayout.LayoutParams(-2, -2));
        }
        table.addView(headerRow, new LinearLayout.LayoutParams(-2, -2));

        for (List<String> row : rows) {
            ShellViews.addHairline(table, t, 0);
            LinearLayout tr = ShellViews.horizontal(app);
            for (int c = 0; c < cols; c++) {
                String cell = c < row.size() ? row.get(c) : "";
                TextView tv = makeTextView(app, t, baseSp - 2f, textColor, false);
                tv.setText(renderInline(t, cell, textColor, false, links));
                tv.setPadding(t.dp(10), t.dp(7), t.dp(10), t.dp(7));
                tv.setMinWidth(t.dp(88));
                tv.setMaxWidth(t.dp(210));
                tr.addView(tv, new LinearLayout.LayoutParams(-2, -2));
            }
            table.addView(tr, new LinearLayout.LayoutParams(-2, -2));
        }
        scroll.addView(table, new HorizontalScrollView.LayoutParams(-2, -2));
        return scroll;
    }

    private static TextView makeTextView(MainActivity app, ShellTheme t, float sp, int color, boolean selectable) {
        TextView tv = new TextView(app);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(t.regular);
        tv.setIncludeFontPadding(false);
        tv.setHighlightColor(t.soft(ShellTheme.Tone.VIOLET));
        tv.setLinkTextColor(t.toneText(ShellTheme.Tone.VIOLET));
        if (selectable) tv.setTextIsSelectable(true);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        return tv;
    }

    private static SpannableStringBuilder renderInline(ShellTheme t, String source, int textColor,
                                                       boolean withCaret, LinkHandler links) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        parseInlineInto(out, t, source == null ? "" : source, links);
        if (withCaret) appendCaret(out, t);
        return out;
    }

    private static void appendCaret(SpannableStringBuilder out, ShellTheme t) {
        int start = out.length();
        out.append(" \u25CF");
        out.setSpan(new RelativeSizeSpan(0.58f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(t.solid(ShellTheme.Tone.VIOLET)), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void parseInlineInto(SpannableStringBuilder out, ShellTheme t, String s, LinkHandler links) {
        int i = 0;
        int len = s.length();
        while (i < len) {
            char ch = s.charAt(i);
            // Inline code `...`
            if (ch == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > i + 1) {
                    int start = out.length();
                    out.append(s.substring(i + 1, end));
                    out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(0.88f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(t.hover), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            // Link [label](url)
            if (ch == '[') {
                int closeBracket = s.indexOf("](", i + 1);
                if (closeBracket > i + 1) {
                    int closeParen = s.indexOf(')', closeBracket + 2);
                    if (closeParen > closeBracket + 2) {
                        String label = s.substring(i + 1, closeBracket);
                        String rawUrl = s.substring(closeBracket + 2, closeParen).trim();
                        int start = out.length();
                        out.append(label);
                        attachLinkIfSafe(out, start, out.length(), rawUrl, t, links);
                        i = closeParen + 1;
                        continue;
                    }
                }
            }
            // Bold **...**
            if (ch == '*' && i + 1 < len && s.charAt(i + 1) == '*') {
                int end = s.indexOf("**", i + 2);
                if (end > i + 2) {
                    int start = out.length();
                    parseInlineInto(out, t, s.substring(i + 2, end), links);
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            // Strikethrough ~~...~~
            if (ch == '~' && i + 1 < len && s.charAt(i + 1) == '~') {
                int end = s.indexOf("~~", i + 2);
                if (end > i + 2) {
                    int start = out.length();
                    parseInlineInto(out, t, s.substring(i + 2, end), links);
                    out.setSpan(new StrikethroughSpan(), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2;
                    continue;
                }
            }
            // Italic *...*
            if (ch == '*' && (i + 1 >= len || s.charAt(i + 1) != ' ')) {
                int end = s.indexOf('*', i + 1);
                if (end > i + 1 && s.charAt(end - 1) != ' ') {
                    int start = out.length();
                    parseInlineInto(out, t, s.substring(i + 1, end), links);
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1;
                    continue;
                }
            }
            // Ticket ref #123
            if (ch == '#') {
                Matcher m = TICKET_REF.matcher(s);
                if (m.find(i) && m.start() == i) {
                    String num = m.group(1);
                    int start = out.length();
                    out.append('#').append(num);
                    if (links != null) {
                        out.setSpan(new ClickableSpan() {
                            @Override public void onClick(View widget) { links.onTicket(num); }
                            @Override public void updateDrawState(TextPaint ds) {
                                ds.setColor(t.toneText(ShellTheme.Tone.VIOLET));
                                ds.setUnderlineText(false);
                            }
                        }, start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                    i = m.end();
                    continue;
                }
            }
            out.append(ch);
            i++;
        }
    }

    private static void attachLinkIfSafe(SpannableStringBuilder out, int start, int end,
                                         String rawUrl, ShellTheme t, LinkHandler links) {
        if (links == null || rawUrl.isEmpty()) return;
        Uri uri = Uri.parse(rawUrl);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
        if (!"https".equals(scheme) && !"http".equals(scheme)) return;
        out.setSpan(new ClickableSpan() {
            @Override public void onClick(View widget) { links.onExternalUrl(rawUrl); }
            @Override public void updateDrawState(TextPaint ds) {
                ds.setColor(t.toneText(ShellTheme.Tone.VIOLET));
                ds.setUnderlineText(true);
            }
        }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // --- Block parser matching MarkdownText.swift ---

    private static final class ListItem {
        final String text;
        final int level;
        final Integer number;
        ListItem(String text, int level, Integer number) {
            this.text = text;
            this.level = level;
            this.number = number;
        }
    }

    private static final class Block {
        enum Kind { HEADING, PARAGRAPH, LIST, QUOTE, RULE, CODE, TABLE }
        final Kind kind;
        int level;
        String text = "";
        String language = "";
        final List<ListItem> items = new ArrayList<>();
        final List<String> header = new ArrayList<>();
        final List<List<String>> rows = new ArrayList<>();

        Block(Kind kind) { this.kind = kind; }
    }

    private static List<Block> parseBlocks(String markdown) {
        List<Block> blocks = new ArrayList<>();
        List<String> paragraph = new ArrayList<>();
        List<String> quote = new ArrayList<>();
        String[] lines = markdown.replace("\r\n", "\n").split("\n", -1);

        int idx = 0;
        while (idx < lines.length) {
            String raw = lines[idx++];
            String line = raw.trim();

            if (line.startsWith("```") || line.startsWith("~~~")) {
                flush(blocks, paragraph, quote);
                String fence = line.substring(0, 3);
                String lang = line.substring(3).trim();
                StringBuilder code = new StringBuilder();
                while (idx < lines.length && !lines[idx].trim().startsWith(fence)) {
                    if (code.length() > 0) code.append('\n');
                    code.append(lines[idx++]);
                }
                if (idx < lines.length) idx++;
                Block b = new Block(Block.Kind.CODE);
                b.language = lang;
                b.text = code.toString();
                blocks.add(b);
                continue;
            }
            if (line.isEmpty()) {
                flush(blocks, paragraph, quote);
                continue;
            }
            Matcher h = HEADING.matcher(line);
            if (h.matches()) {
                flush(blocks, paragraph, quote);
                Block b = new Block(Block.Kind.HEADING);
                b.level = h.group(1).length();
                b.text = h.group(2);
                blocks.add(b);
                continue;
            }
            if (RULE.matcher(line).matches() && (paragraph.isEmpty() || !line.startsWith("-"))) {
                flush(blocks, paragraph, quote);
                blocks.add(new Block(Block.Kind.RULE));
                continue;
            }
            if (line.startsWith(">")) {
                if (!paragraph.isEmpty()) flush(blocks, paragraph, quote);
                quote.add(line.substring(1).trim());
                continue;
            }
            if (line.startsWith("|") && idx < lines.length && TABLE_SEP.matcher(lines[idx].trim()).matches()) {
                flush(blocks, paragraph, quote);
                Block b = new Block(Block.Kind.TABLE);
                b.header.addAll(splitCells(line));
                idx++;
                while (idx < lines.length && lines[idx].trim().startsWith("|")) {
                    b.rows.add(splitCells(lines[idx++].trim()));
                }
                blocks.add(b);
                continue;
            }
            int indent = leadingIndent(raw);
            Matcher bull = BULLET.matcher(line);
            if (bull.matches()) {
                if (!paragraph.isEmpty() || !quote.isEmpty()) flush(blocks, paragraph, quote);
                appendListItem(blocks, new ListItem(bull.group(1), Math.min(indent / 2, 3), null));
                continue;
            }
            Matcher num = NUMBERED.matcher(line);
            if (num.matches()) {
                if (!paragraph.isEmpty() || !quote.isEmpty()) flush(blocks, paragraph, quote);
                appendListItem(blocks, new ListItem(num.group(2), Math.min(indent / 2, 3), Integer.parseInt(num.group(1))));
                continue;
            }
            if (!quote.isEmpty()) flush(blocks, paragraph, quote);
            paragraph.add(line);
        }
        flush(blocks, paragraph, quote);
        return blocks;
    }

    private static void flush(List<Block> blocks, List<String> paragraph, List<String> quote) {
        if (!paragraph.isEmpty()) {
            Block b = new Block(Block.Kind.PARAGRAPH);
            b.text = String.join("\n", paragraph);
            blocks.add(b);
            paragraph.clear();
        }
        if (!quote.isEmpty()) {
            Block b = new Block(Block.Kind.QUOTE);
            b.text = String.join("\n", quote);
            blocks.add(b);
            quote.clear();
        }
    }

    private static void appendListItem(List<Block> blocks, ListItem item) {
        if (!blocks.isEmpty() && blocks.get(blocks.size() - 1).kind == Block.Kind.LIST) {
            blocks.get(blocks.size() - 1).items.add(item);
        } else {
            Block b = new Block(Block.Kind.LIST);
            b.items.add(item);
            blocks.add(b);
        }
    }

    private static int leadingIndent(String raw) {
        int indent = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ') indent += 1;
            else if (c == '\t') indent += 4;
            else break;
        }
        return indent;
    }

    private static List<String> splitCells(String line) {
        String s = line.trim();
        if (s.startsWith("|")) s = s.substring(1);
        if (s.endsWith("|")) s = s.substring(0, s.length() - 1);
        String[] parts = s.split("\\|", -1);
        List<String> out = new ArrayList<>();
        for (String p : parts) out.add(p.trim());
        return out;
    }
}
