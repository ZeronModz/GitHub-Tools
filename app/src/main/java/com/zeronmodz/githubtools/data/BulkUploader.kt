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
 *     time. This parallelism is what makes the upload fast, together
 *     with OkHttp pooling.
 *  3. Create ONE tree from all the blobs (chunked at 100 entries
 *     with base_tree chaining when the folder is huge), ONE commit
 *     on top of the branch head, and move the branch ref to it.
 *     The repo history gets exactly one commit for the whole folder.
 *
 * If some blobs fail, the rest still finish and the caller gets the
 * failure list so it can offer "retry failed only".
 */
object BulkUploader {

    /** Parallel blob uploads. 8 is the sweet spot: faster than
        serial, still polite to GitHub's secondary rate limits.
        (v1.1–v1.3 used 5; the "Fast uploads" setting picks 8.) */
    /**
     * Upload blobs in parallel. 4 at a time in "fast" mode (v1.9:
     * was 8 — 8 concurrent blob POSTs is fast enough to trip
     * GitHub's secondary rate limit on a big folder, which turned
     * the whole upload into failures; 4 is still fast but much
     * less likely to be throttled, and the retry in callJson
     * absorbs the occasional 403). The Git Data API has no bulk
     * blob endpoint — one POST per file is unavoidable — so the
     * speed limit is GitHub's, not the app's.
     */
    const val MAX_PARALLEL_BLOBS = 4
    /** Balanced (default) parallelism, for slow/flaky networks. */
    const val BALANCED_PARALLEL_BLOBS = 2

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
    // 2. Upload blobs in parallel (resumable: files whose sha is
    //    already known are skipped by the caller via [existingShas]).
    // ------------------------------------------------------------------

    /**
     * Uploads blobs for [files] that have no entry in [existingShas],
     * up to [maxParallel] at a time. [onFileState] is called for
     * every file as it starts/finishes/fails — the sha is passed on
     * DONE so the caller can persist it immediately (that is what
     * makes a killed upload resume without re-uploading files).
     * [onFileBytes] reports live byte progress per file
     * (bytesWritten, fileSize) so the UI progress bar actually
     * moves while a big file is still sending. Returns the full
     * sha map (existing + newly uploaded) and the failed paths.
     */
    suspend fun uploadBlobs(
        api: GitHubApi,
        context: Context,
        owner: String,
        repo: String,
        files: List<LocalFile>,
        existingShas: Map<String, String>,
        onFileState: (relativePath: String, state: UploadFileState, error: String?, sha: String?) -> Unit,
        maxParallel: Int = MAX_PARALLEL_BLOBS,
        onFileBytes: (relativePath: String, bytesWritten: Long, fileSize: Long) -> Unit = { _, _, _ -> }
    ): Pair<Map<String, String>, List<String>> {
        val tooBig = files.filter { it.size > MAX_BLOB_BYTES }
        if (tooBig.isNotEmpty()) {
            throw IllegalArgumentException(
                "These files are over GitHub's 100 MB blob limit: " +
                    tooBig.take(3).joinToString { it.relativePath }
            )
        }
        val blobShas = existingShas.toMutableMap()
        val failed = mutableListOf<String>()
        val semaphore = Semaphore(maxParallel)
        coroutineScope {
            val jobs = files
                .filter { it.relativePath !in existingShas }
                .map { file ->
                    async {
                        semaphore.withPermit {
                            onFileState(file.relativePath, UploadFileState.UPLOADING, null, null)
                            try {
                                val bytes = readBytes(context, file)
                                val sha = api.createBlob(owner, repo, bytes) { written, total ->
                                    // The request body is Base64 JSON
                                    // (~4/3 of the file); map the
                                    // fraction onto the file's own size.
                                    val mapped = if (total > 0) {
                                        (written * file.size / total).coerceAtMost(file.size)
                                    } else {
                                        0L
                                    }
                                    onFileBytes(file.relativePath, mapped, file.size)
                                }
                                synchronized(blobShas) { blobShas[file.relativePath] = sha }
                                onFileBytes(file.relativePath, file.size, file.size)
                                onFileState(file.relativePath, UploadFileState.DONE, null, sha)
                            } catch (e: Exception) {
                                synchronized(failed) { failed.add(file.relativePath) }
                                onFileState(
                                    file.relativePath,
                                    UploadFileState.FAILED,
                                    e.message ?: "Upload failed",
                                    null
                                )
                            }
                        }
                    }
                }
            jobs.forEach { it.await() }
        }
        return blobShas.toMap() to failed.sorted()
    }

    // ------------------------------------------------------------------
    // 3. One tree + one commit + move the branch ref.
    // ------------------------------------------------------------------

    /**
     * Creates ONE tree from [blobShas], ONE commit on top of the
     * branch head, and moves the branch ref to it. The repo history
     * gets exactly one commit for the whole upload.
     */
    suspend fun commitFiles(
        api: GitHubApi,
        owner: String,
        repo: String,
        branch: String,
        targetDir: String,
        files: List<LocalFile>,
        blobShas: Map<String, String>,
        commitMessage: String
    ): BulkUploadResult {
        val headSha = api.getBranchHeadSha(owner, repo, branch)
        val baseTreeSha = api.getCommitTreeSha(owner, repo, headSha)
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
}
