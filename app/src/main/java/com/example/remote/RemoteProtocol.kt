package com.example.remote

import android.net.Uri
import org.json.JSONObject

enum class RemoteSection(val wireName: String, val label: String) {
    HOME("HOME", "Home"),
    MOVIES("MOVIES", "Movies"),
    LIVE("LIVE", "Live"),
    ANIME("ANIME", "Anime"),
    DOWNLOADS("DOWNLOADS", "Downloads"),
    PROFILE("PROFILE", "Profile");

    companion object {
        fun fromWire(value: String?): RemoteSection {
            return entries.firstOrNull { it.wireName.equals(value?.trim(), ignoreCase = true) } ?: HOME
        }
    }
}

enum class TouchpadZone {
    UPPER,
    LOWER_LEFT,
    LOWER_RIGHT
}

data class ContextualActionOption(
    val id: String,
    val label: String,
    val isSelected: Boolean = false
)

data class TvRemoteState(
    val tvId: String = "",
    val tvName: String = "Beyond TV",
    val activeSection: RemoteSection = RemoteSection.HOME,
    val activeSubTab: String = "",
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val isPlayingVideo: Boolean = false,
    val isVideoPaused: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val mediaTitle: String = "",
    val volumeLevel: Int = 5,
    val maxVolumeLevel: Int = 15,
    val connectedClientsCount: Int = 0,
    val signedInAccountName: String? = null,
    val audioToPhoneActive: Boolean = false,
    val muteTvSpeakersForAudioBridge: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("tvId", tvId)
        put("tvName", tvName)
        put("activeSection", activeSection.wireName)
        put("activeSubTab", activeSubTab)
        put("isSearchOpen", isSearchOpen)
        put("searchQuery", searchQuery)
        put("isPlayingVideo", isPlayingVideo)
        put("isVideoPaused", isVideoPaused)
        put("playbackSpeed", playbackSpeed.toDouble())
        put("mediaTitle", mediaTitle)
        put("volumeLevel", volumeLevel)
        put("maxVolumeLevel", maxVolumeLevel)
        put("connectedClientsCount", connectedClientsCount)
        if (!signedInAccountName.isNullOrBlank()) {
            put("signedInAccountName", signedInAccountName)
        }
        put("audioToPhoneActive", audioToPhoneActive)
        put("muteTvSpeakersForAudioBridge", muteTvSpeakersForAudioBridge)
        put("timestampMs", timestampMs)
    }

    companion object {
        fun fromJson(json: JSONObject): TvRemoteState {
            return TvRemoteState(
                tvId = json.optString("tvId", ""),
                tvName = json.optString("tvName", "Beyond TV"),
                activeSection = RemoteSection.fromWire(json.optString("activeSection")),
                activeSubTab = json.optString("activeSubTab", ""),
                isSearchOpen = json.optBoolean("isSearchOpen", false),
                searchQuery = json.optString("searchQuery", ""),
                isPlayingVideo = json.optBoolean("isPlayingVideo", false),
                isVideoPaused = json.optBoolean("isVideoPaused", false),
                playbackSpeed = json.optDouble("playbackSpeed", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                mediaTitle = json.optString("mediaTitle", ""),
                volumeLevel = json.optInt("volumeLevel", 5).coerceAtLeast(0),
                maxVolumeLevel = json.optInt("maxVolumeLevel", 15).coerceAtLeast(1),
                connectedClientsCount = json.optInt("connectedClientsCount", 0).coerceAtLeast(0),
                signedInAccountName = json.optString("signedInAccountName", "").takeIf { it.isNotBlank() },
                audioToPhoneActive = json.optBoolean("audioToPhoneActive", false),
                muteTvSpeakersForAudioBridge = json.optBoolean("muteTvSpeakersForAudioBridge", true),
                timestampMs = json.optLong("timestampMs", System.currentTimeMillis())
            )
        }
    }
}

