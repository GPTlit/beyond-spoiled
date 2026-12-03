package com.example.live.data.api

import com.example.live.data.database.ChannelSourceEntity
import com.example.live.data.database.RepoSyncDiagnosticEntity
import com.example.live.data.database.UnifiedChannelEntity
import com.example.live.data.models.LiveChannel
import com.example.live.data.parsers.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

data class RepoPlaylistSpec(
    val id: String,
    val repoId: String,
    val repoLabel: String,
    val url: String,
    val defaultCountryCode: String? = null,
    val defaultLanguageCode: String? = null
)

data class GitHubDiscoveryBundle(
    val unifiedChannels: List<UnifiedChannelEntity>,
    val sources: List<ChannelSourceEntity>,
    val liveChannels: List<LiveChannel>,
    val repoCounts: Map<String, Int>,
    val repoDiagnostics: List<RepoSyncDiagnosticEntity>
)

/**
 * Multi-source IPTV catalogue discovery combining:
 * 1. iptv-org/iptv (Arabic region/language/countries + sports + global categories)
 * 2. Free-TV/IPTV (master playlist.m3u8 + playlists/ folder)
 * 3. ALjasme/klight-iptv (playlist.m3u with graceful offline handling)
 * 4. dearbulut/iptv (IPTV Nexus sharded JSON API via IptvNexusProvider)
 * 5. IMAN-Py/open-tv-atlas (discovered repo tree / GitHub Pages playlists)
 * 6. freecasthub/public-iptv (sports.m3u, news.m3u & repo playlists with web-link filtering)
 * 7. AdeelWajid/iptv_validated_list & public-apis count metadata
 */
