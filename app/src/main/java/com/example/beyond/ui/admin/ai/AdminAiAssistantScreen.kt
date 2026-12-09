package com.example.beyond.ui.admin.ai

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PendingActions
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.beyond.ai.AiChatMessage
import com.example.beyond.ai.AiProviderAutoDetector
import com.example.beyond.ai.BeyondAiViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAiAssistantScreen(
    aiViewModel: BeyondAiViewModel
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val workspace by aiViewModel.workspace.collectAsState()
    val pendingAtts by aiViewModel.pendingAttachments.collectAsState()
    val draftText by aiViewModel.composerDraftText.collectAsState()
    val isListening by aiViewModel.isListeningVoice.collectAsState()
    val isSpeaking by aiViewModel.isSpeakingVoice.collectAsState()
    val ttsAutoSpeak by aiViewModel.ttsAutoSpeak.collectAsState()
    val ttsLang by aiViewModel.ttsLanguageTag.collectAsState()
    val ttsRate by aiViewModel.ttsSpeechRate.collectAsState()
    val voiceError by aiViewModel.voiceStatusError.collectAsState()

    var showProvidersDialog by remember { mutableStateOf(false) }
    var showHistoryMenu by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showAttachMenu by remember { mutableStateOf(false) }
    var showImageGenDialog by remember { mutableStateOf(false) }
    var showApprovalsDialog by remember { mutableStateOf(false) }
    var showMonitorDialog by remember { mutableStateOf(false) }
    var showMemoryDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        aiViewModel.loadWorkspace(force = false)
    }

    LaunchedEffect(workspace.messages.size, workspace.isSending) {
        val target = (workspace.messages.size - 1).coerceAtLeast(0)
        if (workspace.messages.isNotEmpty()) {
            listState.animateScrollToItem(target)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) aiViewModel.addImageAttachment(uri)
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) aiViewModel.addDocumentAttachment(uri)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            aiViewModel.toggleVoiceInput()
        }
    }

    fun handleMicTap() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            aiViewModel.toggleVoiceInput()
        } else {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val pendingProposalsCount = remember(workspace.proposals) {
        workspace.proposals.count { it.status == "PENDING" }
    }
    val aiModels = remember(workspace.providers) {
        workspace.providers.filter { !it.isCustomApiTool && it.isEnabled }
    }
    val selectedProvider = remember(aiModels, workspace.selectedProviderId) {
        aiModels.firstOrNull { it.id == workspace.selectedProviderId } ?: aiModels.firstOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .testTag("admin_ai_assistant_screen")
    ) {
        // Top Utility Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                OutlinedButton(
                    onClick = { showHistoryMenu = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Chats (${workspace.conversations.size})", fontSize = 11.5.sp)
                }
                DropdownMenu(expanded = showHistoryMenu, onDismissRequest = { showHistoryMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("+ New Conversation", fontWeight = FontWeight.Bold) },
                        onClick = {
                            showHistoryMenu = false
                            aiViewModel.startNewChat()
                        }
                    )
                    workspace.conversations.forEach { conv ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = conv.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (conv.id == workspace.activeConversationId) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete chat",
                                        tint = Color(0xFFF87171),
                                        modifier = Modifier.size(16.dp).clickable {
                                            showHistoryMenu = false
                                            aiViewModel.deleteConversation(conv.id)
                                        }
                                    )
                                }
                            },
                            onClick = {
                                showHistoryMenu = false
                                aiViewModel.openConversation(conv.id)
                            }
                        )
                    }
                }
            }

            Box {
                OutlinedButton(
                    onClick = { showModelPicker = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("ai_model_selector_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = selectedProvider?.let { "${it.name} (${it.modelId.ifBlank { it.vendor }})" }
                            ?: "No AI Selected",
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DropdownMenu(expanded = showModelPicker, onDismissRequest = { showModelPicker = false }) {
                    if (aiModels.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Add an AI API first") },
                            onClick = {
                                showModelPicker = false
                                showProvidersDialog = true
                            }
                        )
                    } else {
                        aiModels.forEach { p ->
                            DropdownMenuItem(
                                text = { Text("${p.name} · ${p.modelId.ifBlank { p.vendor }}") },
                                onClick = {
                                    showModelPicker = false
                                    aiViewModel.selectProvider(p.id)
                                }
                            )
                        }
                    }
                }
            }

            // Permanent Add API Button
            Button(
                onClick = { showProvidersDialog = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("add_api_button")
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add API (${workspace.providers.size})", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = { showApprovalsDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("ai_approvals_button")
            ) {
                Icon(Icons.Rounded.PendingActions, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (pendingProposalsCount > 0) "Approvals ($pendingProposalsCount)" else "Approvals",
                    color = if (pendingProposalsCount > 0) Color(0xFFFBBF24) else cs.onSurface,
                    fontSize = 11.5.sp
                )
            }

            OutlinedButton(
                onClick = { showMonitorDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("ai_monitor_button")
            ) {
                Icon(Icons.Rounded.MonitorHeart, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Monitor", fontSize = 11.5.sp)
            }

            OutlinedButton(
                onClick = { showMemoryDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Memory, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Memory", fontSize = 11.5.sp)
            }

            OutlinedButton(
                onClick = { showVoiceDialog = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Voice", fontSize = 11.5.sp)
            }
        }

        if (!workspace.statusMessage.isNullOrBlank() || !voiceError.isNullOrBlank()) {
            val isErr = !voiceError.isNullOrBlank() || workspace.isStatusError
            val banner = voiceError ?: workspace.statusMessage.orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isErr) cs.errorContainer else Color(0xFF14532D).copy(alpha = 0.85f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = banner,
                    color = if (isErr) cs.onErrorContainer else Color(0xFFDCFCE7),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss status",
                    tint = if (isErr) cs.onErrorContainer else Color(0xFFDCFCE7),
                    modifier = Modifier.size(16.dp).clickable {
                        aiViewModel.clearStatusMessage()
                        aiViewModel.clearVoiceError()
                    }
                )
            }
        }

        // Conversation Feed
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (workspace.messages.isEmpty() && !workspace.isLoading) {
                item {
                    var quickKey by remember { mutableStateOf("") }
                    val quickDetected = remember(quickKey) {
                        if (quickKey.isNotBlank()) AiProviderAutoDetector.detectFromKey(quickKey) else null
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cs.surfaceVariant.copy(alpha = 0.65f))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Beyond AI Admin Assistant",
                            color = cs.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (aiModels.isEmpty()) {
                                "Paste any AI API key below to start right away. One connection handles chat, coding, vision, images, live streams, and Beyond operations."
                            } else {
                                "Ask anything in one place — chat, web research, vision, image generation, stream inspection, and managing Beyond channels & config."
                            },
                            color = cs.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )

                        if (aiModels.isEmpty()) {
                            OutlinedTextField(
                                value = quickKey,
                                onValueChange = { quickKey = it },
                                label = { Text("Paste API Key (Gemini, OpenAI, Claude, Groq)") },
                                placeholder = { Text("AIza... / sk-... / sk-ant-...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("ai_quick_key_input")
                            )
                            if (quickDetected != null) {
                                Text(
                                    text = "Auto-detected: ${quickDetected.name} (${quickDetected.modelId})",
                                    color = cs.primary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val k = quickKey
                                        aiViewModel.saveQuickApiKey(k) { quickKey = "" }
                                    },
                                    enabled = !workspace.isBusy && quickKey.trim().isNotBlank(),
                                    modifier = Modifier.weight(1f).testTag("ai_quick_save_button")
                                ) {
                                    Text(if (workspace.isBusy) "Connecting..." else "Save & Connect")
                                }
                                OutlinedButton(onClick = { showProvidersDialog = true }) {
                                    Text("Custom Endpoint")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Who won the last Champions League?",
                                "Check all managed channels and report any offline streams",
                                "Generate a futuristic Beyond Sports stadium banner image",
                                "Show recent subscriptions & revenue summary"
                            ).forEach { prompt ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        if (aiModels.isEmpty()) showProvidersDialog = true
                                        else aiViewModel.sendMessage(explicitText = prompt)
                                    },
                                    label = { Text(prompt, fontSize = 11.5.sp) }
                                )
                            }
                        }
                    }
                }
            }

            items(workspace.messages, key = { it.id }) { msg ->
                ChatMessageBubble(
                    message = msg,
                    proposals = workspace.proposals.filter { it.id in msg.proposalIds },
                    isSpeaking = isSpeaking,
                    isBusy = workspace.isBusy,
                    onSpeak = { aiViewModel.speakMessage(msg.content) },
                    onStopSpeak = { aiViewModel.stopSpeaking() },
                    onSaveImage = { img -> aiViewModel.saveGeneratedImage(context, img) },
                    onApproveProposal = { aiViewModel.approveProposal(it) },
                    onRejectProposal = { aiViewModel.rejectProposal(it) },
                    onEditProposal = { id, t, w, target, after ->
                        aiViewModel.editProposal(id, t, w, target, after)
                    },
                    onAskAiProposal = { aiViewModel.askAiAboutProposal(it) }
                )
            }

            if (workspace.isSending) {
                item {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Thinking & inspecting live tools...", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                    }
                }
            }
        }

        // Bottom Multimodal Composer
        Surface(
            tonalElevation = 3.dp,
            color = cs.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pendingAtts.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        pendingAtts.forEachIndexed { idx, att ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(cs.surfaceContainerHighest)
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    if (att.kind == "image") Icons.Rounded.Image else Icons.Rounded.AttachFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(att.name.take(20), fontSize = 11.5.sp, maxLines = 1)
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove attachment",
                                    modifier = Modifier.size(14.dp).clickable { aiViewModel.removePendingAttachment(idx) }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box {
                        IconButton(
                            onClick = { showAttachMenu = true },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_attach_menu_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Attach or generate", tint = cs.onSurface)
                        }
                        DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Upload Image (Vision)") },
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                onClick = {
                                    showAttachMenu = false
                                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Upload Document / File") },
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                                onClick = {
                                    showAttachMenu = false
                                    docPicker.launch(arrayOf("*/*"))
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Generate Image") },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                                onClick = {
                                    showAttachMenu = false
                                    showImageGenDialog = true
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { aiViewModel.setComposerDraftText(it) },
                        placeholder = { Text(if (isListening) "Listening..." else "Message Beyond AI...", fontSize = 13.sp) },
                        maxLines = 4,
                        modifier = Modifier.weight(1f).testTag("ai_message_input")
                    )

                    IconButton(
                        onClick = { handleMicTap() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(if (isListening) Color(0xFFDC2626) else Color.Transparent)
                            .testTag("ai_voice_button")
                    ) {
                        Icon(
                            if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop voice input" else "Voice input",
                            tint = if (isListening) Color.White else cs.onSurface
                        )
                    }

                    IconButton(
                        onClick = { aiViewModel.sendMessage() },
                        enabled = !workspace.isSending && (draftText.isNotBlank() || pendingAtts.isNotEmpty()),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(cs.primary)
                            .testTag("ai_send_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = cs.onPrimary
                        )
                    }
                }
            }
        }
    }

    if (showProvidersDialog) {
        AdminAiProvidersDialog(
            providers = workspace.providers,
            isBusy = workspace.isBusy,
            onSaveProvider = { draft, key, done -> aiViewModel.saveProvider(draft, key, onSaved = done) },
            onTestProvider = { aiViewModel.testProvider(it) },
            onToggleProvider = { id, en -> aiViewModel.toggleProvider(id, en) },
            onDeleteProvider = { aiViewModel.deleteProvider(it) },
            onDismiss = { showProvidersDialog = false }
        )
    }

    if (showApprovalsDialog) {
        AdminAiApprovalsDialog(
            proposals = workspace.proposals,
            isBusy = workspace.isBusy,
            onApprove = { aiViewModel.approveProposal(it) },
            onReject = { aiViewModel.rejectProposal(it) },
            onEdit = { id, t, w, target, after -> aiViewModel.editProposal(id, t, w, target, after) },
            onAskAi = { aiViewModel.askAiAboutProposal(it) },
            onDismiss = { showApprovalsDialog = false }
        )
    }

    if (showMonitorDialog) {
        AdminAiMonitorAndSchedulesDialog(
            schedules = workspace.schedules,
            reports = workspace.healthReports,
            isBusy = workspace.isBusy,
            onRunMonitorNow = { aiViewModel.runChannelMonitorNow(it) },
            onSaveSchedule = { aiViewModel.saveSchedule(it) },
            onDismiss = { showMonitorDialog = false }
        )
    }

    if (showMemoryDialog) {
        AdminAiMemoryDialog(
            memories = workspace.memories,
            onSaveMemory = { k, c, s -> aiViewModel.saveMemory(k, c, s) },
            onDeleteMemory = { aiViewModel.deleteMemory(it) },
            onDismiss = { showMemoryDialog = false }
        )
    }

    if (showVoiceDialog) {
        AdminAiVoiceSettingsDialog(
            autoSpeak = ttsAutoSpeak,
            languageTag = ttsLang,
            speechRate = ttsRate,
            onUpdate = { auto, lang, rate ->
                aiViewModel.setTtsAutoSpeak(auto)
                aiViewModel.setVoiceSettings(lang, rate)
            },
            onDismiss = { showVoiceDialog = false }
        )
    }

    if (showImageGenDialog) {
        var imgPrompt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImageGenDialog = false },
            title = { Text("Generate AI Image", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = imgPrompt,
                    onValueChange = { imgPrompt = it },
                    label = { Text("Describe the image to generate") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        aiViewModel.generateImage(imgPrompt)
                        showImageGenDialog = false
                    },
                    enabled = imgPrompt.isNotBlank()
                ) { Text("Generate") }
            },
            dismissButton = {
                TextButton(onClick = { showImageGenDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    message: AiChatMessage,
    proposals: List<com.example.beyond.ai.AiChangeProposal>,
    isSpeaking: Boolean,
    isBusy: Boolean,
    onSpeak: () -> Unit,
    onStopSpeak: () -> Unit,
    onSaveImage: (com.example.beyond.ai.AiGeneratedImage) -> Unit,
    onApproveProposal: (com.example.beyond.ai.AiChangeProposal) -> Unit,
    onRejectProposal: (String) -> Unit,
    onEditProposal: (String, String, String, String, String) -> Unit,
    onAskAiProposal: (com.example.beyond.ai.AiChangeProposal) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isUser = message.role == "user"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isUser) cs.primaryContainer else cs.surfaceContainer)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isUser) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = listOfNotNull(message.providerName, message.modelUsed)
                            .joinToString(" · ")
                            .ifBlank { "Beyond AI" },
                        color = cs.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { if (isSpeaking) onStopSpeak() else onSpeak() },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop speech" else "Read reply aloud",
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (message.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.attachments.forEach { att ->
                        Text(
                            text = "[${att.kind}: ${att.name}]",
                            color = cs.onPrimaryContainer,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(cs.surface.copy(alpha = 0.35f))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            ToolAndCitationChipsRow(toolCalls = message.toolCalls, citations = message.citations)

            if (isUser) {
                Text(
                    text = message.content,
                    color = cs.onPrimaryContainer,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            } else {
                RichMarkdownContent(markdown = message.content)
            }

            message.generatedImages.forEach { img ->
                GeneratedImageCard(image = img, onSaveClick = { onSaveImage(img) })
            }

            proposals.forEach { prop ->
                AiProposalCard(
                    proposal = prop,
                    isBusy = isBusy,
                    onApprove = { onApproveProposal(prop) },
                    onReject = { onRejectProposal(prop.id) },
                    onEditSubmit = { t, w, target, after -> onEditProposal(prop.id, t, w, target, after) },
                    onAskAi = { onAskAiProposal(prop) }
                )
            }
        }
    }
}
