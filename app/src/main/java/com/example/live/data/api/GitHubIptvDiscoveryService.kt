package com.example.live.data.api

import com.example.live.data.database.ChannelSourceEntity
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class RepoPlaylistSpec(
    val id: String,
    val repoLabel: String,
    val url: String
)

data class GitHubDiscoveryBundle(
    val unifiedChannels: List<UnifiedChannelEntity>,
    val sources: List<ChannelSourceEntity>,
    val liveChannels: List<LiveChannel>,
    val repoCounts: Map<String, Int>
)

/**
 * Discovers real, publicly hosted IPTV M3U streams from:
 * 1. iptv-org/iptv curated regional & sports playlists (sports, Arabic, Qatar, Saudi, UAE, Egypt, Morocco)
 * 2. AdeelWajid/iptv_validated_list
 */
class GitHubIptvDiscoveryService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    companion object {
        const val ARABIC_SPORTS_PROVIDER_ID = "prov_arabic_sports_curated"
        const val ARABIC_SPORTS_PROVIDER_NAME = "Arabic Sports & Global FTA (iptv-org + Validated GitHub)"
        const val REPO_IPTV_ORG = "iptv-org/iptv"
        const val REPO_ADEEL_WAJID = "AdeelWajid/iptv_validated_list"
        const val REPO_PUBLIC_APIS = "public-apis/public-apis"
        private const val PUBLIC_APIS_README_URL =
            "https://raw.githubusercontent.com/public-apis/public-apis/master/README.md"

