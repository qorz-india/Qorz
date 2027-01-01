#!/usr/bin/env python3
"""Configure the generated Flutter Android project for QORZ Customer FCM."""

import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "flutter-customer"
ANDROID = APP / "android"
CONFIG_SOURCE = APP / "firebase" / "google-services.json"
CONFIG_TARGET = ANDROID / "app" / "google-services.json"

if not CONFIG_SOURCE.is_file():
    raise SystemExit(f"Missing Firebase config: {CONFIG_SOURCE}")

firebase = json.loads(CONFIG_SOURCE.read_text(encoding="utf-8"))
if firebase.get("project_info", {}).get("project_id") != "qorz-7e93f":
    raise SystemExit("Unexpected Firebase project in Customer google-services.json")
if not any(
    client.get("client_info", {}).get("android_client_info", {}).get("package_name")
    == "com.qorz.customer"
    for client in firebase.get("client", [])
):
    raise SystemExit("Customer package com.qorz.customer is missing from Firebase config")

settings_candidates = [ANDROID / "settings.gradle.kts", ANDROID / "settings.gradle"]
app_candidates = [ANDROID / "app" / "build.gradle.kts", ANDROID / "app" / "build.gradle"]
settings_path = next((p for p in settings_candidates if p.is_file()), None)
app_path = next((p for p in app_candidates if p.is_file()), None)
if settings_path is None or app_path is None:
    raise SystemExit("Flutter did not generate the expected Android Gradle files")

settings = settings_path.read_text(encoding="utf-8")
app_gradle = app_path.read_text(encoding="utf-8")
kotlin_dsl = settings_path.suffix == ".kts"

if "com.google.gms.google-services" not in settings:
    match = re.search(r"plugins\\s*\\{", settings)
    if not match:
        raise SystemExit("Could not find the plugin block in Android settings")
    declaration = (
        '    id("com.google.gms.google-services") version "4.4.4" apply false\\n'
        if kotlin_dsl
        else "    id 'com.google.gms.google-services' version '4.4.4' apply false\\n"
    )
    settings = settings[: match.end()] + "\\n" + declaration + settings[match.end() :]

if "com.google.gms.google-services" not in app_gradle:
    match = re.search(r"plugins\\s*\\{", app_gradle)
    if not match:
        raise SystemExit("Could not find the app Gradle plugin block")
    declaration = (
        '    id("com.google.gms.google-services")\\n'
        if kotlin_dsl
        else "    id 'com.google.gms.google-services'\\n"
    )
    app_gradle = app_gradle[: match.end()] + "\\n" + declaration + app_gradle[match.end() :]

if kotlin_dsl:
    app_gradle, count = re.subn(
        r"compileSdk\\s*=\\s*flutter\\.compileSdkVersion",
        "compileSdk = 37",
        app_gradle,
        count=1,
    )
else:
    app_gradle, count = re.subn(
        r"compileSdk\\s+flutter\\.compileSdkVersion",
        "compileSdk 37",
        app_gradle,
        count=1,
    )
if count != 1:
    raise SystemExit("Could not set Customer Android compileSdk to 37")

compile_options = re.search(r"compileOptions\\s*\\{([^}]*)\\}", app_gradle, re.S)
if not compile_options:
    raise SystemExit("Could not find Android compileOptions block")
if "CoreLibraryDesugaringEnabled" not in compile_options.group(1) and "coreLibraryDesugaringEnabled" not in compile_options.group(1):
    flag = "isCoreLibraryDesugaringEnabled = true" if kotlin_dsl else "coreLibraryDesugaringEnabled true"
    replacement = "compileOptions {\\n" + compile_options.group(1) + "    " + flag + "\\n}"
    app_gradle = app_gradle[: compile_options.start()] + replacement + app_gradle[compile_options.end() :]

dependencies = re.search(r"dependencies\\s*\\{", app_gradle)
if not dependencies:
    raise SystemExit("Could not find Android app dependencies block")
if "desugar_jdk_libs" not in app_gradle:
    dependency = (
        '    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")\\n'
        if kotlin_dsl
        else "    coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs:2.1.5'\\n"
    )
    app_gradle = app_gradle[: dependencies.end()] + "\\n" + dependency + app_gradle[dependencies.end() :]

settings_path.write_text(settings, encoding="utf-8")
app_path.write_text(app_gradle, encoding="utf-8")

manifest_path = ANDROID / "app" / "src" / "main" / "AndroidManifest.xml"
manifest = manifest_path.read_text(encoding="utf-8")
if "android.permission.POST_NOTIFICATIONS" not in manifest:
    manifest = re.sub(
        r"(<manifest[^>]*>)",
        r'\\1\\n    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />',
        manifest,
        count=1,
    )
if "com.google.firebase.messaging.default_notification_channel_id" not in manifest:
    manifest = re.sub(
        r"(<application\\b[^>]*>)",
        r'\\1\\n        <meta-data android:name="com.google.firebase.messaging.default_notification_channel_id" android:value="qorz_booking_updates" />',
        manifest,
        count=1,
    )
manifest_path.write_text(manifest, encoding="utf-8")

CONFIG_TARGET.parent.mkdir(parents=True, exist_ok=True)
shutil.copyfile(CONFIG_SOURCE, CONFIG_TARGET)
print("Configured Firebase Messaging for com.qorz.customer (project qorz-7e93f).")
