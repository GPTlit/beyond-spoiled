package com.example.beyond.ui.admin.ai

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.beyond.ai.AiChangeProposal
import com.example.beyond.ai.AiCitation
import com.example.beyond.ai.AiGeneratedImage
import com.example.beyond.ai.AiToolCallBadge

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : MdBlock
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val buf = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                buf.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            out.add(MdBlock.CodeBlock(lang, buf.joinToString("\n")))
            continue
        }
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("^\\|[\\s:|-]+\\|?$"))) {
            fun splitRow(r: String) = r.trim().trim('|').split("|").map { it.trim() }
            val headers = splitRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(splitRow(lines[i]))
                i++
            }
            out.add(MdBlock.TableBlock(headers, rows))
            continue
        }
        when {
            trimmed.startsWith("### ") -> out.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            trimmed.startsWith("## ") -> out.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            trimmed.startsWith("# ") -> out.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                out.add(MdBlock.Bullet(trimmed.drop(2).trim()))
            trimmed.matches(Regex("^\\d+\\.\\s+.*")) ->
                out.add(MdBlock.Bullet(trimmed))
            else -> {
                val para = mutableListOf(trimmed)
                var j = i + 1
                while (j < lines.size) {
                    val nxt = lines[j].trim()
                    if (nxt.isEmpty() || nxt.startsWith("#") || nxt.startsWith("```") ||
                        nxt.startsWith("- ") || nxt.startsWith("* ") || nxt.startsWith("|")
                    ) break
                    para.add(nxt)
                    j++
                }
                i = j - 1
                out.add(MdBlock.Paragraph(para.joinToString(" ")))
            }
        }
        i++
    }
    return out
}

@Composable
private fun buildInlineStyledText(text: String, codeBg: Color, codeFg: Color): AnnotatedString {
    return buildAnnotatedString {
        var idx = 0
        while (idx < text.length) {
            if (text.startsWith("**", idx)) {
                val end = text.indexOf("**", idx + 2)
                if (end > idx + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(idx + 2, end))
                    }
                    idx = end + 2
                    continue
                }
            }
            if (text[idx] == '`') {
                val end = text.indexOf('`', idx + 1)
                if (end > idx + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = codeFg)) {
                        append(" ${text.substring(idx + 1, end)} ")
                    }
                    idx = end + 1
                    continue
                }
            }
            append(text[idx])
            idx++
        }
    }
}

