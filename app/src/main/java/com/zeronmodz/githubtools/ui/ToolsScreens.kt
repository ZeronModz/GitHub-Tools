package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.GhGist
import com.zeronmodz.githubtools.data.GhRepo

/**
 * Gists (v1.7): list the user's gists, create a new one (single
 * file, public or secret), open one in the browser, delete one.
 * A gist's value is never shown in the list — GitHub returns
 * names only; tapping opens the gist on github.com.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GistScreen(viewModel: GitHubViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val gists by viewModel.gists.collectAsState()
    val loading by viewModel.gistsLoading.collectAsState()
    val error by viewModel.gistsError.collectAsState()
    var showNew by remember { mutableStateOf(false) }
    var gistToDelete by remember { mutableStateOf<GhGist?>(null) }

    LaunchedEffect(Unit) { viewModel.loadGists() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gists") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showNew = true }) {
                Icon(Icons.Filled.Add, contentDescription = "New gist")
            }
        }
    ) { padding ->
        when {
            loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
            error != null -> {
                Box(modifier = Modifier.padding(padding).padding(16.dp)) { ErrorText(error!!) }
            }
            gists.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No gists yet — tap + to create one.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                    items(gists, key = { it.id }) { gist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(gist.htmlUrl))
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    gist.description?.ifBlank { null }
                                        ?: gist.files.firstOrNull()
                                        ?: "Untitled gist",
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    listOfNotNull(
                                        gist.files.joinToString(", "),
                                        if (gist.public) "Public" else "Secret",
                                        gist.createdAt.take(10)
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { gistToDelete = gist }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNew) {
        var description by remember { mutableStateOf("") }
        var filename by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var public by remember { mutableStateOf(true) }
        var createError by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New gist") },
            text = {
                Column {
                    OutlinedTextField(
                        value = description, onValueChange = { description = it },
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = filename, onValueChange = { filename = it },
                        label = { Text("File name") },
                        placeholder = { Text("hello.kt") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = content, onValueChange = { content = it },
                        label = { Text("Content") },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Public gist", modifier = Modifier.weight(1f))
                        Switch(checked = public, onCheckedChange = { public = it })
                    }
                    if (createError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(createError!!, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (filename.isBlank()) { createError = "File name is required"; return@TextButton }
                        if (content.isBlank()) { createError = "Content is required"; return@TextButton }
                        busy = true
                        viewModel.createGist(description.trim(), filename.trim(), content, public) { err ->
                            busy = false
                            if (err == null) showNew = false else createError = err
                        }
                    },
                    enabled = !busy
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } }
        )
    }

    val deleteGist = gistToDelete
    if (deleteGist != null) {
        AlertDialog(
            onDismissRequest = { gistToDelete = null },
            title = { Text("Delete gist?") },
            text = { Text("Delete this gist? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteGist(deleteGist.id)
                    gistToDelete = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { gistToDelete = null }) { Text("Cancel") } }
        )
    }
}

/**
 * Starred repositories (v1.7): every repo the user starred,
 * newest first. Tapping one opens it in the repo browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarredScreen(
    viewModel: GitHubViewModel,
    onOpenRepo: () -> Unit,
    onBack: () -> Unit
) {
    val starred by viewModel.starred.collectAsState()
    val loading by viewModel.starredLoading.collectAsState()
    val error by viewModel.starredError.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadStarred() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Starred") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        when {
            loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
            error != null -> {
                Box(modifier = Modifier.padding(padding).padding(16.dp)) { ErrorText(error!!) }
            }
            starred.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No starred repositories yet.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                    items(starred, key = { it.id }) { repo ->
                        StarredRepoRow(repo) {
                            viewModel.openRepo(repo)
                            onOpenRepo()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StarredRepoRow(repo: GhRepo, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!repo.ownerAvatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = repo.ownerAvatarUrl,
                contentDescription = repo.ownerLogin,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                repo.fullName,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium
            )
            if (!repo.description.isNullOrBlank()) {
                Text(
                    repo.description, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                listOfNotNull(
                    if (repo.private) "Private" else "Public",
                    repo.language,
                    "★ ${repo.stars}",
                    "⑂ ${repo.forks}",
                    "Updated ${repo.updatedAt.take(10)}"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Notifications (v1.8): the user's GitHub notifications
 * (newest first). An unread one is marked with a dot; tapping
 * one marks it read and opens its repository. "Mark all read"
 * clears the whole inbox.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    viewModel: GitHubViewModel,
    onOpenRepo: () -> Unit,
    onBack: () -> Unit
) {
    val notifications by viewModel.notifications.collectAsState()
    val loading by viewModel.notificationsLoading.collectAsState()
    val error by viewModel.notificationsError.collectAsState()

    LaunchedEffect(Unit) { viewModel.loadNotifications() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notifications") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.markAllNotificationsRead() }) {
                        Text("Mark all read")
                    }
                }
            )
        }
    ) { padding ->
        when {
            loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }
            error != null -> {
                Box(modifier = Modifier.padding(padding).padding(16.dp)) { ErrorText(error!!) }
            }
            notifications.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No notifications — you are all caught up.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                    items(notifications, key = { it.id }) { notification ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.markNotificationRead(notification.id)
                                    // Open the notification's repository.
                                    val parts = notification.repoFullName.split("/")
                                    if (parts.size == 2) {
                                        viewModel.openRepoByName(parts[0], parts[1])
                                        onOpenRepo()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (notification.unread) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    notification.subjectTitle,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (notification.unread) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    listOfNotNull(
                                        notification.repoFullName,
                                        notification.subjectType,
                                        notification.reason,
                                        "Updated ${notification.updatedAt.take(10)}"
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * People (v1.8): who follows the user and who the user follows.
 * Two tabs, avatar + login + name, tap to open the profile in
 * the browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeopleScreen(viewModel: GitHubViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val followers by viewModel.followers.collectAsState()
    val following by viewModel.following.collectAsState()
    val loading by viewModel.peopleLoading.collectAsState()
    val error by viewModel.peopleError.collectAsState()
    var tab by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) { viewModel.loadPeople() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("People") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Followers (${followers.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Following (${following.size})") })
            }
            val people = if (tab == 0) followers else following
            when {
                loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null -> {
                    Box(modifier = Modifier.weight(1f).padding(16.dp)) { ErrorText(error!!) }
                }
                people.isEmpty() -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            if (tab == 0) "No followers yet." else "Not following anyone yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(people, key = { it.login }) { person ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://github.com/${person.login}")
                                            )
                                        )
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!person.avatarUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = person.avatarUrl,
                                        contentDescription = person.login,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        person.login,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (!person.name.isNullOrBlank()) {
                                        Text(
                                            person.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Contributors (v1.10): the people who committed to a repo, most
 * commits first, with avatar, login, name and commit count. Tap
 * opens the contributor's GitHub profile in the browser.
 */
@Composable
fun ContributorsScreen(
    viewModel: GitHubViewModel,
    owner: String,
    repo: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val contributors by viewModel.contributors.collectAsState()
    val loading by viewModel.contributorsLoading.collectAsState()
    val error by viewModel.contributorsError.collectAsState()
    LaunchedEffect(owner, repo) { viewModel.loadContributors(owner, repo) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Contributors · $repo") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)
        ) {
            when {
                loading -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(error ?: "Could not load contributors")
                    }
                }
                contributors.isEmpty() -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No contributors yet.")
                    }
                }
                else -> {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(contributors, key = { it.login }) { person ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/${person.login}")
                                        )
                                        context.startActivity(intent)
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                AsyncImage(
                                    model = person.avatarUrl,
                                    contentDescription = person.login,
                                    modifier = Modifier.size(40.dp).clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(person.login, style = MaterialTheme.typography.titleMedium)
                                    if (!person.name.isNullOrBlank()) {
                                        Text(
                                            person.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    "${person.contributions} commits",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
