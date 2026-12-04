package com.heykefu.app;

import static com.heykefu.app.AndroidStrings.string;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Bidirectional swipe row matching iOS InboxView.swipeActions:
 * - Trailing edge (left swipe in LTR, right in RTL): Solve/Reopen (full-swipe primary) + Snooze.
 * - Leading edge (right swipe in LTR, left in RTL): Assign to me (full-swipe primary) + Assign...,
 *   or Assign... (full-swipe primary) when already assigned to the current user.
 * Protects vertical scrolling, reveals on light swipe without accidental commit, expands primary
 * action on full-swipe threshold with haptic feedback, enforces single open row, supports RTL,
 * long-press menu, and Accessibility custom actions wired to the exact same callbacks.
 */
final class TicketSwipeRow extends FrameLayout {
    static final class SwipeCoordinator {
        private TicketSwipeRow openRow;

        void onRowDragStart(TicketSwipeRow row) {
            if (openRow != null && openRow != row) {
                openRow.close(true);
                openRow = null;
            }
        }

        void onRowOpened(TicketSwipeRow row) {
            if (openRow != null && openRow != row) openRow.close(true);
            openRow = row;
        }

        void onRowClosed(TicketSwipeRow row) {
            if (openRow == row) openRow = null;
        }

        boolean isOpen() {
            return openRow != null && openRow.isOpen();
        }

        boolean closeIfOpen() {
            if (openRow == null) return false;
            TicketSwipeRow target = openRow;
            openRow = null;
            target.close(true);
            return true;
        }

        void closeAllImmediate() {
            if (openRow != null) {
                TicketSwipeRow target = openRow;
                openRow = null;
                target.close(false);
            }
        }
    }

    interface Callbacks {
        void onTap();
        void onLongPress();
        void onSolveOrReopen();
        void onSnooze();
        void onTakeOrAssign();
        void onAssignPicker();
    }

    private static final int A11Y_SOLVE = 0x51010001;
    private static final int A11Y_SNOOZE = 0x51010002;
    private static final int A11Y_TAKE = 0x51010003;
    private static final int A11Y_ASSIGN = 0x51010004;
    private static final int A11Y_MENU = 0x51010005;

    private final ShellTheme theme;
    private final SwipeCoordinator coordinator;
    private final Callbacks callbacks;
    private final View foreground;
    private final FrameLayout leadingBg;
    private final FrameLayout trailingBg;
    private final LinearLayout leadingButtons;
    private final LinearLayout trailingButtons;
    private final View leadingPrimaryBtn;
    private final View leadingSecondaryBtn;
    private final View trailingPrimaryBtn;
    private final View trailingSecondaryBtn;
    private final boolean done;
    private final boolean assignedToMe;
    private final boolean snoozed;
    private final int actionWidthPx;
    private final int leadingRevealWidth;
    private final int trailingRevealWidth;
    private final int touchSlop;
    private final int minFlingVelocity;

    private boolean swipeEnabled;
    private boolean dragging;
    private boolean yieldedToVertical;
    private boolean crossedFullSwipe;
    private boolean longPressFired;
    private boolean touchingActionTray;
    private float downX;
    private float downY;
    private float startTx;
    private VelocityTracker velocityTracker;
    private ValueAnimator animator;

    private final Runnable longPressRunnable = this::triggerLongPress;

    private void triggerLongPress() {
        if (!swipeEnabled || dragging || longPressFired || Math.abs(foreground.getTranslationX()) > theme.dp(2)) return;
        longPressFired = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        callbacks.onLongPress();
    }

