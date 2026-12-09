package com.zeronmodz.githubtools.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zeronmodz.githubtools.AuthState
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.CrashReporter
import com.zeronmodz.githubtools.data.SeedColor
import com.zeronmodz.githubtools.data.ThemeFromImage
import com.zeronmodz.githubtools.data.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------
// Shared bits
// ------------------------------------------------------------------

fun formatSize(bytes: Long): String {
    return when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024 * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }
}

@Composable
fun LoadingBox(text: String = "Loading…") {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ErrorText(message: String) {
    Text(
        text = message,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

// ------------------------------------------------------------------
// Auth screen
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    viewModel: GitHubViewModel,
    onSignedIn: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val authState by viewModel.authState.collectAsState()
    val deviceCode by viewModel.deviceCode.collectAsState()
    val oauthClientId by viewModel.settingsStore.oauthClientId
        .collectAsState(initial = "")
    var token by remember { mutableStateOf("") }
    var tokenKind by remember { mutableStateOf("pat") }
    var showToken by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) onSignedIn()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("GitHub Tools") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Code, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Connect your GitHub", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Your token stays encrypted on this device only. It is sent to api.github.com and nowhere else.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Personal Access Token") },
                    placeholder = { Text("ghp_…  or  github_pat_…") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (showToken) "Hide token" else "Show token"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Text("Token type (all are sent as a Bearer token — GitHub decides the permissions):",
                    style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("pat" to "Classic PAT", "fine-grained" to "Fine-grained", "device" to "OAuth token", "app" to "GitHub App token").forEach { (kind, label) ->
                        OutlinedButton(
                            onClick = { tokenKind = kind },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (tokenKind == "pat") {
                    Text("Classic PAT needs the repo scope. Fine-grained needs Contents: read & write on your repos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item {
                Button(
                    onClick = { viewModel.signInWithToken(token, tokenKind) },
                    enabled = token.isNotBlank() && authState !is AuthState.Loading,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Connect with token") }
                TextButton(onClick = { showHelp = !showHelp }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showHelp) "Hide how to create a token" else "How do I create a token?")
                }
                if (showHelp) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("1. Open github.com → your profile → Settings → Developer settings → Personal access tokens.",
                                style = MaterialTheme.typography.bodySmall)
                            Text("2. Classic token: Generate new token (classic), tick repo. Fine-grained: Generate new token, pick your repositories, set Contents to Read and write.",
                                style = MaterialTheme.typography.bodySmall)
                            Text("3. Copy the token (it is shown once) and paste it above. Never share it with anyone.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/tokens"))
                                )
                            }) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open token settings")
                            }
                        }
                    }
                }
            }

            when (val state = authState) {
                is AuthState.Loading -> item { LoadingBox("Connecting…") }
                is AuthState.Error -> item { ErrorText(state.message) }
                else -> Unit
            }

            // ---- OAuth Device Flow (needs an OAuth App client ID in Settings) ----
            item {
                Text("Or sign in with GitHub (device flow)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (oauthClientId.isBlank()) "Set your OAuth App client ID in Settings to enable this."
                    else "A code will appear here. Enter it on github.com/login/device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { viewModel.startDeviceFlow(oauthClientId) },
                    enabled = oauthClientId.isNotBlank() && deviceCode == null
                ) { Text("Get a device code") }
            }

            deviceCode?.let { code ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Your code", style = MaterialTheme.typography.labelMedium)
                            Text(code.userCode, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            Text("Open ${code.verificationUri} on any browser and enter this code. Waiting…",
                                style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(code.userCode)) }) {
                                    Text("Copy code")
                                }
                                OutlinedButton(onClick = {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri))
                                    )
                                }) { Text("Open GitHub") }
                                TextButton(onClick = { viewModel.cancelDeviceFlow() }) { Text("Cancel") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------
// Repositories screen
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReposScreen(
    viewModel: GitHubViewModel,
    onOpenRepo: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenGists: () -> Unit = {},
    onOpenStarred: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenPeople: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val authState by viewModel.authState.collectAsState()
    val repos by viewModel.repos.collectAsState()
    val loading by viewModel.reposLoading.collectAsState()
    val error by viewModel.reposError.collectAsState()
    val query by viewModel.repoQuery.collectAsState()
    // Star state checked against GitHub (v1.11): the menu used to
    // guess from the star COUNT, which is wrong for popular repos
    // the user never starred.
    val starredMap by viewModel.starredMap.collectAsState()
    var showCreate by remember { mutableStateOf(false) }
    var createBusy by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<com.zeronmodz.githubtools.data.GhRepo?>(null) }
    var menuRepo by remember { mutableStateOf<com.zeronmodz.githubtools.data.GhRepo?>(null) }
    var snack by remember { mutableStateOf<String?>(null) }
    // When a repo's menu opens, ask GitHub whether it is really
    // starred (v1.11) — the label corrects itself once checked.
    LaunchedEffect(menuRepo) {
        val open = menuRepo
        if (open != null) viewModel.checkStarred(open)
    }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var crashReport by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadRepos(refresh = true)
        crashReport = CrashReporter.readLastCrash(context)
    }

    // Snack messages clear themselves after a few seconds instead of
    // sticking on screen until the next action.
    LaunchedEffect(snack) {
        if (snack != null) {
            delay(4000)
            snack = null
        }
    }

    val filtered = remember(repos, query) {
        if (query.isBlank()) repos
        else repos.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.fullName.contains(query, ignoreCase = true) ||
                (it.description?.contains(query, ignoreCase = true) ?: false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Repositories") },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search GitHub")
                    }
                    IconButton(onClick = { viewModel.loadRepos(refresh = true) }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                    IconButton(onClick = { viewModel.signOut(); onSignOut() }) {
                        Icon(Icons.Filled.Logout, contentDescription = "Sign out")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Create repository")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            val user = (authState as? AuthState.SignedIn)?.user
            if (user != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    AsyncImage(
                        model = user.avatarUrl,
                        contentDescription = "Avatar",
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(user.name ?: user.login, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "@${user.login} · ${user.publicRepos} public repos · ${user.followers} followers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.setRepoQuery(it) },
                label = { Text("Search repositories") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            // Quick tools (v1.7 Gists/Starred, v1.8 Notifications/People):
            // one tap away, horizontally scrollable so all four fit.
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                OutlinedButton(onClick = onOpenGists) { Text("Gists") }
                OutlinedButton(onClick = onOpenStarred) { Text("Starred") }
                OutlinedButton(onClick = onOpenNotifications) { Text("Notifications") }
                OutlinedButton(onClick = onOpenPeople) { Text("People") }
            }
            Spacer(modifier = Modifier.height(8.dp))

            val errorMessage = error
            if (errorMessage != null) ErrorText(errorMessage)
            val snackMessage = snack
            if (snackMessage != null) {
                Text(snackMessage, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary)
            }

            val lastCrash = crashReport
            if (lastCrash != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("The app crashed last time it ran",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                        Text("Copy the crash report and send it — it shows exactly where it crashed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(lastCrash))
                                snack = "Crash report copied"
                            }) { Text("Copy crash report") }
                            TextButton(onClick = {
                                CrashReporter.clear(context)
                                crashReport = null
                            }) { Text("Dismiss") }
                        }
                    }
                }
            }

            if (repos.isEmpty() && loading) {
                LoadingBox()
            } else if (repos.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No repositories yet.", style = MaterialTheme.typography.titleMedium)
                        Text("Tap + to create your first one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                // Pull to refresh (v1.10, Jetpack Material 3
                // PullToRefreshBox) + smooth item placement so the
                // list glides instead of jumping on reload.
                PullToRefreshBox(
                    isRefreshing = loading,
                    onRefresh = { viewModel.loadRepos(refresh = true) }
                ) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { repo ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .clickable {
                                    viewModel.openRepo(repo)
                                    onOpenRepo()
                                }
                        ) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Folder, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(repo.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        // Visibility badge as a fixed pill: it sizes to
                                        // its own content and never wraps letter by
                                        // letter — the long name ellipsizes instead.
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            ) {
                                                Icon(
                                                    if (repo.private) Icons.Filled.Lock else Icons.Filled.Public,
                                                    contentDescription = if (repo.private) "Private" else "Public",
                                                    modifier = Modifier.size(12.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    if (repo.private) "Private" else "Public",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    val description = repo.description
                                    if (!description.isNullOrBlank()) {
                                        Text(description, style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        listOfNotNull(
                                            repo.language,
                                            if (repo.stars > 0) "★ ${repo.stars}" else null,
                                            repo.updatedAt.take(10).takeIf { it.isNotBlank() }
                                                ?.let { "Updated $it" }
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box {
                                    IconButton(onClick = { menuRepo = repo }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                                    }
                                    DropdownMenu(
                                        expanded = menuRepo?.id == repo.id,
                                        onDismissRequest = { menuRepo = null }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(if (starredMap[repo.id] ?: (repo.stars > 0)) "Unstar" else "Star") },
                                            leadingIcon = { Icon(if (starredMap[repo.id] ?: (repo.stars > 0)) Icons.Filled.Star else Icons.Filled.StarBorder, contentDescription = null) },
                                            onClick = {
                                                menuRepo = null
                                                val starred = starredMap[repo.id] ?: (repo.stars > 0)
                                                viewModel.toggleStar(repo, !starred) { err ->
                                                    snack = err ?: "Done"
                                                }
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete repository") },
                                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                            onClick = {
                                                menuRepo = null
                                                confirmDelete = repo
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        if (loading) {
                            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.loadRepos() },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) { Text("Load more") }
                        }
                        Spacer(modifier = Modifier.height(72.dp))
                    }
                }
                }
            }
        }
    }

    if (showCreate) {
        CreateRepoDialog(
            busy = createBusy,
            error = createError,
            onDismiss = {
                if (!createBusy) {
                    showCreate = false
                    createError = null
                }
            },
            onCreate = { name, desc, isPrivate, autoInit ->
                // Keep the dialog open with a spinner until the result
                // arrives: on success it closes and the new repo is
                // already at the top of the list; on failure the error
                // shows here instead of the app seeming to do nothing.
                createBusy = true
                createError = null
                viewModel.createRepo(name, desc, isPrivate, autoInit) { err ->
                    createBusy = false
                    if (err == null) {
                        showCreate = false
                        snack = "Repository created"
                    } else {
                        createError = err
                    }
                }
            }
        )
    }

    confirmDelete?.let { repo ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete ${repo.fullName}?") },
            text = { Text("This permanently deletes the repository and everything in it. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    viewModel.deleteRepo(repo) { err ->
                        snack = err ?: "Repository deleted"
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CreateRepoDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var isPrivate by remember { mutableStateOf(false) }
    var autoInit by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New repository") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                )
                OutlinedTextField(
                    value = description, onValueChange = { description = it },
                    label = { Text("Description (optional)") }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Private")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = autoInit, onCheckedChange = { autoInit = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add a README")
                }
                if (error != null) {
                    Text(error, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !busy,
                onClick = { onCreate(name.trim(), description.trim(), isPrivate, autoInit) }
            ) { Text(if (busy) "Creating…" else "Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ------------------------------------------------------------------
// Settings screen
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: GitHubViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themeMode by viewModel.settingsStore.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
    val dynamicColor by viewModel.settingsStore.dynamicColor.collectAsState(initial = true)
    val seedColor by viewModel.settingsStore.seedColor.collectAsState(initial = SeedColor.GREEN)
    val customSeedArgb by viewModel.settingsStore.customSeedArgb.collectAsState(initial = SeedColor.PURPLE.argb)
    val customThemeImageUri by viewModel.settingsStore.customThemeImageUri.collectAsState(initial = "")
    val fastUploads by viewModel.settingsStore.fastUploads.collectAsState(initial = true)
    val oauthClientId by viewModel.settingsStore.oauthClientId.collectAsState(initial = "")
    var clientIdText by remember(oauthClientId) { mutableStateOf(oauthClientId) }
    val authState by viewModel.authState.collectAsState()
    var customThemeError by remember { mutableStateOf<String?>(null) }

    // Pick a wallpaper / image → extract its dominant colour → full
    // tonal theme from that colour (v1.4: make your own theme).
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val argb = ThemeFromImage.extractSeedColor(context, uri)
            withContext(Dispatchers.Main) {
                if (argb == null) {
                    customThemeError = "Could not read a colour from that image."
                } else {
                    customThemeError = null
                    scope.launch {
                        viewModel.settingsStore.setCustomSeedColor(argb.toLong(), uri.toString())
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Every surface, card, background and icon follows the theme colour — not just buttons and switches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                // Live preview of the current theme (v1.5, labels
                // fixed v1.6): four swatches only — five made the
                // "Secondary" and "Background" labels clip. Four
                // columns are wide enough for every label to fit.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val themeName = when {
                            dynamicColor -> "Dynamic (wallpaper)"
                            seedColor == SeedColor.CUSTOM -> "Custom"
                            else -> seedColor.label
                        }
                        Text("Current theme — $themeName", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val scheme = MaterialTheme.colorScheme
                            listOf(
                                "Primary" to scheme.primary,
                                "Secondary" to scheme.secondary,
                                "Tertiary" to scheme.tertiary,
                                "Surface" to scheme.surfaceContainerHigh
                            ).forEach { (label, color) ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant,
                                                CircleShape
                                            )
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { scope.launch { viewModel.settingsStore.setThemeMode(mode) } }
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = themeMode == mode, onClick = { scope.launch { viewModel.settingsStore.setThemeMode(mode) } })
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "System default"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.DARK -> "Dark"
                                    ThemeMode.AMOLED -> "AMOLED black"
                                }
                            )
                        }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = dynamicColor,
                            onCheckedChange = { scope.launch { viewModel.settingsStore.setDynamicColor(it) } }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Dynamic color (from wallpaper, Android 12+)")
                    }
                    Text(
                        "When dynamic color is on, the wallpaper colours win over the theme below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text("Theme colour", style = MaterialTheme.typography.labelMedium)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .horizontalScroll(rememberScrollState())
                ) {
                    SeedColor.entries.filter { it != SeedColor.CUSTOM }.forEach { seed ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(androidx.compose.ui.graphics.Color(seed.argb))
                                    .clickable { scope.launch { viewModel.settingsStore.setSeedColor(seed) } },
                                contentAlignment = Alignment.Center
                            ) {
                                if (seedColor == seed) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White)
                                }
                            }
                            Text(seed.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("Your own theme", style = MaterialTheme.typography.labelMedium)
                Text(
                    "Pick a wallpaper or any image — the app takes its main colour and builds a full theme from it. The code editor's colours follow the same theme.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (customThemeImageUri.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = customThemeImageUri,
                            contentDescription = "Theme image",
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(androidx.compose.ui.graphics.Color(customSeedArgb))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (seedColor == SeedColor.CUSTOM) "Custom theme active" else "Custom theme saved",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (seedColor == SeedColor.CUSTOM) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) {
                        Text("Pick image")
                    }
                    if (customThemeImageUri.isNotEmpty()) {
                        OutlinedButton(onClick = {
                            scope.launch { viewModel.settingsStore.clearCustomTheme() }
                        }) {
                            Text("Remove custom theme")
                        }
                    }
                }
                if (customThemeError != null) {
                    Text(customThemeError!!, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                HorizontalDivider()
            }

            item {
                Text("GitHub sign-in", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Signed in as ${(authState as? AuthState.SignedIn)?.user?.login ?: "not signed in"}. " +
                        "The token is stored encrypted (AES-256-GCM) and is never included in backups.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = clientIdText,
                    onValueChange = { clientIdText = it },
                    label = { Text("OAuth App client ID (device flow)") },
                    placeholder = { Text("Ov23li…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { viewModel.settingsStore.setOauthClientId(clientIdText) } }) {
                        Text("Save client ID")
                    }
                    OutlinedButton(onClick = { viewModel.signOut() }) { Text("Sign out") }
                }
                Text("Create one at GitHub → Settings → Developer settings → OAuth Apps. Only the client ID is needed — device flow uses no secret.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            item {
                HorizontalDivider()
            }

            item {
                Text("Uploads", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = fastUploads,
                        onCheckedChange = { scope.launch { viewModel.settingsStore.setFastUploads(it) } }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Fast uploads (8 parallel files)")
                        Text(
                            "Off = 5 parallel files, gentler on slow or flaky networks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val powerManager =
                    context.getSystemService(Context.POWER_SERVICE) as PowerManager
                val ignoringOptimizations = powerManager
                    .isIgnoringBatteryOptimizations(context.packageName)
                Text(
                    if (ignoringOptimizations) {
                        "Battery optimisation is off for this app — uploads can keep running in the background without the system pausing them."
                    } else {
                        "Uploads run in the background through WorkManager and resume where they stopped. If the system pauses the app to save battery, an upload may wait until the app is opened again — allow unrestricted background work to prevent that."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (e: Exception) {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            )
                        } catch (_: Exception) {
                        }
                    }
                }) {
                    Text(
                        if (ignoringOptimizations) "Battery optimisation already off"
                        else "Allow unrestricted background work"
                    )
                }
            }

            item {
                HorizontalDivider()
            }

            item {
                Text("Data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                // Full-width stacked buttons (v1.6 fix): the old
                // side-by-side row made "Reset theme to default"
                // wrap to two lines and sit taller than its neighbour.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.clearUploadHistory() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear upload history")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch { viewModel.settingsStore.clearCustomTheme() }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reset theme to default")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Clearing upload history removes the finished/failed job list. It does not delete anything from GitHub.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                HorizontalDivider()
            }

            item {
                Text("About", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            "GitHub Tools 1.12 · com.zeronmodz.githubtools\nMade for managing GitHub from Android — no computer needed.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}
