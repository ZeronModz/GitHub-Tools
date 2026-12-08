package com.zeronmodz.githubtools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.zeronmodz.githubtools.ui.AuthScreen
import com.zeronmodz.githubtools.ui.BrowserScreen
import com.zeronmodz.githubtools.ui.EditorScreen
import com.zeronmodz.githubtools.ui.FileViewerScreen
import com.zeronmodz.githubtools.ui.ContributorsScreen
import com.zeronmodz.githubtools.ui.GistScreen
import com.zeronmodz.githubtools.ui.NotificationsScreen
import com.zeronmodz.githubtools.ui.PeopleScreen
import com.zeronmodz.githubtools.ui.RepoHubScreen
import com.zeronmodz.githubtools.ui.ReposScreen
import com.zeronmodz.githubtools.ui.SearchScreen
import com.zeronmodz.githubtools.ui.SettingsScreen
import com.zeronmodz.githubtools.ui.StarredScreen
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
    const val HUB = "hub"
    const val SEARCH = "search"
    const val GISTS = "gists"
    const val STARRED = "starred"
    const val NOTIFICATIONS = "notifications"
    const val PEOPLE = "people"
    const val CONTRIBUTORS = "contributors"
}

@Composable
fun GitHubToolsApp(viewModel: GitHubViewModel) {
    val navController = rememberNavController()
    val authState by viewModel.authState.collectAsState()
    // A saved token opens straight to Repos (TokenSaved/Loading
    // included) — v1.3 started on the token screen and waited for
    // a network check on every launch, so the user saw the token
    // screen + seconds of loading before Repos appeared.
    val start = if (
        authState is AuthState.SignedIn ||
        authState is AuthState.TokenSaved ||
        authState is AuthState.Loading
    ) Routes.REPOS else Routes.AUTH

    // Background token validation can kill the token (revoked):
    // then go back to the token screen from wherever we are.
    LaunchedEffect(authState) {
        val current = navController.currentDestination?.route
        if (authState is AuthState.SignedOut && current != null && current != Routes.AUTH) {
            navController.navigate(Routes.AUTH) {
                popUpTo(Routes.REPOS) { inclusive = true }
            }
        }
    }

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
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenGists = { navController.navigate(Routes.GISTS) },
                onOpenStarred = { navController.navigate(Routes.STARRED) },
                onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                onOpenPeople = { navController.navigate(Routes.PEOPLE) },
                onSignOut = {
                    navController.navigate(Routes.AUTH) {
                        popUpTo(Routes.REPOS) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.SEARCH) {
            SearchScreen(
                viewModel = viewModel,
                onOpenRepo = { navController.navigate(Routes.BROWSER) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.GISTS) {
            GistScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.STARRED) {
            StarredScreen(
                viewModel = viewModel,
                onOpenRepo = { navController.navigate(Routes.BROWSER) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.NOTIFICATIONS) {
            NotificationsScreen(
                viewModel = viewModel,
                onOpenRepo = { navController.navigate(Routes.BROWSER) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.PEOPLE) {
            PeopleScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.BROWSER) {
            BrowserScreen(
                viewModel = viewModel,
                onOpenFile = { navController.navigate(Routes.VIEWER) },
                onEdit = { navController.navigate(Routes.EDITOR) },
                onUpload = { navController.navigate(Routes.UPLOAD) },
                onOpenHub = { navController.navigate(Routes.HUB) },
                onDownloadZip = { repo ->
                    viewModel.downloadRepoZip(repo.ownerLogin, repo.name, viewModel.currentBranch.value)
                },
                onOpenContributors = { navController.navigate(Routes.CONTRIBUTORS) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(Routes.CONTRIBUTORS) {
            val repo by viewModel.currentRepo.collectAsState()
            val currentRepo = repo
            if (currentRepo != null) {
                ContributorsScreen(
                    viewModel = viewModel,
                    owner = currentRepo.ownerLogin,
                    repo = currentRepo.name,
                    onBack = { navController.popBackStack() }
                )
            }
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
        composable(Routes.HUB) {
            RepoHubScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