class GitHubIptvDiscoveryService(
    private val nexusProvider: IptvNexusProvider = IptvNexusProvider(),
    private val extraPlaylistSpecs: List<RepoPlaylistSpec> = emptyList(),
    private val disableNetworkDefaults: Boolean = false,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        const val ARABIC_SPORTS_PROVIDER_ID = "prov_arabic_sports_curated"
        const val ARABIC_SPORTS_PROVIDER_NAME = "Multi-Repo Live TV & Arabic Sports"
        const val REPO_IPTV_ORG = "iptv-org/iptv"
        const val REPO_FREE_TV = "Free-TV/IPTV"
        const val REPO_KLIGHT = "ALjasme/klight-iptv"
        const val REPO_NEXUS = "dearbulut/iptv"
        const val REPO_OPEN_TV_ATLAS = "IMAN-Py/open-tv-atlas"
        const val REPO_FREECASTHUB = "freecasthub/public-iptv"
        const val REPO_ADEEL_WAJID = "AdeelWajid/iptv_validated_list"
        const val REPO_PUBLIC_APIS = "public-apis/public-apis"

        private const val PUBLIC_APIS_README_URL =
            "https://raw.githubusercontent.com/public-apis/public-apis/master/README.md"

        val CURATED_IPTV_ORG_M3US = listOf(
            RepoPlaylistSpec("iptv_org_sports", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/sports.m3u"),
            RepoPlaylistSpec("iptv_org_ara", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/languages/ara.m3u", defaultLanguageCode = "ara"),
            RepoPlaylistSpec("iptv_org_arab_region", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/regions/arab.m3u", defaultLanguageCode = "ara"),
            RepoPlaylistSpec("iptv_org_movies", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/movies.m3u"),
            RepoPlaylistSpec("iptv_org_entertainment", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/entertainment.m3u"),
            RepoPlaylistSpec("iptv_org_kids", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/kids.m3u"),
            RepoPlaylistSpec("iptv_org_news", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/news.m3u"),
            RepoPlaylistSpec("iptv_org_documentary", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/documentary.m3u"),
            RepoPlaylistSpec("iptv_org_tn", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/tn.m3u", "TN", "ara"),
            RepoPlaylistSpec("iptv_org_mr", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/mr.m3u", "MR", "ara"),
            RepoPlaylistSpec("iptv_org_ma", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/ma.m3u", "MA", "ara"),
            RepoPlaylistSpec("iptv_org_dz", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/dz.m3u", "DZ", "ara"),
            RepoPlaylistSpec("iptv_org_eg", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/eg.m3u", "EG", "ara"),
            RepoPlaylistSpec("iptv_org_sa", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/sa.m3u", "SA", "ara"),
            RepoPlaylistSpec("iptv_org_iq", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/iq.m3u", "IQ", "ara"),
            RepoPlaylistSpec("iptv_org_kw", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/kw.m3u", "KW", "ara"),
            RepoPlaylistSpec("iptv_org_qa", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/qa.m3u", "QA", "ara"),
            RepoPlaylistSpec("iptv_org_ae", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/ae.m3u", "AE", "ara"),
            RepoPlaylistSpec("iptv_org_jo", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/jo.m3u", "JO", "ara"),
            RepoPlaylistSpec("iptv_org_lb", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/lb.m3u", "LB", "ara"),
            RepoPlaylistSpec("iptv_org_us", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/us.m3u", "US", "eng"),
            RepoPlaylistSpec("iptv_org_uk", "iptv_org", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/uk.m3u", "GB", "eng")
        )

        private val FREE_TV_PRIORITY_COUNTRY_SUFFIXES = setOf(
            "arabia", "tunisia", "morocco", "algeria", "egypt", "saudi", "qatar", "uae",
            "iraq", "kuwait", "jordan", "lebanon", "mauritania", "uk", "usa", "international",
            "france", "spain", "germany", "italy", "sports"
        )
    }

    private data class FetchedPlaylistOutcome(
        val spec: RepoPlaylistSpec,
        val channels: List<LiveChannel>,
        val error: String? = null
    )

    suspend fun discoverAll(): GitHubDiscoveryBundle = withContext(Dispatchers.IO) {
        val specs = mutableListOf<RepoPlaylistSpec>()
        val extraDiagnostics = linkedMapOf<String, String?>()

        if (disableNetworkDefaults) {
            specs.addAll(extraPlaylistSpecs)
        } else {
            specs.addAll(CURATED_IPTV_ORG_M3US)
            specs.addAll(discoverFreeTvPlaylistSpecs())
            specs.addAll(discoverKlightSpecs())
            specs.addAll(discoverOpenTvAtlasSpecs())
            specs.addAll(discoverFreecasthubSpecs())
            specs.addAll(discoverAdeelWajidSpecs())
            specs.addAll(extraPlaylistSpecs)
        }

        val (fetchedOutcomes, nexusResult) = coroutineScope {
            val playlistTasks = specs.map { spec ->
                async(Dispatchers.IO) {
                    val (text, err) = fetchTextWithStatus(spec.url)
                    if (text.isNullOrBlank()) {
                        FetchedPlaylistOutcome(spec, emptyList(), err ?: "Empty response")
                    } else {
                        val parsed = M3uParser.parseText(
                            content = text,
                            providerId = ARABIC_SPORTS_PROVIDER_ID,
                            sourceRepo = spec.repoLabel,
                            defaultCountryCode = spec.defaultCountryCode,
                            defaultLanguageCode = spec.defaultLanguageCode
                        )
                        FetchedPlaylistOutcome(spec, parsed, null)
                    }
                }
            }
            val nexusTask = async(Dispatchers.IO) {
                runCatching { nexusProvider.fetchCuratedChannels(ARABIC_SPORTS_PROVIDER_ID) }
                    .getOrElse { IptvNexusResult(emptyList(), emptyList(), it.message ?: "Nexus failed") }
            }
            playlistTasks.awaitAll() to nexusTask.await()
        }

        val allSources = mutableListOf<ChannelSourceEntity>()
        val unifiedById = linkedMapOf<String, UnifiedChannelEntity>()
        ArabicSportsCatalog.curatedArabicSportsSpecs.forEach { unifiedById[it.canonicalId] = it }

        // Deduplicate channels across all 6 repositories by normalized streamUrl while merging metadata
        val bestByUrl = LinkedHashMap<String, LiveChannel>(8192)
        val repoChannelStats = linkedMapOf<String, MutableList<LiveChannel>>()
        val repoEndpointsUsed = linkedMapOf<String, MutableSet<String>>()
        val repoErrors = linkedMapOf<String, MutableList<String>>()
        val repoIdMap = linkedMapOf<String, String>()

        fun registerRepoMetadata(repoId: String, repoLabel: String) {
            repoIdMap[repoLabel] = repoId
            repoChannelStats.getOrPut(repoLabel) { mutableListOf() }
            repoEndpointsUsed.getOrPut(repoLabel) { linkedSetOf() }
            repoErrors.getOrPut(repoLabel) { mutableListOf() }
        }

        // Guarantee all 6 requested repositories appear in diagnostics even if offline/0 channels
        registerRepoMetadata("iptv_org", REPO_IPTV_ORG)
        registerRepoMetadata("free_tv", REPO_FREE_TV)
        registerRepoMetadata("klight_iptv", REPO_KLIGHT)
        registerRepoMetadata("iptv_nexus", REPO_NEXUS)
        registerRepoMetadata("open_tv_atlas", REPO_OPEN_TV_ATLAS)
        registerRepoMetadata("freecasthub", REPO_FREECASTHUB)

        fun ingestChannel(rawCh: LiveChannel, sourceRepoLabel: String, forceSportsHint: Boolean) {
            val cleanUrl = rawCh.streamUrl.trim()
            if (cleanUrl.isBlank()) return

            val canonicalId = ArabicSportsCatalog.normalizeChannelKey(rawCh.name, rawCh.tvgId)
            val existingUnified = unifiedById[canonicalId]
            val isArabicSports = existingUnified?.isArabicSports == true ||
                ArabicSportsCatalog.isHighlightedArabicSports(rawCh)
            val isSports = rawCh.isSports || rawCh.isFootball || isArabicSports || forceSportsHint
            val isFootball = rawCh.isFootball || isArabicSports
            val normalizedCategory = ArabicSportsCatalog.inferChannelCategory(
                name = rawCh.name,
                rawCategory = rawCh.category,
                isSports = isSports,
                isFootball = isFootball
            )
            val countryCode = rawCh.countryCode ?: existingUnified?.countryCode
                ?: ArabicSportsCatalog.normalizeCountryCode(null, rawCh.tvgId, rawCh.category, rawCh.name)
            val langCode = rawCh.languageCode ?: existingUnified?.languageCode
            val isArabic = rawCh.isArabic || existingUnified?.isArabicSports == true ||
                ArabicSportsCatalog.detectIsArabic(rawCh.name, rawCh.originalName, langCode, countryCode, normalizedCategory, rawCh.tvgId)
            val originalName = rawCh.originalName ?: existingUnified?.arabicName

            val (sourceFormat, defaultStatus) = ArabicSportsCatalog.classifyStreamUrl(cleanUrl)
            val finalStatus = if (defaultStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) {
                ArabicSportsCatalog.STATUS_UNSUPPORTED
            } else {
                rawCh.playbackStatus
            }

            if (existingUnified == null) {
                unifiedById[canonicalId] = UnifiedChannelEntity(
                    canonicalId = canonicalId,
                    displayName = rawCh.name,
                    arabicName = originalName,
                    category = normalizedCategory,
                    countryCode = countryCode,
                    languageCode = langCode,
                    logoUrl = rawCh.logoUrl,
                    epgChannelId = rawCh.tvgId,
                    isArabicSports = isArabicSports,
                    isBeinNetwork = ArabicSportsCatalog.isArabicBeinChannel(rawCh),
                    isOfficialFreeToAir = !ArabicSportsCatalog.isArabicBeinChannel(rawCh),
                    priorityRank = when {
                        isArabicSports -> 45
                        ArabicSportsCatalog.isFamousNonSportsChannel(rawCh.name, rawCh.tvgId, rawCh.category) -> 65
                        else -> 120
                    }
                )
            } else if (existingUnified.logoUrl.isNullOrBlank() && !rawCh.logoUrl.isNullOrBlank()) {
                unifiedById[canonicalId] = existingUnified.copy(logoUrl = rawCh.logoUrl)
            }

            allSources.add(
                ChannelSourceEntity(
                    sourceId = stableSourceId(sourceRepoLabel, canonicalId, cleanUrl),
                    canonicalChannelId = canonicalId,
                    channelName = rawCh.name,
                    streamUrl = cleanUrl,
                    sourceRepo = sourceRepoLabel,
                    sourceType = sourceFormat,
                    userAgent = rawCh.userAgent,
                    referer = rawCh.referer,
                    validationStatus = finalStatus
                )
            )

            val enriched = rawCh.copy(
                providerId = ARABIC_SPORTS_PROVIDER_ID,
                originalName = originalName,
                category = normalizedCategory,
                countryCode = countryCode,
                countryName = ArabicSportsCatalog.countryDisplayName(countryCode),
                languageCode = langCode,
                languageName = ArabicSportsCatalog.languageDisplayName(langCode),
                streamFormat = sourceFormat,
                sourceRepo = sourceRepoLabel,
                playbackStatus = finalStatus,
                isArabic = isArabic,
                isSports = isSports,
                isFootball = isFootball,
                verifiedCompetitions = rawCh.verifiedCompetitions
            )

            repoChannelStats.getOrPut(sourceRepoLabel) { mutableListOf() }.add(enriched)

            val prev = bestByUrl[cleanUrl]
            bestByUrl[cleanUrl] = if (prev == null) {
                enriched
            } else {
                mergeChannelMetadata(prev, enriched)
            }
        }

        fetchedOutcomes.forEach { outcome ->
            val label = outcome.spec.repoLabel
            registerRepoMetadata(outcome.spec.repoId, label)
            if (outcome.channels.isNotEmpty()) {
                repoEndpointsUsed[label]?.add(outcome.spec.url)
                val isSportsFeed = outcome.spec.url.contains("sport", ignoreCase = true)
                outcome.channels.forEach { ch -> ingestChannel(ch, label, isSportsFeed) }
            } else if (!outcome.error.isNullOrBlank()) {
                repoErrors[label]?.add("${outcome.spec.url}: ${outcome.error}")
            }
        }

        // Ingest dearbulut/iptv (IPTV Nexus) results
        nexusResult.endpointsUsed.forEach { ep -> repoEndpointsUsed[REPO_NEXUS]?.add(ep) }
        if (!nexusResult.error.isNullOrBlank()) {
            repoErrors[REPO_NEXUS]?.add(nexusResult.error)
        }
        nexusResult.channels.forEach { ch -> ingestChannel(ch, REPO_NEXUS, ch.isSports) }

        if (!disableNetworkDefaults) {
            val publicApiEntriesCount = discoverPublicApiDirectoryCount()
            if (publicApiEntriesCount > 0) {
                repoEndpointsUsed[REPO_PUBLIC_APIS] = linkedSetOf(PUBLIC_APIS_README_URL)
                extraDiagnostics[REPO_PUBLIC_APIS] = null
            }
        }

        val nowMs = System.currentTimeMillis()
        val diagnostics = repoIdMap.entries.map { (repoLabel, repoId) ->
            val list = repoChannelStats[repoLabel].orEmpty()
            val endpoints = repoEndpointsUsed[repoLabel].orEmpty()
            val errs = repoErrors[repoLabel].orEmpty()
            val status = when {
                list.isNotEmpty() && errs.isEmpty() -> "OK"
                list.isNotEmpty() -> "PARTIAL"
                errs.isNotEmpty() -> "OFFLINE"
                else -> "EMPTY"
            }
            RepoSyncDiagnosticEntity(
                repoId = repoId,
                repoLabel = repoLabel,
                endpointsCsv = endpoints.joinToString("\n"),
                status = status,
                discoveredCount = list.size,
                arabicCount = list.count { it.isArabic },
                sportsCount = list.count { it.isSports || it.isFootball },
                workingCount = list.count { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING },
                unavailableCount = list.count { it.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE },
                unsupportedCount = list.count { it.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED },
                errorMessage = errs.firstOrNull(),
                lastSyncedMs = nowMs
            )
        }

        val repoCounts = diagnostics.associate { it.repoLabel to it.discoveredCount }
        val sortedChannels = ArabicSportsCatalog.sortHighlightedChannels(bestByUrl.values.toList()).take(30_000)
        val keptSources = allSources.distinctBy { it.sourceId }.take(40_000)

        GitHubDiscoveryBundle(
            unifiedChannels = unifiedById.values.toList(),
            sources = keptSources,
            liveChannels = sortedChannels,
            repoCounts = repoCounts,
            repoDiagnostics = diagnostics
        )
    }

    private fun mergeChannelMetadata(existing: LiveChannel, incoming: LiveChannel): LiveChannel {
        val statusRank = fun(s: String): Int = when (s) {
            ArabicSportsCatalog.STATUS_WORKING -> 0
            ArabicSportsCatalog.STATUS_UNVERIFIED -> 1
            ArabicSportsCatalog.STATUS_UNSTABLE -> 2
            ArabicSportsCatalog.STATUS_UNAVAILABLE -> 3
            else -> 4
        }
        val preferred = if (statusRank(incoming.playbackStatus) < statusRank(existing.playbackStatus)) incoming else existing
        val fallback = if (preferred === incoming) existing else incoming
        return preferred.copy(
            originalName = preferred.originalName ?: fallback.originalName,
            logoUrl = preferred.logoUrl ?: fallback.logoUrl,
            countryCode = preferred.countryCode ?: fallback.countryCode,
            countryName = preferred.countryName ?: fallback.countryName,
            languageCode = preferred.languageCode ?: fallback.languageCode,
            languageName = preferred.languageName ?: fallback.languageName,
            tvgId = preferred.tvgId ?: fallback.tvgId,
            isArabic = preferred.isArabic || fallback.isArabic,
            isSports = preferred.isSports || fallback.isSports,
            isFootball = preferred.isFootball || fallback.isFootball,
            verifiedCompetitions = preferred.verifiedCompetitions ?: fallback.verifiedCompetitions
        )
    }

    private fun discoverFreeTvPlaylistSpecs(): List<RepoPlaylistSpec> {
        val specs = mutableListOf(
            RepoPlaylistSpec(
                id = "free_tv_master",
                repoId = "free_tv",
                repoLabel = REPO_FREE_TV,
                url = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
            )
        )
        val json = fetchText("https://api.github.com/repos/Free-TV/IPTV/contents/playlists")
        if (!json.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(json)
                val discovered = mutableListOf<RepoPlaylistSpec>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val fileName = obj.optString("name")
                    val dlUrl = obj.optString("download_url")
                    if (dlUrl.isNotBlank() && (fileName.endsWith(".m3u8", true) || fileName.endsWith(".m3u", true))) {
                        val lower = fileName.lowercase(Locale.US)
                        val countryName = lower.removePrefix("playlist_").substringBefore(".")
                        val cc = ArabicSportsCatalog.normalizeCountryCode(countryName)
                        val isPriority = FREE_TV_PRIORITY_COUNTRY_SUFFIXES.any { lower.contains(it) }
                        if (isPriority) {
                            discovered.add(
                                RepoPlaylistSpec(
                                    id = "free_tv_${countryName}",
                                    repoId = "free_tv",
                                    repoLabel = REPO_FREE_TV,
                                    url = dlUrl,
                                    defaultCountryCode = cc
                                )
                            )
                        }
                    }
                }
                specs.addAll(discovered.take(20))
            }
        }
        return specs
    }

    private fun discoverKlightSpecs(): List<RepoPlaylistSpec> {
        val candidates = mutableListOf<RepoPlaylistSpec>()
        val contentsJson = fetchText("https://api.github.com/repos/ALjasme/klight-iptv/contents")
        if (!contentsJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(contentsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").lowercase(Locale.US)
                    val dlUrl = obj.optString("download_url")
                    if (dlUrl.isNotBlank() && (name.endsWith(".m3u", true) || name.endsWith(".m3u8", true))) {
                        candidates.add(RepoPlaylistSpec("klight_${candidates.size}", "klight_iptv", REPO_KLIGHT, dlUrl))
                    }
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates.add(
                RepoPlaylistSpec(
                    id = "klight_main",
                    repoId = "klight_iptv",
                    repoLabel = REPO_KLIGHT,
                    url = "https://raw.githubusercontent.com/ALjasme/klight-iptv/main/playlist.m3u"
                )
            )
        }
        return candidates.take(4)
    }

    private fun discoverOpenTvAtlasSpecs(): List<RepoPlaylistSpec> {
        val candidates = mutableListOf<RepoPlaylistSpec>()
        val treeJson = fetchText("https://api.github.com/repos/IMAN-Py/open-tv-atlas/git/trees/main?recursive=1")
        if (!treeJson.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(treeJson)
                val tree = root.optJSONArray("tree") ?: JSONArray()
                for (i in 0 until tree.length()) {
                    val node = tree.optJSONObject(i) ?: continue
                    val path = node.optString("path")
                    val lower = path.lowercase(Locale.US)
                    if (lower.endsWith(".m3u") || lower.endsWith(".m3u8")) {
                        val isRelevant = lower.contains("sport") || lower.contains("ara") ||
                            lower.contains("all") || lower.contains("playlist") || lower.contains("hd")
                        if (isRelevant || candidates.size < 6) {
                            candidates.add(
                                RepoPlaylistSpec(
                                    id = "open_atlas_${candidates.size}",
                                    repoId = "open_tv_atlas",
                                    repoLabel = REPO_OPEN_TV_ATLAS,
                                    url = "https://raw.githubusercontent.com/IMAN-Py/open-tv-atlas/main/$path",
                                    defaultLanguageCode = if (lower.contains("ara")) "ara" else null
                                )
                            )
                        }
                    }
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates.addAll(
                listOf(
                    RepoPlaylistSpec("open_atlas_pages_sports", "open_tv_atlas", REPO_OPEN_TV_ATLAS, "https://iman-py.github.io/open-tv-atlas/playlists/sports.m3u"),
                    RepoPlaylistSpec("open_atlas_pages_ara", "open_tv_atlas", REPO_OPEN_TV_ATLAS, "https://iman-py.github.io/open-tv-atlas/playlists/ara.m3u", defaultLanguageCode = "ara"),
                    RepoPlaylistSpec("open_atlas_raw_playlist", "open_tv_atlas", REPO_OPEN_TV_ATLAS, "https://raw.githubusercontent.com/IMAN-Py/open-tv-atlas/main/playlist.m3u")
                )
            )
        }
        return candidates.take(8)
    }

    private fun discoverFreecasthubSpecs(): List<RepoPlaylistSpec> {
        val specs = mutableListOf(
            RepoPlaylistSpec("freecasthub_sports", "freecasthub", REPO_FREECASTHUB, "https://raw.githubusercontent.com/freecasthub/public-iptv/main/sports.m3u"),
            RepoPlaylistSpec("freecasthub_news", "freecasthub", REPO_FREECASTHUB, "https://raw.githubusercontent.com/freecasthub/public-iptv/main/news.m3u")
        )
        val contentsJson = fetchText("https://api.github.com/repos/freecasthub/public-iptv/contents")
        if (!contentsJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(contentsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").lowercase(Locale.US)
                    val dlUrl = obj.optString("download_url")
                    if (dlUrl.isNotBlank() && (name.endsWith(".m3u") || name.endsWith(".m3u8")) &&
                        specs.none { it.url.equals(dlUrl, ignoreCase = true) }
                    ) {
                        specs.add(RepoPlaylistSpec("freecasthub_$name", "freecasthub", REPO_FREECASTHUB, dlUrl))
                    }
                }
            }
        }
        return specs.take(6)
    }

    private fun discoverAdeelWajidSpecs(): List<RepoPlaylistSpec> {
        val discovered = mutableListOf<RepoPlaylistSpec>()
        val contentsJson = fetchText("https://api.github.com/repos/AdeelWajid/iptv_validated_list/contents")
        if (!contentsJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(contentsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").lowercase(Locale.US)
                    val dlUrl = obj.optString("download_url")
                    if (dlUrl.isNotBlank() && (name.endsWith(".m3u") || name.endsWith(".m3u8"))) {
                        discovered.add(RepoPlaylistSpec("adeel_${discovered.size}", "adeel", REPO_ADEEL_WAJID, dlUrl))
                    }
                }
            }
        }
        if (discovered.isEmpty()) {
            discovered.add(
                RepoPlaylistSpec("adeel_fallback", "adeel", REPO_ADEEL_WAJID, "https://raw.githubusercontent.com/AdeelWajid/iptv_validated_list/main/playlist.m3u")
            )
        }
        return discovered.take(3)
    }

    private fun discoverPublicApiDirectoryCount(): Int {
        val readme = fetchText(PUBLIC_APIS_README_URL) ?: return 0
        val relevantSections = setOf("Sports & Fitness", "Video", "Entertainment", "Music", "News", "Anime")
        var currentSection = ""
        var count = 0
        readme.lineSequence().forEach { line ->
            if (line.startsWith("### ")) {
                currentSection = line.removePrefix("### ").trim()
            } else if (currentSection in relevantSections && line.startsWith("| [")) {
                count++
            }
        }
        return count
    }

    private fun fetchText(url: String): String? = fetchTextWithStatus(url).first

    private fun fetchTextWithStatus(url: String): Pair<String?, String?> {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BeyondLive/1.0 (Android; IPTVDiscovery)")
                .header("Accept", "application/json, text/plain, audio/x-mpegurl, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    null to "HTTP ${resp.code}"
                } else {
                    val body = resp.body?.string()?.takeIf { it.isNotBlank() }
                    body to (if (body == null) "Empty response" else null)
                }
            }
        } catch (e: Throwable) {
            null to (e.message ?: "Network error")
        }
    }

    private fun stableSourceId(repo: String, canonicalId: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$repo|$canonicalId|$url".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "src_$hex"
    }
}
