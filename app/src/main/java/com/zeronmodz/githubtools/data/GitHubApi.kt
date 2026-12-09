package com.zeronmodz.githubtools.data

import android.util.Base64
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thin client for the GitHub REST API (api.github.com), built on
 * OkHttp directly — no Retrofit, the API surface is small and
 * org.json parsing keeps the dependency set minimal.
 *
 * Every token type GitHub issues works here as a Bearer token:
 * classic PAT, fine-grained PAT, OAuth token (device flow) and
 * GitHub App installation token. The server is what decides the
 * scopes; this client only sends `Authorization: Bearer <token>`.
 *
 * Speed note (honest): upload speed comes from OkHttp connection
 * pooling + parallel blob uploads + one single commit (see
 * BulkUploader).
 */
class GitHubApi(private val tokenProvider: () -> String?) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .connectionPool(okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build()

    // ------------------------------------------------------------------
    // Low-level helpers
    // ------------------------------------------------------------------

    private fun authed(url: String): Request.Builder {
        val token = tokenProvider() ?: ""
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "GitHub-Tools-Android/1.0")
    }

    /** Runs a request and returns the response body as a JSONObject. */
    @Throws(IOException::class, ApiException::class)
    /**
     * Execute a JSON request, retrying GitHub's secondary rate
     * limit (403) and Too Many Requests (429) with backoff.
     *
     * Why (v1.9): uploading a big folder creates one blob per
     * file — 1109 files = 1109 POSTs in a few minutes. GitHub
     * answers that velocity with "403: You have exceeded a
     * secondary rate limit". The old code threw immediately, so
     * the file was marked FAILED and a big upload ended with
     * hundreds of failed files. Now a 403/429 waits (GitHub's
     * Retry-After header when present, else exponential backoff
     * with jitter so parallel retries do not all hit at once)
     * and re-sends the same request, up to 5 times. A 403/429
     * is a REJECTION — the request never took effect — so
     * re-sending it cannot create a duplicate.
     */
    private fun callJson(request: Request): JSONObject {
        var attempt = 0
        var backoffMs = 5000L
        while (true) {
            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            val code = response.code
            val retryAfterMs = response.header("Retry-After")?.toLongOrNull()?.times(1000)
            response.close()
            if (code in 200..299) {
                return if (body.isBlank()) JSONObject() else JSONObject(body)
            }
            val isRateLimit = code == 403 || code == 429
            if (isRateLimit && attempt < 5) {
                val waitMs = retryAfterMs ?: (backoffMs + (0..2000L).random())
                onRateLimitRetry?.invoke((waitMs / 1000).toInt().coerceAtLeast(1))
                Thread.sleep(waitMs)
                backoffMs = minOf(backoffMs * 2, 60000L)
                attempt++
                continue
            }
            throw ApiException(code, body, retryAfterMs?.div(1000)?.toInt())
        }
    }

    @Throws(IOException::class, ApiException::class)
    private fun callJsonArray(request: Request): JSONArray {
        var attempt = 0
        var backoffMs = 5000L
        while (true) {
            val response = client.newCall(request).execute()
            val body = response.body?.string().orEmpty()
            val code = response.code
            val retryAfterMs = response.header("Retry-After")?.toLongOrNull()?.times(1000)
            response.close()
            if (code in 200..299) {
                return if (body.isBlank()) JSONArray() else JSONArray(body)
            }
            val isRateLimit = code == 403 || code == 429
            if (isRateLimit && attempt < 5) {
                val waitMs = retryAfterMs ?: (backoffMs + (0..2000L).random())
                onRateLimitRetry?.invoke((waitMs / 1000).toInt().coerceAtLeast(1))
                Thread.sleep(waitMs)
                backoffMs = minOf(backoffMs * 2, 60000L)
                attempt++
                continue
            }
            throw ApiException(code, body, retryAfterMs?.div(1000)?.toInt())
        }
    }

    /**
     * Called (on a background thread) whenever a request is
     * rate-limited and will be retried, with the wait in seconds.
     * The upload worker sets this to show "GitHub is limiting
     * uploads — waiting, continuing automatically" instead of
     * a scary failure. Null by default (no listener).
     */
    var onRateLimitRetry: ((waitSeconds: Int) -> Unit)? = null

    private fun get(path: String): JSONObject =
        callJson(authed("https://api.github.com$path").get().build())

    private fun getArray(path: String): JSONArray =
        callJsonArray(authed("https://api.github.com$path").get().build())

    private fun post(path: String, json: JSONObject): JSONObject =
        callJson(
            authed("https://api.github.com$path")
                .post(json.toString().toRequestBody(jsonMediaType)).build()
        )

    /** Same as [post] but with a pre-built body (lets createBlob
        wrap it in a counting body for live upload progress). */
    private fun postBody(path: String, body: RequestBody): JSONObject =
        callJson(
            authed("https://api.github.com$path").post(body).build()
        )

    /** POST with an empty body (e.g. re-running a workflow). */
    private fun postEmpty(path: String): JSONObject =
        callJson(
            authed("https://api.github.com$path")
                .post(ByteArray(0).toRequestBody(jsonMediaType)).build()
        )

    /** DELETE with no body (e.g. deleting a secret). */
    private fun deleteEmpty(path: String): JSONObject =
        callJson(
            authed("https://api.github.com$path").delete().build()
        )

    /** RequestBody that reports bytes written (upload progress).
        NOTE (v1.5 fix): the delegate MUST be flushed through the
        wrapping BufferedSink. Without buffered.flush() the bytes
        sit in the wrapper's 8 KB buffer and never reach the network
        — small request bodies arrived EMPTY and every blob upload
        failed in v1.4. Progress reporting is also guarded so it can
        never break the upload itself. */
    private class CountingRequestBody(
        private val delegate: RequestBody,
        private val onBytes: (bytesWritten: Long, contentLength: Long) -> Unit
    ) : RequestBody() {
        override fun contentType() = delegate.contentType()
        override fun contentLength() = delegate.contentLength()
        override fun writeTo(sink: BufferedSink) {
            var written = 0L
            val counting = object : ForwardingSink(sink) {
                override fun write(source: Buffer, byteCount: Long) {
                    super.write(source, byteCount)
                    written += byteCount
                    try {
                        onBytes(written, contentLength())
                    } catch (_: Throwable) {
                    }
                }
            }
            val buffered = counting.buffer()
            delegate.writeTo(buffered)
            buffered.flush()
        }
    }

    private fun patch(path: String, json: JSONObject): JSONObject =
        callJson(
            authed("https://api.github.com$path")
                .patch(json.toString().toRequestBody(jsonMediaType)).build()
        )

    private fun put(path: String, json: JSONObject): JSONObject =
        callJson(
            authed("https://api.github.com$path")
                .put(json.toString().toRequestBody(jsonMediaType)).build()
        )

    private fun delete(path: String, json: JSONObject): JSONObject =
        callJson(
            authed("https://api.github.com$path")
                .delete(json.toString().toRequestBody(jsonMediaType)).build()
        )

    // ------------------------------------------------------------------
    // Auth / user
    // ------------------------------------------------------------------

    /** Validates any token type. Throws ApiException(401) for a bad token. */
    @Throws(IOException::class, ApiException::class)
    fun getUser(): GhUser {
        val o = get("/user")
        return parseUser(o)
    }

    /** Parse a user object (full /user response or a list entry). */
    private fun parseUser(o: JSONObject): GhUser {
        return GhUser(
            login = o.optString("login"),
            name = optNullableString(o, "name"),
            avatarUrl = optNullableString(o, "avatar_url"),
            publicRepos = o.optInt("public_repos"),
            followers = o.optInt("followers"),
            following = o.optInt("following"),
            contributions = o.optInt("contributions")
        )
    }

    // ------------------------------------------------------------------
    // Repositories
    // ------------------------------------------------------------------

    /** One page of the user's repos, newest-updated first. */
    @Throws(IOException::class, ApiException::class)
    fun listRepos(page: Int, perPage: Int = 100): List<GhRepo> {
        val arr = getArray("/user/repos?per_page=$perPage&page=$page&sort=updated&direction=desc")
        return (0 until arr.length()).map { i -> parseRepo(arr.getJSONObject(i)) }
    }

    /** Repositories the user starred (v1.7). */
    fun listStarred(): List<GhRepo> {
        val arr = getArray("/user/starred?per_page=100&sort=updated&direction=desc")
        return (0 until arr.length()).map { i -> parseRepo(arr.getJSONObject(i)) }
    }

    // ---------------- Gists (v1.7) ----------------

    /** The user's gists (newest first). */
    fun listGists(): List<GhGist> {
        val arr = getArray("/gists?per_page=30")
        return (0 until arr.length()).map { i -> parseGist(arr.getJSONObject(i)) }
    }

    private fun parseGist(o: JSONObject): GhGist {
        val filesObj = o.optJSONObject("files") ?: JSONObject()
        val names = mutableListOf<String>()
        val keys = filesObj.keys()
        while (keys.hasNext()) names.add(keys.next())
        return GhGist(
            id = o.optString("id"),
            description = optNullableString(o, "description"),
            public = o.optBoolean("public"),
            files = names,
            htmlUrl = o.optString("html_url"),
            createdAt = o.optString("created_at")
        )
    }

    /** Create a gist with a single file. Returns the created gist. */
    fun createGist(description: String, filename: String, content: String, public: Boolean): GhGist {
        val body = JSONObject()
            .put("description", description)
            .put("public", public)
            .put("files", JSONObject().put(filename, JSONObject().put("content", content)))
        return parseGist(post("/gists", body))
    }

    /** Delete a gist. */
    fun deleteGist(id: String) {
        deleteEmpty("/gists/$id")
    }

    /** A public repo by owner/name (for browsing other people's repos). */
    @Throws(IOException::class, ApiException::class)
    fun getRepo(owner: String, name: String): GhRepo = parseRepo(get("/repos/$owner/$name"))

    /**
     * Repo tools (v1.10) — Fork, Watch, Contributors, Download ZIP.
     * These are the everyday repo actions people use on github.com.
     */
    /** Forks the repo into the signed-in user's account. */
    @Throws(IOException::class, ApiException::class)
    fun forkRepo(owner: String, repo: String): GhRepo =
        parseRepo(post("/repos/$owner/$repo/forks", JSONObject()))

    /** Watches the repo (notifications for all activity). */
    @Throws(IOException::class, ApiException::class)
    fun watchRepo(owner: String, repo: String) {
        put("/repos/$owner/$repo/subscription", JSONObject().put("subscribed", true))
    }

    /** Stops watching the repo. */
    @Throws(IOException::class, ApiException::class)
    fun unwatchRepo(owner: String, repo: String) {
        deleteEmpty("/repos/$owner/$repo/subscription")
    }

    /** True when the signed-in user is watching the repo. */
    @Throws(IOException::class, ApiException::class)
    fun isWatching(owner: String, repo: String): Boolean {
        return try {
            get("/repos/$owner/$repo/subscription")
            true
        } catch (e: ApiException) {
            if (e.code == 404) false else throw e
        }
    }

    /** Top contributors (up to 100), most commits first. */
    @Throws(IOException::class, ApiException::class)
    fun listContributors(owner: String, repo: String): List<GhUser> {
        val arr = getArray("/repos/$owner/$repo/contributors?per_page=100")
        return (0 until arr.length()).map { parseUser(arr.getJSONObject(it)) }
    }

    /**
     * Downloads the repo as a ZIP (the branch's latest snapshot)
     * from codeload.github.com. Private repos need the token.
     * Returns the raw ZIP bytes — the caller saves them to a file.
     */
    @Throws(IOException::class, ApiException::class)
    fun downloadRepoZip(owner: String, repo: String, ref: String): ByteArray {
        val url = "https://codeload.github.com/$owner/$repo/zip/refs/heads/$ref"
        val request = authed(url).get().build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.bytes() ?: ByteArray(0)
            if (!response.isSuccessful) {
                throw ApiException(response.code, "Download failed (${response.code})")
            }
            return body
        }
    }

    /**
     * Nullable string from a JSON object. Android's bundled org.json
     * returns the LITERAL string "null" for a JSON null via optString,
     * which used to leak into the UI as the text "null" (repo
     * descriptions, languages) and into default_branch as "null"
     * (a repo created without auto_init has no default branch yet,
     * so opening it then tried to load branch "null" and failed).
     */
    private fun optNullableString(o: JSONObject, key: String): String? {
        if (o.isNull(key)) return null
        return o.optString(key).takeIf { it.isNotBlank() && it != "null" }
    }

    private fun parseRepo(o: JSONObject): GhRepo = GhRepo(
        id = o.optLong("id"),
        name = o.optString("name"),
        fullName = o.optString("full_name"),
        ownerLogin = o.optJSONObject("owner")?.optString("login").orEmpty(),
        ownerAvatarUrl = o.optJSONObject("owner")?.let { optNullableString(it, "avatar_url") },
        description = optNullableString(o, "description"),
        private = o.optBoolean("private"),
        fork = o.optBoolean("fork"),
        language = optNullableString(o, "language"),
        stars = o.optInt("stargazers_count"),
        forks = o.optInt("forks_count"),
        sizeKb = o.optInt("size"),
        defaultBranch = optNullableString(o, "default_branch") ?: "main",
        updatedAt = o.optString("updated_at"),
        htmlUrl = o.optString("html_url")
    )

    /** Create a repository under the signed-in account. */
    @Throws(IOException::class, ApiException::class)
    fun createRepo(
        name: String,
        description: String,
        private: Boolean,
        autoInit: Boolean
    ): GhRepo {
        val body = JSONObject()
            .put("name", name)
            .put("description", description)
            .put("private", private)
            .put("auto_init", autoInit)
        return parseRepo(post("/user/repos", body))
    }

    /** Delete a repository. Irreversible — the UI must confirm twice. */
    @Throws(IOException::class, ApiException::class)
    fun deleteRepo(owner: String, name: String) {
        client.newCall(
            authed("https://api.github.com/repos/$owner/$name").delete().build()
        ).execute().use { response ->
            if (!response.isSuccessful) {
                throw ApiException(response.code, response.body?.string().orEmpty())
            }
        }
    }

    /** Star / unstar a repo (so the user can mark favourites). */
    @Throws(IOException::class, ApiException::class)
    /** True if the user starred this repo (v1.11 fix): the old UI
        guessed from the star COUNT (repo.stars > 0), which is
        wrong — a popular repo the user never starred showed
        "Unstar". GET returns 204 when starred, 404 when not. */
    fun isStarred(owner: String, name: String): Boolean {
        return try {
            get("/user/starred/$owner/$name")
            true
        } catch (e: ApiException) {
            // 404 = not starred. Anything else is a real error.
            if (e.code == 404) false else throw e
        }
    }

    fun setStarred(owner: String, name: String, starred: Boolean) {
        val url = "https://api.github.com/user/starred/$owner/$name"
        val request = if (starred) {
            authed(url).put(ByteArray(0).toRequestBody(null)).build()
        } else {
            authed(url).delete().build()
        }
        client.newCall(request).execute().use { response ->
            // Star returns 204 No Content; unstar also 204.
            if (!response.isSuccessful) {
                throw ApiException(response.code, response.body?.string().orEmpty())
            }
        }
    }

    // ------------------------------------------------------------------
    // Repo hub: Issues, Pull Requests, Commits, Releases (v1.4)
    // ------------------------------------------------------------------

    @Throws(IOException::class, ApiException::class)
    fun listIssues(owner: String, repo: String, state: String = "open"): List<GhIssue> {
        val arr = getArray("/repos/$owner/$repo/issues?state=$state&per_page=50")
        val out = mutableListOf<GhIssue>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            // The issues endpoint also returns pull requests; skip them.
            if (!o.isNull("pull_request")) continue
            out.add(
                GhIssue(
                    number = o.optInt("number"),
                    title = o.optString("title"),
                    body = optNullableString(o, "body"),
                    state = o.optString("state"),
                    authorLogin = o.optJSONObject("user")?.optString("login").orEmpty(),
                    createdAt = o.optString("created_at"),
                    comments = o.optInt("comments"),
                    labels = run {
                        val labelsArr = o.optJSONArray("labels")
                        val names = mutableListOf<String>()
                        if (labelsArr != null) {
                            for (j in 0 until labelsArr.length()) {
                                labelsArr.optJSONObject(j)?.optString("name")?.let { names.add(it) }
                            }
                        }
                        names
                    },
                    htmlUrl = o.optString("html_url")
                )
            )
        }
        return out
    }

    @Throws(IOException::class, ApiException::class)
    fun createIssue(owner: String, repo: String, title: String, body: String): GhIssue {
        val o = post(
            "/repos/$owner/$repo/issues",
            JSONObject().put("title", title).put("body", body)
        )
        return GhIssue(
            number = o.optInt("number"),
            title = o.optString("title"),
            body = optNullableString(o, "body"),
            state = o.optString("state"),
            authorLogin = o.optJSONObject("user")?.optString("login").orEmpty(),
            createdAt = o.optString("created_at"),
            comments = o.optInt("comments"),
            labels = emptyList(),
            htmlUrl = o.optString("html_url")
        )
    }

    @Throws(IOException::class, ApiException::class)
    fun setIssueState(owner: String, repo: String, number: Int, state: String) {
        patch("/repos/$owner/$repo/issues/$number", JSONObject().put("state", state))
    }

    @Throws(IOException::class, ApiException::class)
    fun listPulls(owner: String, repo: String, state: String = "open"): List<GhPull> {
        val arr = getArray("/repos/$owner/$repo/pulls?state=$state&per_page=50")
        val out = mutableListOf<GhPull>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                GhPull(
                    number = o.optInt("number"),
                    title = o.optString("title"),
                    body = optNullableString(o, "body"),
                    state = o.optString("state"),
                    authorLogin = o.optJSONObject("user")?.optString("login").orEmpty(),
                    createdAt = o.optString("created_at"),
                    headBranch = o.optJSONObject("head")?.optString("ref").orEmpty(),
                    baseBranch = o.optJSONObject("base")?.optString("ref").orEmpty(),
                    mergeable = null,
                    htmlUrl = o.optString("html_url")
                )
            )
        }
        return out
    }

    @Throws(IOException::class, ApiException::class)
    fun mergePull(owner: String, repo: String, number: Int): Boolean {
        return try {
            put("/repos/$owner/$repo/pulls/$number/merge", JSONObject())
            true
        } catch (e: ApiException) {
            // 405 = not mergeable, 409 = conflict — both mean "no".
            if (e.code == 405 || e.code == 409) false else throw e
        }
    }

    @Throws(IOException::class, ApiException::class)
    fun listCommits(owner: String, repo: String, branch: String): List<GhCommit> {
        val arr = getArray("/repos/$owner/$repo/commits?sha=$branch&per_page=50")
        val out = mutableListOf<GhCommit>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val commit = o.optJSONObject("commit")
            val author = commit?.optJSONObject("author")
            out.add(
                GhCommit(
                    sha = o.optString("sha"),
                    message = commit?.optString("message").orEmpty(),
                    authorName = author?.optString("name").orEmpty(),
                    authorLogin = o.optJSONObject("author")?.optString("login"),
                    date = author?.optString("date").orEmpty(),
                    htmlUrl = o.optString("html_url")
                )
            )
        }
        return out
    }

    @Throws(IOException::class, ApiException::class)
    fun listReleases(owner: String, repo: String): List<GhRelease> {
        val arr = getArray("/repos/$owner/$repo/releases?per_page=50")
        val out = mutableListOf<GhRelease>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                GhRelease(
                    id = o.optLong("id"),
                    tagName = o.optString("tag_name"),
                    name = optNullableString(o, "name"),
                    body = optNullableString(o, "body"),
                    draft = o.optBoolean("draft"),
                    prerelease = o.optBoolean("prerelease"),
                    createdAt = o.optString("created_at"),
                    htmlUrl = o.optString("html_url")
                )
            )
        }
        return out
    }

    // ------------------------------------------------------------------
    // Branches + trees
    // ------------------------------------------------------------------

    @Throws(IOException::class, ApiException::class)
    fun listBranches(owner: String, repo: String): List<String> {
        val arr = getArray("/repos/$owner/$repo/branches?per_page=100")
        return (0 until arr.length()).map { i -> arr.getJSONObject(i).optString("name") }
    }

    /** Create a branch from an existing commit sha. */
    @Throws(IOException::class, ApiException::class)
    fun createBranch(owner: String, repo: String, newBranch: String, fromSha: String) {
        val body = JSONObject()
            .put("ref", "refs/heads/$newBranch")
            .put("sha", fromSha)
        post("/repos/$owner/$repo/git/refs", body)
    }

    /** Delete a branch (the default branch cannot be deleted — GitHub rejects it). */
    @Throws(IOException::class, ApiException::class)
    fun deleteBranch(owner: String, repo: String, branch: String) {
        val encoded = java.net.URLEncoder.encode(branch, "UTF-8")
        // DELETE with no body: callJson with a DELETE request.
        client.newCall(
            authed("https://api.github.com/repos/$owner/$repo/git/refs/heads/$encoded")
                .delete().build()
        ).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException(response.code, body)
        }
    }

    /** Search all public repositories by name/description/readme. */
    @Throws(IOException::class, ApiException::class)
    /** Global repository search (v1.6): sort + language filters. */
    fun searchRepositories(query: String, sort: String? = null, language: String? = null): List<GhRepo> {
        var q = query.trim()
        if (!language.isNullOrBlank()) q += " language:${language.trim()}"
        val encoded = java.net.URLEncoder.encode(q, "UTF-8")
        val sortParam = when (sort) {
            "stars", "forks", "updated" -> "&sort=$sort&order=desc"
            else -> ""
        }
        val o = get("/search/repositories?q=$encoded&per_page=30$sortParam")
        val arr = o.optJSONArray("items") ?: JSONArray()
        return (0 until arr.length()).map { i -> parseRepo(arr.getJSONObject(i)) }
    }

    // ---------------- Notifications (v1.8) ----------------

    /** The user's notifications (newest first, read + unread). */
    fun listNotifications(): List<GhNotification> {
        val arr = getArray("/notifications?all=true&per_page=30")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val subject = o.optJSONObject("subject") ?: JSONObject()
            val repo = o.optJSONObject("repository") ?: JSONObject()
            GhNotification(
                id = o.optString("id"),
                reason = o.optString("reason"),
                unread = o.optBoolean("unread"),
                subjectTitle = subject.optString("title"),
                subjectType = subject.optString("type"),
                repoFullName = repo.optString("full_name"),
                updatedAt = o.optString("updated_at")
            )
        }
    }

    /** Mark every notification as read. */
    fun markAllNotificationsRead() {
        put("/notifications", JSONObject())
    }

    /** Mark one notification thread as read. */
    fun markNotificationRead(id: String) {
        patch("/notifications/threads/$id", JSONObject())
    }

    // ---------------- Code search (v1.8) ----------------

    /** Search code across all public repositories. */
    fun searchCode(query: String): List<GhCodeResult> {
        if (query.isBlank()) return emptyList()
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val o = get("/search/code?q=$encoded&per_page=30")
        val arr = o.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val item = arr.getJSONObject(i)
            val repo = item.optJSONObject("repository") ?: JSONObject()
            val owner = repo.optJSONObject("owner") ?: JSONObject()
            GhCodeResult(
                name = item.optString("name"),
                path = item.optString("path"),
                repoFullName = repo.optString("full_name"),
                repoOwnerAvatarUrl = optNullableString(owner, "avatar_url"),
                htmlUrl = item.optString("html_url")
            )
        }
    }

    /** Search users on GitHub (v1.11). */
    fun searchUsers(query: String): List<GhUser> {
        if (query.isBlank()) return emptyList()
        val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val o = get("/search/users?q=$encoded&per_page=30")
        val arr = o.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).map { i -> parseUser(arr.getJSONObject(i)) }
    }

    // ---------------- People: followers / following (v1.8) ----------------

    /** People who follow the user. */
    fun listFollowers(): List<GhUser> {
        val arr = getArray("/user/followers?per_page=100")
        return (0 until arr.length()).map { i -> parseUser(arr.getJSONObject(i)) }
    }

    /** People the user follows. */
    fun listFollowing(): List<GhUser> {
        val arr = getArray("/user/following?per_page=100")
        return (0 until arr.length()).map { i -> parseUser(arr.getJSONObject(i)) }
    }

    // ---------------- GitHub Actions (v1.6) ----------------

    /** Latest workflow runs for a repo (newest first). */
    fun listWorkflowRuns(owner: String, repo: String): List<GhWorkflowRun> {
        val o = get("/repos/$owner/$repo/actions/runs?per_page=30")
        val arr = o.optJSONArray("workflow_runs") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            GhWorkflowRun(
                id = r.optLong("id"),
                name = r.optString("name"),
                headBranch = optNullableString(r, "head_branch"),
                headSha = r.optString("head_sha"),
                status = r.optString("status"),
                conclusion = optNullableString(r, "conclusion"),
                createdAt = r.optString("created_at"),
                htmlUrl = r.optString("html_url"),
                runNumber = r.optInt("run_number")
            )
        }
    }

    /** Re-run the failed jobs of a workflow run. */
    fun rerunFailedJobs(owner: String, repo: String, runId: Long) {
        postEmpty("/repos/$owner/$repo/actions/runs/$runId/rerun-failed-jobs")
    }

    /** Workflows defined in a repo (for manual dispatch, v1.11). */
    fun listWorkflows(owner: String, repo: String): List<GhWorkflow> {
        val o = get("/repos/$owner/$repo/actions/workflows?per_page=30")
        val arr = o.optJSONArray("workflows") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val w = arr.getJSONObject(i)
            GhWorkflow(
                id = w.optLong("id"),
                name = w.optString("name"),
                path = w.optString("path"),
                state = w.optString("state")
            )
        }
    }

    /** Manually run a workflow on a branch (workflow_dispatch). */
    fun dispatchWorkflow(owner: String, repo: String, workflowId: Long, ref: String) {
        post(
            "/repos/$owner/$repo/actions/workflows/$workflowId/dispatches",
            JSONObject().put("ref", ref)
        )
    }

    /** Cancel a queued or in-progress run. */
    fun cancelWorkflowRun(owner: String, repo: String, runId: Long) {
        postEmpty("/repos/$owner/$repo/actions/runs/$runId/cancel")
    }

    // ---------------- Actions secrets (v1.6) ----------------

    /** Secret names only — GitHub never returns values. */
    fun listSecrets(owner: String, repo: String): List<GhSecret> {
        val o = get("/repos/$owner/$repo/actions/secrets?per_page=100")
        val arr = o.optJSONArray("secrets") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val s = arr.getJSONObject(i)
            GhSecret(
                name = s.optString("name"),
                createdAt = s.optString("created_at"),
                updatedAt = s.optString("updated_at")
            )
        }
    }

    /** Public key used to encrypt a secret value (libsodium sealed box). */
    fun getSecretsPublicKey(owner: String, repo: String): GhSecretsPublicKey {
        val o = get("/repos/$owner/$repo/actions/secrets/public-key")
        return GhSecretsPublicKey(
            keyId = o.optString("key_id"),
            key = o.optString("key")
        )
    }

    /** Create or update a secret (value must already be sealed-box encrypted + Base64). */
    fun putSecret(owner: String, repo: String, name: String, encryptedValue: String, keyId: String) {
        val body = JSONObject()
            .put("encrypted_value", encryptedValue)
            .put("key_id", keyId)
        put("/repos/$owner/$repo/actions/secrets/$name", body)
    }

    /** Delete a secret. */
    fun deleteSecret(owner: String, repo: String, name: String) {
        deleteEmpty("/repos/$owner/$repo/actions/secrets/$name")
    }

    /** Full recursive tree of a branch (truncated at 100k entries by GitHub). */
    @Throws(IOException::class, ApiException::class)
    fun getTree(owner: String, repo: String, branch: String): List<TreeEntry> {
        // Branch names can contain '/' — the tree sha is a single path
        // segment, so it must be encoded (feature/x -> feature%2Fx).
        val encodedBranch = java.net.URLEncoder.encode(branch, "UTF-8")
        val o = get("/repos/$owner/$repo/git/trees/$encodedBranch?recursive=1")
        if (o.optBoolean("truncated")) {
            // Very large repo — the caller shows a warning; entries are
            // still usable, just incomplete.
        }
        val arr = o.optJSONArray("tree") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val e = arr.getJSONObject(i)
            TreeEntry(
                path = e.optString("path"),
                type = e.optString("type"),
                sha = e.optString("sha"),
                size = if (e.has("size")) e.optLong("size") else null
            )
        }
    }

    // ------------------------------------------------------------------
    // File contents (Contents API — single files)
    // ------------------------------------------------------------------

    private val binaryExtensions = setOf(
        "apk", "aab", "zip", "rar", "7z", "tar", "gz", "jar", "aar",
        "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "icns",
        "mp3", "mp4", "wav", "ogg", "webm", "mov", "pdf", "doc", "docx",
        "xls", "xlsx", "ppt", "pptx", "ttf", "otf", "woff", "woff2",
        "so", "dex", "class", "db", "sqlite", "bin", "dat", "exe", "dll"
    )

    /** Max file the viewer will download and render (1 MB). */
    val viewerSizeLimitBytes: Long = 1024L * 1024L

    @Throws(IOException::class, ApiException::class)
    fun getFileContent(
        owner: String, repo: String, path: String, ref: String
    ): FileContent {
        val encodedPath = path.split("/").joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val encodedRef = java.net.URLEncoder.encode(ref, "UTF-8")
        val o = get("/repos/$owner/$repo/contents/$encodedPath?ref=$encodedRef")
        val size = o.optLong("size")
        val sha = o.optString("sha")
        val ext = path.substringAfterLast('.', "").lowercase()
        if (size > viewerSizeLimitBytes || ext in binaryExtensions) {
            return FileContent(path, sha, size, bytes = null, isBinary = true)
        }
        val raw = o.optString("content").replace("\n", "").replace("\r", "")
        val bytes = try {
            Base64.decode(raw, Base64.DEFAULT)
        } catch (e: IllegalArgumentException) {
            ByteArray(0)
        }
        // NUL byte in the first 8 KB = binary despite the extension.
        val isBinary = bytes.take(8192).any { it == 0.toByte() }
        return FileContent(path, sha, size, bytes = bytes, isBinary = isBinary)
    }

    /** Raw download URL bytes (used by the viewer for large/binary files). */
    @Throws(IOException::class, ApiException::class)
    fun downloadRaw(owner: String, repo: String, path: String, ref: String): ByteArray {
        val url = "https://raw.githubusercontent.com/$owner/$repo/$ref/$path"
        // Private repos need the token here too — without it GitHub
        // answers 404 on raw.githubusercontent.com.
        val token = tokenProvider() ?: ""
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .header("User-Agent", "GitHub-Tools-Android/1.0").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "raw download failed")
            return response.body?.bytes() ?: ByteArray(0)
        }
    }

    /**
     * Create or update a single file through the Contents API.
     * Pass [sha] = null to create, the file's sha to update.
     */
    @Throws(IOException::class, ApiException::class)
    fun putFileContent(
        owner: String, repo: String, path: String, branch: String,
        bytes: ByteArray, message: String, sha: String?
    ): String {
        val encodedPath = path.split("/").joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val body = JSONObject()
            .put("message", message)
            .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("branch", branch)
        if (sha != null) body.put("sha", sha)
        val o = put("/repos/$owner/$repo/contents/$encodedPath", body)
        return o.optJSONObject("commit")?.optString("sha").orEmpty()
    }

    /** Delete a single file through the Contents API. */
    @Throws(IOException::class, ApiException::class)
    fun deleteFileContent(
        owner: String, repo: String, path: String, branch: String,
        sha: String, message: String
    ) {
        val encodedPath = path.split("/").joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val body = JSONObject()
            .put("message", message)
            .put("sha", sha)
            .put("branch", branch)
        delete("/repos/$owner/$repo/contents/$encodedPath", body)
    }

    // ------------------------------------------------------------------
    // Git Data API — the bulk-upload engine (see BulkUploader)
    // ------------------------------------------------------------------

    @Throws(IOException::class, ApiException::class)
    fun getBranchHeadSha(owner: String, repo: String, branch: String): String {
        val o = get("/repos/$owner/$repo/git/ref/heads/$branch")
        return o.optJSONObject("object")?.optString("sha").orEmpty()
    }

    @Throws(IOException::class, ApiException::class)
    fun getCommitTreeSha(owner: String, repo: String, commitSha: String): String {
        val o = get("/repos/$owner/$repo/git/commits/$commitSha")
        return o.optJSONObject("tree")?.optString("sha").orEmpty()
    }

    /** Create a blob from raw bytes (Base64). Returns the blob sha.
        [onProgress] reports (bytesWritten, contentLength) of the
        JSON request body as it is sent, so the UI can show live
        byte progress + ETA instead of a frozen 0%. The JSON body
        is Base64 (~4/3 of the file), so callers map the fraction
        onto the file's own size. */
    @Throws(IOException::class, ApiException::class)
    fun createBlob(
        owner: String,
        repo: String,
        bytes: ByteArray,
        onProgress: ((bytesWritten: Long, contentLength: Long) -> Unit)? = null
    ): String {
        val body = JSONObject()
            .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("encoding", "base64")
        val requestBody = body.toString().toRequestBody(jsonMediaType)
        val counted = if (onProgress != null) {
            CountingRequestBody(requestBody, onProgress)
        } else {
            requestBody
        }
        return postBody("/repos/$owner/$repo/git/blobs", counted).optString("sha")
    }

    /**
     * Direct single-file upload through the Contents API (v1.10,
     * the "Direct" method). ONE request creates the file AND its
     * commit — the fastest way to upload a single file (the blob
     * path needs blob + tree + commit + ref = 4 requests for one
     * file). Only for single files: a folder would need one
     * request AND one commit per file. If [existingSha] is given
     * the file is updated instead of created. Returns the new
     * commit SHA. Limit: GitHub caps Contents-API files at
     * 100 MB; the caller checks the size first.
     */
    @Throws(IOException::class, ApiException::class)
    fun uploadFileDirect(
        owner: String,
        repo: String,
        path: String,
        branch: String,
        bytes: ByteArray,
        commitMessage: String,
        existingSha: String? = null
    ): String {
        val encodedPath = path.split("/").joinToString("/") { segment ->
            java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        val body = JSONObject()
            .put("message", commitMessage)
            .put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("branch", branch)
        if (existingSha != null) body.put("sha", existingSha)
        val o = put("/repos/$owner/$repo/contents/$encodedPath", body)
        return o.optJSONObject("commit")?.optString("sha").orEmpty()
    }

    /**
     * Create a tree. When [entries] has more than 100 items GitHub
     * rejects the call, so chunk with base_tree chaining: each chunk
     * builds on the previous tree, which GitHub merges.
     */
    @Throws(IOException::class, ApiException::class)
    fun createTree(
        owner: String, repo: String,
        baseTreeSha: String?,
        entries: List<JSONObject>
    ): String {
        var base: String? = baseTreeSha
        var result = ""
        for (chunk in entries.chunked(100)) {
            val body = JSONObject()
            if (base != null) body.put("base_tree", base)
            body.put("tree", JSONArray(chunk))
            result = post("/repos/$owner/$repo/git/trees", body).optString("sha")
            base = result
        }
        return result
    }

    @Throws(IOException::class, ApiException::class)
    fun createCommit(
        owner: String, repo: String,
        message: String, treeSha: String, parentSha: String
    ): String {
        val body = JSONObject()
            .put("message", message)
            .put("tree", treeSha)
            .put("parents", JSONArray(listOf(parentSha)))
        return post("/repos/$owner/$repo/git/commits", body).optString("sha")
    }

    @Throws(IOException::class, ApiException::class)
    fun updateBranchRef(owner: String, repo: String, branch: String, commitSha: String) {
        val body = JSONObject().put("sha", commitSha).put("force", false)
        patch("/repos/$owner/$repo/git/refs/heads/$branch", body)
    }

    /** Delete a tree entry (file or folder) by writing a tree with sha=null. */
    @Throws(IOException::class, ApiException::class)
    fun deleteTreeEntry(
        owner: String, repo: String, branch: String,
        path: String, message: String
    ): String {
        val headSha = getBranchHeadSha(owner, repo, branch)
        val baseTree = getCommitTreeSha(owner, repo, headSha)
        val entry = JSONObject()
            .put("path", path)
            .put("mode", "040000")
            .put("type", "tree")
            .put("sha", JSONObject.NULL)
        val treeSha = createTree(owner, repo, baseTree, listOf(entry))
        val commitSha = createCommit(owner, repo, message, treeSha, headSha)
        updateBranchRef(owner, repo, branch, commitSha)
        return commitSha
    }

    // ------------------------------------------------------------------
    // OAuth Device Flow (github.com/login/device/code)
    // ------------------------------------------------------------------

    /**
     * Start the device flow. [clientId] comes from a GitHub OAuth App
     * the user creates (Settings → OAuth client ID). No client secret
     * is needed for device flow.
     */
    @Throws(IOException::class, ApiException::class)
    fun requestDeviceCode(clientId: String, scope: String = "repo"): DeviceCode {
        val body = JSONObject().put("client_id", clientId).put("scope", scope)
        val request = Request.Builder()
            .url("https://github.com/login/device/code")
            .header("Accept", "application/json")
            .header("User-Agent", "GitHub-Tools-Android/1.0")
            .post(body.toString().toRequestBody(jsonMediaType)).build()
        val o = callJson(request)
        return DeviceCode(
            deviceCode = o.optString("device_code"),
            userCode = o.optString("user_code"),
            verificationUri = o.optString("verification_uri"),
            expiresInSeconds = o.optInt("expires_in", 900),
            intervalSeconds = o.optInt("interval", 5)
        )
    }

    /**
     * Poll for the access token. Returns the token, or null when the
     * user has not authorised yet (authorization_pending). Throws
     * ApiException for expired / denied codes.
     */
    @Throws(IOException::class, ApiException::class)
    fun pollDeviceToken(clientId: String, deviceCode: String): String? {
        val body = JSONObject()
            .put("client_id", clientId)
            .put("device_code", deviceCode)
            .put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
        val request = Request.Builder()
            .url("https://github.com/login/oauth/access_token")
            .header("Accept", "application/json")
            .header("User-Agent", "GitHub-Tools-Android/1.0")
            .post(body.toString().toRequestBody(jsonMediaType)).build()
        val o = callJson(request)
        val error = o.optString("error")
        if (error == "authorization_pending") return null
        if (error.isNotBlank()) throw ApiException(400, "device flow: $error")
        return o.optString("access_token").ifBlank { null }
    }

    // ------------------------------------------------------------------
    // Errors
    // ------------------------------------------------------------------

    /** A non-2xx GitHub response, with a human-readable message. */
    class ApiException(val code: Int, rawBody: String, val retryAfterSeconds: Int? = null) : IOException(messageOf(code, rawBody)) {
        companion object {
            fun messageOf(code: Int, rawBody: String): String {
                val detail = try {
                    JSONObject(rawBody).optString("message").ifBlank { rawBody }
                } catch (e: Exception) {
                    rawBody
                }
                return when (code) {
                    401 -> "Bad credentials (401). Check the token — it may be expired, revoked, or typed wrong."
                    403 -> "Forbidden (403). ${detail.ifBlank { "Rate limit or missing scope." }}"
                    404 -> "Not found (404). ${detail.ifBlank { "Repo, branch or file does not exist, or the token lacks access." }}"
                    422 -> "Validation failed (422). $detail"
                    else -> "GitHub error $code. $detail"
                }.trim()
            }
        }
    }
}
