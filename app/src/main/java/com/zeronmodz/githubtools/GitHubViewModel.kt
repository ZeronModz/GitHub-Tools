package com.zeronmodz.githubtools

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.zeronmodz.githubtools.data.BulkUploader
import com.zeronmodz.githubtools.data.DeviceCode
import com.zeronmodz.githubtools.data.FileContent
import com.zeronmodz.githubtools.data.GhRepo
import com.zeronmodz.githubtools.data.GhUser
import com.zeronmodz.githubtools.data.GitHubApi
import com.zeronmodz.githubtools.data.JobState
import com.zeronmodz.githubtools.data.LocalFile
import com.zeronmodz.githubtools.data.SettingsStore
import com.zeronmodz.githubtools.data.TokenStore
import com.zeronmodz.githubtools.data.TreeEntry
import com.zeronmodz.githubtools.data.UploadFileProgress
import com.zeronmodz.githubtools.data.UploadFileState
import com.zeronmodz.githubtools.data.UploadJob
import com.zeronmodz.githubtools.data.UploadJobStore
import com.zeronmodz.githubtools.data.UploadWorker
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AuthState {
    data object SignedOut : AuthState
    data object Loading : AuthState
    data class SignedIn(val user: GhUser) : AuthState
    data class Error(val message: String) : AuthState
}

sealed interface UploadState {
    data object Idle : UploadState
    data class Collecting(val message: String) : UploadState
    data class Running(
        val total: Int,
        val done: Int,
        val failed: Int,
        val files: List<UploadFileProgress>
    ) : UploadState
    data class Done(val message: String, val commitUrl: String?) : UploadState
    data class Error(val message: String) : UploadState
}

/** Single ViewModel for the whole app — the screens are thin. */
class GitHubViewModel(application: Application) : AndroidViewModel(application) {

    val tokenStore = TokenStore(application)
    val settingsStore = SettingsStore(application)
    val api = GitHubApi { tokenStore.token }

    /** Background upload jobs (persisted, resumable). */
    val jobStore = UploadJobStore(application)
    val uploadJobs: StateFlow<List<UploadJob>> = jobStore.jobs

    /** Jobs already mirrored into the tree (loadTree runs once each). */
    private val treeRefreshedForJobs = mutableSetOf<String>()
    /** Jobs the user dismissed from the upload screen (stop mirroring). */
    private val acknowledgedJobs = mutableSetOf<String>()

