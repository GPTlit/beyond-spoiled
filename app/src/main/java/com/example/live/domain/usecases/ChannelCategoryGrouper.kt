package com.example.live.domain.usecases

import com.example.beyond.business.CmsCategoryConfig
import com.example.beyond.business.CmsLiveChannelsState
import com.example.beyond.business.CmsPublishedChannelConfig
import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import java.util.Locale

data class LiveCategoryFolder(
    val id: String,
    val name: String,
    val slug: String,
    val imageUrl: String = "",
    val iconName: String = "tv",
    val displayOrder: Int = 100,
    val channels: List<LiveChannel> = emptyList()
)

data class LiveCategorizedDirectoryState(
    val folders: List<LiveCategoryFolder> = emptyList(),
    val uncategorizedChannels: List<LiveChannel> = emptyList(),
    val categorizedChannelIds: Set<String> = emptySet()
)

object ChannelCategoryGrouper {
    const val CMS_PROVIDER_ID = "prov_beyond_cms"

    private data class BrandFamilyRule(
        val categoryName: String,
        val slug: String,
        val iconName: String,
        val defaultOrder: Int,
        val tokens: List<String>
    )

    private val brandFamilyRules = listOf(
        BrandFamilyRule("beIN SPORTS", "bein-sports", "sports_soccer", 1, listOf("bein", "be in", "بي ان", "بي إن")),
        BrandFamilyRule("SSC", "ssc", "sports_soccer", 2, listOf("ssc", "saudi sport", "السعودية الرياضية")),
        BrandFamilyRule("Alkass", "alkass", "sports_soccer", 3, listOf("alkass", "al kass", "al-kass", "الكأس", "الكاس")),
        BrandFamilyRule("AD Sports", "ad-sports", "sports_soccer", 4, listOf("ad sport", "abu dhabi sport", "abudhabi sport", "أبوظبي الرياضية", "ابوظبي الرياضية")),
        BrandFamilyRule("Dubai Sports", "dubai-sports", "sports", 5, listOf("dubai sport", "دبي الرياضية")),
        BrandFamilyRule("OnTime Sports", "ontime-sports", "sports_soccer", 6, listOf("ontime sport", "on time sport", "on sport", "اون تايم", "أون تايم")),
        BrandFamilyRule("Arryadia", "arryadia", "sports", 7, listOf("arryadia", "al riyadiya", "riyadiya", "الرياضية")),
        BrandFamilyRule("Sky Sports", "sky-sports", "sports", 8, listOf("sky sport", "skysport")),
        BrandFamilyRule("TNT Sports", "tnt-sports", "sports", 9, listOf("tnt sport", "bt sport")),
        BrandFamilyRule("DAZN", "dazn", "sports", 10, listOf("dazn")),
        BrandFamilyRule("ESPN", "espn", "sports", 11, listOf("espn")),
        BrandFamilyRule("Fox Sports", "fox-sports", "sports", 12, listOf("fox sport")),
        BrandFamilyRule("Eurosport", "eurosport", "sports", 13, listOf("eurosport")),
        BrandFamilyRule("Canal+", "canal-plus", "tv", 14, listOf("canal+", "canal plus")),
        BrandFamilyRule("MBC", "mbc", "tv", 15, listOf("mbc", "ام بي سي", "إم بي سي")),
        BrandFamilyRule("OSN", "osn", "movie", 16, listOf("osn")),
        BrandFamilyRule("Rotana", "rotana", "movie", 17, listOf("rotana", "روتانا")),
        BrandFamilyRule("Shahid", "shahid", "live_tv", 18, listOf("shahid", "شاهد")),
        BrandFamilyRule("Al Jazeera", "al-jazeera", "public", 19, listOf("jazeera", "الجزيرة")),
        BrandFamilyRule("Al Arabiya", "al-arabiya", "public", 20, listOf("alarabiya", "al arabiya", "العربية")),
        BrandFamilyRule("Kids", "kids", "child_care", 21, listOf("spacetoon", "cartoon network", "nickelodeon", "disney", "mbc 3", "mbc3", "kids", "أطفال", "سبيستون")),
        BrandFamilyRule("Documentary", "documentary", "explore", 22, listOf("national geographic", "nat geo", "discovery", "documentary", "وثائقي")),
        BrandFamilyRule("News", "news", "newspaper", 23, listOf("bbc news", "bbc arabic", "cnn", "france 24", "sky news", "euronews", "asharq", "alhadath", "الحدث", "أخبار", "إخبارية"))
    )

