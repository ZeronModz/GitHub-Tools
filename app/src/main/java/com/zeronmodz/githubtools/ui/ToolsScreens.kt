package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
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
