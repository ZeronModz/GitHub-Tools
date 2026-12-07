package com.zeronmodz.githubtools.data

import android.content.Context
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * File-backed store for background upload jobs
 * (`filesDir/upload-jobs.json`). The worker and the UI both read and
 * write through here; every save re-reads the file first so a
 * concurrent writer's jobs are not clobbered, and the [jobs] flow
 * lets the UI watch progress live.
 */
class UploadJobStore(context: Context) {

    private val file = File(context.filesDir, "upload-jobs.json")

    private val _jobs = MutableStateFlow<List<UploadJob>>(readAll())
    val jobs: StateFlow<List<UploadJob>> = _jobs.asStateFlow()

    private fun readAll(): List<UploadJob> {
        return try {
            if (!file.exists()) return emptyList()
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { UploadJob.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun persist(list: List<UploadJob>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            file.writeText(arr.toString())
        } catch (e: Exception) {
            // A failed persist must not crash the upload; the in-memory
            // flow still carries the latest state for this session.
        }
        _jobs.value = list
    }

    /** Insert or replace [job] (by id), keeping every other job. */
    @Synchronized
    fun save(job: UploadJob) {
        val current = readAll().toMutableList()
        val index = current.indexOfFirst { it.id == job.id }
        val stamped = job.copy(updatedAt = System.currentTimeMillis())
        if (index >= 0) current[index] = stamped else current.add(stamped)
        persist(current)
    }

    fun get(id: String): UploadJob? = readAll().firstOrNull { it.id == id }

    @Synchronized
    fun delete(id: String) {
        persist(readAll().filter { it.id != id })
    }
}
