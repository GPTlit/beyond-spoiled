package com.example.live.domain.usecases

import com.example.live.data.api.ArabicSportsCatalog
import com.example.live.data.models.LiveChannel
import java.util.Locale

object LiveChannelDirectoryFilter {
    const val FEATURED_CHANNEL_DISPLAY_LIMIT = 60
    const val SEARCH_CHANNEL_DISPLAY_LIMIT = 120
    const val PICKER_CHANNEL_LIMIT = 150

    fun matchesCategory(channel: LiveChannel, selectedCategory: String): Boolean {
        return when {
            selectedCategory.equals("All", ignoreCase = true) -> true
            selectedCategory.equals("Arabic Sports", ignoreCase = true) ->
                channel.isArabic && (channel.isSports || channel.isFootball || ArabicSportsCatalog.isHighlightedArabicSports(channel))
            selectedCategory.equals("International Sports", ignoreCase = true) ->
                !channel.isArabic && (channel.isSports || channel.isFootball)
            selectedCategory.equals("Working", ignoreCase = true) ->
                channel.playbackStatus == ArabicSportsCatalog.STATUS_WORKING
            selectedCategory.equals("Unavailable", ignoreCase = true) ->
                channel.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE ||
                    channel.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED ||
                    !channel.isPlayableInApp
            selectedCategory.equals("Football", ignoreCase = true) -> channel.isFootball
            selectedCategory.equals("Sports", ignoreCase = true) -> channel.isSports || channel.isFootball
            selectedCategory.equals("Favorites", ignoreCase = true) -> channel.isFavorite
            selectedCategory.equals("Recent", ignoreCase = true) -> channel.lastWatchedAtMs > 0L
            ArabicSportsCatalog.COUNTRY_REGION_FILTERS.any { it.equals(selectedCategory, ignoreCase = true) } ->
                matchesRegion(channel, selectedCategory)
            channel.category.equals(selectedCategory, ignoreCase = true) -> true
            channel.providerId != "prov_beyond_cms" && selectedCategory.equals("beIN SPORTS", ignoreCase = true) ->
                channel.name.contains("bein", ignoreCase = true) || channel.category.contains("bein", ignoreCase = true)
            channel.providerId != "prov_beyond_cms" && selectedCategory.equals("MBC", ignoreCase = true) ->
                channel.name.contains("mbc", ignoreCase = true) || channel.category.contains("mbc", ignoreCase = true)
            channel.providerId != "prov_beyond_cms" && ChannelCategoryGrouper.inferSimilarityCategory(
                channelName = channel.name,
                rawCategory = channel.category,
                isArabic = channel.isArabic,
                isSports = channel.isSports,
                isFootball = channel.isFootball
            ).equals(selectedCategory, ignoreCase = true) -> true
            else -> false
        }
    }

    fun matchesRegion(channel: LiveChannel, selectedRegion: String): Boolean {
        if (selectedRegion.isBlank() || selectedRegion.equals("All Regions", ignoreCase = true)) return true
        val bucket = ArabicSportsCatalog.countryRegionBucket(channel.countryCode, channel.isArabic)
        return bucket.equals(selectedRegion, ignoreCase = true) ||
            channel.countryName?.equals(selectedRegion, ignoreCase = true) == true
    }

    fun matchesLanguage(channel: LiveChannel, selectedLanguage: String): Boolean {
        if (selectedLanguage.isBlank() || selectedLanguage.equals("All Languages", ignoreCase = true)) return true
        return when {
            selectedLanguage.equals("Arabic", ignoreCase = true) ->
                channel.isArabic ||
                    channel.languageCode.equals("ara", ignoreCase = true) ||
                    channel.languageCode.equals("ar", ignoreCase = true) ||
                    channel.languageName.equals("Arabic", ignoreCase = true)
            selectedLanguage.equals("English", ignoreCase = true) ->
                channel.languageCode.equals("eng", ignoreCase = true) ||
                    channel.languageCode.equals("en", ignoreCase = true) ||
                    channel.languageName.equals("English", ignoreCase = true)
            selectedLanguage.equals("French", ignoreCase = true) ->
                channel.languageCode.equals("fra", ignoreCase = true) ||
                    channel.languageCode.equals("fre", ignoreCase = true) ||
                    channel.languageCode.equals("fr", ignoreCase = true) ||
                    channel.languageName.equals("French", ignoreCase = true)
            selectedLanguage.equals("Spanish", ignoreCase = true) ->
                channel.languageCode.equals("spa", ignoreCase = true) ||
                    channel.languageCode.equals("es", ignoreCase = true) ||
                    channel.languageName.equals("Spanish", ignoreCase = true)
            else ->
                channel.languageName.equals(selectedLanguage, ignoreCase = true) ||
                    channel.languageCode.equals(selectedLanguage, ignoreCase = true)
        }
    }

