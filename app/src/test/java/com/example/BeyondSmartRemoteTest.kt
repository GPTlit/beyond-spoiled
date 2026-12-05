package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.bluetooth.BluetoothAudioClassifier
import com.example.bluetooth.BluetoothAudioDeviceItem
import com.example.bluetooth.BluetoothAudioUiState
import com.example.bluetooth.BtBondState
import com.example.bluetooth.BtDiscoverySource
import com.example.live.data.models.LivePlaybackPreferences
import com.example.live.ui.screens.LiveSettingsScreen
import com.example.performance.AdaptiveRuntimeConfig
import com.example.performance.LocalAdaptiveRuntimeConfig
import com.example.remote.AuthApprovalPacket
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.PairedDevicesStore
import com.example.remote.PhoneRemoteWebSocketClient
import com.example.remote.QrCodeCodec
import com.example.remote.RemoteCommand
import com.example.remote.RemoteConnectionState
import com.example.remote.RemoteCrypto
import com.example.remote.RemoteQrPayload
import com.example.remote.RemoteSection
import com.example.remote.RemoteTouchpadLogic
import com.example.remote.TouchpadZone
import com.example.remote.TvAudioFrameCodec
import com.example.remote.TvRemoteState
import com.example.remote.TvRemoteWebSocketServer
import com.example.remote.TvTouchpadInputBridge
import com.example.remote.contextualOptionsFor
import com.example.ui.bluetooth.BluetoothAudioDialogContent
import com.example.ui.home.BeyondHeader
import com.example.ui.navigation.BeyondTvNavigationRail
import com.example.ui.navigation.Screen
import com.example.ui.profile.ProfileScreen
import com.example.ui.remote.QrAuthApprovalDialog
import com.example.ui.remote.RemoteQrScannerScreen
import com.example.ui.remote.SmartRemoteScreen
import com.example.ui.remote.TvPairingQrDialog
import com.example.ui.remote.TvQrOverlayMode
import com.example.ui.remote.TvRemoteCursorOverlay
import com.example.ui.theme.BeyondSpoiledTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeyondSmartRemoteTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun qrPayloadsStrictlySeparatePairingAndAuthAndEnforceExpiry() {
        val now = 1_750_000_000_000L
        val pair = RemoteQrPayload.PairInvite(
            version = RemoteQrPayload.PROTOCOL_VERSION,
            host = "192.168.1.24",
            port = 8765,
            tvId = "tv_living_room",
            tvName = "Living Room TV",
            pairingCode = "ABCD1234",
            expiresAtMs = now + 60_000L
        )
        val parsedPair = RemoteQrPayload.parse(pair.toUriString(), nowMs = now)
        assertTrue(parsedPair is RemoteQrPayload.PairInvite)
        parsedPair as RemoteQrPayload.PairInvite
        assertEquals("192.168.1.24", parsedPair.host)
        assertEquals(8765, parsedPair.port)
        assertEquals("ABCD1234", parsedPair.pairingCode)

        val auth = RemoteQrPayload.AuthSignInRequest(
            version = RemoteQrPayload.PROTOCOL_VERSION,
            sessionId = "sid_123",
            challenge = "chal_xyz",
            tvId = "tv_living_room",
            tvName = "Living Room TV",
            host = "192.168.1.24",
            port = 8765,
            tvEcdhPublicKey = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest",
            expiresAtMs = now + 60_000L
        )
        val authUri = auth.toUriString()
        assertFalse(authUri.contains("password", ignoreCase = true))
        assertFalse(authUri.contains("idToken", ignoreCase = true))
        val parsedAuth = RemoteQrPayload.parse(authUri, nowMs = now)
        assertTrue(parsedAuth is RemoteQrPayload.AuthSignInRequest)

        assertTrue(RemoteQrPayload.parse(pair.toUriString(), nowMs = now + 120_000L) is RemoteQrPayload.Expired)
        assertTrue(RemoteQrPayload.parse(authUri, nowMs = now + 120_000L) is RemoteQrPayload.Expired)
        assertTrue(RemoteQrPayload.parse("https://example.com/not-beyond") is RemoteQrPayload.Invalid)
    }

    @Test
    fun zxingQrBitmapRoundTripDecodesPairingUri() {
        val invite = RemoteQrPayload.PairInvite(
            version = RemoteQrPayload.PROTOCOL_VERSION,
            host = "192.168.1.77",
            port = 9191,
            tvId = "tv_123",
            tvName = "Beyond TV",
            pairingCode = "PAIR9988",
            expiresAtMs = System.currentTimeMillis() + 120_000L
        )
        val uri = invite.toUriString()
        val bitmap = QrCodeCodec.generateQrBitmap(uri, sizePx = 320)
        val decoded = QrCodeCodec.decodeQrFromBitmap(bitmap)
        assertEquals(uri, decoded)
    }

    @Test
    fun ecdhAesGcmChallengeBindingRejectsTampering() {
        val tvKeyPair = RemoteCrypto.generateEcdhKeyPair()
        val phoneKeyPair = RemoteCrypto.generateEcdhKeyPair()
        val sid = "sess_01"
        val challenge = "chal_99"
        val aad = "$sid|$challenge".toByteArray(Charsets.UTF_8)

        val phoneAes = RemoteCrypto.deriveSessionAesKey(
            ownPrivateKey = phoneKeyPair.private,
            peerPublicKey = tvKeyPair.public,
            sessionContext = "$sid:$challenge"
        )
        val secretJson = JSONObject().put("idToken", "google_id_token_sample").toString()
        val (iv, ciphertext) = RemoteCrypto.encryptAesGcm(
            keyBytes = phoneAes,
            plaintext = secretJson.toByteArray(Charsets.UTF_8),
            aad = aad
        )

        val tvAes = RemoteCrypto.deriveSessionAesKey(
            ownPrivateKey = tvKeyPair.private,
            peerPublicKey = phoneKeyPair.public,
            sessionContext = "$sid:$challenge"
        )
        val decrypted = RemoteCrypto.decryptAesGcm(tvAes, iv, ciphertext, aad)
        assertEquals("google_id_token_sample", JSONObject(String(decrypted, Charsets.UTF_8)).getString("idToken"))

        // Tampered AAD must fail GCM tag verification
        val wrongAadResult = runCatching {
            RemoteCrypto.decryptAesGcm(tvAes, iv, ciphertext, "wrong|aad".toByteArray(Charsets.UTF_8))
        }
        assertTrue(wrongAadResult.isFailure)
    }

    @Test
    fun touchpadLogicMapsPlaybackZonesDoubleTapsHoldSpeedAndVolume() {
        assertEquals(TouchpadZone.UPPER, RemoteTouchpadLogic.classifyZone(50f, 100f, 400f, 600f))
        assertEquals(TouchpadZone.LOWER_LEFT, RemoteTouchpadLogic.classifyZone(100f, 450f, 400f, 600f))
        assertEquals(TouchpadZone.LOWER_RIGHT, RemoteTouchpadLogic.classifyZone(300f, 450f, 400f, 600f))

        // Playback double taps
        assertEquals(
            RemoteCommand.MediaPlayPause,
            RemoteTouchpadLogic.resolveDoubleTapCommand(TouchpadZone.UPPER, isPlayingVideo = true)
        )
        assertEquals(
            RemoteCommand.MediaSeekDelta(-10_000L),
            RemoteTouchpadLogic.resolveDoubleTapCommand(TouchpadZone.LOWER_LEFT, isPlayingVideo = true)
        )
        assertEquals(
            RemoteCommand.MediaSeekDelta(10_000L),
            RemoteTouchpadLogic.resolveDoubleTapCommand(TouchpadZone.LOWER_RIGHT, isPlayingVideo = true)
        )
        assertNull(RemoteTouchpadLogic.resolveDoubleTapCommand(TouchpadZone.UPPER, isPlayingVideo = false))

        // Playback hold -> 2.0x speed, release -> 1.0x speed
        assertEquals(
            RemoteCommand.MediaSetSpeed(2.0f),
            RemoteTouchpadLogic.resolveHoldSpeedCommand(TouchpadZone.UPPER, isPressed = true, isPlayingVideo = true)
        )
        assertEquals(
            RemoteCommand.MediaSetSpeed(1.0f),
            RemoteTouchpadLogic.resolveHoldSpeedCommand(TouchpadZone.UPPER, isPressed = false, isPlayingVideo = true)
        )
        assertNull(RemoteTouchpadLogic.resolveHoldSpeedCommand(TouchpadZone.LOWER_LEFT, isPressed = true, isPlayingVideo = true))

        // Vertical volume rail mapping (top = 1.0 -> maxVolume, bottom = 0.0 -> 0)
        assertEquals(1.0f, RemoteTouchpadLogic.volumeFractionFromVerticalPosition(0f, 500f), 0.001f)
        assertEquals(0.0f, RemoteTouchpadLogic.volumeFractionFromVerticalPosition(500f, 500f), 0.001f)
        assertEquals(15, RemoteTouchpadLogic.targetVolumeIndex(1.0f, 15))
        assertEquals(0, RemoteTouchpadLogic.targetVolumeIndex(0.0f, 15))
    }

    @Test
    fun contextualOptionsTrackTvSectionSubTabs() {
        val animeOptions = contextualOptionsFor(
            TvRemoteState(activeSection = RemoteSection.ANIME, activeSubTab = "MANGA")
        )
        assertEquals(listOf("Anime", "Manga"), animeOptions.map { it.label })
        assertTrue(animeOptions.first { it.id == "MANGA" }.isSelected)

        val liveOptions = contextualOptionsFor(
            TvRemoteState(activeSection = RemoteSection.LIVE, activeSubTab = "ALL_CHANNELS")
        )
        assertEquals(listOf("Fixtures", "Live Matches", "Live Channels"), liveOptions.map { it.label })
        assertTrue(liveOptions.first { it.id == "ALL_CHANNELS" }.isSelected)
    }

    @Test
    fun localWebSocketServerPairsRotatesCodeStreamsStateAndRevokesClient() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("beyond_remote_devices", Context.MODE_PRIVATE).edit().clear().commit()
        val store = PairedDevicesStore(context)
        val receivedCmdLatch = CountDownLatch(1)
        val receivedCmdRef = AtomicReference<RemoteCommand?>(null)

        val server = TvRemoteWebSocketServer(
            devicesStore = store,
            onCommandReceived = { cmd ->
                receivedCmdRef.set(cmd)
                receivedCmdLatch.countDown()
            },
            onAuthApprovalReceived = { _: AuthApprovalPacket -> false to "No session" },
            onAuthRejectedReceived = { _, _ -> }
        )
        val port = server.start()
        assertTrue("Expected bound server port, got $port", port > 0)

        val client = PhoneRemoteWebSocketClient(store)
        try {
            val invite = server.currentPairQrPayload().copy(host = "127.0.0.1")
            val firstCode = invite.pairingCode
            client.connectWithPairInvite(invite)

            val deadline = System.currentTimeMillis() + 5_000L
            while (client.connectionState.value !is RemoteConnectionState.Connected &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(40L)
            }
            assertTrue(
                "Expected Connected state, was ${client.connectionState.value}",
                client.connectionState.value is RemoteConnectionState.Connected
            )

            // Single-use pairing code must auto-rotate after consumption
            val secondCode = server.currentPairQrPayload().pairingCode
            assertNotEquals(firstCode, secondCode)

            // Command delivery
            client.sendCommand(RemoteCommand.MediaSeekDelta(10_000L))
            assertTrue(receivedCmdLatch.await(3, TimeUnit.SECONDS))
            assertEquals(RemoteCommand.MediaSeekDelta(10_000L), receivedCmdRef.get())

            // Broadcast TvRemoteState from TV -> Phone
            server.updateTvState(
                TvRemoteState(
                    tvId = invite.tvId,
                    tvName = invite.tvName,
                    activeSection = RemoteSection.ANIME,
                    activeSubTab = "MANGA",
                    isPlayingVideo = true,
                    mediaTitle = "Attack on Titan"
                )
            )
            val stateDeadline = System.currentTimeMillis() + 3_000L
            while (client.tvState.value.activeSection != RemoteSection.ANIME &&
                System.currentTimeMillis() < stateDeadline
            ) {
                Thread.sleep(30L)
            }
            assertEquals(RemoteSection.ANIME, client.tvState.value.activeSection)
            assertEquals("Attack on Titan", client.tvState.value.mediaTitle)

            // Revocation closes and blocks saved auth token
            val clientId = store.getAuthorizedClients().firstOrNull()?.clientId
            assertNotNull(clientId)
            server.revokeClient(clientId!!)
            assertTrue(store.getAuthorizedClients().isEmpty())
        } finally {
            client.disconnect()
            server.stop()
        }
    }

    @Test
    fun tvRemoteLivesInProfileAndOpensQrScannerFirst() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = PairedDevicesStore(context)
        store.saveOrUpdateTv(
            com.example.remote.SavedTvDevice(
                tvId = "saved_tv_1",
                tvName = "Bedroom TV",
                host = "192.168.1.50",
                port = 8765,
                authToken = "tok_123",
                lastConnectedMs = System.currentTimeMillis()
            )
        )

        var openedProfile by mutableStateOf(false)
        var openedScannerFirst by mutableStateOf(false)
        composeRule.setContent {
            BeyondSpoiledTheme() {
                CompositionLocalProvider(
                    LocalAdaptiveRuntimeConfig provides AdaptiveRuntimeConfig(isAndroidTv = false)
                ) {
                    if (openedScannerFirst) {
                        RemoteQrScannerScreen(
                            currentUser = null,
                            onConnectedToRemote = {},
                            onSignInOnPhoneFirst = {},
                            onClose = {}
                        )
                    } else if (openedProfile) {
                        ProfileScreen(
                            onBack = { openedProfile = false },
                            onOpenTvRemote = { openedScannerFirst = true },
                            onOpenBluetoothAudio = {}
                        )
                    } else {
                        BeyondHeader(
                            currentUser = null,
                            onProfileClick = { openedProfile = true }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        // Home header must NOT show tv_remote_button anymore
        assertTrue(composeRule.onAllNodesWithTag("tv_remote_button").fetchSemanticsNodes().isEmpty())

        // Open Profile -> see TV Remote + AirPods & Bluetooth Audio -> tap TV Remote -> QR Scanner
        composeRule.onNodeWithTag("header_sign_in_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_tv_remote_button").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_bluetooth_audio_button").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_tv_remote_button").performClick()
        composeRule.waitForIdle()
        assertTrue(openedScannerFirst)
        composeRule.onNodeWithTag("remote_qr_scanner_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_manual_connect_button").assertIsDisplayed()
    }

    @Test
    fun smartRemoteScreenDisplaysMonochromeTouchpadVolumeRailsSearchVoiceAndSixNavButtons() {
        composeRule.setContent {
            BeyondSpoiledTheme() {
                SmartRemoteScreen(
                    onSwitchTvViaQr = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("smart_remote_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_voice_button").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_context_row").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_volume_left").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_touchpad").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_volume_right").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_home").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_movies").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_live").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_anime").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_downloads").assertIsDisplayed()
        composeRule.onNodeWithTag("remote_nav_profile").assertIsDisplayed()
    }

    @Test
    fun tvPairingQrAndPhoneApprovalDialogsRenderRequiredControls() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        try {
            composeRule.setContent {
                BeyondSpoiledTheme() {
                    TvPairingQrDialog(
                        initialMode = TvQrOverlayMode.PAIR_REMOTE,
                        signedInUserEmail = "viewer@example.com",
                        onDismiss = {}
                    )
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tv_pair_qr_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("tv_qr_code_image").assertIsDisplayed()
            composeRule.onNodeWithTag("tv_qr_tab_auth").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tv_auth_qr_dialog").assertIsDisplayed()
        } finally {
            BeyondRemoteCoordinator.stopTvServer()
            BeyondRemoteCoordinator.resetSignInQrSession(context)
        }
    }

    @Test
    fun phoneQrApprovalDialogRequiresExplicitAction() {
        var rejected = false
        val req = RemoteQrPayload.AuthSignInRequest(
            version = 1,
            sessionId = "sid_99",
            challenge = "chal_99",
            tvId = "tv_99",
            tvName = "Living Room TV",
            host = "192.168.1.99",
            port = 8765,
            tvEcdhPublicKey = "pk_demo",
            expiresAtMs = System.currentTimeMillis() + 60_000L
        )
        composeRule.setContent {
            BeyondSpoiledTheme() {
                QrAuthApprovalDialog(
                    request = req,
                    currentUser = null,
                    isBusy = false,
                    errorMessage = null,
                    onApprove = {},
                    onReject = { rejected = true },
                    onSignInOnPhoneFirst = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_auth_approval_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Living Room TV", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("qr_auth_reject_button").performClick()
        assertTrue(rejected)
    }

    @Test
    fun cursorBridgeMovesClampsRendersAndDispatchesTwoFingerScroll() {
        val wireScroll = RemoteCommand.TwoFingerScroll(dx = -14.5f, dy = 42.0f, phase = "move")
        val parsed = RemoteCommand.fromWireJson(wireScroll.toWireJson()) as? RemoteCommand.TwoFingerScroll
        assertNotNull(parsed)
        assertEquals("move", parsed?.phase)
        assertEquals(42.0f, parsed?.dy ?: 0f, 0.01f)

        val bridge = TvTouchpadInputBridge()
        bridge.setViewportSize(1920, 1080)
        assertFalse(bridge.cursorState.value.visible)
        assertEquals(960f, bridge.cursorState.value.xPx, 1f)
        assertEquals(540f, bridge.cursorState.value.yPx, 1f)

        // 1-finger move makes cursor visible and clamps within screen bounds
        bridge.onTouchMove(activity = null, dx = 120f, dy = -60f)
        assertTrue(bridge.cursorState.value.visible)
        assertTrue(bridge.cursorState.value.xPx > 960f)
        assertTrue(bridge.cursorState.value.yPx < 540f)

        bridge.onTouchMove(activity = null, dx = 5000f, dy = 5000f)
        assertEquals(1912f, bridge.cursorState.value.xPx, 1f)
        assertEquals(1072f, bridge.cursorState.value.yPx, 1f)

        // Tap & 2-finger scroll
        bridge.onTouchTap(activity = null)
        assertEquals(1, bridge.tapEventsDispatchedCount)

        bridge.onTwoFingerScroll(activity = null, dx = 0f, dy = 0f, phase = "start")
        bridge.onTwoFingerScroll(activity = null, dx = 0f, dy = -65f, phase = "move")
        bridge.onTwoFingerScroll(activity = null, dx = 0f, dy = 0f, phase = "end")
        assertEquals(1, bridge.scrollEventsDispatchedCount)

        // Cursor composable renders cleanly at cursor coordinates
        composeRule.setContent {
            BeyondSpoiledTheme() {
                TvRemoteCursorOverlay(cursorState = bridge.cursorState.value)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_remote_cursor").assertIsDisplayed()
    }

    @Test
    fun tvNavigationRailPreservesQrPairButtonAndAddsAudioButton() {
        composeRule.setContent {
            BeyondSpoiledTheme() {
                BeyondTvNavigationRail(
                    currentRoute = Screen.Home.route,
                    onNavigate = {},
                    onOpenProfile = {},
                    onOpenPairPhone = {},
                    onOpenBluetoothAudio = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tv_pair_phone_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tv_bluetooth_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("tv_nav_profile").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bluetoothClassifierIdentifiesAirPodsBeaconAndDialogRendersControls() {
        // Apple Proximity Pairing packet (0x07 = AirPods/Beats) with unnamed device
        val airPodsPayload = byteArrayOf(0x07, 0x19, 0x01, 0x0E)
        val classified = BluetoothAudioClassifier.classifyDisplayItem(
            address = "AA:BB:CC:DD:EE:FF",
            rawName = null,
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = airPodsPayload,
            rssi = -48,
            bondState = BtBondState.NONE,
            isConnectedAudio = false,
            source = BtDiscoverySource.BLE
        )
        assertTrue(classified.isLikelyAirPods)
        assertTrue(classified.isAudioDevice)
        assertTrue(classified.name.contains("AirPods"))

        composeRule.setContent {
            BeyondSpoiledTheme() {
                BluetoothAudioDialogContent(
                    uiState = BluetoothAudioUiState(
                        isBluetoothSupported = true,
                        isBluetoothEnabled = true,
                        hasPermissions = true,
                        isScanning = false,
                        activeAudioRouteLabel = "Audio Output: TV Speaker",
                        nearbyDevices = listOf(classified)
                    ),
                    onDismiss = {},
                    onGrantPermissions = {},
                    onEnableBluetooth = {},
                    onToggleScan = {},
                    onPairOrConnect = {},
                    onDisconnect = {},
                    onForget = {},
                    onOpenSystemSettings = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bluetooth_audio_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_active_route_label").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_scan_button").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_system_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_device_AA:BB:CC:DD:EE:FF").assertIsDisplayed()
    }

    @Test
    fun bluetoothClassifierIncludesCloneAirPodsUnnamedBleLeAudioAndVoiceRemotes() {
        val cloneTwS = BluetoothAudioClassifier.classifyDisplayItem(
            address = "11:22:33:44:55:66",
            rawName = "TWS Pro 2",
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = null,
            rssi = -54,
            bondState = BtBondState.NONE,
            isConnectedAudio = false,
            source = BtDiscoverySource.BLE
        )
        assertTrue(cloneTwS.isAudioDevice)
        assertTrue(cloneTwS.isBleDevice)

        val cloneI12 = BluetoothAudioClassifier.classifyDisplayItem(
            address = "11:22:33:44:55:67",
            rawName = "i12",
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = null,
            rssi = -61,
            bondState = BtBondState.NONE,
            isConnectedAudio = false,
            source = BtDiscoverySource.CLASSIC
        )
        assertTrue(cloneI12.isAudioDevice)

        val unnamedBle = BluetoothAudioClassifier.classifyDisplayItem(
            address = "AA:11:22:33:44:55",
            rawName = null,
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = null,
            rssi = -70,
            bondState = BtBondState.NONE,
            isConnectedAudio = false,
            source = BtDiscoverySource.BLE
        )
        assertEquals("BLE Device (44:55)", unnamedBle.name)
        assertTrue(unnamedBle.isBleDevice)

        val leAudioItem = BluetoothAudioClassifier.classifyDisplayItem(
            address = "BB:11:22:33:44:66",
            rawName = "Budget Buds",
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = null,
            rssi = -52,
            bondState = BtBondState.NONE,
            isConnectedAudio = false,
            source = BtDiscoverySource.BLE,
            serviceUuids = listOf("0000184e-0000-1000-8000-00805f9b34fb")
        )
        assertTrue(leAudioItem.isAudioDevice)

        val voiceRemote = BluetoothAudioClassifier.classifyDisplayItem(
            address = "CC:11:22:33:44:77",
            rawName = "TV Voice Remote",
            majorDeviceClass = null,
            deviceClass = null,
            appleManufacturerData = null,
            rssi = -45,
            bondState = BtBondState.BONDED,
            isConnectedAudio = false,
            source = BtDiscoverySource.BONDED,
            serviceUuids = listOf("00001812-0000-1000-8000-00805f9b34fb")
        )
        assertTrue(voiceRemote.isVoiceRemoteOrHid)
        assertFalse(voiceRemote.isAudioDevice)
    }

    @Test
    fun audioFrameCodecRoundTripsPcmAndWebSocketStreamsBinaryAudioFrames() {
        val samplePcm = byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x55, 0x66, 0x77, 0x01)
        val encoded = TvAudioFrameCodec.encodePcm16Chunk(
            pcmBytes = samplePcm,
            offset = 0,
            length = samplePcm.size,
            sampleRateHz = 48_000,
            channelCount = 2,
            sequence = 42,
            flags = TvAudioFrameCodec.FLAG_TV_MUTED
        )
        val decoded = TvAudioFrameCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(48_000, decoded!!.sampleRateHz)
        assertEquals(2, decoded.channelCount)
        assertEquals(42, decoded.sequence)
        assertEquals(TvAudioFrameCodec.FLAG_TV_MUTED, decoded.flags)
        assertTrue(decoded.pcmBytes.contentEquals(samplePcm))
        assertNull(TvAudioFrameCodec.decode(byteArrayOf(1, 2, 3)))

        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("beyond_remote_devices", Context.MODE_PRIVATE).edit().clear().commit()
        val store = PairedDevicesStore(context)
        val audioCmdLatch = CountDownLatch(1)
        val receivedCmdRef = AtomicReference<RemoteCommand?>(null)
        val audioFrameLatch = CountDownLatch(1)
        val receivedAudioFrameRef = AtomicReference<ByteArray?>(null)

        val server = TvRemoteWebSocketServer(
            devicesStore = store,
            onCommandReceived = { cmd ->
                if (cmd is RemoteCommand.SetAudioToPhone) {
                    receivedCmdRef.set(cmd)
                    audioCmdLatch.countDown()
                }
            },
            onAuthApprovalReceived = { _ -> false to "No session" },
            onAuthRejectedReceived = { _, _ -> }
        )
        val port = server.start()
        val client = PhoneRemoteWebSocketClient(
            devicesStore = store,
            onAudioFrameReceived = { bytes ->
                receivedAudioFrameRef.set(bytes)
                audioFrameLatch.countDown()
            }
        )
        try {
            val invite = server.currentPairQrPayload().copy(host = "127.0.0.1", port = port)
            client.connectWithPairInvite(invite)
            val deadline = System.currentTimeMillis() + 5_000L
            while (client.connectionState.value !is RemoteConnectionState.Connected &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue(client.connectionState.value is RemoteConnectionState.Connected)

            client.sendCommand(RemoteCommand.SetAudioToPhone(enabled = true, muteTvSpeakers = true))
            assertTrue(audioCmdLatch.await(3, TimeUnit.SECONDS))
            assertEquals(
                RemoteCommand.SetAudioToPhone(enabled = true, muteTvSpeakers = true),
                receivedCmdRef.get()
            )
            assertTrue(server.hasAudioSubscribers())

            server.broadcastAudioFrame(encoded)
            assertTrue(audioFrameLatch.await(3, TimeUnit.SECONDS))
            val decodedOverWs = TvAudioFrameCodec.decode(receivedAudioFrameRef.get()!!)
            assertNotNull(decodedOverWs)
            assertEquals(42, decodedOverWs!!.sequence)
        } finally {
            client.disconnect()
            server.stop()
        }
    }

    @Test
    fun sendSoundToPhoneControlsRenderInRemoteSettingsAndBluetoothDialog() {
        var btPhoneAudioToggled = false
        var settingsPhoneAudioEnabled = false
        var activeView by mutableIntStateOf(0)

        composeRule.setContent {
            BeyondSpoiledTheme() {
                when (activeView) {
                    0 -> SmartRemoteScreen(
                        onSwitchTvViaQr = {},
                        onClose = {}
                    )
                    1 -> BluetoothAudioDialogContent(
                        uiState = BluetoothAudioUiState(
                            isBluetoothSupported = true,
                            isBluetoothEnabled = true,
                            hasPermissions = true,
                            connectedAudioCount = 2,
                            dualAudioHint = "TV firmware supports 1 headset — use Wi-Fi Phone Audio."
                        ),
                        onDismiss = {},
                        onGrantPermissions = {},
                        onEnableBluetooth = {},
                        onToggleScan = {},
                        onPairOrConnect = {},
                        onDisconnect = {},
                        onForget = {},
                        onOpenSystemSettings = {},
                        isAudioToPhoneActive = false,
                        onToggleAudioToPhone = { btPhoneAudioToggled = true }
                    )
                    else -> LiveSettingsScreen(
                        providers = emptyList(),
                        channels = emptyList(),
                        mappings = emptyList(),
                        preferences = LivePlaybackPreferences(),
                        isBusy = false,
                        onAddM3uUrl = { _, _, _, _ -> },
                        onImportLocalM3u = { _, _ -> },
                        onAddXtream = { _, _, _, _ -> },
                        onAddManualChannel = { _, _, _, _, _, _ -> },
                        onRefreshProvider = {},
                        onSetProviderEnabled = { _, _ -> },
                        onRenameProvider = { _, _ -> },
                        onDeleteProvider = {},
                        onToggleFavorite = {},
                        onSaveCompetitionMapping = { _, _ -> },
                        onDeleteMapping = {},
                        onUpdatePreferences = { _, _, _, _ -> },
                        onRefreshAll = {},
                        onClearCaches = {},
                        isAudioToPhoneEnabled = false,
                        muteTvWhenSendingAudioToPhone = true,
                        onToggleAudioToPhone = { settingsPhoneAudioEnabled = it },
                        onToggleMuteTvSpeakersForPhone = {},
                        onOpenBluetoothAudio = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("remote_audio_to_phone_button").assertIsDisplayed()

        activeView = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bt_dual_audio_active_label").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_dual_audio_hint_label").assertIsDisplayed()
        composeRule.onNodeWithTag("bt_send_sound_to_phone_button").assertIsDisplayed().performClick()
        assertTrue(btPhoneAudioToggled)

        activeView = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("live_settings_list")
            .performScrollToNode(hasTestTag("settings_send_sound_to_phone_card"))
        composeRule.onNodeWithTag("settings_send_sound_to_phone_card").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("live_settings_list")
            .performScrollToNode(hasTestTag("settings_bluetooth_audio_card"))
        composeRule.onNodeWithTag("settings_bluetooth_audio_card").assertIsDisplayed()
        assertTrue(settingsPhoneAudioEnabled)
    }
}
