package com.heykefu.app;

import android.app.Application;

import java.io.IOException;

public final class HeyKefuApplication extends Application {
    private NativeApi api;
    private AndroidPush push;

    @Override public void onCreate() {
        super.onCreate();
        AndroidStrings.initialize(this);
        push = new AndroidPush(this);
        push.restore();
    }

    synchronized NativeApi api() throws IOException {
        if (api == null) api = new NativeApi(this);
        return api;
    }

    AndroidPush push() { return push; }
}