sealed interface RemoteQrPayload {
    data class PairInvite(
        val version: Int,
        val host: String,
        val port: Int,
        val tvId: String,
        val tvName: String,
        val pairingCode: String,
        val expiresAtMs: Long
    ) : RemoteQrPayload {
        fun toUriString(): String {
            return Uri.Builder()
                .scheme("beyond")
                .authority("pair")
                .appendQueryParameter("v", version.toString())
                .appendQueryParameter("host", host)
                .appendQueryParameter("port", port.toString())
                .appendQueryParameter("id", tvId)
                .appendQueryParameter("name", tvName)
                .appendQueryParameter("code", pairingCode)
                .appendQueryParameter("exp", expiresAtMs.toString())
                .build()
                .toString()
        }
    }

    data class AuthSignInRequest(
        val version: Int,
        val sessionId: String,
        val challenge: String,
        val tvId: String,
        val tvName: String,
        val host: String,
        val port: Int,
        val tvEcdhPublicKey: String,
        val expiresAtMs: Long
    ) : RemoteQrPayload {
        fun toUriString(): String {
            return Uri.Builder()
                .scheme("beyond")
                .authority("auth")
                .appendQueryParameter("v", version.toString())
                .appendQueryParameter("sid", sessionId)
                .appendQueryParameter("chal", challenge)
                .appendQueryParameter("id", tvId)
                .appendQueryParameter("tv", tvName)
                .appendQueryParameter("host", host)
                .appendQueryParameter("port", port.toString())
                .appendQueryParameter("pk", tvEcdhPublicKey)
                .appendQueryParameter("exp", expiresAtMs.toString())
                .build()
                .toString()
        }
    }

    data class Expired(val kind: String) : RemoteQrPayload
    data class Invalid(val reason: String) : RemoteQrPayload

    companion object {
        const val PROTOCOL_VERSION = 1

        fun parse(raw: String, nowMs: Long = System.currentTimeMillis()): RemoteQrPayload {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return Invalid("Empty QR code")
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
                ?: return Invalid("Malformed QR code")
            if (!"beyond".equals(uri.scheme, ignoreCase = true)) {
                return Invalid("Not a Beyond QR code")
            }
            val version = uri.getQueryParameter("v")?.toIntOrNull()
                ?: return Invalid("Missing protocol version")
            if (version != PROTOCOL_VERSION) {
                return Invalid("Unsupported protocol version: $version")
            }

            return when (uri.host?.lowercase()) {
                "pair" -> {
                    val host = uri.getQueryParameter("host")?.trim().orEmpty()
                    val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 0
                    val tvId = uri.getQueryParameter("id")?.trim().orEmpty()
                    val tvName = uri.getQueryParameter("name")?.trim()?.ifBlank { "Beyond TV" } ?: "Beyond TV"
                    val code = uri.getQueryParameter("code")?.trim().orEmpty()
                    val exp = uri.getQueryParameter("exp")?.toLongOrNull() ?: 0L
                    if (host.isBlank() || port !in 1..65535 || tvId.isBlank() || code.isBlank()) {
                        Invalid("Incomplete pairing QR payload")
                    } else if (exp > 0L && nowMs > exp) {
                        Expired("pairing")
                    } else {
                        PairInvite(
                            version = version,
                            host = host,
                            port = port,
                            tvId = tvId,
                            tvName = tvName,
                            pairingCode = code,
                            expiresAtMs = exp
                        )
                    }
                }

                "auth" -> {
                    val sid = uri.getQueryParameter("sid")?.trim().orEmpty()
                    val chal = uri.getQueryParameter("chal")?.trim().orEmpty()
                    val tvId = uri.getQueryParameter("id")?.trim().orEmpty()
                    val tvName = uri.getQueryParameter("tv")?.trim()?.ifBlank { "Beyond TV" } ?: "Beyond TV"
                    val host = uri.getQueryParameter("host")?.trim().orEmpty()
                    val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 0
                    val pk = uri.getQueryParameter("pk")?.trim().orEmpty()
                    val exp = uri.getQueryParameter("exp")?.toLongOrNull() ?: 0L
                    if (sid.isBlank() || chal.isBlank() || tvId.isBlank() || host.isBlank() || port !in 1..65535 || pk.isBlank()) {
                        Invalid("Incomplete sign-in QR payload")
                    } else if (exp > 0L && nowMs > exp) {
                        Expired("sign_in")
                    } else {
                        AuthSignInRequest(
                            version = version,
                            sessionId = sid,
                            challenge = chal,
                            tvId = tvId,
                            tvName = tvName,
                            host = host,
                            port = port,
                            tvEcdhPublicKey = pk,
                            expiresAtMs = exp
                        )
                    }
                }

                else -> Invalid("Unknown Beyond QR type")
            }
        }
    }
}

