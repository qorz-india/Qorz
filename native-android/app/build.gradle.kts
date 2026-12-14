plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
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
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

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

val optimizedHeroResources = layout.buildDirectory.dir("generated/res/optimized")
val stageHeroResources by tasks.registering(Copy::class) {
    from("src/main/res")
    into(optimizedHeroResources)
}
val optimizeHeroRasterResources by tasks.registering(Exec::class) {
    dependsOn(stageHeroResources)
    val resourcesPath = optimizedHeroResources.get().asFile.absolutePath
    commandLine(
        "bash", "-lc",
        """
        set -euo pipefail
        find "$resourcesPath" -type f \( -iname '*.png' -o -iname '*.jpg' -o -iname '*.jpeg' \) ! -name 'qorz_hero_floating_bubble.png' -print0 |
        while IFS= read -r -d '' file; do
          output="${'$'}{file%.*}.webp"
          cwebp -quiet -q 90 -m 6 -mt "${'$'}file" -o "${'$'}output"
          rm "${'$'}file"
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}file" -o "$output"
          rm "${'
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}file"
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}output"
          rm "${'$'}file"
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}file" -o "${'
          rm "${'
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}file"
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}output"
          rm "${'
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
}file"
        done
        """.trimIndent()
    )
}
android.sourceSets.getByName("main").res.setSrcDirs(listOf(optimizedHeroResources))
tasks.named("preBuild").configure {
    dependsOn(optimizeHeroRasterResources)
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
    implementation("org.maplibre.gl:android-sdk-opengl:13.6.1")
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    implementation("com.google.errorprone:error_prone_annotations:2.36.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
