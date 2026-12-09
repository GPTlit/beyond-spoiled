package com.example.beyond.ai

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.live.data.database.LiveCredentialVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

class BeyondAiViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val vault = LiveCredentialVault(appContext)
    val repository = BeyondAiRepository(vault)
    val voiceController = AiVoiceController(appContext)

    val workspace: StateFlow<AiWorkspaceState> = repository.workspace
    val isListeningVoice: StateFlow<Boolean> = voiceController.isListening
    val isSpeakingVoice: StateFlow<Boolean> = voiceController.isSpeaking

    private val _pendingAttachments = MutableStateFlow<List<AiChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<AiChatAttachment>> = _pendingAttachments.asStateFlow()

    private val _composerDraftText = MutableStateFlow("")
    val composerDraftText: StateFlow<String> = _composerDraftText.asStateFlow()

    private val _ttsAutoSpeak = MutableStateFlow(false)
    val ttsAutoSpeak: StateFlow<Boolean> = _ttsAutoSpeak.asStateFlow()

    private val _ttsLanguageTag = MutableStateFlow("en-US")
    val ttsLanguageTag: StateFlow<String> = _ttsLanguageTag.asStateFlow()

    private val _ttsSpeechRate = MutableStateFlow(1.0f)
    val ttsSpeechRate: StateFlow<Float> = _ttsSpeechRate.asStateFlow()

    private val _voiceStatusError = MutableStateFlow<String?>(null)
    val voiceStatusError: StateFlow<String?> = _voiceStatusError.asStateFlow()

    var onCmsChangedCallback: (() -> Unit)? = null

    private val safeHandler = CoroutineExceptionHandler { _, t ->
        repository.updateWorkspace {
            it.copy(isBusy = false, isSending = false, isLoading = false, statusMessage = t.message ?: "Unexpected error", isStatusError = true)
        }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch(safeHandler) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                repository.updateWorkspace {
                    it.copy(isBusy = false, isSending = false, isLoading = false, statusMessage = t.message ?: "Action failed", isStatusError = true)
                }
            }
        }
    }

    fun loadWorkspace(force: Boolean = false) {
        if (!force && workspace.value.providers.isNotEmpty() && workspace.value.cmsBoard.categories.isNotEmpty()) return
        launchSafely {
            repository.bootstrapAi(workspace.value.activeConversationId)
        }
    }

    fun refreshCms() {
        launchSafely {
            repository.refreshCmsOnly()
        }
    }

    fun clearStatusMessage() = repository.clearStatus()
    fun clearVoiceError() { _voiceStatusError.value = null }

    fun setComposerDraftText(value: String) {
        _composerDraftText.value = value
    }

    fun selectProvider(providerId: String) {
        repository.updateWorkspace { it.copy(selectedProviderId = providerId) }
    }

    fun openConversation(conversationId: String) {
        launchSafely { repository.loadConversation(conversationId) }
    }

    fun startNewChat() {
        launchSafely { repository.createConversation("New Chat") }
    }

    fun deleteConversation(conversationId: String) {
        launchSafely { repository.deleteConversation(conversationId) }
    }

    fun addImageAttachment(uri: Uri) {
        launchSafely {
            val att = AiAssistantClient.readAndCompressImageAttachment(appContext, uri)
            if (att != null) {
                _pendingAttachments.value = _pendingAttachments.value + att
            } else {
                repository.updateWorkspace { it.copy(statusMessage = "Unable to read selected image.") }
            }
        }
    }

    fun addDocumentAttachment(uri: Uri) {
        launchSafely {
            val att = AiAssistantClient.readDocumentAttachment(appContext, uri)
            if (att != null) {
                _pendingAttachments.value = _pendingAttachments.value + att
            } else {
                repository.updateWorkspace { it.copy(statusMessage = "Unable to read selected file.") }
            }
        }
    }

    fun removePendingAttachment(index: Int) {
        _pendingAttachments.value = _pendingAttachments.value.filterIndexed { i, _ -> i != index }
    }

    fun sendMessage(
        explicitText: String? = null,
        taskRole: String = "general"
    ) {
        val text = (explicitText ?: _composerDraftText.value).trim()
        val atts = _pendingAttachments.value
        if (text.isBlank() && atts.isEmpty()) return
        if (explicitText == null) {
            _composerDraftText.value = ""
            _pendingAttachments.value = emptyList()
        }
        launchSafely {
            val res = repository.sendChatMessage(text, atts, taskRole)
            res.onSuccess { msg ->
                if (_ttsAutoSpeak.value && msg.content.isNotBlank()) {
                    voiceController.speak(msg.content)
                }
            }
        }
    }

    fun askAiAboutProposal(proposal: AiChangeProposal) {
        val prompt = "Explain proposal '${proposal.title}' (${proposal.actionType}) in detail, including risks, fallback behavior, and verification steps."
        sendMessage(explicitText = prompt, taskRole = "reasoning")
    }

    fun generateImage(prompt: String) {
        if (prompt.isBlank()) return
        launchSafely { repository.generateImage(prompt) }
    }

    fun saveGeneratedImage(context: Context, image: AiGeneratedImage) {
        launchSafely {
            val res = AiAssistantClient.saveImageToGallery(context, image)
            res.onSuccess { fileName ->
                repository.updateWorkspace { it.copy(statusMessage = "Saved image to Pictures/BeyondAI/$fileName") }
            }.onFailure { err ->
                repository.updateWorkspace { it.copy(statusMessage = "Save failed: ${err.message}") }
            }
        }
    }

    // Voice controls
    fun setTtsAutoSpeak(enabled: Boolean) { _ttsAutoSpeak.value = enabled }
    fun setVoiceSettings(languageTag: String, speechRate: Float) {
        _ttsLanguageTag.value = languageTag
        _ttsSpeechRate.value = speechRate
        voiceController.applyTtsConfig(languageTag, speechRate)
    }

    fun speakMessage(text: String) = voiceController.speak(text)
    fun stopSpeaking() = voiceController.stopSpeaking()

    fun toggleVoiceInput() {
        if (voiceController.isListening.value) {
            voiceController.stopListening()
            return
        }
        voiceController.startListening(
            languageTag = _ttsLanguageTag.value,
            onPartialResult = { partial -> _composerDraftText.value = partial },
            onFinalResult = { finalText ->
                _composerDraftText.value = finalText
            },
            onError = { msg -> _voiceStatusError.value = msg }
        )
    }

    // Providers ("Paste Key & Connect" + Custom API Tools)
    fun saveQuickApiKey(
        rawApiKey: String,
        customName: String = "",
        onSaved: () -> Unit = {}
    ) {
        val trimmed = rawApiKey.trim()
        if (trimmed.isBlank()) {
            repository.updateWorkspace { it.copy(statusMessage = "Paste an API key first.", isStatusError = true) }
            return
        }
        val draft = AiProviderAutoDetector.buildUnifiedProviderDraft(trimmed, customName)
        saveProvider(draft, trimmed, autoTest = true, onSaved = onSaved)
    }

    fun saveProvider(
        draft: AiProviderConfig,
        rawApiKey: String,
        autoTest: Boolean = !draft.isCustomApiTool,
        onSaved: () -> Unit = {}
    ) {
        launchSafely {
            repository.saveProvider(draft, rawApiKey).onSuccess { saved ->
                if (!saved.isCustomApiTool && autoTest) {
                    repository.testProvider(saved.id)
                }
                onSaved()
            }
        }
    }

    fun testProvider(id: String) = launchSafely { repository.testProvider(id) }
    fun toggleProvider(id: String, enabled: Boolean) = launchSafely { repository.toggleProvider(id, enabled) }
    fun deleteProvider(id: String) = launchSafely { repository.deleteProvider(id) }

    // Proposal approvals
    fun approveProposal(proposal: AiChangeProposal) {
        launchSafely {
            repository.approveProposal(proposal).onSuccess {
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun rejectProposal(proposalId: String) = launchSafely { repository.rejectProposal(proposalId) }

    fun editProposal(
        proposalId: String,
        title: String,
        why: String,
        affectedTarget: String,
        afterConfigJsonText: String,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            repository.editProposal(proposalId, title, why, affectedTarget, afterConfigJsonText)
                .onSuccess { onDone() }
        }
    }

    // Memory & Schedules & Monitoring
    fun saveMemory(key: String, content: String, scope: String = "global") =
        launchSafely { repository.upsertMemory(key, content, scope) }

    fun deleteMemory(id: String) = launchSafely { repository.deleteMemory(id) }
    fun saveSchedule(task: AiScheduleTask) = launchSafely { repository.upsertSchedule(task) }
    fun runChannelMonitorNow(notifyAdmin: Boolean = true) =
        launchSafely { repository.runChannelMonitor(notifyAdmin) }

    // Channels & Categories CMS Actions
    fun uploadCmsMedia(
        uri: Uri,
        folder: String = "categories",
        nameHint: String = folder,
        onUploaded: (String) -> Unit
    ) {
        launchSafely {
            repository.uploadCmsImage(appContext, uri, folder, nameHint)
                .onSuccess { url -> onUploaded(url) }
        }
    }

    fun setMasterChannelsEnabled(enabled: Boolean, unpublishAll: Boolean = false, publishAll: Boolean = false) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_set_master_switch",
                JSONObject()
                    .put("channelsMasterEnabled", enabled)
                    .put("unpublishAll", unpublishAll)
                    .put("publishAll", publishAll)
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = if (enabled) {
                            "Channels ACTIVATED for all users."
                        } else {
                            "Directory channels deactivated — only channels you activate remain visible."
                        },
                        isStatusError = false
                    )
                }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun setAllChannelsActivation(enabled: Boolean, includeManagedChannels: Boolean = true) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_bulk_channel_state",
                JSONObject()
                    .put("mode", "all")
                    .put("enabled", enabled)
                    .put("includeManagedChannels", includeManagedChannels)
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = if (enabled) {
                            "All channels activated."
                        } else {
                            "All channels deactivated. Activate specific categories or channels anytime."
                        },
                        isStatusError = false
                    )
                }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun setCategoryAndChannelsActive(categoryId: String, enabled: Boolean) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_bulk_channel_state",
                JSONObject()
                    .put("mode", "category")
                    .put("categoryId", categoryId)
                    .put("enabled", enabled)
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = if (enabled) "Category & its channels activated." else "Category & its channels deactivated.",
                        isStatusError = false
                    )
                }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun setDirectoryChannelActivation(
        channel: com.example.live.data.models.LiveChannel,
        activate: Boolean,
        targetCategoryId: String? = null,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            val board = workspace.value.cmsBoard
            val normKey = com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            val existing = board.channels.firstOrNull {
                "cms_${it.id}" == channel.id ||
                    it.channelKey.equals(normKey, ignoreCase = true) ||
                    it.name.equals(channel.name, ignoreCase = true)
            }
            val itemObj = JSONObject().apply {
                if (existing != null) put("id", existing.id)
                put("channelKey", existing?.channelKey ?: normKey)
                put("name", channel.name)
                put("logoUrl", channel.logoUrl ?: "")
                put("countryCode", channel.countryCode ?: "")
                put("language", channel.languageName ?: if (channel.isArabic) "Arabic" else "")
                put("streamUrl", channel.streamUrl)
                put("streamType", channel.streamFormat.ifBlank { "HLS" })
                put("referer", channel.referer ?: "")
                put("userAgent", channel.userAgent ?: "")
                if (!targetCategoryId.isNullOrBlank()) put("categoryId", targetCategoryId)
            }
            repository.invokeCmsAction(
                "cms_bulk_channel_state",
                JSONObject()
                    .put("mode", "channels")
                    .put("enabled", activate)
                    .put("items", org.json.JSONArray().put(itemObj))
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = if (activate) "'${channel.name}' activated." else "'${channel.name}' deactivated.",
                        isStatusError = false
                    )
                }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun saveCategory(
        id: String = "",
        name: String,
        displayOrder: Int,
        isEnabled: Boolean,
        imageUrl: String? = null,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_save_category",
                JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    put("name", name.trim())
                    put("displayOrder", displayOrder)
                    put("isEnabled", isEnabled)
                    if (imageUrl != null) put("imageUrl", imageUrl.trim())
                }
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Category '${name.trim()}' saved.", isStatusError = false) }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun deleteCategory(id: String) {
        launchSafely {
            repository.invokeCmsAction("cms_delete_category", JSONObject().put("id", id)).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Category deleted.", isStatusError = false) }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun saveChannel(
        id: String = "",
        name: String,
        categoryId: String?,
        logoUrl: String,
        countryCode: String,
        language: String,
        streamUrl: String = "",
        sourceLabel: String = "Primary Source",
        referer: String = "",
        userAgent: String = "",
        isPublished: Boolean = true,
        sortOrder: Int = 0,
        sources: List<CmsChannelSourceItem>? = null,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            val resolvedChannelKey = com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(name, id.ifBlank { null })
            repository.invokeCmsAction(
                "cms_save_channel",
                JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    else put("channelKey", resolvedChannelKey)
                    put("name", name.trim())
                    put("categoryId", categoryId?.trim().orEmpty())
                    put("logoUrl", logoUrl.trim())
                    put("countryCode", countryCode.trim())
                    put("language", language.trim())
                    put("isPublished", isPublished)
                    put("isEnabled", true)
                    put("sortOrder", sortOrder)
                    if (!sources.isNullOrEmpty()) {
                        val arr = org.json.JSONArray()
                        sources.forEachIndexed { idx, s ->
                            if (s.streamUrl.isNotBlank()) {
                                arr.put(
                                    JSONObject().apply {
                                        if (s.id.isNotBlank()) put("id", s.id)
                                        put("label", s.label.ifBlank { "Source ${idx + 1}" })
                                        put("streamUrl", s.streamUrl.trim())
                                        put("streamType", s.streamType.ifBlank { "HLS" })
                                        put("referer", s.referer.trim())
                                        put("userAgent", s.userAgent.trim())
                                        put("isEnabled", s.isEnabled)
                                        put("priorityOrder", idx)
                                    }
                                )
                            }
                        }
                        put("sources", arr)
                    } else if (streamUrl.isNotBlank()) {
                        put("streamUrl", streamUrl.trim())
                        put("sourceLabel", sourceLabel.trim().ifBlank { "Primary Source" })
                        put("referer", referer.trim())
                        put("userAgent", userAgent.trim())
                    }
                }
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Channel '${name.trim()}' saved.", isStatusError = false) }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun assignChannelToCategory(
        categoryId: String,
        cmsChannelId: String? = null,
        directoryChannel: com.example.live.data.models.LiveChannel? = null,
        sortOrder: Int = 1,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            val itemObj = JSONObject().apply {
                if (!cmsChannelId.isNullOrBlank()) {
                    put("channelId", cmsChannelId)
                } else if (directoryChannel != null) {
                    val normKey = com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(
                        directoryChannel.name,
                        directoryChannel.tvgId
                    )
                    put("channelKey", normKey)
                    put("name", directoryChannel.name)
                    put("logoUrl", directoryChannel.logoUrl ?: "")
                    put("countryCode", directoryChannel.countryCode ?: "")
                    put("language", directoryChannel.languageName ?: if (directoryChannel.isArabic) "Arabic" else "")
                    put("streamUrl", directoryChannel.streamUrl)
                    put("streamType", directoryChannel.streamFormat.ifBlank { "HLS" })
                    put("referer", directoryChannel.referer ?: "")
                    put("userAgent", directoryChannel.userAgent ?: "")
                    put("isPublished", true)
                }
                put("sortOrder", sortOrder.coerceAtLeast(1))
            }
            repository.invokeCmsAction(
                "cms_assign_category_channels",
                JSONObject()
                    .put("categoryId", categoryId)
                    .put("items", org.json.JSONArray().put(itemObj))
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(statusMessage = "Channel added to category (#$sortOrder).", isStatusError = false)
                }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun removeChannelFromCategory(channelId: String, onDone: () -> Unit = {}) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_assign_category_channels",
                JSONObject()
                    .put("categoryId", "")
                    .put("removeChannelIds", org.json.JSONArray().put(channelId))
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = "Channel removed from category (stays live outside category if published).",
                        isStatusError = false
                    )
                }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun reorderCategoryChannels(categoryId: String, orderedChannelIds: List<String>) {
        if (orderedChannelIds.isEmpty()) return
        launchSafely {
            repository.invokeCmsAction(
                "cms_update_channel_order",
                JSONObject()
                    .put("categoryId", categoryId)
                    .put("orderedChannelIds", org.json.JSONArray(orderedChannelIds))
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Category channel order updated.", isStatusError = false) }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun autoGroupSimilarChannels(directoryChannels: List<com.example.live.data.models.LiveChannel>) {
        launchSafely {
            val board = workspace.value.cmsBoard
            val existingByName = board.categories.associateBy { it.name.trim().lowercase() }.toMutableMap()
            val cmsChannelsByKey = board.channels.associateBy { it.channelKey.lowercase() }

            // Group both CMS channels without a category AND directory channels by brand/name similarity
            val groups = LinkedHashMap<String, MutableList<Pair<CmsChannelItem?, com.example.live.data.models.LiveChannel?>>>()
            for (c in board.channels) {
                if (!c.categoryId.isNullOrBlank()) continue
                val fam = com.example.live.domain.usecases.ChannelCategoryGrouper.inferSimilarityCategory(c.name, "")
                if (fam.isNotBlank()) {
                    groups.getOrPut(fam) { mutableListOf() }.add(c to null)
                }
            }
            for (d in directoryChannels) {
                if (d.providerId == com.example.live.domain.usecases.ChannelCategoryGrouper.CMS_PROVIDER_ID) continue
                val normKey = com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(d.name, d.tvgId).lowercase()
                if (normKey in cmsChannelsByKey) continue
                val fam = com.example.live.domain.usecases.ChannelCategoryGrouper.inferSimilarityCategory(
                    channelName = d.name,
                    rawCategory = d.category,
                    isArabic = d.isArabic,
                    isSports = d.isSports,
                    isFootball = d.isFootball
                )
                if (fam.isNotBlank()) {
                    groups.getOrPut(fam) { mutableListOf() }.add(null to d)
                }
            }

            if (groups.isEmpty()) {
                repository.updateWorkspace { it.copy(statusMessage = "No uncategorized similar channels left to group.", isStatusError = false) }
                return@launchSafely
            }

            var groupedCount = 0
            for ((catName, items) in groups) {
                val cat = existingByName[catName.lowercase()] ?: run {
                    val saveRes = repository.invokeCmsAction(
                        "cms_save_category",
                        JSONObject()
                            .put("name", catName)
                            .put("displayOrder", existingByName.size + 1)
                            .put("isEnabled", true)
                    )
                    val savedCatJson = saveRes.getOrNull()?.optJSONObject("category")
                    val created = if (savedCatJson != null) {
                        CmsCategoryItem(
                            id = savedCatJson.optString("id"),
                            slug = savedCatJson.optString("slug"),
                            name = savedCatJson.optString("name"),
                            displayOrder = savedCatJson.optInt("display_order", existingByName.size + 1),
                            isEnabled = savedCatJson.optBoolean("is_enabled", true),
                            imageUrl = savedCatJson.optString("image_url").takeIf { it != "null" }.orEmpty()
                        )
                    } else null
                    if (created != null) existingByName[catName.lowercase()] = created
                    created
                }
                val catId = cat?.id?.takeIf { it.isNotBlank() } ?: continue
                val arr = org.json.JSONArray()
                items.take(40).forEachIndexed { idx, (cmsCh, dirCh) ->
                    if (cmsCh != null) {
                        arr.put(JSONObject().put("channelId", cmsCh.id).put("sortOrder", idx + 1))
                        groupedCount++
                    } else if (dirCh != null) {
                        val normKey = com.example.live.data.api.ArabicSportsCatalog.normalizeChannelKey(dirCh.name, dirCh.tvgId)
                        arr.put(
                            JSONObject()
                                .put("channelKey", normKey)
                                .put("name", dirCh.name)
                                .put("logoUrl", dirCh.logoUrl ?: "")
                                .put("countryCode", dirCh.countryCode ?: "")
                                .put("language", dirCh.languageName ?: if (dirCh.isArabic) "Arabic" else "")
                                .put("streamUrl", dirCh.streamUrl)
                                .put("streamType", dirCh.streamFormat.ifBlank { "HLS" })
                                .put("referer", dirCh.referer ?: "")
                                .put("userAgent", dirCh.userAgent ?: "")
                                .put("isPublished", true)
                                .put("sortOrder", idx + 1)
                        )
                        groupedCount++
                    }
                }
                if (arr.length() > 0) {
                    repository.invokeCmsAction(
                        "cms_assign_category_channels",
                        JSONObject().put("categoryId", catId).put("items", arr)
                    )
                }
            }

            repository.updateWorkspace {
                it.copy(
                    statusMessage = "Auto-grouped $groupedCount similar channels into ${groups.size} categories.",
                    isStatusError = false
                )
            }
            onCmsChangedCallback?.invoke()
        }
    }

    fun toggleChannelPublish(channelId: String, publish: Boolean) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_toggle_channel_publish",
                JSONObject().put("id", channelId).put("isPublished", publish)
            ).onSuccess {
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun deleteChannel(channelId: String) {
        launchSafely {
            repository.invokeCmsAction("cms_delete_channel", JSONObject().put("id", channelId)).onSuccess {
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun saveSource(
        id: String = "",
        channelId: String,
        label: String,
        streamUrl: String,
        streamType: String = "HLS",
        referer: String = "",
        userAgent: String = "",
        isEnabled: Boolean = true,
        priorityOrder: Int = 0,
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_save_source",
                JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    put("channelId", channelId)
                    put("label", label.trim().ifBlank { "Source" })
                    put("streamUrl", streamUrl.trim())
                    put("streamType", streamType)
                    put("referer", referer.trim())
                    put("userAgent", userAgent.trim())
                    put("isEnabled", isEnabled)
                    put("priorityOrder", priorityOrder)
                }
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Source saved.") }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun toggleSource(sourceId: String, enabled: Boolean) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_toggle_source",
                JSONObject().put("id", sourceId).put("isEnabled", enabled)
            ).onSuccess {
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun testSource(sourceId: String?, streamUrl: String, referer: String = "", userAgent: String = "") {
        launchSafely {
            repository.invokeCmsAction(
                "cms_test_source",
                JSONObject().apply {
                    if (!sourceId.isNullOrBlank()) put("sourceId", sourceId)
                    put("streamUrl", streamUrl.trim())
                    if (referer.isNotBlank()) put("referer", referer.trim())
                    if (userAgent.isNotBlank()) put("userAgent", userAgent.trim())
                }
            ).onSuccess { json ->
                val insp = AiAssistantClient.parseInspection(json.optJSONObject("inspection"))
                val summary = if (insp != null) {
                    if (insp.ok) "${insp.classification} • HTTP ${insp.statusCode} • ${insp.latencyMs}ms"
                    else "${insp.classification}: ${insp.error ?: "Not directly playable"}"
                } else "Source check complete"
                repository.updateWorkspace { it.copy(statusMessage = summary) }
            }
        }
    }

    fun deleteSource(sourceId: String) {
        launchSafely {
            repository.invokeCmsAction("cms_delete_source", JSONObject().put("id", sourceId)).onSuccess {
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun rollbackChannel(channelId: String, versionNumber: Int) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_rollback_channel",
                JSONObject().put("channelId", channelId).put("versionNumber", versionNumber)
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Rolled back channel to v$versionNumber.") }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    override fun onCleared() {
        voiceController.release()
        super.onCleared()
    }
}
