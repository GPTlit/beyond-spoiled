package com.example.beyond.ui.admin.ai

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.beyond.ai.AiChangeProposal
import com.example.beyond.ai.AiMemoryItem
import com.example.beyond.ai.AiScheduleTask
import com.example.beyond.ai.ChannelHealthReport

@Composable
fun AdminAiApprovalsDialog(
    proposals: List<AiChangeProposal>,
    isBusy: Boolean,
    onApprove: (AiChangeProposal) -> Unit,
    onReject: (String) -> Unit,
    onEdit: (id: String, title: String, why: String, target: String, afterJson: String) -> Unit,
    onAskAi: (AiChangeProposal) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pending & Recent AI Proposals", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (proposals.isEmpty()) {
                    Text(
                        text = "No change proposals yet. When you ask the AI to create, update, or fix Beyond items, proposals appear here for your approval.",
                        color = cs.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                } else {
                    proposals.forEach { prop ->
                        AiProposalCard(
                            proposal = prop,
                            isBusy = isBusy,
                            onApprove = { onApprove(prop) },
                            onReject = { onReject(prop.id) },
                            onEditSubmit = { t, w, target, after -> onEdit(prop.id, t, w, target, after) },
                            onAskAi = {
                                onAskAi(prop)
                                onDismiss()
                            }
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun AdminAiMonitorAndSchedulesDialog(
    schedules: List<AiScheduleTask>,
    reports: List<ChannelHealthReport>,
    isBusy: Boolean,
    onRunMonitorNow: (notifyAdmin: Boolean) -> Unit,
    onSaveSchedule: (AiScheduleTask) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    var notifyOnManual by remember { mutableStateOf(true) }

    fun shareReport(rep: ChannelHealthReport) {
        val md = buildString {
            append("# Beyond Channel Health Report (${rep.runType})\n\n")
            append("- Summary: ${rep.summaryText}\n")
            append("- Checked: ${rep.totalChecked} | Working: ${rep.workingCount} | Unstable: ${rep.unstableCount} | Offline: ${rep.offlineCount}\n\n")
            if (rep.offlineHighlights.isNotEmpty()) {
                append("## Offline Sources\n")
                rep.offlineHighlights.forEach { append("- $it\n") }
                append("\n")
            }
            if (rep.unstableHighlights.isNotEmpty()) {
                append("## Unstable Sources\n")
                rep.unstableHighlights.forEach { append("- $it\n") }
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Beyond Channel Health Report")
            putExtra(Intent.EXTRA_TEXT, md)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Export Report")) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Channel Monitoring & Schedules", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceContainerHigh)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Push alert if issues found", fontSize = 12.5.sp)
                        Switch(checked = notifyOnManual, onCheckedChange = { notifyOnManual = it })
                    }
                    Button(
                        onClick = { onRunMonitorNow(notifyOnManual) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().testTag("ai_run_monitor_now")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Check All Managed Channels Now")
                    }
                }

                if (schedules.isNotEmpty()) {
                    Text("Automated Tasks", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    schedules.forEach { sched ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surfaceContainerHigh)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sched.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "Every ${sched.intervalMinutes} min · Notify: ${if (sched.notifyAdmin) "ON" else "OFF"}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                                Switch(
                                    checked = sched.isEnabled,
                                    onCheckedChange = { onSaveSchedule(sched.copy(isEnabled = it)) }
                                )
                            }
                            if (sched.lastSummary.isNotBlank()) {
                                Text("Last: ${sched.lastSummary}", color = Color(0xFF86EFAC), fontSize = 11.sp)
                            }
                        }
                    }
                }

                Text("Recent Health Reports", color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (reports.isEmpty()) {
                    Text("No channel health reports recorded yet.", color = cs.onSurfaceVariant, fontSize = 12.5.sp)
                } else {
                    reports.forEach { rep ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(cs.surfaceContainerHigh)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${rep.runType} · ${rep.workingCount}/${rep.totalChecked} OK", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                IconButton(onClick = { shareReport(rep) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Export report", modifier = Modifier.size(17.dp))
                                }
                            }
                            Text(rep.summaryText, color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                            rep.offlineHighlights.take(5).forEach { off ->
                                Text("• Offline: $off", color = Color(0xFFFCA5A5), fontSize = 11.sp)
                            }
                            rep.unstableHighlights.take(3).forEach { uns ->
                                Text("• Slow: $uns", color = Color(0xFFFCD34D), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun AdminAiMemoryDialog(
    memories: List<AiMemoryItem>,
    onSaveMemory: (key: String, content: String, scope: String) -> Unit,
    onDeleteMemory: (id: String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var key by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Persistent AI Memory", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 450.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Memory Key (e.g. preferred_channel_language)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Instruction / Fact") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (key.isNotBlank() && content.isNotBlank()) {
                            onSaveMemory(key.trim(), content.trim(), "global")
                            key = ""
                            content = ""
                        }
                    },
                    enabled = key.isNotBlank() && content.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Memory") }

                Spacer(Modifier.height(4.dp))
                memories.forEach { m ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(cs.surfaceContainerHigh)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.memoryKey, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = cs.primary)
                            Text(m.content, fontSize = 12.sp, color = cs.onSurface)
                        }
                        IconButton(onClick = { onDeleteMemory(m.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete memory", tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun AdminAiVoiceSettingsDialog(
    autoSpeak: Boolean,
    languageTag: String,
    speechRate: Float,
    onUpdate: (autoSpeak: Boolean, langTag: String, rate: Float) -> Unit,
    onDismiss: () -> Unit
) {
    var localAuto by remember { mutableStateOf(autoSpeak) }
    var localLang by remember { mutableStateOf(languageTag) }
    var localRate by remember { mutableFloatStateOf(speechRate) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Voice & Speech Settings", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { localAuto = !localAuto },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-speak AI replies", fontSize = 13.5.sp)
                    Switch(checked = localAuto, onCheckedChange = { localAuto = it })
                }
                Text("Voice Language", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("en-US" to "English", "ar" to "العربية", "fr-FR" to "Français").forEach { (tag, label) ->
                        FilterChip(
                            selected = localLang == tag,
                            onClick = { localLang = tag },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }
                Text("Speech Speed: ${"%.2f".format(localRate)}x", fontSize = 12.sp)
                Slider(
                    value = localRate,
                    onValueChange = { localRate = it },
                    valueRange = 0.7f..1.5f
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                onUpdate(localAuto, localLang, localRate)
                onDismiss()
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
