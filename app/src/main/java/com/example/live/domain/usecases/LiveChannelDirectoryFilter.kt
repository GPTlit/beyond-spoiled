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
            selectedCategory.equals("Football", ignoreCase = true) -> channel.isFootball
            selectedCategory.equals("Sports", ignoreCase = true) -> channel.isSports || channel.isFootball
            selectedCategory.equals("Favorites", ignoreCase = true) -> channel.isFavorite
            selectedCategory.equals("Recent", ignoreCase = true) -> channel.lastWatchedAtMs > 0L
            else -> channel.category.equals(selectedCategory, ignoreCase = true)
        }
    }

    fun selectDisplayedChannels(
        allChannels: List<LiveChannel>,
        selectedCategory: String,
        searchQuery: String,
        featuredLimit: Int = FEATURED_CHANNEL_DISPLAY_LIMIT,
        searchLimit: Int = SEARCH_CHANNEL_DISPLAY_LIMIT
    ): List<LiveChannel> {
        if (allChannels.isEmpty()) return emptyList()
        val q = searchQuery.trim().lowercase(Locale.US)

        if (q.isEmpty()) {
            if (selectedCategory.equals("Recent", ignoreCase = true)) {
                return allChannels.asSequence()
                    .filter { it.lastWatchedAtMs > 0L }
                    .sortedByDescending { it.lastWatchedAtMs }
                    .take(featuredLimit)
                    .toList()
            }
            if (selectedCategory.equals("Favorites", ignoreCase = true)) {
                return allChannels.asSequence()
                    .filter { it.isFavorite }
                    .sortedBy { it.name }
                    .take(searchLimit)
                    .toList()
            }

            val scored = ArrayList<Pair<Int, LiveChannel>>(minOf(allChannels.size, 256))
            for (ch in allChannels) {
                if (!matchesCategory(ch, selectedCategory)) continue
                scored.add(featuredTier(ch) to ch)
            }
            if (scored.isEmpty()) return emptyList()

            scored.sortWith(
                compareBy<Pair<Int, LiveChannel>> { it.first }
                    .thenBy { it.second.streamUrl.startsWith("official://") }
                    .thenBy { it.second.logoUrl.isNullOrBlank() }
                    .thenBy { it.second.name }
            )
            return scored.asSequence().take(featuredLimit).map { it.second }.toList()
        }

        val matches = ArrayList<Pair<Int, LiveChannel>>(64)
        val spacedQ = " $q"
        for (ch in allChannels) {
            if (!matchesCategory(ch, selectedCategory)) continue
            val nameLower = ch.name.lowercase(Locale.US)
            val rank = when {
                nameLower == q -> 0
                nameLower.startsWith(q) -> 1
                nameLower.contains(spacedQ) -> 2
                nameLower.contains(q) -> 3
                ch.category.lowercase(Locale.US).contains(q) -> 4
                else -> continue
            }
            matches.add(rank to ch)
        }
        if (matches.isEmpty()) return emptyList()

        matches.sortWith(
            compareBy<Pair<Int, LiveChannel>> { it.first }
                .thenByDescending { it.second.isFavorite }
                .thenBy { it.second.logoUrl.isNullOrBlank() }
                .thenBy { it.second.streamUrl.startsWith("official://") }
                .thenBy { it.second.name }
        )
        return matches.asSequence().take(searchLimit).map { it.second }.toList()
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
        if (ch.isFavorite) return -100
        if (ch.lastWatchedAtMs > 0L) return -50
        if (ArabicSportsCatalog.isArabicBeinChannel(ch)) return 10
        if (ArabicSportsCatalog.isHighlightedArabicSports(ch)) return 20
        if (ArabicSportsCatalog.isFamousNonSportsChannel(ch.name, ch.tvgId, ch.category)) return 30
        val hasLogo = !ch.logoUrl.isNullOrBlank()
        if (ch.isFootball && hasLogo) return 40
        if (ch.isSports && hasLogo) return 50
        if (hasLogo) return 60
        if (ch.isFootball || ch.isSports) return 70
        return 90
    }
}
