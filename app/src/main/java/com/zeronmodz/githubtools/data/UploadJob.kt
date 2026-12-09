package com.zeronmodz.githubtools.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Lifecycle of a background upload job (persisted, resumable). */
enum class JobState { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

/** One file inside an upload job. The blob sha is the resume point:
    a file with a sha is never uploaded again. */
data class JobFile(
    val relativePath: String,
    /** SAF content:// uri string (null for generated .gitkeep). */
    val uriString: String?,
    /** Base64 in-memory bytes (only for generated .gitkeep). */
    val inMemoryBase64: String?,
    val size: Long,
    val state: UploadFileState = UploadFileState.QUEUED,
    val blobSha: String? = null,
    val error: String? = null,
    /** Bytes already sent for this file (live progress, v1.4). */
    val uploadedBytes: Long = 0
) {
    fun toJson(): JSONObject = JSONObject()
        .put("relativePath", relativePath)
        .put("uriString", uriString ?: JSONObject.NULL)
        .put("inMemoryBase64", inMemoryBase64 ?: JSONObject.NULL)
        .put("size", size)
        .put("state", state.name)
        .put("blobSha", blobSha ?: JSONObject.NULL)
        .put("error", error ?: JSONObject.NULL)
        .put("uploadedBytes", uploadedBytes)

    companion object {
        fun fromJson(o: JSONObject): JobFile = JobFile(
            relativePath = o.optString("relativePath"),
            uriString = if (o.isNull("uriString")) null else o.optString("uriString"),
            inMemoryBase64 = if (o.isNull("inMemoryBase64")) null else o.optString("inMemoryBase64"),
            size = o.optLong("size"),
            state = runCatching {
                UploadFileState.valueOf(o.optString("state"))
            }.getOrDefault(UploadFileState.QUEUED),
            blobSha = if (o.isNull("blobSha")) null else o.optString("blobSha"),
            error = if (o.isNull("error")) null else o.optString("error"),
            uploadedBytes = o.optLong("uploadedBytes")
        )
    }
}

/**
 * A background upload job, persisted to disk so it survives the app
 * being killed or the phone restarting. The worker resumes it from
 * the per-file states: DONE files (blob sha saved) are skipped, the
 * rest are uploaded, then one tree + one commit is created.
 */
/**
 * How an upload is sent (v1.10). The user picks one per upload —
 * whichever they want to use at the time — and the choice is
 * remembered. STANDARD is the REST Git Data API (blob + tree +
 * commit, resumable, works everywhere). DIRECT is the Contents API
 * (one request = file + commit, fastest for a single file, single
 * files only). FAST_PUSH is a real git push via JGit (one
 * compressed packfile in one request, fastest for big folders, no
 * REST rate limit). If FAST_PUSH fails the worker falls back to
 * STANDARD automatically.
 */
enum class UploadMethod {
    STANDARD, DIRECT, FAST_PUSH;