@Composable
fun RichMarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    Text(
                        text = block.text.replace("**", ""),
                        color = cs.onSurface,
                        fontSize = when (block.level) {
                            1 -> 17.sp
                            2 -> 15.5.sp
                            else -> 14.sp
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
                is MdBlock.Paragraph -> {
                    Text(
                        text = buildInlineStyledText(block.text, cs.surfaceContainerHighest, cs.primary),
                        color = cs.onSurface,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }
                is MdBlock.Bullet -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                        val isNum = block.text.firstOrNull()?.isDigit() == true && block.text.contains(". ")
                        if (!isNum) {
                            Text("•", color = cs.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = buildInlineStyledText(block.text, cs.surfaceContainerHighest, cs.primary),
                            color = cs.onSurface,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
                is MdBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0D1117))
                            .border(1.dp, cs.outlineVariant.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF161B22))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.lang.ifBlank { "code" },
                                color = Color(0xFF9CA3AF),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { clipboard.setText(AnnotatedString(block.code)) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code", tint = Color(0xFF93C5FD), modifier = Modifier.size(13.dp))
                                Text("Copy", color = Color(0xFF93C5FD), fontSize = 11.sp)
                            }
                        }
                        Text(
                            text = block.code,
                            color = Color(0xFFE5E7EB),
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                is MdBlock.TableBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    ) {
                        Row(modifier = Modifier.background(cs.surfaceContainerHighest)) {
                            block.headers.forEach { h ->
                                Text(
                                    text = h,
                                    color = cs.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(120.dp).padding(8.dp)
                                )
                            }
                        }
                        block.rows.forEach { row ->
                            Row(modifier = Modifier.border(0.5.dp, cs.outlineVariant.copy(alpha = 0.25f))) {
                                row.forEach { cell ->
                                    Text(
                                        text = cell,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.width(120.dp).padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolAndCitationChipsRow(
    toolCalls: List<AiToolCallBadge>,
    citations: List<AiCitation>
) {
    val cs = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    if (toolCalls.isEmpty() && citations.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (toolCalls.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                toolCalls.forEach { tc ->
                    val bg = if (tc.isError) Color(0x33EF4444) else cs.surfaceContainerHighest
                    val fg = if (tc.isError) Color(0xFFFCA5A5) else cs.primary
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
                        Text(
                            text = "${tc.name}: ${tc.summary}".take(64),
                            color = fg,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (citations.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                citations.forEach { cit ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x2638BDF8))
                            .clickable { runCatching { uriHandler.openUri(cit.url) } }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = "Open source", tint = Color(0xFF7DD3FC), modifier = Modifier.size(13.dp))
                        Text(
                            text = cit.title.ifBlank { cit.url }.take(34),
                            color = Color(0xFF7DD3FC),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GeneratedImageCard(
    image: AiGeneratedImage,
    onSaveClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val decodedBitmap = remember(image.dataUrl) {
        val raw = image.dataUrl
        if (raw.isNullOrBlank()) null
        else runCatching {
            val b64 = raw.substringAfter("base64,", raw)
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceContainerHigh)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap.asImageBitmap(),
                contentDescription = image.caption.ifBlank { "Generated AI image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else if (!image.remoteUrl.isNullOrBlank()) {
            AsyncImage(
                model = image.remoteUrl,
                contentDescription = image.caption.ifBlank { "Generated AI image" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = image.caption.ifBlank { "Generated Image" },
                color = cs.onSurfaceVariant,
                fontSize = 11.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onSaveClick) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save", fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun AiProposalCard(
    proposal: AiChangeProposal,
    isBusy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onEditSubmit: (title: String, why: String, target: String, afterJson: String) -> Unit,
    onAskAi: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var showPreview by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

    val statusColor = when (proposal.status.uppercase()) {
        "EXECUTED" -> Color(0xFF4ADE80)
        "REJECTED", "FAILED" -> Color(0xFFF87171)
        else -> Color(0xFFFBBF24)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainerHigh)
            .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("ai_proposal_card_${proposal.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = proposal.actionType.uppercase(),
                color = cs.primary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = proposal.status,
                color = statusColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Text(
            text = proposal.title,
            color = cs.onSurface,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold
        )
        if (proposal.affectedTarget.isNotBlank()) {
            Text("Target: ${proposal.affectedTarget}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        if (proposal.why.isNotBlank()) {
            Text("Why: ${proposal.why}", color = cs.onSurfaceVariant, fontSize = 12.sp)
        }
        if (proposal.consequences.isNotBlank()) {
            Text("Impact: ${proposal.consequences}", color = Color(0xFFFCD34D), fontSize = 11.5.sp)
        }

        if (showPreview) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF0F172A))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Before:", color = Color(0xFF94A3B8), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Text(proposal.beforeConfigJson, color = Color(0xFFE2E8F0), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                Text("After:", color = Color(0xFF86EFAC), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                Text(proposal.afterConfigJson, color = Color(0xFFDCFCE7), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(onClick = { showPreview = !showPreview }) {
                Text(if (showPreview) "Hide Preview" else "Preview", fontSize = 12.sp)
            }
            TextButton(onClick = onAskAi) {
                Text("Ask AI", fontSize = 12.sp)
            }
            if (proposal.status == "PENDING" || proposal.status == "FAILED") {
                OutlinedButton(
                    onClick = { showEditDialog = true },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("ai_proposal_edit_${proposal.id}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onReject,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("ai_proposal_reject_${proposal.id}")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reject", fontSize = 12.sp)
                }
                Button(
                    onClick = onApprove,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    modifier = Modifier.testTag("ai_proposal_approve_${proposal.id}")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showEditDialog) {
        var title by remember { mutableStateOf(proposal.title) }
        var why by remember { mutableStateOf(proposal.why) }
        var target by remember { mutableStateOf(proposal.affectedTarget) }
        var afterJson by remember { mutableStateOf(proposal.afterConfigJson) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Proposal Before Approval") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = target, onValueChange = { target = it }, label = { Text("Affected Target") }, singleLine = true)
                    OutlinedTextField(value = why, onValueChange = { why = it }, label = { Text("Reason") })
                    OutlinedTextField(
                        value = afterJson,
                        onValueChange = { afterJson = it },
                        label = { Text("Proposed JSON Config") },
                        minLines = 4
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onEditSubmit(title, why, target, afterJson)
                    showEditDialog = false
                }) { Text("Save Revision") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }
}
