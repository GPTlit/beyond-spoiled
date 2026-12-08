package com.example.beyond.ui.admin.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.beyond.ai.BeyondAiViewModel
import com.example.beyond.ai.CmsCategoryItem
import com.example.beyond.ai.CmsChannelItem
import com.example.beyond.ai.CmsChannelSourceItem

@Composable
fun AdminChannelsCmsSection(
    aiViewModel: BeyondAiViewModel
) {
    val cs = MaterialTheme.colorScheme
    val workspace by aiViewModel.workspace.collectAsState()
    val cms = workspace.cmsBoard

    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var expandedChannelIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showCategoryDialog by remember { mutableStateOf<CmsCategoryItem?>(null) }
    var showChannelDialog by remember { mutableStateOf<CmsChannelItem?>(null) }
    var showAddSourceForChannelId by remember { mutableStateOf<Pair<String, CmsChannelSourceItem?>?>(null) }
    var showVersionsForChannel by remember { mutableStateOf<CmsChannelItem?>(null) }

    LaunchedEffect(Unit) {
        aiViewModel.loadWorkspace(force = false)
    }

    val filteredChannels = remember(cms.channels, selectedCategoryId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        cms.channels.filter { ch ->
            val catPass = selectedCategoryId == null || ch.categoryId == selectedCategoryId
            val qPass = q.isBlank() ||
                ch.name.lowercase().contains(q) ||
                ch.channelKey.lowercase().contains(q)
            catPass && qPass
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_channels_cms_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Master Channels Kill-Switch Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(cs.surfaceContainer)
                    .border(
                        1.dp,
                        if (cms.channelsMasterEnabled) Color(0xFF22C55E).copy(alpha = 0.4f)
                        else Color(0xFFF59E0B).copy(alpha = 0.55f),
                        RoundedCornerShape(16.dp)
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (cms.channelsMasterEnabled) "Live TV Channels: ALL ON" else "Master Switch: OFF (Selective Only)",
                            color = cs.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = if (cms.channelsMasterEnabled) {
                                "All standard directories + published CMS channels & categories sync to users."
                            } else {
                                "Legacy channels hidden for users. Only selectively published CMS channels with enabled sources appear."
                            },
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = cms.channelsMasterEnabled,
                        onCheckedChange = { next -> aiViewModel.setMasterChannelsEnabled(next, unpublishAll = false) },
                        modifier = Modifier.testTag("channels_cms_master_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { aiViewModel.setMasterChannelsEnabled(false, unpublishAll = true) },
                        enabled = !workspace.isBusy,
                        modifier = Modifier.weight(1f).testTag("channels_cms_unpublish_all_button")
                    ) {
                        Text("Turn OFF & Unpublish All", fontSize = 11.5.sp)
                    }
                    Button(
                        onClick = { aiViewModel.runChannelMonitorNow(notifyAdmin = false) },
                        enabled = !workspace.isBusy,
                        modifier = Modifier.weight(1f).testTag("channels_cms_check_health_button")
                    ) {
                        Icon(Icons.Rounded.MonitorHeart, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Check Health", fontSize = 11.5.sp)
                    }
                }
            }
        }

        if (!workspace.statusMessage.isNullOrBlank()) {
            item {
                Text(
                    text = workspace.statusMessage.orEmpty(),
                    color = Color(0xFF4ADE80),
                    fontSize = 12.5.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.surfaceContainerHighest)
                        .padding(10.dp)
                )
            }
        }

        // Category Folders Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Channel Categories", color = cs.primary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    TextButton(
                        onClick = { showCategoryDialog = CmsCategoryItem() },
                        modifier = Modifier.testTag("cms_add_category_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Category", fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = { selectedCategoryId = null },
                        label = { Text("All (${cms.channels.size})", fontSize = 12.sp) }
                    )
                    cms.categories.forEach { cat ->
                        val count = cms.channels.count { it.categoryId == cat.id }
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = { selectedCategoryId = cat.id },
                            label = {
                                Text(
                                    text = "${cat.name} ($count)" + if (!cat.isEnabled) " [OFF]" else "",
                                    fontSize = 12.sp
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Edit,
                                    contentDescription = "Edit ${cat.name}",
                                    modifier = Modifier.size(14.dp).clickable { showCategoryDialog = cat }
                                )
                            },
                            modifier = Modifier.testTag("cms_category_chip_${cat.slug}")
                        )
                    }
                }
            }
        }

        // Search + Add Channel Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search managed channels...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("cms_channel_search_input")
                )
                Button(
                    onClick = { showChannelDialog = CmsChannelItem(categoryId = selectedCategoryId ?: cms.categories.firstOrNull()?.id) },
                    modifier = Modifier.height(52.dp).testTag("cms_add_channel_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Channel", fontSize = 12.5.sp)
                }
            }
        }

        if (filteredChannels.isEmpty()) {
            item {
                Text(
                    text = "No channels in this category yet. Tap '+ Channel' or ask the AI Assistant to add & test channels.",
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceContainer)
                        .padding(14.dp)
                )
            }
        }

        items(filteredChannels, key = { it.id }) { channel ->
            val catName = cms.categories.firstOrNull { it.id == channel.categoryId }?.name ?: "Uncategorized"
            val expanded = channel.id in expandedChannelIds
            CmsChannelCard(
                channel = channel,
                categoryName = catName,
                expanded = expanded,
                onToggleExpand = {
                    expandedChannelIds = if (expanded) expandedChannelIds - channel.id else expandedChannelIds + channel.id
                },
                onTogglePublish = { aiViewModel.toggleChannelPublish(channel.id, it) },
                onEditChannel = { showChannelDialog = channel },
                onDeleteChannel = { aiViewModel.deleteChannel(channel.id) },
                onShowVersions = { showVersionsForChannel = channel },
                onAddSource = { showAddSourceForChannelId = channel.id to null },
                onToggleSource = { srcId, en -> aiViewModel.toggleSource(srcId, en) },
                onTestSource = { src -> aiViewModel.testSource(src.id, src.streamUrl, src.referer, src.userAgent) },
                onEditSource = { src -> showAddSourceForChannelId = channel.id to src },
                onDeleteSource = { srcId -> aiViewModel.deleteSource(srcId) }
            )
        }
    }

    showCategoryDialog?.let { cat ->
        CategoryEditDialog(
            initial = cat,
            onSave = { name, order, enabled ->
                aiViewModel.saveCategory(cat.id, name, order, enabled) { showCategoryDialog = null }
            },
            onDelete = if (cat.id.isNotBlank()) {
                {
                    aiViewModel.deleteCategory(cat.id)
                    if (selectedCategoryId == cat.id) selectedCategoryId = null
                    showCategoryDialog = null
                }
            } else null,
            onDismiss = { showCategoryDialog = null }
        )
    }

    showChannelDialog?.let { ch ->
        ChannelEditDialog(
            initial = ch,
            categories = cms.categories,
            onSave = { name, catId, logo, country, lang, url, label, referer, ua, pub ->
                aiViewModel.saveChannel(
                    id = ch.id,
                    name = name,
                    categoryId = catId,
                    logoUrl = logo,
                    countryCode = country,
                    language = lang,
                    streamUrl = url,
                    sourceLabel = label,
                    referer = referer,
                    userAgent = ua,
                    isPublished = pub
                ) { showChannelDialog = null }
            },
            onDismiss = { showChannelDialog = null }
        )
    }

    showAddSourceForChannelId?.let { (channelId, src) ->
        SourceEditDialog(
            initial = src ?: CmsChannelSourceItem(channelId = channelId),
            onSave = { label, url, type, referer, ua, enabled ->
                aiViewModel.saveSource(
                    id = src?.id.orEmpty(),
                    channelId = channelId,
                    label = label,
                    streamUrl = url,
                    streamType = type,
                    referer = referer,
                    userAgent = ua,
                    isEnabled = enabled
                ) { showAddSourceForChannelId = null }
            },
            onDismiss = { showAddSourceForChannelId = null }
        )
    }

    showVersionsForChannel?.let { ch ->
        AlertDialog(
            onDismissRequest = { showVersionsForChannel = null },
            title = { Text("Version History · ${ch.name}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (ch.versions.isEmpty()) {
                        Text("No version snapshots yet.", fontSize = 13.sp)
                    } else {
                        ch.versions.forEach { ver ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(cs.surfaceContainerHigh)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("v${ver.versionNumber} · ${ver.changeReason.ifBlank { "Snapshot" }}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                    Text(ver.changedBy, color = cs.onSurfaceVariant, fontSize = 11.sp)
                                }
                                TextButton(onClick = {
                                    aiViewModel.rollbackChannel(ch.id, ver.versionNumber)
                                    showVersionsForChannel = null
                                }) { Text("Restore") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showVersionsForChannel = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun CmsChannelCard(
    channel: CmsChannelItem,
    categoryName: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onTogglePublish: (Boolean) -> Unit,
    onEditChannel: () -> Unit,
    onDeleteChannel: () -> Unit,
    onShowVersions: () -> Unit,
    onAddSource: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onTestSource: (CmsChannelSourceItem) -> Unit,
    onEditSource: (CmsChannelSourceItem) -> Unit,
    onDeleteSource: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val healthColor = when (channel.healthStatus.uppercase()) {
        "WORKING" -> Color(0xFF4ADE80)
        "UNSTABLE" -> Color(0xFFFBBF24)
        "UNAVAILABLE", "HTML_PAGE" -> Color(0xFFF87171)
        else -> cs.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainer)
            .border(1.dp, cs.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("cms_channel_card_${channel.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).clickable { onToggleExpand() }) {
                Text(channel.name, color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(categoryName, color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("·", color = cs.onSurfaceVariant)
                    Text(channel.healthStatus, color = healthColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("· v${channel.activeVersion}", color = cs.onSurfaceVariant, fontSize = 11.sp)
                }
            }
            Switch(
                checked = channel.isPublished,
                onCheckedChange = onTogglePublish,
                modifier = Modifier.testTag("cms_channel_publish_${channel.id}")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onToggleExpand) {
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                val activeCount = channel.sources.count { it.isEnabled }
                Text("Sources ($activeCount/${channel.sources.size})", fontSize = 12.sp)
            }
            Row {
                IconButton(onClick = onShowVersions) {
                    Icon(Icons.Rounded.History, contentDescription = "Versions", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onEditChannel) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit channel", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDeleteChannel) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete channel", tint = Color(0xFFF87171), modifier = Modifier.size(18.dp))
                }
            }
        }

        if (expanded) {
            channel.sources.forEach { src ->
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
                            Text("${src.label} (${src.streamType})", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            Text(
                                text = src.streamUrl,
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(src.healthStatus)
                                    src.lastLatencyMs?.let { append(" · ${it}ms") }
                                    if (!src.lastError.isNullOrBlank()) append(" · ${src.lastError}")
                                },
                                color = if (src.healthStatus == "WORKING") Color(0xFF4ADE80) else Color(0xFFFCD34D),
                                fontSize = 10.5.sp
                            )
                        }
                        Switch(
                            checked = src.isEnabled,
                            onCheckedChange = { onToggleSource(src.id, it) },
                            modifier = Modifier.testTag("cms_source_switch_${src.id}")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { onTestSource(src) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                            Text("Test", fontSize = 11.5.sp)
                        }
                        TextButton(onClick = { onEditSource(src) }) { Text("Edit", fontSize = 11.5.sp) }
                        TextButton(onClick = { onDeleteSource(src.id) }) {
                            Text("Delete", color = Color(0xFFF87171), fontSize = 11.5.sp)
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onAddSource,
                modifier = Modifier.fillMaxWidth().testTag("cms_add_source_${channel.id}")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Stream Source", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CategoryEditDialog(
    initial: CmsCategoryItem,
    onSave: (name: String, order: Int, enabled: Boolean) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var orderText by remember { mutableStateOf(initial.displayOrder.toString()) }
    var enabled by remember { mutableStateOf(initial.isEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "New Channel Category" else "Edit Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name (e.g. beIN SPORTS)") }, singleLine = true)
                OutlinedTextField(value = orderText, onValueChange = { orderText = it.filter(Char::isDigit) }, label = { Text("Display Order") }, singleLine = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Visible to Users")
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFF87171))) {
                        Text("Delete")
                    }
                }
                Button(onClick = { onSave(name, orderText.toIntOrNull() ?: 10, enabled) }, enabled = name.isNotBlank()) {
                    Text("Save")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChannelEditDialog(
    initial: CmsChannelItem,
    categories: List<CmsCategoryItem>,
    onSave: (String, String?, String, String, String, String, String, String, String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var logoUrl by remember { mutableStateOf(initial.logoUrl) }
    var country by remember { mutableStateOf(initial.countryCode) }
    var lang by remember { mutableStateOf(initial.language.ifBlank { "Arabic" }) }
    var streamUrl by remember { mutableStateOf("") }
    var sourceLabel by remember { mutableStateOf("Primary Source") }
    var referer by remember { mutableStateOf("") }
    var userAgent by remember { mutableStateOf("") }
    var publish by remember { mutableStateOf(initial.isPublished) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add New Channel" else "Edit Channel") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Channel Name") }, singleLine = true)
                Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = categoryId == cat.id,
                            onClick = { categoryId = cat.id },
                            label = { Text(cat.name, fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(value = logoUrl, onValueChange = { logoUrl = it }, label = { Text("Logo URL (optional)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Country") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = lang, onValueChange = { lang = it }, label = { Text("Language") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                if (initial.id.isBlank()) {
                    OutlinedTextField(value = streamUrl, onValueChange = { streamUrl = it }, label = { Text("Initial Stream URL (.m3u8 / .mpd)") }, singleLine = true)
                    OutlinedTextField(value = sourceLabel, onValueChange = { sourceLabel = it }, label = { Text("Source Label") }, singleLine = true)
                    OutlinedTextField(value = referer, onValueChange = { referer = it }, label = { Text("Referer Header (optional)") }, singleLine = true)
                    OutlinedTextField(value = userAgent, onValueChange = { userAgent = it }, label = { Text("User-Agent (optional)") }, singleLine = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Publish to Users")
                    Switch(checked = publish, onCheckedChange = { publish = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, categoryId, logoUrl, country, lang, streamUrl, sourceLabel, referer, userAgent, publish) },
                enabled = name.isNotBlank()
            ) { Text("Save Channel") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceEditDialog(
    initial: CmsChannelSourceItem,
    onSave: (label: String, url: String, type: String, referer: String, ua: String, enabled: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf(initial.label) }
    var url by remember { mutableStateOf(initial.streamUrl) }
    var type by remember { mutableStateOf(initial.streamType) }
    var referer by remember { mutableStateOf(initial.referer) }
    var ua by remember { mutableStateOf(initial.userAgent) }
    var enabled by remember { mutableStateOf(initial.isEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Stream Source" else "Edit Stream Source") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Source Label") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Stream URL") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("HLS", "DASH", "MP4", "AUDIO_VIDEO").forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t, fontSize = 11.sp) })
                    }
                }
                OutlinedTextField(value = referer, onValueChange = { referer = it }, label = { Text("Referer Header (optional)") }, singleLine = true)
                OutlinedTextField(value = ua, onValueChange = { ua = it }, label = { Text("User-Agent (optional)") }, singleLine = true)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Source Enabled")
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(label, url, type, referer, ua, enabled) }, enabled = url.isNotBlank()) {
                Text("Save Source")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
