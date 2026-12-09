package com.example.beyond.ui.admin.ai

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.beyond.ai.BeyondAiViewModel
import com.example.beyond.ai.CmsCategoryItem
import com.example.beyond.ai.CmsChannelItem
import com.example.beyond.ai.CmsChannelSourceItem
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import com.example.live.domain.usecases.ChannelCategoryGrouper
import com.example.live.ui.LiveViewModel

private fun formatOrdinalPosition(pos: Int): String {
    val safe = pos.coerceAtLeast(1)
    val mod100 = safe % 100
    val suffix = when {
        mod100 in 11..13 -> "th"
        safe % 10 == 1 -> "st"
        safe % 10 == 2 -> "nd"
        safe % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$safe$suffix"
}

@Composable
fun AdminChannelsCmsSection(
    aiViewModel: BeyondAiViewModel,
    liveViewModel: LiveViewModel? = null
) {
    val cs = MaterialTheme.colorScheme
    val workspace by aiViewModel.workspace.collectAsState()
    val cms = workspace.cmsBoard

    var showCategorizerPage by rememberSaveable { mutableStateOf(false) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var expandedChannelIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var directoryResults by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }

    var showCategoryDialog by remember { mutableStateOf<CmsCategoryItem?>(null) }
    var showChannelDialog by remember { mutableStateOf<CmsChannelItem?>(null) }
    var showAddSourceForChannelId by remember { mutableStateOf<Pair<String, CmsChannelSourceItem?>?>(null) }
    var showVersionsForChannel by remember { mutableStateOf<CmsChannelItem?>(null) }

    LaunchedEffect(Unit) {
        aiViewModel.loadWorkspace(force = false)
    }

    LaunchedEffect(searchQuery, liveViewModel, showCategorizerPage) {
        if (liveViewModel != null) {
            directoryResults = liveViewModel.searchAllDirectoryChannelsForAdmin(searchQuery, limit = 80)
        }
    }

    if (showCategorizerPage) {
        CategorizeChannelsFullPage(
            aiViewModel = aiViewModel,
            liveViewModel = liveViewModel,
            onBack = { showCategorizerPage = false }
        )
        return
    }

    val filteredCmsChannels = remember(cms.channels, selectedCategoryId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        cms.channels.filter { ch ->
            val catPass = when (selectedCategoryId) {
                null -> true
                "__uncategorized__" -> ch.categoryId.isNullOrBlank()
                else -> ch.categoryId == selectedCategoryId
            }
            val qPass = q.isBlank() ||
                ch.name.lowercase().contains(q) ||
                ch.channelKey.lowercase().contains(q)
            catPass && qPass
        }.sortedWith(compareBy<CmsChannelItem> { if (it.sortOrder > 0) it.sortOrder else Int.MAX_VALUE }.thenBy { it.name })
    }

    val cmsKeysAndNames = remember(cms.channels) {
        val keys = cms.channels.mapTo(HashSet()) { it.channelKey.lowercase() }
        val names = cms.channels.mapTo(HashSet()) { it.name.trim().lowercase() }
        keys to names
    }

    val extraDirectoryMatches = remember(directoryResults, cmsKeysAndNames, selectedCategoryId, searchQuery) {
        if (selectedCategoryId == "__uncategorized__") return@remember emptyList()
        val selectedCatName = cms.categories.firstOrNull { it.id == selectedCategoryId }?.name
        val (cmsKeys, cmsNames) = cmsKeysAndNames
        directoryResults.filter { dir ->
            if (dir.providerId == ChannelCategoryGrouper.CMS_PROVIDER_ID) return@filter false
            val normKey = ArabicSportsCatalog.normalizeChannelKey(dir.name, dir.tvgId).lowercase()
            if (normKey in cmsKeys || dir.name.trim().lowercase() in cmsNames) return@filter false
            if (selectedCatName != null) {
                ChannelCategoryGrouper.inferSimilarityCategory(
                    channelName = dir.name,
                    rawCategory = dir.category,
                    isArabic = dir.isArabic,
                    isSports = dir.isSports,
                    isFootball = dir.isFootball
                ).equals(selectedCatName, ignoreCase = true) || dir.category.equals(selectedCatName, ignoreCase = true)
            } else {
                true
            }
        }.take(if (searchQuery.isBlank()) 25 else 50)
    }

    val selectedCategory = remember(cms.categories, selectedCategoryId) {
        cms.categories.firstOrNull { it.id == selectedCategoryId }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_channels_cms_section"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Unique-Color "Activate Channels" Control Card
        item {
            val activeBg = if (cms.channelsMasterEnabled) Color(0xFF065F46) else Color(0xFF881337)
            val badgeAccent = if (cms.channelsMasterEnabled) Color(0xFF34D399) else Color(0xFFFB7185)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(activeBg)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = badgeAccent, modifier = Modifier.size(26.dp))
                        }
                        Column {
                            Text(
                                text = if (cms.channelsMasterEnabled) "Activate Channels · ON" else "Activate Channels · OFF",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp
                            )
                            Text(
                                text = if (cms.channelsMasterEnabled) {
                                    "All channels active for users"
                                } else {
                                    "Only channels you activate are visible"
                                },
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp
                            )
                        }
                    }
                    Switch(
                        checked = cms.channelsMasterEnabled,
                        enabled = !workspace.isBusy,
                        onCheckedChange = { next -> aiViewModel.setMasterChannelsEnabled(next, unpublishAll = false) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF064E3B),
                            checkedTrackColor = Color(0xFF6EE7B7),
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFF4C0519)
                        ),
                        modifier = Modifier.testTag("channels_cms_master_switch")
                    )
                }

                // Quick clean controls row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { aiViewModel.setAllChannelsActivation(enabled = false) },
                        enabled = !workspace.isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("channels_cms_unpublish_all_button")
                    ) {
                        Text("Deactivate All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { aiViewModel.runChannelMonitorNow(notifyAdmin = false) },
                        enabled = !workspace.isBusy,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("channels_cms_check_health_button")
                    ) {
                        Icon(Icons.Rounded.MonitorHeart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Health", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. Big Categorize Channels & Upload Channel Buttons
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showCategorizerPage = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF6366F1),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(54.dp)
                        .testTag("cms_open_categorizer_button")
                ) {
                    Icon(Icons.Rounded.Category, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Categorize Channels", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                }

                Button(
                    onClick = {
                        showChannelDialog = CmsChannelItem(
                            categoryId = selectedCategoryId?.takeIf { it != "__uncategorized__" }
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("cms_add_channel_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New Channel", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Status Feedback
        if (!workspace.statusMessage.isNullOrBlank()) {
            val isErr = workspace.isStatusError
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isErr) cs.errorContainer else Color(0xFF14532D).copy(alpha = 0.85f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = workspace.statusMessage.orEmpty(),
                        color = if (isErr) cs.onErrorContainer else Color(0xFFDCFCE7),
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Dismiss status",
                        tint = if (isErr) cs.onErrorContainer else Color(0xFFDCFCE7),
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { aiViewModel.clearStatusMessage() }
                    )
                }
            }
        }

        // 3. Category Quick Filter Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Categories (${cms.categories.size})", color = cs.primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    TextButton(
                        onClick = { showCategoryDialog = CmsCategoryItem() },
                        modifier = Modifier.testTag("cms_add_category_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Quick Add", fontSize = 12.sp)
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
                    FilterChip(
                        selected = selectedCategoryId == "__uncategorized__",
                        onClick = { selectedCategoryId = "__uncategorized__" },
                        label = { Text("Outside Categories", fontSize = 12.sp) }
                    )
                    cms.categories.sortedBy { it.displayOrder }.forEach { cat ->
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
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { showCategoryDialog = cat }
                                )
                            },
                            modifier = Modifier.testTag("cms_category_chip_${cat.slug}")
                        )
                    }
                }

                // Selective Category Activation Bar when a single category is picked
                if (selectedCategory != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (selectedCategory.imageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = selectedCategory.imageUrl,
                                    contentDescription = selectedCategory.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            Column {
                                Text(selectedCategory.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Order ${formatOrdinalPosition(selectedCategory.displayOrder.coerceAtLeast(1))}", color = cs.onSurfaceVariant, fontSize = 11.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (selectedCategory.isEnabled) "ON" else "OFF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Switch(
                                checked = selectedCategory.isEnabled,
                                onCheckedChange = { enabled ->
                                    aiViewModel.setCategoryAndChannelsActive(selectedCategory.id, enabled)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Unified Search Bar across ALL channels
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search any channel (e.g. beIN, MBC, SSC)...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("cms_channel_search_input")
            )
        }

        // Managed CMS Channel Cards
        if (filteredCmsChannels.isEmpty() && extraDirectoryMatches.isEmpty()) {
            item {
                Text(
                    text = "No matching channels. Tap 'Categorize Channels' or '+ New Channel' to organize or upload channels.",
                    color = cs.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.surfaceContainer)
                        .padding(16.dp)
                )
            }
        }

        items(filteredCmsChannels, key = { it.id }) { channel ->
            val catName = cms.categories.firstOrNull { it.id == channel.categoryId }?.name ?: "Outside Categories"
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
                onRemoveFromCategory = if (!channel.categoryId.isNullOrBlank()) {
                    { aiViewModel.removeChannelFromCategory(channel.id) }
                } else null,
                onDeleteChannel = { aiViewModel.deleteChannel(channel.id) },
                onShowVersions = { showVersionsForChannel = channel },
                onAddSource = { showAddSourceForChannelId = channel.id to null },
                onToggleSource = { srcId, en -> aiViewModel.toggleSource(srcId, en) },
                onTestSource = { src -> aiViewModel.testSource(src.id, src.streamUrl, src.referer, src.userAgent) },
                onEditSource = { src -> showAddSourceForChannelId = channel.id to src },
                onDeleteSource = { srcId -> aiViewModel.deleteSource(srcId) }
            )
        }

        // Existing Directory Channels (Selective Activation & URL/Referer Editing)
        if (extraDirectoryMatches.isNotEmpty()) {
            item {
                Text(
                    text = if (searchQuery.isBlank()) "Existing Directory Channels (${extraDirectoryMatches.size})" else "Directory Matches (${extraDirectoryMatches.size})",
                    color = cs.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(extraDirectoryMatches, key = { "dir_${it.id}" }) { dirCh ->
                val isCurrentlyLiveForUsers = cms.channelsMasterEnabled
                DirectoryChannelControlCard(
                    channel = dirCh,
                    isActiveForUsers = isCurrentlyLiveForUsers,
                    onActivateChannel = { activate ->
                        aiViewModel.setDirectoryChannelActivation(
                            channel = dirCh,
                            activate = activate,
                            targetCategoryId = selectedCategoryId?.takeIf { it != "__uncategorized__" }
                        )
                    },
                    onEditUrlAndSources = {
                        showChannelDialog = CmsChannelItem(
                            id = "",
                            channelKey = ArabicSportsCatalog.normalizeChannelKey(dirCh.name, dirCh.tvgId),
                            categoryId = selectedCategoryId?.takeIf { it != "__uncategorized__" },
                            name = dirCh.name,
                            logoUrl = dirCh.logoUrl.orEmpty(),
                            countryCode = dirCh.countryCode.orEmpty(),
                            language = dirCh.languageName ?: if (dirCh.isArabic) "Arabic" else "English",
                            isPublished = true,
                            sources = listOf(
                                CmsChannelSourceItem(
                                    label = dirCh.sourceRepo.ifBlank { "Primary Source" },
                                    streamUrl = dirCh.streamUrl,
                                    streamType = dirCh.streamFormat.ifBlank { "HLS" },
                                    referer = dirCh.referer.orEmpty(),
                                    userAgent = dirCh.userAgent.orEmpty(),
                                    isEnabled = true
                                )
                            )
                        )
                    }
                )
            }
        }
    }

    // Dialogs
    showCategoryDialog?.let { cat ->
        CategoryQuickEditDialog(
            initial = cat,
            onUploadImage = { uri, hint, onUrl -> aiViewModel.uploadCmsMedia(uri, "categories", hint, onUrl) },
            onSave = { name, order, enabled, imageUrl ->
                aiViewModel.saveCategory(cat.id, name, order, enabled, imageUrl) { showCategoryDialog = null }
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
        ChannelFullEditDialog(
            initial = ch,
            categories = cms.categories,
            onUploadLogo = { uri, hint, onUrl -> aiViewModel.uploadCmsMedia(uri, "channels", hint, onUrl) },
            onSave = { name, catId, logo, country, lang, pub, sortOrder, sourcesList ->
                aiViewModel.saveChannel(
                    id = ch.id,
                    name = name,
                    categoryId = catId,
                    logoUrl = logo,
                    countryCode = country,
                    language = lang,
                    isPublished = pub,
                    sortOrder = sortOrder,
                    sources = sourcesList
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorizeChannelsFullPage(
    aiViewModel: BeyondAiViewModel,
    liveViewModel: LiveViewModel?,
    onBack: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val workspace by aiViewModel.workspace.collectAsState()
    val cms = workspace.cmsBoard

    var editingCategoryId by rememberSaveable { mutableStateOf<String?>(cms.categories.firstOrNull()?.id) }
    var isCreatingNew by rememberSaveable { mutableStateOf(false) }

    val selectedCat = remember(cms.categories, editingCategoryId, isCreatingNew) {
        if (isCreatingNew) null else cms.categories.firstOrNull { it.id == editingCategoryId } ?: cms.categories.firstOrNull()
    }

    var catName by remember(selectedCat?.id, isCreatingNew) { mutableStateOf(if (isCreatingNew) "" else selectedCat?.name.orEmpty()) }
    var catOrder by remember(selectedCat?.id, isCreatingNew) {
        mutableIntStateOf(if (isCreatingNew) (cms.categories.size + 1).coerceAtLeast(1) else (selectedCat?.displayOrder ?: 1).coerceAtLeast(1))
    }
    var catImageUrl by remember(selectedCat?.id, isCreatingNew) { mutableStateOf(if (isCreatingNew) "" else selectedCat?.imageUrl.orEmpty()) }
    var catEnabled by remember(selectedCat?.id, isCreatingNew) { mutableStateOf(if (isCreatingNew) true else (selectedCat?.isEnabled != false)) }

    var channelSearchQuery by remember { mutableStateOf("") }
    var targetAddSlot by remember { mutableIntStateOf(0) } // 0 = End, else 1, 2, 3...
    var dirChannels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            aiViewModel.uploadCmsMedia(uri, folder = "categories", nameHint = catName.ifBlank { "category" }) { url ->
                catImageUrl = url
            }
        }
    }

    LaunchedEffect(channelSearchQuery, liveViewModel) {
        if (liveViewModel != null) {
            dirChannels = liveViewModel.searchAllDirectoryChannelsForAdmin(channelSearchQuery, limit = 80)
        }
    }

    BackHandler(onBack = onBack)

    val channelsInSelectedCategory = remember(cms.channels, selectedCat?.id) {
        if (selectedCat == null) emptyList()
        else cms.channels.filter { it.categoryId == selectedCat.id }
            .sortedWith(compareBy<CmsChannelItem> { if (it.sortOrder > 0) it.sortOrder else Int.MAX_VALUE }.thenBy { it.name })
    }

    val searchMatchesCms = remember(cms.channels, channelSearchQuery, selectedCat?.id) {
        val q = channelSearchQuery.trim().lowercase()
        cms.channels.filter { ch ->
            ch.categoryId != selectedCat?.id &&
                (q.isBlank() || ch.name.lowercase().contains(q) || ch.channelKey.lowercase().contains(q))
        }.take(25)
    }

    val searchMatchesDir = remember(dirChannels, cms.channels, channelSearchQuery) {
        val existingKeys = cms.channels.mapTo(HashSet()) { it.channelKey.lowercase() }
        val existingNames = cms.channels.mapTo(HashSet()) { it.name.trim().lowercase() }
        dirChannels.filter { d ->
            d.providerId != ChannelCategoryGrouper.CMS_PROVIDER_ID &&
                ArabicSportsCatalog.normalizeChannelKey(d.name, d.tvgId).lowercase() !in existingKeys &&
                d.name.trim().lowercase() !in existingNames
        }.take(30)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
            .testTag("cms_categorize_channels_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("Categorize Channels", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { aiViewModel.autoGroupSimilarChannels(dirChannels) },
                        enabled = !workspace.isBusy
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Auto-Group", fontSize = 11.5.sp)
                    }
                    Button(
                        onClick = { isCreatingNew = true },
                        modifier = Modifier.testTag("categorizer_new_category_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text("New", fontSize = 12.sp)
                    }
                }
            }
        }

        // Category Picture Cards Strip
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cms.categories.sortedBy { it.displayOrder }, key = { it.id }) { cat ->
                    val selected = !isCreatingNew && selectedCat?.id == cat.id
                    val count = cms.channels.count { it.categoryId == cat.id }
                    Column(
                        modifier = Modifier
                            .width(126.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) cs.primaryContainer else cs.surfaceContainer)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) cs.primary else Color.Transparent,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable {
                                isCreatingNew = false
                                editingCategoryId = cat.id
                            }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            if (cat.imageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = cat.imageUrl,
                                    contentDescription = cat.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(Icons.Rounded.Tv, contentDescription = null, tint = cs.primary, modifier = Modifier.size(28.dp))
                            }
                        }
                        Text(
                            text = cat.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatOrdinalPosition(cat.displayOrder.coerceAtLeast(1))} · $count ch",
                            color = cs.onSurfaceVariant,
                            fontSize = 10.5.sp
                        )
                    }
                }
            }
        }

        // Category Editor Form Card (Picture, Name, Display Order 1st/2nd/3rd, Save)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(cs.surfaceContainer)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isCreatingNew || selectedCat == null) "Create Category" else "Edit '${selectedCat.name}'",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )

                // Picture Upload Preview & Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (catImageUrl.isNotBlank()) {
                            AsyncImage(
                                model = catImageUrl,
                                contentDescription = catName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(30.dp))
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            enabled = !workspace.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("categorizer_upload_picture_button")
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (catImageUrl.isBlank()) "Upload Picture" else "Change Picture", fontWeight = FontWeight.Bold)
                        }
                        if (catImageUrl.isNotBlank()) {
                            Text("Uploaded & visible to all users", color = Color(0xFF4ADE80), fontSize = 11.sp)
                        }
                    }
                }

                OutlinedTextField(
                    value = catName,
                    onValueChange = { catName = it },
                    label = { Text("Category Name (e.g. beIN SPORTS)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("categorizer_name_input")
                )

                // Display Order 1st, 2nd, 3rd...
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Display Position", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                        Text("Shown ${formatOrdinalPosition(catOrder)} in Live TV", color = cs.primary, fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf(1, 2, 3, 4).forEach { pos ->
                            FilterChip(
                                selected = catOrder == pos,
                                onClick = { catOrder = pos },
                                label = { Text(formatOrdinalPosition(pos), fontSize = 11.5.sp) }
                            )
                        }
                        IconButton(onClick = { if (catOrder > 1) catOrder-- }) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move earlier")
                        }
                        IconButton(onClick = { catOrder++ }) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move later")
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Active & Visible to Users", fontWeight = FontWeight.Medium)
                    Switch(checked = catEnabled, onCheckedChange = { catEnabled = it })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isCreatingNew && selectedCat != null) {
                        OutlinedButton(
                            onClick = {
                                aiViewModel.deleteCategory(selectedCat.id)
                                isCreatingNew = false
                                editingCategoryId = null
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF87171)),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                    Button(
                        onClick = {
                            val targetId = if (isCreatingNew) "" else selectedCat?.id.orEmpty()
                            aiViewModel.saveCategory(
                                id = targetId,
                                name = catName,
                                displayOrder = catOrder,
                                isEnabled = catEnabled,
                                imageUrl = catImageUrl
                            ) {
                                isCreatingNew = false
                            }
                        },
                        enabled = catName.isNotBlank() && !workspace.isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("categorizer_save_category_button")
                    ) {
                        Text(if (isCreatingNew || selectedCat == null) "Save New Category" else "Save Changes", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Channels Currently Inside Selected Category
        if (!isCreatingNew && selectedCat != null) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Inside '${selectedCat.name}' (${channelsInSelectedCategory.size})",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                    TextButton(onClick = {
                        aiViewModel.setCategoryAndChannelsActive(selectedCat.id, !selectedCat.isEnabled)
                    }) {
                        Text(if (selectedCat.isEnabled) "Deactivate Category" else "Activate Category", fontSize = 12.sp)
                    }
                }
            }

            if (channelsInSelectedCategory.isEmpty()) {
                item {
                    Text(
                        text = "No channels in '${selectedCat.name}' yet. Search below and tap + on any channel to add it.",
                        color = cs.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceContainer)
                            .padding(14.dp)
                    )
                }
            } else {
                items(channelsInSelectedCategory, key = { "in_${it.id}" }) { ch ->
                    val idx = channelsInSelectedCategory.indexOfFirst { it.id == ch.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(cs.primaryContainer)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = formatOrdinalPosition(idx + 1),
                                color = cs.onPrimaryContainer,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.5.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ch.name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (ch.isPublished) "Published inside category" else "Unpublished (Hidden)", color = cs.onSurfaceVariant, fontSize = 11.sp)
                        }
                        if (idx > 0) {
                            IconButton(onClick = {
                                val ids = channelsInSelectedCategory.map { it.id }.toMutableList()
                                ids.removeAt(idx)
                                ids.add(idx - 1, ch.id)
                                aiViewModel.reorderCategoryChannels(selectedCat.id, ids)
                            }) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                            }
                        }
                        if (idx < channelsInSelectedCategory.lastIndex) {
                            IconButton(onClick = {
                                val ids = channelsInSelectedCategory.map { it.id }.toMutableList()
                                ids.removeAt(idx)
                                ids.add(idx + 1, ch.id)
                                aiViewModel.reorderCategoryChannels(selectedCat.id, ids)
                            }) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                        TextButton(onClick = { aiViewModel.removeChannelFromCategory(ch.id) }) {
                            Text("Remove", color = Color(0xFFF87171), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Search All Channels to Add (+)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Search All Channels to Add (+)",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    OutlinedTextField(
                        value = channelSearchQuery,
                        onValueChange = { channelSearchQuery = it },
                        placeholder = { Text("Search any channel name...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("categorizer_search_input")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Add at position:", fontSize = 12.sp, color = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
                        FilterChip(selected = targetAddSlot == 0, onClick = { targetAddSlot = 0 }, label = { Text("End") })
                        FilterChip(selected = targetAddSlot == 1, onClick = { targetAddSlot = 1 }, label = { Text("1st") })
                        FilterChip(selected = targetAddSlot == 2, onClick = { targetAddSlot = 2 }, label = { Text("2nd") })
                        FilterChip(selected = targetAddSlot == 3, onClick = { targetAddSlot = 3 }, label = { Text("3rd") })
                    }
                }
            }

            items(searchMatchesCms, key = { "add_cms_${it.id}" }) { ch ->
                val resolvedSlot = if (targetAddSlot > 0) targetAddSlot else (channelsInSelectedCategory.size + 1)
                AddChannelToCategoryRow(
                    name = ch.name,
                    subtitle = cms.categories.firstOrNull { it.id == ch.categoryId }?.name ?: "Outside Categories",
                    logoUrl = ch.logoUrl,
                    onAdd = {
                        aiViewModel.assignChannelToCategory(
                            categoryId = selectedCat.id,
                            cmsChannelId = ch.id,
                            sortOrder = resolvedSlot
                        )
                    }
                )
            }

            items(searchMatchesDir, key = { "add_dir_${it.id}" }) { dir ->
                val resolvedSlot = if (targetAddSlot > 0) targetAddSlot else (channelsInSelectedCategory.size + 1)
                AddChannelToCategoryRow(
                    name = dir.name,
                    subtitle = "${dir.category} · ${dir.sourceRepo}",
                    logoUrl = dir.logoUrl.orEmpty(),
                    onAdd = {
                        aiViewModel.assignChannelToCategory(
                            categoryId = selectedCat.id,
                            directoryChannel = dir,
                            sortOrder = resolvedSlot
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun AddChannelToCategoryRow(
    name: String,
    subtitle: String,
    logoUrl: String,
    onAdd: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
            )
        } else {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.LiveTv, contentDescription = null, tint = cs.primary, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = cs.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = onAdd,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(44.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add $name")
        }
    }
}

@Composable
private fun DirectoryChannelControlCard(
    channel: LiveChannel,
    isActiveForUsers: Boolean,
    onActivateChannel: (Boolean) -> Unit,
    onEditUrlAndSources: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(cs.surfaceContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!channel.logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = cs.primary)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(channel.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${channel.category} · ${channel.sourceRepo}", color = cs.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 1)
            }
            Switch(
                checked = isActiveForUsers,
                onCheckedChange = onActivateChannel
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEditUrlAndSources, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Edit URL & Referer", fontSize = 12.sp)
            }
            Button(
                onClick = { onActivateChannel(true) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Activate Channel", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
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
    onRemoveFromCategory: (() -> Unit)?,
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
            .clip(RoundedCornerShape(16.dp))
            .background(cs.surfaceContainer)
            .padding(14.dp)
            .testTag("cms_channel_card_${channel.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (channel.logoUrl.isNotBlank()) {
                AsyncImage(
                    model = channel.logoUrl,
                    contentDescription = channel.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                )
            }
            Column(modifier = Modifier.weight(1f).clickable { onToggleExpand() }) {
                Text(channel.name, color = cs.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(categoryName, color = cs.primary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    if (channel.sortOrder > 0) {
                        Text("#${channel.sortOrder}", color = cs.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Text(channel.healthStatus, color = healthColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
            Switch(
                checked = channel.isPublished,
                onCheckedChange = onTogglePublish,
                colors = SwitchDefaults.colors(
                    checkedBorderColor = Color.Transparent,
                    uncheckedBorderColor = Color.Transparent
                ),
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
                Text("Sources ($activeCount/${channel.sources.size})", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
            Row {
                if (onRemoveFromCategory != null) {
                    TextButton(onClick = onRemoveFromCategory) {
                        Text("Uncategorize", fontSize = 11.5.sp)
                    }
                }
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
                        .clip(RoundedCornerShape(12.dp))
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
                            if (src.referer.isNotBlank()) {
                                Text("Referer: ${src.referer}", color = cs.primary, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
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
                        TextButton(onClick = { onEditSource(src) }) { Text("Edit URL / Referer", fontSize = 11.5.sp) }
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
private fun CategoryQuickEditDialog(
    initial: CmsCategoryItem,
    onUploadImage: (Uri, String, (String) -> Unit) -> Unit,
    onSave: (name: String, order: Int, enabled: Boolean, imageUrl: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var orderText by remember { mutableStateOf(initial.displayOrder.coerceAtLeast(1).toString()) }
    var enabled by remember { mutableStateOf(initial.isEnabled) }
    var imageUrl by remember { mutableStateOf(initial.imageUrl) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onUploadImage(uri, name.ifBlank { "category" }) { imageUrl = it }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "New Channel Category" else "Edit Category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Category Name (e.g. beIN SPORTS)") }, singleLine = true)
                OutlinedTextField(value = orderText, onValueChange = { orderText = it.filter(Char::isDigit) }, label = { Text("Display Position (1st, 2nd, 3rd...)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
                        )
                    }
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (imageUrl.isBlank()) "Upload Picture" else "Change Picture")
                    }
                }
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
                Button(onClick = { onSave(name, orderText.toIntOrNull() ?: 1, enabled, imageUrl) }, enabled = name.isNotBlank()) {
                    Text("Save")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChannelFullEditDialog(
    initial: CmsChannelItem,
    categories: List<CmsCategoryItem>,
    onUploadLogo: (Uri, String, (String) -> Unit) -> Unit,
    onSave: (String, String?, String, String, String, Boolean, Int, List<CmsChannelSourceItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var logoUrl by remember { mutableStateOf(initial.logoUrl) }
    var country by remember { mutableStateOf(initial.countryCode) }
    var lang by remember { mutableStateOf(initial.language.ifBlank { "Arabic" }) }
    var publish by remember { mutableStateOf(initial.isPublished) }
    var sortOrderText by remember { mutableStateOf(initial.sortOrder.coerceAtLeast(1).toString()) }

    val draftSources = remember {
        mutableStateListOf<CmsChannelSourceItem>().apply {
            if (initial.sources.isNotEmpty()) addAll(initial.sources)
            else add(CmsChannelSourceItem(label = "Primary Source", streamUrl = "", isEnabled = true))
        }
    }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onUploadLogo(uri, name.ifBlank { "channel" }) { logoUrl = it }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Upload / Add Channel" else "Edit '${initial.name}'") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Channel Name") }, singleLine = true)
                Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = categoryId.isNullOrBlank(),
                        onClick = { categoryId = null },
                        label = { Text("Outside Categories", fontSize = 11.sp) }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = categoryId == cat.id,
                            onClick = { categoryId = cat.id },
                            label = { Text(cat.name, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = logoUrl, onValueChange = { logoUrl = it }, label = { Text("Picture URL") }, modifier = Modifier.weight(1f), singleLine = true)
                    IconButton(onClick = { logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Upload channel logo")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sortOrderText, onValueChange = { sortOrderText = it.filter(Char::isDigit) }, label = { Text("Order") }, modifier = Modifier.weight(0.7f), singleLine = true)
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Country") }, modifier = Modifier.weight(0.8f), singleLine = true)
                    OutlinedTextField(value = lang, onValueChange = { lang = it }, label = { Text("Language") }, modifier = Modifier.weight(1f), singleLine = true)
                }

                Text("Stream Sources & Referer", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                draftSources.forEachIndexed { idx, s ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Source ${idx + 1}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Switch(
                                checked = s.isEnabled,
                                onCheckedChange = { en -> draftSources[idx] = s.copy(isEnabled = en) }
                            )
                        }
                        OutlinedTextField(
                            value = s.label,
                            onValueChange = { draftSources[idx] = s.copy(label = it) },
                            label = { Text("Source Name") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = s.streamUrl,
                            onValueChange = { draftSources[idx] = s.copy(streamUrl = it) },
                            label = { Text("Stream URL (.m3u8 / .mpd)") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = s.referer,
                            onValueChange = { draftSources[idx] = s.copy(referer = it) },
                            label = { Text("Referer Link (optional)") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = s.userAgent,
                            onValueChange = { draftSources[idx] = s.copy(userAgent = it) },
                            label = { Text("User-Agent (optional)") },
                            singleLine = true
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        draftSources.add(CmsChannelSourceItem(label = "Backup Source ${draftSources.size + 1}", isEnabled = true))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Another Source")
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
                onClick = {
                    onSave(
                        name,
                        categoryId,
                        logoUrl,
                        country,
                        lang,
                        publish,
                        sortOrderText.toIntOrNull() ?: 1,
                        draftSources.toList()
                    )
                },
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
                OutlinedTextField(value = referer, onValueChange = { referer = it }, label = { Text("Referer Link (optional)") }, singleLine = true)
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
