package com.example.live.data.repositories

import android.content.Context
import android.net.Uri
import com.example.BeyondApplication
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.api.ExtendedLiveSportsProvider
import com.example.live.data.api.GitHubIptvDiscoveryService
import com.example.live.data.api.ImportedPriorityChannelsProvider
import com.example.live.data.api.PublicIptvOrgProvider
import com.example.live.data.api.StreamValidationResult
import com.example.live.data.api.StreamValidationService
import com.example.live.data.api.SupabaseChannelSearchResult
import com.example.live.data.api.SupabaseDirectoryStats
import com.example.live.data.api.SupabaseRestClient
import com.example.live.data.api.XtreamApiService
import com.example.live.data.database.ChannelMappingDao
import com.example.live.data.database.ChannelMappingEntity
import com.example.live.data.database.ChannelSourceDao
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.EpgProgrammeDao
import com.example.live.data.database.LiveChannelDao
import com.example.live.data.database.LiveChannelEntity
import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.LiveDatabase
import com.example.live.data.database.LiveProviderDao
import com.example.live.data.database.LiveProviderEntity
import com.example.live.data.database.RepoSyncDiagnosticDao
import com.example.live.data.database.RepoSyncDiagnosticEntity
import com.example.live.data.database.UnifiedChannelDao
import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.database.XtreamCredentials
import com.example.live.data.models.ChannelMapping
import com.example.live.data.models.CompetitionCategory
import com.example.live.data.models.LiveChannel
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.data.models.LiveProvider
import com.example.live.data.models.ProviderType
import com.example.live.data.models.RepoSyncDiagnostic
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

