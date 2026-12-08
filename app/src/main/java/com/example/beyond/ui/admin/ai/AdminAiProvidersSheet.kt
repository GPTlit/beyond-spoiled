package com.example.beyond.ui.admin.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AI & Custom APIs", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Button(
                    onClick = {
                        editingProvider = AiProviderConfig()
                        showAddForm = true
                    },
                    modifier = Modifier.testTag("provider_modal_add_new")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add API", fontSize = 12.sp)
                }
            }
        },
        text = {
            if (showAddForm) {
                ProviderEditForm(
                    initial = editingProvider ?: AiProviderConfig(),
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
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (providers.isEmpty()) {
                        Text(
                            text = "No APIs added yet. Connect Gemini, OpenAI, Anthropic, an image model, or a custom REST API tool.",
                            color = cs.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    } else {
                        val aiProviders = providers.filter { !it.isCustomApiTool }
                        val customTools = providers.filter { it.isCustomApiTool }

                        if (aiProviders.isNotEmpty()) {
                            Text("AI Models & Providers", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                            Text("Custom Non-AI API Tools", color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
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
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceContainerHigh)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(provider.name, color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    text = "${provider.providerKind} · ${provider.vendor}" +
                        if (provider.modelId.isNotBlank()) " · ${provider.modelId}" else "",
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
            Switch(checked = provider.isEnabled, onCheckedChange = { onToggle() })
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
    var name by remember { mutableStateOf(initial.name) }
    var kind by remember { mutableStateOf(initial.providerKind) }
    var vendor by remember { mutableStateOf(initial.vendor) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var modelId by remember { mutableStateOf(initial.modelId) }
    var authType by remember { mutableStateOf(initial.authType) }
    var authHeader by remember { mutableStateOf(initial.authHeaderName) }
    var apiKey by remember { mutableStateOf("") }
    var isDefault by remember { mutableStateOf(initial.isDefault) }
    var isFallback by remember { mutableStateOf(initial.isFallback) }
    var capabilities by remember { mutableStateOf(initial.capabilities.toSet()) }
    var taskRoles by remember { mutableStateOf(initial.taskRoles.toSet()) }

    fun applyPreset(preset: String) {
        when (preset) {
            "Gemini" -> {
                if (name.isBlank()) name = "Google Gemini"
                kind = "AI_LLM"; vendor = "gemini"
                baseUrl = "https://generativelanguage.googleapis.com"
                modelId = "gemini-2.5-flash"
                authType = "api_key"; authHeader = "x-goog-api-key"
                capabilities = setOf("text", "vision", "tools", "image_gen")
                taskRoles = setOf("general", "reasoning", "coding", "image_gen")
            }
            "OpenAI" -> {
                if (name.isBlank()) name = "OpenAI GPT"
                kind = "AI_LLM"; vendor = "openai"
                baseUrl = "https://api.openai.com/v1"
                modelId = "gpt-4o"
                authType = "bearer"; authHeader = "Authorization"
                capabilities = setOf("text", "vision", "tools", "image_gen")
                taskRoles = setOf("general", "reasoning", "coding", "image_gen")
            }
            "Anthropic" -> {
                if (name.isBlank()) name = "Claude"
                kind = "AI_LLM"; vendor = "anthropic"
                baseUrl = "https://api.anthropic.com"
                modelId = "claude-sonnet-4-20250514"
                authType = "api_key"; authHeader = "x-api-key"
                capabilities = setOf("text", "vision", "tools")
                taskRoles = setOf("general", "reasoning", "coding")
            }
            "OpenAI-Compatible" -> {
                if (name.isBlank()) name = "Custom LLM Endpoint"
                kind = "AI_LLM"; vendor = "openai_compatible"
                baseUrl = "https://api.groq.com/openai/v1"
                modelId = "llama-3.3-70b-versatile"
                authType = "bearer"; authHeader = "Authorization"
                capabilities = setOf("text", "tools")
                taskRoles = setOf("general", "coding")
            }
            "Custom API Tool" -> {
                if (name.isBlank()) name = "Custom API Tool"
                kind = "CUSTOM_API_TOOL"; vendor = "custom_http"
                baseUrl = ""
                modelId = ""
                authType = "bearer"; authHeader = "Authorization"
                capabilities = emptySet()
                taskRoles = emptySet()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Quick Presets", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Gemini", "OpenAI", "Anthropic", "OpenAI-Compatible", "Custom API Tool").forEach { preset ->
                FilterChip(
                    selected = false,
                    onClick = { applyPreset(preset) },
                    label = { Text(preset, fontSize = 11.sp) }
                )
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Display Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
        )

        Text("Category", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("AI_LLM", "AI_IMAGE", "AI_VOICE", "AI_VIDEO", "CUSTOM_API_TOOL").forEach { k ->
                FilterChip(
                    selected = kind == k,
                    onClick = {
                        kind = k
                        if (k == "CUSTOM_API_TOOL") vendor = "custom_http"
                    },
                    label = { Text(k.replace("_", " "), fontSize = 11.sp) }
                )
            }
        }

        if (kind != "CUSTOM_API_TOOL") {
            Text("Vendor Format", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("gemini", "openai", "anthropic", "openai_compatible").forEach { v ->
                    FilterChip(
                        selected = vendor == v,
                        onClick = { vendor = v },
                        label = { Text(v, fontSize = 11.sp) }
                    )
                }
            }
            OutlinedTextField(
                value = modelId,
                onValueChange = { modelId = it },
                label = { Text("Model ID (e.g. gemini-2.5-flash / gpt-4o)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("provider_model_input")
            )
        }

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Endpoint / Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("provider_baseurl_input")
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = {
                Text(
                    if (initial.hasApiKey) "API Key (leave blank to keep ••••${initial.keyLast4})"
                    else "API Key / Secret"
                )
            },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("provider_apikey_input")
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("bearer", "api_key", "custom_header", "none").forEach { a ->
                FilterChip(
                    selected = authType == a,
                    onClick = { authType = a },
                    label = { Text(a, fontSize = 11.sp) }
                )
            }
        }

        if (authType != "none") {
            OutlinedTextField(
                value = authHeader,
                onValueChange = { authHeader = it },
                label = { Text("Auth Header Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (kind != "CUSTOM_API_TOOL") {
            Text("Capabilities & Routing Roles", fontSize = 11.5.sp, color = cs.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("text", "vision", "tools", "image_gen").forEach { cap ->
                    val sel = cap in capabilities
                    FilterChip(
                        selected = sel,
                        onClick = { capabilities = if (sel) capabilities - cap else capabilities + cap },
                        label = { Text(cap, fontSize = 11.sp) }
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("general", "reasoning", "coding", "image_gen").forEach { role ->
                    val sel = role in taskRoles
                    FilterChip(
                        selected = sel,
                        onClick = { taskRoles = if (sel) taskRoles - role else taskRoles + role },
                        label = { Text("role:$role", fontSize = 11.sp) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable { isDefault = !isDefault },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Default Provider", fontSize = 13.sp)
                Switch(checked = isDefault, onCheckedChange = { isDefault = it })
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable { isFallback = !isFallback },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Use as Fallback Provider", fontSize = 13.sp)
                Switch(checked = isFallback, onCheckedChange = { isFallback = it })
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val draft = initial.copy(
                        name = name.trim(),
                        providerKind = kind,
                        vendor = vendor,
                        baseUrl = baseUrl.trim(),
                        modelId = modelId.trim(),
                        authType = authType,
                        authHeaderName = authHeader.trim().ifBlank { "Authorization" },
                        capabilities = capabilities.toList(),
                        taskRoles = taskRoles.toList(),
                        isEnabled = true,
                        isDefault = isDefault,
                        isFallback = isFallback
                    )
                    onSave(draft, apiKey.trim())
                },
                enabled = !isBusy && name.isNotBlank(),
                modifier = Modifier.weight(1f).testTag("provider_save_button")
            ) {
                Text("Save API")
            }
        }
    }
}
