package com.example.live.portraits

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

class EspnAthletePortraitSource(
    private val client: OkHttpClient,
    private val searchBaseUrl: String = "https://site.web.api.espn.com/apis/common/v3/search",
    private val headshotCdnBase: String = "https://a.espncdn.com/i/headshots/soccer/players/full"
) {
    fun searchCandidates(query: PlayerLookupQuery): List<ProviderCandidate> {
        val candidates = mutableListOf<ProviderCandidate>()

        val espnNumericId = query.espnId?.takeIf { it.all { ch -> ch.isDigit() } }
        if (espnNumericId != null) {
            val directUrl = "$headshotCdnBase/$espnNumericId.png"
            candidates.add(
                ProviderCandidate(
                    provider = PortraitProviderId.ESPN,
                    providerPlayerId = espnNumericId,
                    fullName = query.displayName,
                    sport = "Soccer",
                    dateOfBirth = query.dateOfBirth,
                    nationality = query.nationality,
                    clubName = query.clubName,
                    imageUrl = directUrl,
                    attribution = "ESPN",
                    isFreeLicense = true
                )
            )
        }

        val cleanQuery = PlayerIdentityMatcher.normalizeName(query.displayName)
        if (cleanQuery.isBlank()) return candidates

        val url = searchBaseUrl.toHttpUrl().newBuilder()
            .addQueryParameter("query", query.displayName.trim())
            .addQueryParameter("type", "player")
            .addQueryParameter("sport", "soccer")
            .addQueryParameter("limit", "8")
            .build()

        val body = executeGet(url.toString()) ?: return candidates
        candidates.addAll(parseSearchJson(body))
        return candidates
    }

    internal fun parseSearchJson(rawJson: String): List<ProviderCandidate> {
        return try {
            val root = JSONObject(rawJson)
            val items = root.optJSONArray("items") ?: return emptyList()
            val out = mutableListOf<ProviderCandidate>()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("displayName").ifBlank { obj.optString("name") }.ifBlank { continue }
                val sport = obj.optString("sport").ifBlank { "Soccer" }
                val headshot = obj.optJSONObject("headshot")?.optString("href")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("headshot").takeIf { it.startsWith("http") }
                    ?: if (id.all { it.isDigit() }) "$headshotCdnBase/$id.png" else null
                val teamName = obj.optJSONArray("teamRelationships")
                    ?.optJSONObject(0)
                    ?.optJSONObject("core")
                    ?.optString("displayName")
                    ?.takeIf { it.isNotBlank() }
                    ?: obj.optJSONObject("team")?.optString("displayName")?.takeIf { it.isNotBlank() }
                val nationality = obj.optString("citizenship").takeIf { it.isNotBlank() }
                val dob = obj.optString("dateOfBirth").takeIf { it.isNotBlank() }
                val pos = obj.optString("position").takeIf { it.isNotBlank() }

                out.add(
                    ProviderCandidate(
                        provider = PortraitProviderId.ESPN,
                        providerPlayerId = id,
                        fullName = name,
                        sport = sport,
                        dateOfBirth = dob,
                        nationality = nationality,
                        clubName = teamName,
                        position = pos,
                        imageUrl = headshot,
                        attribution = "ESPN",
                        isFreeLicense = true
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeGet(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootballApp/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}

class ApiFootballPortraitSource(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://v3.football.api-sports.io",
    private val mediaBaseUrl: String = "https://media.api-sports.io/football/players"
) {
    fun searchCandidates(query: PlayerLookupQuery, apiKey: String): List<ProviderCandidate> {
        if (apiKey.isBlank()) return emptyList()
        val out = mutableListOf<ProviderCandidate>()

        val directId = query.apiFootballId?.takeIf { it.all { ch -> ch.isDigit() } }
        if (directId != null) {
            val profileUrl = "$baseUrl/players/profiles".toHttpUrl().newBuilder()
                .addQueryParameter("player", directId)
                .build()
            executeGet(profileUrl.toString(), apiKey)?.let { raw ->
                out.addAll(parseProfilesJson(raw))
            }
            if (out.isEmpty()) {
                out.add(
                    ProviderCandidate(
                        provider = PortraitProviderId.API_FOOTBALL,
                        providerPlayerId = directId,
                        fullName = query.displayName,
                        sport = "Soccer",
                        dateOfBirth = query.dateOfBirth,
                        nationality = query.nationality,
                        clubName = query.clubName,
                        imageUrl = "$mediaBaseUrl/$directId.png",
                        attribution = "API-Football",
                        isFreeLicense = true
                    )
                )
            }
        }

        val lastName = PlayerIdentityMatcher.normalizeName(query.displayName)
            .split(" ")
            .lastOrNull { it.length >= 3 }
            ?: query.displayName.trim()

        val searchUrl = "$baseUrl/players/profiles".toHttpUrl().newBuilder()
            .addQueryParameter("search", lastName)
            .build()
        executeGet(searchUrl.toString(), apiKey)?.let { raw ->
            out.addAll(parseProfilesJson(raw))
        }
        return out
    }

    internal fun parseProfilesJson(rawJson: String): List<ProviderCandidate> {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("response") ?: return emptyList()
            val out = mutableListOf<ProviderCandidate>()
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val p = entry.optJSONObject("player") ?: entry
                val id = p.optInt("id", 0).takeIf { it > 0 }?.toString()
                    ?: p.optString("id").takeIf { it.isNotBlank() }
                    ?: continue
                val fullName = p.optString("name").ifBlank {
                    listOf(p.optString("firstname"), p.optString("lastname"))
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                }.ifBlank { continue }
                val dob = p.optJSONObject("birth")?.optString("date")?.takeIf { it.isNotBlank() }
                val nationality = p.optString("nationality").takeIf { it.isNotBlank() }
                val photo = p.optString("photo").takeIf { it.isNotBlank() }
                    ?: "$mediaBaseUrl/$id.png"
                val statsArr = entry.optJSONArray("statistics")
                val club = statsArr?.optJSONObject(0)?.optJSONObject("team")?.optString("name")
                    ?.takeIf { it.isNotBlank() }
                val pos = p.optString("position").takeIf { it.isNotBlank() }
                    ?: statsArr?.optJSONObject(0)?.optJSONObject("games")?.optString("position")
                        ?.takeIf { it.isNotBlank() }

                out.add(
                    ProviderCandidate(
                        provider = PortraitProviderId.API_FOOTBALL,
                        providerPlayerId = id,
                        fullName = fullName,
                        sport = "Soccer",
                        dateOfBirth = dob,
                        nationality = nationality,
                        clubName = club,
                        position = pos,
                        imageUrl = photo,
                        attribution = "API-Football",
                        isFreeLicense = true
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeGet(url: String, apiKey: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("x-apisports-key", apiKey.trim())
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}

class SportmonksPortraitSource(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://api.sportmonks.com/v3/football"
) {
    fun searchCandidates(query: PlayerLookupQuery, apiToken: String): List<ProviderCandidate> {
        if (apiToken.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(query.displayName.trim(), "UTF-8").replace("+", "%20")
        val url = "$baseUrl/players/search/$encoded".toHttpUrl().newBuilder()
            .addQueryParameter("api_token", apiToken.trim())
            .addQueryParameter("include", "nationality;teams.team")
            .build()
        val raw = executeGet(url.toString(), apiToken) ?: return emptyList()
        return parsePlayersJson(raw)
    }

    internal fun parsePlayersJson(rawJson: String): List<ProviderCandidate> {
        return try {
            val root = JSONObject(rawJson)
            val data = root.optJSONArray("data") ?: return emptyList()
            val out = mutableListOf<ProviderCandidate>()
            for (i in 0 until data.length()) {
                val p = data.optJSONObject(i) ?: continue
                val id = p.optLong("id", 0L).takeIf { it > 0L }?.toString()
                    ?: p.optString("id").takeIf { it.isNotBlank() }
                    ?: continue
                val name = p.optString("display_name")
                    .ifBlank { p.optString("common_name") }
                    .ifBlank { p.optString("name") }
                    .ifBlank { continue }
                val imagePath = p.optString("image_path").takeIf { it.isNotBlank() } ?: continue
                val dob = p.optString("date_of_birth").takeIf { it.isNotBlank() }
                val nat = p.optJSONObject("nationality")?.optString("name")?.takeIf { it.isNotBlank() }
                val club = p.optJSONArray("teams")
                    ?.optJSONObject(0)
                    ?.optJSONObject("team")
                    ?.optString("name")
                    ?.takeIf { it.isNotBlank() }

                out.add(
                    ProviderCandidate(
                        provider = PortraitProviderId.SPORTMONKS,
                        providerPlayerId = id,
                        fullName = name,
                        sport = "Soccer",
                        dateOfBirth = dob,
                        nationality = nat,
                        clubName = club,
                        imageUrl = imagePath,
                        attribution = "Sportmonks",
                        isFreeLicense = true
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeGet(url: String, apiToken: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", apiToken.trim())
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}

class TheSportsDbPortraitSource(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://www.thesportsdb.com/api/v1/json"
) {
    fun searchCandidates(query: PlayerLookupQuery, apiKey: String): List<ProviderCandidate> {
        val effectiveKey = apiKey.trim().ifBlank { "3" }
        val url = "$baseUrl/$effectiveKey/searchplayers.php".toHttpUrl().newBuilder()
            .addQueryParameter("p", query.displayName.trim())
            .build()
        val raw = executeGet(url.toString()) ?: return emptyList()
        return parseSearchPlayersJson(raw)
    }

    internal fun parseSearchPlayersJson(rawJson: String): List<ProviderCandidate> {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("player") ?: return emptyList()
            val out = mutableListOf<ProviderCandidate>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optString("idPlayer").takeIf { it.isNotBlank() } ?: continue
                val name = p.optString("strPlayer").takeIf { it.isNotBlank() } ?: continue
                val sport = p.optString("strSport").ifBlank { "Soccer" }
                val dob = p.optString("dateBorn").takeIf { it.isNotBlank() }
                val nat = p.optString("strNationality").takeIf { it.isNotBlank() }
                val club = p.optString("strTeam").takeIf { it.isNotBlank() }
                val pos = p.optString("strPosition").takeIf { it.isNotBlank() }
                val photo = p.optString("strCutout").takeIf { !PlayerIdentityMatcher.isPlaceholderUrl(it) }
                    ?: p.optString("strRender").takeIf { !PlayerIdentityMatcher.isPlaceholderUrl(it) }
                    ?: p.optString("strThumb").takeIf { !PlayerIdentityMatcher.isPlaceholderUrl(it) }
                    ?: continue

                out.add(
                    ProviderCandidate(
                        provider = PortraitProviderId.THESPORTSDB,
                        providerPlayerId = id,
                        fullName = name,
                        sport = sport,
                        dateOfBirth = dob,
                        nationality = nat,
                        clubName = club,
                        position = pos,
                        imageUrl = photo,
                        attribution = "TheSportsDB",
                        isFreeLicense = true
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeGet(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootballApp/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}

class FootballApiNetPortraitSource(
    private val client: OkHttpClient,
    private val baseUrl: String = "https://footballapi.net/api/v1"
) {
    fun searchCandidates(query: PlayerLookupQuery, apiKey: String): List<ProviderCandidate> {
        if (apiKey.isBlank()) return emptyList()
        val url = "$baseUrl/players/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query.displayName.trim())
            .build()
        val raw = executeGet(url.toString(), apiKey) ?: return emptyList()
        return parseEnvelopeJson(raw)
    }

    internal fun parseEnvelopeJson(rawJson: String): List<ProviderCandidate> {
        return try {
            val root = JSONObject(rawJson)
            val dataArr = root.optJSONArray("players") ?: root.optJSONArray("data")
            val entries = if (dataArr != null) {
                (0 until dataArr.length()).mapNotNull { dataArr.optJSONObject(it) }
            } else {
                listOfNotNull(root.optJSONObject("data") ?: root)
            }
            entries.mapNotNull { obj ->
                val id = obj.optString("id").ifBlank { obj.optString("player_id") }.ifBlank { "fanet" }
                val name = obj.optString("name").ifBlank { obj.optString("player_name") }.ifBlank { return@mapNotNull null }
                val b64 = obj.optString("image").ifBlank { obj.optString("portrait_base64") }.takeIf { it.isNotBlank() }
                val url = obj.optString("photo_url").takeIf { it.startsWith("http") }
                if (b64 == null && url == null) return@mapNotNull null

                ProviderCandidate(
                    provider = PortraitProviderId.FOOTBALL_API_NET,
                    providerPlayerId = id,
                    fullName = name,
                    sport = obj.optString("sport").ifBlank { "Soccer" },
                    dateOfBirth = obj.optString("dob").takeIf { it.isNotBlank() },
                    nationality = obj.optString("nationality").takeIf { it.isNotBlank() },
                    clubName = obj.optString("club").takeIf { it.isNotBlank() },
                    imageUrl = url,
                    base64ImageData = b64,
                    attribution = "FootballAPI.net",
                    isFreeLicense = true
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun executeGet(url: String, apiKey: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("x-api-key", apiKey.trim())
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}

class WikimediaWikidataPortraitSource(
    private val client: OkHttpClient,
    private val wikidataApiUrl: String = "https://www.wikidata.org/w/api.php",
    private val commonsApiUrl: String = "https://commons.wikimedia.org/w/api.php"
) {
    companion object {
        private const val Q_HUMAN = "Q5"
        private val FOOTBALL_OCCUPATIONS = setOf("Q937857", "Q628099")
    }

    fun searchCandidates(query: PlayerLookupQuery): List<ProviderCandidate> {
        val searchUrl = wikidataApiUrl.toHttpUrl().newBuilder()
            .addQueryParameter("action", "wbsearchentities")
            .addQueryParameter("search", query.displayName.trim())
            .addQueryParameter("language", "en")
            .addQueryParameter("format", "json")
            .addQueryParameter("limit", "6")
            .build()

        val searchRaw = executeGet(searchUrl.toString()) ?: return emptyList()
        val ids = parseWikidataSearchIds(searchRaw)
        if (ids.isEmpty()) return emptyList()

        val entitiesUrl = wikidataApiUrl.toHttpUrl().newBuilder()
            .addQueryParameter("action", "wbgetentities")
            .addQueryParameter("ids", ids.joinToString("|"))
            .addQueryParameter("props", "labels|claims|descriptions")
            .addQueryParameter("languages", "en")
            .addQueryParameter("format", "json")
            .build()

        val entitiesRaw = executeGet(entitiesUrl.toString()) ?: return emptyList()
        val entityHits = parseWikidataEntities(entitiesRaw)
        if (entityHits.isEmpty()) return emptyList()

        val candidates = mutableListOf<ProviderCandidate>()
        for (hit in entityHits) {
            val imageTitle = hit.imageFilename ?: continue
            if (imageTitle.lowercase(Locale.US).endsWith(".svg")) continue

            val commonsUrl = commonsApiUrl.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("titles", "File:$imageTitle")
                .addQueryParameter("prop", "imageinfo")
                .addQueryParameter("iiprop", "url|mime|extmetadata")
                .addQueryParameter("iiurlwidth", "480")
                .addQueryParameter("format", "json")
                .build()

            val commonsRaw = executeGet(commonsUrl.toString()) ?: continue
            val resolvedInfo = parseCommonsImageInfo(commonsRaw) ?: continue
            if (!resolvedInfo.isFreeLicense) continue

            candidates.add(
                ProviderCandidate(
                    provider = PortraitProviderId.WIKIMEDIA_WIKIDATA,
                    providerPlayerId = hit.qid,
                    fullName = hit.label,
                    sport = "Soccer",
                    dateOfBirth = hit.dob,
                    imageUrl = resolvedInfo.imageUrl,
                    attribution = resolvedInfo.attribution ?: "Wikimedia Commons",
                    licenseName = resolvedInfo.licenseName,
                    isFreeLicense = true
                )
            )
        }
        return candidates
    }

    internal data class WikidataEntityHit(
        val qid: String,
        val label: String,
        val dob: String?,
        val imageFilename: String?
    )

    internal data class CommonsImageMeta(
        val imageUrl: String,
        val mime: String,
        val licenseName: String?,
        val attribution: String?,
        val isFreeLicense: Boolean
    )

    internal fun parseWikidataSearchIds(rawJson: String): List<String> {
        return try {
            val arr = JSONObject(rawJson).optJSONArray("search") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.optString("id")?.takeIf { it.startsWith("Q") }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseWikidataEntities(rawJson: String): List<WikidataEntityHit> {
        return try {
            val entitiesObj = JSONObject(rawJson).optJSONObject("entities") ?: return emptyList()
            val out = mutableListOf<WikidataEntityHit>()
            val keys = entitiesObj.keys()
            while (keys.hasNext()) {
                val qid = keys.next()
                val entity = entitiesObj.optJSONObject(qid) ?: continue
                val claims = entity.optJSONObject("claims") ?: continue

                val instanceIds = extractEntityIds(claims, "P31")
                if (Q_HUMAN !in instanceIds) continue

                val occupationIds = extractEntityIds(claims, "P106")
                if (occupationIds.none { it in FOOTBALL_OCCUPATIONS }) continue

                val p18 = claims.optJSONArray("P18")
                    ?.optJSONObject(0)
                    ?.optJSONObject("mainsnak")
                    ?.optJSONObject("datavalue")
                    ?.optString("value")
                    ?.takeIf { it.isNotBlank() }
                    ?: continue

                val label = entity.optJSONObject("labels")
                    ?.optJSONObject("en")
                    ?.optString("value")
                    ?.takeIf { it.isNotBlank() }
                    ?: continue

                val dobRaw = claims.optJSONArray("P569")
                    ?.optJSONObject(0)
                    ?.optJSONObject("mainsnak")
                    ?.optJSONObject("datavalue")
                    ?.optJSONObject("value")
                    ?.optString("time")
                val dob = dobRaw?.let { Regex("(\\d{4}-\\d{2}-\\d{2})").find(it)?.groupValues?.getOrNull(1) }

                out.add(WikidataEntityHit(qid, label, dob, p18))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseCommonsImageInfo(rawJson: String): CommonsImageMeta? {
        return try {
            val pages = JSONObject(rawJson).optJSONObject("query")?.optJSONObject("pages") ?: return null
            val key = pages.keys().asSequence().firstOrNull() ?: return null
            val page = pages.optJSONObject(key) ?: return null
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return null

            val mime = info.optString("mime").lowercase(Locale.US)
            if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") {
                return null
            }

            val ext = info.optJSONObject("extmetadata")
            val licenseShort = ext?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
            val artist = ext?.optJSONObject("Artist")?.optString("value")
                ?.replace(Regex("<[^>]*>"), "")
                ?.trim()
                ?.take(80)
                ?.takeIf { it.isNotBlank() }
            val isFree = isPermissiveLicense(licenseShort)
            val bestUrl = info.optString("thumburl").takeIf { it.isNotBlank() }
                ?: info.optString("url").takeIf { it.isNotBlank() }
                ?: return null

            CommonsImageMeta(
                imageUrl = bestUrl,
                mime = mime,
                licenseName = licenseShort.ifBlank { null },
                attribution = artist,
                isFreeLicense = isFree
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun extractEntityIds(claims: JSONObject, propertyId: String): Set<String> {
        val arr = claims.optJSONArray(propertyId) ?: return emptySet()
        val ids = HashSet<String>()
        for (i in 0 until arr.length()) {
            val id = arr.optJSONObject(i)
                ?.optJSONObject("mainsnak")
                ?.optJSONObject("datavalue")
                ?.optJSONObject("value")
                ?.optString("id")
                ?.takeIf { it.isNotBlank() }
            if (id != null) ids.add(id)
        }
        return ids
    }

    private fun isPermissiveLicense(license: String): Boolean {
        if (license.isBlank()) return true
        val l = license.lowercase(Locale.US)
        if (l.contains("non-free") || l.contains("fair use") || l.contains("copyrighted") || l.contains("all rights reserved")) {
            return false
        }
        return l.contains("cc") || l.contains("public domain") || l.contains("pd") || l.contains("gfdl") || l.contains("attribution")
    }

    private fun executeGet(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "BeyondFootballApp/1.0 (https://github.com/beyond-app)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
