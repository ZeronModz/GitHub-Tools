package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import com.zeronmodz.githubtools.UploadState
import com.zeronmodz.githubtools.data.JobState
import com.zeronmodz.githubtools.data.UploadFileState
import com.zeronmodz.githubtools.data.UploadJob
import com.zeronmodz.githubtools.data.UploadMethod

private fun displayName(context: android.content.Context, uri: Uri): String {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && index >= 0) {
            return cursor.getString(index) ?: uri.lastPathSegment.orEmpty()
        }
    }
    return uri.lastPathSegment.orEmpty()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadScreen(viewModel: GitHubViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    val dir by viewModel.currentDir.collectAsState()
    val uploadState by viewModel.uploadState.collectAsState()
    val bulkFiles by viewModel.bulkFiles.collectAsState()
    val uploadJobs by viewModel.uploadJobs.collectAsState()
    val uploadMethod by viewModel.uploadMethod.collectAsState()
    // An upload already running for this repo (v1.11 fix): the
    // Start/Upload buttons stay disabled while one runs, so the
    // same folder can never be started twice by accident.
    val hasActiveUpload = uploadJobs.any {
        it.owner == repo?.ownerLogin && it.repo == repo?.name &&
            (it.state == JobState.QUEUED || it.state == JobState.RUNNING)
    }
    var tab by remember { mutableStateOf(0) } // 0 = single file, 1 = whole folder
    var targetDir by remember(dir) { mutableStateOf(dir) }
    var singleUri by remember { mutableStateOf<Uri?>(null) }
    var singleName by remember { mutableStateOf("") }
    var singleError by remember { mutableStateOf<String?>(null) }

    // Pick up any job state written while the app was dead (a job
    // may have finished in the background — show it, don't stay
    // stuck on the old loading state).
    LaunchedEffect(Unit) { viewModel.refreshUploadJobs() }

    // Android 13+ needs this for upload notifications. The foreground
    // notification still shows without it; this only asks once.
    val requestNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* result ignored — uploads work either way */ }
    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            // Keep the permission so the background worker can still
            // read the file if the app is killed mid-upload.
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                // Some providers do not grant persistable permission;
                // the upload still works while the app is alive.
            }
            singleUri = uri
            singleName = displayName(context, uri)
            singleError = null
        }
    }
    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            // Keep the permission so the upload can still read the
            // folder if the app is backgrounded mid-upload.
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                // Some pickers do not grant persistable permission;
                // the upload still works while the app is alive.
            }
            viewModel.prepareBulkUpload(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Upload to ${repo?.name ?: ""}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        // One LazyColumn for the whole screen (v1.6 fix): the old
        // root Column never scrolled, so the bottom content
        // (progress, background jobs) was cut off and unreachable.
        // Every section is an item here, so everything scrolls.
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            item {
                Text(
                    "Branch: $branch · Destination folder: ${targetDir.ifBlank { "(repo root)" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
            item {
                OutlinedTextField(
                    value = targetDir,
                    onValueChange = { targetDir = it },
                    label = { Text("Destination folder in repo (blank = root)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
            item {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Single file") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Whole folder") })
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }

            if (tab == 0) {
                // ---------------- Single file ----------------
                item {
                    OutlinedButton(
                        onClick = { pickFile.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.FileUpload, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (singleUri == null) "Choose a file" else singleName)
                    }
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
                item {
                    Text(
                        "Files upload in the background (one commit for the whole folder). Big folders may pause briefly when GitHub rate-limits uploads — the app waits and continues automatically, so do not cancel it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
                // Upload method (v1.10): the user picks one per
                // upload — Standard (API), Direct (1 request, single
                // file only, fastest for one file), Fast (git push,
                // fastest for big folders). The choice is remembered.
                item {
                    UploadMethodSelector(
                        selected = uploadMethod,
                        singleFile = true,
                        onSelect = { viewModel.setUploadMethod(it) }
                    )
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
                item {
                    Button(
                        onClick = {
                            val uri = singleUri ?: return@Button
                            ensureNotificationPermission()
                            viewModel.uploadSingleFile(uri, singleName, targetDir) { err ->
                                singleError = err
                            }
                        },
                        enabled = singleUri != null && uploadState !is UploadState.Collecting && !hasActiveUpload,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Upload file") }
                }
                val singleErrorMessage = singleError
                if (singleErrorMessage != null) item { ErrorText(singleErrorMessage) }
            } else {
                // ---------------- Whole folder (bulk) ----------------
                item {
                    OutlinedButton(
                        onClick = { pickFolder.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.DriveFolderUpload, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose a folder")
                    }
                }
                item { Spacer(modifier = Modifier.height(8.dp)) }
                item {
                    Text(
                        "The folder's exact structure — every subfolder, every file name — is recreated in the repo in ONE commit. " +
                            "Empty folders get a .gitkeep so they survive. .git is skipped. " +
                            "Speed comes from parallel blob uploads (up to 4 at once). " +
                            "Uploads run in the background — you can leave the app, and if an upload stops it resumes from where it left off.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
                if (bulkFiles.isNotEmpty()) {
                    val totalBytes = bulkFiles.sumOf { it.size }
                    item {
                        Text(
                            "${bulkFiles.size} files · ${formatSize(totalBytes)}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    // Upload method (v1.10): Standard (API) or Fast
                    // (git push — one packfile, fastest for big
                    // folders). Direct is single-file only.
                    item {
                        UploadMethodSelector(
                            selected = uploadMethod,
                            singleFile = false,
                            onSelect = { viewModel.setUploadMethod(it) }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    item {
                        Button(
                            onClick = {
                                ensureNotificationPermission()
                                viewModel.startBulkUpload(targetDir)
                            },
                            enabled = uploadState !is UploadState.Collecting && !hasActiveUpload,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (hasActiveUpload) "Upload already running…" else "Start bulk upload") }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    item { Text("Preview (first 20):", style = MaterialTheme.typography.labelMedium) }
                    // Keys are prefixed "preview:" (v1.7 fix): the
                    // Running list below shows the SAME files with
                    // the same relativePath, and this whole screen
                    // is one LazyColumn — an unprefixed key here
                    // collided with the Running list's key and
                    // crashed the app with "Key ... was already used".
                    items(bulkFiles.take(20), key = { "preview:${it.relativePath}" }) { file ->
                        Text(
                            file.relativePath,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (bulkFiles.size > 20) {
                        item { Text("…and ${bulkFiles.size - 20} more", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }

            // ---------------- Shared progress / result ----------------
            when (val state = uploadState) {
                is UploadState.Collecting -> {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(state.message)
                        }
                    }
                }
                is UploadState.Running -> {
                    item {
                        Text(
                            "Uploading… ${state.done} done · ${state.failed} failed · ${state.total} total",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    // Current phase (v1.11): during a Fast git push no
                    // file is DONE until the push lands — show what
                    // the push is doing instead of "0 done".
                    if (state.statusMessage != null) {
                        item {
                            Text(
                                state.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    // Live byte progress (v1.4): the bar moves while a
                    // big file is still sending, instead of sitting at
                    // 0% until the file finishes.
                    if (state.totalBytes > 0) {
                        item {
                            LinearProgressIndicator(
                                progress = {
                                    (state.uploadedBytes.toFloat() / state.totalBytes).coerceIn(0f, 1f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item { Spacer(modifier = Modifier.height(4.dp)) }
                        item {
                            Text(
                                "${formatSize(state.uploadedBytes)} of ${formatSize(state.totalBytes)}" +
                                    (state.etaSeconds?.let { " · ${formatEta(it)} left" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                    }
                    if (state.folders.isNotEmpty()) {
                        item { FoldersSummary(state.folders) }
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                    }
                    // Keys are prefixed "running:" (v1.7 fix): the
                    // bulk preview above shows the SAME files with
                    // the same relativePath in this one LazyColumn.
                    items(state.files, key = { "running:${it.relativePath}" }) { file ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (file.state) {
                                UploadFileState.DONE -> Icon(
                                    Icons.Filled.CheckCircle, contentDescription = "Done",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                UploadFileState.FAILED -> Icon(
                                    Icons.Filled.Error, contentDescription = "Failed",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                UploadFileState.UPLOADING -> CircularProgressIndicator(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(24.dp)
                                )
                                UploadFileState.QUEUED -> Icon(
                                    Icons.Filled.HourglassEmpty, contentDescription = "Queued",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(file.relativePath, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                                if (file.state == UploadFileState.UPLOADING && file.size > 0) {
                                    Text(
                                        "${formatSize(file.uploadedBytes)} of ${formatSize(file.size)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (file.error != null) {
                                    Text(file.error, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                is UploadState.Done -> {
                    item {
                        Text(state.message, color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    if (state.folders.isNotEmpty()) {
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                        item { FoldersSummary(state.folders, prefix = "Folders created") }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                viewModel.openUploadedFolder(state.targetDir)
                                onBack()
                            }) {
                                Text("Open folder")
                            }
                            if (state.commitUrl != null) {
                                OutlinedButton(onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.commitUrl)))
                                }) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("View commit")
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    item { TextButton(onClick = { viewModel.clearUpload() }) { Text("Upload another") } }
                }
                is UploadState.Error -> {
                    item { ErrorText(state.message) }
                    item {
                        OutlinedButton(onClick = { viewModel.retryFailedBulkUpload(targetDir) }) {
                            Text("Retry failed files")
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                    item { TextButton(onClick = { viewModel.clearUpload() }) { Text("Dismiss") } }
                }
                is UploadState.Idle -> Unit
            }

            // ---------------- Background upload jobs ----------------
            val jobsForRepo = uploadJobs
                .filter { it.owner == repo?.ownerLogin && it.repo == repo?.name }
                .sortedByDescending { it.updatedAt }
            if (jobsForRepo.isNotEmpty()) {
                item { Spacer(modifier = Modifier.height(16.dp)) }
                item { Text("Background uploads", style = MaterialTheme.typography.titleMedium) }
                item {
                    Text(
                        "Uploads keep running when you leave the app. If one stops, it resumes from where it left off — finished files are never uploaded again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item { Spacer(modifier = Modifier.height(8.dp)) }
                items(jobsForRepo.take(5), key = { it.id }) { job ->
                    UploadJobRow(job = job, viewModel = viewModel)
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

/** "About 1 min 20 sec" / "45 sec" for an ETA in seconds. */
private fun formatEta(seconds: Long): String {
    if (seconds < 60) return "about $seconds sec"
    val min = seconds / 60
    val sec = seconds % 60
    return if (sec == 0L) "about $min min" else "about $min min $sec sec"
}

@Composable
private fun UploadJobRow(job: UploadJob, viewModel: GitHubViewModel) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${if (job.kind == "bulk") "Folder" else "File"} · ${job.files.size} files",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    when (job.state) {
                        JobState.QUEUED -> "Queued"
                        JobState.RUNNING -> "Uploading"
                        JobState.DONE -> "Done"
                        JobState.FAILED -> "Failed"
                        JobState.CANCELLED -> "Cancelled"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = when (job.state) {
                        JobState.DONE -> MaterialTheme.colorScheme.primary
                        JobState.FAILED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = {
                    if (job.totalBytes > 0) {
                        (job.uploadedBytes.toFloat() / job.totalBytes).coerceIn(0f, 1f)
                    } else if (job.files.isEmpty()) {
                        0f
                    } else {
                        job.doneCount.toFloat() / job.files.size
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "${job.doneCount} done · ${job.failedCount} failed · ${job.files.size} total" +
                    if (job.totalBytes > 0) " · ${formatSize(job.uploadedBytes)} of ${formatSize(job.totalBytes)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (job.foldersCreated.isNotEmpty()) {
                FoldersSummary(job.foldersCreated)
            }
            if (job.state == JobState.FAILED && job.error != null) {
                Text(job.error, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (job.state == JobState.RUNNING || job.state == JobState.QUEUED) {
                    OutlinedButton(onClick = { viewModel.cancelUploadJob(job.id) }) {
                        Text("Cancel")
                    }
                }
                if (job.state == JobState.FAILED) {
                    Button(onClick = { viewModel.retryFailedBulkUpload(job.targetDir) }) {
                        Text("Retry failed")
                    }
                }
                if (job.state == JobState.DONE && job.commitUrl != null) {
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(job.commitUrl))
                        )
                    }) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("View commit")
                    }
                }
                if (job.state == JobState.DONE ||
                    job.state == JobState.FAILED ||
                    job.state == JobState.CANCELLED
                ) {
                    TextButton(onClick = { viewModel.deleteUploadJob(job.id) }) {
                        Text("Remove")
                    }
                }
            }
        }
    }
}

/**
 * Folders list, compact (v1.11 fix): the old code joined every
 * folder path into one giant Text — a 100-folder upload filled
 * the whole screen with an unreadable wall of paths (Hasan's
 * screenshot). Now it shows a count; tap Show to expand the
 * first 10 paths.
 */
@Composable
private fun FoldersSummary(folders: List<String>, prefix: String = "Folders") {
    if (folders.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$prefix: ${folders.size} folders",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Hide" else "Show")
            }
        }
        if (expanded) {
            folders.take(10).forEach { folder ->
                Text(
                    folder,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (folders.size > 10) {
                Text(
                    "…and ${folders.size - 10} more",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Upload method picker (v1.10). The user picks one per upload —
 * whichever they want to use at the time — and the choice is
 * remembered. Standard = REST Git Data API (reliable, resumable).
 * Direct = Contents API, one request = file + commit (fastest for
 * a single file; single-file tab only). Fast = real git push via
 * JGit, one compressed packfile (fastest for big folders, no REST
 * rate limit). If Fast fails the worker falls back to Standard.
 */
@Composable
private fun UploadMethodSelector(
    selected: UploadMethod,
    singleFile: Boolean,
    onSelect: (UploadMethod) -> Unit
) {
    Column {
        Text(
            "Upload method",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(8.dp))
        // Horizontally scrollable (v1.11 fix): the three chips did
        // not fit on a phone screen, so "Fast · git push" was
        // squeezed until its label wrapped over three lines.
        // Labels also never wrap (maxLines = 1).
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selected == UploadMethod.STANDARD,
                onClick = { onSelect(UploadMethod.STANDARD) },
                label = { Text("Standard", maxLines = 1) }
            )
            if (singleFile) {
                FilterChip(
                    selected = selected == UploadMethod.DIRECT,
                    onClick = { onSelect(UploadMethod.DIRECT) },
                    label = { Text("Direct · 1 request", maxLines = 1) }
                )
            }
            FilterChip(
                selected = selected == UploadMethod.FAST_PUSH,
                onClick = { onSelect(UploadMethod.FAST_PUSH) },
                label = { Text("Fast · git push", maxLines = 1) }
            )
        }
        Text(
            when (selected) {
                UploadMethod.STANDARD ->
                    "Reliable and resumable — the app retries GitHub's rate limit automatically."
                UploadMethod.DIRECT ->
                    "One request creates the file and its commit — the fastest way for a single file."
                UploadMethod.FAST_PUSH ->
                    "A real git push: the whole upload goes as one compressed packfile — fastest for big folders, no rate limit."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
