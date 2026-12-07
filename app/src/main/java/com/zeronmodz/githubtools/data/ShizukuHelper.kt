package com.zeronmodz.githubtools.data

import android.content.Context
import android.content.pm.PackageManager

/**
 * OPTIONAL Shizuku support — and an honest note about what it does.
 *
 * WHAT SHIZUKU DOES HERE: nothing about the network. Shizuku gives
 * an app shell-level (ADB-privileged) access to the DEVICE. The only
 * thing this app uses it for is reading a picked folder's files
 * directly from the filesystem when SAF is awkward (e.g. very deep
 * trees on some OEM file managers). That is a file-READ convenience.
 *
 * WHAT SHIZUKU DOES NOT DO: it does not speed up uploads, downloads
 * or the network in any way. Upload speed in this app comes from
 * parallel blob uploads (5 concurrent), a single commit through the
 * Git Data API, and OkHttp connection pooling — see BulkUploader.
 * Any claim that Shizuku makes GitHub uploads "super fast" is false
 * and this app must never make it, in code, UI or README.
 *
 * SAFETY: every call here is guarded. If Shizuku is not installed,
 * not running, or permission is denied, these functions return
 * false / do nothing and the app keeps working fully through SAF.
 * The Shizuku option is hidden in Settings unless Shizuku is
 * actually present on the device.
 */
object ShizukuHelper {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    /** True when the Shizuku manager app is installed. */
    fun isInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** True when the Shizuku binder is alive (manager running + this app authorised). */
    fun isBinderAlive(): Boolean {
        return try {
            rikka.shizuku.Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }
    }

    /** True when this app has been granted Shizuku permission. */
    fun hasPermission(): Boolean {
        return try {
            isBinderAlive() &&
                rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Exception) {
            false
        }
    }

    /** Ask Shizuku for permission. The result arrives in the listener. */
    fun requestPermission(requestCode: Int) {
        try {
            if (isBinderAlive()) {
                rikka.shizuku.Shizuku.requestPermission(requestCode)
            }
        } catch (e: Exception) {
            // No Shizuku — caller falls back to SAF silently.
        }
    }
}
