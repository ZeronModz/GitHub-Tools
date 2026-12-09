package com.zeronmodz.githubtools

import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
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
import com.zeronmodz.githubtools.data.GhCodeResult
import com.zeronmodz.githubtools.data.GhCommit
import com.zeronmodz.githubtools.data.GhGist
import com.zeronmodz.githubtools.data.GhIssue
import com.zeronmodz.githubtools.data.GhNotification
import com.zeronmodz.githubtools.data.GhPull
import com.zeronmodz.githubtools.data.GhRelease
import com.zeronmodz.githubtools.data.GhRepo
import com.zeronmodz.githubtools.data.GhSecret
import com.zeronmodz.githubtools.data.GhUser
import com.zeronmodz.githubtools.data.GhWorkflow
import com.zeronmodz.githubtools.data.GhWorkflowRun
import com.zeronmodz.githubtools.data.GitHubApi
import com.zeronmodz.githubtools.data.RepoCloner
import com.zeronmodz.githubtools.data.SecretCrypto
import com.zeronmodz.githubtools.data.JobState
import com.zeronmodz.githubtools.data.LocalFile
import com.zeronmodz.githubtools.data.SettingsStore
import com.zeronmodz.githubtools.data.TokenStore
import com.zeronmodz.githubtools.data.TreeEntry
import com.zeronmodz.githubtools.data.UploadFileProgress
import com.zeronmodz.githubtools.data.UploadFileState
import com.zeronmodz.githubtools.data.UploadJob
import com.zeronmodz.githubtools.data.UploadMethod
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
    /** A token is saved — the app opens straight to Repos and the
        token is validated in the background (v1.4: no more
        token-screen flash + seconds of waiting on every launch). */
    data object TokenSaved : AuthState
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
        val files: List<UploadFileProgress>,
        /** Live byte progress + ETA (v1.4). */
        val uploadedBytes: Long = 0,
        val totalBytes: Long = 0,
        /** Seconds left, null while speed is unknown. */
        val etaSeconds: Long? = null,
        /** Folders this upload creates, in order. */
        val folders: List<String> = emptyList(),
        /** Current phase, e.g. "Copying files… 312 of 1109" or
            "Pushing to main…" (v1.11: shown while a Fast push runs,
            so the screen never sits at "0 done" looking stuck). */
        val statusMessage: String? = null
    ) : UploadState
    data class Done(
        val message: String,
        val commitUrl: String?,
        val folders: List<String> = emptyList(),
        val targetDir: String = ""
    ) : UploadState
    data class Error(val message: String) : UploadState
}

/** State of a "Clone repo" operation (v1.12). */
sealed interface CloneState {
    data object Idle : CloneState
    data class Running(val message: String) : CloneState
    data class Done(val repo: GhRepo) : CloneState
    data class Error(val message: String) : CloneState
}

/** Single ViewModel for the whole app — the screens are thin. */
class GitHubViewModel(application: Application) : AndroidViewModel(application) {

    val tokenStore = TokenStore(application)
    val settingsStore = SettingsStore(application)
    val api = GitHubApi { tokenStore.token }

    /** Background upload jobs (persisted, resumable). One shared
        store for the whole process — the worker and the UI see the
        same live list (v1.3's stuck screen was two separate
        instances, so progress never reached the UI). */
    val jobStore = UploadJobStore.getInstance(application)
    val uploadJobs: StateFlow<List<UploadJob>> = jobStore.jobs

    /** Re-read the jobs file (a job may have finished while the app
        was dead — the worker wrote it, the UI instance did not). */
    fun refreshUploadJobs() = jobStore.refresh()

    /** Last (uploadedBytes, timestamp) sample, for ETA speed. */
    private var lastEtaSample: Pair<Long, Long>? = null
    private var lastEtaSeconds: Long? = null

    /** Jobs already mirrored into the tree (loadTree runs once each). */
    private val treeRefreshedForJobs = mutableSetOf<String>()
    /** Jobs the user dismissed from the upload screen (stop mirroring). */
    private val acknowledgedJobs = mutableSetOf<String>()

