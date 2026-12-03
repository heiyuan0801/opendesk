# HeyKefu for Android

The launcher opens `https://heykefu.com/app/` in an Android Custom Tab. Browsers
without Custom Tabs can open the same address in a regular tab. The browser owns
the workspace session and handles web sign-in. The app uses the existing
responsive workspace interface and needs a connection to the deployment.

The APK runs on Android 8.0 and up. Build it with JDK 17 and Android SDK 36:

```sh
cd android
./gradlew assembleRelease
```

Use Android SDK Build Tools to sign and verify the APK before installing it.
The release keystore and passwords belong outside the repository. Reuse the same
key for upgrades to installations of `com.heykefu.app`.

```sh
build_tools="$ANDROID_HOME/build-tools/36.0.0"
"$build_tools/zipalign" -P 16 -f 4 build/outputs/apk/release/HeyKefuAndroid-release-unsigned.apk HeyKefu-aligned.apk
"$build_tools/apksigner" sign --ks "$HEYKEFU_ANDROID_KEYSTORE" --ks-key-alias heykefu --out HeyKefu-0.1.0-android.apk HeyKefu-aligned.apk
"$build_tools/apksigner" verify --verbose --print-certs HeyKefu-0.1.0-android.apk
```
