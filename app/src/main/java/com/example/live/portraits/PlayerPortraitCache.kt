package com.example.live.portraits

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class PlayerPortraitCache(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    companion object {
        const val HIT_TTL_MS = 14L * 24L * 60L * 60L * 1000L
        const val MISS_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val THUMB_SIZE_PX = 180
        private const val FULL_SIZE_PX = 360
        private const val MIN_VALID_IMAGE_BYTES = 64
    }

    private val cacheDir: File by lazy {
        File(context.filesDir, "player_portraits").apply {
            if (!exists()) mkdirs()
        }
    }

    data class CachedImageFiles(
        val thumbPath: String,
        val fullPath: String
    )

    suspend fun downloadAndStoreImage(
        internalPlayerId: String,
        imageUrl: String
    ): CachedImageFiles? = withContext(Dispatchers.IO) {
        if (PlayerIdentityMatcher.isPlaceholderUrl(imageUrl)) return@withContext null
        val bytes = fetchValidImageBytes(imageUrl) ?: return@withContext null
        saveValidatedImageBytes(internalPlayerId, bytes)
    }

    suspend fun storeBase64Image(
        internalPlayerId: String,
        base64Payload: String
    ): CachedImageFiles? = withContext(Dispatchers.IO) {
        val decoded = decodeBase64Image(base64Payload) ?: return@withContext null
        if (!isValidRasterImage(decoded)) return@withContext null
        saveValidatedImageBytes(internalPlayerId, decoded)
    }

    fun decodeBase64Image(payload: String): ByteArray? {
        val trimmed = payload.trim()
        if (trimmed.isBlank()) return null
        val rawBase64 = if (trimmed.startsWith("data:image", ignoreCase = true) && trimmed.contains(",")) {
            val header = trimmed.substringBefore(",")
            if (header.contains("svg", ignoreCase = true)) return null
            trimmed.substringAfter(",")
        } else {
            trimmed
        }
        return try {
            Base64.decode(rawBase64, Base64.DEFAULT)
        } catch (_: Exception) {
            null
        }
    }

    fun isValidRasterImage(bytes: ByteArray): Boolean {
        if (bytes.size < MIN_VALID_IMAGE_BYTES) return false
        val headAscii = String(bytes, 0, minOf(bytes.size, 32), Charsets.UTF_8)
            .trimStart()
            .lowercase(Locale.US)
        if (headAscii.startsWith("<!doc") ||
            headAscii.startsWith("<html") ||
            headAscii.startsWith("<svg") ||
            headAscii.startsWith("{") ||
            headAscii.startsWith("[")
        ) {
            return false
        }
        val isPng = bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val isJpeg = bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        val isWebp = bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        return isPng || isJpeg || isWebp
    }

    fun isLocalCacheValid(thumbPath: String?, fullPath: String?): Boolean {
        val tOk = !thumbPath.isNullOrBlank() && File(thumbPath).let { it.exists() && it.length() > 0L }
        val fOk = !fullPath.isNullOrBlank() && File(fullPath).let { it.exists() && it.length() > 0L }
        return tOk || fOk
    }

    private fun fetchValidImageBytes(url: String): ByteArray? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "image/webp,image/png,image/jpeg,*/*;q=0.8")
                .header("User-Agent", "BeyondFootballApp/1.0 (Android)")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val ct = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                if (ct.contains("text/html") || ct.contains("svg") || ct.contains("json")) {
                    return null
                }
                val bytes = resp.body?.bytes() ?: return null
                if (!isValidRasterImage(bytes)) return null
                bytes
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveValidatedImageBytes(
        internalPlayerId: String,
        bytes: ByteArray
    ): CachedImageFiles? {
        val safeName = internalPlayerId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val thumbFile = File(cacheDir, "${safeName}_thumb.webp")
        val fullFile = File(cacheDir, "${safeName}_full.webp")

        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return try {
            val fullBmp = centerCropSquareScale(decoded, FULL_SIZE_PX)
            val thumbBmp = centerCropSquareScale(decoded, THUMB_SIZE_PX)
            writeWebp(fullBmp, fullFile, quality = 86)
            writeWebp(thumbBmp, thumbFile, quality = 82)
            if (fullBmp != decoded) fullBmp.recycle()
            if (thumbBmp != decoded && thumbBmp != fullBmp) thumbBmp.recycle()
            decoded.recycle()
            CachedImageFiles(
                thumbPath = thumbFile.absolutePath,
                fullPath = fullFile.absolutePath
            )
        } catch (_: Exception) {
            decoded.recycle()
            null
        }
    }

    private fun centerCropSquareScale(src: Bitmap, targetPx: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val cropSize = minOf(w, h)
        val x = ((w - cropSize) / 2).coerceAtLeast(0)
        val y = ((h - cropSize) / 5).coerceAtLeast(0) // slightly higher crop for headshots
        val cropped = if (w == h && w == cropSize) {
            src
        } else {
            Bitmap.createBitmap(src, x, y, cropSize, cropSize)
        }
        val scaled = if (cropped.width == targetPx && cropped.height == targetPx) {
            cropped
        } else {
            Bitmap.createScaledBitmap(cropped, targetPx, targetPx, true)
        }
        if (cropped != src && cropped != scaled) {
            cropped.recycle()
        }
        return scaled
    }

    @Suppress("DEPRECATION")
    private fun writeWebp(bitmap: Bitmap, dest: File, quality: Int) {
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
        val baos = ByteArrayOutputStream()
        bitmap.compress(format, quality, baos)
        FileOutputStream(dest).use { fos ->
            fos.write(baos.toByteArray())
            fos.flush()
        }
    }
}
