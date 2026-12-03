package com.example.live.portraits

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale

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