    fun selectDisplayedChannels(
        allChannels: List<LiveChannel>,
        selectedCategory: String,
        searchQuery: String,
        selectedRegion: String = "All Regions",
        selectedLanguage: String = "All Languages",
        featuredLimit: Int = FEATURED_CHANNEL_DISPLAY_LIMIT,
        searchLimit: Int = SEARCH_CHANNEL_DISPLAY_LIMIT
    ): List<LiveChannel> {
        if (allChannels.isEmpty()) return emptyList()
        val q = searchQuery.trim().lowercase(Locale.US)
        val allowNonPlayableByDefault = selectedCategory.equals("Unavailable", ignoreCase = true) ||
            selectedCategory.equals("Favorites", ignoreCase = true) ||
            selectedCategory.equals("Recent", ignoreCase = true)

        if (q.isEmpty()) {
            if (selectedCategory.equals("Recent", ignoreCase = true)) {
                return allChannels.asSequence()
                    .filter { it.lastWatchedAtMs > 0L && matchesRegion(it, selectedRegion) && matchesLanguage(it, selectedLanguage) }
                    .sortedByDescending { it.lastWatchedAtMs }
                    .take(featuredLimit)
                    .toList()
            }
            if (selectedCategory.equals("Favorites", ignoreCase = true)) {
                return allChannels.asSequence()
                    .filter { it.isFavorite && matchesRegion(it, selectedRegion) && matchesLanguage(it, selectedLanguage) }
                    .sortedBy { it.name }
                    .take(searchLimit)
                    .toList()
            }

            val scored = ArrayList<Pair<Int, LiveChannel>>(minOf(allChannels.size, 256))
            for (ch in allChannels) {
                if (!matchesCategory(ch, selectedCategory)) continue
                if (!matchesRegion(ch, selectedRegion)) continue
                if (!matchesLanguage(ch, selectedLanguage)) continue
                if (!allowNonPlayableByDefault && ch.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) continue
                scored.add(featuredTier(ch) to ch)
            }
            if (scored.isEmpty()) return emptyList()

            scored.sortWith(
                compareBy<Pair<Int, LiveChannel>> { it.first }
                    .thenBy { ArabicSportsCatalog.importedPriorityOrderRank(it.second) }
                    .thenBy { ArabicSportsCatalog.extendedPriorityOrderRank(it.second) }
                    .thenBy { !it.second.isPlayableInApp }
                    .thenByDescending { it.second.playbackStatus == ArabicSportsCatalog.STATUS_WORKING }
                    .thenBy { it.second.logoUrl.isNullOrBlank() }
                    .thenBy { it.second.name }
            )
            return scored.asSequence().take(featuredLimit).map { it.second }.toList()
        }

        val matches = ArrayList<Pair<Int, LiveChannel>>(64)
        val spacedQ = " $q"
        for (ch in allChannels) {
            if (!matchesCategory(ch, selectedCategory)) continue
            if (!matchesRegion(ch, selectedRegion)) continue
            if (!matchesLanguage(ch, selectedLanguage)) continue
            if (!allowNonPlayableByDefault && ch.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) continue

            val nameLower = ch.name.lowercase(Locale.US)
            val origLower = ch.originalName?.lowercase(Locale.US).orEmpty()
            val countryLower = ch.countryName?.lowercase(Locale.US).orEmpty()
            val langLower = ch.languageName?.lowercase(Locale.US).orEmpty()

            val rank = when {
                nameLower == q || origLower == q -> 0
                nameLower.startsWith(q) || origLower.startsWith(q) -> 1
                nameLower.contains(spacedQ) || origLower.contains(spacedQ) -> 2
                nameLower.contains(q) || origLower.contains(q) -> 3
                ch.category.lowercase(Locale.US).contains(q) ||
                    countryLower.contains(q) ||
                    langLower.contains(q) ||
                    ch.sourceRepo.lowercase(Locale.US).contains(q) -> 4
                else -> continue
            }
            matches.add(rank to ch)
        }
        if (matches.isEmpty()) return emptyList()

        matches.sortWith(
            compareBy<Pair<Int, LiveChannel>> { it.first }
                .thenByDescending { it.second.isFavorite }
                .thenByDescending { it.second.playbackStatus == ArabicSportsCatalog.STATUS_WORKING }
                .thenBy { !it.second.isPlayableInApp }
                .thenBy { it.second.logoUrl.isNullOrBlank() }
                .thenBy { it.second.name }
        )
        return matches.asSequence().take(searchLimit).map { it.second }.toList()
    }

