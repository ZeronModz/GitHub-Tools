plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.zeronmodz.githubtools"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.zeronmodz.githubtools"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Required by sora language-textmate below API 33.
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    // OPTIONAL: Shizuku, only for direct folder reads when the user
    // grants it. The app works fully without Shizuku (SAF). Shizuku
    // does NOT speed up network uploads — see ShizukuHelper.kt.
    // api = client calls, provider = manifest ContentProvider.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // Video/audio preview: Media3 ExoPlayer + PlayerView UI.
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    // Background uploads that survive the app being closed/killed:
    // WorkManager foreground worker + a persisted job queue.
    implementation(libs.androidx.work.runtime.ktx)
    // sora-editor — the code editor + code previewer (see
    // SORA-INTEGRATION.md). BOM pins the module versions.
    implementation(platform(libs.sora.bom))
    implementation(libs.sora.editor)
    implementation(libs.sora.language.textmate)
    implementation(libs.sora.language.java)
    // Desugaring — mandatory for sora language-textmate below API 33.
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Jetpack Compose + Material 3 (versions from the BOM).
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
}
