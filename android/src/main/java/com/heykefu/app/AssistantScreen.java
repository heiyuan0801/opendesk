package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;
import static com.heykefu.app.NativeApi.data;
import static com.heykefu.app.NativeApi.enc;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Native Android Ollie Assistant screen aligned with
 * ios/Opendesk/Features/Assistant/{AssistantView,AssistantGreeting,AssistantComposer,
 * AssistantConversationView,AssistantHistoryView,AssistantSteps,AssistantApprovalCard,AssistantPrompts}.swift.
 */
final class AssistantScreen {
    private static final long TIPS_FRESH_MS = 60_000L;

    private final WorkspaceScreens ui;
    private final MainActivity app;
    private final ShellTheme t;
    private final AssistantState state;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> expandedUserTurns = new HashSet<>();
    private final Set<String> expandedArgs = new HashSet<>();

    private LinearLayout headerHost;
    private FrameLayout screenHost;
    private LinearLayout footerHost;

    // Header dynamic refs
    private OllieBlobView headerBlob;
    private TextView headerTitle;
    private TextView headerSubtitle;
    private ImageButton historyButton;
    private ImageButton newChatButton;

    // Chat viewport refs
    private LinearLayout tipHost;
    private ScrollView chatScroll;
    private LinearLayout chatContent;
    private ImageButton jumpBottomButton;
    private boolean atBottom = true;

    // Live streaming text fast-path refs
    private LinearLayout liveTextHost;
    private AssistantState.Block liveTextBlock;
    private boolean deltaUpdateScheduled;

    // Composer refs
    private HorizontalScrollView suggestionStrip;
    private LinearLayout slashHost;
    private LinearLayout composerCard;
    private EditText inputField;
    private ImageButton sendStopButton;

    // History sub-view state
    private boolean inHistory;
    private String historyQuery = "";
    private LinearLayout historyListHost;

    // Celebration timer
    private boolean celebrating;
    private final Runnable endCelebration = () -> {
        celebrating = false;
        updateHeaderState();
    };

    private final AssistantStream.Listener streamListener = new AssistantStream.Listener() {
        @Override public void onStateChanged(boolean textDeltaOnly) {
            if (inHistory) {
                updateHeaderState();
                return;
            }
            if (textDeltaOnly && liveTextHost != null && liveTextBlock != null
                    && isLastLiveTextBlock(liveTextBlock)) {
                scheduleLiveTextUpdate();
                return;
            }
            renderChatBody();
            updateHeaderState();
            updateComposerState();
        }

        @Override public void onRunFinished(AssistantState.Outcome outcome, boolean hasApproval) {
            main.removeCallbacks(endCelebration);
            if (outcome == AssistantState.Outcome.DONE && !hasApproval) {
                celebrating = true;
                main.postDelayed(endCelebration, 2400L);
            } else if (outcome == AssistantState.Outcome.FAILED && screenHost != null) {
                screenHost.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                        ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.LONG_PRESS);
            }
            updateHeaderState();
            updateComposerState();
        }

        @Override public void onApprovalArrived() {
            if (screenHost != null) screenHost.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }

