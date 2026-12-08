package com.zeronmodz.githubtools.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri

/**
 * Make a theme seed colour from a wallpaper / image.
 *
 * Samples the image down to ~120 px, builds a hue histogram
 * weighted by saturation x brightness (vivid, bright pixels count
 * more; near-grey and near-black pixels are ignored), then returns
 * the dominant hue at a pleasant saturation/value. The result is a
 * single seed colour — the tonal theme builder turns it into the
 * full palette, so a wallpaper theme looks as coherent as a
 * built-in one.
 */
object ThemeFromImage {

    /** Extract a seed colour from [uri], or null if it cannot be read. */
    fun extractSeedColor(context: Context, uri: Uri): Int? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            val sample = maxOf(1, minOf(w, h) / 120)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inScaled = false
            }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val buckets = FloatArray(36)
            val bucketSat = FloatArray(36)
            val bucketVal = FloatArray(36)
            val hsv = FloatArray(3)
            val step = 4
            for (y in 0 until bmp.height step step) {
                for (x in 0 until bmp.width step step) {
                    val px = bmp.getPixel(x, y)
                    android.graphics.Color.colorToHSV(px, hsv)
                    val weight = hsv[1] * hsv[2]
                    if (weight < 0.08f) continue
                    val b = (hsv[0] / 10f).toInt().coerceIn(0, 35)
                    buckets[b] += weight
                    bucketSat[b] += hsv[1] * weight
                    bucketVal[b] += hsv[2] * weight
                }
            }
            bmp.recycle()
            val best = buckets.indices.maxByOrNull { buckets[it] } ?: return null
            if (buckets[best] <= 0f) return null
            val sat = (bucketSat[best] / buckets[best]).coerceIn(0.35f, 0.95f)
            val value = (bucketVal[best] / buckets[best]).coerceIn(0.45f, 0.85f)
            android.graphics.Color.HSVToColor(floatArrayOf(best * 10f + 5f, sat, value))
        } catch (_: Exception) {
            null
        }
    }
}