        val CURATED_IPTV_ORG_M3US = listOf(
            RepoPlaylistSpec("iptv_org_sports", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/sports.m3u"),
            RepoPlaylistSpec("iptv_org_ara", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/languages/ara.m3u"),
            RepoPlaylistSpec("iptv_org_movies", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/movies.m3u"),
            RepoPlaylistSpec("iptv_org_entertainment", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/entertainment.m3u"),
            RepoPlaylistSpec("iptv_org_kids", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/kids.m3u"),
            RepoPlaylistSpec("iptv_org_news", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/news.m3u"),
            RepoPlaylistSpec("iptv_org_documentary", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/categories/documentary.m3u"),
            RepoPlaylistSpec("iptv_org_qa", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/qa.m3u"),
            RepoPlaylistSpec("iptv_org_sa", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/sa.m3u"),
            RepoPlaylistSpec("iptv_org_ae", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/ae.m3u"),
            RepoPlaylistSpec("iptv_org_eg", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/eg.m3u"),
            RepoPlaylistSpec("iptv_org_ma", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/ma.m3u"),
            RepoPlaylistSpec("iptv_org_us", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/us.m3u"),
            RepoPlaylistSpec("iptv_org_uk", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/countries/uk.m3u"),
            RepoPlaylistSpec("iptv_org_index", REPO_IPTV_ORG, "https://iptv-org.github.io/iptv/index.m3u")
        )

        private const val ADEEL_CONTENTS_API =
            "https://api.github.com/repos/AdeelWajid/iptv_validated_list/contents"
        private val ADEEL_FALLBACK_RAW_URLS = listOf(
            "https://raw.githubusercontent.com/AdeelWajid/iptv_validated_list/main/playlist.m3u",
            "https://raw.githubusercontent.com/AdeelWajid/iptv_validated_list/main/streams.m3u",
            "https://raw.githubusercontent.com/AdeelWajid/iptv_validated_list/main/iptv.m3u"
        )
    }

    suspend fun discoverAll(): GitHubDiscoveryBundle = withContext(Dispatchers.IO) {
        val specs = mutableListOf<RepoPlaylistSpec>()
        specs.addAll(CURATED_IPTV_ORG_M3US)
        val adeelUrls = discoverAdeelWajidPlaylistUrls()
        adeelUrls.forEachIndexed { idx, url ->
            specs.add(RepoPlaylistSpec("adeel_$idx", REPO_ADEEL_WAJID, url))
        }

        val fetchedLists = coroutineScope {
            specs.map { spec ->
                async(Dispatchers.IO) {
                    val text = fetchText(spec.url)
                    if (text.isNullOrBlank()) {
                        spec to emptyList()
                    } else {
                        spec to M3uParser.parseText(text, ARABIC_SPORTS_PROVIDER_ID)
                    }
                }
            }.awaitAll()
        }

        val repoCounts = linkedMapOf<String, Int>()
        val allSources = mutableListOf<ChannelSourceEntity>()
        val unifiedById = linkedMapOf<String, UnifiedChannelEntity>()
        ArabicSportsCatalog.curatedArabicSportsSpecs.forEach { unifiedById[it.canonicalId] = it }

        val liveChannels = mutableListOf<LiveChannel>()
        val seenUrls = HashSet<String>()

        fetchedLists.forEach { (spec, parsed) ->
            repoCounts[spec.repoLabel] = (repoCounts[spec.repoLabel] ?: 0) + parsed.size
            parsed.forEach { ch ->
                val canonicalId = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId)
                val existingUnified = unifiedById[canonicalId]
                val isArabicSports = existingUnified?.isArabicSports == true || ArabicSportsCatalog.isHighlightedArabicSports(ch)
                val isSports = ch.isSports || ch.isFootball || isArabicSports || spec.id == "iptv_org_sports"
                val isFamousTv = ArabicSportsCatalog.isFamousNonSportsChannel(ch.name, ch.tvgId, ch.category)
                val normalizedCategory = ArabicSportsCatalog.inferChannelCategory(
                    name = ch.name,
                    rawCategory = ch.category,
                    isSports = isSports,
                    isFootball = ch.isFootball || isArabicSports
                )

                if (existingUnified == null) {
                    unifiedById[canonicalId] = UnifiedChannelEntity(
                        canonicalId = canonicalId,
                        displayName = ch.name,
                        category = normalizedCategory,
                        logoUrl = ch.logoUrl,
                        epgChannelId = ch.tvgId,
                        isArabicSports = isArabicSports,
                        isBeinNetwork = ArabicSportsCatalog.isArabicBeinChannel(ch),
                        isOfficialFreeToAir = !ArabicSportsCatalog.isArabicBeinChannel(ch),
                        priorityRank = when {
                            isArabicSports -> 45
                            isFamousTv -> 65
                            else -> 120
                        }
                    )
                } else if (existingUnified.logoUrl.isNullOrBlank() && !ch.logoUrl.isNullOrBlank()) {
                    unifiedById[canonicalId] = existingUnified.copy(logoUrl = ch.logoUrl)
                }

                val cleanUrl = ch.streamUrl.trim()
                val sourceType = when {
                    cleanUrl.contains(".m3u8", ignoreCase = true) -> "HLS"
                    cleanUrl.contains(".mpd", ignoreCase = true) -> "DASH"
                    else -> "TS"
                }
                allSources.add(
                    ChannelSourceEntity(
                        sourceId = stableSourceId(spec.repoLabel, canonicalId, cleanUrl),
                        canonicalChannelId = canonicalId,
                        channelName = ch.name,
                        streamUrl = cleanUrl,
                        sourceRepo = spec.repoLabel,
                        sourceType = sourceType,
                        userAgent = ch.userAgent,
                        referer = ch.referer,
                        validationStatus = "UNVERIFIED"
                    )
                )

                if (seenUrls.add(cleanUrl)) {
                    liveChannels.add(
                        ch.copy(
                            providerId = ARABIC_SPORTS_PROVIDER_ID,
                            category = normalizedCategory,
                            isSports = isSports,
                            isFootball = ch.isFootball || isArabicSports
                        )
                    )
                }
            }
        }

        // Also register official beIN CONNECT MENA links as source options (never disguised as direct HLS)
        ArabicSportsCatalog.officialBeinChannels.forEach { spec ->
            allSources.add(
                ChannelSourceEntity(
                    sourceId = "src_official_${spec.canonicalId}",
                    canonicalChannelId = spec.canonicalId,
                    channelName = spec.displayName,
                    streamUrl = "official://${spec.officialWatchUrl}",
                    sourceRepo = "Official beIN CONNECT",
                    sourceType = "OFFICIAL_LINK",
                    validationStatus = if (spec.isFreeToAir) "WORKING" else "UNVERIFIED"
                )
            )
        }

        val publicApiEntriesCount = discoverPublicApiDirectoryCount()
        if (publicApiEntriesCount > 0) {
            repoCounts[REPO_PUBLIC_APIS] = publicApiEntriesCount
        }

        val fullChannels = ArabicSportsCatalog.sortHighlightedChannels(liveChannels).take(25_000)
        val keptSources = allSources.distinctBy { it.sourceId }.take(30_000)

        GitHubDiscoveryBundle(
            unifiedChannels = unifiedById.values.toList(),
            sources = keptSources,
            liveChannels = fullChannels,
            repoCounts = repoCounts
        )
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

    private fun discoverAdeelWajidPlaylistUrls(): List<String> {
        val discovered = mutableListOf<String>()
        val contentsJson = fetchText(ADEEL_CONTENTS_API)
        if (!contentsJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(contentsJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").lowercase()
                    val dlUrl = obj.optString("download_url")
                    if (dlUrl.isNotBlank() && (name.endsWith(".m3u") || name.endsWith(".m3u8"))) {
                        discovered.add(dlUrl)
                    }
                }
            }
        }
        return if (discovered.isNotEmpty()) discovered.take(4) else ADEEL_FALLBACK_RAW_URLS
    }

    private fun fetchText(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BeyondLive/1.0 (Android; IPTVDiscovery)")
                .header("Accept", "application/json, text/plain, audio/x-mpegurl, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun stableSourceId(repo: String, canonicalId: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$repo|$canonicalId|$url".toByteArray())
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "src_$hex"
    }
}