    TicketSwipeRow(Context context, ShellTheme theme, SwipeCoordinator coordinator,
                   View contentView, boolean swipeEnabled, boolean done,
                   boolean assignedToMe, boolean snoozed, Callbacks callbacks) {
        super(context);
        this.theme = theme;
        this.coordinator = coordinator;
        this.callbacks = callbacks;
        this.foreground = contentView;
        this.swipeEnabled = swipeEnabled;
        this.done = done;
        this.assignedToMe = assignedToMe;
        this.snoozed = snoozed;

        ViewConfiguration vc = ViewConfiguration.get(context);
        this.touchSlop = vc.getScaledTouchSlop();
        this.minFlingVelocity = vc.getScaledMinimumFlingVelocity();
        this.actionWidthPx = theme.dp(82);
        this.leadingRevealWidth = assignedToMe ? actionWidthPx : actionWidthPx * 2;
        this.trailingRevealWidth = actionWidthPx * 2;

        setClipChildren(true);
        setClipToPadding(true);

        // Leading tray (Start edge: Assign to me + Assign..., or Assign... when already mine)
        leadingBg = new FrameLayout(context);
        leadingBg.setVisibility(INVISIBLE);
        leadingButtons = new LinearLayout(context);
        leadingButtons.setOrientation(LinearLayout.HORIZONTAL);
        leadingButtons.setGravity(Gravity.CENTER_VERTICAL);

        int takeBg = theme.inverse;
        int takeFg = theme.inverseFg;
        int assignBg = theme.dark ? 0xFF4A4B52 : 0xFF6B6C72;
        if (assignedToMe) {
            leadingPrimaryBtn = actionButton(context, "team", string(R.string.swipe_assign), assignBg, Color.WHITE, () -> {
                close(true);
                callbacks.onAssignPicker();
            });
            leadingSecondaryBtn = null;
            leadingButtons.addView(leadingPrimaryBtn, new LinearLayout.LayoutParams(actionWidthPx, -1));
            leadingBg.setBackgroundColor(assignBg);
        } else {
            leadingPrimaryBtn = actionButton(context, "assign_me", string(R.string.swipe_assign_me), takeBg, takeFg, () -> {
                close(true);
                callbacks.onTakeOrAssign();
            });
            leadingSecondaryBtn = actionButton(context, "team", string(R.string.swipe_assign), assignBg, Color.WHITE, () -> {
                close(true);
                callbacks.onAssignPicker();
            });
            leadingButtons.addView(leadingPrimaryBtn, new LinearLayout.LayoutParams(actionWidthPx, -1));
            leadingButtons.addView(leadingSecondaryBtn, new LinearLayout.LayoutParams(actionWidthPx, -1));
            leadingBg.setBackgroundColor(takeBg);
        }
        leadingBg.addView(leadingButtons, new FrameLayout.LayoutParams(-2, -1, Gravity.START));
        addView(leadingBg, new FrameLayout.LayoutParams(-1, -1));

        // Trailing tray (End edge: Snooze + Solve/Reopen; Solve/Reopen sits at outer edge for full swipe)
        trailingBg = new FrameLayout(context);
        trailingBg.setVisibility(INVISIBLE);
        trailingButtons = new LinearLayout(context);
        trailingButtons.setOrientation(LinearLayout.HORIZONTAL);
        trailingButtons.setGravity(Gravity.CENTER_VERTICAL);

        int primaryBg = done ? theme.solid(ShellTheme.Tone.BLUE) : theme.solid(ShellTheme.Tone.GREEN);
        String primarySymbol = done ? "reopen" : "check";
        String primaryLabel = done ? string(R.string.swipe_reopen) : string(R.string.swipe_solve);
        int snoozeBg = theme.solid(ShellTheme.Tone.VIOLET);
        String snoozeLabel = snoozed ? string(R.string.swipe_unsnooze) : string(R.string.swipe_snooze);

        trailingSecondaryBtn = actionButton(context, "alarm", snoozeLabel, snoozeBg, Color.WHITE, () -> {
            close(true);
            callbacks.onSnooze();
        });
        trailingPrimaryBtn = actionButton(context, primarySymbol, primaryLabel, primaryBg, Color.WHITE, () -> {
            close(true);
            callbacks.onSolveOrReopen();
        });
        trailingButtons.addView(trailingSecondaryBtn, new LinearLayout.LayoutParams(actionWidthPx, -1));
        trailingButtons.addView(trailingPrimaryBtn, new LinearLayout.LayoutParams(actionWidthPx, -1));
        trailingBg.setBackgroundColor(primaryBg);
        trailingBg.addView(trailingButtons, new FrameLayout.LayoutParams(-2, -1, Gravity.END));
        addView(trailingBg, new FrameLayout.LayoutParams(-1, -1));

        // Foreground ticket row (opaque surface so background trays stay cleanly hidden)
        if (foreground.getBackground() == null) {
            foreground.setBackgroundColor(theme.surface);
        }
        foreground.setClickable(false);
        foreground.setFocusable(false);
        addView(foreground, new FrameLayout.LayoutParams(-1, -2));

        setFocusable(true);
        setClickable(true);
        installAccessibility();
    }

