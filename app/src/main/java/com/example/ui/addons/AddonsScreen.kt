package com.example.ui.addons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.stremio.AddonManager
import com.example.data.stremio.model.StremioAddon
import com.example.data.stremio.model.StremioManifest
import com.example.ui.theme.BlackBackground
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddonsScreen(
    addonManager: AddonManager,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val installedAddons by addonManager.installedAddons.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }

    // Dialog state for URL submission
    var showUrlDialog by remember { mutableStateOf(false) }

    // Confirmation dialog state after manifest is inspected
    var inspectedManifest by remember { mutableStateOf<Pair<StremioManifest, String>?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = BlackBackground,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showUrlDialog = true },
                containerColor = Color.White,
                contentColor = Color.Black,
                modifier = Modifier.testTag("fab_add_custom_addon")
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Install Add-on from URL")
            }
        },
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("addons_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("addons_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column {
                    Text(
                        text = "Beyond Add-ons",
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Catalogs, metadata, streams, subtitles & community providers",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }

            // Tab Row (Installed vs Community Directory)
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = SurfaceCard,
                contentColor = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            text = "Installed (${installedAddons.size})",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        Text(
                            text = "Community Directory",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                // Installed Add-ons List with Reorder, Toggle, Refresh, and Delete
                if (installedAddons.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 60.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text("No add-ons installed. Tap + to install one.", color = TextSecondary)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(installedAddons, key = { it.id }) { addon ->
                            AddonItemCard(
                                addon = addon,
                                isInstalled = true,
                                onToggle = { addonManager.toggleAddon(addon.id) },
                                onUninstall = {
                                    addonManager.uninstallAddon(addon.id)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Uninstalled ${addon.name}")
                                    }
                                },
                                onRefresh = {
                                    scope.launch {
                                        val res = addonManager.refreshAddon(addon.id)
                                        if (res.isSuccess) {
                                            snackbarHostState.showSnackbar("Updated ${addon.name} manifest")
                                        } else {
                                            snackbarHostState.showSnackbar("Failed to update: ${res.exceptionOrNull()?.message}")
                                        }
                                    }
                                },
                                onMoveUp = { addonManager.moveAddon(addon.id, moveUp = true) },
                                onMoveDown = { addonManager.moveAddon(addon.id, moveUp = false) }
                            )
                        }
                    }
                }
            } else {
                // Community Directory List
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(addonManager.communityDirectory, key = { it.id }) { addon ->
                        val isAlreadyInstalled = installedAddons.any { it.id == addon.id && it.isEnabled }
                        AddonItemCard(
                            addon = addon,
                            isInstalled = isAlreadyInstalled,
                            onInstall = {
                                scope.launch {
                                    addonManager.installFromCommunity(addon)
                                    snackbarHostState.showSnackbar("Installed ${addon.name} to Beyond")
                                }
                            }
                        )
                    }
                }
            }
        }

        // 1. Submit Add-on URL Dialog
        if (showUrlDialog) {
            AddUrlInputDialog(
                onDismiss = { showUrlDialog = false },
                onInspect = { url ->
                    scope.launch {
                        val result = addonManager.inspectManifest(url)
                        if (result.isSuccess) {
                            val manifest = result.getOrThrow()
                            inspectedManifest = manifest to url
                            showUrlDialog = false
                        } else {
                            val error = result.exceptionOrNull()?.message ?: "Unknown retrieval error"
                            snackbarHostState.showSnackbar("Inspection Failed: $error")
                        }
                    }
                }
            )
        }

        // 2. Manifest Confirmation Dialog (displays real name, description, logo, capabilities)
        inspectedManifest?.let { (manifest, url) ->
            ManifestConfirmationDialog(
                manifest = manifest,
                manifestUrl = url,
                onDismiss = { inspectedManifest = null },
                onConfirmInstall = {
                    scope.launch {
                        val res = addonManager.installAddon(manifest, url)
                        if (res.isSuccess) {
                            snackbarHostState.showSnackbar("Successfully installed ${manifest.name}!")
                            inspectedManifest = null
                        } else {
                            snackbarHostState.showSnackbar("Installation error: ${res.exceptionOrNull()?.message}")
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun AddonItemCard(
    addon: StremioAddon,
    isInstalled: Boolean,
    onToggle: (() -> Unit)? = null,
    onUninstall: (() -> Unit)? = null,
    onInstall: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceCard)
            .padding(14.dp)
            .testTag("addon_card_${addon.id}")
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Logo or puzzle icon
                if (!addon.iconUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = addon.iconUrl,
                        contentDescription = addon.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2C2C2E)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_addons),
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = addon.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "v${addon.version}",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = addon.category,
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (isInstalled && onToggle != null) {
                    Switch(
                        checked = addon.isEnabled,
                        onCheckedChange = { onToggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Color(0xFF30D158),
                            checkedBorderColor = Color.Transparent,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                } else if (!isInstalled && onInstall != null) {
                    Button(
                        onClick = onInstall,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Install", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = addon.description,
                color = Color(0xFFD1D1D6),
                fontSize = 13.sp,
                lineHeight = 18.sp
            )

            // If there was an error connecting to this add-on
            if (addon.lastError != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x33FF453A))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = Color(0xFFFF453A),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = addon.lastError,
                        color = Color(0xFFFF453A),
                        fontSize = 11.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Capabilities Tags & Controls Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (addon.providesCatalog) AddonBadge(label = "Catalog")
                    if (addon.providesMeta) AddonBadge(label = "Metadata")
                    if (addon.providesStreams) AddonBadge(label = "Streams")
                    if (addon.providesSubtitles) AddonBadge(label = "Subtitles")
                    if (addon.manifest?.config?.isNotEmpty() == true) AddonBadge(label = "Configurable")
                }

                if (isInstalled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Reorder controls
                        if (onMoveUp != null) {
                            IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.ArrowUpward, "Move Up", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (onMoveDown != null) {
                            IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.ArrowDownward, "Move Down", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                            }
                        }
                        // Refresh manifest
                        if (onRefresh != null) {
                            IconButton(onClick = onRefresh, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Refresh, "Update Manifest", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                            }
                        }
                        // Delete
                        if (!addon.isBuiltin && onUninstall != null) {
                            IconButton(onClick = onUninstall, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.DeleteOutline, "Uninstall", tint = Color(0xFFFF453A), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddonBadge(label: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF2C2C2E))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = Color(0xFFE5E5EA),
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddUrlInputDialog(
    onDismiss: () -> Unit,
    onInspect: (String) -> Unit
) {
    var urlText by remember { mutableStateOf("") }
    var isValidating by remember { mutableStateOf(false) }

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurface)
            .padding(20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Install Beyond Add-on",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Enter an add-on manifest URL (https://... or stremio://...):",
                color = TextSecondary,
                fontSize = 12.5.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = urlText,
                onValueChange = { urlText = it },
                placeholder = { Text("https://.../manifest.json", color = Color(0xFF636366)) },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = SurfaceCard,
                    unfocusedContainerColor = SurfaceCard,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Quick preset chips
            Text(
                text = "Popular Add-on URLs:",
                color = TextSecondary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PresetChip(label = "Torrentio") {
                    urlText = "https://torrentio.strem.fun/manifest.json"
                }
                PresetChip(label = "Cyberflix") {
                    urlText = "https://cyberflix.elfhosted.com/manifest.json"
                }
                PresetChip(label = "TMDB") {
                    urlText = "https://tmdb-addon.elfhosted.com/manifest.json"
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Color.White)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (urlText.isNotBlank()) {
                            isValidating = true
                            onInspect(urlText.trim())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    enabled = urlText.isNotBlank() && !isValidating
                ) {
                    if (isValidating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.Black)
                    } else {
                        Text("Inspect & Verify", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManifestConfirmationDialog(
    manifest: StremioManifest,
    manifestUrl: String,
    onDismiss: () -> Unit,
    onConfirmInstall: () -> Unit
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurface)
            .padding(20.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!manifest.logo.isNullOrBlank()) {
                    AsyncImage(
                        model = manifest.logo,
                        contentDescription = manifest.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column {
                    Text(
                        text = manifest.name,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Version: ${manifest.version} · ID: ${manifest.id}",
                        color = TextSecondary,
                        fontSize = 11.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (!manifest.description.isNullOrBlank()) {
                Text(
                    text = manifest.description,
                    color = Color(0xFFD1D1D6),
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Manifest capabilities summary
            Text(
                text = "SUPPORTED CAPABILITIES:",
                color = Color(0xFF38BDF8),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Resources: ${manifest.resources.joinToString { it.name }}",
                color = Color.White,
                fontSize = 12.sp
            )
            Text(
                text = "Content Types: ${manifest.types.joinToString()}",
                color = Color.White,
                fontSize = 12.sp
            )
            if (manifest.catalogs.isNotEmpty()) {
                Text(
                    text = "Catalogs: ${manifest.catalogs.joinToString { it.name }}",
                    color = Color.White,
                    fontSize = 12.sp
                )
            }
            if (!manifest.idPrefixes.isNullOrEmpty()) {
                Text(
                    text = "ID Prefixes: ${manifest.idPrefixes.joinToString()}",
                    color = Color(0xFFA1A1A6),
                    fontSize = 12.sp
                )
            }
            if (manifest.behaviorHints?.configurationRequired == true) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Notice: This add-on requires user configuration",
                    color = Color(0xFFFFD60A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Color.White)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onConfirmInstall,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Confirm & Install", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF242429))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(text = label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
