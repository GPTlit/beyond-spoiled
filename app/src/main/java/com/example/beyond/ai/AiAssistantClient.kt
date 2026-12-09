package com.example.beyond.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import com.example.BeyondApplication
import com.example.beyond.business.SupabaseBusinessClient
import com.example.live.data.database.LiveCredentialVault
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL

class AiAssistantClient(
    private val credentialVault: LiveCredentialVault,
    private val httpClient: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 15L,
        readTimeoutSec = 75L
    ),
    private val idTokenProvider: (suspend () -> String?)? = null
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private suspend fun resolveUserIdToken(): String? {
        if (idTokenProvider != null) return idTokenProvider.invoke()
        return runCatching { Firebase.auth.currentUser?.getIdToken(false)?.await()?.token }.getOrNull()
    }

    suspend fun invokeAiApi(
        action: String,
        payload: JSONObject = JSONObject()
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val cfg = credentialVault.getSupabaseConfig()
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Backend service is not configured."))
        }
        val token = resolveUserIdToken()
        if (token.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Admin Google sign-in required."))
        }

        val reqBody = JSONObject(payload.toString()).apply { put("action", action) }
        val builder = Request.Builder()
            .url("${cfg.baseUrl}/functions/v1/beyond-ai-api")
            .header("apikey", cfg.cleanAnonKey)
            .header("Content-Type", "application/json")
            .header("x-beyond-user-token", token)
            .post(reqBody.toString().toRequestBody(jsonMedia))
        if (cfg.isJwtKey) {
            builder.header("Authorization", "Bearer ${cfg.cleanAnonKey}")
        }

        runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!resp.isSuccessful) {
                    throw IllegalStateException(SupabaseBusinessClient.extractJsonErrorMessage(obj, resp.code))
                }
                obj
            }
        }
    }

    companion object {
        fun parseProvider(o: JSONObject): AiProviderConfig {
            val hdrObj = o.optJSONObject("customHeaders") ?: o.optJSONObject("custom_headers_json")
            val headers = buildMap {
                if (hdrObj != null) {
                    val keys = hdrObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = hdrObj.optString(k)
                        if (v.isNotBlank() && v != "null") put(k, v)
                    }
                }
            }
            fun strList(key: String, altKey: String): List<String> {
                val arr = o.optJSONArray(key) ?: o.optJSONArray(altKey) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotBlank()) add(v)
                    }
                }
            }
            return AiProviderConfig(
                id = o.optString("id"),
                name = o.optString("name"),
                providerKind = o.optString("providerKind", o.optString("provider_kind", "AI_LLM")),
                vendor = o.optString("vendor", "gemini"),
                baseUrl = o.optString("baseUrl", o.optString("base_url")).takeIf { it != "null" }.orEmpty(),
                modelId = o.optString("modelId", o.optString("model_id")).takeIf { it != "null" }.orEmpty(),
                authType = o.optString("authType", o.optString("auth_type", "bearer")),
                authHeaderName = o.optString("authHeaderName", o.optString("auth_header_name", "Authorization")),
                hasApiKey = o.optBoolean("hasApiKey", false),
                keyLast4 = o.optString("keyLast4", o.optString("key_last4")).takeIf { it != "null" }.orEmpty(),
                customHeaders = headers,
                capabilities = strList("capabilities", "capabilities"),
                taskRoles = strList("taskRoles", "task_roles"),
                isEnabled = o.optBoolean("isEnabled", o.optBoolean("is_enabled", true)),
                isDefault = o.optBoolean("isDefault", o.optBoolean("is_default", false)),
                isFallback = o.optBoolean("isFallback", o.optBoolean("is_fallback", false)),
                lastTestStatus = o.optString("lastTestStatus", o.optString("last_test_status", "UNTESTED")),
                lastTestedAt = o.optString("lastTestedAt", o.optString("last_tested_at")).takeIf { it.isNotBlank() && it != "null" },
                lastTestMessage = o.optString("lastTestMessage", o.optString("last_test_message")).takeIf { it.isNotBlank() && it != "null" }
            )
        }

        fun parseConversation(o: JSONObject): AiConversation = AiConversation(
            id = o.optString("id"),
            title = o.optString("title", "Conversation").ifBlank { "Conversation" },
            activeProviderId = o.optString("active_provider_id").takeIf { it.isNotBlank() && it != "null" },
            activeModel = o.optString("active_model").takeIf { it.isNotBlank() && it != "null" },
            updatedAt = o.optString("updated_at")
        )

        fun parseMessage(o: JSONObject): AiChatMessage {
            val attArr = o.optJSONArray("attachments_json")
            val attachments = buildList {
                if (attArr != null) {
                    for (i in 0 until attArr.length()) {
                        val a = attArr.optJSONObject(i) ?: continue
                        add(
                            AiChatAttachment(
                                kind = a.optString("kind", "file"),
                                name = a.optString("name", "attachment"),
                                mimeType = a.optString("mimeType"),
                                sizeBytes = a.optLong("sizeBytes", 0L)
                            )
                        )
                    }
                }
            }
            val toolArr = o.optJSONArray("tool_calls_json")
            val tools = buildList {
                if (toolArr != null) {
                    for (i in 0 until toolArr.length()) {
                        val t = toolArr.optJSONObject(i) ?: continue
                        add(
                            AiToolCallBadge(
                                id = t.optString("id"),
                                name = t.optString("name"),
                                summary = t.optString("summary"),
                                isError = t.optBoolean("isError", false)
                            )
                        )
                    }
                }
            }
            val citArr = o.optJSONArray("citations_json")
            val citations = buildList {
                if (citArr != null) {
                    for (i in 0 until citArr.length()) {
                        val c = citArr.optJSONObject(i) ?: continue
                        add(
                            AiCitation(
                                title = c.optString("title", c.optString("url")),
                                url = c.optString("url"),
                                snippet = c.optString("snippet")
                            )
                        )
                    }
                }
            }
            val imgArr = o.optJSONArray("generated_images_json")
            val images = buildList {
                if (imgArr != null) {
                    for (i in 0 until imgArr.length()) {
                        val im = imgArr.optJSONObject(i) ?: continue
                        add(
                            AiGeneratedImage(
                                dataUrl = im.optString("dataUrl").takeIf { it.isNotBlank() && it != "null" },
                                remoteUrl = im.optString("remoteUrl").takeIf { it.isNotBlank() && it != "null" },
                                caption = im.optString("caption")
                            )
                        )
                    }
                }
            }
            val propArr = o.optJSONArray("proposal_ids")
            val propIds = buildList {
                if (propArr != null) {
                    for (i in 0 until propArr.length()) {
                        val pid = propArr.optString(i).trim()
                        if (pid.isNotBlank()) add(pid)
                    }
                }
            }
            return AiChatMessage(
                id = o.optString("id"),
                conversationId = o.optString("conversation_id"),
                role = o.optString("role", "assistant"),
                content = o.optString("content"),
                modelUsed = o.optString("model_used").takeIf { it.isNotBlank() && it != "null" },
                providerName = o.optString("provider_name").takeIf { it.isNotBlank() && it != "null" },
                attachments = attachments,
                toolCalls = tools,
                citations = citations,
                generatedImages = images,
                proposalIds = propIds,
                createdAt = o.optString("created_at")
            )
        }

        fun parseProposal(o: JSONObject): AiChangeProposal = AiChangeProposal(
            id = o.optString("id"),
            conversationId = o.optString("conversation_id").takeIf { it.isNotBlank() && it != "null" },
            actionType = o.optString("action_type"),
            title = o.optString("title"),
            why = o.optString("why"),
            affectedTarget = o.optString("affected_target"),
            beforeConfigJson = o.optJSONObject("before_config")?.toString(2) ?: "{}",
            afterConfigJson = o.optJSONObject("after_config")?.toString(2) ?: "{}",
            evidenceJson = o.optJSONObject("evidence")?.toString(2) ?: "{}",
            consequences = o.optString("consequences"),
            proposalHash = o.optString("proposal_hash"),
            status = o.optString("status", "PENDING"),
            reviewedBy = o.optString("reviewed_by").takeIf { it.isNotBlank() && it != "null" },
            reviewedAt = o.optString("reviewed_at").takeIf { it.isNotBlank() && it != "null" },
            executionResultJson = o.optJSONObject("execution_result")?.toString(2),
            createdAt = o.optString("created_at")
        )

        fun parseMemory(o: JSONObject): AiMemoryItem = AiMemoryItem(
            id = o.optString("id"),
            memoryKey = o.optString("memory_key"),
            content = o.optString("content"),
            scope = o.optString("scope", "global"),
            updatedAt = o.optString("updated_at")
        )

        fun parseSchedule(o: JSONObject): AiScheduleTask = AiScheduleTask(
            id = o.optString("id"),
            taskKey = o.optString("task_key"),
            label = o.optString("label"),
            scheduleType = o.optString("schedule_type"),
            intervalMinutes = o.optInt("interval_minutes", 180),
            isEnabled = o.optBoolean("is_enabled", true),
            notifyAdmin = o.optBoolean("notify_admin", true),
            lastRunAt = o.optString("last_run_at").takeIf { it.isNotBlank() && it != "null" },
            nextRunAt = o.optString("next_run_at").takeIf { it.isNotBlank() && it != "null" },
            lastSummary = o.optJSONObject("last_report_json")?.optString("summary").orEmpty()
        )

        fun parseHealthReport(o: JSONObject): ChannelHealthReport {
            val repJson = o.optJSONObject("report_json")
            val offArr = repJson?.optJSONArray("offlineItems")
            val unsArr = repJson?.optJSONArray("unstableItems")
            val offList = buildList {
                if (offArr != null) {
                    for (i in 0 until minOf(offArr.length(), 15)) {
                        val item = offArr.optJSONObject(i) ?: continue
                        add("${item.optString("channelName")} (${item.optString("sourceLabel")}): ${item.optString("error")}")
                    }
                }
            }
            val unsList = buildList {
                if (unsArr != null) {
                    for (i in 0 until minOf(unsArr.length(), 15)) {
                        val item = unsArr.optJSONObject(i) ?: continue
                        add("${item.optString("channelName")} (${item.optString("sourceLabel")}): ${item.optInt("latencyMs")}ms")
                    }
                }
            }
            return ChannelHealthReport(
                id = o.optString("id"),
                runType = o.optString("run_type", "ON_DEMAND"),
                summaryText = o.optString("summary_text"),
                totalChecked = o.optInt("total_checked", 0),
                workingCount = o.optInt("working_count", 0),
                offlineCount = o.optInt("offline_count", 0),
                unstableCount = o.optInt("unstable_count", 0),
                changedCount = o.optInt("changed_count", 0),
                offlineHighlights = offList,
                unstableHighlights = unsList,
                createdAt = o.optString("created_at")
            )
        }

        fun parseCmsBoard(o: JSONObject?): CmsBoardSnapshot {
            if (o == null) return CmsBoardSnapshot()
            val catArr = o.optJSONArray("categories")
            val categories = buildList {
                if (catArr != null) {
                    for (i in 0 until catArr.length()) {
                        val c = catArr.optJSONObject(i) ?: continue
                        add(
                            CmsCategoryItem(
                                id = c.optString("id"),
                                slug = c.optString("slug"),
                                name = c.optString("name"),
                                displayOrder = c.optInt("display_order", i),
                                isEnabled = c.optBoolean("is_enabled", true),
                                iconName = c.optString("icon_name", "tv"),
                                imageUrl = c.optString("image_url").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                            )
                        )
                    }
                }
            }
            val chArr = o.optJSONArray("channels")
            val channels = buildList {
                if (chArr != null) {
                    for (i in 0 until chArr.length()) {
                        val ch = chArr.optJSONObject(i) ?: continue
                        val srcArr = ch.optJSONArray("sources")
                        val sources = buildList {
                            if (srcArr != null) {
                                for (j in 0 until srcArr.length()) {
                                    val s = srcArr.optJSONObject(j) ?: continue
                                    val hObj = s.optJSONObject("headers_json")
                                    val hdrs = buildMap {
                                        if (hObj != null) {
                                            val keys = hObj.keys()
                                            while (keys.hasNext()) {
                                                val k = keys.next()
                                                put(k, hObj.optString(k))
                                            }
                                        }
                                    }
                                    add(
                                        CmsChannelSourceItem(
                                            id = s.optString("id"),
                                            channelId = s.optString("channel_id"),
                                            label = s.optString("label", "Source"),
                                            streamUrl = s.optString("stream_url"),
                                            streamType = s.optString("stream_type", "HLS"),
                                            referer = s.optString("referer").takeIf { it != "null" }.orEmpty(),
                                            userAgent = s.optString("user_agent").takeIf { it != "null" }.orEmpty(),
                                            headers = hdrs,
                                            audioUrl = s.optString("audio_url").takeIf { it != "null" }.orEmpty(),
                                            isEnabled = s.optBoolean("is_enabled", true),
                                            priorityOrder = s.optInt("priority_order", j),
                                            healthStatus = s.optString("health_status", "UNVERIFIED"),
                                            lastStatusCode = if (s.has("last_status_code") && !s.isNull("last_status_code")) s.optInt("last_status_code") else null,
                                            lastLatencyMs = if (s.has("last_latency_ms") && !s.isNull("last_latency_ms")) s.optInt("last_latency_ms") else null,
                                            lastError = s.optString("last_error").takeIf { it.isNotBlank() && it != "null" },
                                            lastCheckedAt = s.optString("last_checked_at").takeIf { it.isNotBlank() && it != "null" }
                                        )
                                    )
                                }
                            }
                        }
                        val verArr = ch.optJSONArray("versions")
                        val versions = buildList {
                            if (verArr != null) {
                                for (v in 0 until verArr.length()) {
                                    val vo = verArr.optJSONObject(v) ?: continue
                                    add(
                                        CmsChannelVersionItem(
                                            id = vo.optString("id"),
                                            channelId = vo.optString("channel_id"),
                                            versionNumber = vo.optInt("version_number", 1),
                                            changedBy = vo.optString("changed_by"),
                                            changeReason = vo.optString("change_reason"),
                                            createdAt = vo.optString("created_at")
                                        )
                                    )
                                }
                            }
                        }
                        add(
                            CmsChannelItem(
                                id = ch.optString("id"),
                                channelKey = ch.optString("channel_key"),
                                categoryId = ch.optString("category_id").takeIf { it.isNotBlank() && it != "null" },
                                name = ch.optString("name"),
                                logoUrl = ch.optString("logo_url").takeIf { it != "null" }.orEmpty(),
                                countryCode = ch.optString("country_code").takeIf { it != "null" }.orEmpty(),
                                language = ch.optString("language").takeIf { it != "null" }.orEmpty(),
                                isPublished = ch.optBoolean("is_published", true),
                                isEnabled = ch.optBoolean("is_enabled", true),
                                sortOrder = ch.optInt("sort_order", i),
                                activeVersion = ch.optInt("active_version", 1),
                                healthStatus = ch.optString("health_status", "UNVERIFIED"),
                                lastCheckedAt = ch.optString("last_checked_at").takeIf { it.isNotBlank() && it != "null" },
                                sources = sources,
                                versions = versions
                            )
                        )
                    }
                }
            }
            return CmsBoardSnapshot(
                channelsMasterEnabled = o.optBoolean("channelsMasterEnabled", true),
                channelsCmsVersion = o.optInt("channelsCmsVersion", 1),
                categories = categories,
                channels = channels
            )
        }

        fun parseInspection(o: JSONObject?): CmsStreamInspection? {
            if (o == null) return null
            val hintsArr = o.optJSONArray("detectedMediaHints")
            val hints = buildList {
                if (hintsArr != null) {
                    for (i in 0 until hintsArr.length()) {
                        val h = hintsArr.optString(i).trim()
                        if (h.isNotBlank()) add(h)
                    }
                }
            }
            return CmsStreamInspection(
                ok = o.optBoolean("ok", false),
                url = o.optString("url"),
                finalUrl = o.optString("finalUrl", o.optString("url")),
                statusCode = o.optInt("statusCode", 0),
                latencyMs = o.optInt("latencyMs", 0),
                contentType = o.optString("contentType"),
                classification = o.optString("classification"),
                isHtmlPage = o.optBoolean("isHtmlPage", false),
                isHlsPlaylist = o.optBoolean("isHlsPlaylist", false),
                hasSeparateAudioTrack = o.optBoolean("hasSeparateAudioTrack", false),
                isDrmSignaled = o.optBoolean("isDrmSignaled", false),
                detectedMediaHints = hints,
                error = o.optString("error").takeIf { it.isNotBlank() && it != "null" }
            )
        }

        suspend fun readAndCompressImageAttachment(context: Context, uri: Uri): AiChatAttachment? = withContext(Dispatchers.IO) {
            runCatching {
                val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 1280) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(
                    rawBytes,
                    0,
                    rawBytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample }
                ) ?: return@withContext null

                val out = ByteArrayOutputStream()
                var quality = 84
                do {
                    out.reset()
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    quality -= 12
                } while (out.size() > 750_000 && quality >= 36)
                bmp.recycle()

                val bytes = out.toByteArray()
                val name = resolveFileName(context, uri) ?: "image.jpg"
                AiChatAttachment(
                    kind = "image",
                    name = name,
                    mimeType = "image/jpeg",
                    sizeBytes = bytes.size.toLong(),
                    base64Data = Base64.encodeToString(bytes, Base64.NO_WRAP),
                    localPreviewUri = uri.toString()
                )
            }.getOrNull()
        }

        suspend fun readDocumentAttachment(context: Context, uri: Uri): AiChatAttachment? = withContext(Dispatchers.IO) {
            runCatching {
                val name = resolveFileName(context, uri) ?: "document.txt"
                val mime = context.contentResolver.getType(uri) ?: "text/plain"
                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.readNBytes(250_000)
                } ?: return@withContext null
                val rawText = bytes.toString(Charsets.UTF_8)
                    .replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), " ")
                    .trim()
                    .take(12_000)
                AiChatAttachment(
                    kind = "document",
                    name = name,
                    mimeType = mime,
                    sizeBytes = bytes.size.toLong(),
                    textContent = rawText.ifBlank { "[Binary/document uploaded: $name (${bytes.size} bytes)]" },
                    localPreviewUri = uri.toString()
                )
            }.getOrNull()
        }

        suspend fun saveImageToGallery(context: Context, image: AiGeneratedImage): Result<String> = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    !image.dataUrl.isNullOrBlank() -> {
                        val b64 = image.dataUrl.substringAfter("base64,", image.dataUrl)
                        Base64.decode(b64, Base64.DEFAULT)
                    }
                    !image.remoteUrl.isNullOrBlank() -> {
                        URL(image.remoteUrl).openStream().use { it.readBytes() }
                    }
                    else -> throw IllegalStateException("No image payload to save")
                }
                val fileName = "beyond_ai_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/BeyondAI")
                    }
                }
                val resolver = context.contentResolver
                val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create MediaStore image entry")
                resolver.openOutputStream(destUri)?.use { it.write(bytes) }
                fileName
            }
        }

        private fun resolveFileName(context: Context, uri: Uri): String? {
            return runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
        }
    }
}