    private View actionButton(Context context, String symbol, String label, int bgColor, int fgColor, Runnable onClick) {
        LinearLayout btn = new LinearLayout(context);
        btn.setOrientation(LinearLayout.VERTICAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackgroundColor(bgColor);
        btn.setPadding(theme.dp(6), theme.dp(8), theme.dp(6), theme.dp(8));
        btn.setContentDescription(label);
        btn.setOnClickListener(v -> onClick.run());

        ImageView icon = ShellViews.glyph(context, theme, symbol, fgColor, 19);
        btn.addView(icon, new LinearLayout.LayoutParams(theme.dp(19), theme.dp(19)));

        TextView text = ShellViews.text(context, theme, label, 11.5f, fgColor, theme.semibold);
        text.setMaxLines(1);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = theme.dp(4);
        btn.addView(text, lp);
        return btn;
    }

    void setSwipeEnabled(boolean enabled) {
        this.swipeEnabled = enabled;
        if (!enabled) close(false);
    }

    boolean isOpen() {
        return Math.abs(foreground.getTranslationX()) > theme.dp(2);
    }

    void close(boolean animate) {
        removeCallbacks(longPressRunnable);
        coordinator.onRowClosed(this);
        if (animator != null) animator.cancel();
        if (!animate || ShellTheme.reduceMotion(getContext())) {
            applyTranslation(0f, false);
            return;
        }
        animateTo(0f, null);
    }

    private boolean isRtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** Positive translation = leading edge in LTR; negative = leading edge in RTL. */
    private boolean isLeadingDirection(float tx) {
        return isRtl() ? tx < 0f : tx > 0f;
    }

    private float fullSwipeThreshold(boolean leading) {
        int reveal = leading ? leadingRevealWidth : trailingRevealWidth;
        return Math.max(reveal + theme.dp(68), getWidth() * 0.56f);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!swipeEnabled) return false;
        // Let taps directly hit revealed background buttons without intercepting them
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float tx = foreground.getTranslationX();
            float x = ev.getX();
            touchingActionTray = isOpen() && (tx > 0 ? x < tx : x > getWidth() + tx);
        }
        if (touchingActionTray) return false;
        return handleGestureInterception(ev);
    }

    private boolean handleGestureInterception(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = ev.getX();
                downY = ev.getY();
                startTx = foreground.getTranslationX();
                dragging = false;
                yieldedToVertical = false;
                crossedFullSwipe = false;
                longPressFired = false;
                if (animator != null) animator.cancel();
                initVelocityTracker(ev);
                if (!isOpen()) {
                    postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (yieldedToVertical) return false;
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                    removeCallbacks(longPressRunnable);
                    dragging = true;
                    coordinator.onRowDragStart(this);
                    disallowParentIntercept(true);
                    return true;
                }
                if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                    removeCallbacks(longPressRunnable);
                    yieldedToVertical = true;
                    coordinator.closeIfOpen();
                    return false;
                }
                return false;
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable);
                recycleVelocityTracker();
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    @Override public boolean performClick() {
        super.performClick();
        if (!isOpen() && !coordinator.closeIfOpen()) {
            callbacks.onTap();
        } else if (isOpen()) {
            close(true);
        }
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        if (!swipeEnabled) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                performClick();
            }
            return true;
        }

        if (velocityTracker != null) velocityTracker.addMovement(ev);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = ev.getX();
                downY = ev.getY();
                startTx = foreground.getTranslationX();
                dragging = false;
                yieldedToVertical = false;
                crossedFullSwipe = false;
                longPressFired = false;
                if (animator != null) animator.cancel();
                initVelocityTracker(ev);
                if (!isOpen()) {
                    postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (yieldedToVertical) return false;
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!dragging) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                        removeCallbacks(longPressRunnable);
                        dragging = true;
                        coordinator.onRowDragStart(this);
                        disallowParentIntercept(true);
                    } else if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                        removeCallbacks(longPressRunnable);
                        yieldedToVertical = true;
                        coordinator.closeIfOpen();
                        return false;
                    } else {
                        return true;
                    }
                }
                float rawTx = startTx + dx;
                float maxDrag = Math.max(getWidth() * 0.85f, trailingRevealWidth + theme.dp(96));
                float clamped = Math.max(-maxDrag, Math.min(maxDrag, rawTx));
                boolean leading = isLeadingDirection(clamped);
                boolean full = Math.abs(clamped) >= fullSwipeThreshold(leading);
                if (full != crossedFullSwipe) {
                    crossedFullSwipe = full;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                applyTranslation(clamped, full);
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable);
                disallowParentIntercept(false);
                float vx = 0f;
                if (velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = velocityTracker.getXVelocity();
                }
                recycleVelocityTracker();

                if (longPressFired) {
                    longPressFired = false;
                    return true;
                }
                if (!dragging) {
                    performClick();
                    return true;
                }

                dragging = false;
                float tx = foreground.getTranslationX();
                if (Math.abs(tx) < theme.dp(8)) {
                    close(true);
                    return true;
                }

                boolean leading = isLeadingDirection(tx);
                float sign = tx > 0 ? 1f : -1f;
                int reveal = leading ? leadingRevealWidth : trailingRevealWidth;
                float fullThreshold = fullSwipeThreshold(leading);

                // Full swipe commits primary action (never triggered by a light reveal swipe!)
                if (Math.abs(tx) >= fullThreshold) {
                    performHapticFeedback(Build.VERSION.SDK_INT >= 30
                        ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
                    animateTo(0f, () -> {
                        coordinator.onRowClosed(this);
                        if (leading) {
                            if (assignedToMe) callbacks.onAssignPicker();
                            else callbacks.onTakeOrAssign();
                        } else {
                            callbacks.onSolveOrReopen();
                        }
                    });
                    return true;
                }

                // Light swipe or moderate fling reveals the action tray without committing
                boolean flingOpen = (vx * sign) > Math.max(minFlingVelocity * 4f, theme.dp(240));
                boolean flingClose = (vx * sign) < -Math.max(minFlingVelocity * 4f, theme.dp(240));
                if (!flingClose && (Math.abs(tx) >= reveal * 0.38f || (flingOpen && Math.abs(tx) >= theme.dp(28)))) {
                    float target = sign * reveal;
                    animateTo(target, () -> coordinator.onRowOpened(this));
                } else {
                    close(true);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable);
                disallowParentIntercept(false);
                recycleVelocityTracker();
                dragging = false;
                if (Math.abs(foreground.getTranslationX()) < theme.dp(20)) close(true);
                else {
                    float tx = foreground.getTranslationX();
                    boolean leading = isLeadingDirection(tx);
                    float sign = tx > 0 ? 1f : -1f;
                    int reveal = leading ? leadingRevealWidth : trailingRevealWidth;
                    if (Math.abs(tx) >= reveal * 0.5f) {
                        animateTo(sign * reveal, () -> coordinator.onRowOpened(this));
                    } else {
                        close(true);
                    }
                }
                return true;
            }
            default -> {
                return super.onTouchEvent(ev);
            }
        }
    }

    private void applyTranslation(float tx, boolean fullExpanded) {
        foreground.setTranslationX(tx);
        if (Math.abs(tx) < 0.5f) {
            leadingBg.setVisibility(INVISIBLE);
            trailingBg.setVisibility(INVISIBLE);
            if (leadingSecondaryBtn != null) leadingSecondaryBtn.setVisibility(VISIBLE);
            trailingSecondaryBtn.setVisibility(VISIBLE);
            return;
        }
        boolean leading = isLeadingDirection(tx);
        leadingBg.setVisibility(leading ? VISIBLE : INVISIBLE);
        trailingBg.setVisibility(leading ? INVISIBLE : VISIBLE);
        if (leading) {
            if (leadingSecondaryBtn != null) {
                leadingSecondaryBtn.setVisibility(fullExpanded ? GONE : VISIBLE);
            }
            float s = fullExpanded ? 1.06f : 1f;
            leadingPrimaryBtn.setScaleX(s);
            leadingPrimaryBtn.setScaleY(s);
        } else {
            trailingSecondaryBtn.setVisibility(fullExpanded ? GONE : VISIBLE);
            float s = fullExpanded ? 1.06f : 1f;
            trailingPrimaryBtn.setScaleX(s);
            trailingPrimaryBtn.setScaleY(s);
        }
    }

    private void animateTo(float targetTx, Runnable onEnd) {
        if (animator != null) animator.cancel();
        float start = foreground.getTranslationX();
        if (Math.abs(start - targetTx) < 0.5f || ShellTheme.reduceMotion(getContext())) {
            applyTranslation(targetTx, false);
            if (onEnd != null) onEnd.run();
            return;
        }
        animator = ValueAnimator.ofFloat(start, targetTx);
        animator.setDuration(200);
        animator.setInterpolator(new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(anim -> applyTranslation((float) anim.getAnimatedValue(), false));
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationCancel(android.animation.Animator a) { cancelled = true; }
            @Override public void onAnimationEnd(android.animation.Animator a) {
                if (!cancelled && onEnd != null) onEnd.run();
            }
        });
        animator.start();
    }

    private void disallowParentIntercept(boolean disallow) {
        ViewParent parent = getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(disallow);
    }

    private void initVelocityTracker(MotionEvent ev) {
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain();
        else velocityTracker.clear();
        velocityTracker.addMovement(ev);
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void installAccessibility() {
        setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                if (!swipeEnabled) return;
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        A11Y_SOLVE, done ? string(R.string.swipe_reopen) : string(R.string.swipe_solve)));
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        A11Y_SNOOZE, snoozed ? string(R.string.swipe_unsnooze) : string(R.string.swipe_snooze)));
                if (!assignedToMe) {
                    info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                            A11Y_TAKE, string(R.string.swipe_assign_me)));
                }
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        A11Y_ASSIGN, string(R.string.swipe_assign_ellipsis)));
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                        A11Y_MENU, string(R.string.swipe_ticket_actions)));
            }

            @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                if (swipeEnabled) {
                    if (action == A11Y_SOLVE) { callbacks.onSolveOrReopen(); return true; }
                    if (action == A11Y_SNOOZE) { callbacks.onSnooze(); return true; }
                    if (action == A11Y_TAKE) { callbacks.onTakeOrAssign(); return true; }
                    if (action == A11Y_ASSIGN) { callbacks.onAssignPicker(); return true; }
                    if (action == A11Y_MENU) { callbacks.onLongPress(); return true; }
                }
                return super.performAccessibilityAction(host, action, args);
            }
        });
    }
}
