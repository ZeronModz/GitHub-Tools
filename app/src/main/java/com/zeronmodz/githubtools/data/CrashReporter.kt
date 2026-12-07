package com.zeronmodz.githubtools.data

import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * Minimal crash capture, so a crash on the phone can actually be
 * diagnosed instead of guessed at: the uncaught exception's stack
 * trace is saved to internal storage, and the app offers to copy it
 * on the next launch. Nothing leaves the device unless the user
 * copies and sends it themselves.
 */
object CrashReporter {

    private const val FILE_NAME = "crash-last.txt"

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val writer = StringWriter()
                error.printStackTrace(PrintWriter(writer))
                val report = "GitHub Tools crash\n" +
                    "Time: ${Date()}\n" +
                    "Thread: ${thread.name}\n\n" +
                    writer.toString()
                context.openFileOutput(FILE_NAME, Context.MODE_PRIVATE).use {
                    it.write(report.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
                // Never let the reporter itself crash the crash path.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun readLastCrash(context: Context): String? {
        return try {
            context.openFileInput(FILE_NAME).bufferedReader().readText()
                .takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun clear(context: Context) {
        try {
            context.deleteFile(FILE_NAME)
        } catch (_: Exception) {
        }
    }
}
