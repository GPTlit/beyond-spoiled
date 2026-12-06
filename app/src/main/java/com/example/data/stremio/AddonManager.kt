package com.example.data.stremio

import com.example.data.local.AddonDao
import com.example.data.local.AddonEntity
import com.example.data.stremio.model.StremioAddon
import com.example.data.stremio.model.StremioManifest
import com.example.data.stremio.model.StremioResourceDefinition
import com.example.data.stremio.model.StremioResourceJsonAdapter
import com.example.data.stremio.transport.HttpAddonTransport
import com.example.data.stremio.transport.StremioTransport
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AddonManager(
    private val addonDao: AddonDao? = null,
    val transport: StremioTransport = HttpAddonTransport(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val moshi: Moshi = Moshi.Builder()
        .add(StremioResourceDefinition::class.java, StremioResourceJsonAdapter())
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val manifestAdapter = moshi.adapter(StremioManifest::class.java)

    val communityDirectory = listOf(
        StremioAddon(
            id = "community.webstreamr",
            name = "WebStreamr (Direct HTTP)",
            version = "1.0.0",
            description = "Direct HTTPS streaming links playable natively in ExoPlayer without needing a Debrid key or P2P torrenting.",
            manifestUrl = "https://webstreamr.hayd.uk/manifest.json",
            types = listOf("movie", "series"),
            providesCatalog = false,
            providesMeta = false,
            providesStreams = true,
            isEnabled = true,
            category = "Streams"
        ),
        StremioAddon(
            id = "community.torrentio",
            name = "Torrentio",
            version = "1.0.13",
            description = "Multi-source provider. Configure with RealDebrid, AllDebrid, TorBox, or Premiumize for instant direct playback in ExoPlayer.",
            manifestUrl = "https://torrentio.strem.fun/manifest.json",
            types = listOf("movie", "series", "anime"),
            providesCatalog = false,
            providesMeta = false,
            providesStreams = true,
            isEnabled = true,
            category = "Streams"
        ),
        StremioAddon(
            id = "community.cyberflix",
            name = "Cyberflix Catalog",
            version = "1.4.2",
            description = "Browse latest catalogs from Apple TV+, Netflix, HBO Max, Disney+, Hulu, and Paramount+.",
            manifestUrl = "https://cyberflix.elfhosted.com/manifest.json",
            types = listOf("movie", "series"),
            providesCatalog = true,
            providesMeta = true,
            providesStreams = false,
            isEnabled = true,
            category = "Catalogs"
        ),
        StremioAddon(
            id = "community.tmdb",
            name = "The Movie Database (TMDB)",
            version = "2.0.4",
            description = "Alternative high-accuracy metadata and collection provider for global cinema.",
            manifestUrl = "https://tmdb-addon.elfhosted.com/manifest.json",
            types = listOf("movie", "series"),
            providesCatalog = true,
            providesMeta = true,
            providesStreams = false,
            isEnabled = true,
            category = "Catalogs"
        )
    )

    private val defaultSeedAddons = listOf(
        Triple("Cinemeta", "https://v3-cinemeta.strem.io/manifest.json", "Official"),
        Triple("WebStreamr (Direct HTTP)", "https://webstreamr.hayd.uk/manifest.json", "Streams"),
        Triple("Torrentio", "https://torrentio.strem.fun/manifest.json", "Streams"),
        Triple("Cyberflix Catalog", "https://cyberflix.elfhosted.com/manifest.json", "Catalogs"),
        Triple("The Movie Database (TMDB)", "https://tmdb-addon.elfhosted.com/manifest.json", "Catalogs"),
        Triple("Beyond Anime", "https://anime-kitsu.strem.fun/manifest.json", "Anime"),
        Triple("OpenSubtitles v3", "https://opensubtitles-v3.strem.io/manifest.json", "Subtitles"),
        Triple("WatchHub", "https://watchhub.strem.io/manifest.json", "Official")
    )

    private val _inMemoryAddons = MutableStateFlow<List<StremioAddon>>(
        defaultSeedAddons.mapIndexed { idx, (name, url, cat) ->
            val isSub = name.contains("Subtitles", ignoreCase = true)
            val isStream = name.contains("WebStreamr", ignoreCase = true) || name.contains("Torrentio", ignoreCase = true)
            val isWatchHub = name.contains("WatchHub", ignoreCase = true)
            StremioAddon(
                id = "seed.${name.lowercase().replace(" ", ".")}",
                name = name,
                version = "1.0.0",
                description = "Official Beyond Addon",
                manifestUrl = url,
                types = listOf("movie", "series"),
                providesCatalog = !isSub && !isStream && !isWatchHub,
                providesMeta = !isSub && !isStream && !isWatchHub,
                providesStreams = isStream,
                providesSubtitles = isSub,
                isEnabled = !isWatchHub,
                isBuiltin = true,
                orderIndex = idx,
                category = cat
            )
        }
    )

    val installedAddons: StateFlow<List<StremioAddon>> = if (addonDao != null) {
        addonDao.getAllAddons()
            .catch { emit(emptyList()) }
            .map { entities ->
                entities.map { entityToModel(it) }
            }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    } else {
        _inMemoryAddons.asStateFlow()
    }

    private val initialSeedReady = CompletableDeferred<Unit>()

    init {
        if (addonDao != null) {
            scope.launch {
                try {
                    seedDefaultsIfEmpty()
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    // Ignore transient storage closure or startup seeding cancellation
                } finally {
                    initialSeedReady.complete(Unit)
                }
            }
        } else {
            initialSeedReady.complete(Unit)
        }
    }

    suspend fun awaitInitialSeed(timeoutMs: Long = 5000L) {
        withTimeoutOrNull(timeoutMs) {
            initialSeedReady.await()
        }
    }

    private suspend fun seedDefaultsIfEmpty() = coroutineScope {
        if (addonDao != null) {
            val count = addonDao.count()
            if (count == 0) {
                defaultSeedAddons.mapIndexed { index, (name, url, _) ->
                    async { seedSingleAddon(name, url, index) }
                }.awaitAll()
            } else {
                // Ensure stream add-ons (WebStreamr & Torrentio) are available on upgrades,
                // and disable WatchHub external link redirects if previously seeded.
                val existingAddons = addonDao.getAllAddonsSync()
                val upgradeJobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
                defaultSeedAddons.forEachIndexed { idx, (name, url, _) ->
                    val fallbackId = "seed.$name".lowercase().replace(" ", ".")
                    val keyword = name.substringBefore(" ").lowercase()
                    val existing = existingAddons.firstOrNull {
                        it.transportUrl.equals(url, ignoreCase = true) ||
                            it.id == fallbackId ||
                            it.name.contains(keyword, ignoreCase = true)
                    }
                    if (existing == null || !existing.lastError.isNullOrBlank()) {
                        upgradeJobs += async { seedSingleAddon(name, url, idx) }
                    }
                }
                upgradeJobs.awaitAll()
                listOf("com.stremio.watchhub", "seed.watchhub").forEach { whId ->
                    if (existingAddons.firstOrNull { it.id == whId }?.isEnabled == true) {
                        addonDao.setEnabled(whId, false)
                    }
                }
            }
        } else {
            // Memory-based fallback for tests
            val list = defaultSeedAddons.mapIndexed { idx, (name, url, cat) ->
                val isSub = name.contains("Subtitles", ignoreCase = true)
                val isStream = name.contains("WebStreamr", ignoreCase = true) || name.contains("Torrentio", ignoreCase = true)
                val isWatchHub = name.contains("WatchHub", ignoreCase = true)
                StremioAddon(
                    id = "seed.$name".lowercase().replace(" ", "."),
                    name = name,
                    version = "1.0.0",
                    description = "Official Beyond Addon",
                    manifestUrl = url,
                    types = listOf("movie", "series"),
                    providesCatalog = !isSub && !isStream && !isWatchHub,
                    providesMeta = !isSub && !isStream && !isWatchHub,
                    providesStreams = isStream,
                    providesSubtitles = isSub,
                    isEnabled = !isWatchHub,
                    isBuiltin = true,
                    orderIndex = idx,
                    category = cat
                )
            }
            _inMemoryAddons.value = list
        }
    }

    private suspend fun seedSingleAddon(name: String, url: String, index: Int) {
        val dao = addonDao ?: return
        val isWatchHub = name.contains("WatchHub", ignoreCase = true)
        val result = transport.fetchManifest(url)
        if (result.isSuccess) {
            val manifest = result.getOrThrow()
            val json = manifestAdapter.toJson(manifest)
            val entity = AddonEntity(
                id = manifest.id,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                logo = manifest.logo,
                transportUrl = url,
                manifestJson = json,
                isEnabled = !isWatchHub,
                orderIndex = index,
                installedAt = System.currentTimeMillis()
            )
            dao.insertOrUpdate(entity)
        } else {
            val isSub = name.contains("Subtitles", ignoreCase = true)
            val isStream = name.contains("WebStreamr", ignoreCase = true) || name.contains("Torrentio", ignoreCase = true)
            val fallbackResources = when {
                isSub -> listOf(StremioResourceDefinition("subtitles"))
                isStream -> listOf(StremioResourceDefinition("stream"))
                else -> listOf(StremioResourceDefinition("catalog"), StremioResourceDefinition("meta"))
            }
            val fallback = StremioManifest(
                id = "seed.$name".lowercase().replace(" ", "."),
                name = name,
                version = "1.0.0",
                description = "Official Beyond Add-on",
                types = listOf("movie", "series"),
                resources = fallbackResources
            )
            val entity = AddonEntity(
                id = fallback.id,
                name = name,
                version = "1.0.0",
                description = "Official Beyond Add-on",
                logo = null,
                transportUrl = url,
                manifestJson = manifestAdapter.toJson(fallback),
                isEnabled = !isWatchHub,
                orderIndex = index,
                installedAt = System.currentTimeMillis(),
                lastError = result.exceptionOrNull()?.message
            )
            dao.insertOrUpdate(entity)
        }
    }

    private fun entityToModel(entity: AddonEntity): StremioAddon {
        val manifest = try {
            manifestAdapter.fromJson(entity.manifestJson)
        } catch (e: Exception) {
            null
        }

        val hasCatalog = manifest?.catalogs?.isNotEmpty() == true
        val hasMeta = manifest?.resources?.any { it.name.equals("meta", ignoreCase = true) } == true
        val hasStreams = manifest?.resources?.any { it.name.equals("stream", ignoreCase = true) } == true
        val hasSubtitles = manifest?.resources?.any { it.name.equals("subtitles", ignoreCase = true) } == true

        val normalizedName = entity.name
            .replace("Anime Kitsu", "Beyond Anime", ignoreCase = true)
            .replace("Kitsu", "Beyond", ignoreCase = true)

        return StremioAddon(
            id = entity.id,
            name = normalizedName,
            version = entity.version,
            description = entity.description ?: manifest?.description ?: "",
            manifestUrl = entity.transportUrl,
            iconUrl = entity.logo ?: manifest?.logo,
            types = manifest?.types?.ifEmpty { listOf("movie", "series") } ?: listOf("movie", "series"),
            providesCatalog = hasCatalog,
            providesMeta = hasMeta,
            providesStreams = hasStreams,
            providesSubtitles = hasSubtitles,
            isEnabled = entity.isEnabled,
            isBuiltin = entity.id.startsWith("community.cinemeta") || entity.id.startsWith("community.watchhub"),
            orderIndex = entity.orderIndex,
            category = if (hasStreams) "Streams" else if (hasCatalog) "Catalog" else "Metadata",
            manifest = manifest,
            lastError = entity.lastError,
            lastSyncedAt = entity.lastSyncedAt
        )
    }

    suspend fun inspectManifest(rawUrl: String): Result<StremioManifest> {
        val normalized = transport.normalizeManifestUrl(rawUrl)
        return transport.fetchManifest(normalized)
    }

    suspend fun installAddon(manifest: StremioManifest, manifestUrl: String): Result<StremioAddon> = withContext(Dispatchers.IO) {
        val normalizedUrl = transport.normalizeManifestUrl(manifestUrl)
        val json = manifestAdapter.toJson(manifest)

        val nextOrder = (installedAddons.value.maxOfOrNull { it.orderIndex } ?: 0) + 1

        val entity = AddonEntity(
            id = manifest.id,
            name = manifest.name,
            version = manifest.version,
            description = manifest.description,
            logo = manifest.logo,
            transportUrl = normalizedUrl,
            manifestJson = json,
            isEnabled = true,
            orderIndex = nextOrder,
            installedAt = System.currentTimeMillis(),
            lastSyncedAt = System.currentTimeMillis()
        )

        if (addonDao != null) {
            addonDao.insertOrUpdate(entity)
        } else {
            val model = entityToModel(entity)
            _inMemoryAddons.value = _inMemoryAddons.value.filter { it.id != model.id } + model
        }

        Result.success(entityToModel(entity))
    }

    suspend fun installFromUrl(manifestUrl: String): Result<StremioAddon> {
        val manifestResult = inspectManifest(manifestUrl)
        if (manifestResult.isFailure) {
            return Result.failure(manifestResult.exceptionOrNull() ?: Exception("Failed to retrieve manifest"))
        }
        val manifest = manifestResult.getOrThrow()
        return installAddon(manifest, manifestUrl)
    }

    suspend fun installFromCommunity(addon: StremioAddon) {
        val result = inspectManifest(addon.manifestUrl)
        if (result.isSuccess) {
            installAddon(result.getOrThrow(), addon.manifestUrl)
        } else {
            // Fallback manifest if network temporarily fails
            val fallback = StremioManifest(
                id = addon.id,
                name = addon.name,
                version = addon.version,
                description = addon.description,
                types = addon.types,
                resources = listOf(StremioResourceDefinition("stream")),
                catalogs = emptyList()
            )
            installAddon(fallback, addon.manifestUrl)
        }
    }

    fun toggleAddon(addonId: String) {
        if (addonDao != null) {
            scope.launch {
                val addon = addonDao.getAddon(addonId)
                if (addon != null) {
                    addonDao.setEnabled(addonId, !addon.isEnabled)
                }
            }
        } else {
            _inMemoryAddons.value = _inMemoryAddons.value.map {
                if (it.id == addonId) it.copy(isEnabled = !it.isEnabled) else it
            }
        }
    }

    fun uninstallAddon(addonId: String) {
        if (addonDao != null) {
            scope.launch {
                addonDao.deleteAddon(addonId)
            }
        } else {
            _inMemoryAddons.value = _inMemoryAddons.value.filter { it.id != addonId }
        }
    }

    fun moveAddon(addonId: String, moveUp: Boolean) {
        scope.launch {
            val list = installedAddons.value
            val index = list.indexOfFirst { it.id == addonId }
            if (index == -1) return@launch
            val targetIndex = if (moveUp) index - 1 else index + 1
            if (targetIndex !in list.indices) return@launch

            val current = list[index]
            val other = list[targetIndex]

            if (addonDao != null) {
                addonDao.updateOrder(current.id, other.orderIndex)
                addonDao.updateOrder(other.id, current.orderIndex)
            } else {
                val mutable = list.toMutableList()
                mutable[index] = other
                mutable[targetIndex] = current
                _inMemoryAddons.value = mutable
            }
        }
    }

    suspend fun refreshAddon(addonId: String): Result<StremioAddon> = withContext(Dispatchers.IO) {
        val addon = installedAddons.value.firstOrNull { it.id == addonId }
            ?: return@withContext Result.failure(Exception("Add-on not found"))

        val result = transport.fetchManifest(addon.manifestUrl)
        if (result.isSuccess) {
            val manifest = result.getOrThrow()
            val json = manifestAdapter.toJson(manifest)
            val updatedEntity = AddonEntity(
                id = manifest.id,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                logo = manifest.logo,
                transportUrl = addon.manifestUrl,
                manifestJson = json,
                isEnabled = addon.isEnabled,
                orderIndex = addon.orderIndex,
                lastSyncedAt = System.currentTimeMillis(),
                lastError = null
            )
            addonDao?.insertOrUpdate(updatedEntity)
            Result.success(entityToModel(updatedEntity))
        } else {
            val err = result.exceptionOrNull()?.message ?: "Sync error"
            addonDao?.updateSyncStatus(addonId, System.currentTimeMillis(), err)
            Result.failure(Exception(err))
        }
    }

    fun getActiveStreamProviders(): List<StremioAddon> {
        return installedAddons.value.filter { it.isEnabled && it.providesStreams }
    }

    fun getActiveCatalogProviders(): List<StremioAddon> {
        return installedAddons.value.filter { it.isEnabled && it.providesCatalog }
    }

    fun getActiveMetaProviders(): List<StremioAddon> {
        return installedAddons.value.filter { it.isEnabled && it.providesMeta }
    }

    fun getActiveSubtitleProviders(): List<StremioAddon> {
        return installedAddons.value.filter { it.isEnabled && it.providesSubtitles }
    }

    suspend fun awaitStreamProvidersFor(type: String, id: String): List<StremioAddon> {
        awaitInitialSeed(3000L)
        val current = installedAddons.value.ifEmpty {
            addonDao?.getAllAddonsSync()?.map { entityToModel(it) } ?: emptyList()
        }
        return current.filter { addon ->
            addon.isEnabled && (addon.manifest?.supportsResource("stream", type, id) ?: addon.providesStreams)
        }
    }

    fun getStreamProvidersFor(type: String, id: String): List<StremioAddon> {
        return installedAddons.value.filter { addon ->
            addon.isEnabled && (addon.manifest?.supportsResource("stream", type, id) ?: addon.providesStreams)
        }
    }

    fun getMetaProvidersFor(type: String, id: String): List<StremioAddon> {
        return installedAddons.value.filter { addon ->
            addon.isEnabled && (addon.manifest?.supportsResource("meta", type, id) ?: addon.providesMeta)
        }
    }

    fun getSubtitleProvidersFor(type: String, id: String): List<StremioAddon> {
        return installedAddons.value.filter { addon ->
            addon.isEnabled && (addon.manifest?.supportsResource("subtitles", type, id) ?: addon.providesSubtitles)
        }
    }

    fun exportAdminConfigs(): List<com.example.beyond.business.AdminAddonConfig> {
        return installedAddons.value.map { addon ->
            com.example.beyond.business.AdminAddonConfig(
                id = addon.id,
                name = addon.name,
                manifestUrl = addon.manifestUrl,
                category = addon.category,
                isEnabled = addon.isEnabled
            )
        }
    }

    suspend fun syncFromAdminConfig(configs: List<com.example.beyond.business.AdminAddonConfig>) {
        if (configs.isEmpty()) return
        val current = installedAddons.value
        configs.forEach { cfg ->
            val existing = current.firstOrNull {
                it.id.equals(cfg.id, ignoreCase = true) ||
                    it.manifestUrl.equals(cfg.manifestUrl, ignoreCase = true)
            }
            if (existing == null && cfg.manifestUrl.isNotBlank()) {
                val res = installFromUrl(cfg.manifestUrl)
                val installed = res.getOrNull()
                if (installed != null && !cfg.isEnabled) {
                    if (addonDao != null) addonDao.setEnabled(installed.id, false)
                    else toggleAddon(installed.id)
                }
            } else if (existing != null && existing.isEnabled != cfg.isEnabled) {
                if (addonDao != null) {
                    addonDao.setEnabled(existing.id, cfg.isEnabled)
                } else {
                    toggleAddon(existing.id)
                }
            }
        }
    }
}
