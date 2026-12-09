package com.example.beyond.ai

data class AiProviderConfig(
    val id: String = "",
    val name: String = "",
    val providerKind: String = "AI_LLM", // AI_LLM | CUSTOM_API_TOOL
    val vendor: String = "gemini", // gemini | openai | anthropic | openai_compatible | custom_http
    val baseUrl: String = "",
    val modelId: String = "",
    val authType: String = "bearer", // api_key | bearer | custom_header | none
    val authHeaderName: String = "Authorization",
    val hasApiKey: Boolean = false,
    val keyLast4: String = "",
    val customHeaders: Map<String, String> = emptyMap(),
    val capabilities: List<String> = AiProviderAutoDetector.UNIFIED_CAPABILITIES,
    val taskRoles: List<String> = AiProviderAutoDetector.UNIFIED_TASK_ROLES,
    val isEnabled: Boolean = true,
    val isDefault: Boolean = false,
    val isFallback: Boolean = false,
    val lastTestStatus: String = "UNTESTED",
    val lastTestedAt: String? = null,
    val lastTestMessage: String? = null
) {
    val isCustomApiTool: Boolean get() = providerKind.equals("CUSTOM_API_TOOL", ignoreCase = true)
}

data class DetectedAiProviderPreset(
    val name: String,
    val vendor: String,
    val baseUrl: String,
    val modelId: String,
    val authType: String,
    val authHeaderName: String,
    val isConfident: Boolean = true
)

object AiProviderAutoDetector {
    val UNIFIED_CAPABILITIES = listOf("text", "vision", "tools", "image_gen", "audio", "video")
    val UNIFIED_TASK_ROLES = listOf("general", "reasoning", "coding", "image_gen", "vision", "audio", "video")

    fun normalizeApiKey(rawKey: String): String {
        var key = rawKey.trim()
        if ((key.startsWith("\"") && key.endsWith("\"")) || (key.startsWith("'") && key.endsWith("'"))) {
            key = key.drop(1).dropLast(1).trim()
        }
        val eqIdx = key.indexOf('=')
        if (eqIdx in 1..30) {
            val prefix = key.substring(0, eqIdx).trim()
            if (prefix.equals("GEMINI_API_KEY", ignoreCase = true) ||
                prefix.equals("OPENAI_API_KEY", ignoreCase = true) ||
                prefix.equals("ANTHROPIC_API_KEY", ignoreCase = true) ||
                prefix.equals("API_KEY", ignoreCase = true)
            ) {
                key = key.substring(eqIdx + 1).trim().trim('"', '\'')
            }
        }
        if (key.startsWith("Bearer ", ignoreCase = true)) {
            key = key.substring(7).trim()
        }
        return key
    }

    fun detectFromKey(rawKey: String): DetectedAiProviderPreset {
        val key = normalizeApiKey(rawKey)
        return when {
            key.startsWith("AIza", ignoreCase = true) -> DetectedAiProviderPreset(
                name = "Google Gemini",
                vendor = "gemini",
                baseUrl = "https://generativelanguage.googleapis.com",
                modelId = "gemini-3.5-flash-lite",
                authType = "api_key",
                authHeaderName = "x-goog-api-key",
                isConfident = true
            )
            key.startsWith("sk-ant-") -> DetectedAiProviderPreset(
                name = "Anthropic Claude",
                vendor = "anthropic",
                baseUrl = "https://api.anthropic.com",
                modelId = "claude-sonnet-4-20250514",
                authType = "api_key",
                authHeaderName = "x-api-key",
                isConfident = true
            )
            key.startsWith("gsk_") -> DetectedAiProviderPreset(
                name = "Groq",
                vendor = "openai_compatible",
                baseUrl = "https://api.groq.com/openai/v1",
                modelId = "llama-3.3-70b-versatile",
                authType = "bearer",
                authHeaderName = "Authorization",
                isConfident = true
            )
            key.startsWith("sk-or-") -> DetectedAiProviderPreset(
                name = "OpenRouter",
                vendor = "openai_compatible",
                baseUrl = "https://openrouter.ai/api/v1",
                modelId = "openai/gpt-4o-mini",
                authType = "bearer",
                authHeaderName = "Authorization",
                isConfident = true
            )
            key.startsWith("sk-") -> DetectedAiProviderPreset(
                name = "OpenAI",
                vendor = "openai",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-4o",
                authType = "bearer",
                authHeaderName = "Authorization",
                isConfident = true
            )
            else -> DetectedAiProviderPreset(
                name = "Google Gemini",
                vendor = "gemini",
                baseUrl = "https://generativelanguage.googleapis.com",
                modelId = "gemini-3.5-flash-lite",
                authType = "api_key",
                authHeaderName = "x-goog-api-key",
                isConfident = false
            )
        }
    }

    fun buildUnifiedProviderDraft(rawKey: String, customName: String = ""): AiProviderConfig {
        val normalized = normalizeApiKey(rawKey)
        val detected = detectFromKey(normalized)
        return AiProviderConfig(
            name = customName.trim().ifBlank { detected.name },
            providerKind = "AI_LLM",
            vendor = detected.vendor,
            baseUrl = detected.baseUrl,
            modelId = detected.modelId,
            authType = detected.authType,
            authHeaderName = detected.authHeaderName,
            capabilities = UNIFIED_CAPABILITIES,
            taskRoles = UNIFIED_TASK_ROLES,
            isEnabled = true,
            isDefault = true
        )
    }
}