    private val genericUnbucketedCategories = setOf(
        "", "general", "all", "live", "live tv", "uncategorized", "none", "other", "misc", "undefined", "channels"
    )

    fun slugForCategoryName(name: String): String {
        val rule = brandFamilyRules.firstOrNull { it.categoryName.equals(name.trim(), ignoreCase = true) }
        if (rule != null) return rule.slug
        val ascii = name.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return if (ascii.length >= 2) ascii else "cat_${name.hashCode().toUInt().toString(36)}"
    }

    fun inferSimilarityCategory(
        channelName: String,
        rawCategory: String = "",
        isArabic: Boolean = false,
        isSports: Boolean = false,
        isFootball: Boolean = false
    ): String {
        val nameNorm = channelName.trim().lowercase(Locale.US)
        val catNorm = rawCategory.trim().lowercase(Locale.US)
        val combined = "$nameNorm $catNorm"

        for (rule in brandFamilyRules) {
            if (rule.tokens.any { token ->
                    if (token == "osn" || token == "ssc" || token == "mbc") {
                        Regex("\\b${Regex.escape(token)}\\b|\\b${Regex.escape(token)}\\d").containsMatchIn(combined)
                    } else {
                        combined.contains(token)
                    }
                }
            ) {
                return rule.categoryName
            }
        }

        val cleanRaw = rawCategory.trim()
        if (cleanRaw.isNotBlank() && cleanRaw.lowercase(Locale.US) !in genericUnbucketedCategories) {
            return when {
                cleanRaw.equals("arabic sports", ignoreCase = true) -> "Arabic Sports"
                cleanRaw.equals("international sports", ignoreCase = true) -> "International Sports"
                cleanRaw.equals("sports", ignoreCase = true) -> if (isArabic) "Arabic Sports" else "International Sports"
                cleanRaw.equals("football", ignoreCase = true) -> if (isArabic) "Arabic Sports" else "International Sports"
                else -> cleanRaw
            }
        }

        if (isArabic && (isSports || isFootball)) return "Arabic Sports"
        if (isSports || isFootball) return "International Sports"
        return ""
    }

    fun buildSimilarityGroupsForAdmin(channels: List<LiveChannel>): Map<String, List<LiveChannel>> {
        return channels
            .asSequence()
            .filter { it.isPlayableInApp }
            .mapNotNull { ch ->
                val inferred = inferSimilarityCategory(
                    channelName = ch.name,
                    rawCategory = ch.category,
                    isArabic = ch.isArabic,
                    isSports = ch.isSports,
                    isFootball = ch.isFootball
                )
                if (inferred.isBlank()) null else inferred to ch
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.distinctBy { ArabicSportsCatalog.normalizeChannelKey(it.name, it.tvgId) } }
            .filterValues { it.isNotEmpty() }
    }

