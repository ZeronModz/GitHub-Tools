package com.zeronmodz.githubtools.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

/**
 * Bulk folder upload — the flagship feature.
 *
 * HOW IT WORKS (Git Data API, one commit for the whole folder):
 *  1. Traverse the picked folder recursively (SAF DocumentFile),
 *     keeping the EXACT relative paths and folder names. `.git/`
 *     is skipped (it is not part of the project). Empty folders get
 *     a generated `.gitkeep` so their structure survives on GitHub.
 *  2. Create one blob per file, up to [MAX_PARALLEL_BLOBS] at a
 *     time. This parallelism — not Shizuku, not anything else — is
 *     what makes the upload fast, together with OkHttp pooling.
 *  3. Create ONE tree from all the blobs (chunked at 100 entries
 *     with base_tree chaining when the folder is huge), ONE commit
 *     on top of the branch head, and move the branch ref to it.
 *     The repo history gets exactly one commit for the whole folder.
 *
 * If some blobs fail, the rest still finish and the caller gets the
 * failure list so it can offer "retry failed only".
 */
object BulkUploader {

    /** Parallel blob uploads. 5 is the sweet spot: faster than serial,
        still polite to GitHub's secondary rate limits. */
    private const val MAX_PARALLEL_BLOBS = 5

    /** A single file over 100 MB cannot be a blob — GitHub rejects it. */
    const val MAX_BLOB_BYTES: Long = 100L * 1024L * 1024L

    // ------------------------------------------------------------------
    // 1. Collect files from a SAF tree
    // ------------------------------------------------------------------

    /**
     * Recursively lists every file under [rootUri] (ACTION_OPEN_DOCUMENT_TREE).
     * Returns files with paths relative to the root, plus one generated
     * `.gitkeep` entry per empty folder so empty folders survive.
     */
    fun collectFiles(context: Context, rootUri: Uri): List<LocalFile> {
        val root = DocumentFile.fromTreeUri(context, rootUri) ?: return emptyList()
        val files = mutableListOf<LocalFile>()
        val emptyDirs = mutableListOf<String>()
        // Stack of (folder, relative path of the folder).
        val stack = ArrayDeque<Pair<DocumentFile, String>>()
        stack.addLast(root to "")
        while (stack.isNotEmpty()) {
            val (dir, relDir) = stack.removeLast()
            val children = try {
                dir.listFiles()
            } catch (e: Exception) {
                continue
            }
            var sawChild = false
            for (child in children) {
                val name = child.name ?: continue
                if (name == ".git") continue // never upload a .git directory
                sawChild = true
                val relPath = if (relDir.isEmpty()) name else "$relDir/$name"
                if (child.isDirectory) {
                    stack.addLast(child to relPath)
                } else if (child.isFile) {
                    files.add(
                        LocalFile(
                            relativePath = relPath,
                            displayName = name,
                            size = child.length(),
                            uri = child.uri
                        )
                    )
                }
            }
            if (!sawChild && relDir.isNotEmpty()) emptyDirs.add(relDir)
        }
        // .gitkeep for every empty folder (Git cannot track empty dirs).
        for (dir in emptyDirs) {
            files.add(
                LocalFile(
                    relativePath = "$dir/.gitkeep",
                    displayName = ".gitkeep",
                    size = 0,
                    uri = null,
                    inMemoryBytes = ByteArray(0)
                )
            )
        }
        return files.sortedBy { it.relativePath }
    }

    /** Reads one picked file's bytes (SAF stream, or in-memory). */
    fun readBytes(context: Context, file: LocalFile): ByteArray {
        file.inMemoryBytes?.let { return it }
        val uri = file.uri ?: return ByteArray(0)
        context.contentResolver.openInputStream(uri)?.use { input ->
            return input.readBytes()
        } ?: throw IllegalStateException("Could not open ${file.relativePath}")
    }

    // ------------------------------------------------------------------
    // 2+3. Upload blobs in parallel, then one tree + one commit
    // ------------------------------------------------------------------

