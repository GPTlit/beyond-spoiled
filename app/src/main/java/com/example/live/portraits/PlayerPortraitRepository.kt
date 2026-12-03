package com.example.live.portraits

import com.example.live.data.database.LiveCredentialVault
import com.example.live.data.database.PlayerPortraitDao
import com.example.live.data.database.PlayerPortraitEntity
import com.example.live.data.models.MatchPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class PlayerPortraitRepository(
    private val dao: PlayerPortraitDao,
    private val cache: PlayerPortraitCache,
    private val credentialVault: LiveCredentialVault,
    httpClient: OkHttpClient = defaultHttpClient,
    private val espnSource: EspnAthletePortraitSource = EspnAthletePortraitSource(httpClient),
    private val apiFootballSource: ApiFootballPortraitSource = ApiFootballPortraitSource(httpClient),
    private val sportmonksSource: SportmonksPortraitSource = SportmonksPortraitSource(httpClient),
    private val footballApiNetSource: FootballApiNetPortraitSource = FootballApiNetPortraitSource(httpClient),
    private val theSportsDbSource: TheSportsDbPortraitSource = TheSportsDbPortraitSource(httpClient),
    private val wikimediaSource: WikimediaWikidataPortraitSource = WikimediaWikidataPortraitSource(httpClient),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(14, TimeUnit.SECONDS)
                .build()
        }
    }

    private val inFlightMutex = Mutex()
    private val inFlightRequests = HashMap<String, CompletableDeferred<ResolvedPortrait>>()
    private val batchSemaphore = Semaphore(permits = 4)

    suspend fun resolvePortrait(
        query: PlayerLookupQuery,
        forceRefresh: Boolean = false
    ): ResolvedPortrait {
        val stableKey = query.internalPlayerId.ifBlank {
            PlayerIdentityMatcher.buildStableInternalId(
                displayName = query.displayName,
                espnId = query.espnId,
                apiFootballId = query.apiFootballId,
                sportmonksId = query.sportmonksId,
                theSportsDbId = query.theSportsDbId
            )
        }
        val normalizedName = PlayerIdentityMatcher.normalizeName(query.displayName)
        val now = clockMs()

        if (!forceRefresh) {
            val cached = findCachedEntry(stableKey, normalizedName, query)
            if (cached != null && cached.expiresAtMs > now) {
                if (cached.status == PortraitStatus.VERIFIED.name &&
                    cache.isLocalCacheValid(cached.localThumbPath, cached.localFullPath)
                ) {
                    return cached.toDomain()
                }
                if (cached.status == PortraitStatus.MISSING.name) {
                    return cached.toDomain()
                }
            }
        }

        // Coalesce duplicate in-flight resolutions for the same player
        var isOwner = false
        val deferred = inFlightMutex.withLock {
            val existing = inFlightRequests[stableKey]
            if (existing != null) {
                existing
            } else {
                isOwner = true
                CompletableDeferred<ResolvedPortrait>().also { inFlightRequests[stableKey] = it }
            }
        }

        if (!isOwner) {
            return deferred.await()
        }

        return try {
            val resolved = withContext(Dispatchers.IO) {
                performWaterfallResolution(query.copy(internalPlayerId = stableKey), normalizedName)
            }
            deferred.complete(resolved)
            resolved
        } catch (t: Throwable) {
            val fallback = ResolvedPortrait(
                internalPlayerId = stableKey,
                displayName = query.displayName,
                status = PortraitStatus.MISSING
            )
            deferred.complete(fallback)
            fallback
        } finally {
            inFlightMutex.withLock {
                inFlightRequests.remove(stableKey)
            }
        }
    }

    suspend fun resolveBatch(
        queries: List<PlayerLookupQuery>
    ): Map<String, ResolvedPortrait> = coroutineScope {
        queries.distinctBy { it.internalPlayerId }.map { q ->
            async(Dispatchers.IO) {
                batchSemaphore.withPermit {
                    q.internalPlayerId to resolvePortrait(q)
                }
            }
        }.awaitAll().toMap()
    }

    suspend fun searchPlayers(
        queryText: String,
        localKnownPlayers: List<MatchPlayer> = emptyList()
    ): List<PlayerSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = queryText.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val normQuery = PlayerIdentityMatcher.normalizeName(trimmed)

        val localMatches = localKnownPlayers.filter {
            PlayerIdentityMatcher.normalizeName(it.name).contains(normQuery)
        }.map { p ->
            PlayerSearchResult(
                internalPlayerId = p.id,
                displayName = p.name,
                position = p.position,
                clubName = p.teamName,
                nationality = p.nationality,
                dateOfBirth = p.dateOfBirth,
                jerseyNumber = p.jerseyNumber,
                photoUrl = p.photoUrl,
                espnId = p.id.takeIf { it.all(Char::isDigit) },
                goals = p.goals,
                assists = p.assists,
                appearances = p.appearances
            )
        }

        val lookup = PlayerLookupQuery(
            internalPlayerId = "search_${normQuery.replace(' ', '_')}",
            displayName = trimmed
        )
        val apiFbKey = credentialVault.getFootballApiKey()
        val sportmonksToken = credentialVault.getSportmonksApiToken()
        val theSportsDbKey = credentialVault.getTheSportsDbApiKey()

        val remoteCandidates = coroutineScope {
            val espnDef = async { runCatching { espnSource.searchCandidates(lookup) }.getOrDefault(emptyList()) }
            val tsdbDef = async { runCatching { theSportsDbSource.searchCandidates(lookup, theSportsDbKey) }.getOrDefault(emptyList()) }
            val apiFbDef = async {
                if (apiFbKey.isNotBlank()) runCatching { apiFootballSource.searchCandidates(lookup, apiFbKey) }.getOrDefault(emptyList())
                else emptyList()
            }
            val smDef = async {
                if (sportmonksToken.isNotBlank()) runCatching { sportmonksSource.searchCandidates(lookup, sportmonksToken) }.getOrDefault(emptyList())
                else emptyList()
            }
            espnDef.await() + apiFbDef.await() + smDef.await() + tsdbDef.await()
        }.filter {
            PlayerIdentityMatcher.isSoccerSport(it.sport) &&
                !PlayerIdentityMatcher.isPlaceholderUrl(it.imageUrl)
        }

        val remoteResults = remoteCandidates.map { c ->
            val stableId = PlayerIdentityMatcher.buildStableInternalId(
                displayName = c.fullName,
                espnId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.ESPN },
                apiFootballId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.API_FOOTBALL },
                sportmonksId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.SPORTMONKS },
                theSportsDbId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.THESPORTSDB }
            )
            PlayerSearchResult(
                internalPlayerId = stableId,
                displayName = c.fullName,
                position = c.position.orEmpty(),
                clubName = c.clubName,
                nationality = c.nationality,
                dateOfBirth = c.dateOfBirth,
                photoUrl = c.imageUrl,
                espnId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.ESPN },
                apiFootballId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.API_FOOTBALL },
                sportmonksId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.SPORTMONKS },
                theSportsDbId = c.providerPlayerId.takeIf { c.provider == PortraitProviderId.THESPORTSDB }
            )
        }

        (localMatches + remoteResults)
            .distinctBy { PlayerIdentityMatcher.normalizeName(it.displayName) }
            .take(15)
    }

    private suspend fun findCachedEntry(
        stableKey: String,
        normalizedName: String,
        query: PlayerLookupQuery
    ): PlayerPortraitEntity? {
        dao.findByInternalId(stableKey)?.let { return it }
        query.espnId?.takeIf { it.isNotBlank() }?.let { id ->
            dao.findByEspnId(id)?.let { return it }
        }
        query.apiFootballId?.takeIf { it.isNotBlank() }?.let { id ->
            dao.findByApiFootballId(id)?.let { return it }
        }
        if (normalizedName.isNotBlank()) {
            val byName = dao.findByNormalizedName(normalizedName)
            val matched = byName.firstOrNull { entry ->
                val clubOk = query.clubName.isNullOrBlank() || entry.clubName.isNullOrBlank() ||
                    PlayerIdentityMatcher.normalizeName(entry.clubName) == PlayerIdentityMatcher.normalizeName(query.clubName)
                clubOk
            }
            if (matched != null) return matched
        }
        return null
    }

    private suspend fun performWaterfallResolution(
        query: PlayerLookupQuery,
        normalizedName: String
    ): ResolvedPortrait {
        val now = clockMs()
        var espnId = query.espnId
        var apiFootballId = query.apiFootballId
        var sportmonksId = query.sportmonksId
        var theSportsDbId = query.theSportsDbId
        var footballApiNetId = query.footballApiNetId
        var wikidataId = query.wikidataId

        suspend fun tryStoreCandidate(candidate: ProviderCandidate): ResolvedPortrait? {
            when (candidate.provider) {
                PortraitProviderId.ESPN -> espnId = espnId ?: candidate.providerPlayerId
                PortraitProviderId.API_FOOTBALL -> apiFootballId = apiFootballId ?: candidate.providerPlayerId
                PortraitProviderId.SPORTMONKS -> sportmonksId = sportmonksId ?: candidate.providerPlayerId
                PortraitProviderId.THESPORTSDB -> theSportsDbId = theSportsDbId ?: candidate.providerPlayerId
                PortraitProviderId.FOOTBALL_API_NET -> footballApiNetId = footballApiNetId ?: candidate.providerPlayerId
                PortraitProviderId.WIKIMEDIA_WIKIDATA -> wikidataId = wikidataId ?: candidate.providerPlayerId
            }

            val savedFiles = when {
                !candidate.base64ImageData.isNullOrBlank() ->
                    cache.storeBase64Image(query.internalPlayerId, candidate.base64ImageData)
                !candidate.imageUrl.isNullOrBlank() ->
                    cache.downloadAndStoreImage(query.internalPlayerId, candidate.imageUrl)
                else -> null
            } ?: return null

            val entity = PlayerPortraitEntity(
                internalPlayerId = query.internalPlayerId,
                normalizedName = normalizedName,
                displayName = query.displayName,
                dateOfBirth = query.dateOfBirth ?: candidate.dateOfBirth,
                nationality = query.nationality ?: candidate.nationality,
                clubName = query.clubName ?: candidate.clubName,
                espnId = espnId,
                apiFootballId = apiFootballId,
                sportmonksId = sportmonksId,
                theSportsDbId = theSportsDbId,
                footballApiNetId = footballApiNetId,
                wikidataId = wikidataId,
                status = PortraitStatus.VERIFIED.name,
                sourceProvider = candidate.provider.name,
                remoteUrl = candidate.imageUrl,
                localThumbPath = savedFiles.thumbPath,
                localFullPath = savedFiles.fullPath,
                attribution = candidate.attribution,
                licenseName = candidate.licenseName,
                fetchedAtMs = now,
                expiresAtMs = now + PlayerPortraitCache.HIT_TTL_MS
            )
            dao.upsertPortrait(entity)
            return entity.toDomain()
        }

        // Fast path: if match summary/roster already supplied a direct photo URL, validate and store it
        if (!PlayerIdentityMatcher.isPlaceholderUrl(query.existingPhotoUrl)) {
            val fastCandidate = ProviderCandidate(
                provider = PortraitProviderId.ESPN,
                providerPlayerId = query.espnId ?: query.internalPlayerId,
                fullName = query.displayName,
                sport = "Soccer",
                dateOfBirth = query.dateOfBirth,
                nationality = query.nationality,
                clubName = query.clubName,
                imageUrl = query.existingPhotoUrl,
                attribution = "ESPN",
                isFreeLicense = true
            )
            tryStoreCandidate(fastCandidate)?.let { return it }
        }

        // 1. ESPN Athlete Search & CDN
        val espnBest = PlayerIdentityMatcher.selectBestCandidate(
            query,
            runCatching { espnSource.searchCandidates(query) }.getOrDefault(emptyList())
        )
        if (espnBest != null) {
            tryStoreCandidate(espnBest)?.let { return it }
        }

        // 2. API-Football v3 (if API_FOOTBALL_KEY configured)
        val apiFbKey = credentialVault.getFootballApiKey()
        if (apiFbKey.isNotBlank()) {
            val afBest = PlayerIdentityMatcher.selectBestCandidate(
                query,
                runCatching { apiFootballSource.searchCandidates(query, apiFbKey) }.getOrDefault(emptyList())
            )
            if (afBest != null) {
                tryStoreCandidate(afBest)?.let { return it }
            }
        }

        // 3. Sportmonks v3 (if SPORTMONKS_API_TOKEN configured)
        val smToken = credentialVault.getSportmonksApiToken()
        if (smToken.isNotBlank()) {
            val smBest = PlayerIdentityMatcher.selectBestCandidate(
                query,
                runCatching { sportmonksSource.searchCandidates(query, smToken) }.getOrDefault(emptyList())
            )
            if (smBest != null) {
                tryStoreCandidate(smBest)?.let { return it }
            }
        }

        // 4. FootballAPI.net (if FOOTBALL_API_NET_KEY configured)
        val fanKey = credentialVault.getFootballApiNetKey()
        if (fanKey.isNotBlank()) {
            val fanBest = PlayerIdentityMatcher.selectBestCandidate(
                query,
                runCatching { footballApiNetSource.searchCandidates(query, fanKey) }.getOrDefault(emptyList())
            )
            if (fanBest != null) {
                tryStoreCandidate(fanBest)?.let { return it }
            }
        }

        // 5. TheSportsDB v1 (supports configured key or public key "3")
        val tsdbKey = credentialVault.getTheSportsDbApiKey()
        val tsdbBest = PlayerIdentityMatcher.selectBestCandidate(
            query,
            runCatching { theSportsDbSource.searchCandidates(query, tsdbKey) }.getOrDefault(emptyList())
        )
        if (tsdbBest != null) {
            tryStoreCandidate(tsdbBest)?.let { return it }
        }

        // 6. Secondary fallback: Wikimedia Commons & Wikidata
        val wikiBest = PlayerIdentityMatcher.selectBestCandidate(
            query,
            runCatching { wikimediaSource.searchCandidates(query) }.getOrDefault(emptyList())
        )
        if (wikiBest != null) {
            tryStoreCandidate(wikiBest)?.let { return it }
        }

        // Negative cache entry (7-day TTL)
        val missEntity = PlayerPortraitEntity(
            internalPlayerId = query.internalPlayerId,
            normalizedName = normalizedName,
            displayName = query.displayName,
            dateOfBirth = query.dateOfBirth,
            nationality = query.nationality,
            clubName = query.clubName,
            espnId = espnId,
            apiFootballId = apiFootballId,
            sportmonksId = sportmonksId,
            theSportsDbId = theSportsDbId,
            footballApiNetId = footballApiNetId,
            wikidataId = wikidataId,
            status = PortraitStatus.MISSING.name,
            fetchedAtMs = now,
            expiresAtMs = now + PlayerPortraitCache.MISS_TTL_MS
        )
        dao.upsertPortrait(missEntity)
        return missEntity.toDomain()
    }

    private fun PlayerPortraitEntity.toDomain(): ResolvedPortrait {
        val prov = sourceProvider?.let { runCatching { PortraitProviderId.valueOf(it) }.getOrNull() }
        val st = runCatching { PortraitStatus.valueOf(status) }.getOrDefault(PortraitStatus.MISSING)
        return ResolvedPortrait(
            internalPlayerId = internalPlayerId,
            displayName = displayName,
            status = st,
            sourceProvider = prov,
            remoteUrl = remoteUrl,
            localThumbPath = localThumbPath,
            localFullPath = localFullPath,
            attribution = attribution,
            licenseName = licenseName,
            espnId = espnId,
            apiFootballId = apiFootballId,
            sportmonksId = sportmonksId,
            theSportsDbId = theSportsDbId,
            footballApiNetId = footballApiNetId,
            wikidataId = wikidataId
        )
    }
}
