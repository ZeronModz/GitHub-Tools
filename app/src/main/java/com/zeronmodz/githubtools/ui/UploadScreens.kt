package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DriveFolderUpload
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.zeronmodz.githubtools.data.UploadFileState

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
    var tab by remember { mutableStateOf(0) } // 0 = single file, 1 = whole folder
    var targetDir by remember(dir) { mutableStateOf(dir) }
    var singleUri by remember { mutableStateOf<Uri?>(null) }
    var singleName by remember { mutableStateOf("") }
    var singleError by remember { mutableStateOf<String?>(null) }

    val pickFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Text(
                "Branch: $branch · Destination folder: ${targetDir.ifBlank { "(repo root)" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = targetDir,
                onValueChange = { targetDir = it },
                label = { Text("Destination folder in repo (blank = root)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))

            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Single file") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Whole folder") })
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (tab == 0) {
                // ---------------- Single file ----------------
                OutlinedButton(
                    onClick = { pickFile.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.FileUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (singleUri == null) "Choose a file" else singleName)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Small files (≤ 1 MB) upload through the Contents API. Larger files use the blob/commit path — same result, one commit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        val uri = singleUri ?: return@Button
                        viewModel.uploadSingleFile(uri, singleName, targetDir) { err ->
                            singleError = err
                        }
                    },
                    enabled = singleUri != null && uploadState !is UploadState.Collecting,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Upload file") }
                if (singleError != null) ErrorText(singleError!!)
            } else {
                // ---------------- Whole folder (bulk) ----------------
                OutlinedButton(
                    onClick = { pickFolder.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.DriveFolderUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose a folder")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "The folder's exact structure — every subfolder, every file name — is recreated in the repo in ONE commit. " +
                        "Empty folders get a .gitkeep so they survive. .git is skipped. " +
                        "Speed comes from 5 parallel blob uploads, not from Shizuku.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (bulkFiles.isNotEmpty()) {
                    val totalBytes = bulkFiles.sumOf { it.size }
                    Text(
                        "${bulkFiles.size} files · ${formatSize(totalBytes)}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.startBulkUpload(targetDir) },
                        enabled = uploadState !is UploadState.Collecting,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Start bulk upload") }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Preview (first 20):", style = MaterialTheme.typography.labelMedium)
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(bulkFiles.take(20), key = { it.relativePath }) { file ->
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
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ---------------- Shared progress / result ----------------
            when (val state = uploadState) {
                is UploadState.Collecting -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(state.message)
                    }
                }
                is UploadState.Running -> {
                    Text(
                        "Uploading… ${state.done} done · ${state.failed} failed · ${state.total} total",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        items(state.files, key = { it.relativePath }) { file ->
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
                                    if (file.error != null) {
                                        Text(file.error, style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
                is UploadState.Done -> {
                    Text(state.message, color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium)
                    if (state.commitUrl != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.commitUrl)))
                        }) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("View commit on GitHub")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { viewModel.clearUpload() }) { Text("Upload another") }
                }
                is UploadState.Error -> {
                    ErrorText(state.message)
                    OutlinedButton(onClick = { viewModel.retryFailedBulkUpload(targetDir) }) {
                        Text("Retry failed files")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { viewModel.clearUpload() }) { Text("Dismiss") }
                }
                is UploadState.Idle -> Unit
            }
        }
    }
}
