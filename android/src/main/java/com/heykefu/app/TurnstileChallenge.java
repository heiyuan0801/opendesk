package com.heykefu.app;

import android.app.AlertDialog;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONException;
import org.json.JSONTokener;

import java.util.function.Consumer;

final class TurnstileChallenge {
    private static final String PATH = "/v1/auth/android/turnstile";
    private static final String READ_TOKEN = "window.androidTurnstileToken || ''";
    private static final long TIMEOUT_MS = 2 * 60 * 1000;
    private static final long POLL_MS = 300;

    private final MainActivity app;
    private final Handler timer = new Handler(Looper.getMainLooper());
    private AlertDialog dialog;
    private WebView web;

    TurnstileChallenge(MainActivity app) {
        this.app = app;
    }

    boolean isOpen() {
        return dialog != null;
    }

    void show(String action, Consumer<String> complete) {
        if (isOpen()) return;
        String url = Uri.parse(app.api.origin() + PATH).buildUpon().appendQueryParameter("action", action).toString();
        WebView challengeView;
        try {
            challengeView = new WebView(app);
        } catch (RuntimeException e) {
            app.message(app.getString(R.string.auth_check_failed));
            return;
        }
        web = challengeView;
        challengeView.setMinimumHeight((int) (160 * app.getResources().getDisplayMetrics().density));
        WebSettings settings = challengeView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(challengeView, true);
        challengeView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame() || url.equals(request.getUrl().toString())) return false;
                timer.post(() -> fail(view));
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail(view);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame()) fail(view);
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                fail(view);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                fail(view);
                return true;
            }
        });

        dialog = new AlertDialog.Builder(app)
            .setTitle(R.string.auth_check)
            .setView(challengeView)
            .setNegativeButton(android.R.string.cancel, (ignored, which) -> close())
            .create();
        dialog.setOnDismissListener(ignored -> {
            if (web == challengeView) close();
        });
        dialog.show();
        challengeView.loadUrl(url);
        long deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS;
        timer.postDelayed(() -> poll(challengeView, url, deadline, complete), POLL_MS);
    }

    private void poll(WebView view, String url, long deadline, Consumer<String> complete) {
        if (web != view) return;
        if (SystemClock.elapsedRealtime() >= deadline) {
            fail(view);
        } else if (url.equals(view.getUrl())) {
            // No JavaScript interface is exposed. Only the fixed value set by the
            // server's first-party challenge document is read from the trusted URL.
            view.evaluateJavascript(READ_TOKEN, result -> {
                if (web != view) return;
                String token = url.equals(view.getUrl()) ? readToken(result) : null;
                if (token != null) {
                    close();
                    complete.accept(token);
                } else {
                    timer.postDelayed(() -> poll(view, url, deadline, complete), POLL_MS);
                }
            });
        } else {
            timer.postDelayed(() -> poll(view, url, deadline, complete), POLL_MS);
        }
    }

    private static String readToken(String result) {
        if (result == null) return null;
        try {
            Object value = new JSONTokener(result).nextValue();
            if (value instanceof String token && !token.isEmpty() && token.length() <= 4096) return token;
        } catch (JSONException ignored) {
            // The first-party challenge page sets a string when verification finishes.
        }
        return null;
    }

    private void fail(WebView view) {
        if (web != view) return;
        close();
        app.message(app.getString(R.string.auth_check_failed));
    }

    void close() {
        if (dialog == null) return;
        AlertDialog previous = dialog;
        WebView previousView = web;
        dialog = null;
        web = null;
        timer.removeCallbacksAndMessages(null);
        previous.dismiss();
        if (previousView.getParent() instanceof ViewGroup parent) parent.removeView(previousView);
        previousView.destroy();
    }
}
