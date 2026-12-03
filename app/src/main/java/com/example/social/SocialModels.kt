package com.example.social

import androidx.annotation.Keep
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class PublicProfileDoc(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val displayName: String = "",
    val displayNameLower: String = "",
    val handle: String = "",
    val handleLower: String = "",
    val bio: String? = null,
    val avatarUri: String? = null,
    val discoverable: Boolean = true,
    val favoriteCompetitions: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicLibraryItemDoc(
    @DocumentId val docId: String = "",
    val ownerId: String = "",
    val mediaId: String = "",
    val title: String = "",
    val posterUrl: String? = null,
    val mediaType: String = "MOVIE",
    val favorite: Boolean = false,
    val watchlist: Boolean = false,
    val anticipated: Boolean = false,
    val remindRelease: Boolean = false,
    val discoverable: Boolean = true,
    val rating: Double? = null,
    val comment: String? = null,
    val year: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun resolvedMediaType(): MediaType = when (mediaType.uppercase()) {
        "TV_SHOW" -> MediaType.TV_SHOW
        "ANIME" -> MediaType.ANIME
        else -> MediaType.MOVIE
    }

    fun toMediaItem(): MediaItem = MediaItem(
        id = mediaId.ifBlank { docId },
        imdbId = mediaId.ifBlank { docId },
        title = title,
        type = resolvedMediaType(),
        provider = "Profile",
        posterUrl = posterUrl,
        landscapeUrl = posterUrl,
        year = year.orEmpty(),
        rating = rating?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty()
    )
}

sealed interface SocialUiState<out T> {
    data object Idle : SocialUiState<Nothing>
    data object Loading : SocialUiState<Nothing>
    data class Success<T>(val data: T) : SocialUiState<T>
    data class Error(val message: String) : SocialUiState<Nothing>
}

data class UserPublicBundle(
    val profile: PublicProfileDoc,
    val library: List<PublicLibraryItemDoc>
)
