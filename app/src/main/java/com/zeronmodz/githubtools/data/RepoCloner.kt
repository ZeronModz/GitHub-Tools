package com.zeronmodz.githubtools.data

import android.content.Context
import java.io.File
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider

/**
 * "Clone" a repository into the user's own account (v1.12).
 *
 * This is NOT a GitHub fork. A fork keeps a link to the original
 * ("forked from …"), keeps its issues/pulls/stars history and
 * shows up as a fork on the profile. A clone here is a completely
 * fresh repository in the user's account that just happens to
 * contain the same files:
 *  - a NEW repo created with POST /user/repos (no fork link),
 *  - the source's latest files downloaded with a shallow git
 *    clone (depth 1 — one packfile, fast),
 *  - the source's `.git` history DELETED, so nothing of the
 *    original repo's commits, authors or history survives,
 *  - a single fresh commit authored by the user, pushed to the
 *    new repo.
 * No stars, no issues, no pull requests, no comments and no old
 * commits come with it — everything is new, as if the user had
 * written the files themself.
 *
 * Runs on a background thread (blocking JGit calls) — call from
 * Dispatchers.IO. Throws on failure; the caller shows the error.
 * If the new repo was already created and the upload then fails,
 * the empty repo stays behind — the user can delete it from the
 * repo menu.
 */
object RepoCloner {

    /**
     * Copies the latest snapshot of [sourceOwner]/[sourceRepo]
     * (branch [sourceBranch]) into the already-created repo
     * [newOwner]/[newRepo]. [onProgress] gets a short status line
     * for the UI. The token is used as the HTTPS password for
     * both the download (needed for private sources) and the push.
     */
    fun cloneToNewRepo(
        context: Context,
        token: String,
        username: String,
        sourceOwner: String,
        sourceRepo: String,
        sourceBranch: String,
        newOwner: String,
        newRepo: String,
        onProgress: (String) -> Unit = {}
    ) {
        val creds = UsernamePasswordCredentialsProvider(
            username.ifBlank { "x-access-token" }, token
        )
        val workDir = File(context.cacheDir, "clone-$newRepo-${System.currentTimeMillis()}")
        try {
            onProgress("Downloading files…")
            val cloned = try {
                Git.cloneRepository()
                    .setURI("https://github.com/$sourceOwner/$sourceRepo.git")
                    .setDirectory(workDir)
                    .setBranch(sourceBranch)
                    .setDepth(1)
                    .setCredentialsProvider(creds)
                    .call()
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Could not download $sourceOwner/$sourceRepo: " +
                        (e.message ?: "check the repository and your connection")
                )
            }
            cloned.close()
            // Wipe the source history: a fresh repo means a fresh
            // start — no old commits, no fork link, nothing of the
            // original repo survives except its files.
            File(workDir, ".git").deleteRecursively()
            onProgress("Uploading to your account…")
            val fresh = Git.init().setDirectory(workDir).call()
            try {
                fresh.remoteAdd().setName("origin").setUri(
                    URIish("https://github.com/$newOwner/$newRepo.git")
                ).call()
                // Fresh repo, first commit: an orphan branch with
                // the source's default branch name.
                fresh.checkout().setOrphan(true).setName(sourceBranch).call()
                fresh.add().addFilepattern(".").call()
                fresh.commit()
                    .setMessage("Clone of $sourceOwner/$sourceRepo via GitHub Tools")
                    .setAuthor(username, "$username@users.noreply.github.com")
                    .setCommitter(username, "$username@users.noreply.github.com")
                    .call()
                val results: Iterable<org.eclipse.jgit.transport.PushResult> = fresh.push()
                    .setCredentialsProvider(creds)
                    .setRemote("origin")
                    .add(sourceBranch)
                    .call()
                for (result in results) {
                    for (update in result.remoteUpdates) {
                        if (update.status != RemoteRefUpdate.Status.OK &&
                            update.status != RemoteRefUpdate.Status.UP_TO_DATE
                        ) {
                            throw IllegalStateException(
                                "Upload rejected (${update.status}): " +
                                    (update.message ?: "remote refused the push")
                            )
                        }
                    }
                }
            } finally {
                fresh.close()
            }
            onProgress("Done")
        } finally {
            workDir.deleteRecursively()
        }
    }
}
