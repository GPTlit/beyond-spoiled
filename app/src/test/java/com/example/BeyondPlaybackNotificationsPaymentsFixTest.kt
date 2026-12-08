package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.beyond.business.AppAnnouncement
import com.example.beyond.business.BeyondBusinessRepository
import com.example.beyond.business.LocalBankMethodConfig
import com.example.beyond.business.NotificationHistoryEntry
import com.example.beyond.business.SupabaseBusinessClient
import com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
import com.example.ui.player.computeIsPreparingStream
import com.example.ui.player.computeShowCenterBufferingOverlay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondPlaybackNotificationsPaymentsFixTest {

    @Test
    fun `player wave overlay hides once active playback starts even before first frame callback`() {
        assertTrue(computeIsPreparingStream(resolvedStreamUri = "", displayError = null))
        assertFalse(computeIsPreparingStream(resolvedStreamUri = "https://cdn.example.com/movie.mp4", displayError = null))

        // Must never show center buffering waves while actively playing audio/video
        assertFalse(
            computeShowCenterBufferingOverlay(
                isPreparingStream = false,
                displayError = null,
                isBuffering = true,
                isPlaying = true,
                controlsVisible = false,
                hasRenderedFirstFrame = false
            )
        )

        // Must hide when controls overlay is visible
        assertFalse(
            computeShowCenterBufferingOverlay(
                isPreparingStream = false,
                displayError = null,
                isBuffering = true,
                isPlaying = false,
                controlsVisible = true,
                hasRenderedFirstFrame = false
            )
        )

        // Genuine paused/stalled rebuffer with hidden controls shows buffering overlay
        assertTrue(
            computeShowCenterBufferingOverlay(
                isPreparingStream = false,
                displayError = null,
                isBuffering = true,
                isPlaying = false,
                controlsVisible = false,
                hasRenderedFirstFrame = true
            )
        )
    }

    @Test
    fun `iso parsers accept postgrest timestamps and exclude pre-signup notifications and announcements`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("beyond_remote_notif_seen_v1", Context.MODE_PRIVATE).edit().clear().commit()

        val signupTs = BeyondRemoteNotificationDispatcher.parseIsoMillis("2026-12-08 10:00:00.123456+00")
        assertNotNull(signupTs)
        assertEquals(signupTs, SupabaseBusinessClient.parseIsoEpochMs("2026-12-08 10:00:00.123456+00"))

        val beforeSignup = NotificationHistoryEntry(
            id = "notif_old",
            categoryKey = "admin_campaign",
            title = "Old Broadcast",
            body = "Sent before signup",
            deepLinkType = "HOME",
            deepLinkId = null,
            status = "SENT",
            sentAt = "2026-12-08T09:55:00Z"
        )
        val unparseable = NotificationHistoryEntry(
            id = "notif_bad_ts",
            categoryKey = "admin_campaign",
            title = "Broken Timestamp",
            body = "Should not fire for new account",
            deepLinkType = "HOME",
            deepLinkId = null,
            status = "SENT",
            sentAt = ""
        )
        val afterSignup = NotificationHistoryEntry(
            id = "notif_new",
            categoryKey = "admin_campaign",
            title = "Post Signup Broadcast",
            body = "Sent after account creation",
            deepLinkType = "HOME",
            deepLinkId = null,
            status = "SENT",
            sentAt = "2026-12-08T10:05:00Z"
        )

        val nowMs = BeyondRemoteNotificationDispatcher.parseIsoMillis("2026-12-08T10:10:00Z")!!
        val count = BeyondRemoteNotificationDispatcher.dispatchUnseenRemoteNotifications(
            context = app,
            entries = listOf(afterSignup, unparseable, beforeSignup),
            nowMs = nowMs,
            minTimestampMs = signupTs,
            userId = "new_user_123"
        )
        assertEquals(1, count)

        val announcements = listOf(
            AppAnnouncement(id = "a_old", title = "Old", body = "Old body", ctaLabel = null, ctaRoute = null, targetTier = "ALL", isActive = true, createdAt = "2026-12-08 08:00:00+00"),
            AppAnnouncement(id = "a_new", title = "New", body = "New body", ctaLabel = null, ctaRoute = null, targetTier = "ALL", isActive = true, createdAt = "2026-12-08 10:01:00+00")
        )
        val filtered = BeyondBusinessRepository.filterAnnouncementsForAccount(announcements, signupTs)
        assertEquals(listOf("a_new"), filtered.map { it.id })
    }

    @Test
    fun `error unwrapper avoids object Object and bank logo encoder produces valid data uri`() = runBlocking<Unit> {
        val nestedObjErr = JSONObject("""{"error":{"message":"Column payment_methods_config missing"}}""")
        assertEquals("Column payment_methods_config missing", SupabaseBusinessClient.extractJsonErrorMessage(nestedObjErr, 400))

        val literalObjErr = JSONObject("""{"error":"[object Object]","details":"Update rejected"}""")
        assertEquals("Update rejected", SupabaseBusinessClient.extractJsonErrorMessage(literalObjErr, 400))

        val fallbackObjErr = JSONObject("""{"error":"[object Object]"}""")
        assertEquals("Request failed (500)", SupabaseBusinessClient.extractJsonErrorMessage(fallbackObjErr, 500))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = BeyondBusinessRepository(app)
        val tmpPng = File(app.cacheDir, "test_bank_logo.png")
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            setPixel(32, 32, Color.BLUE)
        }
        FileOutputStream(tmpPng).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val encodedResult = repo.encodeBankLogoUriToBase64(Uri.fromFile(tmpPng))
        assertTrue(encodedResult.isSuccess)
        val dataUri = encodedResult.getOrThrow()
        assertTrue(dataUri.startsWith("data:image/jpeg;base64,"))

        val methods = listOf(
            LocalBankMethodConfig(
                methodKey = "bankily",
                displayName = "Bankily",
                phone = "26749039",
                whatsappNumber = "+22226749039",
                accountName = "Beyond",
                instructions = "Send via Bankily",
                isEnabled = true,
                logoUrl = dataUri
            )
        )
        val serialized = SupabaseBusinessClient.serializePaymentMethods(methods)
        val parsed = SupabaseBusinessClient.parsePaymentMethods(serialized)
        assertEquals(dataUri, parsed.first { it.methodKey == "bankily" }.logoUrl)
        tmpPng.delete()
    }
}
