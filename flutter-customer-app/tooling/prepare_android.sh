#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
flutter create --platforms=android --org com.qorz --project-name customer .
mkdir -p android/app/src/main/kotlin/in/qorz/customer
cp native/CustomerMainActivity.kt android/app/src/main/kotlin/in/qorz/customer/MainActivity.kt
python3 - <<'PY'
from pathlib import Path
p = Path("android/app/build.gradle.kts")
s = p.read_text()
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
p.write_text(s)
p = Path("android/app/src/main/AndroidManifest.xml")
s = p.read_text().replace('android:label="customer"', 'android:label="QORZ"')
permission = '    <uses-permission android:name="android.permission.INTERNET" />\\n    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />\\n    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />\\n'
if "android.permission.INTERNET" not in s:
    marker = "    <application"
    if marker not in s:
        raise SystemExit("AndroidManifest.xml is missing the application element")
    s = s.replace(marker, permission + marker, 1)
p.write_text(s)
PY
