package com.example.beyond.notifications

import android.content.Context
import com.example.beyond.business.NotificationHistoryEntry
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit

object BeyondRemoteNotificationDispatcher {
    private const val PREFS_NAME = "beyond_remote_notif_seen_v1"
    private const val KEY_SEEN_IDS = "seen_remote_ids"
    private const val KEY_RECENT_FINGERPRINTS = "recent_content_fingerprints"
    private const val MAX_SEEN_IDS = 250
    private val MAX_AGE_MS = TimeUnit.DAYS.toMillis(7)
    private val SELF_DEDUPE_WINDOW_MS = TimeUnit.MINUTES.toMillis(5)

    fun dispatchUnseenRemoteNotifications(
        context: Context,
        entries: List<NotificationHistoryEntry>,
        nowMs: Long = System.currentTimeMillis(),
        minTimestampMs: Long? = null,
        userId: String? = null
    ): Int {
        if (entries.isEmpty()) return 0
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val seenKey = seenKeyForUser(userId)
        val seenIds = (prefs.getStringSet(seenKey, emptySet()) ?: emptySet()).toMutableSet()
        val recentFingerprints = parseRecentFingerprints(
            prefs.getStringSet(KEY_RECENT_FINGERPRINTS, emptySet()) ?: emptySet(),
            nowMs
        )

        var dispatched = 0
        // Oldest unseen first so notifications arrive in chronological order
        for (entry in entries.reversed()) {
            val id = entry.id.trim()
            if (id.isBlank() || seenIds.contains(id)) continue

            val sentAtMs = parseIsoMillis(entry.sentAt)
            if (minTimestampMs != null && minTimestampMs > 0L && (sentAtMs == null || sentAtMs < minTimestampMs)) {
                seenIds.add(id)
                continue
            }
            if (sentAtMs != null && (nowMs - sentAtMs) > MAX_AGE_MS) {
                seenIds.add(id)
                continue
            }

            val dlType = entry.deepLinkType?.takeIf { it.isNotBlank() } ?: "HOME"
            val dlId = entry.deepLinkId.orEmpty()
            val fingerprint = buildFingerprint(entry.title, entry.body, dlType)
            val recentAt = recentFingerprints[fingerprint]
            if (recentAt != null && (nowMs - recentAt) <= SELF_DEDUPE_WINDOW_MS) {
                seenIds.add(id)
                continue
            }

            if (entry.title.isNotBlank() && entry.body.isNotBlank()) {
                BeyondFirebaseMessagingService.showNotification(
                    context = appCtx,
                    title = entry.title,
                    body = entry.body,
                    deepLinkType = dlType,
                    deepLinkTargetId = dlId,
                    category = entry.categoryKey.ifBlank { "admin_campaign" },
                    notificationKey = "remote_$id"
                )
                dispatched++
                recentFingerprints[fingerprint] = nowMs
            }
            seenIds.add(id)
        }

        persistState(prefs, seenKey, seenIds, recentFingerprints)
        return dispatched
    }

    fun dispatchAdminSelfBroadcast(
        context: Context,
        title: String,
        body: String,
        deepLinkType: String,
        deepLinkId: String?,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isBlank() || cleanBody.isBlank()) return
        val appCtx = context.applicationContext
        val dlType = deepLinkType.ifBlank { "HOME" }
        val dlId = deepLinkId.orEmpty()

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val recentFingerprints = parseRecentFingerprints(
            prefs.getStringSet(KEY_RECENT_FINGERPRINTS, emptySet()) ?: emptySet(),
            nowMs
        )
        recentFingerprints[buildFingerprint(cleanTitle, cleanBody, dlType)] = nowMs
        val fpSet = recentFingerprints.entries.map { "${it.key}:${it.value}" }.toSet()
        prefs.edit().putStringSet(KEY_RECENT_FINGERPRINTS, fpSet).apply()

        BeyondFirebaseMessagingService.showNotification(
            context = appCtx,
            title = cleanTitle,
            body = cleanBody,
            deepLinkType = dlType,
            deepLinkTargetId = dlId,
            category = "admin_campaign",
            notificationKey = "admin_self_${nowMs}_${cleanTitle.hashCode()}"
        )
    }

    private fun seenKeyForUser(userId: String?): String {
        val cleanUid = userId?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        return if (cleanUid != null) "${KEY_SEEN_IDS}_$cleanUid" else KEY_SEEN_IDS
    }

    private fun buildFingerprint(title: String, body: String, deepLinkType: String): String {
        return "${title.trim()}|${body.trim()}|${deepLinkType.trim()}".hashCode().toString()
    }

    internal fun parseIsoMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        var normalized = iso.trim()
        if (normalized.length > 10 && normalized[10] == ' ') {
            normalized = normalized.substring(0, 10) + "T" + normalized.substring(11)
        }
        if (Regex(".*[+-]\\d{2}$").matches(normalized)) {
            normalized += ":00"
        }
        return runCatching { Instant.parse(normalized).toEpochMilli() }
            .getOrElse {
                runCatching { OffsetDateTime.parse(normalized).toInstant().toEpochMilli() }.getOrNull()
            }
    }

    private fun parseRecentFingerprints(raw: Set<String>, nowMs: Long): MutableMap<String, Long> {
        val map = mutableMapOf<String, Long>()
        raw.forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val ts = parts[1].toLongOrNull() ?: return@forEach
                if ((nowMs - ts) in 0L..SELF_DEDUPE_WINDOW_MS) {
                    map[parts[0]] = ts
                }
            }
        }
        return map
    }

    private fun persistState(
        prefs: android.content.SharedPreferences,
        seenKey: String,
        seenIds: Set<String>,
        recentFingerprints: Map<String, Long>
    ) {
        val trimmedSeen = if (seenIds.size > MAX_SEEN_IDS) {
            seenIds.toList().takeLast(200).toSet()
        } else {
            seenIds
        }
        val fpSet = recentFingerprints.entries.map { "${it.key}:${it.value}" }.toSet()
        prefs.edit()
            .putStringSet(seenKey, trimmedSeen)
            .putStringSet(KEY_RECENT_FINGERPRINTS, fpSet)
            .apply()
    }
}