    init {
        // Mirror the latest background job for the open repo into the
        // upload screen's state, and refresh the file tree once when
        // a job for the open repo finishes — the new files appear
        // without the user having to reload. (v1.4: the store is a
        // process singleton, so this actually sees the worker's live
        // progress — v1.3's two instances left it frozen at 0%.)
        viewModelScope.launch {
            jobStore.jobs.collect { jobs ->
                try {
                    val repo = _currentRepo.value ?: return@collect
                val latest = jobs
                    .filter { it.owner == repo.ownerLogin && it.repo == repo.name }
                    .maxByOrNull { it.updatedAt } ?: return@collect
                if (latest.id in acknowledgedJobs) return@collect
                val progress = latest.files.map { f ->
                    UploadFileProgress(
                        f.relativePath, f.size, f.state, f.error,
                        uploadedBytes = if (f.state == UploadFileState.DONE) f.size else f.uploadedBytes
                    )
                }
                when (latest.state) {
                    JobState.QUEUED, JobState.RUNNING -> {
                        val sent = latest.uploadedBytes
                        val total = latest.totalBytes
                        val eta = etaSeconds(sent, total)
                        _uploadState.value = UploadState.Running(
                            latest.files.size, latest.doneCount,
                            latest.failedCount, progress,
                            uploadedBytes = sent,
                            totalBytes = total,
                            etaSeconds = eta,
                            folders = latest.foldersCreated,
                            statusMessage = latest.statusMessage
                        )
                    }
                    JobState.DONE -> {
                        lastEtaSample = null
                        lastEtaSeconds = null
                        _uploadState.value = UploadState.Done(
                            "${latest.files.size} files uploaded in one commit.",
                            latest.commitUrl,
                            folders = latest.foldersCreated,
                            targetDir = latest.targetDir
                        )
                        if (treeRefreshedForJobs.add(latest.id)) loadTree()
                    }
                    JobState.FAILED -> {
                        lastEtaSample = null
                        lastEtaSeconds = null
                        _uploadState.value = UploadState.Error(
                            latest.error
                                ?: "${latest.failedCount} of ${latest.files.size} files failed."
                        )
                    }
                    JobState.CANCELLED -> {
                        lastEtaSample = null
                        lastEtaSeconds = null
                        _uploadState.value = UploadState.Idle
                    }
                }
                } catch (_: Throwable) {
                    // A bad persisted job must never kill the collector.
                }
            }
        }
    }

    /** ETA from the recent upload speed (bytes/sec over the last
        samples). Null while the speed is unknown. */
    private fun etaSeconds(sentBytes: Long, totalBytes: Long): Long? {
        val now = System.currentTimeMillis()
        val prev = lastEtaSample
        if (prev != null && totalBytes > 0 && sentBytes > prev.first) {
            val dt = (now - prev.second).coerceAtLeast(1)
            val speed = (sentBytes - prev.first) * 1000.0 / dt
            if (speed > 0) {
                lastEtaSeconds = ((totalBytes - sentBytes) / speed).toLong()
            }
        }
        lastEtaSample = sentBytes to now
        return lastEtaSeconds?.takeIf { sentBytes < totalBytes }
    }

    // ------------------------------------------------------------------
    // Repo hub: Issues, Pull Requests, Commits, Releases (v1.4)
    // ------------------------------------------------------------------

    private val _hubTab = MutableStateFlow(0)
    val hubTab: StateFlow<Int> = _hubTab.asStateFlow()

    private val _hubLoading = MutableStateFlow(false)
    val hubLoading: StateFlow<Boolean> = _hubLoading.asStateFlow()

    private val _hubError = MutableStateFlow<String?>(null)
    val hubError: StateFlow<String?> = _hubError.asStateFlow()

    private val _issues = MutableStateFlow<List<GhIssue>>(emptyList())
    val issues: StateFlow<List<GhIssue>> = _issues.asStateFlow()

    private val _pulls = MutableStateFlow<List<GhPull>>(emptyList())
    val pulls: StateFlow<List<GhPull>> = _pulls.asStateFlow()

    private val _commits = MutableStateFlow<List<GhCommit>>(emptyList())
    val commits: StateFlow<List<GhCommit>> = _commits.asStateFlow()

    private val _releases = MutableStateFlow<List<GhRelease>>(emptyList())
    val releases: StateFlow<List<GhRelease>> = _releases.asStateFlow()

    // Branches (v1.5): list / create / delete, as a hub tab.
    // (Named hubBranches: _branches already holds the browser's
    // branch list.)
    private val _hubBranches = MutableStateFlow<List<String>>(emptyList())
    val hubBranches: StateFlow<List<String>> = _hubBranches.asStateFlow()