sealed interface RemoteCommand {
    data class NavigateSection(val section: RemoteSection) : RemoteCommand
    data class SelectContextOption(val section: RemoteSection, val optionId: String) : RemoteCommand
    data class UpdateSearchQuery(val query: String, val submit: Boolean = false) : RemoteCommand
    data object NavigateBack : RemoteCommand
    data object NavigateHome : RemoteCommand
    data class TouchMove(val dx: Float, val dy: Float) : RemoteCommand
    data class TouchTap(val zone: TouchpadZone) : RemoteCommand
    data class TwoFingerScroll(
        val dx: Float,
        val dy: Float,
        val phase: String = "move"
    ) : RemoteCommand
    data object MediaPlayPause : RemoteCommand
    data class MediaSeekDelta(val deltaMs: Long) : RemoteCommand
    data class MediaSetSpeed(val speed: Float) : RemoteCommand
    data class VolumeDelta(val deltaSteps: Int) : RemoteCommand
    data class VolumeFraction(val fraction: Float) : RemoteCommand
    data class SetAudioToPhone(val enabled: Boolean, val muteTvSpeakers: Boolean = true) : RemoteCommand

    fun toWireJson(): JSONObject = JSONObject().apply {
        when (this@RemoteCommand) {
            is NavigateSection -> {
                put("type", "nav_section")
                put("section", section.wireName)
            }
            is SelectContextOption -> {
                put("type", "nav_context")
                put("section", section.wireName)
                put("optionId", optionId)
            }
            is UpdateSearchQuery -> {
                put("type", if (submit) "search_submit" else "search_query")
                put("query", query)
            }
            NavigateBack -> put("type", "back")
            NavigateHome -> put("type", "home")
            is TouchMove -> {
                put("type", "touch_move")
                put("dx", dx.toDouble())
                put("dy", dy.toDouble())
            }
            is TouchTap -> {
                put("type", "touch_tap")
                put("zone", zone.name)
            }
            is TwoFingerScroll -> {
                put("type", "two_finger_scroll")
                put("dx", dx.toDouble())
                put("dy", dy.toDouble())
                put("phase", phase)
            }
            MediaPlayPause -> put("type", "media_play_pause")
            is MediaSeekDelta -> {
                put("type", "media_seek_delta")
                put("deltaMs", deltaMs)
            }
            is MediaSetSpeed -> {
                put("type", "media_speed")
                put("speed", speed.toDouble())
            }
            is VolumeDelta -> {
                put("type", "volume_delta")
                put("deltaSteps", deltaSteps)
            }
            is VolumeFraction -> {
                put("type", "volume_fraction")
                put("fraction", fraction.toDouble())
            }
            is SetAudioToPhone -> {
                put("type", "set_audio_to_phone")
                put("enabled", enabled)
                put("muteTvSpeakers", muteTvSpeakers)
            }
        }
    }

