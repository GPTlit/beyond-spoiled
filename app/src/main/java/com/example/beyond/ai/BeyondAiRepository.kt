package com.example.beyond.ai

import com.example.live.data.database.LiveCredentialVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class AiWorkspaceState(
    val isLoading: Boolean = false,
    val isSending: Boolean = false,
    val isBusy: Boolean = false,
    val providers: List<AiProviderConfig> = emptyList(),
    val conversations: List<AiConversation> = emptyList(),
    val activeConversationId: String? = null,
    val selectedProviderId: String? = null,
    val messages: List<AiChatMessage> = emptyList(),
    val proposals: List<AiChangeProposal> = emptyList(),
    val memories: List<AiMemoryItem> = emptyList(),
    val schedules: List<AiScheduleTask> = emptyList(),
    val healthReports: List<ChannelHealthReport> = emptyList(),
    val cmsBoard: CmsBoardSnapshot = CmsBoardSnapshot(),
    val lastInspection: CmsStreamInspection? = null,
    val statusMessage: String? = null,
    val isStatusError: Boolean = false
)

class BeyondAiRepository(
    val client: AiAssistantClient
) {
    constructor(vault: LiveCredentialVault) : this(AiAssistantClient(vault))

    private val _workspace = MutableStateFlow(AiWorkspaceState())
    val workspace: StateFlow<AiWorkspaceState> = _workspace.asStateFlow()

    fun updateWorkspace(transform: (AiWorkspaceState) -> AiWorkspaceState) {
        _workspace.value = transform(_workspace.value)
    }

    fun clearStatus() {
        _workspace.value = _workspace.value.copy(statusMessage = null, isStatusError = false)
    }

    suspend fun bootstrapAi(conversationId: String? = null): Result<AiWorkspaceState> {
        _workspace.value = _workspace.value.copy(isLoading = true)
        val payload = JSONObject().apply {
            if (!conversationId.isNullOrBlank()) put("conversationId", conversationId)
        }
        val res = client.invokeAiApi("bootstrap_ai", payload)
        return res.map { json ->
            val providers = parseArray(json.optJSONArray("providers"), AiAssistantClient::parseProvider)
            val conversations = parseArray(json.optJSONArray("conversations"), AiAssistantClient::parseConversation)
            val messages = parseArray(json.optJSONArray("messages"), AiAssistantClient::parseMessage)
            val proposals = parseArray(json.optJSONArray("proposals"), AiAssistantClient::parseProposal)
            val memories = parseArray(json.optJSONArray("memory"), AiAssistantClient::parseMemory)
            val schedules = parseArray(json.optJSONArray("schedules"), AiAssistantClient::parseSchedule)
            val reports = parseArray(json.optJSONArray("healthReports"), AiAssistantClient::parseHealthReport)
            val cmsBoard = AiAssistantClient.parseCmsBoard(json.optJSONObject("cms"))

            val resolvedConvId = conversationId?.takeIf { id -> conversations.any { it.id == id } }
                ?: conversations.firstOrNull()?.id

            val defaultProviderId = _workspace.value.selectedProviderId
                ?.takeIf { sel -> providers.any { it.id == sel && it.isEnabled && !it.isCustomApiTool } }
                ?: providers.firstOrNull { it.isDefault && it.isEnabled && !it.isCustomApiTool }?.id
                ?: providers.firstOrNull { it.isEnabled && !it.isCustomApiTool }?.id

            val next = _workspace.value.copy(
                isLoading = false,
                providers = providers,
                conversations = conversations,
                activeConversationId = resolvedConvId,
                selectedProviderId = defaultProviderId,
                messages = messages,
                proposals = proposals,
                memories = memories,
                schedules = schedules,
                healthReports = reports,
                cmsBoard = cmsBoard
            )
            _workspace.value = next
            next
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isLoading = false,
                statusMessage = err.message ?: "Failed to load AI workspace.",
                isStatusError = true
            )
        }
    }

    suspend fun loadConversation(conversationId: String): Result<Unit> {
        _workspace.value = _workspace.value.copy(isLoading = true, activeConversationId = conversationId)
        return client.invokeAiApi(
            "get_conversation",
            JSONObject().put("conversationId", conversationId)
        ).map { json ->
            val msgs = parseArray(json.optJSONArray("messages"), AiAssistantClient::parseMessage)
            _workspace.value = _workspace.value.copy(isLoading = false, messages = msgs)
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isLoading = false,
                statusMessage = err.message ?: "Failed to open conversation.",
                isStatusError = true
            )
        }
    }

    suspend fun createConversation(title: String = "New Chat"): Result<AiConversation> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi(
            "create_conversation",
            JSONObject().apply {
                put("title", title)
                _workspace.value.selectedProviderId?.let { put("providerId", it) }
            }
        ).map { json ->
            val conv = AiAssistantClient.parseConversation(json.getJSONObject("conversation"))
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                conversations = listOf(conv) + _workspace.value.conversations.filterNot { it.id == conv.id },
                activeConversationId = conv.id,
                messages = emptyList(),
                isStatusError = false
            )
            conv
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Failed to create conversation.",
                isStatusError = true
            )
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        return client.invokeAiApi(
            "delete_conversation",
            JSONObject().put("conversationId", conversationId)
        ).map {
            val remaining = _workspace.value.conversations.filterNot { it.id == conversationId }
            val nextId = if (_workspace.value.activeConversationId == conversationId) remaining.firstOrNull()?.id else _workspace.value.activeConversationId
            _workspace.value = _workspace.value.copy(
                conversations = remaining,
                activeConversationId = nextId,
                messages = if (nextId == null) emptyList() else _workspace.value.messages,
                isStatusError = false
            )
            if (nextId != null && nextId != conversationId) {
                loadConversation(nextId)
            }
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to delete conversation.",
                isStatusError = true
            )
        }
    }

    suspend fun saveProvider(
        draft: AiProviderConfig,
        rawApiKey: String
    ): Result<AiProviderConfig> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        val isCustomTool = draft.isCustomApiTool
        val normalizedApiKey = AiProviderAutoDetector.normalizeApiKey(rawApiKey)
        val detected = if (!isCustomTool && normalizedApiKey.isNotBlank()) {
            AiProviderAutoDetector.detectFromKey(normalizedApiKey)
        } else {
            null
        }
        val forceAlignDetected = detected != null && detected.isConfident
        val effectiveVendor = if (forceAlignDetected) detected!!.vendor else draft.vendor
        val effectiveBaseUrl = if (forceAlignDetected) detected!!.baseUrl else draft.baseUrl
        val effectiveModelId = if (forceAlignDetected) detected!!.modelId else draft.modelId
        val effectiveAuthType = if (forceAlignDetected) detected!!.authType else draft.authType
        val effectiveAuthHeaderName = if (forceAlignDetected) detected!!.authHeaderName else draft.authHeaderName
        val effectiveName = if (forceAlignDetected && (
                draft.name.isBlank() ||
                    (draft.name.equals("OpenAI", ignoreCase = true) && detected!!.vendor != "openai") ||
                    (draft.name.equals("Google Gemini", ignoreCase = true) && detected!!.vendor != "gemini") ||
                    (draft.name.equals("Anthropic Claude", ignoreCase = true) && detected!!.vendor != "anthropic")
                )
        ) {
            detected!!.name
        } else {
            draft.name
        }

        val resolvedCapabilities = if (isCustomTool) emptyList() else AiProviderAutoDetector.UNIFIED_CAPABILITIES
        val resolvedTaskRoles = if (isCustomTool) emptyList() else AiProviderAutoDetector.UNIFIED_TASK_ROLES
        val payload = JSONObject().apply {
            if (draft.id.isNotBlank()) put("id", draft.id)
            if (effectiveName.isNotBlank()) put("name", effectiveName.trim())
            put("providerKind", if (isCustomTool) "CUSTOM_API_TOOL" else "AI_LLM")
            if (effectiveVendor.isNotBlank()) put("vendor", effectiveVendor)
            if (effectiveBaseUrl.isNotBlank()) put("baseUrl", effectiveBaseUrl.trim())
            if (effectiveModelId.isNotBlank()) put("modelId", effectiveModelId.trim())
            if (effectiveAuthType.isNotBlank()) put("authType", effectiveAuthType)
            if (effectiveAuthHeaderName.isNotBlank()) put("authHeaderName", effectiveAuthHeaderName.trim())
            if (normalizedApiKey.isNotBlank()) put("apiKey", normalizedApiKey)
            put("customHeaders", JSONObject(draft.customHeaders))
            put("capabilities", JSONArray(resolvedCapabilities))
            put("taskRoles", JSONArray(resolvedTaskRoles))
            put("isEnabled", draft.isEnabled)
            put("isDefault", draft.isDefault)
            put("isFallback", draft.isFallback)
        }
        return client.invokeAiApi("save_provider", payload).map { json ->
            val saved = AiAssistantClient.parseProvider(json.getJSONObject("provider"))
            val updatedList = (_workspace.value.providers.filterNot { it.id == saved.id } + saved)
                .map { p ->
                    if (saved.isDefault && !saved.isCustomApiTool && p.id != saved.id && !p.isCustomApiTool) {
                        p.copy(isDefault = false)
                    } else {
                        p
                    }
                }
            val nextSelectedId = if (!saved.isCustomApiTool && saved.isEnabled && (saved.isDefault || _workspace.value.selectedProviderId == null)) {
                saved.id
            } else {
                _workspace.value.selectedProviderId
            }
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                providers = updatedList,
                selectedProviderId = nextSelectedId,
                statusMessage = "Saved API '${saved.name}'.",
                isStatusError = false
            )
            saved
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Failed to save API.",
                isStatusError = true
            )
        }
    }

    suspend fun testProvider(providerId: String): Result<AiProviderConfig> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi("test_provider", JSONObject().put("id", providerId)).map { json ->
            val updated = AiAssistantClient.parseProvider(json.getJSONObject("provider"))
            val ok = json.optBoolean("ok", false)
            val msg = json.optString("message", if (ok) "Connected" else "Connection failed")
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                providers = _workspace.value.providers.map { if (it.id == updated.id) updated else it },
                statusMessage = msg,
                isStatusError = !ok
            )
            updated
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "API test failed.",
                isStatusError = true
            )
        }
    }

    suspend fun toggleProvider(providerId: String, enabled: Boolean): Result<Unit> {
        return client.invokeAiApi(
            "toggle_provider",
            JSONObject().put("id", providerId).put("isEnabled", enabled)
        ).map { json ->
            val updated = AiAssistantClient.parseProvider(json.getJSONObject("provider"))
            _workspace.value = _workspace.value.copy(
                providers = _workspace.value.providers.map { if (it.id == updated.id) updated else it },
                isStatusError = false
            )
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to toggle API.",
                isStatusError = true
            )
        }
    }

    suspend fun deleteProvider(providerId: String): Result<Unit> {
        return client.invokeAiApi("delete_provider", JSONObject().put("id", providerId)).map {
            val next = _workspace.value.providers.filterNot { it.id == providerId }
            val nextSel = if (_workspace.value.selectedProviderId == providerId) {
                next.firstOrNull { !it.isCustomApiTool && it.isEnabled }?.id
            } else {
                _workspace.value.selectedProviderId
            }
            _workspace.value = _workspace.value.copy(
                providers = next,
                selectedProviderId = nextSel,
                statusMessage = "API removed.",
                isStatusError = false
            )
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to remove API.",
                isStatusError = true
            )
        }
    }

    suspend fun sendChatMessage(
        text: String,
        attachments: List<AiChatAttachment>,
        taskRole: String = "general"
    ): Result<AiChatMessage> {
        val convId = _workspace.value.activeConversationId
        val optimisticUserMsg = AiChatMessage(
            id = "pending_${System.currentTimeMillis()}",
            conversationId = convId.orEmpty(),
            role = "user",
            content = text.ifBlank { "Analyze attached file(s)" },
            attachments = attachments
        )
        _workspace.value = _workspace.value.copy(
            isSending = true,
            isStatusError = false,
            messages = _workspace.value.messages + optimisticUserMsg
        )

        val attArr = JSONArray().apply {
            attachments.forEach { a ->
                put(
                    JSONObject().apply {
                        put("kind", a.kind)
                        put("name", a.name)
                        put("mimeType", a.mimeType)
                        put("sizeBytes", a.sizeBytes)
                        if (!a.base64Data.isNullOrBlank()) put("base64Data", a.base64Data)
                        if (!a.textContent.isNullOrBlank()) put("textContent", a.textContent)
                    }
                )
            }
        }
        val payload = JSONObject().apply {
            if (!convId.isNullOrBlank()) put("conversationId", convId)
            put("message", text)
            _workspace.value.selectedProviderId?.let { put("providerId", it) }
            put("taskRole", taskRole)
            put("attachments", attArr)
        }

        return client.invokeAiApi("send_chat_message", payload).map { json ->
            val resolvedConvId = json.optString("conversationId").ifBlank { convId.orEmpty() }
            val savedUser = json.optJSONObject("userMessage")?.let(AiAssistantClient::parseMessage) ?: optimisticUserMsg
            val assistantMsg = AiAssistantClient.parseMessage(json.getJSONObject("assistantMessage"))
            val createdProps = parseArray(json.optJSONArray("createdProposals"), AiAssistantClient::parseProposal)

            val withoutOptimistic = _workspace.value.messages.filterNot { it.id == optimisticUserMsg.id }
            val nextConvs = if (_workspace.value.conversations.none { it.id == resolvedConvId }) {
                listOf(AiConversation(id = resolvedConvId, title = text.take(48).ifBlank { "AI Chat" })) + _workspace.value.conversations
            } else {
                _workspace.value.conversations
            }
            _workspace.value = _workspace.value.copy(
                isSending = false,
                activeConversationId = resolvedConvId,
                conversations = nextConvs,
                messages = withoutOptimistic + savedUser + assistantMsg,
                proposals = (createdProps + _workspace.value.proposals).distinctBy { it.id },
                isStatusError = false
            )
            assistantMsg
        }.onFailure { err ->
            val cleaned = _workspace.value.messages.filterNot { it.id == optimisticUserMsg.id }
            _workspace.value = _workspace.value.copy(
                isSending = false,
                messages = cleaned,
                statusMessage = err.message ?: "AI message failed.",
                isStatusError = true
            )
        }
    }

    suspend fun generateImage(prompt: String): Result<AiChatMessage?> {
        val convId = _workspace.value.activeConversationId
            ?: createConversation(prompt.take(40)).getOrNull()?.id
        _workspace.value = _workspace.value.copy(isSending = true, isStatusError = false)
        return client.invokeAiApi(
            "generate_image",
            JSONObject().apply {
                put("prompt", prompt.trim())
                if (!convId.isNullOrBlank()) put("conversationId", convId)
                _workspace.value.selectedProviderId?.let { put("providerId", it) }
            }
        ).map { json ->
            val msg = json.optJSONObject("assistantMessage")?.let(AiAssistantClient::parseMessage)
            _workspace.value = _workspace.value.copy(
                isSending = false,
                activeConversationId = convId ?: _workspace.value.activeConversationId,
                messages = if (msg != null) _workspace.value.messages + msg else _workspace.value.messages,
                isStatusError = false
            )
            msg
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isSending = false,
                statusMessage = err.message ?: "Image generation failed.",
                isStatusError = true
            )
        }
    }

    suspend fun editProposal(
        proposalId: String,
        title: String,
        why: String,
        affectedTarget: String,
        afterConfigJsonText: String
    ): Result<AiChangeProposal> {
        val afterObj = runCatching { JSONObject(afterConfigJsonText) }.getOrElse {
            return Result.failure(IllegalArgumentException("After config must be valid JSON"))
        }
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi(
            "edit_proposal",
            JSONObject().apply {
                put("proposalId", proposalId)
                put("title", title)
                put("why", why)
                put("affectedTarget", affectedTarget)
                put("afterConfig", afterObj)
            }
        ).map { json ->
            val updated = AiAssistantClient.parseProposal(json.getJSONObject("proposal"))
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                proposals = _workspace.value.proposals.map { if (it.id == updated.id) updated else it },
                statusMessage = "Proposal updated (review & approve to apply).",
                isStatusError = false
            )
            updated
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Failed to update proposal.",
                isStatusError = true
            )
        }
    }

    suspend fun approveProposal(proposal: AiChangeProposal): Result<AiChangeProposal> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi(
            "approve_proposal",
            JSONObject().put("proposalId", proposal.id).put("proposalHash", proposal.proposalHash)
        ).map { json ->
            val updated = AiAssistantClient.parseProposal(json.getJSONObject("proposal"))
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                proposals = _workspace.value.proposals.map { if (it.id == updated.id) updated else it },
                statusMessage = "Executed '${updated.title}'.",
                isStatusError = false
            )
            // Reload CMS board after approved change
            refreshCmsOnly()
            updated
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Failed to execute proposal.",
                isStatusError = true
            )
        }
    }

    suspend fun rejectProposal(proposalId: String): Result<AiChangeProposal> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi("reject_proposal", JSONObject().put("proposalId", proposalId)).map { json ->
            val updated = AiAssistantClient.parseProposal(json.getJSONObject("proposal"))
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                proposals = _workspace.value.proposals.map { if (it.id == updated.id) updated else it },
                statusMessage = "Proposal rejected.",
                isStatusError = false
            )
            updated
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Failed to reject proposal.",
                isStatusError = true
            )
        }
    }

    suspend fun upsertMemory(memoryKey: String, content: String, scope: String = "global"): Result<Unit> {
        return client.invokeAiApi(
            "upsert_memory",
            JSONObject().put("memoryKey", memoryKey).put("content", content).put("scope", scope)
        ).map { json ->
            val saved = AiAssistantClient.parseMemory(json.getJSONObject("memory"))
            _workspace.value = _workspace.value.copy(
                memories = (listOf(saved) + _workspace.value.memories.filterNot { it.id == saved.id || it.memoryKey == saved.memoryKey }),
                statusMessage = "Memory saved.",
                isStatusError = false
            )
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to save memory.",
                isStatusError = true
            )
        }
    }

    suspend fun deleteMemory(id: String): Result<Unit> {
        return client.invokeAiApi("delete_memory", JSONObject().put("id", id)).map {
            _workspace.value = _workspace.value.copy(
                memories = _workspace.value.memories.filterNot { it.id == id },
                isStatusError = false
            )
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to delete memory.",
                isStatusError = true
            )
        }
    }

    suspend fun upsertSchedule(task: AiScheduleTask): Result<Unit> {
        return client.invokeAiApi(
            "upsert_schedule",
            JSONObject().apply {
                put("taskKey", task.taskKey)
                put("label", task.label)
                put("scheduleType", task.scheduleType)
                put("intervalMinutes", task.intervalMinutes)
                put("isEnabled", task.isEnabled)
                put("notifyAdmin", task.notifyAdmin)
            }
        ).map { json ->
            val saved = AiAssistantClient.parseSchedule(json.getJSONObject("schedule"))
            _workspace.value = _workspace.value.copy(
                schedules = _workspace.value.schedules.map { if (it.taskKey == saved.taskKey) saved else it },
                statusMessage = "Schedule updated.",
                isStatusError = false
            )
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to update schedule.",
                isStatusError = true
            )
        }
    }

    suspend fun runChannelMonitor(notifyAdmin: Boolean): Result<ChannelHealthReport?> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi(
            "run_channel_monitor",
            JSONObject().put("notifyAdmin", notifyAdmin)
        ).map { json ->
            val rep = json.optJSONObject("report")?.let(AiAssistantClient::parseHealthReport)
            val reports = parseArray(json.optJSONArray("healthReports"), AiAssistantClient::parseHealthReport)
            val cmsBoard = AiAssistantClient.parseCmsBoard(json.optJSONObject("cms"))
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                healthReports = reports,
                cmsBoard = cmsBoard,
                statusMessage = rep?.summaryText ?: "Channel check completed.",
                isStatusError = false
            )
            rep
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Channel monitor failed.",
                isStatusError = true
            )
        }
    }

    suspend fun refreshCmsOnly(): Result<CmsBoardSnapshot> {
        return client.invokeAiApi("cms_list").map { json ->
            val board = AiAssistantClient.parseCmsBoard(json.optJSONObject("cms"))
            _workspace.value = _workspace.value.copy(cmsBoard = board)
            board
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                statusMessage = err.message ?: "Failed to refresh channels.",
                isStatusError = true
            )
        }
    }

    suspend fun uploadCmsImage(
        context: android.content.Context,
        uri: android.net.Uri,
        folder: String = "categories",
        nameHint: String = folder
    ): Result<String> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        val compressed = AiAssistantClient.readAndCompressImageAttachment(context, uri)
            ?: return Result.failure<String>(IllegalStateException("Unable to read selected image."))
                .also {
                    _workspace.value = _workspace.value.copy(
                        isBusy = false,
                        statusMessage = "Unable to read selected image.",
                        isStatusError = true
                    )
                }
        val b64 = compressed.base64Data
            ?: return Result.failure<String>(IllegalStateException("Image encoding failed."))
                .also { _workspace.value = _workspace.value.copy(isBusy = false, isStatusError = true) }

        val payload = JSONObject()
            .put("folder", folder)
            .put("nameHint", nameHint)
            .put("mimeType", compressed.mimeType)
            .put("base64Data", b64)

        return client.invokeAiApi("cms_upload_image", payload).map { json ->
            val url = json.optString("imageUrl").trim()
            if (url.isBlank()) throw IllegalStateException("Upload returned empty URL.")
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = "Picture uploaded.",
                isStatusError = false
            )
            url
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Picture upload failed.",
                isStatusError = true
            )
        }
    }

    suspend fun invokeCmsAction(action: String, payload: JSONObject): Result<JSONObject> {
        _workspace.value = _workspace.value.copy(isBusy = true, isStatusError = false)
        return client.invokeAiApi(action, payload).map { json ->
            val board = json.optJSONObject("cms")?.let(AiAssistantClient::parseCmsBoard) ?: _workspace.value.cmsBoard
            val insp = json.optJSONObject("inspection")?.let(AiAssistantClient::parseInspection)
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                cmsBoard = board,
                lastInspection = insp ?: _workspace.value.lastInspection,
                isStatusError = false
            )
            json
        }.onFailure { err ->
            _workspace.value = _workspace.value.copy(
                isBusy = false,
                statusMessage = err.message ?: "Action '$action' failed.",
                isStatusError = true
            )
        }
    }

    private fun <T> parseArray(arr: JSONArray?, mapper: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(mapper(it)) }
            }
        }
    }
}
