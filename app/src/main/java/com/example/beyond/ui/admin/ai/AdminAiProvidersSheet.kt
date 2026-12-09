package com.example.beyond.ui.admin.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.beyond.ai.AiProviderAutoDetector
import com.example.beyond.ai.AiProviderConfig

@Composable
fun AdminAiProvidersDialog(
    providers: List<AiProviderConfig>,
    isBusy: Boolean,
    onSaveProvider: (draft: AiProviderConfig, apiKey: String, onSaved: () -> Unit) -> Unit,
    onTestProvider: (id: String) -> Unit,
    onToggleProvider: (id: String, enabled: Boolean) -> Unit,
    onDeleteProvider: (id: String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }
    var showAddForm by remember { mutableStateOf(providers.isEmpty()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = cs.surfaceContainer,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 520.dp)
                .heightIn(max = 620.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI & Custom APIs", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = cs.onSurface)
                    Button(
                        onClick = {
                            editingProvider = AiProviderConfig(isDefault = true)
                            showAddForm = true
                        },
                        modifier = Modifier.testTag("provider_modal_add_new")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Key", fontSize = 12.sp)
                    }
                }

                if (showAddForm) {
                    ProviderEditForm(
                        initial = editingProvider ?: AiProviderConfig(isDefault = true),
                        isBusy = isBusy,
                        onSave = { draft, key ->
                            onSaveProvider(draft, key) {
                                showAddForm = false
                                editingProvider = null
                            }
                        },
                        onCancel = {
                            showAddForm = false
                            editingProvider = null
                        }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (providers.isEmpty()) {
                            Text(
                                text = "Paste any AI API key (Gemini, OpenAI, Claude, Groq, or OpenRouter). One key unlocks chat, vision, documents, tools, and image tasks automatically.",
                                color = cs.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                        } else {
                            val aiProviders = providers.filter { !it.isCustomApiTool }
                            val customTools = providers.filter { it.isCustomApiTool }

                            if (aiProviders.isNotEmpty()) {
                                Text("Connected AI Keys (All-in-One)", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                aiProviders.forEach { p ->
                                    ProviderListRow(
                                        provider = p,
                                        isBusy = isBusy,
                                        onTest = { onTestProvider(p.id) },
                                        onToggle = { onToggleProvider(p.id, !p.isEnabled) },
                                        onEdit = {
                                            editingProvider = p
                                            showAddForm = true
                                        },
                                        onDelete = { onDeleteProvider(p.id) }
                                    )
                                }
                            }
                            if (customTools.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Custom External API Tools", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                customTools.forEach { p ->
                                    ProviderListRow(
                                        provider = p,
                                        isBusy = isBusy,
                                        onTest = { onTestProvider(p.id) },
                                        onToggle = { onToggleProvider(p.id, !p.isEnabled) },
                                        onEdit = {
                                            editingProvider = p
                                            showAddForm = true
                                        },
                                        onDelete = { onDeleteProvider(p.id) }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderListRow(
    provider: AiProviderConfig,
    isBusy: Boolean,
    onTest: () -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val statusColor = when (provider.lastTestStatus.uppercase()) {
        "OK" -> Color(0xFF4ADE80)
        "FAILED" -> Color(0xFFF87171)
        else -> cs.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = provider.name + if (provider.isDefault && !provider.isCustomApiTool) " · Active Default" else "",
                    color = cs.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = if (provider.isCustomApiTool) {
                        "External API · ${provider.baseUrl.ifBlank { provider.vendor }}"
                    } else {
                        "All-in-One (${provider.vendor}" +
                            if (provider.modelId.isNotBlank()) " · ${provider.modelId})" else ")"
                    },
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp
                )
                if (provider.hasApiKey) {
                    Text(
                        text = "Key: ••••${provider.keyLast4.ifBlank { "****" }}",
                        color = Color(0xFF86EFAC),
                        fontSize = 11.sp
                    )
                }
            }
            Switch(
                checked = provider.isEnabled,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedBorderColor = Color.Transparent,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = provider.lastTestMessage ?: provider.lastTestStatus,
                color = statusColor,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onTest,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("test_provider_${provider.id}")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Test API", modifier = Modifier.size(15.dp))
                    Text("Test", fontSize = 11.5.sp)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit API", modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete API", tint = Color(0xFFF87171), modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditForm(
    initial: AiProviderConfig,
    isBusy: Boolean,
    onSave: (AiProviderConfig, String) -> Unit,
    onCancel: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isNew = initial.id.isBlank()
    var apiKey by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(initial.name) }
    var isCustomTool by remember { mutableStateOf(initial.isCustomApiTool) }
    var vendor by remember { mutableStateOf(initial.vendor) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var modelId by remember { mutableStateOf(initial.modelId) }
    var authType by remember { mutableStateOf(initial.authType) }
    var authHeader by remember { mutableStateOf(initial.authHeaderName) }
    var isDefault by remember { mutableStateOf(if (isNew) true else initial.isDefault) }
    var showAdvanced by remember { mutableStateOf(!isNew || initial.isCustomApiTool) }
    var manualOverride by remember { mutableStateOf(!isNew) }

    val detected = remember(apiKey) {
        if (apiKey.isNotBlank()) AiProviderAutoDetector.detectFromKey(apiKey) else null
    }
    val forceAlignDetected = detected != null && detected.isConfident && !isCustomTool

    val effectiveVendor = if (forceAlignDetected || (!manualOverride && detected != null && !isCustomTool)) detected.vendor else vendor
    val effectiveName = name.trim().ifBlank { detected?.name ?: if (isCustomTool) "Custom API Tool" else "" }
    val effectiveBaseUrl = if (forceAlignDetected || (!manualOverride && detected != null && !isCustomTool)) detected.baseUrl else baseUrl
    val effectiveModelId = if (forceAlignDetected || (!manualOverride && detected != null && !isCustomTool)) detected.modelId else modelId
    val effectiveAuthType = if (forceAlignDetected || (!manualOverride && detected != null && !isCustomTool)) detected.authType else authType
    val effectiveAuthHeader = if (forceAlignDetected || (!manualOverride && detected != null && !isCustomTool)) detected.authHeaderName else authHeader

    val canSave = !isBusy && (
        if (isNew && !isCustomTool) apiKey.trim().isNotBlank() || effectiveName.isNotBlank()
        else effectiveName.isNotBlank()
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Paste your API key once. It automatically handles chat, vision, files, search, image generation, and channel tools based on what you ask.",
            color = cs.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { next ->
                apiKey = next
                if (next.trim().isNotBlank() && !isCustomTool) {
                    val preset = AiProviderAutoDetector.detectFromKey(next)
                    if (preset.isConfident || !manualOverride) {
                        vendor = preset.vendor
                        baseUrl = preset.baseUrl
                        modelId = preset.modelId
                        authType = preset.authType
                        authHeader = preset.authHeaderName
                    }
                }
            },
            label = {
                Text(
                    if (initial.hasApiKey) "New Key (keep ••••${initial.keyLast4})"
                    else "Paste API Key (AIza..., sk-...)"
                )
            },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("provider_apikey_input")
        )

        if (detected != null && !isCustomTool) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(cs.primaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = cs.primary, modifier = Modifier.size(16.dp))
                Text(
                    text = if (detected.isConfident) {
                        "Detected: ${detected.name} (${detected.modelId}) · Text, Vision, Tools & Images"
                    } else {
                        "Using: $effectiveVendor (${effectiveModelId.ifBlank { "default" }}) · Change below if custom"
                    },
                    color = cs.onSurface,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { showAdvanced = !showAdvanced }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Custom Endpoint / External Tool",
                color = cs.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "Toggle custom endpoint options",
                tint = cs.primary,
                modifier = Modifier.size(18.dp)
            )
        }

        if (showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !isCustomTool,
                        onClick = {
                            isCustomTool = false
                            manualOverride = true
                        },
                        label = { Text("Unified AI Model", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = isCustomTool,
                        onClick = {
                            isCustomTool = true
                            vendor = "custom_http"
                            manualOverride = true
                        },
                        label = { Text("External HTTP API Tool", fontSize = 11.sp) }
                    )
                }

                if (!isCustomTool) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("gemini", "openai", "anthropic", "openai_compatible").forEach { v ->
                            FilterChip(
                                selected = effectiveVendor == v,
                                onClick = {
                                    manualOverride = true
                                    vendor = v
                                    when (v) {
                                        "gemini" -> {
                                            if (baseUrl.isBlank() || !baseUrl.contains("googleapis.com", ignoreCase = true)) {
                                                baseUrl = "https://generativelanguage.googleapis.com"
                                            }
                                            if (modelId.isBlank() ||
                                                !modelId.contains("gemini", ignoreCase = true) ||
                                                modelId.equals("gemini-2.5-flash", ignoreCase = true) ||
                                                modelId.equals("gemini-2.0-flash", ignoreCase = true) ||
                                                modelId.equals("gemini-3.5-flash", ignoreCase = true)
                                            ) {
                                                modelId = "gemini-3.5-flash-lite"
                                            }
                                            authType = "api_key"; authHeader = "x-goog-api-key"
                                        }
                                        "openai" -> {
                                            if (baseUrl.isBlank() || baseUrl.contains("googleapis.com", ignoreCase = true) || baseUrl.contains("anthropic.com", ignoreCase = true)) {
                                                baseUrl = "https://api.openai.com/v1"
                                            }
                                            if (modelId.isBlank() || modelId.contains("gemini", ignoreCase = true) || modelId.contains("claude", ignoreCase = true)) {
                                                modelId = "gpt-4o"
                                            }
                                            authType = "bearer"; authHeader = "Authorization"
                                        }
                                        "anthropic" -> {
                                            if (baseUrl.isBlank() || !baseUrl.contains("anthropic.com", ignoreCase = true)) {
                                                baseUrl = "https://api.anthropic.com"
                                            }
                                            if (modelId.isBlank() || !modelId.contains("claude", ignoreCase = true)) {
                                                modelId = "claude-sonnet-4-20250514"
                                            }
                                            authType = "api_key"; authHeader = "x-api-key"
                                        }
                                        "openai_compatible" -> {
                                            authType = "bearer"; authHeader = "Authorization"
                                        }
                                    }
                                },
                                label = { Text(v, fontSize = 11.sp) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = effectiveModelId,
                        onValueChange = {
                            manualOverride = true
                            modelId = it
                        },
                        label = { Text("Model ID (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_model_input")
                    )
                }

                OutlinedTextField(
                    value = effectiveBaseUrl,
                    onValueChange = {
                        manualOverride = true
                        baseUrl = it
                    },
                    label = { Text("Endpoint URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_baseurl_input")
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("bearer", "api_key", "custom_header", "none").forEach { a ->
                        FilterChip(
                            selected = effectiveAuthType == a,
                            onClick = {
                                manualOverride = true
                                authType = a
                            },
                            label = { Text(a, fontSize = 11.sp) }
                        )
                    }
                }

                if (effectiveAuthType != "none") {
                    OutlinedTextField(
                        value = effectiveAuthHeader,
                        onValueChange = {
                            manualOverride = true
                            authHeader = it
                        },
                        label = { Text("Auth Header Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!isCustomTool) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { isDefault = !isDefault },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Set as Active Default AI", fontSize = 13.sp)
                        Switch(
                            checked = isDefault,
                            onCheckedChange = { isDefault = it },
                            colors = SwitchDefaults.colors(
                                checkedBorderColor = Color.Transparent,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancel", maxLines = 1)
            }
            Button(
                onClick = {
                    val draft = if (isCustomTool) {
                        initial.copy(
                            name = effectiveName,
                            providerKind = "CUSTOM_API_TOOL",
                            vendor = "custom_http",
                            baseUrl = effectiveBaseUrl.trim(),
                            modelId = "",
                            authType = effectiveAuthType,
                            authHeaderName = effectiveAuthHeader.trim().ifBlank { "Authorization" },
                            capabilities = emptyList(),
                            taskRoles = emptyList(),
                            isEnabled = true,
                            isDefault = false
                        )
                    } else {
                        initial.copy(
                            name = effectiveName,
                            providerKind = "AI_LLM",
                            vendor = effectiveVendor,
                            baseUrl = effectiveBaseUrl.trim(),
                            modelId = effectiveModelId.trim(),
                            authType = effectiveAuthType,
                            authHeaderName = effectiveAuthHeader.trim().ifBlank { "Authorization" },
                            capabilities = AiProviderAutoDetector.UNIFIED_CAPABILITIES,
                            taskRoles = AiProviderAutoDetector.UNIFIED_TASK_ROLES,
                            isEnabled = true,
                            isDefault = isDefault
                        )
                    }
                    onSave(draft, apiKey.trim())
                },
                enabled = canSave,
                modifier = Modifier.weight(1f).testTag("provider_save_button")
            ) {
                Text(if (isCustomTool) "Save" else "Connect", maxLines = 1)
            }
        }
    }
}
