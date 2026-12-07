package com.zeronmodz.githubtools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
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
        CrashReporter.install(this)
        SoraSetup.init(this)
        viewModel.checkSavedToken()
        setContent {
            val themeMode by viewModel.settingsStore.themeMode
                .collectAsState(initial = ThemeMode.SYSTEM)
            val dynamicColor by viewModel.settingsStore.dynamicColor
                .collectAsState(initial = true)
            val seedColor by viewModel.settingsStore.seedColor
                .collectAsState(initial = SeedColor.GREEN)
            GitHubToolsTheme(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                seedColor = seedColor
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GitHubToolsApp(viewModel = viewModel)
                }
            }
        }
    }
}