    /**
     * Uploads [files] into [targetDir] ("" = repo root) on [branch].
     * [onFileState] is called for every file as it starts/finishes/fails.
     */
    suspend fun uploadFolder(
        api: GitHubApi,
        context: Context,
        owner: String,
        repo: String,
        branch: String,
        targetDir: String,
        files: List<LocalFile>,
        commitMessage: String,
        onFileState: (relativePath: String, state: UploadFileState, error: String?) -> Unit
    ): BulkUploadResult {
        require(files.isNotEmpty()) { "No files to upload" }
        val tooBig = files.filter { it.size > MAX_BLOB_BYTES }
        if (tooBig.isNotEmpty()) {
            throw IllegalArgumentException(
                "These files are over GitHub's 100 MB blob limit: " +
                    tooBig.take(3).joinToString { it.relativePath }
            )
        }
        val headSha = api.getBranchHeadSha(owner, repo, branch)
        val baseTreeSha = api.getCommitTreeSha(owner, repo, headSha)

        // Blobs in parallel, max 5 at a time.
        val blobShas = mutableMapOf<String, String>()
        val failed = mutableListOf<String>()
        val semaphore = Semaphore(MAX_PARALLEL_BLOBS)
        coroutineScope {
            val jobs = files.map { file ->
                async {
                    semaphore.withPermit {
                        onFileState(file.relativePath, UploadFileState.UPLOADING, null)
                        try {
                            val bytes = readBytes(context, file)
                            val sha = api.createBlob(owner, repo, bytes)
                            synchronized(blobShas) { blobShas[file.relativePath] = sha }
                            onFileState(file.relativePath, UploadFileState.DONE, null)
                        } catch (e: Exception) {
                            synchronized(failed) { failed.add(file.relativePath) }
                            onFileState(
                                file.relativePath,
                                UploadFileState.FAILED,
                                e.message ?: "Upload failed"
                            )
                        }
                    }
                }
            }
            jobs.forEach { it.await() }
        }
        if (failed.isNotEmpty()) {
            return BulkUploadResult(
                totalFiles = files.size,
                uploadedFiles = blobShas.size,
                failedFiles = failed.sorted(),
                commitSha = null,
                commitUrl = null
            )
        }

        val prefix = targetDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val entries = files.map { file ->
            JSONObject()
                .put("path", prefix + file.relativePath)
                .put("mode", "100644")
                .put("type", "blob")
                .put("sha", blobShas.getValue(file.relativePath))
        }
        val treeSha = api.createTree(owner, repo, baseTreeSha, entries)
        val commitSha = api.createCommit(owner, repo, commitMessage, treeSha, headSha)
        api.updateBranchRef(owner, repo, branch, commitSha)
        return BulkUploadResult(
            totalFiles = files.size,
            uploadedFiles = files.size,
            failedFiles = emptyList(),
            commitSha = commitSha,
            commitUrl = "https://github.com/$owner/$repo/commit/$commitSha"
        )
    }

    /**
     * Single large file upload (>1 MB) through the same blob/commit
     * path, so big files do not hit the Contents API's size limits.
     */
    suspend fun uploadSingleLargeFile(
        api: GitHubApi,
        context: Context,
        owner: String,
        repo: String,
        branch: String,
        targetPath: String,
        bytes: ByteArray,
        commitMessage: String
    ): String {
        require(bytes.size.toLong() <= MAX_BLOB_BYTES) {
            "File is over GitHub's 100 MB blob limit"
        }
        val headSha = api.getBranchHeadSha(owner, repo, branch)
        val baseTreeSha = api.getCommitTreeSha(owner, repo, headSha)
        val blobSha = api.createBlob(owner, repo, bytes)
        val entry = JSONObject()
            .put("path", targetPath.trim('/'))
            .put("mode", "100644")
            .put("type", "blob")
            .put("sha", blobSha)
        val treeSha = api.createTree(owner, repo, baseTreeSha, listOf(entry))
        val commitSha = api.createCommit(owner, repo, commitMessage, treeSha, headSha)
        api.updateBranchRef(owner, repo, branch, commitSha)
        return commitSha
    }
}
