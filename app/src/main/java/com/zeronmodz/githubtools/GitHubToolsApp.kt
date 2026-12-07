package com.zeronmodz.githubtools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.zeronmodz.githubtools.ui.AuthScreen
import com.zeronmodz.githubtools.ui.BrowserScreen
import com.zeronmodz.githubtools.ui.EditorScreen
import com.zeronmodz.githubtools.ui.FileViewerScreen
import com.zeronmodz.githubtools.ui.ReposScreen
import com.zeronmodz.githubtools.ui.SettingsScreen
import com.zeronmodz.githubtools.ui.UploadScreen

/**
 * Navigation. Routes carry no file paths as arguments — the selected
 * repo / file / folder lives in the ViewModel, so paths with spaces,
 * '#', '?' or unicode can never break navigation.
 */
object Routes {
    const val AUTH = "auth"
    const val REPOS = "repos"
    const val BROWSER = "browser"
    const val VIEWER = "viewer"
    const val EDITOR = "editor"
    const val UPLOAD = "upload"
    const val SETTINGS = "settings"
}

@Composable
fun GitHubToolsApp(viewModel: GitHubViewModel) {
    val navController = rememberNavController()
    val authState by viewModel.authState.collectAsState()
    val start = if (authState is AuthState.SignedIn) Routes.REPOS else Routes.AUTH

    NavHost(navController = navController, startDestination = start) {
        composable(Routes.AUTH) {
            AuthScreen(
                viewModel = viewModel,
                onSignedIn = {
                    navController.navigate(Routes.REPOS) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) }
            )
        }
        composable(Routes.REPOS) {
            ReposScreen(
                viewModel = viewModel,
                onOpenRepo = { navController.navigate(Routes.BROWSER) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onSignOut = {
                    navController.navigate(Routes.AUTH) {
                        popUpTo(Routes.REPOS) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.BROWSER) {
            BrowserScreen(
                viewModel = viewModel,
                onOpenFile = { navController.navigate(Routes.VIEWER) },
                onEdit = { navController.navigate(Routes.EDITOR) },
                onUpload = { navController.navigate(Routes.UPLOAD) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.VIEWER) {
            FileViewerScreen(
                viewModel = viewModel,
                onEdit = { navController.navigate(Routes.EDITOR) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.EDITOR) {
            EditorScreen(
                viewModel = viewModel,
                onDone = { navController.popBackStack() }
            )
        }
        composable(Routes.UPLOAD) {
            UploadScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
