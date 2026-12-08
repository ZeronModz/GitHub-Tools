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
        versionCode = 4
        versionName = "1.3"
    }

    buildFeatures {
        compose = true
    }

    // One signature for every version (user request, 2026-12-08): the
    // release keystore lives encrypted in the repo as
    // app/release.keystore.enc.b64 (AES-256, passphrase in the
    // KEYSTORE_PASSPHRASE secret); CI decrypts it to release.keystore
    // and signs with KEYSTORE_PASSWORD / KEY_ALIAS / KEY_PASSWORD.
    // Without the keystore file (local dev) the release build falls
    // back to the debug key — it still builds, just with a different
    // signature. Keystore + passwords live ONLY in
    // ~/workspace/github-tools-release-keystore/ (0600), never in the
    // repo. SHA-256: DA:3E:D1:44:F7:DC:F3:25:80:F2:58:60:E1:00:5B:63:0B:E8:58:84:25:7A:28:6B:CA:51:CD:EE:0D:2B:27:58
    signingConfigs {
        create("release") {
            val ksFile = file("release.keystore")
            if (ksFile.exists()) {
                storeFile = ksFile
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (file("release.keystore").exists())
                signingConfigs.getByName("release")
            else
                signingConfigs.getByName("debug")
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
