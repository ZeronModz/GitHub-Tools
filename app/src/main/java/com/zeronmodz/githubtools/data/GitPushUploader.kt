package com.zeronmodz.githubtools.data

import android.content.Context
import java.io.File
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.ProgressMonitor
import org.eclipse.jgit.transport.PushResult
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider

/**
 * Fast folder/file upload with a real `git push` (v1.10).
 *
 * Why this exists: the REST Git Data API needs ONE blob POST per
 * file — a 1109-file folder is 1109 requests, and GitHub answers
 * that velocity with a secondary rate limit (403). A real git push
 * sends the whole folder as ONE compressed packfile in ONE request,
 * so it is far faster for big folders and never hits the REST rate
 * limit. This is the same thing `git push` does from a computer.
 *
 * How it works:
 *  1. Shallow-clone the target branch (depth 1 — only the latest
 *     commit, so the download is small). If the repo is empty or
 *     the branch does not exist yet, start a fresh local repo
 *     instead (Git.init).
 *  2. Copy the picked files into the working tree under targetDir,
 *     preserving their exact relative structure.
 *  3. `git add` + `git commit` with the user's message.
 *  4. `git push` to the branch with the GitHub token as the
 *     password (UsernamePasswordCredentialsProvider).
 *
 * The REST upload (BulkUploader) is NOT replaced — it stays as the
 * Standard method, and this is the Fast method. If the push fails
 * for any reason the caller falls back to the REST upload, so a
 * JGit problem can never leave the user with no way to upload.
 *
 * Auth: GitHub accepts a personal access token as the HTTPS
 * password. The username is the GitHub login (or "x-access-token"
 * when the login is unknown — GitHub accepts either).
 */
object GitPushUploader {

    data class PushOutcome(
        val commitSha: String,
        val commitUrl: String,
        val filesPushed: Int
    )

    /**
     * Pushes [files] into [owner]/[repo] on [branch] under
     * [targetDir]. [readBytes] reads one picked file's content
     * (SAF stream or in-memory). [onProgress] gets a 0..1 fraction
     * and a short status line for the UI/notification. Runs on a
     * background thread (blocking JGit calls) — call from
     * Dispatchers.IO. Throws on failure; the caller falls back to
     * the REST upload.
     */
    fun pushFiles(
        context: Context,
        token: String,
        username: String,
        owner: String,
        repo: String,
        branch: String,
        targetDir: String,
        files: List<LocalFile>,
        commitMessage: String,
        readBytes: (LocalFile) -> ByteArray,
        onProgress: (fraction: Float, status: String) -> Unit = { _, _ -> }
    ): PushOutcome {
        val remoteUrl = "https://github.com/$owner/$repo.git"
        val creds = UsernamePasswordCredentialsProvider(
            username.ifBlank { "x-access-token" }, token
        )
        val workDir = File(context.cacheDir, "gitpush-$repo-${System.currentTimeMillis()}")
        try {
            onProgress(0.05f, "Preparing fast upload…")
            val git = cloneOrInit(workDir, remoteUrl, branch, creds, onProgress)
            try {
                // Copy the picked files into the working tree.
                val prefix = targetDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
                var copied = 0
                for (file in files) {
                    val dest = File(workDir, prefix + file.relativePath)
                    dest.parentFile?.mkdirs()
                    dest.writeBytes(readBytes(file))
                    copied++
                    if (copied % 25 == 0) {
                        onProgress(
                            0.15f + 0.25f * (copied.toFloat() / files.size),
                            "Copying files… $copied of ${files.size}"
                        )
                    }
                }
                onProgress(0.45f, "Committing ${files.size} files…")
                git.add().addFilepattern(".").call()
                val commit = git.commit()
                    .setMessage(commitMessage)
                    .setAuthor(username, "$username@users.noreply.github.com")
                    .setCommitter(username, "$username@users.noreply.github.com")
                    .call()
                onProgress(0.6f, "Pushing to $branch…")
                val results: Iterable<PushResult> = git.push()
                    .setCredentialsProvider(creds)
                    .setRemote("origin")
                    .add(branch)
                    .setProgressMonitor(PushProgressMonitor(onProgress))
                    .call()
                // A push that the server rejects reports it per-ref;
                // surface the first rejection as a real failure so
                // the caller can fall back to the REST upload.
                for (result in results) {
                    for (update in result.remoteUpdates) {
                        if (update.status != RemoteRefUpdate.Status.OK &&
                            update.status != RemoteRefUpdate.Status.UP_TO_DATE
                        ) {
                            throw IllegalStateException(
                                "Push rejected (${update.status}): " +
                                    (update.message ?: "remote refused the push")
                            )
                        }
                    }
                }
                onProgress(1f, "Done")
                return PushOutcome(
                    commitSha = commit.name,
                    commitUrl = "https://github.com/$owner/$repo/commit/${commit.name}",
                    filesPushed = files.size
                )
            } finally {
                git.close()
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * Shallow-clone [branch] (depth 1). If the repo is empty or the
     * branch does not exist, the clone fails — fall back to a fresh
     * local repo (Git.init) so the first push creates the branch.
     */
    private fun cloneOrInit(
        workDir: File,
        remoteUrl: String,
        branch: String,
        creds: UsernamePasswordCredentialsProvider,
        onProgress: (Float, String) -> Unit
    ): Git {
        return try {
            onProgress(0.08f, "Getting latest $branch…")
            Git.cloneRepository()
                .setURI(remoteUrl)
                .setDirectory(workDir)
                .setBranch(branch)
                .setDepth(1)
                .setCredentialsProvider(creds)
                .call()
        } catch (cloneError: Exception) {
            // Empty repo or a brand-new branch: start fresh and let
            // the push create it. Any other clone failure (wrong
            // token, no network, repo gone) is re-thrown by the
            // push itself, so do not mask it here — but a fresh
            // repo is the right fallback for the empty/new-branch
            // case, which is the common one for a first upload.
            try {
                val git = Git.init().setDirectory(workDir).call()
                git.remoteAdd().setName("origin").setUri(
                    org.eclipse.jgit.transport.URIish(remoteUrl)
                ).call()
                git.checkout().setOrphan(true).setName(branch).call()
                git
            } catch (_: Exception) {
                throw cloneError
            }
        }
    }

    /** Maps JGit's push progress onto a 0.6..1.0 fraction. */
    private class PushProgressMonitor(
        private val onProgress: (Float, String) -> Unit
    ) : ProgressMonitor {
        private var total = 0
        private var done = 0
        override fun start(totalTasks: Int) {}
        override fun beginTask(title: String?, totalWork: Int) {
            total = totalWork
            done = 0
        }
        override fun update(completed: Int) {
            done += completed
            if (total > 0) {
                val f = 0.6f + 0.4f * (done.toFloat() / total)
                onProgress(f.coerceIn(0.6f, 1f), "Pushing…")
            }
        }
        override fun endTask() {}
        override fun isCancelled(): Boolean = false
        override fun showDuration(enabled: Boolean) {}
    }
}
