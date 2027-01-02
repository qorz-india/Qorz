#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

flutter create --platforms=android --org com.qorz --project-name customer .

mkdir -p android/app/src/main/kotlin/in/qorz/customer
cp native/CustomerMainActivity.kt android/app/src/main/kotlin/in/qorz/customer/MainActivity.kt

if [[ ! -s native/google-services.json ]]; then
  echo 'Customer Firebase google-services.json is missing' >&2
  exit 1
fi
cp native/google-services.json android/app/google-services.json

python3 - <<'PY'
from pathlib import Path
import re

gradle = Path("android/app/build.gradle.kts")
s = gradle.read_text()

def replace_once(pattern: str, replacement: str, source: str, label: str) -> str:
    updated, count = re.subn(pattern, replacement, source, count=1, flags=re.MULTILINE)
    if count != 1:
        raise SystemExit(f"Cannot safely patch generated Android {label} (matches={count})")
    return updated

# flutter_local_notifications 23.x / AndroidX Core 1.19 require API 37.
s = replace_once(
    r"^(\s*)compileSdk\s*=\s*flutter\.compileSdkVersion\s*$",
    r"\1compileSdk = 37",
    s,
    "compileSdk",
)

# Enable Java API desugaring. Match the actual generated block by line,
# independent of indentation and without relying on escaped newline markers.
if "isCoreLibraryDesugaringEnabled" not in s:
    pattern = r"(?m)^(\s*)compileOptions\s*\{\s*$"
    match = re.search(pattern, s)
    if not match:
        raise SystemExit("Cannot locate generated Android compileOptions block")
    indent = match.group(1) + "    "
    insert_at = match.end()
    s = s[:insert_at] + "\n" + indent + "isCoreLibraryDesugaringEnabled = true" + s[insert_at:]

# Add required desugaring and native bridge dependencies to the existing
# dependencies block; do not create a second block.
required = [
    'coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")',
    'implementation("com.msg91.lib:sendotp:1.0.0")',
    'implementation("com.google.android.gms:play-services-auth-api-phone:18.2.0")',
    'implementation("com.squareup.okhttp3:okhttp:4.12.0")',
]
dep_match = re.search(r"(?m)^dependencies\s*\{\s*$", s)
if dep_match:
    insert_at = dep_match.end()
    additions = "".join("\n    " + item for item in required if item not in s)
    if additions:
        s = s[:insert_at] + additions + s[insert_at:]
else:
    s = s.rstrip() + "\n\ndependencies {\n" + "".join("    " + item + "\n" for item in required) + "}\n"

# Apply Google Services plugin once, after Flutter's app plugin.
plugin_line = '    id("com.google.gms.google-services") version "4.4.4"'
if "com.google.gms.google-services" not in s:
    marker = '    id("dev.flutter.flutter-gradle-plugin")'
    if marker not in s:
        raise SystemExit("Cannot locate generated Flutter Gradle plugin")
    s = s.replace(marker, marker + "\n" + plugin_line, 1)

# This APK is explicitly built for ARM64 devices. Filter plugin-provided
# native libraries too; Flutter's --target-platform alone can leave extra
# ABIs from plugins (for example MapLibre) inside the APK.
if "abiFilters.add(\"arm64-v8a\")" not in s:
    default_config = re.search(r"(?m)^(\s*)defaultConfig\s*\{\s*$", s)
    if not default_config:
        raise SystemExit("Cannot locate generated Android defaultConfig block")
    indent = default_config.group(1) + "    "
    s = s[:default_config.end()] + "\n" + indent + 'ndk { abiFilters.add("arm64-v8a") }' + s[default_config.end():]

# Flutter's ARM64 target flag does not filter prebuilt JNI libraries
# supplied by Android plugins. Exclude other ABI folders at APK packaging.
if "lib/x86_64/**" not in s:
    marker = "    buildTypes {"
    if marker not in s:
        raise SystemExit("Cannot locate generated Android buildTypes block")
    packaging = """    packaging {
        jniLibs {
            excludes += setOf(
                "lib/armeabi-v7a/**",
                "lib/x86/**",
                "lib/x86_64/**"
            )
        }
    }

"""
    s = s.replace(marker, packaging + marker, 1)

# Keep the app namespace stable and distinct from its application ID.
s = re.sub(r'(?m)^(\s*)namespace\s*=\s*"[^"]+"\s*$', r'\1namespace = "in.qorz.customer"', s, count=1)

# Enable optimized release builds without duplicating existing settings.
release_match = re.search(r"(?s)(buildTypes\s*\{.*?release\s*\{)", s)
if not release_match:
    raise SystemExit("Cannot safely locate generated release build configuration")
release_end = release_match.end()
tail = s[release_end:]
settings = []
if "isMinifyEnabled" not in tail.split("}", 1)[0]:
    settings.append("            isMinifyEnabled = true")
if "isShrinkResources" not in tail.split("}", 1)[0]:
    settings.append("            isShrinkResources = true")
if "proguardFiles(" not in tail.split("}", 1)[0]:
    settings.append('            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")')
if settings:
    s = s[:release_end] + "\n" + "\n".join(settings) + s[release_end:]

gradle.write_text(s)
Path("android/app/proguard-rules.pro").write_text("""# Preserve the native OTP bridge and its SDK integration.
-keep class in.qorz.customer.MainActivity { *; }
-keep class com.msg91.** { *; }
-keep class com.google.android.gms.auth.api.phone.** { *; }
""")

manifest = Path("android/app/src/main/AndroidManifest.xml")
xml = manifest.read_text().replace('android:label="customer"', 'android:label="QORZ"')
permissions = [
    "android.permission.INTERNET",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.POST_NOTIFICATIONS",
]
for permission in permissions:
    if f'android:name="{permission}"' not in xml:
        marker = "    <application"
        if marker not in xml:
            raise SystemExit("AndroidManifest.xml is missing the application element")
        xml = xml.replace(marker, f'    <uses-permission android:name="{permission}" />\n' + marker, 1)

meta = """        <meta-data
            android:name="com.google.firebase.messaging.default_notification_channel_id"
            android:value="qorz_customer_updates" />
"""
if "com.google.firebase.messaging.default_notification_channel_id" not in xml:
    marker = "    </application>"
    if marker not in xml:
        raise SystemExit("AndroidManifest.xml is missing the application closing element")
    xml = xml.replace(marker, meta + marker, 1)
manifest.write_text(xml)
PY

bash -n tooling/prepare_android.sh
