package com.zeronmodz.githubtools.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.util.Base64
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.zeronmodz.githubtools.MainActivity
import kotlinx.coroutines.flow.first

/**
 * Background upload worker (WorkManager).
 *
 * - Runs as a foreground service (dataSync) with a progress
 *   notification, so the upload keeps going when the app is in the
 *   background.
 * - The job is persisted in [UploadJobStore]: after EVERY file the
 *   worker saves the blob sha, so if the app is killed, the phone
 *   restarts, or the network drops, WorkManager re-runs the worker
 *   and it resumes from the files that are not DONE yet — the
 *   finished files are never uploaded again.
 * - Holds a partial wake lock while uploading so the CPU does not
 *   sleep mid-upload.
 * - When the last blob is done it creates ONE tree + ONE commit and
 *   moves the branch ref, exactly like the old in-app upload did.
 */
class UploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_JOB_ID = "job_id"
        const val CHANNEL_ID = "github_tools_uploads"
        private const val MAX_ATTEMPTS = 3
    }

    private val store = UploadJobStore.getInstance(applicationContext)

    /** Last time a byte-progress save was persisted (throttle). */
    @Volatile
    private var lastProgressSave = 0L

    /**
     * Shown in the progress notification while GitHub is
     * rate-limiting the upload (v1.9). Set by the api's
     * onRateLimitRetry callback; cleared on the next progress
     * update, so it only shows while actually waiting.
     */
    @Volatile
    private var rateLimitNote: String? = null

    private fun notificationId(jobId: String) = jobId.hashCode()

    private fun notificationManager(): NotificationManager =
        applicationContext
            .getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannel() {
        val manager = notificationManager()
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Uploads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "GitHub Tools file upload progress"
                }
            )
        }
    }

    private fun progressNotification(job: UploadJob): Notification {
        ensureChannel()
        val done = job.doneCount
        val total = job.files.size
        val totalBytes = job.totalBytes
        val sentBytes = job.uploadedBytes
        val current = job.files.firstOrNull { it.state == UploadFileState.UPLOADING }
            ?.relativePath ?: ""
        val openApp = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Uploading to ${job.repo}")
            .setContentText(
                if (totalBytes > 0) {
                    "${formatBytes(sentBytes)} of ${formatBytes(totalBytes)} · $done of $total files" +
                        if (current.isNotEmpty()) " · $current" else "" +
                        (rateLimitNote?.let { " · $it" } ?: "") +
                        (job.statusMessage?.let { " · $it" } ?: "")
                } else {
                    "$done of $total files" + if (current.isNotEmpty()) " · $current" else "" +
                        (rateLimitNote?.let { " · $it" } ?: "") +
                        (job.statusMessage?.let { " · $it" } ?: "")
                }
            )
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentIntent(openApp)
            .setOngoing(true)
        if (totalBytes > 0) {
            builder.setProgress(100, ((sentBytes * 100) / totalBytes).toInt().coerceIn(0, 100), false)
        } else {
            builder.setProgress(total, done, false)
        }
        return builder.build()
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return "%.1f KB".format(kb)
        val mb = kb / 1024.0
        if (mb < 1024) return "%.1f MB".format(mb)
        return "%.2f GB".format(mb / 1024.0)
    }

    /** Posts the progress notification (same id as the foreground one,
        so it updates in place). Plain call — usable from the
        non-suspending per-file callback. */
    private fun postProgressNotification(job: UploadJob) {
        notificationManager().notify(notificationId(job.id), progressNotification(job))
    }

    private fun doneNotification(job: UploadJob) {
        ensureChannel()
        val openApp = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Upload complete — ${job.repo}")
            .setContentText("${job.files.size} files uploaded in one commit.")
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        notificationManager().notify(notificationId(job.id), notification)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val jobId = inputData.getString(KEY_JOB_ID) ?: ""
        val job = store.get(jobId)
        val notification = job?.let { progressNotification(it) }
            ?: NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setContentTitle("Uploading to GitHub")
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .build()
        // MUST pass the foreground service type (dataSync): the
        // 2-arg ForegroundInfo defaults to type NONE, and Android 14+
        // (targetSdk 34+) prohibits starting an FGS with type none —
        // that was the v1.2 upload crash
        // (InvalidForegroundServiceTypeException, both single-file and
        // folder uploads). The type is also declared on
        // SystemForegroundService in AndroidManifest.xml.
        return ForegroundInfo(
            notificationId(jobId),
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
    }

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        var job = store.get(jobId) ?: return Result.failure()
        setForeground(getForegroundInfo())

        val powerManager = applicationContext
            .getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "GitHubTools:upload-$jobId"
        )
        wakeLock.acquire(10 * 60 * 1000L)
        try {
            val tokenStore = TokenStore(applicationContext)
            val api = GitHubApi { tokenStore.token }
            // Rate-limit notice (v1.9): when GitHub throttles the
            // upload, the api waits and retries automatically; show
            // that in the notification so it does not look stuck.
            api.onRateLimitRetry = { seconds ->
                rateLimitNote = "GitHub limit — waiting ${seconds}s, continuing"
                val current = store.get(jobId)
                if (current != null) postProgressNotification(current)
            }
            job = job.copy(state = JobState.RUNNING, error = null)
            store.save(job)

            val files = job.files.map { jobFile ->
                LocalFile(
                    relativePath = jobFile.relativePath,
                    displayName = jobFile.relativePath.substringAfterLast('/'),
                    size = jobFile.size,
                    uri = jobFile.uriString?.let { Uri.parse(it) },
                    inMemoryBytes = jobFile.inMemoryBase64?.let {
                        Base64.decode(it, Base64.DEFAULT)
                    }
                )
            }
            val existingShas = job.files
                .mapNotNull { f -> f.blobSha?.let { f.relativePath to it } }
                .toMap()

            val fastUploads = try {
                SettingsStore(applicationContext).fastUploads.first()
            } catch (_: Exception) {
                true
            }

            // Upload method (v1.10): the user picks one per upload.
            // DIRECT and FAST_PUSH return early on success; FAST_PUSH
            // falls through to STANDARD if the push fails, so a JGit
            // problem can never leave the user with no upload.
            val method = UploadMethod.fromName(job.uploadMethod)
            if (method == UploadMethod.DIRECT && files.size == 1) {
                val file = files.first()
                val bytes = BulkUploader.readBytes(applicationContext, file)
                val commitSha = api.uploadFileDirect(
                    owner = job.owner,
                    repo = job.repo,
                    path = file.relativePath,
                    branch = job.branch,
                    bytes = bytes,
                    commitMessage = job.commitMessage
                )
                val doneFiles = job.files.map { f ->
                    f.copy(state = UploadFileState.DONE, uploadedBytes = f.size)
                }
                job = job.copy(
                    state = JobState.DONE,
                    files = doneFiles,
                    commitSha = commitSha,
                    commitUrl = "https://github.com/${job.owner}/${job.repo}/commit/$commitSha"
                )
                store.save(job)
                doneNotification(job)
                return Result.success()
            }
            if (method == UploadMethod.FAST_PUSH && !job.fastPushFailed) {
                val pushed = try {
                    val token = tokenStore.token ?: ""
                    val login = try {
                        api.getUser().login
                    } catch (_: Exception) {
                        job.owner
                    }
                    GitPushUploader.pushFiles(
                        context = applicationContext,
                        token = token,
                        username = login,
                        owner = job.owner,
                        repo = job.repo,
                        branch = job.branch,
                        targetDir = job.targetDir,
                        files = files,
                        commitMessage = job.commitMessage,
                        readBytes = { f -> BulkUploader.readBytes(applicationContext, f) },
                        onProgress = { fraction, status ->
                            rateLimitNote = null
                            val current = store.get(jobId) ?: return@pushFiles
                            val updatedFiles = current.files.map { f ->
                                f.copy(uploadedBytes = (f.size * fraction).toLong())
                            }
                            // v1.11: persist the push phase so the UI
                            // shows "Copying files… / Pushing…" instead
                            // of sitting at "0 done" looking stuck.
                            store.save(
                                current.copy(files = updatedFiles, statusMessage = status)
                            )
                            postProgressNotification(
                                current.copy(files = updatedFiles, statusMessage = status)
                            )
                        }
                    )
                } catch (e: Exception) {
                    // Fast push failed (no network, auth, clone, push
                    // rejected) — fall through to the Standard REST
                    // upload below instead of failing the job. But
                    // remember the failure on the job (v1.11): a
                    // WorkManager retry must NOT try the push again
                    // — it goes straight to Standard, which resumes
                    // from the saved blob shas.
                    rateLimitNote = "Fast push failed — using Standard upload"
                    val failed = store.get(jobId)
                    if (failed != null) {
                        store.save(
                            failed.copy(
                                fastPushFailed = true,
                                statusMessage = "Fast push failed — continuing with Standard upload"
                            )
                        )
                    }
                    null
                }
                if (pushed != null) {
                    val doneFiles = job.files.map { f ->
                        f.copy(state = UploadFileState.DONE, uploadedBytes = f.size)
                    }
                    job = job.copy(
                        state = JobState.DONE,
                        files = doneFiles,
                        commitSha = pushed.commitSha,
                        commitUrl = pushed.commitUrl,
                        statusMessage = null
                    )
                    store.save(job)
                    doneNotification(job)
                    return Result.success()
                }
            }

            val (blobShas, _) = BulkUploader.uploadBlobs(
                api = api,
                context = applicationContext,
                owner = job.owner,
                repo = job.repo,
                files = files,
                existingShas = existingShas,
                maxParallel = if (fastUploads) {
                    BulkUploader.MAX_PARALLEL_BLOBS
                } else {
                    BulkUploader.BALANCED_PARALLEL_BLOBS
                },
                onFileBytes = { path, bytesWritten, _ ->
                    if (isStopped) return@uploadBlobs
                    // Progress resumed — the rate-limit wait is over.
                    rateLimitNote = null
                    // Live byte progress — but writing the whole jobs
                    // file on every chunk would thrash the disk, so
                    // persist at most twice a second.
                    val now = System.currentTimeMillis()
                    if (now - lastProgressSave < 500) return@uploadBlobs
                    lastProgressSave = now
                    val current = store.get(jobId) ?: return@uploadBlobs
                    val updatedFiles = current.files.map { f ->
                        if (f.relativePath == path) f.copy(uploadedBytes = bytesWritten) else f
                    }
                    store.save(current.copy(files = updatedFiles))
                    postProgressNotification(current.copy(files = updatedFiles))
                },
                onFileState = { path, state, error, sha ->
                    if (isStopped) return@uploadBlobs
                    // Persist EVERY file's state + sha the moment it
                    // lands — this is the resume point. If the app is
                    // killed a second later, the next run skips it.
                    val current = store.get(jobId) ?: return@uploadBlobs
                    val updatedFiles = current.files.map { f ->
                        if (f.relativePath == path) {
                            f.copy(
                                state = state,
                                error = error,
                                blobSha = sha ?: f.blobSha
                            )
                        } else {
                            f
                        }
                    }
                    store.save(current.copy(files = updatedFiles))
                    // Refresh the foreground notification with the new
                    // progress (same id, updates in place).
                    postProgressNotification(current.copy(files = updatedFiles))
                }
            )
            if (isStopped) return Result.retry()

            // Re-read the persisted job (its per-file states + shas
            // were saved by the callback above).
            job = store.get(jobId) ?: job
            val failedPaths = job.files
                .filter { it.state == UploadFileState.FAILED }
                .map { it.relativePath }

            if (failedPaths.isNotEmpty()) {
                // Do NOT commit a partial upload: the user retries and
                // only the failed files are uploaded (the DONE shas
                // are already persisted).
                job = job.copy(
                    state = JobState.FAILED,
                    error = "${failedPaths.size} of ${job.files.size} files failed. " +
                        "Retry uploads only the failed files."
                )
                store.save(job)
                return Result.success()
            }

            val result = BulkUploader.commitFiles(
                api = api,
                owner = job.owner,
                repo = job.repo,
                branch = job.branch,
                targetDir = job.targetDir,
                files = files,
                blobShas = blobShas,
                commitMessage = job.commitMessage
            )
            job = job.copy(
                state = JobState.DONE,
                commitSha = result.commitSha,
                commitUrl = result.commitUrl,
                statusMessage = null
            )
            store.save(job)
            doneNotification(job)
            return Result.success()
        } catch (e: Exception) {
            if (isStopped) return Result.retry()
            if (runAttemptCount < MAX_ATTEMPTS) return Result.retry()
            val current = store.get(jobId)
            if (current != null) {
                store.save(
                    current.copy(
                        state = JobState.FAILED,
                        error = e.message ?: "Upload failed"
                    )
                )
            }
            return Result.success()
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }
}