    companion object {
        fun fromWireJson(json: JSONObject): RemoteCommand? {
            return when (json.optString("type")) {
                "nav_section" -> NavigateSection(RemoteSection.fromWire(json.optString("section")))
                "nav_context" -> {
                    val opt = json.optString("optionId").trim().take(64)
                    if (opt.isBlank()) null
                    else SelectContextOption(RemoteSection.fromWire(json.optString("section")), opt)
                }
                "search_query" -> UpdateSearchQuery(json.optString("query", "").take(200), submit = false)
                "search_submit" -> UpdateSearchQuery(json.optString("query", "").take(200), submit = true)
                "back" -> NavigateBack
                "home" -> NavigateHome
                "touch_move" -> {
                    val dx = json.optDouble("dx", 0.0).toFloat().coerceIn(-600f, 600f)
                    val dy = json.optDouble("dy", 0.0).toFloat().coerceIn(-600f, 600f)
                    TouchMove(dx, dy)
                }
                "touch_tap" -> {
                    val zone = runCatching { TouchpadZone.valueOf(json.optString("zone")) }
                        .getOrDefault(TouchpadZone.UPPER)
                    TouchTap(zone)
                }
                "two_finger_scroll" -> {
                    val dx = json.optDouble("dx", 0.0).toFloat().coerceIn(-600f, 600f)
                    val dy = json.optDouble("dy", 0.0).toFloat().coerceIn(-600f, 600f)
                    val rawPhase = json.optString("phase", "move").lowercase()
                    val phase = if (rawPhase in setOf("start", "move", "end")) rawPhase else "move"
                    TwoFingerScroll(dx, dy, phase)
                }
                "media_play_pause" -> MediaPlayPause
                "media_seek_delta" -> MediaSeekDelta(json.optLong("deltaMs", 0L).coerceIn(-120_000L, 120_000L))
                "media_speed" -> MediaSetSpeed(json.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 3.0f))
                "volume_delta" -> VolumeDelta(json.optInt("deltaSteps", 0).coerceIn(-10, 10))
                "volume_fraction" -> VolumeFraction(json.optDouble("fraction", 0.5).toFloat().coerceIn(0f, 1f))
                "set_audio_to_phone" -> SetAudioToPhone(
                    enabled = json.optBoolean("enabled", false),
                    muteTvSpeakers = json.optBoolean("muteTvSpeakers", true)
                )
                else -> null
            }
        }
    }
}

sealed interface RemoteConnectionState {
    data object Idle : RemoteConnectionState
    data class Connecting(val tvName: String) : RemoteConnectionState
    data class Connected(val tvId: String, val tvName: String, val host: String, val port: Int) : RemoteConnectionState
    data class Reconnecting(val tvName: String, val attempt: Int) : RemoteConnectionState
    data class Disconnected(val reason: String) : RemoteConnectionState
    data class Error(val message: String) : RemoteConnectionState
}

data class AuthorizedRemoteClient(
    val clientId: String,
    val clientName: String,
    val tokenHashSha256: String,
    val pairedAtMs: Long,
    val isCurrentlyOnline: Boolean = false
)

data class SavedTvDevice(
    val tvId: String,
    val tvName: String,
    val host: String,
    val port: Int,
    val authToken: String,
    val lastConnectedMs: Long
)

data class DiscoveredTvEndpoint(
    val serviceName: String,
    val tvId: String,
    val tvName: String,
    val host: String,
    val port: Int
)

fun contextualOptionsFor(tvState: TvRemoteState): List<ContextualActionOption> {
    return when (tvState.activeSection) {
        RemoteSection.ANIME -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("ANIME", "Anime", isSelected = active != "MANGA"),
                ContextualActionOption("MANGA", "Manga", isSelected = active == "MANGA")
            )
        }
        RemoteSection.LIVE -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("FIXTURES", "Fixtures", isSelected = active == "FIXTURES" || active.isBlank()),
                ContextualActionOption("LIVE_MATCHES", "Live Matches", isSelected = active == "LIVE_MATCHES"),
                ContextualActionOption("ALL_CHANNELS", "Live Channels", isSelected = active == "ALL_CHANNELS")
            )
        }
        RemoteSection.MOVIES -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("POPULAR", "Popular", isSelected = active == "POPULAR" || active.isBlank()),
                ContextualActionOption("NEW_RELEASES", "New Releases", isSelected = active == "NEW_RELEASES")
            )
        }
        RemoteSection.DOWNLOADS -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("OFFLINE", "Offline Library", isSelected = active != "DEVICE_MEDIA"),
                ContextualActionOption("DEVICE_MEDIA", "Device Media", isSelected = active == "DEVICE_MEDIA")
            )
        }
        RemoteSection.PROFILE -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("ACCOUNT", "Account", isSelected = active != "QR_SIGN_IN"),
                ContextualActionOption("QR_SIGN_IN", "Sign-In QR", isSelected = active == "QR_SIGN_IN")
            )
        }
        RemoteSection.HOME -> {
            val active = tvState.activeSubTab.uppercase()
            listOf(
                ContextualActionOption("FOR_YOU", "Featured", isSelected = active != "SEARCH"),
                ContextualActionOption("SEARCH", "Search", isSelected = active == "SEARCH" || tvState.isSearchOpen)
            )
        }
    }
}