class IptvRepository(
    private val context: Context,
    private val providerDao: LiveProviderDao,
    private val channelDao: LiveChannelDao,
    private val mappingDao: ChannelMappingDao,
    val credentialVault: LiveCredentialVault,
    private val unifiedChannelDao: UnifiedChannelDao = LiveDatabase.getInstance(context).unifiedChannelDao(),
    private val channelSourceDao: ChannelSourceDao = LiveDatabase.getInstance(context).channelSourceDao(),
    private val diagnosticDao: RepoSyncDiagnosticDao = LiveDatabase.getInstance(context).repoSyncDiagnosticDao(),
    private val xtreamApiService: XtreamApiService = XtreamApiService(),
    private val publicIptvOrgProvider: PublicIptvOrgProvider = PublicIptvOrgProvider(),
    private val githubDiscoveryService: GitHubIptvDiscoveryService = GitHubIptvDiscoveryService(),
    private val streamValidationService: StreamValidationService = StreamValidationService(),
    private val supabaseClient: SupabaseRestClient = SupabaseRestClient(credentialVault),
    private val epgDao: EpgProgrammeDao = LiveDatabase.getInstance(context).epgProgrammeDao(),
    private val httpClient: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 15L,
        readTimeoutSec = 35L
    )
) {
    companion object {
        private const val DEPRECATED_GIST_PROVIDER_ID = "prov_featured_bein_gist"
        private const val MAX_LOCAL_PRIORITY_CHANNELS = 450
        private const val LOCAL_CATALOG_VERSION = 2
    }

    private val _directoryStats = MutableStateFlow<SupabaseDirectoryStats?>(null)
    val directoryStats: StateFlow<SupabaseDirectoryStats?> = _directoryStats.asStateFlow()

    private val _serverEpgMap = MutableStateFlow<Map<String, NowNextEpg>>(emptyMap())
    val serverEpgMap: StateFlow<Map<String, NowNextEpg>> = _serverEpgMap.asStateFlow()

    fun isSupabaseHybridActive(): Boolean = supabaseClient.isConfigured()

    val providers: Flow<List<LiveProvider>> = providerDao.observeProviders()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val activeChannels: Flow<List<LiveChannel>> = channelDao.observeActiveChannels()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val mappings: Flow<List<ChannelMapping>> = mappingDao.observeMappings()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    val playbackPreferences: Flow<LivePlaybackPreferences> = credentialVault.playbackPreferences

    val unifiedChannels: Flow<List<UnifiedChannelEntity>> = unifiedChannelDao.observeUnifiedChannels()

    val channelSources: Flow<List<ChannelSourceEntity>> = channelSourceDao.observeAllSources()

    val repoDiagnostics: Flow<List<RepoSyncDiagnostic>> = diagnosticDao.observeDiagnostics()
        .map { list -> list.map { it.toDomain() } }
        .flowOn(Dispatchers.Default)

    suspend fun purgeDeprecatedGistData() = withContext(Dispatchers.IO) {
        channelDao.deleteChannelsForProvider(DEPRECATED_GIST_PROVIDER_ID)
        providerDao.deleteProvider(DEPRECATED_GIST_PROVIDER_ID)
        credentialVault.deleteProviderSecrets(DEPRECATED_GIST_PROVIDER_ID)
        channelSourceDao.deleteSourcesByRepo("featured_bein_gist")
    }

    suspend fun addRemoteM3uProvider(
        name: String,
        url: String,
        customHeaders: Map<String, String> = emptyMap()
    ): Result<Int> = withContext(Dispatchers.IO) {
        val providerId = "prov_m3u_${UUID.randomUUID().toString().take(8)}"
        val trimmedUrl = url.trim()
        val providerEntity = LiveProviderEntity(
            id = providerId,
            name = name.trim().ifBlank { "M3U Playlist" },
            type = ProviderType.M3U_URL.name,
            url = trimmedUrl,
            isEnabled = true
        )
        if (customHeaders.isNotEmpty()) {
            credentialVault.saveProviderHeaders(providerId, customHeaders)
        }
        providerDao.upsertProvider(providerEntity)
        refreshProvider(providerId)
    }

    suspend fun importLocalM3uPlaylist(
        name: String,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val providerId = "prov_local_${UUID.randomUUID().toString().take(8)}"
            val sourceLabel = name.trim().ifBlank { "Local M3U" }
            val parsed = context.contentResolver.openInputStream(uri)?.use { stream ->
                M3uParser.parse(stream, providerId, sourceRepo = sourceLabel)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file"))

            if (parsed.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No valid channel streams found in M3U file"))
            }

            providerDao.upsertProvider(
                LiveProviderEntity(
                    id = providerId,
                    name = sourceLabel,
                    type = ProviderType.M3U_LOCAL.name,
                    url = uri.toString(),
                    isEnabled = true,
                    channelCount = parsed.size,
                    lastRefreshedMs = System.currentTimeMillis()
                )
            )
            parsed.map { it.toEntity() }.chunked(500).forEach { chunk ->
                channelDao.insertChannels(chunk)
            }
            syncSourcesForChannels(sourceLabel, parsed)
            Result.success(parsed.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addXtreamProvider(
        name: String,
        serverUrl: String,
        username: String,
        password: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        val providerId = "prov_xt_${UUID.randomUUID().toString().take(8)}"
        credentialVault.saveXtreamCredentials(
            providerId = providerId,
            credentials = XtreamCredentials(serverUrl.trim(), username.trim(), password)
        )
        providerDao.upsertProvider(
            LiveProviderEntity(
                id = providerId,
                name = name.trim().ifBlank { "Xtream IPTV" },
                type = ProviderType.XTREAM.name,
                url = serverUrl.trim(),
                isEnabled = true
            )
        )
        refreshProvider(providerId)
    }

    suspend fun addManualChannel(
        channelName: String,
        streamUrl: String,
        logoUrl: String? = null,
        category: String = "Sports",
        userAgent: String? = null,
        referer: String? = null,
        customHeaders: Map<String, String> = emptyMap()
    ): Result<LiveChannel> = withContext(Dispatchers.IO) {
        val manualProviderId = "prov_manual_local"
        val existingManual = providerDao.getProvider(manualProviderId)
        if (existingManual == null) {
            providerDao.upsertProvider(
                LiveProviderEntity(
                    id = manualProviderId,
                    name = "Manual Channels",
                    type = ProviderType.MANUAL.name,
                    url = "",
                    isEnabled = true,
                    lastRefreshedMs = System.currentTimeMillis()
                )
            )
        }

        val cleanUrl = streamUrl.trim()
        val cleanName = channelName.trim()
        if (cleanName.isBlank() || cleanUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Channel name and stream URL are required"))
        }

        val (streamFormat, playbackStatus) = ArabicSportsCatalog.classifyStreamUrl(cleanUrl)
        val isSports = M3uParser.looksLikeSports(category, cleanName)
        val isFootball = M3uParser.looksLikeFootball(category, cleanName)
        val countryCode = ArabicSportsCatalog.normalizeCountryCode(null, null, category, cleanName)
        val isArabic = ArabicSportsCatalog.detectIsArabic(cleanName, null, null, countryCode, category, null)
        val langCode = if (isArabic) "ara" else null

        val channel = LiveChannel(
            id = "ch_manual_${UUID.randomUUID().toString().take(10)}",
            providerId = manualProviderId,
            name = cleanName,
            originalName = cleanName.takeIf { ArabicSportsCatalog.containsArabicScript(it) },
            logoUrl = logoUrl?.trim()?.takeIf { it.isNotBlank() },
            streamUrl = cleanUrl,
            category = category.trim().ifBlank { "General" },
            countryCode = countryCode,
            countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
            languageCode = langCode,
            languageName = ArabicSportsCatalog.languageDisplayName(langCode),
            streamFormat = streamFormat,
            sourceRepo = "Manual",
            playbackStatus = playbackStatus,
            isArabic = isArabic,
            isSports = isSports || category.equals("Sports", ignoreCase = true) || category.equals("Football", ignoreCase = true),
            isFootball = isFootball || category.equals("Football", ignoreCase = true),
            userAgent = userAgent?.trim()?.takeIf { it.isNotBlank() },
            referer = referer?.trim()?.takeIf { it.isNotBlank() },
            headers = customHeaders
        )
        channelDao.upsertChannel(channel.toEntity())
        syncSourcesForChannels("Manual", listOf(channel))
        val total = channelDao.getChannelsForProvider(manualProviderId).size
        providerDao.upsertProvider(
            LiveProviderEntity(
                id = manualProviderId,
                name = "Manual Channels",
                type = ProviderType.MANUAL.name,
                url = "",
                isEnabled = existingManual?.isEnabled ?: true,
                channelCount = total,
                lastRefreshedMs = System.currentTimeMillis()
            )
        )
        Result.success(channel)
    }

    suspend fun refreshProvider(providerId: String): Result<Int> = withContext(Dispatchers.IO) {
        val provider = providerDao.getProvider(providerId)
            ?: return@withContext Result.failure(IllegalStateException("Provider not found"))

        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }

        return@withContext when (runCatching { ProviderType.valueOf(provider.type) }.getOrNull()) {
            ProviderType.M3U_URL -> {
                if (provider.id == GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID) {
                    return@withContext syncCuratedArabicAndSportsRepos(forceRefresh = true)
                }
                try {
                    val headers = credentialVault.getProviderHeaders(providerId)
                    val reqBuilder = Request.Builder()
                        .url(provider.url)
                        .header("User-Agent", headers["User-Agent"] ?: LivePlaybackPreferences.DEFAULT_LIVE_USER_AGENT)
                    headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
                        .forEach { (k, v) -> reqBuilder.header(k, v) }

                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val err = "HTTP ${resp.code}"
                            providerDao.upsertProvider(provider.copy(lastError = err))
                            return@withContext Result.failure(IllegalStateException(err))
                        }
                        val bodyStream = resp.body?.byteStream()
                            ?: return@withContext Result.failure(IllegalStateException("Empty M3U response"))
                        val parsed = M3uParser.parse(bodyStream, providerId, sourceRepo = provider.name)
                        saveParsedChannelsPreservingUserState(provider, parsed, favoriteIds, historyMap)
                        syncSourcesForChannels(provider.name, parsed)
                        Result.success(parsed.size)
                    }
                } catch (e: Exception) {
                    providerDao.upsertProvider(provider.copy(lastError = e.message ?: "Refresh failed"))
                    Result.failure(e)
                }
            }
            ProviderType.XTREAM -> {
                val creds = credentialVault.getXtreamCredentials(providerId)
                    ?: return@withContext Result.failure(IllegalStateException("Missing encrypted Xtream credentials"))
                val format = credentialVault.playbackPreferences.first().xtreamStreamFormat
                val res = xtreamApiService.fetchLiveChannels(providerId, creds, format)
                if (res.isSuccess) {
                    val channels = res.getOrDefault(emptyList())
                    saveParsedChannelsPreservingUserState(provider, channels, favoriteIds, historyMap)
                    syncSourcesForChannels("Xtream", channels)
                    Result.success(channels.size)
                } else {
                    val msg = res.exceptionOrNull()?.message ?: "Xtream sync failed"
                    providerDao.upsertProvider(provider.copy(lastError = msg))
                    Result.failure(res.exceptionOrNull() ?: IllegalStateException(msg))
                }
            }
            ProviderType.PUBLIC_API -> {
                if (supabaseClient.isConfigured()) {
                    return@withContext syncSupabasePriorityChannels(forceRefresh = true)
                }
                val res = publicIptvOrgProvider.fetchPublicChannels()
                if (res.isSuccess) {
                    val allPublic = res.getOrDefault(emptyList())
                    saveParsedChannelsPreservingUserState(provider, allPublic, favoriteIds, historyMap)
                    syncSourcesForChannels(GitHubIptvDiscoveryService.REPO_IPTV_ORG, allPublic.take(1_500))
                    Result.success(allPublic.size)
                } else {
                    val msg = res.exceptionOrNull()?.message ?: "Public IPTV sync failed"
                    providerDao.upsertProvider(provider.copy(lastError = msg))
                    Result.failure(res.exceptionOrNull() ?: IllegalStateException(msg))
                }
            }
            ProviderType.M3U_LOCAL, ProviderType.MANUAL, null -> {
                val count = channelDao.getChannelsForProvider(providerId).size
                providerDao.upsertProvider(
                    provider.copy(channelCount = count, lastRefreshedMs = System.currentTimeMillis(), lastError = null)
                )
                Result.success(count)
            }
        }
    }

    suspend fun syncSupabasePriorityChannels(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }
        val providerId = SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_ID
        val existing = providerDao.getProvider(providerId)
        val freshEnough = !forceRefresh && existing != null && existing.channelCount > 0 &&
            (System.currentTimeMillis() - existing.lastRefreshedMs) < 3 * 60 * 60_000L
        if (freshEnough) {
            refreshDirectoryStats()
            return@withContext Result.success(existing!!.channelCount)
        }

        val res = supabaseClient.fetchPriorityChannels(limit = MAX_LOCAL_PRIORITY_CHANNELS)
        if (res.isFailure) {
            return@withContext Result.failure(res.exceptionOrNull() ?: IllegalStateException("Supabase priority sync failed"))
        }
        val payload = res.getOrThrow()
        val priorityChannels = payload.channels.map { it.channel }

        // Remove legacy bloated local public dumps so device storage & memory remain cool
        channelDao.deleteChannelsForProvider(PublicIptvOrgProvider.PUBLIC_PROVIDER_ID)
        providerDao.deleteProvider(PublicIptvOrgProvider.PUBLIC_PROVIDER_ID)
        channelDao.deleteChannelsForProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
        providerDao.deleteProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)

        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
        val providerEntity = LiveProviderEntity(
            id = providerId,
            name = SupabaseRestClient.SUPABASE_PRIORITY_PROVIDER_NAME,
            type = ProviderType.PUBLIC_API.name,
            url = credentialVault.getSupabaseConfig().baseUrl,
            isEnabled = existing?.isEnabled ?: true
        )
        saveParsedChannelsPreservingUserState(providerEntity, priorityChannels, favoriteIds, historyMap)
        syncSourcesForChannels("Supabase Priority", priorityChannels)

        // Persist server-processed Now/Next EPG metadata cleanly without XMLTV scraping on phone
        val epgEntities = payload.channels.flatMap { item ->
            listOfNotNull(item.nowNextEpg?.nowPlaying, item.nowNextEpg?.nextUp)
        }
        if (epgEntities.isNotEmpty()) {
            epgDao.clearAll()
            epgDao.insertAll(epgEntities)
        }
        val serverEpg = buildMap {
            payload.channels.forEach { item ->
                item.nowNextEpg?.let { put(item.channel.id, it) }
            }
        }
        if (serverEpg.isNotEmpty()) {
            _serverEpgMap.value = _serverEpgMap.value + serverEpg
        }

        val stats = supabaseClient.fetchDirectoryStats().getOrNull()
        if (stats != null) {
            _directoryStats.value = stats
        }

        diagnosticDao.upsertDiagnostics(
            listOf(
                RepoSyncDiagnosticEntity(
                    repoId = "supabase_hybrid",
                    repoLabel = "Supabase Hybrid IPTV & EPG",
                    endpointsCsv = credentialVault.getSupabaseConfig().baseUrl,
                    status = "OK",
                    discoveredCount = stats?.totalActive ?: priorityChannels.size,
                    arabicCount = priorityChannels.count { it.isArabic },
                    sportsCount = priorityChannels.count { it.isSports || it.isFootball },
                    workingCount = stats?.workingCount ?: priorityChannels.count { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING },
                    lastSyncedMs = System.currentTimeMillis()
                )
            )
        )
        Result.success(priorityChannels.size)
    }

    suspend fun fetchRemoteDirectoryPage(
        query: String = "",
        category: String = "All",
        region: String = "All Regions",
        language: String = "All Languages",
        excludePriority: Boolean = true,
        limit: Int = 40,
        offset: Int = 0
    ): Result<SupabaseChannelSearchResult> = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase is not configured"))
        }
        val res = supabaseClient.searchRemoteChannels(
            query = query,
            category = category,
            region = region,
            language = language,
            excludePriority = excludePriority,
            limit = limit,
            offset = offset
        )
        res.onSuccess { page ->
            val epgUpdates = buildMap {
                page.channels.forEach { item ->
                    item.nowNextEpg?.let { put(item.channel.id, it) }
                }
            }
            if (epgUpdates.isNotEmpty()) {
                _serverEpgMap.value = _serverEpgMap.value + epgUpdates
            }
        }
        res
    }

    suspend fun refreshDirectoryStats(): SupabaseDirectoryStats? = withContext(Dispatchers.IO) {
        if (!supabaseClient.isConfigured()) return@withContext null
        val stats = supabaseClient.fetchDirectoryStats().getOrNull()
        if (stats != null) {
            _directoryStats.value = stats
        }
        stats
    }

    suspend fun syncCuratedArabicAndSportsRepos(forceRefresh: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        purgeDeprecatedGistData()
        if (supabaseClient.isConfigured()) {
            return@withContext syncSupabasePriorityChannels(forceRefresh = forceRefresh)
        }

        val existing = providerDao.getProvider(GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
        val diagCount = diagnosticDao.getDiagnosticsSnapshot().size
        val catalogVersion = credentialVault.getLocalCatalogVersion()
        val stale = existing == null ||
            diagCount < 6 ||
            catalogVersion < LOCAL_CATALOG_VERSION ||
            (System.currentTimeMillis() - existing.lastRefreshedMs) > 6 * 60 * 60_000L
        if (!forceRefresh && existing != null && existing.channelCount > 0 && !stale) {
            return@withContext Result.success(existing.channelCount)
        }

        val bundle = githubDiscoveryService.discoverAll()
        val allDiscoveredChannels = bundle.liveChannels

        if (bundle.unifiedChannels.isNotEmpty()) {
            bundle.unifiedChannels.chunked(250).forEach { chunk ->
                unifiedChannelDao.upsertUnifiedChannels(chunk)
            }
        }
        if (bundle.repoDiagnostics.isNotEmpty()) {
            diagnosticDao.upsertDiagnostics(bundle.repoDiagnostics)
        }
        val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
        if (bundle.sources.isNotEmpty()) {
            val merged = bundle.sources.map { fresh ->
                val prev = existingSources[fresh.streamUrl]
                if (prev != null) {
                    fresh.copy(
                        validationStatus = prev.validationStatus,
                        latencyMs = prev.latencyMs,
                        failureReason = prev.failureReason,
                        lastValidatedMs = prev.lastValidatedMs,
                        consecutiveFailures = prev.consecutiveFailures,
                        nextRetryAtMs = prev.nextRetryAtMs
                    )
                } else fresh
            }
            merged.chunked(250).forEach { chunk ->
                channelSourceDao.upsertSources(chunk)
            }
        }

        val healthPreservedChannels = allDiscoveredChannels.map { ch ->
            val prevSrc = existingSources[ch.streamUrl]
            if (prevSrc != null &&
                prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED
            ) {
                ch.copy(
                    playbackStatus = prevSrc.validationStatus,
                    lastHealthCheckMs = prevSrc.lastValidatedMs,
                    latencyMs = prevSrc.latencyMs
                )
            } else ch
        }

        val providerEntity = LiveProviderEntity(
            id = GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID,
            name = GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_NAME,
            type = ProviderType.M3U_URL.name,
            url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
            isEnabled = existing?.isEnabled ?: true
        )
        val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
        val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
        saveParsedChannelsPreservingUserState(providerEntity, healthPreservedChannels, favoriteIds, historyMap)
        if (healthPreservedChannels.isNotEmpty()) {
            credentialVault.setLocalCatalogVersion(LOCAL_CATALOG_VERSION)
        }
        Result.success(healthPreservedChannels.size)
    }

    suspend fun syncImportedPriorityChannels(validateStreams: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val providerId = ImportedPriorityChannelsProvider.PROVIDER_ID
            val existingProvider = providerDao.getProvider(providerId)
            val imported = ImportedPriorityChannelsProvider.loadChannels(context)
            val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
            val existingChannels = channelDao.getChannelsForProvider(providerId).associateBy { it.id }

            val mergedChannels = imported.map { ch ->
                val prevSrc = existingSources[ch.streamUrl]
                val prevCh = existingChannels[ch.id]
                when {
                    prevSrc != null &&
                        prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                        ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED -> {
                        ch.copy(
                            playbackStatus = prevSrc.validationStatus,
                            lastHealthCheckMs = prevSrc.lastValidatedMs,
                            latencyMs = prevSrc.latencyMs
                        )
                    }
                    prevCh != null && prevCh.playbackStatus != ArabicSportsCatalog.STATUS_UNVERIFIED -> {
                        ch.copy(
                            playbackStatus = prevCh.playbackStatus,
                            lastHealthCheckMs = prevCh.lastHealthCheckMs,
                            latencyMs = prevCh.latencyMs
                        )
                    }
                    else -> ch
                }
            }

            val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
            val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
            val providerEntity = LiveProviderEntity(
                id = providerId,
                name = ImportedPriorityChannelsProvider.PROVIDER_NAME,
                type = ProviderType.M3U_LOCAL.name,
                url = "asset://${ImportedPriorityChannelsProvider.ASSET_FILENAME}",
                isEnabled = existingProvider?.isEnabled ?: true
            )
            saveParsedChannelsPreservingUserState(providerEntity, mergedChannels, favoriteIds, historyMap)
            syncSourcesForChannels(ImportedPriorityChannelsProvider.SOURCE_REPO, mergedChannels)

            if (validateStreams) {
                val importedSources = channelSourceDao.getAllSourcesSnapshot()
                    .filter { it.sourceRepo == ImportedPriorityChannelsProvider.SOURCE_REPO }
                if (importedSources.isNotEmpty()) {
                    streamValidationService.validateSources(
                        dao = channelSourceDao,
                        sources = importedSources,
                        force = false,
                        channelDao = channelDao
                    )
                }
            }
            mergedChannels.size
        }
    }

    suspend fun syncExtendedLiveChannels(validateStreams: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val providerId = ExtendedLiveSportsProvider.PROVIDER_ID
            val existingProvider = providerDao.getProvider(providerId)
            val loaded = ExtendedLiveSportsProvider.loadChannels()
            val existingSources = channelSourceDao.getAllSourcesSnapshot().associateBy { it.streamUrl }
            val existingChannels = channelDao.getChannelsForProvider(providerId).associateBy { it.id }

            val mergedChannels = loaded.map { ch ->
                val prevSrc = existingSources[ch.streamUrl]
                val prevCh = existingChannels[ch.id]
                when {
                    prevSrc != null &&
                        prevSrc.validationStatus != StreamValidationService.STATUS_UNVERIFIED &&
                        ch.playbackStatus != ArabicSportsCatalog.STATUS_UNSUPPORTED -> {
                        ch.copy(
                            playbackStatus = prevSrc.validationStatus,
                            lastHealthCheckMs = prevSrc.lastValidatedMs,
                            latencyMs = prevSrc.latencyMs
                        )
                    }
                    prevCh != null && prevCh.playbackStatus != ArabicSportsCatalog.STATUS_UNVERIFIED -> {
                        ch.copy(
                            playbackStatus = prevCh.playbackStatus,
                            lastHealthCheckMs = prevCh.lastHealthCheckMs,
                            latencyMs = prevCh.latencyMs
                        )
                    }
                    else -> ch
                }
            }

            val favoriteIds = channelDao.getFavoriteChannelsSnapshot().map { it.id }.toSet()
            val historyMap = channelDao.getWatchedHistorySnapshot().associate { it.id to it.lastWatchedAtMs }
            val providerEntity = LiveProviderEntity(
                id = providerId,
                name = ExtendedLiveSportsProvider.PROVIDER_NAME,
                type = ProviderType.M3U_LOCAL.name,
                url = "builtin://extended-live-pack",
                isEnabled = existingProvider?.isEnabled ?: true
            )
            saveParsedChannelsPreservingUserState(providerEntity, mergedChannels, favoriteIds, historyMap)
            syncSourcesForChannels(ExtendedLiveSportsProvider.SOURCE_REPO, mergedChannels)

            if (validateStreams) {
                val packSources = channelSourceDao.getAllSourcesSnapshot()
                    .filter { it.sourceRepo == ExtendedLiveSportsProvider.SOURCE_REPO }
                if (packSources.isNotEmpty()) {
                    streamValidationService.validateSources(
                        dao = channelSourceDao,
                        sources = packSources,
                        force = false,
                        channelDao = channelDao
                    )
                }
            }
            mergedChannels.size
        }
    }

    suspend fun ensurePublicIptvSourceIfNeeded(forceRestore: Boolean = false): Result<Int>? = withContext(Dispatchers.IO) {
        syncImportedPriorityChannels(validateStreams = false)
        syncExtendedLiveChannels(validateStreams = false)
        if (!forceRestore && credentialVault.isPublicIptvDismissed()) return@withContext null
        if (forceRestore) {
            credentialVault.setPublicIptvDismissed(false)
        }
        if (supabaseClient.isConfigured()) {
            return@withContext syncSupabasePriorityChannels(forceRefresh = forceRestore)
        }
        val curatedResult = syncCuratedArabicAndSportsRepos(forceRefresh = forceRestore)
        if (forceRestore) {
            val pubId = PublicIptvOrgProvider.PUBLIC_PROVIDER_ID
            val existingPub = providerDao.getProvider(pubId) ?: LiveProviderEntity(
                id = pubId,
                name = PublicIptvOrgProvider.PUBLIC_PROVIDER_NAME,
                type = ProviderType.PUBLIC_API.name,
                url = "https://iptv-org.github.io/iptv/index.m3u",
                isEnabled = true
            ).also { providerDao.upsertProvider(it) }
            if (existingPub.isEnabled) {
                val pubRes = refreshProvider(pubId)
                if (pubRes.isSuccess) return@withContext pubRes
            }
        }
        curatedResult
    }

    suspend fun validateSportsAndHighlightedSources(
        force: Boolean = true,
        maxToProbe: Int = 20
    ): Map<String, StreamValidationResult> = withContext(Dispatchers.IO) {
        val allSources = channelSourceDao.getAllSourcesSnapshot()
            .filter {
                it.sourceType != "OFFICIAL_LINK" &&
                    it.sourceType != "UNSUPPORTED" &&
                    it.validationStatus != StreamValidationService.STATUS_UNSUPPORTED
            }
        val priorityRepos = setOf(
            ImportedPriorityChannelsProvider.SOURCE_REPO,
            ExtendedLiveSportsProvider.SOURCE_REPO
        )
        val candidates = if (supabaseClient.isConfigured()) {
            // Hybrid mode handles external repo probes server-side, but imported local priority streams run locally
            allSources.filter { it.sourceRepo in priorityRepos }
        } else {
            allSources
        }.sortedWith(
            compareBy<ChannelSourceEntity> { it.sourceRepo !in priorityRepos }
                .thenBy { it.sourceRepo != ImportedPriorityChannelsProvider.SOURCE_REPO }
                .thenBy { it.lastValidatedMs }
        ).take(maxToProbe)
        if (candidates.isEmpty()) return@withContext emptyMap()
        val priorityCandidates = candidates.filter { it.sourceRepo in priorityRepos }
        val otherCandidates = candidates.filter { it.sourceRepo !in priorityRepos }
        val combinedResults = linkedMapOf<String, StreamValidationResult>()
        if (priorityCandidates.isNotEmpty()) {
            combinedResults.putAll(
                streamValidationService.validateSources(
                    dao = channelSourceDao,
                    sources = priorityCandidates,
                    force = force,
                    channelDao = channelDao,
                    preserveUnverifiedOnFailure = true
                )
            )
        }
        if (otherCandidates.isNotEmpty()) {
            combinedResults.putAll(
                streamValidationService.validateSources(
                    dao = channelSourceDao,
                    sources = otherCandidates,
                    force = force,
                    channelDao = channelDao,
                    preserveUnverifiedOnFailure = false
                )
            )
        }
        combinedResults
    }

    suspend fun getAlternateSourcesForChannel(channel: LiveChannel): List<ChannelSourceEntity> =
        withContext(Dispatchers.IO) {
            val canonical = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
            channelSourceDao.getSourcesForCanonical(canonical)
        }

    suspend fun getFailoverSource(
        channel: LiveChannel,
        failedStreamUrl: String
    ): ChannelSourceEntity? = withContext(Dispatchers.IO) {
        val canonical = ArabicSportsCatalog.normalizeChannelKey(channel.name, channel.tvgId)
        val candidates = channelSourceDao.getSourcesForCanonical(canonical)
            .filter {
                it.streamUrl != failedStreamUrl &&
                    it.sourceType != "OFFICIAL_LINK" &&
                    it.sourceType != "UNSUPPORTED" &&
                    it.validationStatus != StreamValidationService.STATUS_UNSUPPORTED &&
                    it.validationStatus != StreamValidationService.STATUS_UNAVAILABLE
            }
        candidates.firstOrNull { it.validationStatus == StreamValidationService.STATUS_WORKING }
            ?: candidates.firstOrNull()
    }

    suspend fun markSourceFailed(streamUrl: String, reason: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        channelDao.updateChannelHealthByUrl(streamUrl, StreamValidationService.STATUS_UNAVAILABLE, now, 0L)
        val current = channelSourceDao.getByUrl(streamUrl) ?: return@withContext
        val failures = current.consecutiveFailures + 1
        val backoff = (2 * 60_000L shl (failures - 1).coerceAtMost(7)).coerceAtMost(6 * 60 * 60_000L)
        channelSourceDao.upsertSource(
            current.copy(
                validationStatus = StreamValidationService.STATUS_UNAVAILABLE,
                failureReason = reason,
                lastValidatedMs = now,
                consecutiveFailures = failures,
                nextRetryAtMs = now + backoff
            )
        )
    }

    suspend fun markSourceWorking(streamUrl: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        channelDao.updateChannelHealthByUrl(streamUrl, StreamValidationService.STATUS_WORKING, now, 1L)
        val current = channelSourceDao.getByUrl(streamUrl) ?: return@withContext
        if (current.validationStatus != StreamValidationService.STATUS_WORKING) {
            channelSourceDao.upsertSource(
                current.copy(
                    validationStatus = StreamValidationService.STATUS_WORKING,
                    failureReason = null,
                    lastValidatedMs = now,
                    consecutiveFailures = 0,
                    nextRetryAtMs = 0L
                )
            )
        }
    }

    suspend fun refreshAllEnabledProviders() {
        purgeDeprecatedGistData()
        syncImportedPriorityChannels(validateStreams = false)
        syncExtendedLiveChannels(validateStreams = false)
        syncCuratedArabicAndSportsRepos(forceRefresh = false)
        providerDao.getEnabledProviders().forEach { provider ->
            val isPersonal = provider.type == ProviderType.XTREAM.name ||
                (provider.type == ProviderType.M3U_URL.name &&
                    provider.id != GitHubIptvDiscoveryService.ARABIC_SPORTS_PROVIDER_ID)
            if (isPersonal) {
                refreshProvider(provider.id)
            }
        }
    }

    suspend fun setProviderEnabled(providerId: String, enabled: Boolean) {
        providerDao.setEnabled(providerId, enabled)
    }

    suspend fun renameProvider(providerId: String, newName: String) {
        val current = providerDao.getProvider(providerId) ?: return
        val trimmed = newName.trim()
        if (trimmed.isNotBlank()) {
            providerDao.upsertProvider(current.copy(name = trimmed))
        }
    }

    suspend fun deleteProvider(providerId: String) {
        if (providerId == PublicIptvOrgProvider.PUBLIC_PROVIDER_ID) {
            credentialVault.setPublicIptvDismissed(true)
        }
        channelDao.deleteChannelsForProvider(providerId)
        providerDao.deleteProvider(providerId)
        credentialVault.deleteProviderSecrets(providerId)
    }

    suspend fun toggleFavorite(channelId: String, currentFavorite: Boolean) {
        channelDao.setFavorite(channelId, !currentFavorite)
    }

    suspend fun markChannelWatched(channelId: String) {
        channelDao.updateLastWatched(channelId, System.currentTimeMillis())
        credentialVault.updatePlaybackPreferences(lastSelectedChannelId = channelId)
    }

    suspend fun saveManualMapping(
        channelId: String,
        matchId: String? = null,
        competitionName: String? = null,
        competitionCategory: CompetitionCategory? = null,
        notes: String? = null
    ) {
        val mapping = ChannelMappingEntity(
            id = "map_${UUID.randomUUID().toString().take(8)}",
            channelId = channelId,
            matchId = matchId,
            competitionName = competitionName?.takeIf { it.isNotBlank() },
            competitionCategory = competitionCategory?.takeIf { it != CompetitionCategory.ALL }?.name,
            notes = notes?.takeIf { it.isNotBlank() },
            createdAtMs = System.currentTimeMillis()
        )
        mappingDao.upsertMapping(mapping)
    }

    suspend fun deleteMapping(mappingId: String) {
        mappingDao.deleteMapping(mappingId)
    }

    suspend fun clearAllChannelCaches() {
        channelDao.clearAllChannels()
    }

    private suspend fun syncSourcesForChannels(repoLabel: String, channels: List<LiveChannel>) {
        if (channels.isEmpty()) return
        val existingMap = channelSourceDao.getAllSourcesSnapshot().associateBy { it.sourceId }
        val newSources = channels.filter { it.streamUrl.startsWith("http", ignoreCase = true) }.map { ch ->
            val canonical = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$repoLabel|$canonical|${ch.streamUrl}".toByteArray())
            val sourceId = "src_" + digest.take(8).joinToString("") { "%02x".format(it) }
            val prev = existingMap[sourceId]
            val (fmt, initStatus) = ArabicSportsCatalog.classifyStreamUrl(ch.streamUrl)
            ChannelSourceEntity(
                sourceId = sourceId,
                canonicalChannelId = canonical,
                channelName = ch.name,
                streamUrl = ch.streamUrl,
                audioStreamUrl = ch.audioStreamUrl,
                sourceRepo = repoLabel,
                sourceType = fmt,
                userAgent = ch.userAgent,
                referer = ch.referer,
                validationStatus = if (initStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) initStatus else (prev?.validationStatus ?: initStatus),
                latencyMs = prev?.latencyMs ?: 0L,
                failureReason = prev?.failureReason,
                lastValidatedMs = prev?.lastValidatedMs ?: 0L,
                consecutiveFailures = prev?.consecutiveFailures ?: 0,
                nextRetryAtMs = prev?.nextRetryAtMs ?: 0L
            )
        }
        if (newSources.isNotEmpty()) {
            newSources.chunked(500).forEach { chunk ->
                channelSourceDao.upsertSources(chunk)
            }
        }
    }

    private suspend fun saveParsedChannelsPreservingUserState(
        provider: LiveProviderEntity,
        parsed: List<LiveChannel>,
        favoriteIds: Set<String>,
        historyMap: Map<String, Long>
    ) {
        val merged = parsed.map { ch ->
            ch.copy(
                isFavorite = favoriteIds.contains(ch.id),
                lastWatchedAtMs = historyMap[ch.id] ?: 0L
            ).toEntity()
        }
        channelDao.deleteChannelsForProvider(provider.id)
        if (merged.isNotEmpty()) {
            merged.chunked(500).forEach { chunk ->
                channelDao.insertChannels(chunk)
            }
        }
        providerDao.upsertProvider(
            provider.copy(
                channelCount = merged.size,
                lastRefreshedMs = System.currentTimeMillis(),
                lastError = null
            )
        )
    }

    private fun LiveProviderEntity.toDomain(): LiveProvider = LiveProvider(
        id = id,
        name = name,
        type = runCatching { ProviderType.valueOf(type) }.getOrDefault(ProviderType.M3U_URL),
        url = url,
        isEnabled = isEnabled,
        channelCount = channelCount,
        lastRefreshedMs = lastRefreshedMs,
        lastError = lastError
    )

    private fun RepoSyncDiagnosticEntity.toDomain(): RepoSyncDiagnostic = RepoSyncDiagnostic(
        repoId = repoId,
        repoLabel = repoLabel,
        endpointsUsed = endpointsCsv.lines().filter { it.isNotBlank() },
        status = status,
        discoveredCount = discoveredCount,
        arabicCount = arabicCount,
        sportsCount = sportsCount,
        workingCount = workingCount,
        unavailableCount = unavailableCount,
        unsupportedCount = unsupportedCount,
        errorMessage = errorMessage,
        lastSyncedMs = lastSyncedMs
    )

    private fun LiveChannelEntity.toDomain(): LiveChannel {
        val headersMap = try {
            if (headersJson.isNullOrBlank()) emptyMap()
            else {
                val obj = JSONObject(headersJson)
                buildMap {
                    obj.keys().forEach { k -> put(k, obj.optString(k)) }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
        return LiveChannel(
            id = id,
            providerId = providerId,
            name = name,
            originalName = originalName,
            logoUrl = logoUrl,
            streamUrl = streamUrl,
            audioStreamUrl = audioStreamUrl,
            category = category,
            countryCode = countryCode,
            countryName = countryName,
            languageCode = languageCode,
            languageName = languageName,
            streamFormat = streamFormat,
            sourceRepo = sourceRepo,
            verifiedCompetitions = verifiedCompetitions,
            playbackStatus = playbackStatus,
            lastHealthCheckMs = lastHealthCheckMs,
            latencyMs = latencyMs,
            isArabic = isArabic,
            tvgId = tvgId,
            isSports = isSports,
            isFootball = isFootball,
            isFavorite = isFavorite,
            userAgent = userAgent,
            referer = referer,
            headers = headersMap,
            lastWatchedAtMs = lastWatchedAtMs
        )
    }

    private fun LiveChannel.toEntity(): LiveChannelEntity {
        val headersStr = if (headers.isEmpty()) null else JSONObject().apply {
            headers.forEach { (k, v) -> put(k, v) }
        }.toString()
        return LiveChannelEntity(
            id = id,
            providerId = providerId,
            name = name,
            originalName = originalName,
            logoUrl = logoUrl,
            streamUrl = streamUrl,
            audioStreamUrl = audioStreamUrl,
            category = category,
            countryCode = countryCode,
            countryName = countryName,
            languageCode = languageCode,
            languageName = languageName,
            streamFormat = streamFormat,
            sourceRepo = sourceRepo,
            verifiedCompetitions = verifiedCompetitions,
            playbackStatus = playbackStatus,
            lastHealthCheckMs = lastHealthCheckMs,
            latencyMs = latencyMs,
            isArabic = isArabic,
            tvgId = tvgId,
            isSports = isSports,
            isFootball = isFootball,
            isFavorite = isFavorite,
            userAgent = userAgent,
            referer = referer,
            headersJson = headersStr,
            lastWatchedAtMs = lastWatchedAtMs
        )
    }

    private fun ChannelMappingEntity.toDomain(): ChannelMapping = ChannelMapping(
        id = id,
        channelId = channelId,
        matchId = matchId,
        competitionName = competitionName,
        competitionCategory = competitionCategory?.let { name ->
            runCatching { CompetitionCategory.valueOf(name) }.getOrNull()
        },
        notes = notes,
        createdAtMs = createdAtMs
    )
}
