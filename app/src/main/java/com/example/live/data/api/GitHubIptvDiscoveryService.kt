package com.example.live.data.api

import com.example.BeyondApplication
import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.RepoSyncDiagnosticEntity
import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

data class RepoPlaylistSpec(
    val id: String,
    val repoId: String,
    val repoLabel: String,
    val url: String,
    val defaultCountryCode: String? = null,
    val defaultLanguageCode: String? = null
)

data class GitHubIptvDiscoveryBundle(
    val liveChannels: List<LiveChannel>,
    val sources: List<ChannelSourceEntity>,
    val unifiedChannels: List<UnifiedChannelEntity>,
    val repoDiagnostics: List<RepoSyncDiagnosticEntity>
)

class GitHubIptvDiscoveryService(
    private val nexusProvider: IptvNexusProvider = IptvNexusProvider(),
    private val extraPlaylistSpecs: List<RepoPlaylistSpec> = DEFAULT_PLAYLIST_SPECS,
    private val disableNetworkDefaults: Boolean = false,
    private val client: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 12L,
        readTimeoutSec = 25L
    )
) {
    companion object {
        const val ARABIC_SPORTS_PROVIDER_ID = "prov_arabic_sports_curated"
        const val ARABIC_SPORTS_PROVIDER_NAME = "Arabic & Sports Curated TV"

        const val REPO_IPTV_ORG = "iptv-org/iptv"
        const val REPO_FREE_TV = "Free-TV/IPTV"
        const val REPO_KLIGHT = "klight/iptv"
        const val REPO_NEXUS = IptvNexusProvider.REPO_LABEL
        const val REPO_OPEN_TV_ATLAS = "Open-TV-Atlas/IPTV"
        const val REPO_FREECASTHUB = "FreeCastHub/IPTV"

        val DEFAULT_PLAYLIST_SPECS = listOf(
            RepoPlaylistSpec(
                id = "iptv_org_sports",
                repoId = "iptv_org",
                repoLabel = REPO_IPTV_ORG,
                url = "https://iptv-org.github.io/iptv/categories/sports.m3u"
            ),
            RepoPlaylistSpec(
                id = "iptv_org_ara",
                repoId = "iptv_org_ara",
                repoLabel = REPO_IPTV_ORG,
                url = "https://iptv-org.github.io/iptv/languages/ara.m3u",
                defaultLanguageCode = "ara"
            ),
            RepoPlaylistSpec(
                id = "iptv_org_za",
                repoId = "iptv_org_za",
                repoLabel = REPO_IPTV_ORG,
                url = "https://iptv-org.github.io/iptv/countries/za.m3u",
                defaultCountryCode = "ZA"
            ),
            RepoPlaylistSpec(
                id = "free_tv",
                repoId = "free_tv",
                repoLabel = REPO_FREE_TV,
                url = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
            ),
            RepoPlaylistSpec(
                id = "freecasthub_sports",
                repoId = "freecasthub_sports",
                repoLabel = REPO_FREECASTHUB,
                url = "https://raw.githubusercontent.com/freecasthub/public-iptv/main/playlists/sports.m3u"
            ),
            RepoPlaylistSpec(
                id = "freecasthub_news",
                repoId = "freecasthub_news",
                repoLabel = REPO_FREECASTHUB,
                url = "https://raw.githubusercontent.com/freecasthub/public-iptv/main/playlists/news.m3u"
            )
        )
    }

    private data class RepoFetchResult(
        val channels: List<LiveChannel>,
        val diagnostic: RepoSyncDiagnosticEntity
    )

    suspend fun discoverAll(): GitHubIptvDiscoveryBundle = withContext(Dispatchers.IO) {
        val specs = if (disableNetworkDefaults) {
            extraPlaylistSpecs
        } else {
            extraPlaylistSpecs.ifEmpty { DEFAULT_PLAYLIST_SPECS }
        }

        val (nexusResult, playlistResults) = coroutineScope {
            val semaphore = Semaphore(2)
            val nexusDeferred = async(Dispatchers.IO) {
                semaphore.withPermit { fetchNexusRepo() }
            }
            val playlistDeferreds = specs.map { spec ->
                async(Dispatchers.IO) {
                    semaphore.withPermit { fetchPlaylistSpec(spec) }
                }
            }
            nexusDeferred.await() to playlistDeferreds.awaitAll()
        }

        val allDiagnostics = buildList {
            add(nexusResult.diagnostic)
            playlistResults.forEach { add(it.diagnostic) }
        }

        val deduplicated = LinkedHashMap<String, LiveChannel>()
        val rawChannels = buildList {
            addAll(nexusResult.channels)
            playlistResults.forEach { addAll(it.channels) }
        }

        rawChannels.forEach { ch ->
            val cleanUrl = ch.streamUrl.trim()
            if (cleanUrl.isBlank()) return@forEach
            val existing = deduplicated[cleanUrl]
            if (existing == null) {
                deduplicated[cleanUrl] = ch.copy(
                    providerId = ARABIC_SPORTS_PROVIDER_ID,
                    streamUrl = cleanUrl
                )
            } else {
                deduplicated[cleanUrl] = existing.copy(
                    originalName = existing.originalName ?: ch.originalName,
                    logoUrl = existing.logoUrl ?: ch.logoUrl,
                    countryCode = existing.countryCode ?: ch.countryCode,
                    countryName = existing.countryName ?: ch.countryName,
                    languageCode = existing.languageCode ?: ch.languageCode,
                    languageName = existing.languageName ?: ch.languageName,
                    tvgId = existing.tvgId ?: ch.tvgId,
                    isArabic = existing.isArabic || ch.isArabic,
                    isSports = existing.isSports || ch.isSports,
                    isFootball = existing.isFootball || ch.isFootball,
                    userAgent = existing.userAgent ?: ch.userAgent,
                    referer = existing.referer ?: ch.referer
                )
            }
        }

        val sortedChannels = ArabicSportsCatalog.sortHighlightedChannels(deduplicated.values.toList())
        val sources = sortedChannels
            .filter { it.streamUrl.startsWith("http", ignoreCase = true) }
            .map { ch ->
                val canonical = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
                ChannelSourceEntity(
                    sourceId = stableSourceId(ch.sourceRepo, canonical, ch.streamUrl),
                    canonicalChannelId = canonical,
                    channelName = ch.name,
                    streamUrl = ch.streamUrl,
                    sourceRepo = ch.sourceRepo,
                    sourceType = ch.streamFormat,
                    userAgent = ch.userAgent,
                    referer = ch.referer,
                    validationStatus = ch.playbackStatus
                )
            }

        GitHubIptvDiscoveryBundle(
            liveChannels = sortedChannels,
            sources = sources,
            unifiedChannels = ArabicSportsCatalog.curatedArabicSportsSpecs,
            repoDiagnostics = allDiagnostics
        )
    }

    private suspend fun fetchNexusRepo(): RepoFetchResult {
        val now = System.currentTimeMillis()
        return try {
            val res = nexusProvider.fetchCuratedChannels(ARABIC_SPORTS_PROVIDER_ID)
            val channels = res.channels
            val status = when {
                channels.isNotEmpty() -> "OK"
                res.error != null -> "OFFLINE"
                else -> "OFFLINE"
            }
            RepoFetchResult(
                channels = channels,
                diagnostic = buildDiagnostic(
                    repoId = "nexus_iptv",
                    repoLabel = REPO_NEXUS,
                    endpoints = res.endpointsUsed,
                    status = status,
                    channels = channels,
                    errorMessage = res.error,
                    syncedAtMs = now
                )
            )
        } catch (t: Throwable) {
            RepoFetchResult(
                channels = emptyList(),
                diagnostic = RepoSyncDiagnosticEntity(
                    repoId = "nexus_iptv",
                    repoLabel = REPO_NEXUS,
                    status = "OFFLINE",
                    errorMessage = t.message,
                    lastSyncedMs = now
                )
            )
        }
    }

    private fun fetchPlaylistSpec(spec: RepoPlaylistSpec): RepoFetchResult {
        val now = System.currentTimeMillis()
        return try {
            val req = Request.Builder()
                .url(spec.url)
                .header("User-Agent", "BeyondLive/1.0 (Android; GitHubIptvDiscovery)")
                .header("Accept", "audio/x-mpegurl, text/plain, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return RepoFetchResult(
                        channels = emptyList(),
                        diagnostic = RepoSyncDiagnosticEntity(
                            repoId = spec.id,
                            repoLabel = spec.repoLabel,
                            endpointsCsv = spec.url,
                            status = "OFFLINE",
                            errorMessage = "HTTP ${resp.code}",
                            lastSyncedMs = now
                        )
                    )
                }
                val bodyStream = resp.body?.byteStream()
                if (bodyStream == null) {
                    return RepoFetchResult(
                        channels = emptyList(),
                        diagnostic = RepoSyncDiagnosticEntity(
                            repoId = spec.id,
                            repoLabel = spec.repoLabel,
                            endpointsCsv = spec.url,
                            status = "OFFLINE",
                            errorMessage = "Empty playlist response",
                            lastSyncedMs = now
                        )
                    )
                }
                val parsed = bodyStream.use { stream ->
                    M3uParser.parse(
                        inputStream = stream,
                        providerId = ARABIC_SPORTS_PROVIDER_ID,
                        sourceRepo = spec.repoLabel,
                        defaultCountryCode = spec.defaultCountryCode,
                        defaultLanguageCode = spec.defaultLanguageCode
                    )
                }
                RepoFetchResult(
                    channels = parsed,
                    diagnostic = buildDiagnostic(
                        repoId = spec.id,
                        repoLabel = spec.repoLabel,
                        endpoints = listOf(spec.url),
                        status = if (parsed.isNotEmpty()) "OK" else "OFFLINE",
                        channels = parsed,
                        errorMessage = if (parsed.isEmpty()) "No channels parsed" else null,
                        syncedAtMs = now
                    )
                )
            }
        } catch (t: Throwable) {
            RepoFetchResult(
                channels = emptyList(),
                diagnostic = RepoSyncDiagnosticEntity(
                    repoId = spec.id,
                    repoLabel = spec.repoLabel,
                    endpointsCsv = spec.url,
                    status = "OFFLINE",
                    errorMessage = t.message,
                    lastSyncedMs = now
                )
            )
        }
    }

    private fun buildDiagnostic(
        repoId: String,
        repoLabel: String,
        endpoints: List<String>,
        status: String,
        channels: List<LiveChannel>,
        errorMessage: String?,
        syncedAtMs: Long
    ): RepoSyncDiagnosticEntity {
        return RepoSyncDiagnosticEntity(
            repoId = repoId,
            repoLabel = repoLabel,
            endpointsCsv = endpoints.joinToString("\n"),
            status = status,
            discoveredCount = channels.size,
            arabicCount = channels.count { it.isArabic },
            sportsCount = channels.count { it.isSports || it.isFootball },
            workingCount = channels.count { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING },
            unavailableCount = channels.count { it.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE },
            unsupportedCount = channels.count { it.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED },
            errorMessage = errorMessage,
            lastSyncedMs = syncedAtMs
        )
    }

    private fun stableSourceId(repoLabel: String, canonical: String, streamUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$repoLabel|$canonical|$streamUrl".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "src_$hex"
    }
}