    companion object {
        fun fromName(name: String?): UploadMethod {
            return when (name?.uppercase()) {
                "DIRECT" -> DIRECT
                "FAST_PUSH" -> FAST_PUSH
                else -> STANDARD
            }
        }
    }
}

data class UploadJob(
    val id: String,
    /** "single" or "bulk". */
    val kind: String,
    val owner: String,
    val repo: String,
    val branch: String,
    val targetDir: String,
    val commitMessage: String,
    val state: JobState = JobState.QUEUED,
    val files: List<JobFile> = emptyList(),
    val commitSha: String? = null,
    val commitUrl: String? = null,
    val error: String? = null,
    /** UploadMethod name (STANDARD / DIRECT / FAST_PUSH). */
    val uploadMethod: String = UploadMethod.STANDARD.name,
    /**
     * Current phase shown in the UI while the job runs, e.g.
     * "Copying files… 312 of 1109" or "Pushing to main…"
     * (v1.11: during a Fast git push no file is DONE until the
     * push lands, so without this the screen sat at "0 done"
     * for minutes and looked stuck — which made users tap
     * Start again and upload the same folder twice).
     */
    val statusMessage: String? = null,
    /**
     * True once the Fast git push has failed for this job
     * (v1.11): a WorkManager retry must NOT try the push again
     * (re-clone + re-push, then fall back again) — it goes
     * straight to the Standard upload, which resumes from the
     * saved blob shas. One push attempt per job, ever.
     */
    val fastPushFailed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val doneCount: Int get() = files.count { it.state == UploadFileState.DONE }
    val failedCount: Int get() = files.count { it.state == UploadFileState.FAILED }
    /** Total bytes of all files, and bytes already sent (live). */
    val totalBytes: Long get() = files.sumOf { it.size }
    val uploadedBytes: Long get() = files.sumOf { f ->
        if (f.state == UploadFileState.DONE) f.size else f.uploadedBytes
    }
    /** Folders the upload creates (distinct parent dirs, in order). */
    val foldersCreated: List<String> get() = files
        .mapNotNull { f -> f.relativePath.substringBeforeLast('/', "").takeIf { it.isNotEmpty() } }
        .distinct()

    fun toJson(): JSONObject {
        val arr = JSONArray()
        files.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("id", id)
            .put("kind", kind)
            .put("owner", owner)
            .put("repo", repo)
            .put("branch", branch)
            .put("targetDir", targetDir)
            .put("commitMessage", commitMessage)
            .put("state", state.name)
            .put("files", arr)
            .put("commitSha", commitSha ?: JSONObject.NULL)
            .put("commitUrl", commitUrl ?: JSONObject.NULL)
            .put("error", error ?: JSONObject.NULL)
            .put("uploadMethod", uploadMethod)
            .put("statusMessage", statusMessage ?: JSONObject.NULL)
            .put("fastPushFailed", fastPushFailed)
            .put("createdAt", createdAt)
            .put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): UploadJob {
            val arr = o.optJSONArray("files") ?: JSONArray()
            return UploadJob(
                id = o.optString("id"),
                kind = o.optString("kind"),
                owner = o.optString("owner"),
                repo = o.optString("repo"),
                branch = o.optString("branch"),
                targetDir = o.optString("targetDir"),
                commitMessage = o.optString("commitMessage"),
                state = runCatching {
                    JobState.valueOf(o.optString("state"))
                }.getOrDefault(JobState.QUEUED),
                files = (0 until arr.length()).map { JobFile.fromJson(arr.getJSONObject(it)) },
                commitSha = if (o.isNull("commitSha")) null else o.optString("commitSha"),
                commitUrl = if (o.isNull("commitUrl")) null else o.optString("commitUrl"),
                error = if (o.isNull("error")) null else o.optString("error"),
                uploadMethod = o.optString("uploadMethod").ifBlank { UploadMethod.STANDARD.name },
                statusMessage = if (o.isNull("statusMessage")) null else o.optString("statusMessage"),
                fastPushFailed = o.optBoolean("fastPushFailed"),
                createdAt = o.optLong("createdAt"),
                updatedAt = o.optLong("updatedAt")
            )
        }

        /** Build a job from the ViewModel's scanned files. */
        fun fromLocalFiles(
            id: String,
            kind: String,
            owner: String,
            repo: String,
            branch: String,
            targetDir: String,
            commitMessage: String,
            files: List<LocalFile>,
            uploadMethod: UploadMethod = UploadMethod.STANDARD
        ): UploadJob = UploadJob(
            id = id,
            kind = kind,
            owner = owner,
            repo = repo,
            branch = branch,
            targetDir = targetDir,
            commitMessage = commitMessage,
            uploadMethod = uploadMethod.name,
            files = files.map { file ->
                JobFile(
                    relativePath = file.relativePath,
                    uriString = file.uri?.toString(),
                    inMemoryBase64 = file.inMemoryBytes?.let {
                        Base64.encodeToString(it, Base64.NO_WRAP)
                    },
                    size = file.size
                )
            }
        )
    }
}