        @Override public void onSessionsChanged() {
            if (inHistory) loadHistory(true);
            else if (state.historyLoaded) loadHistory(true);
        }
    };

    private final AssistantMarkdown.LinkHandler linkHandler = new AssistantMarkdown.LinkHandler() {
        @Override public void onTicket(String number) {
            if (number != null && !number.isEmpty()) app.openTicket(number);
        }

        @Override public void onExternalUrl(String url) {
            if (url != null && !url.isEmpty()) app.openBrowser(url);
        }
    };

    AssistantScreen(WorkspaceScreens ui) {
        this.ui = ui;
        this.app = ui.app;
        this.t = app.theme();
        this.state = AssistantState.forScope(app.userId(), app.workspaceId());
    }

    void show() {
        app.page("", false, null, false);
        headerHost = app.pageHeader();
        screenHost = app.screenBody();
        footerHost = app.pageFooter();

        headerHost.setBackgroundColor(t.surface);
        footerHost.setBackgroundColor(t.surface);
        screenHost.setBackgroundColor(t.surface);

        state.stream.setListener(streamListener);
        screenHost.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                state.stream.setListener(streamListener);
            }
            @Override public void onViewDetachedFromWindow(View v) {
                main.removeCallbacks(endCelebration);
                state.stream.setListener(null);
            }
        });

        app.setBackInterceptor(this::handleBack);

        renderActiveView();
        checkAvailability(false);
    }

    private boolean handleBack() {
        if (inHistory) {
            inHistory = false;
            historyQuery = "";
            renderActiveView();
            return true;
        }
        if (inputField != null && !AssistantState.Prompt.slashMatches(inputField.getText().toString()).isEmpty()) {
            inputField.setText("");
            updateSlashList();
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Availability & Config (/v1/ai/config + /v1/assistant/tips)
    // -------------------------------------------------------------------------

    private void checkAvailability(boolean force) {
        if (!force && state.availability == AssistantState.Availability.AVAILABLE) {
            loadTipsIfStale();
            return;
        }
        if (force || state.availability != AssistantState.Availability.AVAILABLE) {
            state.availability = AssistantState.Availability.UNKNOWN;
            state.availabilityError = "";
            if (!inHistory) {
                renderChatBody();
                updateComposerState();
            }
        }
        app.load(() -> app.api.get("/v1/ai/config"), config -> {
            String name = config.optString("assistant_name", "").trim();
            state.assistantName = name.isEmpty() ? "Ollie" : name;
            boolean enabled = config.optBoolean("enabled", false);
            JSONObject features = config.optJSONObject("features");
            boolean aiOn = features == null || features.optBoolean("enabled", true);
            boolean assistantOn = features == null || features.optBoolean("assistant", true);

            if (!enabled) {
                state.availability = AssistantState.Availability.AI_DISABLED;
            } else if (!aiOn) {
                state.availability = AssistantState.Availability.AI_OFF;
            } else if (!assistantOn) {
                state.availability = AssistantState.Availability.ASSISTANT_OFF;
            } else {
                state.availability = AssistantState.Availability.AVAILABLE;
                loadTipsIfStale();
            }
            if (!inHistory) {
                renderChatBody();
                updateHeaderState();
                updateComposerState();
            }
        }, error -> {
            if (error instanceof NativeApi.Error err) {
                switch (err.code) {
                    case "ai_disabled" -> state.availability = AssistantState.Availability.AI_DISABLED;
                    case "ai_off" -> state.availability = AssistantState.Availability.AI_OFF;
                    case "assistant_off" -> state.availability = AssistantState.Availability.ASSISTANT_OFF;
                    default -> {
                        if (err.status == 403) {
                            state.availability = AssistantState.Availability.FORBIDDEN;
                            state.availabilityError = err.getMessage();
                        } else {
                            state.availability = AssistantState.Availability.ERROR;
                            state.availabilityError = AssistantStream.userMessage(err);
                        }
                    }
                }
            } else {
                state.availability = AssistantState.Availability.ERROR;
                state.availabilityError = AssistantStream.userMessage(error);
            }
            if (!inHistory) {
                renderChatBody();
                updateHeaderState();
                updateComposerState();
            }
        });
    }

    private void loadTipsIfStale() {
        long now = System.currentTimeMillis();
        if (state.tipsFetchedMs > 0 && now - state.tipsFetchedMs < TIPS_FRESH_MS) {
            state.pickTip(app);
            renderTipBar();
            return;
        }
        app.load(() -> app.api.get("/v1/assistant/tips"), response -> {
            state.tipsFetchedMs = System.currentTimeMillis();
            state.rawTips.clear();
            JSONArray tips = response.optJSONArray("tips");
            if (tips != null) {
                for (int i = 0; i < tips.length(); i++) {
                    AssistantState.Tip tip = AssistantState.Tip.fromJson(tips.optJSONObject(i));
                    if (tip != null) state.rawTips.add(tip);
                }
            }
            state.pickTip(app);
            if (!inHistory) renderTipBar();
        }, ignored -> { });
    }

    // -------------------------------------------------------------------------
    // Root View Switching (Chat vs. History)
    // -------------------------------------------------------------------------

    private void renderActiveView() {
        headerHost.removeAllViews();
        screenHost.removeAllViews();
        footerHost.removeAllViews();
        liveTextHost = null;
        liveTextBlock = null;
        inputField = null;
        sendStopButton = null;
        slashHost = null;
        suggestionStrip = null;

        if (inHistory) {
            buildHistoryView();
        } else {
            buildChatView();
        }
    }

    // -------------------------------------------------------------------------
    // Chat Header + Body + Composer
    // -------------------------------------------------------------------------

    private void buildChatView() {
        // Header bar matching iOS AssistantView.toolbar
        headerHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = ShellViews.horizontal(app);
        bar.setPaddingRelative(t.dp(12), t.dp(8), t.dp(12), t.dp(8));

        ImageButton closeBtn = iconBtn(new UiIcon("back", t.fg, t.dp(19)),
                string(R.string.assistant_close_desc, state.assistantName), app::goBack);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        closeLp.setMarginEnd(t.dp(10));
        bar.addView(closeBtn, closeLp);

        LinearLayout center = ShellViews.horizontal(app);
        headerBlob = new OllieBlobView(app, t.dark, currentBlobState(), true);
        LinearLayout.LayoutParams blobLp = new LinearLayout.LayoutParams(t.dp(28), t.dp(28));
        blobLp.setMarginEnd(t.dp(9));
        center.addView(headerBlob, blobLp);

        LinearLayout titles = ShellViews.vertical(app);
        headerTitle = ShellViews.singleLine(app, t, state.assistantName, 15.5f, t.fg, t.semibold);
        headerSubtitle = ShellViews.singleLine(app, t, currentSubtitle(), 12f, t.fg3, t.regular);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = t.dp(1);
        titles.addView(headerTitle, new LinearLayout.LayoutParams(-1, -2));
        titles.addView(headerSubtitle, subLp);
        center.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(center, new LinearLayout.LayoutParams(0, -2, 1f));

        historyButton = iconBtn(new OllieBlobView.Icon("history", t.fg, t.dp(19)),
                string(R.string.ui_conversations), () -> {
                    hideKeyboard();
                    inHistory = true;
                    renderActiveView();
                });
        LinearLayout.LayoutParams histLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        histLp.setMarginStart(t.dp(6));
        bar.addView(historyButton, histLp);

        newChatButton = iconBtn(new OllieBlobView.Icon("compose", t.fg, t.dp(18)),
                string(R.string.assistant_new_chat), this::startNewChat);
        LinearLayout.LayoutParams newLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        newLp.setMarginStart(t.dp(6));
        bar.addView(newChatButton, newLp);

        headerHost.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        headerHost.addView(ShellViews.hairline(app, t, 0));

        // Body layout: Tip container + scrollable chat area + floating jump-to-bottom button
        LinearLayout bodyCol = ShellViews.vertical(app);
        bodyCol.setBackgroundColor(t.surface);

        tipHost = ShellViews.vertical(app);
        tipHost.setBackgroundColor(t.surface);
        bodyCol.addView(tipHost, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout scrollWrap = new FrameLayout(app);
        chatScroll = new ScrollView(app);
        chatScroll.setFillViewport(true);
        chatScroll.setClipToPadding(false);
        chatScroll.setVerticalScrollBarEnabled(true);
        chatScroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        chatScroll.setOnScrollChangeListener((v, sx, sy, osx, osy) -> updateAtBottomFlag());

        chatContent = ShellViews.vertical(app);
        chatScroll.addView(chatContent, new ScrollView.LayoutParams(-1, -2));
        scrollWrap.addView(chatScroll, new FrameLayout.LayoutParams(-1, -1));

        jumpBottomButton = new ImageButton(app);
        jumpBottomButton.setImageDrawable(new OllieBlobView.Icon("arrow_down", t.fg, t.dp(17)));
        jumpBottomButton.setScaleType(ImageView.ScaleType.CENTER);
        jumpBottomButton.setBackground(t.ripple(t.glassFill, t.line, 20));
        jumpBottomButton.setElevation(t.dp(4));
        jumpBottomButton.setContentDescription(string(R.string.assistant_jump_latest));
        jumpBottomButton.setVisibility(View.GONE);
        jumpBottomButton.setOnClickListener(v -> scrollToBottom(true));
        FrameLayout.LayoutParams jumpLp = new FrameLayout.LayoutParams(t.dp(40), t.dp(40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        jumpLp.bottomMargin = t.dp(10);
        scrollWrap.addView(jumpBottomButton, jumpLp);

        bodyCol.addView(scrollWrap, new LinearLayout.LayoutParams(-1, 0, 1f));
        screenHost.addView(bodyCol, new FrameLayout.LayoutParams(-1, -1));

        // Bottom composer footer
        buildComposer();

        renderChatBody();
        updateHeaderState();
        updateComposerState();
    }

    private void buildComposer() {
        footerHost.removeAllViews();
        footerHost.setOrientation(LinearLayout.VERTICAL);
        footerHost.setBackgroundColor(t.surface);

        // Horizontal suggestion strip (shown when conversation has turns, idle, no approval, input empty)
        suggestionStrip = new HorizontalScrollView(app);
        suggestionStrip.setHorizontalScrollBarEnabled(false);
        suggestionStrip.setClipToPadding(false);
        suggestionStrip.setPadding(t.dp(14), t.dp(6), t.dp(14), t.dp(6));
        LinearLayout stripRow = ShellViews.horizontal(app);
        List<AssistantState.Prompt> quick = AssistantState.Prompt.greetingDefaults();
        for (int i = 0; i < Math.min(3, quick.size()); i++) {
            AssistantState.Prompt prompt = quick.get(i);
            TextView pill = ShellViews.singleLine(app, t, prompt.chip(), 13f, t.fg2, t.medium);
            pill.setGravity(Gravity.CENTER);
            pill.setPaddingRelative(t.dp(12), t.dp(6), t.dp(12), t.dp(6));
            pill.setMinHeight(t.dp(32));
            pill.setBackground(t.ripple(t.glassFill, t.line, 16));
            pill.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                sendMessage(prompt.prompt());
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) lp.setMarginStart(t.dp(6));
            stripRow.addView(pill, lp);
        }
        suggestionStrip.addView(stripRow, new HorizontalScrollView.LayoutParams(-2, -2));
        suggestionStrip.setVisibility(View.GONE);
        footerHost.addView(suggestionStrip, new LinearLayout.LayoutParams(-1, -2));

        // Slash quick-asks list above the composer card
        slashHost = ShellViews.vertical(app);
        slashHost.setVisibility(View.GONE);
        LinearLayout.LayoutParams slashLp = new LinearLayout.LayoutParams(-1, -2);
        slashLp.setMargins(t.dp(12), 0, t.dp(12), t.dp(6));
        footerHost.addView(slashHost, slashLp);

        // Rounded 24dp composer pill (matching iOS AssistantComposer)
        composerCard = ShellViews.horizontal(app);
        composerCard.setGravity(Gravity.BOTTOM);
        composerCard.setBackground(t.rounded(t.glassFill, t.line, 24));
        composerCard.setElevation(t.dp(2));
        composerCard.setPaddingRelative(t.dp(16), t.dp(4), t.dp(7), t.dp(6));

        inputField = new EditText(app);
        inputField.setBackground(null);
        inputField.setTextColor(t.fg);
        inputField.setHintTextColor(t.fg4);
        inputField.setTextSize(16f);
        inputField.setTypeface(t.regular);
        inputField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        inputField.setMaxLines(6);
        inputField.setMinLines(1);
        inputField.setPadding(0, t.dp(10), t.dp(8), t.dp(8));
        inputField.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        inputField.setOnFocusChangeListener((v, hasFocus) -> {
            composerCard.setBackground(t.rounded(t.glassFill, hasFocus ? t.lineStrong : t.line,
                    hasFocus ? Math.max(2, t.dp(1.25f)) : Math.max(1, t.dp(1)), 24));
            renderTipBar();
        });
        inputField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                updateSlashList();
                updateComposerState();
                renderTipBar();
            }
        });
        inputField.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                return handleComposerSubmit();
            }
            return false;
        });
        inputField.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN && !event.isShiftPressed()) {
                return handleComposerSubmit();
            }
            return false;
        });
        composerCard.addView(inputField, new LinearLayout.LayoutParams(0, -2, 1f));

        sendStopButton = new ImageButton(app);
        sendStopButton.setScaleType(ImageView.ScaleType.CENTER);
        sendStopButton.setPadding(0, 0, 0, 0);
        sendStopButton.setOnClickListener(v -> {
            if (state.running) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                state.stream.stop(state);
            } else {
                handleComposerSubmit();
            }
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(t.dp(34), t.dp(34));
        btnLp.bottomMargin = t.dp(2);
        composerCard.addView(sendStopButton, btnLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.setMargins(t.dp(12), t.dp(4), t.dp(12), t.dp(10));
        footerHost.addView(composerCard, cardLp);
    }

    private boolean handleComposerSubmit() {
        if (inputField == null || state.running) return false;
        String raw = inputField.getText().toString();
        List<AssistantState.Prompt> slash = AssistantState.Prompt.slashMatches(raw);
        if (!slash.isEmpty()) {
            AssistantState.Prompt picked = slash.get(0);
            inputField.setText("");
            sendMessage(picked.prompt());
            return true;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return false;
        if (trimmed.codePointCount(0, trimmed.length()) > 8000) {
            ShellViews.showToast(app, string(R.string.ui_keep_the_message_under_8_000_characters), "error", null, null, 72);
            return true;
        }
        inputField.setText("");
        sendMessage(trimmed);
        return true;
    }

    private void updateSlashList() {
        if (slashHost == null || inputField == null) return;
        slashHost.removeAllViews();
        if (state.availability != AssistantState.Availability.AVAILABLE || state.running) {
            slashHost.setVisibility(View.GONE);
            return;
        }
        List<AssistantState.Prompt> matches = AssistantState.Prompt.slashMatches(inputField.getText().toString());
        if (matches.isEmpty()) {
            slashHost.setVisibility(View.GONE);
            return;
        }
        slashHost.setVisibility(View.VISIBLE);

        ScrollView scroller = new ScrollView(app);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setBackground(t.rounded(t.raised, t.line, 18));
        scroller.setClipToOutline(true);
        scroller.setElevation(t.dp(6));

        LinearLayout rows = ShellViews.vertical(app);
        rows.setPadding(0, t.dp(4), 0, t.dp(4));
        for (int i = 0; i < matches.size(); i++) {
            AssistantState.Prompt p = matches.get(i);
            if (i > 0) ShellViews.addHairline(rows, t, 46);
            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(12), t.dp(9), t.dp(12), t.dp(9));
            row.setMinimumHeight(t.dp(42));
            ShellViews.press(row, t, () -> {
                row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                inputField.setText("");
                sendMessage(p.prompt());
            });

            ImageView icon = promptIconView(p.icon, t.toneText(ShellTheme.Tone.VIOLET), 14);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(22), t.dp(22));
            iLp.setMarginEnd(t.dp(8));
            row.addView(icon, iLp);

            TextView cmd = ShellViews.singleLine(app, t, "/" + p.key, 13f, t.toneText(ShellTheme.Tone.VIOLET), t.monoMedium);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(t.dp(88), -2);
            cLp.setMarginEnd(t.dp(8));
            row.addView(cmd, cLp);

            TextView hint = ShellViews.singleLine(app, t, p.hint(), 14f, i == 0 ? t.fg : t.fg2, t.regular);
            row.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));

            if (i == 0) {
                ImageView ret = new ImageView(app);
                ret.setImageDrawable(new OllieBlobView.Icon("return_key", t.fg4, t.dp(13)));
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
                rLp.setMarginStart(t.dp(6));
                row.addView(ret, rLp);
            }
            rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        scroller.addView(rows, new ScrollView.LayoutParams(-1, -2));
        int maxH = t.dp(Math.min(matches.size() * 44 + 8, 194));
        slashHost.addView(scroller, new LinearLayout.LayoutParams(-1, maxH));
    }

    // -------------------------------------------------------------------------
    // Header & Composer Dynamic Sync
    // -------------------------------------------------------------------------

    private OllieBlobView.State currentBlobState() {
        if (state.availability != AssistantState.Availability.AVAILABLE
                && state.availability != AssistantState.Availability.UNKNOWN) {
            return OllieBlobView.State.MUTED;
        }
        if (state.approval != null) return OllieBlobView.State.ATTENTION;
        if (state.running) return OllieBlobView.State.THINKING;
        if (celebrating) return OllieBlobView.State.DONE;
        return OllieBlobView.State.IDLE;
    }

    private String currentSubtitle() {
        return switch (state.availability) {
            case AI_DISABLED -> string(R.string.assistant_status_not_configured);
            case AI_OFF, ASSISTANT_OFF -> string(R.string.assistant_status_turned_off);
            case FORBIDDEN -> string(R.string.assistant_status_no_access);
            case ERROR -> string(R.string.assistant_status_unavailable);
            case UNKNOWN -> string(R.string.assistant_status_checking);
            case AVAILABLE -> {
                if (state.approval != null) yield string(R.string.assistant_sub_waiting_approval);
                if (state.running) {
                    yield state.deciding
                            ? string(R.string.assistant_sub_making_change)
                            : string(R.string.assistant_sub_working);
                }
                String title = state.title();
                if (!title.isEmpty()) yield title;
                yield state.turns.isEmpty()
                        ? string(R.string.assistant_sub_teammate)
                        : string(R.string.assistant_new_conversation);
            }
        };
    }

    private void updateHeaderState() {
        if (inHistory) return;
        if (headerBlob != null) headerBlob.setState(currentBlobState());
        if (headerTitle != null) headerTitle.setText(state.assistantName);
        if (headerSubtitle != null) headerSubtitle.setText(currentSubtitle());
        boolean available = state.availability == AssistantState.Availability.AVAILABLE;
        if (historyButton != null) {
            historyButton.setEnabled(available);
            historyButton.setAlpha(available ? 1f : 0.35f);
        }
        if (newChatButton != null) {
            boolean canNew = available && !state.isEmpty();
            newChatButton.setEnabled(canNew);
            newChatButton.setAlpha(canNew ? 1f : 0.35f);
        }
    }

    private void updateComposerState() {
        if (inHistory || footerHost == null) return;
        boolean available = state.availability == AssistantState.Availability.AVAILABLE;
        footerHost.setVisibility(available ? View.VISIBLE : View.GONE);
        if (!available) return;

        String currentText = inputField == null ? "" : inputField.getText().toString();
        boolean hasText = !currentText.trim().isEmpty();
        boolean showSuggestions = !state.turns.isEmpty() && !state.running && state.approval == null
                && currentText.isEmpty() && !state.loading;
        if (suggestionStrip != null) {
            suggestionStrip.setVisibility(showSuggestions ? View.VISIBLE : View.GONE);
        }
        if (inputField != null) {
            inputField.setHint(state.approval != null
                    ? string(R.string.assistant_composer_hint_approval)
                    : string(R.string.assistant_composer_hint, state.assistantName));
        }
        if (sendStopButton != null) {
            if (state.running) {
                sendStopButton.setImageDrawable(new OllieBlobView.Icon("stop", t.inverseFg, t.dp(15)));
                sendStopButton.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, 17));
                sendStopButton.setContentDescription(string(R.string.assistant_stop));
                sendStopButton.setEnabled(true);
            } else {
                boolean canSend = hasText && !state.loading;
                sendStopButton.setImageDrawable(new UiIcon("send", canSend ? t.inverseFg : t.fg4, t.dp(16)));
                sendStopButton.setBackground(t.ripple(canSend ? t.inverse : t.active, Color.TRANSPARENT, 17));
                sendStopButton.setContentDescription(string(R.string.ui_send));
                sendStopButton.setEnabled(canSend);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Tip Card (GET /v1/assistant/tips)
    // -------------------------------------------------------------------------

    private void renderTipBar() {
        if (tipHost == null) return;
        tipHost.removeAllViews();
        boolean inputEmpty = inputField == null || inputField.getText().toString().isEmpty();
        boolean focused = inputField != null && inputField.hasFocus();
        if (state.availability != AssistantState.Availability.AVAILABLE
                || state.activeTip == null || !state.turns.isEmpty() || state.loading || !inputEmpty || focused) {
            tipHost.setVisibility(View.GONE);
            return;
        }
        tipHost.setVisibility(View.VISIBLE);
        AssistantState.Tip tip = state.activeTip;
        ShellTheme.Tone tone = "high".equals(tip.severity) ? ShellTheme.Tone.RED
                : ("medium".equals(tip.severity) ? ShellTheme.Tone.AMBER : ShellTheme.Tone.VIOLET);

        LinearLayout card = ShellViews.vertical(app);
        card.setPadding(t.dp(13), t.dp(12), t.dp(12), t.dp(12));
        card.setBackground(t.rounded(t.raised, t.line, ShellTheme.RADIUS_CARD));
        card.setElevation(t.dp(2));

        LinearLayout top = ShellViews.horizontal(app);
        top.setGravity(Gravity.TOP);
        View dot = new View(app);
        dot.setBackground(t.rounded(t.solid(tone), Color.TRANSPARENT, 4));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(7), t.dp(7));
        dLp.topMargin = t.dp(6);
        dLp.setMarginEnd(t.dp(10));
        top.addView(dot, dLp);

        TextView msg = ShellViews.text(app, t, tip.text, 14.5f, t.fg, t.regular);
        msg.setLineSpacing(t.dp(2), 1f);
        top.addView(msg, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageButton dismiss = new ImageButton(app);
        dismiss.setImageDrawable(new UiIcon("close", t.fg4, t.dp(13)));
        dismiss.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 13));
        dismiss.setContentDescription(string(R.string.assistant_dismiss));
        dismiss.setOnClickListener(v -> {
            state.dismissTip(app);
            renderTipBar();
        });
        top.addView(dismiss, new LinearLayout.LayoutParams(t.dp(28), t.dp(28)));
        card.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout actions = ShellViews.horizontal(app);
        actions.setPaddingRelative(t.dp(17), t.dp(10), 0, 0);

        TextView askBtn = ShellViews.text(app, t, string(R.string.assistant_ask_name, state.assistantName),
                13f, t.inverseFg, t.semibold);
        askBtn.setPaddingRelative(t.dp(12), t.dp(6), t.dp(12), t.dp(6));
        askBtn.setBackground(t.ripple(t.inverse, Color.TRANSPARENT, 14));
        askBtn.setOnClickListener(v -> {
            state.dismissTip(app);
            renderTipBar();
            if (!state.isEmpty()) state.resetForNewChat();
            sendMessage(tip.prompt);
        });
        actions.addView(askBtn, new LinearLayout.LayoutParams(-2, -2));

        TextView laterBtn = ShellViews.text(app, t, string(R.string.assistant_not_now), 13f, t.fg2, t.medium);
        laterBtn.setPaddingRelative(t.dp(11), t.dp(6), t.dp(11), t.dp(6));
        laterBtn.setBackground(t.ripple(t.surface, t.line, 14));
        laterBtn.setOnClickListener(v -> {
            state.dismissTip(app);
            renderTipBar();
        });
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-2, -2);
        lLp.setMarginStart(t.dp(6));
        actions.addView(laterBtn, lLp);

        View spacer = new View(app);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView pauseBtn = ShellViews.text(app, t, string(R.string.assistant_pause_week), 12f, t.fg4, t.regular);
        pauseBtn.setPaintFlags(pauseBtn.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        pauseBtn.setPadding(t.dp(4), t.dp(4), t.dp(4), t.dp(4));
        pauseBtn.setOnClickListener(v -> {
            state.pauseTipsForAWeek(app);
            renderTipBar();
        });
        actions.addView(pauseBtn, new LinearLayout.LayoutParams(-2, -2));

        card.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.setMargins(t.dp(16), t.dp(8), t.dp(16), t.dp(4));
        tipHost.addView(card, cardLp);
    }

    // -------------------------------------------------------------------------
    // Main Chat Body (Availability / Loading / Error / Greeting / Conversation)
    // -------------------------------------------------------------------------

    private void renderChatBody() {
        if (chatContent == null) return;
        chatContent.removeAllViews();
        liveTextHost = null;
        liveTextBlock = null;
        renderTipBar();

        switch (state.availability) {
            case UNKNOWN -> {
                renderChatSkeleton();
                return;
            }
            case AI_DISABLED -> {
                renderUnavailableState(
                        string(R.string.assistant_unconfigured_title),
                        app.canAdmin()
                                ? string(R.string.assistant_unconfigured_admin)
                                : string(R.string.assistant_unconfigured_member),
                        app.canAdmin() ? string(R.string.assistant_open_ai_settings) : null,
                        app.canAdmin() ? () -> app.showModule("ai") : null);
                return;
            }
            case AI_OFF -> {
                renderUnavailableState(
                        string(R.string.assistant_ai_off_title),
                        app.canAdmin()
                                ? string(R.string.assistant_ai_off_admin)
                                : string(R.string.assistant_ai_off_member),
                        app.canAdmin() ? string(R.string.assistant_open_ai_settings) : null,
                        app.canAdmin() ? () -> app.showModule("ai") : null);
                return;
            }
            case ASSISTANT_OFF -> {
                renderUnavailableState(
                        string(R.string.assistant_off_title, state.assistantName),
                        app.canAdmin()
                                ? string(R.string.assistant_off_admin, state.assistantName)
                                : string(R.string.assistant_off_member, state.assistantName),
                        app.canAdmin() ? string(R.string.assistant_open_ai_settings) : null,
                        app.canAdmin() ? () -> app.showModule("ai") : null);
                return;
            }
            case FORBIDDEN -> {
                renderUnavailableState(
                        string(R.string.assistant_no_permission_title),
                        state.availabilityError.isEmpty()
                                ? string(R.string.assistant_no_permission_body, state.assistantName)
                                : state.availabilityError,
                        null, null);
                return;
            }
            case ERROR -> {
                renderUnavailableState(
                        string(R.string.assistant_unavailable_title, state.assistantName),
                        state.availabilityError.isEmpty()
                                ? string(R.string.ui_unable_to_connect_to_heykefu_check_your_connection)
                                : state.availabilityError,
                        string(R.string.ui_retry),
                        () -> checkAvailability(true));
                return;
            }
            case AVAILABLE -> { }
        }

        if (state.loading) {
            renderChatSkeleton();
        } else if (state.loadError != null && !state.loadError.isEmpty()) {
            chatContent.setGravity(Gravity.CENTER);
            chatContent.addView(ShellViews.emptyState(app, t, "alert",
                    string(R.string.assistant_open_failed_title),
                    state.loadError,
                    string(R.string.ui_retry),
                    () -> {
                        if (state.session != null) openSession(state.session);
                    }), new LinearLayout.LayoutParams(-1, -2));
        } else if (state.turns.isEmpty()) {
            renderGreeting();
        } else {
            renderConversation();
        }
    }

    private void renderUnavailableState(String title, String message, String actionLabel, Runnable action) {
        chatContent.setGravity(Gravity.CENTER);
        LinearLayout wrap = ShellViews.vertical(app);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        wrap.setPadding(t.dp(28), t.dp(44), t.dp(28), t.dp(40));

        OllieBlobView muted = new OllieBlobView(app, t.dark, OllieBlobView.State.MUTED, true);
        wrap.addView(muted, new LinearLayout.LayoutParams(t.dp(56), t.dp(56)));

        TextView titleView = ShellViews.text(app, t, title, 18f, t.fg, t.semibold);
        titleView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
        tLp.topMargin = t.dp(16);
        wrap.addView(titleView, tLp);

        TextView msgView = ShellViews.text(app, t, message, 14.5f, t.fg3, t.regular);
        msgView.setGravity(Gravity.CENTER);
        msgView.setLineSpacing(t.dp(3), 1f);
        msgView.setMaxWidth(t.dp(304));
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-2, -2);
        mLp.topMargin = t.dp(8);
        wrap.addView(msgView, mLp);

        if (actionLabel != null && !actionLabel.isEmpty() && action != null) {
            LinearLayout btn = ShellViews.outlineButton(app, t, actionLabel, null, t.fg, action);
            btn.setMinimumHeight(t.dp(40));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(-2, -2);
            bLp.topMargin = t.dp(18);
            wrap.addView(btn, bLp);
        }
        chatContent.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    }

    private void renderChatSkeleton() {
        chatContent.setGravity(Gravity.TOP);
        LinearLayout box = ShellViews.vertical(app);
        box.setPadding(t.dp(20), t.dp(20), t.dp(20), t.dp(20));

        // User bubble placeholder on right
        LinearLayout rightRow = ShellViews.horizontal(app);
        rightRow.setGravity(Gravity.END);
        View bubble = new View(app);
        bubble.setBackground(t.rounded(t.hover, Color.TRANSPARENT, 18));
        rightRow.addView(bubble, new LinearLayout.LayoutParams(t.dp(190), t.dp(42)));
        box.addView(rightRow, new LinearLayout.LayoutParams(-1, -2));

        // Assistant answer bar placeholders
        float[] ratios = {0.92f, 0.78f, 0.54f};
        for (int i = 0; i < ratios.length; i++) {
            View bar = new View(app);
            bar.setBackground(t.rounded(t.hover, Color.TRANSPARENT, 5));
            int w = Math.round(app.getResources().getDisplayMetrics().widthPixels * 0.82f * ratios[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, t.dp(13));
            lp.topMargin = i == 0 ? t.dp(22) : t.dp(10);
            box.addView(bar, lp);
        }
        chatContent.addView(box, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Empty state matching ios/Opendesk/Features/Assistant/AssistantGreeting.swift. */
    private void renderGreeting() {
        chatContent.setGravity(Gravity.BOTTOM);
        LinearLayout wrap = ShellViews.vertical(app);
        wrap.setPadding(t.dp(20), t.dp(24), t.dp(20), t.dp(18));

        // 60dp Ollie mark with subtle radial violet aura
        FrameLayout aura = new FrameLayout(app);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(t.dp(56));
        glow.setColors(new int[]{ShellTheme.alpha(t.solid(ShellTheme.Tone.VIOLET), 0.16f), Color.TRANSPARENT});
        aura.setBackground(glow);
        OllieBlobView bigBlob = new OllieBlobView(app, t.dark, OllieBlobView.State.IDLE, true);
        aura.addView(bigBlob, new FrameLayout.LayoutParams(t.dp(60), t.dp(60), Gravity.START | Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams auraLp = new LinearLayout.LayoutParams(t.dp(96), t.dp(76));
        auraLp.bottomMargin = t.dp(12);
        wrap.addView(aura, auraLp);

        TextView headline = ShellViews.text(app, t, string(R.string.assistant_greeting_hi, state.assistantName),
                26f, t.fg, t.semibold);
        headline.setLetterSpacing(-0.025f);
        wrap.addView(headline, new LinearLayout.LayoutParams(-1, -2));

        TextView intro = ShellViews.text(app, t, string(R.string.assistant_greeting_body),
                15.5f, t.fg3, t.regular);
        intro.setLineSpacing(t.dp(3), 1f);
        LinearLayout.LayoutParams introLp = new LinearLayout.LayoutParams(-1, -2);
        introLp.topMargin = t.dp(8);
        introLp.setMarginEnd(t.dp(8));
        wrap.addView(intro, introLp);

        TextView tryLabel = ShellViews.sectionLabel(app, t, string(R.string.assistant_try_label));
        LinearLayout.LayoutParams tryLp = new LinearLayout.LayoutParams(-1, -2);
        tryLp.topMargin = t.dp(26);
        tryLp.bottomMargin = t.dp(8);
        wrap.addView(tryLabel, tryLp);

        LinearLayout card = ShellViews.panel(app, t);
        List<AssistantState.Prompt> prompts = AssistantState.Prompt.greetingDefaults();
        for (int i = 0; i < prompts.size(); i++) {
            if (i > 0) ShellViews.addHairline(card, t, 50);
            AssistantState.Prompt p = prompts.get(i);
            LinearLayout row = ShellViews.horizontal(app);
            row.setPaddingRelative(t.dp(12), t.dp(11), t.dp(12), t.dp(11));
            row.setMinimumHeight(t.dp(50));
            ShellViews.press(row, t, () -> {
                row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                sendMessage(p.prompt());
            });

            FrameLayout tile = new FrameLayout(app);
            tile.setBackground(t.rounded(t.soft(ShellTheme.Tone.VIOLET), Color.TRANSPARENT, 7));
            tile.addView(promptIconView(p.icon, t.toneText(ShellTheme.Tone.VIOLET), 14),
                    new FrameLayout.LayoutParams(t.dp(14), t.dp(14), Gravity.CENTER));
            LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(t.dp(28), t.dp(28));
            tileLp.setMarginEnd(t.dp(12));
            row.addView(tile, tileLp);

            TextView label = ShellViews.singleLine(app, t, p.chip(), 15f, t.fg, t.regular);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));

            ImageView arrow = ShellViews.glyph(app, t, "external", t.fg4, 13);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(t.dp(13), t.dp(13));
            aLp.setMarginStart(t.dp(8));
            row.addView(arrow, aLp);

            card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        wrap.addView(card, new LinearLayout.LayoutParams(-1, -2));

        TextView slashHint = ShellViews.text(app, t, string(R.string.assistant_slash_footnote), 12.5f, t.fg4, t.regular);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(-1, -2);
        shLp.topMargin = t.dp(10);
        shLp.setMarginStart(t.dp(2));
        wrap.addView(slashHint, shLp);

        chatContent.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
        if (jumpBottomButton != null) jumpBottomButton.setVisibility(View.GONE);
    }

    // -------------------------------------------------------------------------
    // Conversation Rendering (AssistantConversationView + Steps + ApprovalCard)
    // -------------------------------------------------------------------------

    private void renderConversation() {
        chatContent.setGravity(Gravity.TOP);
        LinearLayout list = ShellViews.vertical(app);
        list.setPadding(t.dp(18), t.dp(14), t.dp(18), t.dp(22));

        int lastIdx = state.turns.size() - 1;
        for (int i = 0; i < state.turns.size(); i++) {
            AssistantState.Turn turn = state.turns.get(i);
            boolean live = state.running && i == lastIdx;
            View turnView = turn.user ? buildUserBubble(turn) : buildAssistantTurn(turn, live);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) lp.topMargin = t.dp(20);
            list.addView(turnView, lp);
        }

        if (state.approval != null) {
            View approvalCard = buildApprovalCard(state.approval);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = t.dp(18);
            list.addView(approvalCard, lp);
        }

        chatContent.addView(list, new LinearLayout.LayoutParams(-1, -2));
        if (atBottom) scrollToBottom(false);
        else updateAtBottomFlag();
    }

    private View buildUserBubble(AssistantState.Turn turn) {
        LinearLayout row = ShellViews.horizontal(app);
        row.setGravity(Gravity.END);
        row.setPaddingRelative(t.dp(48), 0, 0, 0);

        boolean isLong = turn.text.length() > 700 || countLines(turn.text) > 12;
        boolean expanded = expandedUserTurns.contains(turn.id);

        LinearLayout bubble = ShellViews.vertical(app);
        bubble.setPadding(t.dp(14), t.dp(10), t.dp(14), t.dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(t.hover);
        float r = t.dp(20);
        float rSmall = t.dp(6);
        boolean rtl = app.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        bg.setCornerRadii(rtl
                ? new float[]{r, r, r, r, r, r, rSmall, rSmall}
                : new float[]{r, r, r, r, rSmall, rSmall, r, r});
        bubble.setBackground(bg);

        TextView text = ShellViews.text(app, t, turn.text, 15.5f, t.fg, t.regular);
        text.setLineSpacing(t.dp(3), 1f);
        text.setTextIsSelectable(true);
        if (isLong && !expanded) {
            text.setMaxLines(12);
            text.setEllipsize(TextUtils.TruncateAt.END);
        }
        bubble.addView(text, new LinearLayout.LayoutParams(-2, -2));

        if (isLong) {
            TextView toggle = ShellViews.text(app, t,
                    string(expanded ? R.string.assistant_show_less : R.string.assistant_show_more),
                    13f, t.fg3, t.medium);
            toggle.setPadding(0, t.dp(6), 0, 0);
            toggle.setOnClickListener(v -> {
                if (expanded) expandedUserTurns.remove(turn.id);
                else expandedUserTurns.add(turn.id);
                renderChatBody();
            });
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
            tLp.gravity = Gravity.END;
            bubble.addView(toggle, tLp);
        }

        row.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }

    private View buildAssistantTurn(AssistantState.Turn turn, boolean live) {
        LinearLayout col = ShellViews.vertical(app);

        int lastTextIdx = -1;
        for (int i = turn.blocks.size() - 1; i >= 0; i--) {
            if (turn.blocks.get(i).kind == AssistantState.Block.Kind.TEXT) {
                lastTextIdx = i;
                break;
            }
        }

        int i = 0;
        while (i < turn.blocks.size()) {
            AssistantState.Block block = turn.blocks.get(i);
            if (block.kind == AssistantState.Block.Kind.STEP) {
                LinearLayout stepGroup = ShellViews.vertical(app);
                while (i < turn.blocks.size() && turn.blocks.get(i).kind == AssistantState.Block.Kind.STEP) {
                    View stepRow = buildStepRow(turn.blocks.get(i).step);
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
                    if (stepGroup.getChildCount() > 0) sLp.topMargin = t.dp(8);
                    stepGroup.addView(stepRow, sLp);
                    i++;
                }
                addTurnChild(col, stepGroup, 14);
                continue;
            }
            if (block.kind == AssistantState.Block.Kind.TEXT) {
                boolean isLiveBlock = live && i == lastTextIdx && i == turn.blocks.size() - 1;
                LinearLayout mdHost = ShellViews.vertical(app);
                mdHost.addView(AssistantMarkdown.render(app, t, block.text, 15.5f, t.fg, isLiveBlock, linkHandler),
                        new LinearLayout.LayoutParams(-1, -2));
                if (isLiveBlock) {
                    liveTextHost = mdHost;
                    liveTextBlock = block;
                }
                addTurnChild(col, mdHost, 14);
            } else if (block.kind == AssistantState.Block.Kind.DECISION && block.decision != null) {
                boolean pending = state.deciding && live && i == turn.blocks.size() - 1;
                addTurnChild(col, buildDecisionRow(block.decision, pending), 14);
            }
            i++;
        }

        // Thinking indicator when live and between steps/words
        if (isThinking(turn, live)) {
            addTurnChild(col, buildThinkingRow(), 12);
        }

        // Error banner with retry
        if (turn.error != null && !turn.error.isEmpty()) {
            addTurnChild(col, buildErrorCard(turn.error), 12);
        }

        // Copy & Share actions when answer is complete
        String answer = turn.answer();
        if (!live && turn.error == null && !answer.isEmpty() && !turn.awaitingApproval()) {
            addTurnChild(col, buildAnswerActions(answer), 8);
        }
        return col;
    }

    private boolean isThinking(AssistantState.Turn turn, boolean live) {
        if (!live || state.approval != null) return false;
        if (turn.blocks.isEmpty()) return true;
        AssistantState.Block last = turn.blocks.get(turn.blocks.size() - 1);
        if (last.step != null) {
            return !"running".equals(last.step.status) && !"awaiting_approval".equals(last.step.status);
        }
        if (last.kind == AssistantState.Block.Kind.DECISION) return !state.deciding;
        return false;
    }

    private void addTurnChild(LinearLayout parent, View child, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        if (parent.getChildCount() > 0) lp.topMargin = t.dp(topMarginDp);
        parent.addView(child, lp);
    }

    private View buildThinkingRow() {
        LinearLayout row = ShellViews.horizontal(app);
        row.setMinimumHeight(t.dp(22));
        OllieBlobView dot = new OllieBlobView(app, t.dark, OllieBlobView.State.THINKING, false);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(t.dp(17), t.dp(17));
        dLp.setMarginEnd(t.dp(8));
        row.addView(dot, dLp);

        TextView label = ShellViews.text(app, t, string(R.string.assistant_thinking, state.assistantName),
                13.5f, t.fg3, t.regular);
        row.addView(label, new LinearLayout.LayoutParams(-2, -2));
        return row;
    }

    /** Tool activity row matching ios/Opendesk/Features/Assistant/AssistantSteps.swift. */
    private View buildStepRow(AssistantState.Step step) {
        LinearLayout wrap = ShellViews.vertical(app);
        boolean working = "running".equals(step.status) || "approved".equals(step.status);

        LinearLayout line = ShellViews.horizontal(app);
        line.setMinimumHeight(t.dp(22));
        View icon = buildStepIcon(step.status);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
        iLp.setMarginEnd(t.dp(8));
        line.addView(icon, iLp);

        if (step.peer != null) {
            String peerName = step.peer.userName.isEmpty()
                    ? (step.label.isEmpty() ? string(R.string.assistant_a_teammate) : step.label)
                    : step.peer.userName;
            String first = peerName.split("\\s+")[0];
            TextView av = ShellViews.avatar(app, t, peerName, step.peer.userId, 18);
            LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
            avLp.setMarginEnd(t.dp(6));
            line.addView(av, avLp);

            String verb = working
                    ? string(R.string.assistant_asking_peer, first, state.assistantName)
                    : string(R.string.assistant_asked_peer, first, state.assistantName);
            TextView mainTxt = ShellViews.singleLine(app, t, verb, 13.5f, working ? t.fg2 : t.fg3, t.regular);
            line.addView(mainTxt, new LinearLayout.LayoutParams(-2, -2));

            if (!working) {
                String outcome = switch (step.peer.result) {
                    case "answered" -> step.peer.sources == 0
                            ? string(R.string.assistant_peer_answered)
                            : string(R.string.assistant_peer_answered_sources, step.peer.sources);
                    case "declined" -> string(R.string.assistant_peer_declined);
                    case "not_shared" -> string(R.string.assistant_peer_not_shared);
                    default -> string(R.string.assistant_peer_failed);
                };
                String detail = "error".equals(step.status) && !step.summary.isEmpty() ? step.summary : outcome;
                TextView outTxt = ShellViews.singleLine(app, t, " · " + detail, 13.5f,
                        "answered".equals(step.peer.result) ? t.fg4 : t.toneText(ShellTheme.Tone.AMBER), t.regular);
                line.addView(outTxt, new LinearLayout.LayoutParams(0, -2, 1f));
            }
        } else {
            String labelText = (step.label.isEmpty()
                    ? (step.tool.isEmpty() ? string(R.string.assistant_step_working) : step.tool)
                    : step.label) + (working ? "…" : "");
            TextView labelView = ShellViews.singleLine(app, t, labelText, 13.5f, working ? t.fg2 : t.fg3, t.regular);
            line.addView(labelView, new LinearLayout.LayoutParams(-2, -2));

            if (!working && !step.summary.isEmpty()) {
                TextView sumView = ShellViews.singleLine(app, t, " · " + step.summary, 13.5f,
                        "error".equals(step.status) ? t.toneText(ShellTheme.Tone.RED) : t.fg4, t.regular);
                line.addView(sumView, new LinearLayout.LayoutParams(0, -2, 1f));
            } else if ("denied".equals(step.status) || "expired".equals(step.status)) {
                TextView statusTxt = ShellViews.singleLine(app, t,
                        "denied".equals(step.status) ? " · " + string(R.string.assistant_step_declined)
                                : " · " + string(R.string.assistant_step_skipped),
                        13.5f, t.fg4, t.regular);
                line.addView(statusTxt, new LinearLayout.LayoutParams(0, -2, 1f));
            } else if (step.auto && "done".equals(step.status)) {
                TextView autoTxt = ShellViews.singleLine(app, t,
                        " · " + string(R.string.assistant_ran_without_asking),
                        12.5f, t.toneText(ShellTheme.Tone.VIOLET), t.medium);
                line.addView(autoTxt, new LinearLayout.LayoutParams(0, -2, 1f));
            }
        }
        wrap.addView(line, new LinearLayout.LayoutParams(-1, -2));

        // Tappable reference chips (up to 4 + "+N")
        if ("done".equals(step.status) && !step.refs.isEmpty()) {
            List<AssistantState.Ref> shownRefs = new ArrayList<>();
            for (AssistantState.Ref r : step.refs) {
                if (!"member".equals(r.kind) || step.refs.size() == 1) shownRefs.add(r);
            }
            if (!shownRefs.isEmpty()) {
                ShellViews.FlowLayout flow = new ShellViews.FlowLayout(app, t.dp(5), t.dp(5));
                flow.setPaddingRelative(t.dp(26), t.dp(6), 0, 0);
                int limit = Math.min(4, shownRefs.size());
                for (int k = 0; k < limit; k++) {
                    flow.addView(buildRefChip(shownRefs.get(k)));
                }
                if (shownRefs.size() > 4) {
                    TextView more = ShellViews.text(app, t, "+" + (shownRefs.size() - 4), 11.5f, t.fg3, t.monoMedium);
                    more.setGravity(Gravity.CENTER);
                    more.setPaddingRelative(t.dp(7), t.dp(4), t.dp(7), t.dp(4));
                    more.setBackground(t.rounded(t.sunken, Color.TRANSPARENT, ShellTheme.RADIUS_CHIP));
                    flow.addView(more);
                }
                wrap.addView(flow, new LinearLayout.LayoutParams(-1, -2));
            }
        }
        return wrap;
    }

    private View buildStepIcon(String status) {
        return switch (status) {
            case "running", "approved" -> new OllieBlobView(app, t.dark, OllieBlobView.State.THINKING, false);
            case "awaiting_approval" -> new OllieBlobView(app, t.dark, OllieBlobView.State.ATTENTION, false);
            case "done" -> stepBadge("check", ShellTheme.Tone.GREEN);
            case "error" -> stepBadge("close", ShellTheme.Tone.RED);
            case "denied" -> ShellViews.glyph(app, t, "ban", t.fg4, 14);
            default -> {
                ImageView clock = new ImageView(app);
                clock.setImageDrawable(new OllieBlobView.Icon("clock", t.fg4, t.dp(14)));
                yield clock;
            }
        };
    }

    private View stepBadge(String symbol, ShellTheme.Tone tone) {
        FrameLayout box = new FrameLayout(app);
        box.setBackground(t.rounded(t.solid(tone), Color.TRANSPARENT, 5));
        box.addView(ShellViews.glyph(app, t, symbol, Color.WHITE, 10),
                new FrameLayout.LayoutParams(t.dp(10), t.dp(10), Gravity.CENTER));
        return box;
    }

    private View buildRefChip(AssistantState.Ref ref) {
        LinearLayout chip = ShellViews.horizontal(app);
        chip.setPaddingRelative(t.dp(8), t.dp(4), t.dp(8), t.dp(4));
        chip.setMinimumHeight(t.dp(26));
        boolean tappable = isRefTappable(ref);
        chip.setBackground(tappable
                ? t.ripple(t.surface, t.line, ShellTheme.RADIUS_CHIP)
                : t.rounded(t.surface, t.line, ShellTheme.RADIUS_CHIP));

        String displayLabel = ref.label;
        if (displayLabel.isEmpty() && "external".equals(ref.kind)) {
            Uri uri = Uri.parse(ref.id);
            displayLabel = uri.getHost() != null ? uri.getHost() : ref.id;
        }
        if (displayLabel.isEmpty()) displayLabel = AndroidStrings.label(ref.kind);

        if ("ticket".equals(ref.kind) && ref.number != null) {
            TextView num = ShellViews.text(app, t, "#" + ref.number, 11.5f, t.toneText(ShellTheme.Tone.VIOLET), t.monoMedium);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-2, -2);
            nLp.setMarginEnd(t.dp(5));
            chip.addView(num, nLp);
        } else if ("member".equals(ref.kind)) {
            TextView av = ShellViews.avatar(app, t, displayLabel, ref.id, 16);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(t.dp(16), t.dp(16));
            aLp.setMarginEnd(t.dp(5));
            chip.addView(av, aLp);
        } else {
            String sym = switch (ref.kind) {
                case "contact" -> "account";
                case "article", "wiki_page" -> "wiki";
                case "view" -> "filter";
                case "automation" -> "bolt";
                default -> null;
            };
            if (sym != null) {
                ImageView iv = "bolt".equals(sym)
                        ? customIconView("bolt", t.fg3, 12)
                        : ShellViews.glyph(app, t, sym, t.fg3, 12);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(t.dp(12), t.dp(12));
                sLp.setMarginEnd(t.dp(5));
                chip.addView(iv, sLp);
            }
        }

        TextView labelView = ShellViews.singleLine(app, t, displayLabel, 12.5f, t.fg2, t.regular);
        labelView.setMaxWidth(t.dp(185));
        chip.addView(labelView, new LinearLayout.LayoutParams(-2, -2));

        if ("external".equals(ref.kind)) {
            ImageView ext = ShellViews.glyph(app, t, "external", t.fg4, 11);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(t.dp(11), t.dp(11));
            eLp.setMarginStart(t.dp(4));
            chip.addView(ext, eLp);
        }

        if (tappable) {
            final String titleForView = displayLabel;
            chip.setOnClickListener(v -> openRef(ref, titleForView));
        }
        return chip;
    }

    private boolean isRefTappable(AssistantState.Ref ref) {
        return switch (ref.kind) {
            case "ticket" -> !ref.id.isEmpty() || ref.number != null;
            case "contact", "article", "wiki_page", "view" -> !ref.id.isEmpty();
            case "automation" -> !ref.id.isEmpty() && app.api.origin().startsWith("https://");
            case "external" -> ref.id.startsWith("https://");
            default -> false;
        };
    }

    private void openRef(AssistantState.Ref ref, String label) {
        switch (ref.kind) {
            case "ticket" -> {
                String id = !ref.id.isEmpty() ? ref.id : (ref.number == null ? "" : String.valueOf(ref.number));
                if (!id.isEmpty()) app.openTicket(id);
            }
            case "contact" -> ui.openContact(ref.id);
            case "article" -> ui.openArticle(ref.id);
            case "wiki_page" -> app.openWikiPage(ref.id);
            case "view" -> app.filterTickets("view_id", ref.id, label);
            case "automation" -> app.openBrowser("/settings/automations/" + enc(ref.id));
            case "external" -> {
                if (ref.id.startsWith("https://")) app.openBrowser(ref.id);
            }
            default -> { }
        }
    }

    /** Approval card matching ios/Opendesk/Features/Assistant/AssistantApprovalCard.swift. */
    private View buildApprovalCard(AssistantState.Approval approval) {
        AssistantState.Preview preview = approval.preview;
        boolean busy = state.running || state.deciding;
        boolean initiallyExpired = approval.expiresAt != null && Instant.now().isAfter(approval.expiresAt);

        LinearLayout card = ShellViews.vertical(app);
        int border = ShellTheme.alpha(t.solid(ShellTheme.Tone.AMBER), 0.36f);
        card.setBackground(t.rounded(t.surface, border, Math.max(1, t.dp(1)), ShellTheme.RADIUS_CARD + 2));
        card.setClipToOutline(true);
        card.setElevation(t.dp(4));

        // Header
        LinearLayout head = ShellViews.horizontal(app);
        head.setGravity(Gravity.TOP);
        head.setPadding(t.dp(14), t.dp(14), t.dp(14), t.dp(12));
        OllieBlobView cardBlob = new OllieBlobView(app, t.dark,
                initiallyExpired ? OllieBlobView.State.MUTED : OllieBlobView.State.ATTENTION, true);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(t.dp(26), t.dp(26));
        bLp.setMarginEnd(t.dp(11));
        head.addView(cardBlob, bLp);

        LinearLayout hText = ShellViews.vertical(app);
        TextView title = ShellViews.text(app, t,
                preview.title.isEmpty() ? string(R.string.ui_proposed_action) : preview.title,
                15.5f, t.fg, t.semibold);
        title.setLineSpacing(t.dp(2), 1f);
        hText.addView(title, new LinearLayout.LayoutParams(-1, -2));

        if (!preview.summary.isEmpty()) {
            TextView sum = ShellViews.text(app, t, preview.summary, 13f, t.fg3, t.regular);
            sum.setMaxLines(3);
            sum.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = t.dp(3);
            hText.addView(sum, sLp);
        }

        if (preview.external || !preview.system.isEmpty()) {
            ShellViews.FlowLayout badges = new ShellViews.FlowLayout(app, t.dp(6), t.dp(6));
            LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(-1, -2);
            bgLp.topMargin = t.dp(6);
            if (preview.external) {
                badges.addView(buildApprovalBadge(string(R.string.assistant_reaches_customer), "paperplane", ShellTheme.Tone.AMBER));
            }
            if (!preview.system.isEmpty()) {
                badges.addView(buildApprovalBadge(string(R.string.assistant_runs_in, preview.system), "link", ShellTheme.Tone.VIOLET));
            }
            hText.addView(badges, bgLp);
        }
        head.addView(hText, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // Field diff rows
        if (!preview.changes.isEmpty()) {
            LinearLayout box = ShellViews.vertical(app);
            box.setBackground(t.rounded(t.sunken, t.line, ShellTheme.RADIUS_CONTROL));
            box.setClipToOutline(true);
            for (int i = 0; i < preview.changes.size(); i++) {
                if (i > 0) ShellViews.addHairline(box, t, 0);
                box.addView(buildChangeRow(preview.changes.get(i)), new LinearLayout.LayoutParams(-1, -2));
            }
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-1, -2);
            cLp.setMargins(t.dp(14), 0, t.dp(14), t.dp(12));
            card.addView(box, cLp);
        }

        // Body preview (reply or internal note)
        if (!preview.body.isEmpty()) {
            boolean ext = preview.external;
            LinearLayout box = ShellViews.vertical(app);
            box.setPadding(t.dp(12), t.dp(10), t.dp(12), t.dp(10));
            int fill = ext ? t.soft(ShellTheme.Tone.GREEN) : t.soft(ShellTheme.Tone.AMBER);
            int stroke = ext ? t.toneLine(ShellTheme.Tone.GREEN) : t.toneLine(ShellTheme.Tone.AMBER);
            box.setBackground(t.rounded(fill, stroke, ShellTheme.RADIUS_CONTROL));

            LinearLayout tag = ShellViews.horizontal(app);
            ImageView iv = ShellViews.glyph(app, t, ext ? "reply" : "note",
                    ext ? t.toneText(ShellTheme.Tone.GREEN) : t.fg3, 12);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(t.dp(12), t.dp(12));
            ivLp.setMarginEnd(t.dp(5));
            tag.addView(iv, ivLp);
            String bodyKind = ext ? string(R.string.ui_reply)
                    : ("add_note".equals(approval.tool) ? string(R.string.assistant_internal_note) : string(R.string.assistant_preview));
            tag.addView(ShellViews.text(app, t, bodyKind, 11.5f,
                    ext ? t.toneText(ShellTheme.Tone.GREEN) : t.fg3, t.medium));
            box.addView(tag, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout md = AssistantMarkdown.render(app, t, preview.body, 14f, t.fg, false, linkHandler);
            LinearLayout.LayoutParams mdLp = new LinearLayout.LayoutParams(-1, -2);
            mdLp.topMargin = t.dp(7);
            box.addView(md, mdLp);

            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(-1, -2);
            pLp.setMargins(t.dp(14), 0, t.dp(14), t.dp(12));
            card.addView(box, pLp);
        }

        // Multiple targets
        if (preview.targets.size() > 1) {
            LinearLayout tBox = ShellViews.vertical(app);
            ShellViews.FlowLayout flow = new ShellViews.FlowLayout(app, t.dp(5), t.dp(5));
            int limit = Math.min(6, preview.targets.size());
            for (int i = 0; i < limit; i++) flow.addView(buildRefChip(preview.targets.get(i)));
            if (preview.targets.size() > 6) {
                TextView more = ShellViews.text(app, t,
                        string(R.string.assistant_and_more, preview.targets.size() - 6), 12f, t.fg4, t.regular);
                more.setGravity(Gravity.CENTER_VERTICAL);
                more.setMinHeight(t.dp(26));
                flow.addView(more);
            }
            tBox.addView(flow, new LinearLayout.LayoutParams(-1, -2));
            if (preview.total > preview.targets.size()) {
                TextView tot = ShellViews.text(app, t,
                        string(R.string.assistant_of_matching, preview.targets.size(), preview.total),
                        12f, t.fg4, t.regular);
                LinearLayout.LayoutParams totLp = new LinearLayout.LayoutParams(-1, -2);
                totLp.topMargin = t.dp(5);
                tBox.addView(tot, totLp);
            }
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-1, -2);
            tLp.setMargins(t.dp(14), 0, t.dp(14), t.dp(12));
            card.addView(tBox, tLp);
        }

        // Collapsible raw request arguments (MCP tools / api_change)
        if (!preview.arguments.isEmpty()) {
            boolean open = expandedArgs.contains(approval.actionId);
            LinearLayout argBox = ShellViews.vertical(app);
            LinearLayout toggle = ShellViews.horizontal(app);
            toggle.setPadding(t.dp(10), t.dp(8), t.dp(10), t.dp(8));
            toggle.setBackground(t.ripple(t.sunken, t.line, ShellTheme.RADIUS_CHIP));
            toggle.addView(ShellViews.text(app, t, string(R.string.ui_request_details), 12.5f, t.fg2, t.medium),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            toggle.addView(ShellViews.glyph(app, t, open ? "up" : "down", t.fg3, 13),
                    new LinearLayout.LayoutParams(t.dp(13), t.dp(13)));
            toggle.setOnClickListener(v -> {
                if (open) expandedArgs.remove(approval.actionId);
                else expandedArgs.add(approval.actionId);
                renderChatBody();
            });
            argBox.addView(toggle, new LinearLayout.LayoutParams(-1, -2));

            if (open) {
                HorizontalScrollView hs = new HorizontalScrollView(app);
                hs.setBackground(t.rounded(t.sunken, t.line, ShellTheme.RADIUS_CHIP));
                TextView raw = new TextView(app);
                raw.setText(preview.arguments);
                raw.setTypeface(t.mono);
                raw.setTextSize(11.5f);
                raw.setTextColor(t.fg2);
                raw.setPadding(t.dp(10), t.dp(8), t.dp(10), t.dp(8));
                raw.setTextIsSelectable(true);
                hs.addView(raw, new HorizontalScrollView.LayoutParams(-2, -2));
                LinearLayout.LayoutParams hsLp = new LinearLayout.LayoutParams(-1, -2);
                hsLp.topMargin = t.dp(6);
                argBox.addView(hs, hsLp);
            }
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(-1, -2);
            aLp.setMargins(t.dp(14), 0, t.dp(14), t.dp(12));
            card.addView(argBox, aLp);
        }

        card.addView(ShellViews.hairline(app, t, 0));

        // Footer: local expiry timer + Deny + Approve
        LinearLayout footer = ShellViews.horizontal(app);
        footer.setPadding(t.dp(14), t.dp(11), t.dp(14), t.dp(11));
        footer.setBackgroundColor(ShellTheme.alpha(t.sunken, 0.85f));

        TextView expiryView = ShellViews.text(app, t, string(R.string.assistant_waiting_for_you), 12f, t.fg4, t.monoMedium);
        footer.addView(expiryView, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout denyBtn = ShellViews.outlineButton(app, t, string(R.string.assistant_deny), "close", t.fg, () -> {
            if (!state.running && !state.deciding) state.stream.decide(app.api, state, false);
        });
        denyBtn.setMinimumHeight(t.dp(38));
        denyBtn.setPaddingRelative(t.dp(13), t.dp(7), t.dp(13), t.dp(7));
        denyBtn.setEnabled(!busy);
        denyBtn.setAlpha(busy ? 0.5f : 1f);
        footer.addView(denyBtn, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout approveBtn = ShellViews.inkButton(app, t, string(R.string.assistant_approve), "check", () -> {
            if (!state.running && !state.deciding) state.stream.decide(app.api, state, true);
        });
        approveBtn.setMinimumHeight(t.dp(38));
        approveBtn.setPaddingRelative(t.dp(14), t.dp(7), t.dp(14), t.dp(7));
        approveBtn.setEnabled(!busy && !initiallyExpired);
        approveBtn.setAlpha((busy || initiallyExpired) ? 0.45f : 1f);
        LinearLayout.LayoutParams apLp = new LinearLayout.LayoutParams(-2, -2);
        apLp.setMarginStart(t.dp(8));
        footer.addView(approveBtn, apLp);

        card.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        // Tick expiry ONLY inside this small TextView (AGENTS.md clock rule)
        if (approval.expiresAt != null) {
            final Runnable[] tickRef = new Runnable[1];
            tickRef[0] = () -> {
                long secs = Duration.between(Instant.now(), approval.expiresAt).getSeconds();
                if (secs <= 0) {
                    expiryView.setText(string(R.string.label_expired));
                    expiryView.setTextColor(t.fg4);
                    approveBtn.setEnabled(false);
                    approveBtn.setAlpha(0.45f);
                    cardBlob.setState(OllieBlobView.State.MUTED);
                } else {
                    expiryView.setText(String.format(Locale.US, "%d:%02d", secs / 60L, secs % 60L));
                    expiryView.setTextColor(secs < 120L ? t.toneText(ShellTheme.Tone.AMBER) : t.fg4);
                    expiryView.postDelayed(tickRef[0], 1000L);
                }
            };
            expiryView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { tickRef[0].run(); }
                @Override public void onViewDetachedFromWindow(View v) { v.removeCallbacks(tickRef[0]); }
            });
        }

        return card;
    }

    private View buildApprovalBadge(String label, String customIcon, ShellTheme.Tone tone) {
        LinearLayout pill = ShellViews.horizontal(app);
        pill.setPaddingRelative(t.dp(7), t.dp(3), t.dp(7), t.dp(3));
        pill.setBackground(t.rounded(t.soft(tone), t.toneLine(tone), ShellTheme.RADIUS_PILL));
        ImageView iv = customIconView(customIcon, t.toneText(tone), 11);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(11), t.dp(11));
        iLp.setMarginEnd(t.dp(4));
        pill.addView(iv, iLp);
        pill.addView(ShellViews.singleLine(app, t, label, 11.5f, t.toneText(tone), t.medium));
        return pill;
    }

    private View buildChangeRow(AssistantState.PreviewChange change) {
        boolean isLong = change.from.length() > 60 || change.to.length() > 60
                || change.from.contains("\n") || change.to.contains("\n");
        if (isLong) {
            LinearLayout col = ShellViews.vertical(app);
            col.setPadding(t.dp(12), t.dp(9), t.dp(12), t.dp(9));
            col.addView(ShellViews.singleLine(app, t, change.field, 12.5f, t.fg3, t.medium));
            if (!change.from.isEmpty()) {
                col.addView(diffBlock(change.from, ShellTheme.Tone.RED, true), marginTop(6));
            }
            col.addView(diffBlock(change.to.isEmpty() ? string(R.string.assistant_none) : change.to,
                    ShellTheme.Tone.GREEN, false), marginTop(6));
            return col;
        }
        LinearLayout row = ShellViews.horizontal(app);
        row.setGravity(Gravity.TOP);
        row.setPadding(t.dp(12), t.dp(9), t.dp(12), t.dp(9));
        TextView field = ShellViews.singleLine(app, t, change.field, 12.5f, t.fg3, t.regular);
        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(t.dp(78), -2);
        fLp.topMargin = t.dp(3);
        fLp.setMarginEnd(t.dp(8));
        row.addView(field, fLp);

        ShellViews.FlowLayout vals = new ShellViews.FlowLayout(app, t.dp(5), t.dp(5));
        if (!change.from.isEmpty()) {
            vals.addView(diffPill(change.from, ShellTheme.Tone.RED, true));
            ImageView arrow = customIconView("arrow_right", t.fg4, 12);
            arrow.setPadding(0, t.dp(5), 0, 0);
            vals.addView(arrow);
        }
        vals.addView(diffPill(change.to.isEmpty() ? string(R.string.assistant_none) : change.to,
                ShellTheme.Tone.GREEN, false));
        row.addView(vals, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private TextView diffPill(String text, ShellTheme.Tone tone, boolean struck) {
        TextView tv = ShellViews.text(app, t, text, 13f, t.toneText(tone), struck ? t.regular : t.medium);
        if (struck) tv.setPaintFlags(tv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPaddingRelative(t.dp(7), t.dp(2), t.dp(7), t.dp(2));
        tv.setBackground(t.rounded(t.soft(tone), Color.TRANSPARENT, ShellTheme.RADIUS_PILL));
        return tv;
    }

    private TextView diffBlock(String text, ShellTheme.Tone tone, boolean struck) {
        TextView tv = ShellViews.text(app, t, text, 11.5f, t.toneText(tone), t.mono);
        if (struck) tv.setPaintFlags(tv.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        tv.setPadding(t.dp(8), t.dp(7), t.dp(8), t.dp(7));
        tv.setBackground(t.rounded(t.soft(tone), Color.TRANSPARENT, ShellTheme.RADIUS_CHIP));
        return tv;
    }

    private View buildDecisionRow(AssistantState.Decision decision, boolean pending) {
        boolean approved = decision.approved;
        LinearLayout row = ShellViews.horizontal(app);
        row.setPadding(t.dp(12), t.dp(9), t.dp(12), t.dp(9));
        row.setBackground(t.rounded(
                approved ? t.soft(ShellTheme.Tone.GREEN) : t.sunken,
                approved ? t.toneLine(ShellTheme.Tone.GREEN) : t.line,
                ShellTheme.RADIUS_CONTROL));

        if (pending) {
            ProgressBar pb = new ProgressBar(app, null, android.R.attr.progressBarStyleSmall);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(t.dp(20), t.dp(20));
            pLp.setMarginEnd(t.dp(10));
            row.addView(pb, pLp);
        } else {
            FrameLayout badge = new FrameLayout(app);
            badge.setBackground(t.rounded(approved ? t.solid(ShellTheme.Tone.GREEN) : t.active, Color.TRANSPARENT, 10));
            badge.addView(ShellViews.glyph(app, t, approved ? "check" : "close", approved ? Color.WHITE : t.fg3, 11),
                    new FrameLayout.LayoutParams(t.dp(11), t.dp(11), Gravity.CENTER));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(t.dp(20), t.dp(20));
            bLp.setMarginEnd(t.dp(10));
            row.addView(badge, bLp);
        }

        LinearLayout copy = ShellViews.vertical(app);
        String heading = pending
                ? string(approved ? R.string.assistant_approving : R.string.assistant_declining)
                : string(approved ? R.string.assistant_you_approved : R.string.assistant_you_declined);
        copy.addView(ShellViews.singleLine(app, t, heading, 12.5f,
                approved && !pending ? t.toneText(ShellTheme.Tone.GREEN) : t.fg2, t.medium));
        if (!decision.approval.preview.title.isEmpty()) {
            TextView sub = ShellViews.singleLine(app, t, decision.approval.preview.title, 12.5f, t.fg3, t.regular);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, -2);
            sLp.topMargin = t.dp(1);
            copy.addView(sub, sLp);
        }
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));
        return row;
    }

    private View buildErrorCard(String message) {
        LinearLayout card = ShellViews.horizontal(app);
        card.setGravity(Gravity.TOP);
        card.setPadding(t.dp(13), t.dp(12), t.dp(13), t.dp(12));
        card.setBackground(t.rounded(t.soft(ShellTheme.Tone.RED), t.toneLine(ShellTheme.Tone.RED), ShellTheme.RADIUS_CARD));

        ImageView icon = ShellViews.glyph(app, t, "alert", t.solid(ShellTheme.Tone.RED), 18);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(18), t.dp(18));
        iLp.topMargin = t.dp(1);
        iLp.setMarginEnd(t.dp(10));
        card.addView(icon, iLp);

        LinearLayout col = ShellViews.vertical(app);
        col.addView(ShellViews.text(app, t, string(R.string.assistant_could_not_finish, state.assistantName),
                14.5f, t.fg, t.semibold));
        TextView msg = ShellViews.text(app, t, message, 13.5f, t.fg2, t.regular);
        msg.setLineSpacing(t.dp(2), 1f);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(-1, -2);
        mLp.topMargin = t.dp(3);
        col.addView(msg, mLp);

        LinearLayout retryBtn = ShellViews.outlineButton(app, t, string(R.string.assistant_try_again), "refresh", t.fg, () -> {
            state.stream.retry(app.api, state, null);
        });
        retryBtn.setMinimumHeight(t.dp(34));
        retryBtn.setPaddingRelative(t.dp(12), t.dp(6), t.dp(12), t.dp(6));
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, -2);
        rLp.topMargin = t.dp(9);
        col.addView(retryBtn, rLp);

        card.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        return card;
    }

    private View buildAnswerActions(String answer) {
        LinearLayout row = ShellViews.horizontal(app);
        ImageButton copyBtn = new ImageButton(app);
        copyBtn.setImageDrawable(new OllieBlobView.Icon("copy", t.fg4, t.dp(15)));
        copyBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 8));
        copyBtn.setContentDescription(string(R.string.assistant_copy_answer));
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(state.assistantName, answer));
            copyBtn.setImageDrawable(new UiIcon("check", t.toneText(ShellTheme.Tone.GREEN), t.dp(15)));
            ShellViews.showToast(app, string(R.string.assistant_copied), "success", null, null, 72);
            copyBtn.postDelayed(() -> copyBtn.setImageDrawable(new OllieBlobView.Icon("copy", t.fg4, t.dp(15))), 1600L);
        });
        row.addView(copyBtn, new LinearLayout.LayoutParams(t.dp(32), t.dp(28)));

        ImageButton shareBtn = new ImageButton(app);
        shareBtn.setImageDrawable(new OllieBlobView.Icon("share", t.fg4, t.dp(15)));
        shareBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 8));
        shareBtn.setContentDescription(string(R.string.assistant_share_answer));
        shareBtn.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, answer);
            app.startActivity(Intent.createChooser(share, string(R.string.assistant_share_answer)));
        });
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(t.dp(32), t.dp(28));
        sLp.setMarginStart(t.dp(4));
        row.addView(shareBtn, sLp);
        return row;
    }

    // -------------------------------------------------------------------------
    // Live Streaming Fast-Path & Scroll Management
    // -------------------------------------------------------------------------

    private boolean isLastLiveTextBlock(AssistantState.Block target) {
        if (!state.running || state.turns.isEmpty()) return false;
        AssistantState.Turn last = state.turns.get(state.turns.size() - 1);
        if (last.user || last.blocks.isEmpty()) return false;
        return last.blocks.get(last.blocks.size() - 1) == target;
    }

    private void scheduleLiveTextUpdate() {
        if (deltaUpdateScheduled) return;
        deltaUpdateScheduled = true;
        main.postDelayed(() -> {
            deltaUpdateScheduled = false;
            if (inHistory || liveTextHost == null || liveTextBlock == null) return;
            liveTextHost.removeAllViews();
            liveTextHost.addView(AssistantMarkdown.render(app, t, liveTextBlock.text, 15.5f, t.fg, state.running, linkHandler),
                    new LinearLayout.LayoutParams(-1, -2));
            if (atBottom) scrollToBottom(false);
        }, 45L);
    }

    private void updateAtBottomFlag() {
        if (chatScroll == null || chatScroll.getChildCount() == 0) return;
        View child = chatScroll.getChildAt(0);
        int maxScroll = Math.max(0, child.getHeight() - chatScroll.getHeight());
        atBottom = maxScroll <= t.dp(16) || chatScroll.getScrollY() >= maxScroll - t.dp(72);
        if (jumpBottomButton != null) {
            boolean show = !atBottom && !state.turns.isEmpty() && state.availability == AssistantState.Availability.AVAILABLE;
            jumpBottomButton.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    private void scrollToBottom(boolean smooth) {
        if (chatScroll == null) return;
        atBottom = true;
        if (jumpBottomButton != null) jumpBottomButton.setVisibility(View.GONE);
        chatScroll.post(() -> {
            if (chatScroll == null || chatScroll.getChildCount() == 0) return;
            int target = Math.max(0, chatScroll.getChildAt(0).getHeight() - chatScroll.getHeight());
            if (smooth && !ShellTheme.reduceMotion(app)) chatScroll.smoothScrollTo(0, target);
            else chatScroll.scrollTo(0, target);
        });
    }

    // -------------------------------------------------------------------------
    // History Sub-View (ios/Opendesk/Features/Assistant/AssistantHistoryView.swift)
    // -------------------------------------------------------------------------

    private void buildHistoryView() {
        headerHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = ShellViews.horizontal(app);
        bar.setPaddingRelative(t.dp(12), t.dp(8), t.dp(12), t.dp(8));

        ImageButton backBtn = iconBtn(new UiIcon("back", t.fg, t.dp(19)), string(R.string.ui_back), () -> {
            inHistory = false;
            historyQuery = "";
            renderActiveView();
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        bLp.setMarginEnd(t.dp(10));
        bar.addView(backBtn, bLp);

        TextView title = ShellViews.singleLine(app, t, string(R.string.ui_conversations), 18f, t.fg, t.semibold);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageButton refreshBtn = iconBtn(new UiIcon("refresh", t.fg, t.dp(18)),
                string(R.string.ui_refresh), () -> loadHistory(true));
        bar.addView(refreshBtn, new LinearLayout.LayoutParams(t.dp(40), t.dp(40)));

        ImageButton newBtn = iconBtn(new OllieBlobView.Icon("compose", t.fg, t.dp(18)),
                string(R.string.assistant_new_chat), this::startNewChat);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(t.dp(40), t.dp(40));
        nLp.setMarginStart(t.dp(6));
        bar.addView(newBtn, nLp);

        headerHost.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // Search box
        LinearLayout searchWrap = ShellViews.horizontal(app);
        searchWrap.setPaddingRelative(t.dp(12), 0, t.dp(8), 0);
        searchWrap.setMinimumHeight(t.dp(40));
        searchWrap.setBackground(t.rounded(t.hover, t.lineSoft, 12));
        ImageView searchIcon = ShellViews.glyph(app, t, "search", t.fg3, 15);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(t.dp(15), t.dp(15));
        siLp.setMarginEnd(t.dp(8));
        searchWrap.addView(searchIcon, siLp);

        EditText searchInput = new EditText(app);
        searchInput.setHint(string(R.string.assistant_search_conversations));
        searchInput.setText(historyQuery);
        searchInput.setTextColor(t.fg);
        searchInput.setHintTextColor(t.fg4);
        searchInput.setTextSize(14.5f);
        searchInput.setTypeface(t.regular);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setPadding(0, t.dp(8), 0, t.dp(8));
        searchWrap.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageButton clearBtn = new ImageButton(app);
        clearBtn.setImageDrawable(new UiIcon("close", t.fg3, t.dp(13)));
        clearBtn.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 14));
        clearBtn.setVisibility(historyQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clearBtn.setOnClickListener(v -> searchInput.setText(""));
        searchWrap.addView(clearBtn, new LinearLayout.LayoutParams(t.dp(28), t.dp(28)));

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                historyQuery = s.toString();
                clearBtn.setVisibility(historyQuery.isEmpty() ? View.GONE : View.VISIBLE);
                renderHistoryList();
            }
        });

        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
        swLp.setMargins(t.dp(16), 0, t.dp(16), t.dp(10));
        headerHost.addView(searchWrap, swLp);
        headerHost.addView(ShellViews.hairline(app, t, 0));

        // Scrollable list body
        ScrollView scroll = new ScrollView(app);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(t.surface);
        historyListHost = ShellViews.vertical(app);
        historyListHost.setPadding(0, t.dp(6), 0, t.dp(24));
        scroll.addView(historyListHost, new ScrollView.LayoutParams(-1, -2));
        screenHost.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        footerHost.setVisibility(View.GONE);
        renderHistoryList();
        loadHistory(false);
    }

    private void loadHistory(boolean force) {
        if (state.historyLoading) return;
        if (state.historyLoaded && !force) return;
        state.historyLoading = true;
        if (inHistory && !state.historyLoaded) renderHistoryList();

        app.load(() -> app.api.get("/v1/assistant/sessions?limit=50"), response -> {
            state.historyLoading = false;
            state.historyLoaded = true;
            state.historyError = null;
            state.history.clear();
            JSONArray data = response.optJSONArray("data");
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    AssistantState.Session sess = AssistantState.Session.fromJson(data.optJSONObject(i));
                    if (sess != null) state.history.add(sess);
                }
            }
            state.sortHistory();
            if (inHistory) renderHistoryList();
        }, error -> {
            state.historyLoading = false;
            state.historyError = AssistantStream.userMessage(error);
            if (inHistory) renderHistoryList();
        });
    }

    private void renderHistoryList() {
        if (historyListHost == null) return;
        historyListHost.removeAllViews();

        if (!state.historyLoaded && state.historyLoading) {
            historyListHost.addView(ShellViews.skeletonRows(app, t, 6), new LinearLayout.LayoutParams(-1, -2));
            return;
        }
        if (state.historyError != null && state.history.isEmpty()) {
            historyListHost.addView(ShellViews.emptyState(app, t, "alert",
                    string(R.string.assistant_history_load_failed),
                    state.historyError,
                    string(R.string.ui_retry),
                    () -> loadHistory(true)), new LinearLayout.LayoutParams(-1, -2));
            return;
        }

        List<AssistantState.SessionGroup> groups = state.groupedHistory(historyQuery);
        if (groups.isEmpty()) {
            if (historyQuery.trim().isEmpty()) {
                LinearLayout empty = ShellViews.vertical(app);
                empty.setGravity(Gravity.CENTER_HORIZONTAL);
                empty.setPadding(t.dp(28), t.dp(54), t.dp(28), t.dp(36));
                empty.addView(new OllieBlobView(app, t.dark, OllieBlobView.State.MUTED, true),
                        new LinearLayout.LayoutParams(t.dp(42), t.dp(42)));
                TextView title = ShellViews.text(app, t, string(R.string.ui_no_conversations_yet), 17f, t.fg, t.semibold);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
                tLp.topMargin = t.dp(14);
                empty.addView(title, tLp);
                TextView sub = ShellViews.text(app, t,
                        string(R.string.assistant_history_empty_sub, state.assistantName), 14f, t.fg3, t.regular);
                sub.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
                sLp.topMargin = t.dp(6);
                empty.addView(sub, sLp);
                LinearLayout cta = ShellViews.outlineButton(app, t, string(R.string.assistant_new_chat), null, t.fg, this::startNewChat);
                cta.setMinimumHeight(t.dp(38));
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
                cLp.topMargin = t.dp(16);
                empty.addView(cta, cLp);
                historyListHost.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            } else {
                historyListHost.addView(ShellViews.emptyState(app, t, "search",
                        string(R.string.assistant_no_matches),
                        string(R.string.assistant_no_matches_sub, historyQuery.trim()),
                        null, null), new LinearLayout.LayoutParams(-1, -2));
            }
            return;
        }

        String openId = state.session == null ? "" : state.session.id;
        for (int g = 0; g < groups.size(); g++) {
            AssistantState.SessionGroup group = groups.get(g);
            TextView heading = ShellViews.text(app, t, group.title, 12.5f, t.fg3, t.medium);
            heading.setPaddingRelative(t.dp(20), t.dp(g == 0 ? 10 : 18), t.dp(16), t.dp(6));
            historyListHost.addView(heading, new LinearLayout.LayoutParams(-1, -2));

            for (int i = 0; i < group.sessions.size(); i++) {
                AssistantState.Session sess = group.sessions.get(i);
                if (i > 0) ShellViews.addHairline(historyListHost, t, 54);
                boolean current = sess.id.equals(openId);
                historyListHost.addView(buildHistoryRow(sess, current), new LinearLayout.LayoutParams(-1, -2));
            }
        }
    }

    private View buildHistoryRow(AssistantState.Session sess, boolean current) {
        LinearLayout row = ShellViews.horizontal(app);
        row.setPaddingRelative(t.dp(20), t.dp(10), t.dp(8), t.dp(10));
        row.setMinimumHeight(t.dp(54));
        ShellViews.press(row, t, () -> {
            inHistory = false;
            historyQuery = "";
            renderActiveView();
            openSession(sess);
        });
        row.setOnLongClickListener(v -> {
            showSessionMenu(v, sess);
            return true;
        });

        ImageView icon = ShellViews.glyph(app, t, "chat",
                current ? t.toneText(ShellTheme.Tone.VIOLET) : t.fg4, 16);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(t.dp(22), t.dp(22));
        iLp.setMarginEnd(t.dp(12));
        row.addView(icon, iLp);

        LinearLayout copy = ShellViews.vertical(app);
        copy.addView(ShellViews.singleLine(app, t, sess.displayTitle(), 15f, t.fg, current ? t.semibold : t.medium));
        if (current) {
            TextView open = ShellViews.singleLine(app, t, string(R.string.assistant_open_now),
                    12f, t.toneText(ShellTheme.Tone.VIOLET), t.regular);
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(-1, -2);
            oLp.topMargin = t.dp(2);
            copy.addView(open, oLp);
        }
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        String stamp = AssistantState.relativeShort(sess.updatedAt.isEmpty() ? sess.createdAt : sess.updatedAt);
        if (!stamp.isEmpty()) {
            TextView time = ShellViews.singleLine(app, t, stamp, 12.5f, t.fg4, t.mono);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
            tLp.setMarginStart(t.dp(8));
            row.addView(time, tLp);
        }

        ImageButton more = new ImageButton(app);
        more.setImageDrawable(new UiIcon("more", t.fg3, t.dp(16)));
        more.setBackground(t.ripple(Color.TRANSPARENT, Color.TRANSPARENT, 18));
        more.setContentDescription(string(R.string.ui_conversation));
        more.setOnClickListener(v -> showSessionMenu(v, sess));
        row.addView(more, new LinearLayout.LayoutParams(t.dp(38), t.dp(38)));
        return row;
    }

    private void showSessionMenu(View anchor, AssistantState.Session sess) {
        PopupMenu menu = new PopupMenu(app, anchor, Gravity.END);
        menu.getMenu().add(0, 1, 0, string(R.string.assistant_rename));
        menu.getMenu().add(0, 2, 1, string(R.string.assistant_delete));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) promptRenameSession(sess);
            else if (item.getItemId() == 2) confirmDeleteSession(sess);
            return true;
        });
        menu.show();
    }

    private void promptRenameSession(AssistantState.Session sess) {
        EditText field = new EditText(app);
        field.setText(sess.title);
        field.setHint(string(R.string.ui_name));
        field.setSingleLine(true);
        field.setSelection(field.length());
        int pad = t.dp(20);
        FrameLayout wrap = new FrameLayout(app);
        wrap.setPadding(pad, t.dp(10), pad, t.dp(4));
        wrap.addView(field, new FrameLayout.LayoutParams(-1, -2));

        new AlertDialog.Builder(app)
                .setTitle(string(R.string.assistant_rename_title))
                .setView(wrap)
                .setNegativeButton(string(R.string.ui_cancel), null)
                .setPositiveButton(string(R.string.assistant_rename), (d, w) -> {
                    String nextTitle = field.getText().toString().trim();
                    if (nextTitle.isEmpty()) {
                        ShellViews.showToast(app, string(R.string.assistant_rename_empty), "error", null, null, 24);
                        return;
                    }
                    if (nextTitle.length() > 120) nextTitle = nextTitle.substring(0, 120);
                    String prevTitle = sess.title;
                    sess.title = nextTitle;
                    if (state.session != null && state.session.id.equals(sess.id)) state.session.title = nextTitle;
                    if (inHistory) renderHistoryList();

                    final String submitted = nextTitle;
                    app.load(() -> app.api.patch("/v1/assistant/sessions/" + enc(sess.id), data("title", submitted)),
                            updated -> {
                                AssistantState.Session fresh = AssistantState.Session.fromJson(updated);
                                if (fresh != null) {
                                    sess.title = fresh.title;
                                    if (state.session != null && state.session.id.equals(fresh.id)) state.session = fresh;
                                }
                                if (inHistory) renderHistoryList();
                                else updateHeaderState();
                            }, error -> {
                                sess.title = prevTitle;
                                if (state.session != null && state.session.id.equals(sess.id)) state.session.title = prevTitle;
                                if (inHistory) renderHistoryList();
                                ShellViews.showToast(app, AssistantStream.userMessage(error), "error", null, null, 24);
                            });
                }).show();
    }

    private void confirmDeleteSession(AssistantState.Session sess) {
        new AlertDialog.Builder(app)
                .setTitle(string(R.string.assistant_delete_title))
                .setMessage(string(R.string.assistant_delete_message))
                .setNegativeButton(string(R.string.ui_cancel), null)
                .setPositiveButton(string(R.string.assistant_delete), (d, w) -> {
                    int idx = state.history.indexOf(sess);
                    if (idx >= 0) state.history.remove(idx);
                    if (inHistory) renderHistoryList();

                    app.load(() -> app.api.delete("/v1/assistant/sessions/" + enc(sess.id)), ok -> {
                        if (state.session != null && state.session.id.equals(sess.id)) {
                            state.resetForNewChat();
                        }
                        if (inHistory) renderHistoryList();
                        else {
                            renderChatBody();
                            updateHeaderState();
                            updateComposerState();
                        }
                    }, error -> {
                        if (idx >= 0) state.history.add(Math.min(idx, state.history.size()), sess);
                        if (inHistory) renderHistoryList();
                        ShellViews.showToast(app, AssistantStream.userMessage(error), "error", null, null, 24);
                    });
                }).show();
    }

    // -------------------------------------------------------------------------
    // Conversation Actions
    // -------------------------------------------------------------------------

    private void startNewChat() {
        state.resetForNewChat();
        inHistory = false;
        historyQuery = "";
        renderActiveView();
        if (inputField != null) {
            inputField.requestFocus();
            InputMethodManager imm = (InputMethodManager) app.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(inputField, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void openSession(AssistantState.Session target) {
        if (target == null || target.id.isEmpty()) return;
        if (state.session != null && target.id.equals(state.session.id)
                && !state.turns.isEmpty() && state.loadError == null) {
            return;
        }
        state.cancelActiveStream();
        state.session = target;
        state.turns.clear();
        state.approval = null;
        state.outcome = AssistantState.Outcome.NONE;
        state.loadError = null;
        state.loading = true;
        atBottom = true;

        renderChatBody();
        updateHeaderState();
        updateComposerState();

        String targetId = target.id;
        app.load(() -> app.api.get("/v1/assistant/sessions/" + enc(targetId)), transcript -> {
            if (state.session == null || !targetId.equals(state.session.id)) return;
            state.loading = false;
            AssistantState.Session fresh = AssistantState.Session.fromJson(transcript.optJSONObject("session"));
            if (fresh != null) state.session = fresh;
            state.turns.clear();
            state.turns.addAll(AssistantState.turnsFromTranscript(transcript));
            state.approval = transcript.isNull("approval") ? null
                    : AssistantState.Approval.fromJson(transcript.optJSONObject("approval"));
            renderChatBody();
            updateHeaderState();
            updateComposerState();
            scrollToBottom(false);
        }, error -> {
            if (state.session == null || !targetId.equals(state.session.id)) return;
            state.loading = false;
            state.loadError = AssistantStream.userMessage(error);
            renderChatBody();
            updateHeaderState();
            updateComposerState();
        });
    }

    private void sendMessage(String prompt) {
        if (state.availability != AssistantState.Availability.AVAILABLE) return;
        if (state.running || state.loading || state.deciding) return;
        atBottom = true;
        updateSlashList();
        state.stream.send(app.api, state, prompt, null);
        scrollToBottom(true);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private ImageButton iconBtn(android.graphics.drawable.Drawable drawable, String desc, Runnable action) {
        ImageButton btn = new ImageButton(app);
        btn.setImageDrawable(drawable);
        btn.setScaleType(ImageView.ScaleType.CENTER);
        btn.setBackground(t.ripple(t.hover, t.lineSoft, 20));
        btn.setContentDescription(desc);
        btn.setTooltipText(desc);
        btn.setPadding(0, 0, 0, 0);
        btn.setOnClickListener(v -> action.run());
        return btn;
    }

    private ImageView promptIconView(String key, int color, int dp) {
        if ("flame".equals(key)) return customIconView("flame", color, dp);
        return ShellViews.glyph(app, t, key, color, dp);
    }

    private ImageView customIconView(String name, int color, int dp) {
        ImageView iv = new ImageView(app);
        iv.setImageDrawable(new OllieBlobView.Icon(name, color, t.dp(dp)));
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return iv;
    }

    private LinearLayout.LayoutParams marginTop(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = t.dp(dp);
        return lp;
    }

    private void hideKeyboard() {
        if (inputField == null) return;
        InputMethodManager imm = (InputMethodManager) app.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(inputField.getWindowToken(), 0);
    }

    private static int countLines(String s) {
        int lines = 1;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\n') lines++;
        }
        return lines;
    }
}