    fun filterVisibleChannels(
        channels: List<LiveChannel>,
        cmsState: CmsLiveChannelsState
    ): List<LiveChannel> {
        if (channels.isEmpty()) return emptyList()

        val suppressedKeys = cmsState.suppressedChannelKeys
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toHashSet()
        val suppressedNames = cmsState.suppressedChannelNames
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toHashSet()

        val publishedByKey = HashSet<String>(cmsState.publishedChannels.size * 2)
        val publishedByName = HashSet<String>(cmsState.publishedChannels.size * 2)
        for (p in cmsState.publishedChannels) {
            if (p.slug.isNotBlank()) publishedByKey.add(p.slug.trim().lowercase(Locale.US))
            publishedByKey.add(ArabicSportsCatalog.normalizeChannelKey(p.name, p.slug).lowercase(Locale.US))
            publishedByName.add(p.name.trim().lowercase(Locale.US))
        }

        val disabledCatNames = cmsState.categories
            .filter { !it.isEnabled }
            .mapTo(HashSet()) { it.name.trim().lowercase(Locale.US) }

        return channels.filter { ch ->
            if (!cmsState.channelsMasterEnabled && ch.providerId != CMS_PROVIDER_ID) {
                return@filter false
            }
            val normKey = ArabicSportsCatalog.normalizeChannelKey(ch.name, ch.tvgId).lowercase(Locale.US)
            val normName = ch.name.trim().lowercase(Locale.US)
            val rawTvg = ch.tvgId?.trim()?.lowercase(Locale.US).orEmpty()

            if (ch.providerId != CMS_PROVIDER_ID) {
                if (normKey in suppressedKeys || (rawTvg.isNotBlank() && rawTvg in suppressedKeys) || normName in suppressedNames) {
                    return@filter false
                }
                if (normKey in publishedByKey || (rawTvg.isNotBlank() && rawTvg in publishedByKey) || normName in publishedByName) {
                    return@filter false
                }
                val chCatLower = ch.category.trim().lowercase(Locale.US)
                val inferredLower = inferSimilarityCategory(
                    channelName = ch.name,
                    rawCategory = ch.category,
                    isArabic = ch.isArabic,
                    isSports = ch.isSports,
                    isFootball = ch.isFootball
                ).lowercase(Locale.US)
                if (chCatLower in disabledCatNames || inferredLower in disabledCatNames) {
                    return@filter false
                }
            } else {
                // Ensure disabled categories also hide CMS channels in disabled category
                val chCatLower = ch.category.trim().lowercase(Locale.US)
                if (chCatLower in disabledCatNames) return@filter false
            }
            true
        }
    }

