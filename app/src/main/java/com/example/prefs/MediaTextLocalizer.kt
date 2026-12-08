package com.example.prefs

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.BeyondApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

object MediaTextLocalizer {
    private const val PREFS_NAME = "beyond_media_desc_cache"
    private val memoryCache = ConcurrentHashMap<String, String>()

    fun isMostlyArabic(text: String): Boolean {
        val letters = text.count { it.isLetter() }
        if (letters == 0) return false
        val arabicLetters = text.count { ch ->
            val code = ch.code
            code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0x08A0..0x08FF || code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF
        }
        return arabicLetters * 2 >= letters
    }

    private fun cacheKey(text: String, targetLanguage: AppLanguage): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        val hex = digest.take(12).joinToString("") { "%02x".format(it) }
        return "${targetLanguage.code}:$hex"
    }

    fun getCachedOrNull(context: Context, text: String, targetLanguage: AppLanguage): String? {
        if (text.isBlank()) return text
        if (targetLanguage == AppLanguage.EN && !isMostlyArabic(text)) return text
        if (targetLanguage == AppLanguage.AR && isMostlyArabic(text)) return text
        val key = cacheKey(text, targetLanguage)
        memoryCache[key]?.let { return it }
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stored = sp.getString(key, null)?.takeIf { it.isNotBlank() } ?: return null
        memoryCache[key] = stored
        return stored
    }

    suspend fun localizeDescription(
        context: Context,
        text: String,
        targetLanguage: AppLanguage
    ): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        getCachedOrNull(context, clean, targetLanguage)?.let { return it }

        val key = cacheKey(clean, targetLanguage)
        val translated = withContext(Dispatchers.IO) {
            runCatching {
                val snippet = clean.take(1500)
                val encoded = URLEncoder.encode(snippet, "UTF-8")
                val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=${targetLanguage.code}&dt=t&q=$encoded"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Android)")
                    .get()
                    .build()
                BeyondApplication.httpClient(connectTimeoutSec = 6L, readTimeoutSec = 8L)
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val body = resp.body?.string().orEmpty()
                        parseTranslatePayload(body)
                    }
            }.getOrNull()
        }?.takeIf { it.isNotBlank() }

        if (translated != null) {
            memoryCache[key] = translated
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(key, translated)
                .apply()
            return translated
        }
        return clean
    }

    internal fun parseTranslatePayload(rawJson: String): String? {
        if (rawJson.isBlank()) return null
        val root = JSONArray(rawJson)
        val sentences = root.optJSONArray(0) ?: return null
        return buildString {
            for (i in 0 until sentences.length()) {
                val seg = sentences.optJSONArray(i)?.optString(0).orEmpty()
                if (seg.isNotBlank() && seg != "null") {
                    append(seg)
                }
            }
        }.trim().takeIf { it.isNotBlank() }
    }
}

@Composable
fun rememberLocalizedDescription(
    rawText: String,
    language: AppLanguage
): String {
    val context = LocalContext.current
    val initial = remember(rawText, language) {
        MediaTextLocalizer.getCachedOrNull(context, rawText.trim(), language) ?: rawText
    }
    var displayText by remember(rawText, language) { mutableStateOf(initial) }

    LaunchedEffect(rawText, language) {
        val clean = rawText.trim()
        if (clean.isEmpty()) {
            displayText = ""
            return@LaunchedEffect
        }
        val localized = MediaTextLocalizer.localizeDescription(context, clean, language)
        if (localized.isNotBlank()) {
            displayText = localized
        }
    }

    return displayText
}
