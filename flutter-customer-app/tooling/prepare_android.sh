#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
flutter create --platforms=android --org com.qorz --project-name customer .
mkdir -p android/app/src/main/kotlin/in/qorz/customer
cp native/CustomerMainActivity.kt android/app/src/main/kotlin/in/qorz/customer/MainActivity.kt
if [[ ! -s native/google-services.json ]]; then echo 'Customer Firebase google-services.json is missing' >&2; exit 1; fi
mkdir -p android/app
cp native/google-services.json android/app/google-services.json
python3 - <<'PY'
from pathlib import Path
p = Path("android/app/build.gradle.kts")
s = p.read_text()
# flutter_local_notifications 23.x and AndroidX Core 1.19 require compileSdk 37.
import re
s, n = re.subn(r'compileSdk\\s*=\\s*flutter\\.compileSdkVersion', 'compileSdk = 37', s, count=1)
if n != 1:
    raise SystemExit('Cannot safely set generated Android compileSdk to 37')
# Enable Java 8+ API desugaring required by flutter_local_notifications.
if 'isCoreLibraryDesugaringEnabled' not in s:
    marker = '    compileOptions {\\n'
    if marker not in s:
        raise SystemExit('Cannot locate Android compileOptions block')
    s = s.replace(marker, marker + '        isCoreLibraryDesugaringEnabled = true\\n', 1)
if 'coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:' not in s:
    marker = 'dependencies {\\n'
    if marker not in s:
        raise SystemExit('Cannot locate Android dependencies block')
    s = s.replace(marker, marker + '    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")\\n', 1)
plugin = '    id("com.google.gms.google-services") version "4.4.4"\n'
if 'com.google.gms.google-services' not in s:
    marker = '    id("dev.flutter.flutter-gradle-plugin")\n'
    if marker not in s: raise SystemExit('Cannot locate generated Flutter Gradle plugin')
    s = s.replace(marker, marker + plugin, 1)
deps = """
dependencies {
    implementation("com.msg91.lib:sendotp:1.0.0")
    implementation("com.google.android.gms:play-services-auth-api-phone:18.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
"""
needle = "dependencies {"
if needle in s:
    s = s.replace(needle, needle + '\n    implementation("com.msg91.lib:sendotp:1.0.0")\n    implementation("com.google.android.gms:play-services-auth-api-phone:18.2.0")\n    implementation("com.squareup.okhttp3:okhttp:4.12.0")', 1)
else:
    s = s.rstrip() + "\n\n" + deps
s = s.replace('namespace = "com.qorz.customer"', 'namespace = "in.qorz.customer"')
release_marker = "buildTypes {"
if release_marker not in s or "release {" not in s:
    raise SystemExit("Cannot safely locate release build configuration")
s = s.replace("release {", "release {\n            isMinifyEnabled = true\n            isShrinkResources = true\n            proguardFiles(getDefaultProguardFile(\"proguard-android-optimize.txt\"), \"proguard-rules.pro\")", 1)
p.write_text(s)
Path("android/app/proguard-rules.pro").write_text("""# Preserve the native OTP bridge and its SDK integration.
-keep class in.qorz.customer.MainActivity { *; }
-keep class com.msg91.** { *; }
-keep class com.google.android.gms.auth.api.phone.** { *; }
""")
p = Path("android/app/src/main/AndroidManifest.xml")
s = p.read_text().replace('android:label="customer"', 'android:label="QORZ"')
permissions = [
    "android.permission.INTERNET",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.POST_NOTIFICATIONS",
]
for permission in permissions:
    if permission not in s:
        marker = "    <application"
        if marker not in s:
            raise SystemExit("AndroidManifest.xml is missing the application element")
        s = s.replace(marker, f'    <uses-permission android:name="{permission}" />\n' + marker, 1)
meta = '''        <meta-data
            android:name="com.google.firebase.messaging.default_notification_channel_id"
            android:value="qorz_customer_updates" />
'''
if 'com.google.firebase.messaging.default_notification_channel_id' not in s:
    marker = '    </application>'
    if marker not in s: raise SystemExit("AndroidManifest.xml is missing the application closing element")
    s = s.replace(marker, meta + marker, 1)
p.write_text(s)
PY
