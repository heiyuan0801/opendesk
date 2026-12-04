# HeyKefu for Android

HeyKefu is a native Android helpdesk client for `https://heykefu.com`. The
app uses the same workspace APIs as the iPhone client. It includes the ticket
inbox with search, native replies and internal notes, multiple photo, video
and file uploads, in-app media previews, saved replies, and one-tap incoming
message translation. Agents can choose a language and review an editable
reply translation before sending. Ollie streams replies and shows conversation
history and approval cards. The app also includes contacts, the knowledge base,
wiki, reports, Collab mail, a channel directory, and
account and workspace switching. Sign-in uses an encrypted session stored on the device. Android
notifications arrive through Firebase while the phone has background push set
up. Otherwise the realtime connection delivers alerts while the app is open.
The server must include the Android auth endpoints and migration
`000802_android_sessions` before this version can sign in.

The Android app follows the device language and uses English as the fallback.
It ships the same languages as the public site: English, Simplified Chinese,
Spanish, French, German, Portuguese, Japanese, and Korean. Native Android
passkey registration and sign-in and some advanced workspace editing are
still pending. OAuth opens the configured provider in the system browser.

## Background notifications

Register the Android package in Firebase and enable the Firebase Cloud
Messaging API in that project's Google Cloud settings. Use
`com.heykefu.app` for release, `com.heykefu.app.debug` for the phone preview,
and `com.heykefu.app.debug.local` for an emulator build with a test port.
The server advertises the Firebase options for the package in the Android
`google-services.json` configured for that instance. If you restrict the
client API key by certificate, include the certificate of the APK you install.

Set `FCM_ANDROID_CONFIG_JSON` to the contents of `google-services.json` and
`FCM_SERVICE_ACCOUNT_JSON` to a service-account key from the same project. For
Docker, base64-encode each file without line breaks and set the two values
in the instance's `.env`. Keep the service-account JSON on the server. The
account needs permission to send FCM messages. Both the API and the worker
need the settings when deployed separately.

On the phone, go to Account → This phone and allow notifications. The phone
needs Google Play services and must have opened the app at least once after
installing. An Android system force-stop suspends delivery until the app
opens again. Message and ticket content are loaded through the signed-in app.

The APK runs on Android 8.0 and up. Build it with JDK 17 and Android SDK 36:

```sh
cd android
./gradlew assembleRelease
```

To test against a local instance from an Android emulator, run the API and its
same-origin gateway proxy on localhost, then build a separate debug app. Only
the debug build can use the emulator's host bridge over HTTP.

```sh
./gradlew assembleDebug -PheykefuTestPort=64007
adb install -r build/outputs/apk/debug/HeyKefuAndroid-debug.apk
```

Use Android SDK Build Tools to sign and verify the APK before installing it.
The release keystore and passwords belong outside the repository. Reuse the same
key for upgrades to installations of `com.heykefu.app`.

```sh
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/zipalign" -P 16 -f 4 build/outputs/apk/release/HeyKefuAndroid-release-unsigned.apk HeyKefu-aligned.apk
"$build_tools/apksigner" sign --ks "$HEYKEFU_ANDROID_KEYSTORE" --ks-key-alias heykefu --out HeyKefu-0.2.5-android.apk HeyKefu-aligned.apk
"$build_tools/apksigner" verify --verbose --print-certs HeyKefu-0.2.5-android.apk
```

The **HeyKefu mobile** GitHub Actions workflow checks the application ID and API
origin and builds the Android and iOS clients on `heykefu-mobile-v*` tags.
