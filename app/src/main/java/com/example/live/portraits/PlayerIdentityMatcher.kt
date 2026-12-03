package com.example.live.portraits

import java.text.Normalizer
import java.util.Locale

object PlayerIdentityMatcher {

    private const val MIN_ACCEPT_SCORE = 50

    private val NON_SOCCER_KEYWORDS = listOf(
        "basketball", "baseball", "american football", "nfl", "nba", "nhl",
        "ice hockey", "field hockey", "cricket", "rugby", "tennis", "golf",
        "mma", "boxing", "motorsport", "formula 1", "cycling", "swimming",
        "track and field", "volleyball", "handball"
    )

    private val PLACEHOLDER_FRAGMENTS = listOf(
        "placeholder",
        "default_player",
        "default-player",
        "no_photo",
        "no-photo",
        "nophoto",
        "silhouette",
        "avatar-default",
        "blank_player",
        "blank-player",
        "mystery",
        "unknown-player",
        "missing_person"
    )

    private val COUNTRY_ALIASES = mapOf(
        "uk" to setOf("united kingdom", "england", "scotland", "wales", "northern ireland", "great britain"),
        "england" to setOf("united kingdom", "uk", "great britain", "english"),
        "usa" to setOf("united states", "united states of america", "us"),
        "united states" to setOf("usa", "us"),
        "south korea" to setOf("korea republic", "republic of korea", "korea"),
        "ivory coast" to setOf("cote d'ivoire", "cote divoire")
    )

    fun normalizeName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val expanded = raw.trim()
            .replace("ø", "o")
            .replace("Ø", "O")
            .replace("ł", "l")
            .replace("Ł", "L")
            .replace("đ", "d")
            .replace("Đ", "D")
            .replace("ß", "ss")
        val nfd = Normalizer.normalize(expanded, Normalizer.Form.NFD)
        val ascii = nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return ascii.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun normalizeAlias(normalized: String): String {
        return normalized
            .replace(Regex("\\bjr\\b"), "junior")
            .replace(Regex("\\bsr\\b"), "senior")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun buildStableInternalId(
        displayName: String,
        espnId: String? = null,
        apiFootballId: String? = null,
        sportmonksId: String? = null,
        theSportsDbId: String? = null
    ): String {
        return when {
            !espnId.isNullOrBlank() && espnId.all { it.isDigit() } -> "espn_$espnId"
            !apiFootballId.isNullOrBlank() && apiFootballId.all { it.isDigit() } -> "apifb_$apiFootballId"
            !sportmonksId.isNullOrBlank() && sportmonksId.all { it.isDigit() } -> "sm_$sportmonksId"
            !theSportsDbId.isNullOrBlank() -> "tsdb_$theSportsDbId"
            else -> "name_${normalizeName(displayName).replace(' ', '_')}"
        }
    }

    fun isPlaceholderUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.trim().lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return true
        if (lower.endsWith(".svg") || lower.contains(".svg?")) return true
        return PLACEHOLDER_FRAGMENTS.any { lower.contains(it) }
    }

    fun isSoccerSport(sport: String?): Boolean {
        if (sport.isNullOrBlank()) return true
        val lower = sport.trim().lowercase(Locale.US)
        if (NON_SOCCER_KEYWORDS.any { lower.contains(it) }) return false
        return lower.contains("soccer") || lower.contains("football") || lower.contains("futsal")
    }

