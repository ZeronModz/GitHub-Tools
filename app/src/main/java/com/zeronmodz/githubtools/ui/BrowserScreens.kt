package com.zeronmodz.githubtools.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Commit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatAlignLeft
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zeronmodz.githubtools.GitHubViewModel
import com.zeronmodz.githubtools.data.GhRepo
import com.zeronmodz.githubtools.data.ThemeMode
import com.zeronmodz.githubtools.data.TreeEntry
import io.github.rosemoe.sora.widget.CodeEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------
// Repo browser (folder tree)
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen(
    viewModel: GitHubViewModel,
    onOpenFile: () -> Unit,
    onEdit: () -> Unit,
    onUpload: () -> Unit,
    onOpenHub: () -> Unit = {},
    onDownloadZip: (GhRepo) -> Unit = {},
    onOpenContributors: (GhRepo) -> Unit = {},
    onBack: () -> Unit
) {
    val repo by viewModel.currentRepo.collectAsState()
    val watching by viewModel.watching.collectAsState()
    val branches by viewModel.branches.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    val dir by viewModel.currentDir.collectAsState()
    val loading by viewModel.browserLoading.collectAsState()
    val error by viewModel.browserError.collectAsState()
    var filter by remember { mutableStateOf("") }
    var branchMenu by remember { mutableStateOf(false) }
    var itemMenu by remember { mutableStateOf<TreeEntry?>(null) }
    var showNewFile by remember { mutableStateOf(false) }
    var showNewFolder by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf<TreeEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<TreeEntry?>(null) }
    var snack by remember { mutableStateOf<String?>(null) }

    val tree by viewModel.tree.collectAsState()
    val readmeMarkdown by viewModel.readmeMarkdown.collectAsState()
    val themeMode by viewModel.settingsStore.themeMode
        .collectAsState(initial = ThemeMode.SYSTEM)
    val isDark = effectiveDark(themeMode)
    val children = remember(tree, dir, filter) {
        viewModel.childrenOf(dir).filter {
            filter.isBlank() || it.name.contains(filter, ignoreCase = true)
        }
    }

    // System back (and the top-bar back arrow) goes UP one folder
    // first — only at the repo root does it leave the browser and go
    // back to the repository list. Previously any back press inside a
    // folder jumped straight out to the list.
    BackHandler(enabled = dir.isNotEmpty()) { viewModel.goUp() }

    // Snack messages clear themselves after a few seconds.
    LaunchedEffect(snack) {
        if (snack != null) {
            delay(4000)
            snack = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        repo?.fullName ?: "Repository",
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { if (dir.isNotEmpty()) viewModel.goUp() else onBack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadTree() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onOpenHub) {
                        Icon(Icons.Filled.Commit, contentDescription = "Commits, issues and pull requests")
                    }
                    IconButton(onClick = onUpload) {
                        Icon(Icons.Filled.Upload, contentDescription = "Upload")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // Branch selector
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Branch:", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = branch,
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { branchMenu = true }) {
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Branches")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { branchMenu = true }
                    )
                    DropdownMenu(expanded = branchMenu, onDismissRequest = { branchMenu = false }) {
                        branches.forEach { b ->
                            DropdownMenuItem(
                                text = { Text(b) },
                                onClick = {
                                    branchMenu = false
                                    viewModel.switchBranch(b)
                                }
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            // Breadcrumbs
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                TextButton(onClick = { viewModel.openDir("") }) { Text("Root") }
                if (dir.isNotEmpty()) {
                    var acc = ""
                    dir.split("/").forEach { segment ->
                        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        acc = if (acc.isEmpty()) segment else "$acc/$segment"
                        val target = acc
                        TextButton(onClick = { viewModel.openDir(target) }) { Text(segment) }
                    }
                }
            }

            // New file / folder + filter
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showNewFile = true }) {
                    Icon(Icons.Filled.NoteAdd, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("File")
                }
                Button(onClick = { showNewFolder = true }) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Folder")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                label = { Text("Filter in this folder") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))

            val browserErrorMessage = error
            if (browserErrorMessage != null) ErrorText(browserErrorMessage)
            val snackMessage = snack
            if (snackMessage != null) Text(snackMessage, color = MaterialTheme.colorScheme.primary)

            if (loading && children.isEmpty()) {
                LoadingBox()
            } else if (children.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("This folder is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // GitHub-style repo header (v1.8, repo root only):
                    // owner avatar, description, stars/forks/language
                    // — the way github.com shows a repo's about box.
                    // NOTE: repo is a delegated property (by
                    // collectAsState), so it does NOT smart-cast after
                    // a null check — use ?.let so currentRepo is a
                    // non-null GhRepo inside (v1.9 CI fix: 11 errors
                    // "Only safe (?.) calls are allowed on GhRepo?").
                    if (dir.isEmpty()) {
                        repo?.let { currentRepo ->
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!currentRepo.ownerAvatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = currentRepo.ownerAvatarUrl,
                                            contentDescription = currentRepo.ownerLogin,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            currentRepo.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (!currentRepo.description.isNullOrBlank()) {
                                            Text(
                                                currentRepo.description,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            listOfNotNull(
                                                if (currentRepo.private) "Private" else "Public",
                                                currentRepo.language,
                                                "★ ${currentRepo.stars}",
                                                "⑂ ${currentRepo.forks}",
                                                "Updated ${currentRepo.updatedAt.take(10)}"
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        // Repo tools (v1.10): Fork, Watch,
                                        // Download ZIP, Contributors. A FlowRow
                                        // (v1.11 fix): the old plain Row
                                        // squeezed the four buttons into the
                                        // narrow header column until
                                        // "Download ZIP" wrapped letter by
                                        // letter into a tall vertical pill
                                        // (Hasan's screenshot) — now the
                                        // buttons wrap whole onto the next
                                        // line instead.
                                        Spacer(modifier = Modifier.height(8.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.forkRepo(
                                                        currentRepo.ownerLogin,
                                                        currentRepo.name
                                                    ) { fork ->
                                                        if (fork != null) {
                                                            viewModel.openRepo(fork)
                                                        }
                                                    }
                                                }
                                            ) { Text("Fork", maxLines = 1) }
                                            OutlinedButton(
                                                onClick = {
                                                    viewModel.toggleWatch(
                                                        currentRepo.ownerLogin,
                                                        currentRepo.name
                                                    )
                                                }
                                            ) { Text(if (watching) "Unwatch" else "Watch", maxLines = 1) }
                                            OutlinedButton(
                                                onClick = { onDownloadZip(currentRepo) }
                                            ) { Text("Download ZIP", maxLines = 1) }
                                            OutlinedButton(
                                                onClick = { onOpenContributors(currentRepo) }
                                            ) { Text("Contributors", maxLines = 1) }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        }
                    }
                    items(children, key = { it.path }) { entry ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (entry.isFolder) {
                                        viewModel.openDir(entry.path)
                                    } else {
                                        viewModel.openFile(entry.path)
                                        onOpenFile()
                                    }
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Icon(
                                if (entry.isFolder) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                                contentDescription = null,
                                tint = if (entry.isFolder) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyLarge)
                                if (!entry.isFolder && entry.size != null) {
                                    Text(formatSize(entry.size), style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Box {
                                IconButton(onClick = { itemMenu = entry }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Actions")
                                }
                                DropdownMenu(
                                    expanded = itemMenu?.path == entry.path,
                                    onDismissRequest = { itemMenu = null }
                                ) {
                                    if (!entry.isFolder) {
                                        DropdownMenuItem(
                                            text = { Text("Edit") },
                                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                            onClick = {
                                                itemMenu = null
                                                viewModel.startEditing(entry.path, isNew = false)
                                                onEdit()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                            onClick = {
                                                itemMenu = null
                                                showRename = entry
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Delete") },
                                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                        onClick = {
                                            itemMenu = null
                                            confirmDelete = entry
                                        }
                                    )
                                }
                            }
                        }
                    }
                    // GitHub-style README (v1.8, repo root only): the
                    // README rendered below the file list, the way
                    // github.com shows it. Tapping "Open full README"
                    // opens the file in the viewer for the whole text.
                    val readmeText = readmeMarkdown
                    if (dir.isEmpty() && readmeText != null) {
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "README",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                )
                            ) {
                                Column(modifier = Modifier.padding(4.dp)) {
                                    MarkdownPreview(
                                        markdown = readmeText,
                                        isDark = isDark,
                                        colors = MaterialTheme.colorScheme,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(480.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    TextButton(
                                        onClick = {
                                            viewModel.openFile("README.md")
                                            onOpenFile()
                                        }
                                    ) { Text("Open full README") }
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }

    if (showNewFile) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFile = false },
            title = { Text("New file") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("File name, e.g. README.md") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showNewFile = false
                        val path = if (dir.isEmpty()) name.trim() else "$dir/${name.trim()}"
                        viewModel.startEditing(path, isNew = true)
                        onEdit()
                    }
                ) { Text("Create & edit") }
            },
            dismissButton = { TextButton(onClick = { showNewFile = false }) { Text("Cancel") } }
        )
    }

    if (showNewFolder) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolder = false },
            title = { Text("New folder") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Folder name") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showNewFolder = false
                        val path = if (dir.isEmpty()) name.trim() else "$dir/${name.trim()}"
                        viewModel.createFolder(path) { err ->
                            snack = err ?: "Folder created"
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolder = false }) { Text("Cancel") } }
        )
    }

    showRename?.let { entry ->
        var name by remember { mutableStateOf(entry.name) }
        AlertDialog(
            onDismissRequest = { showRename = null },
            title = { Text("Rename ${entry.name}") },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("New name") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && name != entry.name,
                    onClick = {
                        showRename = null
                        val parent = entry.path.substringBeforeLast('/', "")
                        val newPath = if (parent.isEmpty()) name.trim() else "$parent/${name.trim()}"
                        viewModel.renameFile(entry.path, newPath) { err ->
                            snack = err ?: "Renamed"
                        }
                    }
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { showRename = null }) { Text("Cancel") } }
        )
    }

    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (entry.isFolder) "Delete folder ${entry.name}?" else "Delete ${entry.name}?") },
            text = {
                Text(
                    if (entry.isFolder) "Everything inside this folder will be deleted in one commit."
                    else "This file will be deleted."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    if (entry.isFolder) {
                        viewModel.deleteFolder(entry.path) { err -> snack = err ?: "Folder deleted" }
                    } else {
                        viewModel.deleteFile(entry.path, entry.sha) { err -> snack = err ?: "File deleted" }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}

// ------------------------------------------------------------------
// File viewer (syntax-highlighted, line numbers)
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileViewerScreen(
    viewModel: GitHubViewModel,
    onEdit: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val repo by viewModel.currentRepo.collectAsState()
    val branch by viewModel.currentBranch.collectAsState()
    val file by viewModel.viewingFile.collectAsState()
    val loading by viewModel.viewerLoading.collectAsState()
    val error by viewModel.viewerError.collectAsState()
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var downloadError by remember { mutableStateOf<String?>(null) }
    val themeMode by viewModel.settingsStore.themeMode
        .collectAsState(initial = ThemeMode.SYSTEM)
    val isDark = effectiveDark(themeMode)

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val currentFile = file
        if (uri == null || currentFile == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            try {
                val bytes = currentFile.bytes ?: repo?.let {
                    viewModel.api.downloadRaw(it.ownerLogin, it.name, currentFile.path, branch)
                } ?: ByteArray(0)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { downloadError = e.message ?: "Download failed" }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        file?.path?.substringAfterLast('/') ?: "File",
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (file?.bytes != null) {
                        IconButton(onClick = {
                            val bytes = file?.bytes
                            if (bytes != null) {
                                clipboard.setText(AnnotatedString(bytes.decodeToString()))
                            }
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy")
                        }
                    }
                    IconButton(onClick = {
                        saveLauncher.launch(file?.path?.substringAfterLast('/') ?: "file")
                    }) {
                        Icon(Icons.Filled.Download, contentDescription = "Download")
                    }
                    if (file?.bytes != null && file?.isBinary == false) {
                        IconButton(onClick = {
                            file?.let { viewModel.startEditing(it.path, isNew = false) }
                            onEdit()
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            // Capture the states in locals: reading the StateFlow-backed
            // properties again inside each branch could observe a
            // different value mid-composition (e.g. file nulled by a
            // fresh openFile call) and crash on !!.
            val currentFile = file
            val viewerErrorMessage = error
            val downloadErrorMessage = downloadError
            when {
                loading -> LoadingBox()
                viewerErrorMessage != null -> ErrorText(viewerErrorMessage)
                downloadErrorMessage != null -> ErrorText(downloadErrorMessage)
                currentFile == null -> Text("No file selected.")
                // Media previews come before the binary branch: images,
                // video, audio and PDFs are all "binary" to the Contents
                // API, but they get a real previewer here.
                isImageFile(currentFile.path) &&
                    currentFile.size <= MEDIA_DOWNLOAD_LIMIT_BYTES ->
                    ImagePreviewer(viewModel, currentFile)
                isVideoFile(currentFile.path) || isAudioFile(currentFile.path) ->
                    MediaPreviewer(viewModel, currentFile)
                isPdfFile(currentFile.path) &&
                    currentFile.size <= MEDIA_DOWNLOAD_LIMIT_BYTES ->
                    PdfPreviewer(viewModel, currentFile)
                currentFile.isBinary || currentFile.bytes == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.InsertDriveFile, contentDescription = null, modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Binary or large file", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${currentFile.path}\n${formatSize(currentFile.size)} — too large or binary to preview here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = {
                            saveLauncher.launch(currentFile.path.substringAfterLast('/'))
                        }) { Text("Download file") }
                    }
                }
                else -> {
                    // Markdown / HTML get a rendered preview (v1.4) as
                    // well as the code view: Preview shows how the file
                    // looks, Code shows the source with highlighting.
                    val contentBytes = currentFile.bytes ?: ByteArray(0)
                    val contentText = contentBytes.decodeToString()
                    val ext = currentFile.path.substringAfterLast('.', "").lowercase()
                    val isMarkdown = ext == "md" || ext == "markdown"
                    val isHtml = ext == "html" || ext == "htm"
                    if (isMarkdown || isHtml) {
                        var showPreview by remember(currentFile.path) { mutableStateOf(true) }
                        Column(modifier = Modifier.fillMaxSize()) {
                            TabRow(selectedTabIndex = if (showPreview) 0 else 1) {
                                Tab(selected = showPreview, onClick = { showPreview = true }, text = { Text("Preview") })
                                Tab(selected = !showPreview, onClick = { showPreview = false }, text = { Text("Code") })
                            }
                            if (showPreview) {
                                if (isMarkdown) {
                                    MarkdownPreview(
                                        markdown = contentText,
                                        isDark = isDark,
                                        colors = MaterialTheme.colorScheme
                                    )
                                } else {
                                    val dir = currentFile.path.substringBeforeLast('/', "")
                                    val baseUrl = if (repo != null) {
                                        "https://raw.githubusercontent.com/${repo!!.ownerLogin}/${repo!!.name}/$branch/" +
                                            if (dir.isEmpty()) "" else "$dir/"
                                    } else {
                                        null
                                    }
                                    WebPreview(html = contentText, baseUrl = baseUrl)
                                }
                            } else {
                                SoraCodePreviewer(
                                    filePath = currentFile.path,
                                    text = contentText,
                                    isDark = isDark
                                )
                            }
                        }
                    } else {
                        // Text / code: sora-editor read-only previewer with
                        // Material-matched theme + syntax highlighting.
                        SoraCodePreviewer(
                            filePath = currentFile.path,
                            text = contentText,
                            isDark = isDark
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------
// Code editor
// ------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(viewModel: GitHubViewModel, onDone: () -> Unit) {
    val path by viewModel.editorPath.collectAsState()
    val text by viewModel.editorText.collectAsState()
    val isNew by viewModel.editorIsNew.collectAsState()
    val busy by viewModel.editorBusy.collectAsState()
    val viewingFile by viewModel.viewingFile.collectAsState()
    val themeMode by viewModel.settingsStore.themeMode
        .collectAsState(initial = ThemeMode.SYSTEM)
    val isDark = effectiveDark(themeMode)
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var showSave by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    // Markdown / HTML preview (v1.4): same rendered preview as the
    // viewer, but of the text being edited. The preview reads the
    // editor's live text when the tab is opened.
    val ext = path.substringAfterLast('.', "").lowercase()
    val isPreviewable = ext == "md" || ext == "markdown" || ext == "html" || ext == "htm"
    // XML / JSON can be auto-formatted (v1.5): pretty-print the
    // editor's current text in place.
    val isFormattable = ext == "xml" || ext == "json" || ext == "jsonc"
    var formatError by remember { mutableStateOf<String?>(null) }
    var showPreview by remember(path) { mutableStateOf(false) }
    var previewText by remember(path) { mutableStateOf("") }
    LaunchedEffect(showPreview) {
        if (showPreview) previewText = editorRef?.text.toString() ?: text
    }

    // If the editor opened before the file finished loading, fill the
    // text once the viewer fetch lands. SoraCodeEditor picks the new
    // text up — its editor is still empty at that point.
    LaunchedEffect(viewingFile) {
        val content = viewingFile
        val bytes = content?.bytes
        if (content != null && content.path == path && !isNew &&
            text.isEmpty() && bytes != null
        ) {
            viewModel.setEditorText(bytes.decodeToString())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${text.count { it == '\n' } + 1} lines · ${if (isNew) "new file" else "editing"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isFormattable) {
                        IconButton(onClick = {
                            val current = editorRef?.text.toString().ifEmpty { text }
                            val formatted = if (ext == "xml") {
                                CodeFormat.formatXml(current)
                            } else {
                                CodeFormat.formatJson(current)
                            }
                            if (formatted != null && formatted != current) {
                                editorRef?.setText(formatted)
                                formatError = null
                            } else if (formatted == null) {
                                formatError = "Could not format this file — check the syntax."
                            }
                        }) {
                            Icon(Icons.Filled.FormatAlignLeft, contentDescription = "Format code")
                        }
                    }
                    IconButton(onClick = { editorRef?.undo() }) {
                        Icon(Icons.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { editorRef?.redo() }) {
                        Icon(Icons.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(
                        onClick = { showSave = true },
                        enabled = !busy
                    ) {
                        if (busy) CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        else Icon(Icons.Filled.Check, contentDescription = "Save")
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
            val saveErrorMessage = saveError
            val formatErrorMessage = formatError
            if (saveErrorMessage != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ErrorText(saveErrorMessage)
                }
            }
            if (formatErrorMessage != null) {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ErrorText(formatErrorMessage)
                }
            }
            if (isPreviewable) {
                TabRow(selectedTabIndex = if (showPreview) 0 else 1) {
                    Tab(selected = showPreview, onClick = { showPreview = true }, text = { Text("Preview") })
                    Tab(selected = !showPreview, onClick = { showPreview = false }, text = { Text("Code") })
                }
            }
            if (showPreview && isPreviewable) {
                if (ext == "md" || ext == "markdown") {
                    MarkdownPreview(
                        markdown = previewText,
                        isDark = isDark,
                        colors = MaterialTheme.colorScheme
                    )
                } else {
                    WebPreview(html = previewText)
                }
            } else {
                // sora-editor: line numbers, syntax highlighting, undo/redo,
                // Material-matched theme. Keystrokes live in the editor,
                // not in Compose state — save reads editor.text.
                SoraCodeEditor(
                    filePath = path,
                    initialText = text,
                    isDark = isDark,
                    onEditorReady = { editorRef = it }
                )
            }
        }
    }

    if (showSave) {
        var message by remember {
            mutableStateOf(
                if (isNew) "Create $path via GitHub Tools" else "Update $path via GitHub Tools"
            )
        }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text("Commit message") },
            text = {
                OutlinedTextField(
                    value = message, onValueChange = { message = it },
                    label = { Text("Message") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSave = false
                    // Read the live text from the editor, then save
                    // through the same path as before.
                    viewModel.setEditorText(editorRef?.text.toString() ?: text)
                    viewModel.saveEditedFile(message) { err ->
                        if (err == null) onDone() else saveError = err
                    }
                }) { Text("Save & commit") }
            },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text("Cancel") } }
        )
    }
}
