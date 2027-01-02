plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.gms.google-services")
}

android {
    namespace = "in.qorz.hero"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qorz.hero"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        // Supabase publishable keys are intended for public clients; RLS and the
        // Hero JWT enforce all data access. Never embed a service-role key here.
        buildConfigField("String", "SUPABASE_URL", "\"https://wuoxlqhjguyvbehfhlot.supabase.co\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // ARM64-only release excludes unused x86 and 32-bit native libraries.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // AGP 8.7.3 bundled lifecycle lint detector is binary-incompatible with
    // Kotlin 2.2.21 UAST (KaCallableMemberCall). Disable only that crashing
    // detector; keep the remaining release lint analysis enabled.
    lint {
        disable += "NullSafeMutableLiveData"
    }
}

// Keep source raster resources byte-for-byte unchanged. Do not recompress,
// resize, or convert app artwork during the Android build.

dependencies {
    // Use the documented Kotlin 2.2.21 + Supabase 3.5.0 + Ktor 3.0.3 compatibility set.
    implementation(platform("io.github.jan-tennert.supabase:bom:3.5.0"))
    implementation("io.github.jan-tennert.supabase:realtime-kt")
    implementation("io.ktor:ktor-client-android:3.0.3")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.android.gms:play-services-auth-api-phone:18.2.0")
    implementation("com.msg91.lib:sendotp:1.0.0")
    implementation("com.cashfree.pg:api:2.4.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}


// Supabase Auth currently resolves androidx.browser 1.9.0 transitively,
// which requires AGP 8.9.1 / compileSdk 36. Keep the existing stable
// AGP 8.7.3 + compileSdk 35 toolchain compatible without changing targetSdk.
configurations.configureEach {
    resolutionStrategy.force("androidx.browser:browser:1.8.0")
}
