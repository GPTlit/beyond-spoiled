package com.example.live.portraits

import java.io.File

enum class PortraitProviderId(val displayName: String) {
    ESPN("ESPN Athlete Directory"),
    API_FOOTBALL("API-Football v3"),
    SPORTMONKS("Sportmonks v3"),
    FOOTBALL_API_NET("FootballAPI.net"),
    THESPORTSDB("TheSportsDB"),
    WIKIMEDIA_WIKIDATA("Wikimedia Commons")
}

enum class PortraitStatus {
    VERIFIED,
    MISSING
}

data class PlayerLookupQuery(
    val internalPlayerId: String,
    val displayName: String,
    val dateOfBirth: String? = null,
    val nationality: String? = null,
    val clubName: String? = null,
    val espnId: String? = null,
    val apiFootballId: String? = null,
    val sportmonksId: String? = null,
    val theSportsDbId: String? = null,
    val footballApiNetId: String? = null,
    val wikidataId: String? = null,
    val existingPhotoUrl: String? = null
)

data class ProviderCandidate(
    val provider: PortraitProviderId,
    val providerPlayerId: String,
    val fullName: String,
    val sport: String? = "Soccer",
    val dateOfBirth: String? = null,
    val nationality: String? = null,
    val clubName: String? = null,
    val position: String? = null,
    val imageUrl: String? = null,
    val base64ImageData: String? = null,
    val attribution: String? = null,
    val licenseName: String? = null,
    val isFreeLicense: Boolean = true
)

data class ResolvedPortrait(
    val internalPlayerId: String,
    val displayName: String,
    val status: PortraitStatus,
    val sourceProvider: PortraitProviderId? = null,
    val remoteUrl: String? = null,
    val localThumbPath: String? = null,
    val localFullPath: String? = null,
    val attribution: String? = null,
    val licenseName: String? = null,
    val espnId: String? = null,
    val apiFootballId: String? = null,
    val sportmonksId: String? = null,
    val theSportsDbId: String? = null,
    val footballApiNetId: String? = null,
    val wikidataId: String? = null
) {
    fun bestDisplayModel(preferFull: Boolean = false): Any? {
        if (status != PortraitStatus.VERIFIED) return null
        val preferredLocal = if (preferFull) localFullPath ?: localThumbPath else localThumbPath ?: localFullPath
        if (!preferredLocal.isNullOrBlank()) {
            val f = File(preferredLocal)
            if (f.exists() && f.length() > 0L) return f
        }
        return remoteUrl?.takeIf { it.isNotBlank() }
    }
}

data class PlayerSearchResult(
    val internalPlayerId: String,
    val displayName: String,
    val position: String = "",
    val clubName: String? = null,
    val nationality: String? = null,
    val dateOfBirth: String? = null,
    val jerseyNumber: String? = null,
    val photoUrl: String? = null,
    val espnId: String? = null,
    val apiFootballId: String? = null,
    val sportmonksId: String? = null,
    val theSportsDbId: String? = null,
    val wikidataId: String? = null,
    val goals: Int = 0,
    val assists: Int = 0,
    val appearances: Int = 0
)
