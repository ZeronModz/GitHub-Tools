package com.zeronmodz.githubtools.data

/** A GitHub user, from GET /user. */
data class GhUser(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
    val publicRepos: Int,
    val followers: Int,
    val following: Int,
    /** Commits to a repo (only set when listed as a contributor). */
    val contributions: Int = 0
)

/** A repository, from GET /user/repos. */
data class GhRepo(
    val id: Long,
    val name: String,
    val fullName: String,
    val ownerLogin: String,
    val description: String?,
    val private: Boolean,
    val fork: Boolean,
    val language: String?,
    val stars: Int,
    val forks: Int,
    val sizeKb: Int,
    val defaultBranch: String,
    val updatedAt: String,
    val htmlUrl: String,
    // Owner avatar (v1.6): shown in search result cards so it is
    // obvious whose repository it is.
    val ownerAvatarUrl: String? = null
)

/** One entry of a recursive git tree (GET /git/trees/{branch}?recursive=1). */
data class TreeEntry(
    val path: String,
    val type: String, // "blob" (file) or "tree" (folder)
    val sha: String,
    val size: Long?
) {
    val isFolder: Boolean get() = type == "tree"
    val name: String get() = path.substringAfterLast('/')
}

/** A file's content, from GET /contents/{path}. */
data class FileContent(
    val path: String,
    val sha: String,
    val size: Long,
    /** Raw bytes (Base64-decoded). Null when the file is too large to fetch. */
    val bytes: ByteArray?,
    /** True when the bytes look binary (NUL byte or known binary extension). */
    val isBinary: Boolean
)

/** An issue, from GET /repos/{owner}/{repo}/issues. */
data class GhIssue(
    val number: Int,
    val title: String,
    val body: String?,
    val state: String, // "open" / "closed"
    val authorLogin: String,
    val createdAt: String,
    val comments: Int,
    val labels: List<String>,
    val htmlUrl: String
)

/** A pull request, from GET /repos/{owner}/{repo}/pulls. */
data class GhPull(
    val number: Int,
    val title: String,
    val body: String?,
    val state: String, // "open" / "closed"
    val authorLogin: String,
    val createdAt: String,
    val headBranch: String,
    val baseBranch: String,
    val mergeable: Boolean?,
    val htmlUrl: String
)

/** A commit, from GET /repos/{owner}/{repo}/commits. */
data class GhCommit(
    val sha: String,
    val message: String,
    val authorName: String,
    val authorLogin: String?,
    val date: String,
    val htmlUrl: String
)

/** A release, from GET /repos/{owner}/{repo}/releases. */
data class GhRelease(
    val id: Long,
    val tagName: String,
    val name: String?,
    val body: String?,
    val draft: Boolean,
    val prerelease: Boolean,
    val createdAt: String,
    val htmlUrl: String
)

/** One file picked locally for upload. */
data class LocalFile(
    /** Path relative to the picked root folder, using '/' separators. */
    val relativePath: String,
    val displayName: String,
    val size: Long,
    /** How to read the bytes. SAF = read through ContentResolver. Null for in-memory entries. */
    val uri: android.net.Uri? = null,
    /** In-memory bytes (used for generated .gitkeep files for empty folders). */
    val inMemoryBytes: ByteArray? = null
)

/** Per-file state during a bulk upload. */
enum class UploadFileState { QUEUED, UPLOADING, DONE, FAILED }

data class UploadFileProgress(
    val relativePath: String,
    val size: Long,
    val state: UploadFileState = UploadFileState.QUEUED,
    val error: String? = null,
    /** Bytes already sent for this file (live progress, v1.4). */
    val uploadedBytes: Long = 0
)

data class BulkUploadResult(
    val totalFiles: Int,
    val uploadedFiles: Int,
    val failedFiles: List<String>,
    val commitSha: String?,
    val commitUrl: String?
)

/** OAuth Device Flow state (github.com/login/device/code). */
data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Int,
    val intervalSeconds: Int
)

/** One GitHub Actions workflow run (v1.6). */
data class GhWorkflowRun(
    val id: Long,
    val name: String,
    val headBranch: String?,
    val headSha: String,
    val status: String,
    val conclusion: String?,
    val createdAt: String,
    val htmlUrl: String,
    val runNumber: Int
)

/** One Actions workflow (for manual dispatch, v1.11). */
data class GhWorkflow(
    val id: Long,
    val name: String,
    val path: String,
    val state: String
)

/** One Actions secret — GitHub returns names only, never values (v1.6). */
data class GhSecret(
    val name: String,
    val createdAt: String,
    val updatedAt: String
)

/** Repo public key for encrypting a secret value (v1.6). */
data class GhSecretsPublicKey(
    val keyId: String,
    val key: String
)

/** One GitHub Gist (v1.7). Files are just their names — GitHub
    never returns a gist's content in the list call. */
data class GhGist(
    val id: String,
    val description: String?,
    val public: Boolean,
    val files: List<String>,
    val htmlUrl: String,
    val createdAt: String
)

/** One GitHub notification (v1.8). */
data class GhNotification(
    val id: String,
    val reason: String,
    val unread: Boolean,
    val subjectTitle: String,
    val subjectType: String,
    val repoFullName: String,
    val updatedAt: String
)

/** One code-search result (v1.8). */
data class GhCodeResult(
    val name: String,
    val path: String,
    val repoFullName: String,
    val repoOwnerAvatarUrl: String?,
    val htmlUrl: String
)