    fun buildLiveDirectoryFolders(
        visibleChannels: List<LiveChannel>,
        cmsState: CmsLiveChannelsState
    ): LiveCategorizedDirectoryState {
        if (visibleChannels.isEmpty() && cmsState.categories.none { it.isEnabled }) {
            return LiveCategorizedDirectoryState()
        }

        val enabledCmsCatsById = cmsState.categories
            .filter { it.isEnabled && it.name.isNotBlank() }
            .associateBy { it.id }
        val cmsCatsByLowerName = cmsState.categories
            .associateBy { it.name.trim().lowercase(Locale.US) }
        val cmsChannelsByRoomId: Map<String, CmsPublishedChannelConfig> = cmsState.publishedChannels
            .associateBy { "cms_${it.id}" }

        val folderBuckets = LinkedHashMap<String, MutableList<LiveChannel>>()
        val folderMeta = LinkedHashMap<String, CmsCategoryConfig>()

        // Pre-seed enabled CMS categories that actually have or might hold channels
        cmsState.categories
            .filter { it.isEnabled && it.name.isNotBlank() }
            .sortedWith(compareBy<CmsCategoryConfig> { it.displayOrder }.thenBy { it.name })
            .forEach { cat ->
                val key = cat.name.trim().lowercase(Locale.US)
                folderMeta[key] = cat
                folderBuckets.getOrPut(key) { mutableListOf() }
            }

        val uncategorized = mutableListOf<LiveChannel>()
        val categorizedIds = HashSet<String>(visibleChannels.size)

        for (ch in visibleChannels) {
            val cmsCh = if (ch.providerId == CMS_PROVIDER_ID) cmsChannelsByRoomId[ch.id] else null

            val resolvedCategoryName: String? = when {
                cmsCh != null -> {
                    // Explicit admin category assignment or explicit removal (categoryId == null -> outside category)
                    val explicitCatId = cmsCh.categoryId?.takeIf { it.isNotBlank() }
                    if (explicitCatId != null) {
                        val cat = enabledCmsCatsById[explicitCatId]
                        if (cat == null) continue // category is disabled
                        cat.name.trim()
                    } else {
                        // Explicitly removed from category / saved with no category: stays OUTSIDE any category
                        null
                    }
                }
                else -> {
                    val directCatMeta = cmsCatsByLowerName[ch.category.trim().lowercase(Locale.US)]
                    if (directCatMeta != null) {
                        if (!directCatMeta.isEnabled) continue
                        directCatMeta.name.trim()
                    } else {
                        val inferred = inferSimilarityCategory(
                            channelName = ch.name,
                            rawCategory = ch.category,
                            isArabic = ch.isArabic,
                            isSports = ch.isSports,
                            isFootball = ch.isFootball
                        ).ifBlank { ch.category.trim() }
                        val inferredMeta = cmsCatsByLowerName[inferred.lowercase(Locale.US)]
                        if (inferredMeta != null && !inferredMeta.isEnabled) continue
                        inferred.takeIf { it.isNotBlank() && it.lowercase(Locale.US) !in genericUnbucketedCategories }
                    }
                }
            }

            if (resolvedCategoryName.isNullOrBlank()) {
                uncategorized.add(ch)
            } else {
                val bucketKey = resolvedCategoryName.lowercase(Locale.US)
                if (!folderMeta.containsKey(bucketKey)) {
                    val rule = brandFamilyRules.firstOrNull { it.categoryName.equals(resolvedCategoryName, ignoreCase = true) }
                    folderMeta[bucketKey] = CmsCategoryConfig(
                        id = slugForCategoryName(resolvedCategoryName),
                        name = resolvedCategoryName,
                        slug = slugForCategoryName(resolvedCategoryName),
                        iconName = rule?.iconName ?: "tv",
                        displayOrder = rule?.defaultOrder ?: 100,
                        isEnabled = true,
                        imageUrl = ""
                    )
                }
                folderBuckets.getOrPut(bucketKey) { mutableListOf() }.add(ch)
                categorizedIds.add(ch.id)
            }
        }

        val cmsOrderMap = cmsState.publishedChannels.associate { "cms_${it.id}" to it.sortOrder }

        val folders = folderBuckets.entries
            .mapNotNull { (key, list) ->
                if (list.isEmpty()) return@mapNotNull null
                val meta = folderMeta[key] ?: return@mapNotNull null
                val sortedChannels = list.distinctBy { it.id }.sortedWith(
                    compareBy<LiveChannel> { ch ->
                        cmsOrderMap[ch.id]?.takeIf { it > 0 } ?: Int.MAX_VALUE
                    }.thenBy { ch ->
                        if (ch.providerId == CMS_PROVIDER_ID) 0 else 1
                    }.thenBy { ch ->
                        ArabicSportsCatalog.importedPriorityOrderRank(ch)
                    }.thenByDescending { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING }
                        .thenBy { it.name }
                )
                LiveCategoryFolder(
                    id = meta.id,
                    name = meta.name,
                    slug = meta.slug.ifBlank { slugForCategoryName(meta.name) },
                    imageUrl = meta.imageUrl,
                    iconName = meta.iconName,
                    displayOrder = meta.displayOrder,
                    channels = sortedChannels
                )
            }
            .sortedWith(compareBy<LiveCategoryFolder> { it.displayOrder }.thenBy { it.name })

        val sortedUncategorized = uncategorized.distinctBy { it.id }.sortedWith(
            compareBy<LiveChannel> { cmsOrderMap[it.id]?.takeIf { o -> o > 0 } ?: Int.MAX_VALUE }
                .thenBy { if (it.providerId == CMS_PROVIDER_ID) 0 else 1 }
                .thenByDescending { it.isFavorite }
                .thenByDescending { it.playbackStatus == ArabicSportsCatalog.STATUS_WORKING }
                .thenBy { it.name }
        )

        return LiveCategorizedDirectoryState(
            folders = folders,
            uncategorizedChannels = sortedUncategorized,
            categorizedChannelIds = categorizedIds
        )
    }
}
