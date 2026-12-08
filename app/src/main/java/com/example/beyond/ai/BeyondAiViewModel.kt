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
        repository.updateWorkspace { it.copy(isBusy = false, isSending = false, isLoading = false, statusMessage = t.message) }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch(safeHandler) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                repository.updateWorkspace {
                    it.copy(isBusy = false, isSending = false, isLoading = false, statusMessage = t.message)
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

    // Providers ("Add API")
    fun saveProvider(draft: AiProviderConfig, rawApiKey: String, onSaved: () -> Unit = {}) {
        launchSafely {
            repository.saveProvider(draft, rawApiKey).onSuccess { onSaved() }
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
    fun setMasterChannelsEnabled(enabled: Boolean, unpublishAll: Boolean = false) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_set_master_switch",
                JSONObject().put("channelsMasterEnabled", enabled).put("unpublishAll", unpublishAll)
            ).onSuccess {
                repository.updateWorkspace {
                    it.copy(
                        statusMessage = if (enabled) "All channels turned ON for users." else "Master Channels OFF: only selectively published CMS channels stay live."
                    )
                }
                onCmsChangedCallback?.invoke()
            }
        }
    }

    fun saveCategory(id: String = "", name: String, displayOrder: Int, isEnabled: Boolean, onDone: () -> Unit = {}) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_save_category",
                JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    put("name", name.trim())
                    put("displayOrder", displayOrder)
                    put("isEnabled", isEnabled)
                }
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Category saved.") }
                onCmsChangedCallback?.invoke()
                onDone()
            }
        }
    }

    fun deleteCategory(id: String) {
        launchSafely {
            repository.invokeCmsAction("cms_delete_category", JSONObject().put("id", id)).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Category deleted.") }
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
        onDone: () -> Unit = {}
    ) {
        launchSafely {
            repository.invokeCmsAction(
                "cms_save_channel",
                JSONObject().apply {
                    if (id.isNotBlank()) put("id", id)
                    put("name", name.trim())
                    if (!categoryId.isNullOrBlank()) put("categoryId", categoryId)
                    put("logoUrl", logoUrl.trim())
                    put("countryCode", countryCode.trim())
                    put("language", language.trim())
                    put("isPublished", isPublished)
                    put("isEnabled", true)
                    if (streamUrl.isNotBlank()) {
                        put("streamUrl", streamUrl.trim())
                        put("sourceLabel", sourceLabel.trim().ifBlank { "Primary Source" })
                        put("referer", referer.trim())
                        put("userAgent", userAgent.trim())
                    }
                }
            ).onSuccess {
                repository.updateWorkspace { it.copy(statusMessage = "Channel '$name' saved.") }
                onCmsChangedCallback?.invoke()
                onDone()
            }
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
