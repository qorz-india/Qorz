plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "in.qorz.hero"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qorz.customer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "SUPABASE_URL", "\"https://wuoxlqhjguyvbehfhlot.supabase.co\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Build one universal APK for simple installation and testing on supported Android devices.
    // Produce architecture-specific APKs instead of bundling every native ABI into one oversized APK.
    // arm64-v8a is the primary modern Android target; armeabi-v7a preserves older 32-bit phone support.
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
}

// Customer-only launcher icon; Hero launcher resources are not used by the Customer manifest.
// Use the Customer icon uploaded in the repository's public folder.
// Generate the Android resource during the build so the original PNG remains unchanged.
val generateCustomerLauncherIcon by tasks.registering(Copy::class) {
    from(rootProject.file("../public/qorz_Customer_app_Icon.png"))
    into(layout.buildDirectory.dir("generated/res/customerIcon/mipmap-nodpi"))
    rename { "qorz_customer_native.png" }
}

// Copy only Customer booking artwork into this app's generated Android resources.
val generateCustomerServiceIcons by tasks.registering(Copy::class) {
    from(rootProject.file("../public")) {
        include("bookacab_icon_new.png", "bookadriver_icon_new.png", "cabrentals_new_icon.png")
    }
    from(rootProject.file("../public/images/home")) {
        include("reliable-bookings.jpg", "india-wide-locations.jpg")
        rename { it.replace("-", "_") }
    }
    from(rootProject.file("../public/qorz-assets")) {
        include("autorikshaw_right_side_cutout.png", "hatchback_car_rightside_cutout.png", "sedan_car_rightside_cutout.png", "ertiga_car_right_side_cutout.png", "crysta_car_rightside_cutout.png", "seat_sharing_icon_cutout.png", "man_profile_icon.png", "woman_profile_icon.png")
        rename {
            when(it) {
                "autorikshaw_right_side_cutout.png" -> "qorz_vehicle_auto.png"
                "hatchback_car_rightside_cutout.png" -> "qorz_vehicle_hatchback.png"
                "sedan_car_rightside_cutout.png" -> "qorz_vehicle_sedan.png"
                "ertiga_car_right_side_cutout.png" -> "qorz_vehicle_ertiga.png"
                "crysta_car_rightside_cutout.png" -> "qorz_vehicle_crysta.png"
                "man_profile_icon.png" -> "qorz_profile_male.png"
                "woman_profile_icon.png" -> "qorz_profile_female.png"
                else -> "qorz_seat_sharing.png"
            }
        }
    }
    into(layout.buildDirectory.dir("generated/res/customerAssets/drawable-nodpi"))
}


android.sourceSets.getByName("main").res.srcDir(
    layout.buildDirectory.dir("generated/res/customerIcon")
)
android.sourceSets.getByName("main").res.srcDir(
    layout.buildDirectory.dir("generated/res/customerAssets")
)

// The Customer app uses native MapLibre directly; the old Hero WebView map asset is not needed.
android.sourceSets.getByName("main").assets.exclude("partner-map.html")

tasks.named("preBuild").configure {
    dependsOn(generateCustomerLauncherIcon, generateCustomerServiceIcons)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // OpenGL ES renderer maximizes compatibility with older Android hardware.
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
