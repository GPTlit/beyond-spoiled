package com.example.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class LocalMediaEntry(
    val id: String,
    val uriString: String,
    val title: String,
    val mimeType: String,
    val isAudio: Boolean,
    val addedAtMs: Long
) {
    fun toMediaItem(): MediaItem = MediaItem(
        id = "local_${id.hashCode()}",
        title = title,
        type = MediaType.MOVIE,
        provider = if (isAudio) "Device Audio" else "Device Video",
        category = if (isAudio) "Audio Queue" else "Local Video Queue",
        streamUrl = uriString
    )
}

object LocalMediaQueueStore {
    private const val PREFS_NAME = "beyond_local_media_queue"
    private const val KEY_QUEUE_JSON = "queue_json"

    private val _queue = MutableStateFlow<List<LocalMediaEntry>>(emptyList())
    val queue: StateFlow<List<LocalMediaEntry>> = _queue.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadIfNeeded(context: Context): List<LocalMediaEntry> {
        if (loaded) return _queue.value
        synchronized(this) {
            if (!loaded) {
                _queue.value = readFromPrefs(context)
                loaded = true
            }
        }
        return _queue.value
    }

    fun addPickedUris(context: Context, uris: List<Uri>): List<LocalMediaEntry> {
        if (uris.isEmpty()) return loadIfNeeded(context)
        val appCtx = context.applicationContext
        loadIfNeeded(appCtx)

        val resolver = appCtx.contentResolver
        val added = uris.map { uri ->
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
            val title = resolveDisplayName(appCtx, uri)
            val isAudio = mime.startsWith("audio/") ||
                title.endsWith(".mp3", true) ||
                title.endsWith(".flac", true) ||
                title.endsWith(".m4a", true) ||
                title.endsWith(".wav", true) ||
                title.endsWith(".ogg", true)

            LocalMediaEntry(
                id = uri.toString(),
                uriString = uri.toString(),
                title = title,
                mimeType = mime.ifBlank { if (isAudio) "audio/*" else "video/*" },
                isAudio = isAudio,
                addedAtMs = System.currentTimeMillis()
            )
        }

        val currentById = _queue.value.associateBy { it.uriString }.toMutableMap()
        added.forEach { currentById[it.uriString] = it }
        val merged = currentById.values.sortedByDescending { it.addedAtMs }
        persist(appCtx, merged)
        return added
    }

    fun addManualEntryForTest(context: Context, entry: LocalMediaEntry) {
        loadIfNeeded(context)
        val updated = (_queue.value.filterNot { it.id == entry.id } + entry)
            .sortedByDescending { it.addedAtMs }
        persist(context, updated)
    }

    fun removeEntry(context: Context, id: String) {
        loadIfNeeded(context)
        val updated = _queue.value.filterNot { it.id == id || it.uriString == id }
        persist(context, updated)
    }

    fun clearQueue(context: Context) {
        persist(context, emptyList())
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (col >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(col)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Local Media File"
    }

    private fun readFromPrefs(context: Context): List<LocalMediaEntry> {
        return try {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_QUEUE_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val uri = obj.optString("uriString")
                    if (id.isNotBlank() && uri.isNotBlank()) {
                        add(
                            LocalMediaEntry(
                                id = id,
                                uriString = uri,
                                title = obj.optString("title", "Local Media"),
                                mimeType = obj.optString("mimeType", "video/*"),
                                isAudio = obj.optBoolean("isAudio", false),
                                addedAtMs = obj.optLong("addedAtMs", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(context: Context, list: List<LocalMediaEntry>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("uriString", item.uriString)
                    put("title", item.title)
                    put("mimeType", item.mimeType)
                    put("isAudio", item.isAudio)
                    put("addedAtMs", item.addedAtMs)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_QUEUE_JSON, arr.toString())
            .apply()
        _queue.value = list
        loaded = true
    }
}