    fun countMatchingChannels(
        allChannels: List<LiveChannel>,
        selectedCategory: String,
        searchQuery: String,
        selectedRegion: String = "All Regions",
        selectedLanguage: String = "All Languages"
    ): Int {
        if (allChannels.isEmpty()) return 0
        val q = searchQuery.trim().lowercase(Locale.US)
        val allowNonPlayableByDefault = selectedCategory.equals("Unavailable", ignoreCase = true) ||
            selectedCategory.equals("Favorites", ignoreCase = true) ||
            selectedCategory.equals("Recent", ignoreCase = true)

        if (q.isEmpty()) {
            if (selectedCategory.equals("Recent", ignoreCase = true)) {
                return allChannels.count {
                    it.lastWatchedAtMs > 0L && matchesRegion(it, selectedRegion) && matchesLanguage(it, selectedLanguage)
                }
            }
            if (selectedCategory.equals("Favorites", ignoreCase = true)) {
                return allChannels.count {
                    it.isFavorite && matchesRegion(it, selectedRegion) && matchesLanguage(it, selectedLanguage)
                }
            }
            var count = 0
            for (ch in allChannels) {
                if (!matchesCategory(ch, selectedCategory)) continue
                if (!matchesRegion(ch, selectedRegion)) continue
                if (!matchesLanguage(ch, selectedLanguage)) continue
                if (!allowNonPlayableByDefault && ch.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) continue
                count++
            }
            return count
        }

        val spacedQ = " $q"
        var count = 0
        for (ch in allChannels) {
            if (!matchesCategory(ch, selectedCategory)) continue
            if (!matchesRegion(ch, selectedRegion)) continue
            if (!matchesLanguage(ch, selectedLanguage)) continue
            if (!allowNonPlayableByDefault && ch.playbackStatus == ArabicSportsCatalog.STATUS_UNSUPPORTED) continue

            val nameLower = ch.name.lowercase(Locale.US)
            val origLower = ch.originalName?.lowercase(Locale.US).orEmpty()
            val countryLower = ch.countryName?.lowercase(Locale.US).orEmpty()
            val langLower = ch.languageName?.lowercase(Locale.US).orEmpty()

            val matched = nameLower.contains(q) || origLower.contains(q) ||
                nameLower.contains(spacedQ) || origLower.contains(spacedQ) ||
                ch.category.lowercase(Locale.US).contains(q) ||
                countryLower.contains(q) ||
                langLower.contains(q) ||
                ch.sourceRepo.lowercase(Locale.US).contains(q)
            if (matched) count++
        }
        return count
    }

    fun searchAllChannels(
        allChannels: List<LiveChannel>,
        query: String,
        limit: Int = 40
    ): List<LiveChannel> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty() || allChannels.isEmpty()) return emptyList()
        return selectDisplayedChannels(
            allChannels = allChannels,
            selectedCategory = "All",
            searchQuery = q,
            searchLimit = limit
        )
    }

    fun selectPickerChannels(
        allChannels: List<LiveChannel>,
        activeChannel: LiveChannel? = null,
        limit: Int = PICKER_CHANNEL_LIMIT
    ): List<LiveChannel> {
        val curated = selectDisplayedChannels(
            allChannels = allChannels,
            selectedCategory = "All",
            searchQuery = "",
            featuredLimit = limit
        )
        if (activeChannel == null || curated.any { it.id == activeChannel.id }) {
            return curated
        }
        return (listOf(activeChannel) + curated).take(limit)
    }

    private fun featuredTier(ch: LiveChannel): Int {
        val importedRank = ArabicSportsCatalog.importedPriorityOrderRank(ch)
        if (importedRank != Int.MAX_VALUE) {
            return -200 + importedRank
        }
        val extendedRank = ArabicSportsCatalog.extendedPriorityOrderRank(ch)
        if (extendedRank != Int.MAX_VALUE) {
            return -200 + extendedRank
        }
        if (com.example.live.data.api.ImportedPriorityChannelsProvider.isExtraAssetChannel(ch)) {
            return -150
        }
        if (ch.isFavorite) return -100
        if (ch.lastWatchedAtMs > 0L) return -50
        if (ch.playbackStatus == ArabicSportsCatalog.STATUS_UNAVAILABLE) return 200
        val pRank = ArabicSportsCatalog.priorityBroadcasterRank(ch)
        if (pRank < 100) {
            return if (ch.playbackStatus == ArabicSportsCatalog.STATUS_WORKING) pRank else pRank + 10
        }
        val hasLogo = !ch.logoUrl.isNullOrBlank()
        if (ArabicSportsCatalog.isFamousNonSportsChannel(ch.name, ch.tvgId, ch.category)) return 105
        if (ch.isArabic && (ch.isFootball || ch.isSports)) return 110
        if (ch.isFootball && hasLogo) return 115
        if (ch.isSports && hasLogo) return 120
        if (hasLogo) return 125
        if (ch.isFootball || ch.isSports) return 130
        return 140
    }
}
