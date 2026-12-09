package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.GhIssue
import com.zeronmodz.githubtools.data.GhPull
import com.zeronmodz.githubtools.data.GhSecret
import com.zeronmodz.githubtools.data.GhWorkflow
import com.zeronmodz.githubtools.data.GhWorkflowRun

/**
 * Repo hub (v1.4): Commits, Issues, Pull Requests and Releases for
 * the open repo. The first GitHub-features batch — more (Actions,
 * branches, contributors, …) can follow the same pattern.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoHubScreen(viewModel: GitHubViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val tab by viewModel.hubTab.collectAsState()
    val loading by viewModel.hubLoading.collectAsState()
    val error by viewModel.hubError.collectAsState()
    val issues by viewModel.issues.collectAsState()
    val pulls by viewModel.pulls.collectAsState()
    val commits by viewModel.commits.collectAsState()
    val releases by viewModel.releases.collectAsState()
    val hubBranches by viewModel.hubBranches.collectAsState()
    val workflowRuns by viewModel.workflowRuns.collectAsState()
    val workflows by viewModel.workflows.collectAsState()
    val secrets by viewModel.secrets.collectAsState()
    val currentBranch by viewModel.currentBranch.collectAsState()
    var selectedIssue by remember { mutableStateOf<GhIssue?>(null) }
    var selectedPull by remember { mutableStateOf<GhPull?>(null) }
    var showNewIssue by remember { mutableStateOf(false) }
    var showNewBranch by remember { mutableStateOf(false) }
    var branchToDelete by remember { mutableStateOf<String?>(null) }
    var showNewSecret by remember { mutableStateOf(false) }
    var secretToDelete by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { viewModel.loadHub() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(repo?.name ?: "Repo hub", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Scrollable tabs (v1.6 fix): with 5+ tabs a fixed TabRow
            // squeezes every label until it wraps ("Com mits",
            // "Branc hes"). A scrollable row gives each tab its
            // natural width instead.
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                Tab(selected = tab == 0, onClick = { viewModel.setHubTab(0) }, text = { Text("Commits") })
                Tab(selected = tab == 1, onClick = { viewModel.setHubTab(1) }, text = { Text("Issues") })
                Tab(selected = tab == 2, onClick = { viewModel.setHubTab(2) }, text = { Text("Pulls") })
                Tab(selected = tab == 3, onClick = { viewModel.setHubTab(3) }, text = { Text("Releases") })
                Tab(selected = tab == 4, onClick = { viewModel.setHubTab(4) }, text = { Text("Branches") })
                Tab(selected = tab == 5, onClick = { viewModel.setHubTab(5) }, text = { Text("Actions") })
                Tab(selected = tab == 6, onClick = { viewModel.setHubTab(6) }, text = { Text("Secrets") })
            }
            if (loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (error != null) {
                Box(modifier = Modifier.padding(16.dp)) { ErrorText(error!!) }
            } else {
                when (tab) {
                    0 -> CommitsTab(commits, onOpen = { url ->
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    })
                    1 -> IssuesTab(
                        issues = issues,
                        filter = viewModel.issueFilter.collectAsState().value,
                        onFilter = { viewModel.setIssueFilter(it) },
                        onSelect = { selectedIssue = it },
                        onNew = { showNewIssue = true }
                    )
                    2 -> PullsTab(
                        pulls = pulls,
                        filter = viewModel.pullFilter.collectAsState().value,
                        onFilter = { viewModel.setPullFilter(it) },
                        onSelect = { selectedPull = it }
                    )
                    3 -> ReleasesTab(releases, onOpen = { url ->
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    })
                    4 -> BranchesTab(
                        branches = hubBranches,
                        currentBranch = currentBranch,
                        defaultBranch = repo?.defaultBranch ?: "",
                        onNew = { showNewBranch = true },
                        onDelete = { branchToDelete = it }
                    )
                    5 -> ActionsTab(
                        runs = workflowRuns,
                        workflows = workflows,
                        onRerun = { viewModel.rerunWorkflow(it) },
                        onRun = { viewModel.dispatchWorkflow(it) },
                        onCancel = { viewModel.cancelWorkflowRun(it) },
                        onOpen = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
                    6 -> SecretsTab(
                        secrets = secrets,
                        onNew = { showNewSecret = true },
                        onDelete = { secretToDelete = it }
                    )
                }
            }
        }
    }

    val issue = selectedIssue
    if (issue != null) {
        AlertDialog(
            onDismissRequest = { selectedIssue = null },
            title = { Text("#${issue.number} ${issue.title}", maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("by ${issue.authorLogin} · ${issue.createdAt.take(10)} · ${issue.comments} comments")
                    if (issue.labels.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(issue.labels.joinToString(", "))
                    }
                    if (!issue.body.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(issue.body)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setIssueState(
                        issue.number,
                        if (issue.state == "open") "closed" else "open"
                    )
                    selectedIssue = null
                }) {
                    Text(if (issue.state == "open") "Close issue" else "Reopen issue")
                }
            },
            dismissButton = { TextButton(onClick = { selectedIssue = null }) { Text("Close") } }
        )
    }

    val pull = selectedPull
    if (pull != null) {
        AlertDialog(
            onDismissRequest = { selectedPull = null },
            title = { Text("#${pull.number} ${pull.title}", maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text("by ${pull.authorLogin} · ${pull.createdAt.take(10)}")
                    Text("${pull.headBranch} → ${pull.baseBranch}")
                    if (!pull.body.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(pull.body)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.mergePull(pull.number)
                        selectedPull = null
                    },
                    enabled = pull.state == "open"
                ) { Text("Merge") }
            },
            dismissButton = { TextButton(onClick = { selectedPull = null }) { Text("Close") } }
        )
    }

    if (showNewIssue) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var createError by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNewIssue = false },
            title = { Text("New issue") },
            text = {
                Column {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text("Title") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = body, onValueChange = { body = it },
                        label = { Text("Body (optional)") },
                        modifier = Modifier.fillMaxWidth(), minLines = 3
                    )
                    if (createError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(createError!!, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (title.isBlank()) { createError = "Title is required"; return@TextButton }
                        busy = true
                        viewModel.createIssue(title.trim(), body.trim()) { err ->
                            busy = false
                            if (err == null) showNewIssue = false else createError = err
                        }
                    },
                    enabled = !busy
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewIssue = false }) { Text("Cancel") } }
        )
    }

    if (showNewBranch) {
        var name by remember { mutableStateOf("") }
        var createError by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNewBranch = false },
            title = { Text("New branch") },
            text = {
                Column {
                    Text("Created from ${currentBranch.ifEmpty { repo?.defaultBranch ?: "main" }}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Branch name") }, modifier = Modifier.fillMaxWidth()
                    )
                    if (createError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(createError!!, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isBlank()) { createError = "Name is required"; return@TextButton }
                        busy = true
                        viewModel.createBranch(name.trim()) { err ->
                            busy = false
                            if (err == null) showNewBranch = false else createError = err
                        }
                    },
                    enabled = !busy
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewBranch = false }) { Text("Cancel") } }
        )
    }

    val deleteBranch = branchToDelete
    if (deleteBranch != null) {
        AlertDialog(
            onDismissRequest = { branchToDelete = null },
            title = { Text("Delete branch?") },
            text = { Text("Delete \"$deleteBranch\"? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBranch(deleteBranch)
                    branchToDelete = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { branchToDelete = null }) { Text("Cancel") } }
        )
    }

    if (showNewSecret) {
        var name by remember { mutableStateOf("") }
        var value by remember { mutableStateOf("") }
        var createError by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNewSecret = false },
            title = { Text("New secret") },
            text = {
                Column {
                    Text(
                        "The value is encrypted on this device (libsodium sealed box) before it is sent to GitHub. " +
                            "GitHub never shows a secret value again — only its name.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("Secret name") }, modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = value, onValueChange = { value = it },
                        label = { Text("Secret value") }, modifier = Modifier.fillMaxWidth()
                    )
                    if (createError != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(createError!!, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isBlank()) { createError = "Name is required"; return@TextButton }
                        if (value.isBlank()) { createError = "Value is required"; return@TextButton }
                        busy = true
                        viewModel.createSecret(name.trim(), value) { err ->
                            busy = false
                            if (err == null) showNewSecret = false else createError = err
                        }
                    },
                    enabled = !busy
                ) { Text("Save secret") }
            },
            dismissButton = { TextButton(onClick = { showNewSecret = false }) { Text("Cancel") } }
        )
    }

    val deleteSecret = secretToDelete
    if (deleteSecret != null) {
        AlertDialog(
            onDismissRequest = { secretToDelete = null },
            title = { Text("Delete secret?") },
            text = { Text("Delete secret \"$deleteSecret\"? Workflows using it will fail. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSecret(deleteSecret)
                    secretToDelete = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { secretToDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CommitsTab(
    commits: List<com.zeronmodz.githubtools.data.GhCommit>,
    onOpen: (String) -> Unit
) {
    if (commits.isEmpty()) {
        EmptyState("No commits yet.")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(commits, key = { it.sha }) { c ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(c.htmlUrl) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(c.message.substringBefore('\n'), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${c.authorName} · ${c.date.take(10)} · ${c.sha.take(7)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IssuesTab(
    issues: List<GhIssue>,
    filter: String,
    onFilter: (String) -> Unit,
    onSelect: (GhIssue) -> Unit,
    onNew: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { onFilter("open") }) {
                Text("Open", color = if (filter == "open") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { onFilter("closed") }) {
                Text("Closed", color = if (filter == "closed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(onClick = onNew) { Text("New issue") }
        }
        if (issues.isEmpty()) {
            EmptyState(if (filter == "open") "No open issues." else "No closed issues.")
            return
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(issues, key = { it.number }) { issue ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(issue) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text("#${issue.number} ${issue.title}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${issue.authorLogin} · ${issue.createdAt.take(10)} · ${issue.comments} comments" +
                            if (issue.labels.isNotEmpty()) " · ${issue.labels.joinToString(", ")}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PullsTab(
    pulls: List<GhPull>,
    filter: String,
    onFilter: (String) -> Unit,
    onSelect: (GhPull) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = { onFilter("open") }) {
                Text("Open", color = if (filter == "open") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { onFilter("closed") }) {
                Text("Closed", color = if (filter == "closed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (pulls.isEmpty()) {
            EmptyState(if (filter == "open") "No open pull requests." else "No closed pull requests.")
            return
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(pulls, key = { it.number }) { pull ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(pull) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text("#${pull.number} ${pull.title}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${pull.authorLogin} · ${pull.headBranch} → ${pull.baseBranch} · ${pull.createdAt.take(10)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleasesTab(
    releases: List<com.zeronmodz.githubtools.data.GhRelease>,
    onOpen: (String) -> Unit
) {
    if (releases.isEmpty()) {
        EmptyState("No releases yet.")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(releases, key = { it.id }) { r ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(r.htmlUrl) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(r.name ?: r.tagName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${r.tagName} · ${r.createdAt.take(10)}" +
                            if (r.draft) " · Draft" else "" +
                            if (r.prerelease) " · Pre-release" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.OpenInNew, contentDescription = "Open")
            }
        }
    }
}

@Composable
private fun BranchesTab(
    branches: List<String>,
    currentBranch: String,
    defaultBranch: String,
    onNew: () -> Unit,
    onDelete: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "New branches start from $currentBranch",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onNew) { Text("New branch") }
        }
        if (branches.isEmpty()) {
            EmptyState("No branches.")
            return
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(branches, key = { it }) { branch ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(branch, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        val tags = listOfNotNull(
                            if (branch == defaultBranch) "default" else null,
                            if (branch == currentBranch) "current" else null
                        )
                        if (tags.isNotEmpty()) {
                            Text(
                                tags.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (branch != defaultBranch) {
                        TextButton(onClick = { onDelete(branch) }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionsTab(
    runs: List<GhWorkflowRun>,
    workflows: List<GhWorkflow>,
    onRerun: (Long) -> Unit,
    onRun: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onOpen: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Workflows (v1.11): run any workflow by hand — e.g. the
        // release build after uploading a folder of source.
        if (workflows.isNotEmpty()) {
            Text(
                "Workflows",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            workflows.forEach { workflow ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            workflow.name,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            workflow.path,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onRun(workflow.id) }) { Text("Run") }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (runs.isEmpty()) {
            Box(modifier = Modifier.weight(1f)) { EmptyState("No workflow runs yet.") }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(runs, key = { it.id }) { run ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(run.htmlUrl) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${run.name} · #${run.runNumber}",
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                listOfNotNull(
                                    run.headBranch,
                                    run.status,
                                    run.conclusion,
                                    run.createdAt.take(10)
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = when (run.conclusion) {
                                    "success" -> MaterialTheme.colorScheme.primary
                                    "failure", "cancelled", "timed_out" -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (run.status == "queued" || run.status == "in_progress" ||
                            run.status == "waiting" || run.status == "pending"
                        ) {
                            TextButton(onClick = { onCancel(run.id) }) {
                                Text("Cancel", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        if (run.conclusion == "failure" || run.conclusion == "cancelled" || run.conclusion == "timed_out") {
                            TextButton(onClick = { onRerun(run.id) }) { Text("Re-run") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretsTab(
    secrets: List<GhSecret>,
    onNew: () -> Unit,
    onDelete: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "GitHub never shows secret values — only names.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onNew) { Text("New secret") }
        }
        if (secrets.isEmpty()) {
            EmptyState("No secrets.")
            return
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(secrets, key = { it.name }) { secret ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(secret.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Updated ${secret.updatedAt.take(10)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onDelete(secret.name) }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
