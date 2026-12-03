package com.example.social

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.prefs.AppLanguage
import com.example.prefs.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

class SocialProfileRepository(
    private val context: Context
) {
    private val firestore: FirebaseFirestore? by lazy { resolveFirestore(context) }

    private fun resolveFirestore(ctx: Context): FirebaseFirestore? {
        return try {
            if (FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(ctx)
            }
            val dbId = ctx.getString(R.string.firestore_database_id)
            if (dbId.isNotBlank() && FirebaseApp.getApps(ctx).isNotEmpty()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun requireDb(): FirebaseFirestore {
        return firestore ?: throw IllegalStateException("Cloud database is not configured yet.")
    }

    private fun requireUserId(): String {
        val uid = try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                Firebase.auth.currentUser?.uid
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
        require(!uid.isNullOrBlank()) { "Please sign in with Google first." }
        return uid
    }

    fun handleFirestoreError(
        exception: Throwable,
        operationType: OperationType,
        path: String?
    ): String {
        val causes = generateSequence(exception) { it.cause }
        val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = try {
            if (FirebaseApp.getApps(context).isNotEmpty()) Firebase.auth.currentUser else null
        } catch (_: Throwable) {
            null
        }

        val providerInfoList = currentUser?.providerData?.map { provider ->
            JSONObject().apply {
                put("providerId", provider.providerId)
                put("email", provider.email)
            }
        } ?: emptyList()

        val authInfoJson = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("email", currentUser?.email)
            put("emailVerified", currentUser?.isEmailVerified)
            put("tenantId", currentUser?.tenantId)
            put("providerInfo", JSONArray(providerInfoList))
        }

        val errorInfoJson = JSONObject().apply {
            put("error", rootError.message ?: rootError.toString())
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", authInfoJson)
        }

        val jsonString = errorInfoJson.toString()
        Log.e("FirestoreError", "Firestore Error: $jsonString")
        return jsonString
    }

    fun safeDocId(rawId: String): String {
        val cleaned = rawId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        if (cleaned.length in 1..128 && cleaned.matches(Regex("^[a-zA-Z0-9_\\-]+$"))) {
            return cleaned
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "m_${digest.take(40)}"
    }

    fun normalizeHandle(rawHandle: String, fallbackSeed: String): String {
        val base = rawHandle.trim()
            .removePrefix("@")
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_\\-]"), "_")
            .trim('_')
        val candidate = if (base.length >= 2) base else {
            val seed = fallbackSeed.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
            "user_${seed.take(8).ifBlank { "beyond" }}"
        }
        return candidate.take(32)
    }

    fun observeOwnProfile(uid: String?): Flow<SocialUiState<PublicProfileDoc?>> {
        val db = firestore
        if (uid.isNullOrBlank() || db == null) {
            return flowOf(SocialUiState.Idle)
        }
        val path = "public_profiles/$uid"
        return db.collection("public_profiles")
            .document(uid)
            .snapshots()
            .map<DocumentSnapshot, SocialUiState<PublicProfileDoc?>> { snap ->
                val profile = if (snap.exists()) {
                    snap.toObject(
                        PublicProfileDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
                SocialUiState.Success(profile)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) {
                    throw error
                }
                val root = firestoreError ?: error
                handleFirestoreError(root, OperationType.GET, path)
                emit(SocialUiState.Error(root.localizedMessage ?: "Failed to load profile"))
            }
    }

    fun observeOwnLibrary(uid: String?): Flow<SocialUiState<List<PublicLibraryItemDoc>>> {
        val db = firestore
        if (uid.isNullOrBlank() || db == null) {
            return flowOf(SocialUiState.Success(emptyList()))
        }
        val path = "public_profiles/$uid/library"
        return db.collection("public_profiles")
            .document(uid)
            .collection("library")
            .snapshots()
            .map<_, SocialUiState<List<PublicLibraryItemDoc>>> { snap ->
                val items = snap.documents.mapNotNull { doc ->
                    doc.toObject(
                        PublicLibraryItemDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                SocialUiState.Success(items)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (error is CancellationException && firestoreError == null) {
                    throw error
                }
                val root = firestoreError ?: error
                handleFirestoreError(root, OperationType.LIST, path)
                emit(SocialUiState.Error(root.localizedMessage ?: "Failed to sync profile library"))
            }
    }

    suspend fun ensureUserBootstrapped(
        user: FirebaseUser,
        favoriteCompetitions: Set<String>,
        themeMode: ThemeMode,
        appLanguage: AppLanguage
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = user.uid
        if (uid.isBlank()) return@withContext Result.failure(IllegalArgumentException("Blank user ID"))
        val db = firestore ?: return@withContext Result.success(Unit)
        try {
            val userDocRef = db.collection("users").document(uid)
            val existingUserSnap = userDocRef.get().await()
            if (!existingUserSnap.exists()) {
                val payload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("email", user.email?.take(320)?.takeIf { it.isNotBlank() })
                    put("themeMode", themeMode.name)
                    put("appLanguage", appLanguage.name)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                userDocRef.set(payload).await()
            }

            val profileRef = db.collection("public_profiles").document(uid)
            val existingProfileSnap = profileRef.get().await()
            if (!existingProfileSnap.exists()) {
                val displayName = (user.displayName?.takeIf { it.isNotBlank() } ?: "Beyond Viewer").take(60)
                val handle = normalizeHandle(
                    user.displayName ?: user.email?.substringBefore('@') ?: uid,
                    uid
                )
                val profilePayload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("displayName", displayName)
                    put("displayNameLower", displayName.lowercase(Locale.US))
                    put("handle", handle)
                    put("handleLower", handle.lowercase(Locale.US))
                    put("bio", "Watching movies, series & live matches on Beyond.")
                    put("avatarUri", user.photoUrl?.toString()?.take(1024))
                    put("discoverable", true)
                    put("favoriteCompetitions", favoriteCompetitions.take(30))
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                profileRef.set(profilePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "public_profiles/$uid")
            Result.failure(e)
        }
    }

    suspend fun syncAccountPreferences(
        themeMode: ThemeMode,
        appLanguage: AppLanguage
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "users/$uid"
        return@withContext try {
            val db = requireDb()
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "themeMode" to themeMode.name,
                        "appLanguage" to appLanguage.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "themeMode" to themeMode.name,
                        "appLanguage" to appLanguage.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCustomProfile(
        displayName: String,
        handle: String,
        bio: String,
        avatarUri: String?,
        discoverable: Boolean,
        favoriteCompetitions: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val cleanName = displayName.trim().ifBlank { "Beyond Viewer" }.take(60)
        val cleanHandle = normalizeHandle(handle, uid)
        val cleanBio = bio.trim().take(240)
        val cleanAvatar = avatarUri?.trim()?.take(1024)?.takeIf { it.isNotBlank() }
        val cleanCompetitions = favoriteCompetitions.distinct().take(30)

        val path = "public_profiles/$uid"
        return@withContext try {
            val db = requireDb()
            val ref = db.collection("public_profiles").document(uid)
            val existing = ref.get().await()
            if (!existing.exists()) {
                val payload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("displayName", cleanName)
                    put("displayNameLower", cleanName.lowercase(Locale.US))
                    put("handle", cleanHandle)
                    put("handleLower", cleanHandle.lowercase(Locale.US))
                    put("bio", cleanBio.takeIf { it.isNotBlank() })
                    put("avatarUri", cleanAvatar)
                    put("discoverable", discoverable)
                    put("favoriteCompetitions", cleanCompetitions)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                ref.set(payload).await()
            } else {
                val updates = buildMap<String, Any?> {
                    put("displayName", cleanName)
                    put("displayNameLower", cleanName.lowercase(Locale.US))
                    put("handle", cleanHandle)
                    put("handleLower", cleanHandle.lowercase(Locale.US))
                    put("bio", cleanBio)
                    if (cleanAvatar != null) {
                        put("avatarUri", cleanAvatar)
                    }
                    put("discoverable", discoverable)
                    put("favoriteCompetitions", cleanCompetitions)
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun syncFavoriteCompetitions(competitions: Set<String>): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "public_profiles/$uid"
        return@withContext try {
            val db = requireDb()
            val ref = db.collection("public_profiles").document(uid)
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "favoriteCompetitions" to competitions.take(30),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertLibraryItem(
        item: MediaItem,
        favorite: Boolean? = null,
        watchlist: Boolean? = null,
        anticipated: Boolean? = null,
        remindRelease: Boolean? = null,
        rating: Double? = null,
        comment: String? = null,
        discoverable: Boolean = true
    ): Result<PublicLibraryItemDoc> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val itemKey = safeDocId(item.id.ifBlank { item.imdbId ?: item.title })
        val path = "public_profiles/$uid/library/$itemKey"
        val mediaTypeStr = when (item.type) {
            MediaType.TV_SHOW -> "TV_SHOW"
            MediaType.ANIME -> "ANIME"
            else -> "MOVIE"
        }

        return@withContext try {
            val db = requireDb()
            val ref = db.collection("public_profiles")
                .document(uid)
                .collection("library")
                .document(itemKey)
            val snap = ref.get().await()
            val existing = if (snap.exists()) {
                snap.toObject(PublicLibraryItemDoc::class.java)
            } else {
                null
            }

            val finalFavorite = favorite ?: existing?.favorite ?: false
            val finalWatchlist = watchlist ?: existing?.watchlist ?: false
            val finalAnticipated = anticipated ?: existing?.anticipated ?: false
            val finalRemind = remindRelease ?: existing?.remindRelease ?: false
            val finalRating = (rating ?: existing?.rating)?.coerceIn(0.0, 10.0)
            val finalComment = (comment ?: existing?.comment)?.trim()?.take(1000)?.takeIf { it.isNotBlank() }
            val cleanTitle = item.title.trim().ifBlank { "Untitled" }.take(200)
            val cleanPoster = (item.posterUrl ?: item.landscapeUrl)?.trim()?.take(1024)?.takeIf { it.isNotBlank() }
            val cleanYear = item.year.trim().take(32).takeIf { it.isNotBlank() }

            if (existing == null) {
                val createPayload = buildMap<String, Any?> {
                    put("ownerId", uid)
                    put("mediaId", item.id.ifBlank { itemKey }.take(160))
                    put("title", cleanTitle)
                    put("posterUrl", cleanPoster)
                    put("mediaType", mediaTypeStr)
                    put("favorite", finalFavorite)
                    put("watchlist", finalWatchlist)
                    put("anticipated", finalAnticipated)
                    put("remindRelease", finalRemind)
                    put("discoverable", discoverable)
                    put("rating", finalRating)
                    put("comment", finalComment)
                    put("year", cleanYear)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                ref.set(createPayload).await()
            } else {
                val updatePayload = buildMap<String, Any?> {
                    put("title", cleanTitle)
                    put("posterUrl", cleanPoster)
                    put("mediaType", mediaTypeStr)
                    put("favorite", finalFavorite)
                    put("watchlist", finalWatchlist)
                    put("anticipated", finalAnticipated)
                    put("remindRelease", finalRemind)
                    put("discoverable", discoverable)
                    put("rating", finalRating)
                    put("comment", finalComment ?: "")
                    put("year", cleanYear)
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }
                ref.update(updatePayload).await()
            }

            Result.success(
                PublicLibraryItemDoc(
                    docId = itemKey,
                    ownerId = uid,
                    mediaId = item.id.ifBlank { itemKey },
                    title = cleanTitle,
                    posterUrl = cleanPoster,
                    mediaType = mediaTypeStr,
                    favorite = finalFavorite,
                    watchlist = finalWatchlist,
                    anticipated = finalAnticipated,
                    remindRelease = finalRemind,
                    discoverable = discoverable,
                    rating = finalRating,
                    comment = finalComment,
                    year = cleanYear
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun searchPublicProfiles(query: String): Result<List<PublicProfileDoc>> = withContext(Dispatchers.IO) {
        val db = try {
            requireDb()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "public_profiles"
        val cleanQ = query.trim().removePrefix("@").lowercase(Locale.US)
        return@withContext try {
            val snap = db.collection("public_profiles")
                .whereEqualTo("discoverable", true)
                .limit(30)
                .get()
                .await()

            val docs = snap.documents.mapNotNull { doc ->
                doc.toObject(
                    PublicProfileDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }

            val filtered = if (cleanQ.isBlank()) {
                docs.filter { it.userId != uid }.take(20)
            } else {
                docs.filter { p ->
                    p.handleLower.contains(cleanQ) ||
                        p.displayNameLower.contains(cleanQ) ||
                        (p.bio?.lowercase(Locale.US)?.contains(cleanQ) == true)
                }.sortedByDescending { p ->
                    when {
                        p.handleLower == cleanQ || p.displayNameLower == cleanQ -> 3
                        p.handleLower.startsWith(cleanQ) || p.displayNameLower.startsWith(cleanQ) -> 2
                        else -> 1
                    }
                }
            }
            Result.success(filtered)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchPublicUserBundle(targetUserId: String): Result<UserPublicBundle> = withContext(Dispatchers.IO) {
        val db = try {
            requireDb()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        val profilePath = "public_profiles/$targetUserId"
        return@withContext try {
            val profileSnap = db.collection("public_profiles")
                .document(targetUserId)
                .get()
                .await()
            val profile = profileSnap.toObject(
                PublicProfileDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return@withContext Result.failure(IllegalStateException("Profile not found"))

            val librarySnap = db.collection("public_profiles")
                .document(targetUserId)
                .collection("library")
                .whereEqualTo("discoverable", true)
                .limit(100)
                .get()
                .await()
            val library = librarySnap.documents.mapNotNull { doc ->
                doc.toObject(
                    PublicLibraryItemDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }.sortedByDescending { it.updatedAt?.seconds ?: 0L }

            Result.success(UserPublicBundle(profile = profile, library = library))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, profilePath)
            Result.failure(e)
        }
    }
}
