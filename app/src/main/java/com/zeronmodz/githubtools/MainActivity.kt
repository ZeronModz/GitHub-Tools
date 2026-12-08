package com.zeronmodz.githubtools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.zeronmodz.githubtools.data.CrashReporter
import com.zeronmodz.githubtools.ui.SoraSetup
import com.zeronmodz.githubtools.data.SeedColor
import com.zeronmodz.githubtools.data.ThemeMode
import com.zeronmodz.githubtools.ui.theme.GitHubToolsTheme

class MainActivity : ComponentActivity() {

    private val viewModel: GitHubViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Never let a startup helper kill the launch: v1.1 called
        // SoraSetup.init() on the main thread and the app closed itself
        // right after opening ("auto back"). Init now runs in the
        // background — the editor falls back to plain text until it
        // finishes — and every startup step is guarded.
        try { CrashReporter.install(this) } catch (_: Throwable) { }
        Thread { SoraSetup.init(applicationContext) }.start()
        try { viewModel.checkSavedToken() } catch (_: Throwable) { }
        setContent {
            val themeMode by viewModel.settingsStore.themeMode
                .collectAsState(initial = ThemeMode.SYSTEM)
            val dynamicColor by viewModel.settingsStore.dynamicColor
                .collectAsState(initial = true)
            val seedColor by viewModel.settingsStore.seedColor
                .collectAsState(initial = SeedColor.GREEN)
            val customSeedArgb by viewModel.settingsStore.customSeedArgb
                .collectAsState(initial = SeedColor.PURPLE.argb)
            // Keep the editor's TextMate theme in step with the app
            // theme: the token colours are generated from the same
            // seed (dynamic theme JSON — see SoraSetup.reloadTheme).
            val activeSeed = if (seedColor == SeedColor.CUSTOM) customSeedArgb else seedColor.argb
            LaunchedEffect(activeSeed) {
                Thread { SoraSetup.reloadTheme(activeSeed) }.start()
            }
            GitHubToolsTheme(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                seedColor = seedColor,
                customSeedArgb = customSeedArgb
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GitHubToolsApp(viewModel = viewModel)
                }
            }
        }
    }
}