    fun scoreCandidate(query: PlayerLookupQuery, candidate: ProviderCandidate): Int {
        if (!candidate.isFreeLicense) return -1000
        if (candidate.base64ImageData.isNullOrBlank() && isPlaceholderUrl(candidate.imageUrl)) return -1000
        if (!isSoccerSport(candidate.sport)) return -1000

        val qNorm = normalizeAlias(normalizeName(query.displayName))
        val cNorm = normalizeAlias(normalizeName(candidate.fullName))
        if (qNorm.isBlank() || cNorm.isBlank()) return -1000

        val qTokens = qNorm.split(" ").filter { it.isNotBlank() }
        val cTokens = cNorm.split(" ").filter { it.isNotBlank() }

        var score = 0

        // Provider-specific ID match
        val idMatched = when (candidate.provider) {
            PortraitProviderId.ESPN -> !query.espnId.isNullOrBlank() && query.espnId == candidate.providerPlayerId
            PortraitProviderId.API_FOOTBALL -> !query.apiFootballId.isNullOrBlank() && query.apiFootballId == candidate.providerPlayerId
            PortraitProviderId.SPORTMONKS -> !query.sportmonksId.isNullOrBlank() && query.sportmonksId == candidate.providerPlayerId
            PortraitProviderId.THESPORTSDB -> !query.theSportsDbId.isNullOrBlank() && query.theSportsDbId == candidate.providerPlayerId
            PortraitProviderId.FOOTBALL_API_NET -> !query.footballApiNetId.isNullOrBlank() && query.footballApiNetId == candidate.providerPlayerId
            PortraitProviderId.WIKIMEDIA_WIKIDATA -> !query.wikidataId.isNullOrBlank() && query.wikidataId == candidate.providerPlayerId
        }
        if (idMatched) score += 60

        // Name match
        val nameScore = when {
            qNorm == cNorm -> 60
            qTokens.size >= 2 && qTokens.all { qt -> cTokens.contains(qt) } -> 52
            cTokens.size >= 2 && cTokens.all { ct -> qTokens.contains(ct) } -> 52
            isInitialLastMatch(qTokens, cTokens) || isInitialLastMatch(cTokens, qTokens) -> 45
            qTokens.size == 1 && cTokens.contains(qTokens[0]) && idMatched -> 40
            else -> -1000
        }
        if (nameScore < 0) return -1000
        score += nameScore

        // DOB verification (strict mismatch guard)
        val qDob = extractIsoDate(query.dateOfBirth)
        val cDob = extractIsoDate(candidate.dateOfBirth)
        if (qDob != null && cDob != null) {
            if (qDob == cDob) {
                score += 30
            } else if (qDob.take(4) == cDob.take(4)) {
                score += 10
            } else {
                return -1000
            }
        }

        // Nationality check
        val qNat = normalizeName(query.nationality)
        val cNat = normalizeName(candidate.nationality)
        if (qNat.isNotBlank() && cNat.isNotBlank() && nationalitiesCompatible(qNat, cNat)) {
            score += 20
        }

        // Club check
        val qClub = normalizeClub(query.clubName)
        val cClub = normalizeClub(candidate.clubName)
        if (qClub.isNotBlank() && cClub.isNotBlank()) {
            val qClubTokens = qClub.split(" ").filter { it.length > 2 }
            val cClubTokens = cClub.split(" ").filter { it.length > 2 }
            if (qClub == cClub || qClubTokens.any { cClubTokens.contains(it) }) {
                score += 25
            }
        }

        return score
    }

    fun selectBestCandidate(
        query: PlayerLookupQuery,
        candidates: List<ProviderCandidate>
    ): ProviderCandidate? {
        return candidates
            .map { it to scoreCandidate(query, it) }
            .filter { it.second >= MIN_ACCEPT_SCORE }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun isInitialLastMatch(shortTokens: List<String>, fullTokens: List<String>): Boolean {
        if (shortTokens.size < 2 || fullTokens.size < 2) return false
        val firstShort = shortTokens.first()
        val lastShort = shortTokens.last()
        val firstFull = fullTokens.first()
        val lastFull = fullTokens.last()
        return firstShort.length == 1 &&
            firstFull.startsWith(firstShort) &&
            lastShort == lastFull
    }

    private fun extractIsoDate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val m = Regex("(\\d{4}-\\d{2}-\\d{2})").find(raw)
        return m?.groupValues?.getOrNull(1)
    }

    private fun normalizeClub(raw: String?): String {
        return normalizeName(raw)
            .replace(Regex("\\b(fc|cf|sc|ac|as|cd|real|club)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun nationalitiesCompatible(a: String, b: String): Boolean {
        if (a == b || a.contains(b) || b.contains(a)) return true
        val aliasA = COUNTRY_ALIASES[a].orEmpty()
        val aliasB = COUNTRY_ALIASES[b].orEmpty()
        return aliasA.contains(b) || aliasB.contains(a)
    }
}