    // Global repository search (v1.5). Query / sort / language live
    // in the ViewModel (v1.6 fix): the search text used to be local
    // to the screen, so going to a repo and back emptied the box
    // while the old results stayed on screen.
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // 0 = My Repos, 1 = GitHub (v1.6: two separate search sections).
    private val _searchTab = MutableStateFlow(0)
    val searchTab: StateFlow<Int> = _searchTab.asStateFlow()

    // GitHub search sort: null = best match, "stars", "forks", "updated".
    private val _searchSort = MutableStateFlow<String?>(null)
    val searchSort: StateFlow<String?> = _searchSort.asStateFlow()

    private val _searchLanguage = MutableStateFlow("")
    val searchLanguage: StateFlow<String> = _searchLanguage.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    private val _searchResults = MutableStateFlow<List<GhRepo>>(emptyList())
    val searchResults: StateFlow<List<GhRepo>> = _searchResults.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    // Gists + Starred repos (v1.7).
    private val _gists = MutableStateFlow<List<GhGist>>(emptyList())
    val gists: StateFlow<List<GhGist>> = _gists.asStateFlow()

    private val _gistsLoading = MutableStateFlow(false)
    val gistsLoading: StateFlow<Boolean> = _gistsLoading.asStateFlow()

    private val _gistsError = MutableStateFlow<String?>(null)
    val gistsError: StateFlow<String?> = _gistsError.asStateFlow()

    private val _starred = MutableStateFlow<List<GhRepo>>(emptyList())
    val starred: StateFlow<List<GhRepo>> = _starred.asStateFlow()

    private val _starredLoading = MutableStateFlow(false)
    val starredLoading: StateFlow<Boolean> = _starredLoading.asStateFlow()

    private val _starredError = MutableStateFlow<String?>(null)
    val starredError: StateFlow<String?> = _starredError.asStateFlow()

    /** Load the user's gists. */
    fun loadGists() {
        viewModelScope.launch(Dispatchers.IO) {
            _gistsLoading.value = true
            _gistsError.value = null
            try {
                _gists.value = api.listGists()
            } catch (e: Exception) {
                _gistsError.value = e.message ?: "Could not load gists"
            } finally {
                _gistsLoading.value = false
            }
        }
    }

