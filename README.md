# Old Phone Camera

A small Android app that turns a spare phone into a local camera preview. It uses
the phone's built-in Camera2 API and does not record, stream, or upload video.

## Open and run

1. Install Android Studio and an Android SDK (API 35), then open this folder in
   Android Studio.
2. Let Android Studio sync the Gradle project. Use JDK 17 or newer.
3. Connect an Android phone running Android 6.0 (API 23) or newer, enable USB
   debugging, and press **Run** in Android Studio.
4. On the phone, tap **Start viewing** and grant camera permission. Tap
   **Stop viewing** when finished.

The preview only runs while the app is in the foreground and while you have
explicitly started it. No video is saved or sent to another device.
```
```