    init {
        // Mirror the latest background job for the open repo into the
        // upload screen's state, and refresh the file tree once when
        // a job for the open repo finishes — the new files appear
        // without the user having to reload.
        viewModelScope.launch {
            jobStore.jobs.collect { jobs ->
                try {
                    val repo = _currentRepo.value ?: return@collect
                val latest = jobs
                    .filter { it.owner == repo.ownerLogin && it.repo == repo.name }
                    .maxByOrNull { it.updatedAt } ?: return@collect
                if (latest.id in acknowledgedJobs) return@collect
                val progress = latest.files.map { f ->
                    UploadFileProgress(f.relativePath, f.size, f.state, f.error)
                }
                when (latest.state) {
                    JobState.QUEUED, JobState.RUNNING -> {
                        _uploadState.value = UploadState.Running(
                            latest.files.size, latest.doneCount,
                            latest.failedCount, progress
                        )
                    }
                    JobState.DONE -> {
                        _uploadState.value = UploadState.Done(
                            "${latest.files.size} files uploaded in one commit.",
                            latest.commitUrl
                        )
                        if (treeRefreshedForJobs.add(latest.id)) loadTree()
                    }
                    JobState.FAILED -> {
                        _uploadState.value = UploadState.Error(
                            latest.error
                                ?: "${latest.failedCount} of ${latest.files.size} files failed."
                        )
                    }
                    JobState.CANCELLED -> {
                        _uploadState.value = UploadState.Idle
                    }
                }
                } catch (_: Throwable) {
                    // A bad persisted job must never kill the collector.
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Auth
    // ------------------------------------------------------------------
    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _deviceCode = MutableStateFlow<DeviceCode?>(null)
    val deviceCode: StateFlow<DeviceCode?> = _deviceCode.asStateFlow()
    private var devicePollJob: Job? = null

    fun checkSavedToken() {
        val token = tokenStore.token ?: return
        _authState.value = AuthState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val user = api.getUser()
                _authState.value = AuthState.SignedIn(user)
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.message ?: "Sign-in failed")
            }
        }
    }

    /** Any token type: classic PAT, fine-grained PAT, OAuth token, GitHub App token. */
    fun signInWithToken(token: String, kind: String) {
        val clean = token.trim()
        if (clean.isEmpty()) {
            _authState.value = AuthState.Error("Paste a token first.")
            return
        }
        tokenStore.token = clean
        tokenStore.tokenKind = kind
        _authState.value = AuthState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val user = api.getUser()
                _authState.value = AuthState.SignedIn(user)
            } catch (e: Exception) {
                tokenStore.clear()
                _authState.value = AuthState.Error(e.message ?: "Sign-in failed")
            }
        }
    }

    /** OAuth Device Flow: shows a user code, then polls until authorised. */
    fun startDeviceFlow(clientId: String) {
        if (clientId.isBlank()) {
            _authState.value = AuthState.Error(
                "Set your OAuth App client ID in Settings first (GitHub → Settings → Developer settings → OAuth Apps)."
            )
            return
        }
        _authState.value = AuthState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val code = api.requestDeviceCode(clientId)
                _deviceCode.value = code
                _authState.value = AuthState.SignedOut // stay on auth screen, show code
                devicePollJob = viewModelScope.launch(Dispatchers.IO) {
                    val deadline = System.currentTimeMillis() + code.expiresInSeconds * 1000L
                    while (System.currentTimeMillis() < deadline) {
                        delay(code.intervalSeconds * 1000L)
                        try {
                            val token = api.pollDeviceToken(clientId, code.deviceCode)
                            if (token != null) {
                                tokenStore.token = token
                                tokenStore.tokenKind = "device"
                                _deviceCode.value = null
                                val user = api.getUser()
                                _authState.value = AuthState.SignedIn(user)
                                return@launch
                            }
                        } catch (e: Exception) {
                            _deviceCode.value = null
                            _authState.value = AuthState.Error(e.message ?: "Device flow failed")
                            return@launch
                        }
                    }
                    _deviceCode.value = null
                    _authState.value = AuthState.Error("Device code expired. Try again.")
                }
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.message ?: "Device flow failed")
            }
        }
    }

    fun cancelDeviceFlow() {
        devicePollJob?.cancel()
        devicePollJob = null
        _deviceCode.value = null
        _authState.value = AuthState.SignedOut
    }

    fun signOut() {
        devicePollJob?.cancel()
        tokenStore.clear()
        _authState.value = AuthState.SignedOut
        _repos.value = emptyList()
        _currentRepo.value = null
        _tree.value = emptyList()
    }

    // ------------------------------------------------------------------
    // Repositories
    // ------------------------------------------------------------------
    private val _repos = MutableStateFlow<List<GhRepo>>(emptyList())
    val repos: StateFlow<List<GhRepo>> = _repos.asStateFlow()
    private val _reposLoading = MutableStateFlow(false)
    val reposLoading: StateFlow<Boolean> = _reposLoading.asStateFlow()
    private val _reposError = MutableStateFlow<String?>(null)
    val reposError: StateFlow<String?> = _reposError.asStateFlow()
    private val _repoQuery = MutableStateFlow("")
    val repoQuery: StateFlow<String> = _repoQuery.asStateFlow()
    private var reposPage = 1
    private var reposHasMore = true

    fun setRepoQuery(q: String) { _repoQuery.value = q }

    fun loadRepos(refresh: Boolean = false) {
        if (_reposLoading.value) return
        if (refresh) {
            reposPage = 1
            reposHasMore = true
            // Do NOT clear _repos here: the old list stays visible while
            // page 1 loads, then it is replaced — no flash to an empty
            // screen, no spinner covering the list.
        }
        if (!reposHasMore) return
        _reposLoading.value = true
        _reposError.value = null
        val replace = refresh
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val page = api.listRepos(reposPage)
                if (page.size < 100) reposHasMore = false
                reposPage++
                if (replace) _repos.value = page else _repos.update { it + page }
            } catch (e: Exception) {
                _reposError.value = e.message ?: "Could not load repositories"
            } finally {
                _reposLoading.value = false
            }
        }
    }

    fun createRepo(name: String, description: String, isPrivate: Boolean, autoInit: Boolean, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val repo = api.createRepo(name, description, isPrivate, autoInit)
                _repos.update { listOf(repo) + it }
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Create failed") }
            }
        }
    }

    fun deleteRepo(repo: GhRepo, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteRepo(repo.ownerLogin, repo.name)
                _repos.update { it.filter { r -> r.id != repo.id } }
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Delete failed") }
            }
        }
    }

    fun toggleStar(repo: GhRepo, starred: Boolean, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.setStarred(repo.ownerLogin, repo.name, starred)
                // Update the list at once — the star icon and count must
                // change immediately, not only after a manual reload.
                _repos.update { list ->
                    list.map {
                        if (it.id == repo.id) it.copy(
                            stars = if (starred) it.stars + 1
                            else (it.stars - 1).coerceAtLeast(0)
                        ) else it
                    }
                }
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Star failed") }
            }
        }
    }

    // ------------------------------------------------------------------
    // Repo browser
    // ------------------------------------------------------------------
    private val _currentRepo = MutableStateFlow<GhRepo?>(null)
    val currentRepo: StateFlow<GhRepo?> = _currentRepo.asStateFlow()
    private val _branches = MutableStateFlow<List<String>>(emptyList())
    val branches: StateFlow<List<String>> = _branches.asStateFlow()
    private val _currentBranch = MutableStateFlow("")
    val currentBranch: StateFlow<String> = _currentBranch.asStateFlow()
    private val _tree = MutableStateFlow<List<TreeEntry>>(emptyList())
    val tree: StateFlow<List<TreeEntry>> = _tree.asStateFlow()
    private val _currentDir = MutableStateFlow("")
    val currentDir: StateFlow<String> = _currentDir.asStateFlow()
    private val _browserLoading = MutableStateFlow(false)
    val browserLoading: StateFlow<Boolean> = _browserLoading.asStateFlow()
    private val _browserError = MutableStateFlow<String?>(null)
    val browserError: StateFlow<String?> = _browserError.asStateFlow()

    /** Entries directly inside [dir] ("" = repo root), folders first. */
    fun childrenOf(dir: String): List<TreeEntry> {
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        return _tree.value.filter { entry ->
            entry.path.startsWith(prefix) &&
                !entry.path.removePrefix(prefix).contains("/")
        }.sortedWith(compareBy({ !it.isFolder }, { it.name.lowercase() }))
    }

    fun openRepo(repo: GhRepo) {
        _currentRepo.value = repo
        _currentDir.value = ""
        _currentBranch.value = repo.defaultBranch
        _branches.value = listOf(repo.defaultBranch)
        loadTree()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _branches.value = api.listBranches(repo.ownerLogin, repo.name)
            } catch (e: Exception) {
                // Branch list failing must not block browsing the default branch.
            }
        }
    }

    fun switchBranch(branch: String) {
        _currentBranch.value = branch
        _currentDir.value = ""
        loadTree()
    }

    fun openDir(dir: String) { _currentDir.value = dir }

    fun goUp() {
        val dir = _currentDir.value
        _currentDir.value = dir.substringBeforeLast('/', "")
    }

    fun loadTree() {
        val repo = _currentRepo.value ?: return
        val branch = _currentBranch.value.ifBlank { repo.defaultBranch }
        _browserLoading.value = true
        _browserError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _tree.value = api.getTree(repo.ownerLogin, repo.name, branch)
            } catch (e: Exception) {
                _browserError.value = e.message ?: "Could not load files"
            } finally {
                _browserLoading.value = false
            }
        }
    }

    // ------------------------------------------------------------------
    // File viewer + editor
    // ------------------------------------------------------------------
    private val _viewingFile = MutableStateFlow<FileContent?>(null)
    val viewingFile: StateFlow<FileContent?> = _viewingFile.asStateFlow()
    private val _viewerLoading = MutableStateFlow(false)
    val viewerLoading: StateFlow<Boolean> = _viewerLoading.asStateFlow()
    private val _viewerError = MutableStateFlow<String?>(null)
    val viewerError: StateFlow<String?> = _viewerError.asStateFlow()

    private val _editorPath = MutableStateFlow("")
    val editorPath: StateFlow<String> = _editorPath.asStateFlow()
    private val _editorText = MutableStateFlow("")
    val editorText: StateFlow<String> = _editorText.asStateFlow()
    private val _editorSha = MutableStateFlow<String?>(null)
    val editorSha: StateFlow<String?> = _editorSha.asStateFlow()
    private val _editorIsNew = MutableStateFlow(false)
    val editorIsNew: StateFlow<Boolean> = _editorIsNew.asStateFlow()
    private val _editorBusy = MutableStateFlow(false)
    val editorBusy: StateFlow<Boolean> = _editorBusy.asStateFlow()
    private val _editorMessage = MutableStateFlow<String?>(null)
    val editorMessage: StateFlow<String?> = _editorMessage.asStateFlow()

    fun openFile(path: String) {
        val repo = _currentRepo.value ?: return
        _viewingFile.value = null
        _viewerError.value = null
        _viewerLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _viewingFile.value = api.getFileContent(
                    repo.ownerLogin, repo.name, path, _currentBranch.value
                )
            } catch (e: Exception) {
                _viewerError.value = e.message ?: "Could not open file"
            } finally {
                _viewerLoading.value = false
            }
        }
    }

    fun startEditing(path: String, isNew: Boolean) {
        _editorPath.value = path
        _editorIsNew.value = isNew
        _editorMessage.value = null
        if (isNew) {
            _editorText.value = ""
            _editorSha.value = null
            return
        }
        val content = _viewingFile.value
        val bytes = content?.bytes
        if (content?.path == path && bytes != null) {
            _editorText.value = bytes.decodeToString()
            _editorSha.value = content.sha
        } else {
            openFile(path) // reload, then the editor screen re-reads viewingFile
        }
    }

    fun setEditorText(text: String) { _editorText.value = text }

    /** Save the editor (create or update) with a commit message. */
    fun saveEditedFile(message: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        val path = _editorPath.value
        val sha = if (_editorIsNew.value) null else _editorSha.value
        val bytes = _editorText.value.toByteArray(Charsets.UTF_8)
        _editorBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.putFileContent(
                    repo.ownerLogin, repo.name, path, _currentBranch.value,
                    bytes, message.ifBlank { "Update $path via GitHub Tools" }, sha
                )
                loadTree()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Save failed") }
            } finally {
                _editorBusy.value = false
            }
        }
    }

    fun createFolder(folderPath: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        val keepPath = folderPath.trim('/').let { "$it/.gitkeep" }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.putFileContent(
                    repo.ownerLogin, repo.name, keepPath, _currentBranch.value,
                    ByteArray(0), "Create folder $folderPath via GitHub Tools", null
                )
                loadTree()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Create folder failed") }
            }
        }
    }

    fun deleteFile(path: String, sha: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteFileContent(
                    repo.ownerLogin, repo.name, path, _currentBranch.value,
                    sha, "Delete $path via GitHub Tools"
                )
                loadTree()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Delete failed") }
            }
        }
    }

    /** Delete a whole folder (and everything in it) in ONE commit. */
    fun deleteFolder(folderPath: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteTreeEntry(
                    repo.ownerLogin, repo.name, _currentBranch.value,
                    folderPath, "Delete folder $folderPath via GitHub Tools"
                )
                loadTree()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Delete failed") }
            }
        }
    }

    /** Rename = fetch the bytes, create at the new path, delete the old one. */
    fun renameFile(oldPath: String, newPath: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val content = api.getFileContent(
                    repo.ownerLogin, repo.name, oldPath, _currentBranch.value
                )
                val bytes = content.bytes ?: api.downloadRaw(
                    repo.ownerLogin, repo.name, oldPath, _currentBranch.value
                )
                api.putFileContent(
                    repo.ownerLogin, repo.name, newPath, _currentBranch.value,
                    bytes, "Rename $oldPath to $newPath via GitHub Tools", null
                )
                api.deleteFileContent(
                    repo.ownerLogin, repo.name, oldPath, _currentBranch.value,
                    content.sha, "Rename $oldPath to $newPath via GitHub Tools"
                )
                loadTree()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Rename failed") }
            }
        }
    }

    // ------------------------------------------------------------------
    // Uploads
    // ------------------------------------------------------------------
    private val _uploadState = MutableStateFlow<UploadState>(UploadState.Idle)
    val uploadState: StateFlow<UploadState> = _uploadState.asStateFlow()
    private val _bulkFiles = MutableStateFlow<List<LocalFile>>(emptyList())
    val bulkFiles: StateFlow<List<LocalFile>> = _bulkFiles.asStateFlow()
    private val _bulkProgress = MutableStateFlow<Map<String, UploadFileProgress>>(emptyMap())
    private var bulkRootName = ""

    fun clearUpload() {
        _uploadState.value = UploadState.Idle
        _bulkFiles.value = emptyList()
        _bulkProgress.value = mutableMapOf()
        // Stop mirroring the latest job into the upload state until a
        // new job starts — otherwise Dismiss would bounce straight
        // back to the job's Done/Error state.
        val repo = _currentRepo.value
        jobStore.jobs.value
            .filter { it.owner == repo?.ownerLogin && it.repo == repo?.name }
            .forEach { acknowledgedJobs += it.id }
    }

    /** Single file, as a one-file background job: the same resumable
        path as bulk uploads, so it also survives the app closing. */
    fun uploadSingleFile(uri: Uri, fileName: String, targetDir: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: return
        val app = getApplication<Application>()
        // Keep the read permission so the background worker can still
        // read the file if the app is killed mid-upload.
        try {
            app.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
            // Some providers do not grant persistable permission; the
            // upload still works while the app is alive.
        }
        val size = queryFileSize(uri)
        if (size > BulkUploader.MAX_BLOB_BYTES) {
            onDone("File is over GitHub's 100 MB blob limit")
            return
        }
        val targetPath = targetDir.trim('/').let {
            if (it.isEmpty()) fileName else "$it/$fileName"
        }
        // targetDir is "" here on purpose: the file's relativePath is
        // already the full target path, and commitFiles prefixes it
        // with targetDir — a non-empty one would double the folder.
        val job = UploadJob.fromLocalFiles(
            id = UUID.randomUUID().toString(),
            kind = "single",
            owner = repo.ownerLogin,
            repo = repo.name,
            branch = _currentBranch.value,
            targetDir = "",
            commitMessage = "Upload $fileName via GitHub Tools",
            files = listOf(
                LocalFile(
                    relativePath = targetPath,
                    displayName = fileName,
                    size = size,
                    uri = uri
                )
            )
        )
        jobStore.save(job)
        enqueueUploadJob(job.id)
        _uploadState.value = UploadState.Collecting("Starting upload…")
        onDone(null)
    }

    private fun queryFileSize(uri: Uri): Long {
        return try {
            getApplication<Application>().contentResolver
                .query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst() && index >= 0) cursor.getLong(index) else -1L
                } ?: -1L
        } catch (e: Exception) {
            -1L
        }
    }

    /** Step 1 of bulk upload: scan the picked folder (SAF). */
    fun prepareBulkUpload(rootUri: Uri) {
        _uploadState.value = UploadState.Collecting("Scanning folder…")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(
                    getApplication(), rootUri
                )
                bulkRootName = root?.name ?: "folder"
                val files = BulkUploader.collectFiles(getApplication(), rootUri)
                _bulkFiles.value = files
                _bulkProgress.value = files.associate { file ->
                    file.relativePath to UploadFileProgress(file.relativePath, file.size)
                }
                _uploadState.value = if (files.isEmpty()) {
                    UploadState.Error("That folder is empty (or only contains .git).")
                } else {
                    UploadState.Running(files.size, 0, 0, _bulkProgress.value.values.toList())
                }
            } catch (e: Exception) {
                _uploadState.value = UploadState.Error(e.message ?: "Could not read folder")
            }
        }
    }

    /** Step 2 of bulk upload: save a resumable job and hand it to
        WorkManager. The upload runs in the background from here —
        the screen only watches the job's progress. */
    fun startBulkUpload(targetDir: String) {
        val repo = _currentRepo.value ?: return
        val files = _bulkFiles.value
        if (files.isEmpty()) return
        val job = UploadJob.fromLocalFiles(
            id = UUID.randomUUID().toString(),
            kind = "bulk",
            owner = repo.ownerLogin,
            repo = repo.name,
            branch = _currentBranch.value,
            targetDir = targetDir,
            commitMessage = "Upload $bulkRootName (${files.size} files) via GitHub Tools",
            files = files
        )
        jobStore.save(job)
        enqueueUploadJob(job.id)
        _uploadState.value = UploadState.Running(
            files.size, 0, 0,
            files.map { UploadFileProgress(it.relativePath, it.size) }
        )
    }

    /** Retry only the files that failed last time. The job keeps its
        DONE files' blob shas, so the retry uploads just the failures. */
    fun retryFailedBulkUpload(targetDir: String) {
        val repo = _currentRepo.value ?: return
        val job = jobStore.jobs.value
            .filter { it.owner == repo.ownerLogin && it.repo == repo.name }
            .maxByOrNull { it.updatedAt }
            ?.takeIf { it.state == JobState.FAILED } ?: return
        val reset = job.copy(
            state = JobState.QUEUED,
            error = null,
            targetDir = targetDir,
            files = job.files.map { f ->
                if (f.state == UploadFileState.FAILED) {
                    f.copy(state = UploadFileState.QUEUED, error = null)
                } else {
                    f
                }
            }
        )
        acknowledgedJobs.remove(job.id)
        jobStore.save(reset)
        enqueueUploadJob(job.id, replace = true)
    }

    private fun enqueueUploadJob(jobId: String, replace: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_JOB_ID to jobId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .addTag("github-tools-upload")
            .build()
        WorkManager.getInstance(getApplication()).enqueueUniqueWork(
            jobId,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancelUploadJob(jobId: String) {
        WorkManager.getInstance(getApplication()).cancelUniqueWork(jobId)
        jobStore.get(jobId)?.let { jobStore.save(it.copy(state = JobState.CANCELLED)) }
    }

    fun deleteUploadJob(jobId: String) {
        WorkManager.getInstance(getApplication()).cancelUniqueWork(jobId)
        jobStore.delete(jobId)
        acknowledgedJobs.remove(jobId)
    }
}