    /** Create a gist, then refresh the list. */
    fun createGist(description: String, filename: String, content: String, public: Boolean, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.createGist(description, filename, content, public)
                loadGists()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Could not create gist") }
            }
        }
    }

    /** Delete a gist, then refresh the list. */
    fun deleteGist(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteGist(id)
                loadGists()
            } catch (e: Exception) {
                _gistsError.value = e.message ?: "Could not delete gist"
            }
        }
    }

    /** Load the repositories the user starred. */
    fun loadStarred() {
        viewModelScope.launch(Dispatchers.IO) {
            _starredLoading.value = true
            _starredError.value = null
            try {
                _starred.value = api.listStarred()
            } catch (e: Exception) {
                _starredError.value = e.message ?: "Could not load starred repos"
            } finally {
                _starredLoading.value = false
            }
        }
    }

    // Repo tools (v1.10): Fork, Watch/Unwatch, Contributors.
    private val _contributors = MutableStateFlow<List<GhUser>>(emptyList())
    val contributors: StateFlow<List<GhUser>> = _contributors.asStateFlow()
    private val _contributorsLoading = MutableStateFlow(false)
    val contributorsLoading: StateFlow<Boolean> = _contributorsLoading.asStateFlow()
    private val _contributorsError = MutableStateFlow<String?>(null)
    val contributorsError: StateFlow<String?> = _contributorsError.asStateFlow()
    private val _watching = MutableStateFlow(false)
    val watching: StateFlow<Boolean> = _watching.asStateFlow()
    private val _repoActionBusy = MutableStateFlow(false)
    val repoActionBusy: StateFlow<Boolean> = _repoActionBusy.asStateFlow()
    private val _repoActionMessage = MutableStateFlow<String?>(null)
    val repoActionMessage: StateFlow<String?> = _repoActionMessage.asStateFlow()

    fun clearRepoActionMessage() { _repoActionMessage.value = null }

    fun loadContributors(owner: String, repo: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _contributorsLoading.value = true
            _contributorsError.value = null
            try {
                _contributors.value = api.listContributors(owner, repo)
            } catch (e: Exception) {
                _contributorsError.value = e.message ?: "Could not load contributors"
            } finally {
                _contributorsLoading.value = false
            }
        }
    }

    fun refreshWatching(owner: String, repo: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _watching.value = try { api.isWatching(owner, repo) } catch (_: Exception) { false }
        }
    }

    fun forkRepo(owner: String, repo: String, onDone: (GhRepo?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            _repoActionBusy.value = true
            try {
                val fork = api.forkRepo(owner, repo)
                _repoActionMessage.value = "Forked to ${fork.fullName}"
                withContext(Dispatchers.Main) { onDone(fork) }
            } catch (e: Exception) {
                _repoActionMessage.value = e.message ?: "Fork failed"
                withContext(Dispatchers.Main) { onDone(null) }
            } finally {
                _repoActionBusy.value = false
            }
        }
    }

    fun toggleWatch(owner: String, repo: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _repoActionBusy.value = true
            try {
                if (_watching.value) {
                    api.unwatchRepo(owner, repo)
                    _watching.value = false
                    _repoActionMessage.value = "Stopped watching $repo"
                } else {
                    api.watchRepo(owner, repo)
                    _watching.value = true
                    _repoActionMessage.value = "Watching $repo"
                }
            } catch (e: Exception) {
                _repoActionMessage.value = e.message ?: "Could not change watch state"
            } finally {
                _repoActionBusy.value = false
            }
        }
    }

    /** Downloads the repo as a ZIP into the Downloads folder (v1.10). */
    fun downloadRepoZip(owner: String, repo: String, branch: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _repoActionBusy.value = true
            try {
                val bytes = api.downloadRepoZip(owner, repo, branch)
                val app = getApplication<Application>()
                val fileName = "$repo-$branch.zip"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = app.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                ) ?: throw IllegalStateException("Could not create $fileName in Downloads")
                app.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Could not write $fileName")
                _repoActionMessage.value = "Saved $fileName to Downloads"
            } catch (e: Exception) {
                _repoActionMessage.value = e.message ?: "Download failed"
            } finally {
                _repoActionBusy.value = false
            }
        }
    }

    // Notifications, code search, people (v1.8).
    private val _notifications = MutableStateFlow<List<GhNotification>>(emptyList())
    val notifications: StateFlow<List<GhNotification>> = _notifications.asStateFlow()

    private val _notificationsLoading = MutableStateFlow(false)
    val notificationsLoading: StateFlow<Boolean> = _notificationsLoading.asStateFlow()

    private val _notificationsError = MutableStateFlow<String?>(null)
    val notificationsError: StateFlow<String?> = _notificationsError.asStateFlow()

    private val _codeResults = MutableStateFlow<List<GhCodeResult>>(emptyList())
    val codeResults: StateFlow<List<GhCodeResult>> = _codeResults.asStateFlow()

    private val _codeSearching = MutableStateFlow(false)
    val codeSearching: StateFlow<Boolean> = _codeSearching.asStateFlow()

    private val _codeError = MutableStateFlow<String?>(null)
    val codeError: StateFlow<String?> = _codeError.asStateFlow()

    /** User search results (v1.11). */
    private val _userResults = MutableStateFlow<List<GhUser>>(emptyList())
    val userResults: StateFlow<List<GhUser>> = _userResults.asStateFlow()

    private val _usersSearching = MutableStateFlow(false)
    val usersSearching: StateFlow<Boolean> = _usersSearching.asStateFlow()

    private val _usersError = MutableStateFlow<String?>(null)
    val usersError: StateFlow<String?> = _usersError.asStateFlow()

    private val _followers = MutableStateFlow<List<GhUser>>(emptyList())
    val followers: StateFlow<List<GhUser>> = _followers.asStateFlow()

    private val _following = MutableStateFlow<List<GhUser>>(emptyList())
    val following: StateFlow<List<GhUser>> = _following.asStateFlow()

    private val _peopleLoading = MutableStateFlow(false)
    val peopleLoading: StateFlow<Boolean> = _peopleLoading.asStateFlow()

    private val _peopleError = MutableStateFlow<String?>(null)
    val peopleError: StateFlow<String?> = _peopleError.asStateFlow()

    /** Load the user's notifications. */
    fun loadNotifications() {
        viewModelScope.launch(Dispatchers.IO) {
            _notificationsLoading.value = true
            _notificationsError.value = null
            try {
                _notifications.value = api.listNotifications()
            } catch (e: Exception) {
                _notificationsError.value = e.message ?: "Could not load notifications"
            } finally {
                _notificationsLoading.value = false
            }
        }
    }

    /** Mark every notification as read, then refresh. */
    fun markAllNotificationsRead() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.markAllNotificationsRead()
                loadNotifications()
            } catch (e: Exception) {
                _notificationsError.value = e.message ?: "Could not mark notifications read"
            }
        }
    }

    /** Mark one notification as read and remove it from the list. */
    fun markNotificationRead(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.markNotificationRead(id)
                _notifications.value = _notifications.value.map {
                    if (it.id == id) it.copy(unread = false) else it
                }
            } catch (e: Exception) {
                _notificationsError.value = e.message ?: "Could not mark notification read"
            }
        }
    }

    /** Search code across GitHub (third Search tab). */
    fun searchCode(query: String) {
        val q = query.trim()
        if (q.isBlank()) {
            _codeResults.value = emptyList()
            _codeError.value = null
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _codeSearching.value = true
            _codeError.value = null
            try {
                _codeResults.value = api.searchCode(q)
            } catch (e: Exception) {
                _codeError.value = e.message ?: "Code search failed"
            } finally {
                _codeSearching.value = false
            }
        }
    }

    /** Search users on GitHub (v1.11). */
    fun searchUsers(query: String) {
        val q = query.trim()
        if (q.isBlank()) {
            _userResults.value = emptyList()
            _usersError.value = null
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _usersSearching.value = true
            _usersError.value = null
            try {
                _userResults.value = api.searchUsers(q)
            } catch (e: Exception) {
                _usersError.value = e.message ?: "User search failed"
            } finally {
                _usersSearching.value = false
            }
        }
    }

    /** Load followers + following. */
    fun loadPeople() {
        viewModelScope.launch(Dispatchers.IO) {
            _peopleLoading.value = true
            _peopleError.value = null
            try {
                _followers.value = api.listFollowers()
                _following.value = api.listFollowing()
            } catch (e: Exception) {
                _peopleError.value = e.message ?: "Could not load people"
            } finally {
                _peopleLoading.value = false
            }
        }
    }

    // GitHub Actions (v1.6): workflow runs + secrets, as hub tabs.
    private val _workflowRuns = MutableStateFlow<List<GhWorkflowRun>>(emptyList())
    val workflowRuns: StateFlow<List<GhWorkflowRun>> = _workflowRuns.asStateFlow()

    /** Workflows defined in the open repo (for manual dispatch, v1.11). */
    private val _workflows = MutableStateFlow<List<GhWorkflow>>(emptyList())
    val workflows: StateFlow<List<GhWorkflow>> = _workflows.asStateFlow()

    private val _secrets = MutableStateFlow<List<GhSecret>>(emptyList())
    val secrets: StateFlow<List<GhSecret>> = _secrets.asStateFlow()

    private val _issueFilter = MutableStateFlow("open")
    val issueFilter: StateFlow<String> = _issueFilter.asStateFlow()

    private val _pullFilter = MutableStateFlow("open")
    val pullFilter: StateFlow<String> = _pullFilter.asStateFlow()

    fun setHubTab(tab: Int) {
        _hubTab.value = tab
        loadHub()
    }

    fun setIssueFilter(state: String) {
        _issueFilter.value = state
        loadHub()
    }

    fun setPullFilter(state: String) {
        _pullFilter.value = state
        loadHub()
    }

    /** Load the current hub tab's data for the open repo. */
    fun loadHub() {
        val repo = _currentRepo.value ?: return
        val branch = _currentBranch.value
        viewModelScope.launch(Dispatchers.IO) {
            _hubLoading.value = true
            _hubError.value = null
            try {
                when (_hubTab.value) {
                    0 -> _commits.value = api.listCommits(repo.ownerLogin, repo.name, branch)
                    1 -> _issues.value = api.listIssues(repo.ownerLogin, repo.name, _issueFilter.value)
                    2 -> _pulls.value = api.listPulls(repo.ownerLogin, repo.name, _pullFilter.value)
                    3 -> _releases.value = api.listReleases(repo.ownerLogin, repo.name)
                    4 -> _hubBranches.value = api.listBranches(repo.ownerLogin, repo.name)
                    5 -> {
                        _workflowRuns.value = api.listWorkflowRuns(repo.ownerLogin, repo.name)
                        _workflows.value = api.listWorkflows(repo.ownerLogin, repo.name)
                    }
                    6 -> _secrets.value = api.listSecrets(repo.ownerLogin, repo.name)
                }
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not load"
            } finally {
                _hubLoading.value = false
            }
        }
    }

    /** Re-run the failed jobs of a workflow run, then refresh. */
    fun rerunWorkflow(runId: Long) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.rerunFailedJobs(repo.ownerLogin, repo.name, runId)
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not re-run"
            }
        }
    }

    /** Manually run a workflow on the current branch (v1.11). */
    fun dispatchWorkflow(workflowId: Long) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.dispatchWorkflow(
                    repo.ownerLogin, repo.name, workflowId,
                    _currentBranch.value.ifBlank { repo.defaultBranch }
                )
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not run workflow"
            }
        }
    }

    /** Cancel a queued or in-progress workflow run (v1.11). */
    fun cancelWorkflowRun(runId: Long) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.cancelWorkflowRun(repo.ownerLogin, repo.name, runId)
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not cancel run"
            }
        }
    }

    /** Create (or update) an Actions secret: fetch the repo public
        key, sealed-box encrypt the value, then PUT it. */
    fun createSecret(name: String, value: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: run { onDone("No repository selected"); return }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pub = api.getSecretsPublicKey(repo.ownerLogin, repo.name)
                val encrypted = SecretCrypto.encrypt(pub.key, value)
                api.putSecret(repo.ownerLogin, repo.name, name, encrypted, pub.keyId)
                loadHub()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Could not save secret") }
            }
        }
    }

    /** Delete an Actions secret, then refresh. */
    fun deleteSecret(name: String) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteSecret(repo.ownerLogin, repo.name, name)
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not delete secret"
            }
        }
    }

    /** Search tab: 0 = My Repos, 1 = GitHub. */
    fun setSearchTab(tab: Int) {
        _searchTab.value = tab
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** GitHub search sort (null = best match) — re-runs the search. */
    fun setSearchSort(sort: String?) {
        _searchSort.value = sort
        searchRepos(_searchQuery.value)
    }

    /** GitHub search language filter — re-runs the search. */
    fun setSearchLanguage(language: String) {
        _searchLanguage.value = language
        searchRepos(_searchQuery.value)
    }

    /** Create a branch from the current branch's head, then refresh. */
    fun createBranch(name: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: run { onDone("No repository selected"); return }
        val branch = _currentBranch.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val headSha = api.getBranchHeadSha(repo.ownerLogin, repo.name, branch)
                api.createBranch(repo.ownerLogin, repo.name, name, headSha)
                loadHub()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Could not create branch") }
            }
        }
    }

    /** Delete a branch, then refresh. The default branch cannot be deleted. */
    fun deleteBranch(name: String) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.deleteBranch(repo.ownerLogin, repo.name, name)
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not delete branch"
            }
        }
    }

    /** Search all public repositories by name / description / readme,
        with the current sort + language filters. */
    fun searchRepos(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _searchResults.value = emptyList()
            _searchError.value = null
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _searching.value = true
            _searchError.value = null
            try {
                _searchResults.value = api.searchRepositories(
                    query.trim(),
                    sort = _searchSort.value,
                    language = _searchLanguage.value.ifBlank { null }
                )
            } catch (e: Exception) {
                _searchError.value = e.message ?: "Search failed"
            } finally {
                _searching.value = false
            }
        }
    }

    /** Create an issue, then refresh the list right away. */
    fun createIssue(title: String, body: String, onDone: (String?) -> Unit) {
        val repo = _currentRepo.value ?: run { onDone("No repository selected"); return }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.createIssue(repo.ownerLogin, repo.name, title, body)
                loadHub()
                withContext(Dispatchers.Main) { onDone(null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onDone(e.message ?: "Could not create issue") }
            }
        }
    }

    /** Close / reopen an issue, then refresh the list right away. */
    fun setIssueState(number: Int, state: String) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.setIssueState(repo.ownerLogin, repo.name, number, state)
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not update issue"
            }
        }
    }

    /** Merge a pull request, then refresh the list right away. */
    fun mergePull(number: Int) {
        val repo = _currentRepo.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val merged = api.mergePull(repo.ownerLogin, repo.name, number)
                if (!merged) {
                    _hubError.value = "This pull request cannot be merged right now."
                }
                loadHub()
            } catch (e: Exception) {
                _hubError.value = e.message ?: "Could not merge pull request"
            }
        }
    }

    /** Open the folder an upload went to, so the new files are
        visible right away (v1.4: "upload howar por dekha jacche na"). */
    fun openUploadedFolder(targetDir: String) {
        openDir(targetDir)
        loadTree()
    }

    // ------------------------------------------------------------------
    // Auth
    // ------------------------------------------------------------------
    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _deviceCode = MutableStateFlow<DeviceCode?>(null)
    val deviceCode: StateFlow<DeviceCode?> = _deviceCode.asStateFlow()
    private var devicePollJob: Job? = null

    /** True when a token is saved (synchronous — no network). The
        app uses this to open straight to Repos on launch. */
    val hasSavedToken: Boolean get() = tokenStore.token != null

    fun checkSavedToken() {
        val token = tokenStore.token ?: return
        // Do NOT block the launch on the network: go to Repos now
        // (TokenSaved) and validate the token in the background.
        // v1.3 waited for getUser() on the token screen, so every
        // reopen showed the token screen + a few seconds of loading.
        _authState.value = AuthState.TokenSaved
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val user = api.getUser()
                _authState.value = AuthState.SignedIn(user)
            } catch (e: Exception) {
                val code = (e as? GitHubApi.ApiException)?.code
                if (code == 401 || code == 403) {
                    // Token is dead (revoked/expired) — forget it and
                    // ask for a new one. A plain network error keeps
                    // the token: the Repos screen shows its own retry.
                    tokenStore.clear()
                    _authState.value = AuthState.SignedOut
                } else {
                    _authState.value = AuthState.TokenSaved
                }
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

    // ---------------- Clone a repo into your own account (v1.12) ----------------

    /** Clone state, watched by the Search screen's clone dialog. */
    private val _cloneState = MutableStateFlow<CloneState>(CloneState.Idle)
    val cloneState: StateFlow<CloneState> = _cloneState.asStateFlow()

    fun clearCloneState() {
        _cloneState.value = CloneState.Idle
    }

    /**
     * Clone [source] into a FRESH repository in the user's account
     * — NOT a fork. The new repo gets the source's latest files in
     * one fresh commit by the user: no fork link, no stars, no
     * issues, no comments, no old history. [newName] must not
     * already exist in the account (GitHub answers 422 if it does).
     */
    fun cloneRepo(source: GhRepo, newName: String, private: Boolean) {
        val name = newName.trim()
        if (name.isBlank()) {
            _cloneState.value = CloneState.Error("Give the new repository a name.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _cloneState.value = CloneState.Running("Creating repository…")
            try {
                val user = api.getUser()
                val created = api.createRepo(
                    name,
                    "Cloned from ${source.fullName} via GitHub Tools",
                    private,
                    false
                )
                RepoCloner.cloneToNewRepo(
                    context = getApplication(),
                    token = tokenStore.token ?: "",
                    username = user.login,
                    sourceOwner = source.ownerLogin,
                    sourceRepo = source.name,
                    sourceBranch = source.defaultBranch.ifBlank { "main" },
                    newOwner = user.login,
                    newRepo = created.name,
                    onProgress = { message ->
                        _cloneState.value = CloneState.Running(message)
                    }
                )
                _cloneState.value = CloneState.Done(created)
                loadRepos(refresh = true)
            } catch (e: Exception) {
                _cloneState.value = CloneState.Error(e.message ?: "Clone failed")
            }
        }
    }

    /** Star state per repo id, checked against GitHub (v1.11 fix):
        the menu used to guess from the star COUNT, which is wrong
        for popular repos the user never starred. Absent = unknown
        (the UI falls back to the old heuristic until checked). */
    private val _starredMap = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val starredMap: StateFlow<Map<Long, Boolean>> = _starredMap.asStateFlow()

    /** Ask GitHub whether this repo is starred (called when its
        menu opens). Failures are silent — the UI keeps its fallback. */
    fun checkStarred(repo: GhRepo) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val starred = api.isStarred(repo.ownerLogin, repo.name)
                _starredMap.update { it + (repo.id to starred) }
            } catch (_: Exception) {
            }
        }
    }

    fun toggleStar(repo: GhRepo, starred: Boolean, onDone: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                api.setStarred(repo.ownerLogin, repo.name, starred)
                _starredMap.update { it + (repo.id to starred) }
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

    /** The repo-root README, rendered below the file list (v1.8). */
    private val _readmeMarkdown = MutableStateFlow<String?>(null)
    val readmeMarkdown: StateFlow<String?> = _readmeMarkdown.asStateFlow()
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
        refreshWatching(repo.ownerLogin, repo.name)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _branches.value = api.listBranches(repo.ownerLogin, repo.name)
            } catch (e: Exception) {
                // Branch list failing must not block browsing the default branch.
            }
        }
    }

    /** Open a repo by owner/name (v1.8: from a notification). */
    fun openRepoByName(owner: String, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val repo = api.getRepo(owner, name)
                withContext(Dispatchers.Main) { openRepo(repo) }
            } catch (e: Exception) {
                _browserError.value = e.message ?: "Could not open repository"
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
        _readmeMarkdown.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val tree = api.getTree(repo.ownerLogin, repo.name, branch)
                _tree.value = tree
                // GitHub-style repo page (v1.8): load the README at
                // the repo root so the browser can render it below
                // the file list, the way github.com does.
                val readmePath = tree.firstOrNull { entry ->
                    !entry.isFolder && !entry.path.contains('/') &&
                        (entry.name.equals("README.md", ignoreCase = true) ||
                            entry.name.equals("README.markdown", ignoreCase = true) ||
                            entry.name.equals("README", ignoreCase = true))
                }?.path
                if (readmePath != null) {
                    try {
                        val content = api.getFileContent(repo.ownerLogin, repo.name, readmePath, branch)
                        val bytes = content.bytes
                        if (bytes != null && !content.isBinary) {
                            _readmeMarkdown.value = String(bytes, Charsets.UTF_8)
                        }
                    } catch (e: Exception) {
                        // A README that fails to load must not block
                        // the file list — it just stays hidden.
                    }
                }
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

    /** Upload method the user picked (v1.10) — Standard / Direct /
        Fast push. Loaded from SettingsStore (remembered choice) and
        changeable on every upload from the Upload screen. */
    private val _uploadMethod = MutableStateFlow(UploadMethod.STANDARD)
    val uploadMethod: StateFlow<UploadMethod> = _uploadMethod.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.uploadMethod.collect { name ->
                _uploadMethod.value = UploadMethod.fromName(name)
            }
        }
    }

    fun setUploadMethod(method: UploadMethod) {
        _uploadMethod.value = method
        viewModelScope.launch { settingsStore.setUploadMethod(method) }
    }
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
        uploadSingleFile(uri, fileName, targetDir, _uploadMethod.value, onDone)
    }

    fun uploadSingleFile(
        uri: Uri, fileName: String, targetDir: String,
        method: UploadMethod, onDone: (String?) -> Unit
    ) {
        val repo = _currentRepo.value ?: return
        // v1.11: never start a second upload while one is already
        // running for this repo — the same file would upload twice.
        if (hasActiveUploadJob(repo)) {
            onDone("An upload is already running for this repo — wait for it to finish or cancel it.")
            return
        }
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
            uploadMethod = method,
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
        startBulkUpload(targetDir, _uploadMethod.value)
    }

    fun startBulkUpload(targetDir: String, method: UploadMethod) {
        val repo = _currentRepo.value ?: return
        val files = _bulkFiles.value
        if (files.isEmpty()) return
        // v1.11: never start a second upload while one is already
        // running for this repo — the same folder would upload
        // again (and again), each time creating another commit.
        // This is the "folder uploads many times" bug: the Start
        // button used to stay enabled while a job ran, so every
        // tap created a NEW job (new UUID) and a NEW worker.
        if (hasActiveUploadJob(repo)) return
        val job = UploadJob.fromLocalFiles(
            id = UUID.randomUUID().toString(),
            kind = "bulk",
            owner = repo.ownerLogin,
            repo = repo.name,
            branch = _currentBranch.value,
            targetDir = targetDir,
            commitMessage = "Upload $bulkRootName (${files.size} files) via GitHub Tools",
            uploadMethod = method,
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

    /** True if an upload is already queued/running for this repo
        (v1.11 duplicate-upload guard). */
    private fun hasActiveUploadJob(repo: GhRepo): Boolean =
        jobStore.jobs.value.any {
            it.owner == repo.ownerLogin && it.repo == repo.name &&
                (it.state == JobState.QUEUED || it.state == JobState.RUNNING)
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

    /** Delete every background upload job (finished/failed list). */
    fun clearUploadHistory() {
        uploadJobs.value.forEach { job ->
            WorkManager.getInstance(getApplication()).cancelUniqueWork(job.id)
            jobStore.delete(job.id)
            acknowledgedJobs.remove(job.id)
        }
        _uploadState.value = UploadState.Idle
    }
}
