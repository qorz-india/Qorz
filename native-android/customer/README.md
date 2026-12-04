# YREL Customer — Native Android (foundation)

Standalone Kotlin/Jetpack Compose application. It is isolated from the current Next.js/Capacitor customer app.

- Application ID: `com.yrel.app`
- Min SDK: 26 (Android 8.0)
- Compile/target SDK: 35
- YREL theme: orange `#FF6B00`, cream `#FFF8F0`

Open this directory in Android Studio with JDK 17 and Android SDK 35. The current screen is only a native shell, not a production booking app.

Before login implementation, confirm the active customer OTP flow and session exchange contract. Do not embed Supabase service-role keys or OTP provider secrets. Reuse the existing Supabase project and guarded booking lifecycle; do not create a second database or mutate protected booking fields directly.

Do not replace or publish over the current Customer WebView app.
