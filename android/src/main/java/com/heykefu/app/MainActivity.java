package com.heykefu.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final Uri WORKSPACE = Uri.parse("https://heykefu.com/app/");
    private static final String CUSTOM_TAB_SESSION = "android.support.customtabs.extra.SESSION";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent browser = new Intent(Intent.ACTION_VIEW, WORKSPACE);
        browser.addCategory(Intent.CATEGORY_BROWSABLE);
        // Ask the browser for a Custom Tab without requiring a bound session.
        Bundle customTab = new Bundle();
        customTab.putBinder(CUSTOM_TAB_SESSION, null);
        browser.putExtras(customTab);

        try {
            startActivity(browser);
            finish();
        } catch (ActivityNotFoundException noBrowser) {
            TextView message = new TextView(this);
            int padding = Math.round(24 * getResources().getDisplayMetrics().density);
            message.setPadding(padding, padding, padding, padding);
            message.setGravity(Gravity.CENTER);
            message.setText(R.string.browser_missing);
            setContentView(message);
        }
    }
}