data class AiConversation(
    val id: String,
    val title: String,
    val activeProviderId: String? = null,
    val activeModel: String? = null,
    val updatedAt: String = ""
)

data class AiChatAttachment(
    val kind: String, // image | document
    val name: String,
    val mimeType: String,
    val sizeBytes: Long = 0L,
    val base64Data: String? = null,
    val textContent: String? = null,
    val localPreviewUri: String? = null
)

data class AiToolCallBadge(
    val id: String,
    val name: String,
    val summary: String,
    val isError: Boolean = false
)

data class AiCitation(
    val title: String,
    val url: String,
    val snippet: String = ""
)

data class AiGeneratedImage(
    val dataUrl: String? = null,
    val remoteUrl: String? = null,
    val caption: String = ""
)

data class AiChatMessage(
    val id: String,
    val conversationId: String,
    val role: String, // user | assistant
    val content: String,
    val modelUsed: String? = null,
    val providerName: String? = null,
    val attachments: List<AiChatAttachment> = emptyList(),
    val toolCalls: List<AiToolCallBadge> = emptyList(),
    val citations: List<AiCitation> = emptyList(),
    val generatedImages: List<AiGeneratedImage> = emptyList(),
    val proposalIds: List<String> = emptyList(),
    val createdAt: String = ""
)

data class AiChangeProposal(
    val id: String,
    val conversationId: String? = null,
    val actionType: String,
    val title: String,
    val why: String = "",
    val affectedTarget: String = "",
    val beforeConfigJson: String = "{}",
    val afterConfigJson: String = "{}",
    val evidenceJson: String = "{}",
    val consequences: String = "",
    val proposalHash: String = "",
    val status: String = "PENDING", // PENDING | EXECUTED | REJECTED | FAILED
    val reviewedBy: String? = null,
    val reviewedAt: String? = null,
    val executionResultJson: String? = null,
    val createdAt: String = ""
)

data class AiMemoryItem(
    val id: String,
    val memoryKey: String,
    val content: String,
    val scope: String = "global",
    val updatedAt: String = ""
)

data class AiScheduleTask(
    val id: String,
    val taskKey: String,
    val label: String,
    val scheduleType: String,
    val intervalMinutes: Int = 180,
    val isEnabled: Boolean = true,
    val notifyAdmin: Boolean = true,
    val lastRunAt: String? = null,
    val nextRunAt: String? = null,
    val lastSummary: String = ""
)

data class ChannelHealthReport(
    val id: String,
    val runType: String,
    val summaryText: String,
    val totalChecked: Int = 0,
    val workingCount: Int = 0,
    val offlineCount: Int = 0,
    val unstableCount: Int = 0,
    val changedCount: Int = 0,
    val offlineHighlights: List<String> = emptyList(),
    val unstableHighlights: List<String> = emptyList(),
    val createdAt: String = ""
)

data class CmsCategoryItem(
    val id: String = "",
    val slug: String = "",
    val name: String = "",
    val displayOrder: Int = 0,
    val isEnabled: Boolean = true,
    val iconName: String = "tv",
    val imageUrl: String = ""
)

data class CmsChannelSourceItem(
    val id: String = "",
    val channelId: String = "",
    val label: String = "Primary Source",
    val streamUrl: String = "",
    val streamType: String = "HLS",
    val referer: String = "",
    val userAgent: String = "",
    val headers: Map<String, String> = emptyMap(),
    val audioUrl: String = "",
    val isEnabled: Boolean = true,
    val priorityOrder: Int = 0,
    val healthStatus: String = "UNVERIFIED",
    val lastStatusCode: Int? = null,
    val lastLatencyMs: Int? = null,
    val lastError: String? = null,
    val lastCheckedAt: String? = null
)

data class CmsChannelVersionItem(
    val id: String = "",
    val channelId: String = "",
    val versionNumber: Int = 1,
    val changedBy: String = "",
    val changeReason: String = "",
    val createdAt: String = ""
)

data class CmsChannelItem(
    val id: String = "",
    val channelKey: String = "",
    val categoryId: String? = null,
    val name: String = "",
    val logoUrl: String = "",
    val countryCode: String = "",
    val language: String = "",
    val isPublished: Boolean = true,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val activeVersion: Int = 1,
    val healthStatus: String = "UNVERIFIED",
    val lastCheckedAt: String? = null,
    val sources: List<CmsChannelSourceItem> = emptyList(),
    val versions: List<CmsChannelVersionItem> = emptyList()
)

data class CmsStreamInspection(
    val ok: Boolean,
    val url: String,
    val finalUrl: String,
    val statusCode: Int = 0,
    val latencyMs: Int = 0,
    val contentType: String = "",
    val classification: String = "",
    val isHtmlPage: Boolean = false,
    val isHlsPlaylist: Boolean = false,
    val hasSeparateAudioTrack: Boolean = false,
    val isDrmSignaled: Boolean = false,
    val detectedMediaHints: List<String> = emptyList(),
    val error: String? = null
)

data class CmsBoardSnapshot(
    val channelsMasterEnabled: Boolean = true,
    val channelsCmsVersion: Int = 1,
    val categories: List<CmsCategoryItem> = emptyList(),
    val channels: List<CmsChannelItem> = emptyList()
)
