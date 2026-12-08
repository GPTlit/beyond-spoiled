package com.example.beyond.business

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.telephony.TelephonyManager
import android.util.Base64
import androidx.core.content.ContextCompat
import com.example.BeyondApplication
import com.example.BuildConfig
import com.example.live.data.database.LiveCredentialVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.TimeZone

class BeyondBusinessRepository(
    private val context: Context,
    private val client: SupabaseBusinessClient = SupabaseBusinessClient(LiveCredentialVault(context))
) {
    private val prefs = context.getSharedPreferences("beyond_business_snapshot", Context.MODE_PRIVATE)
    private val bankLogoPrefs = context.getSharedPreferences("beyond_bank_logos_cache", Context.MODE_PRIVATE)
    @Volatile
    private var lastLocalFreeContentSaveAtMs: Long = 0L
    @Volatile
    private var lastLocalPaymentSaveAtMs: Long = 0L

    private val _installedPatchVersion = MutableStateFlow(prefs.getInt(KEY_INSTALLED_PATCH_VERSION, 0))
    val installedPatchVersion: StateFlow<Int> = _installedPatchVersion.asStateFlow()

    private val _state = MutableStateFlow(loadInitialSnapshotState())
    val state: StateFlow<BeyondBootstrapState> = _state.asStateFlow()

    private fun loadInitialSnapshotState(): BeyondBootstrapState {
        val cachedFree = readCachedFreeContentConfig(prefs) ?: FreeContentConfig(
            strictPaywallEnabled = if (prefs.contains("cached_strict_paywall")) {
                prefs.getBoolean("cached_strict_paywall", true)
            } else {
                true
            }
        )
        val cachedAddons = readCachedAddonsConfig(prefs)
        val cachedAppIconUrl = prefs.getString(KEY_APP_ICON_URL, "").orEmpty()
        val cachedStoreLinks = readCachedStoreLinks(prefs)
        val cachedPatch = readCachedChannelsPatch(prefs)
        val cachedCmsChannels = readCachedCmsChannelsState(prefs)
        return BeyondBootstrapState(
            globalConfig = GlobalAppConfig(
                paymentMethods = mergeCachedBankLogos(LocalBankMethodConfig.defaultMauritanianMethods()),
                freeContentConfig = cachedFree,
                addonsConfig = cachedAddons,
                appIconUrl = cachedAppIconUrl,
                storeLinksConfig = cachedStoreLinks,
                channelsPatchConfig = cachedPatch
            ),
            notificationPreferences = cachedNotificationPreferences(context),
            follows = cachedFollows(context),
            cmsChannelsState = cachedCmsChannels
        )
    }

    val isBackendConfigured: Boolean
        get() = client.isConfigured()

    fun currentCountryCode(): String {
        val locIso = prefs.getString("location_country_code", null)?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        val locAt = prefs.getLong("location_country_at_ms", 0L)
        if (locIso != null && (System.currentTimeMillis() - locAt) < 24 * 3600_000L) return locIso
        val tm = runCatching { context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager }.getOrNull()
        val networkIso = tm?.networkCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (networkIso != null) return networkIso
        val simIso = tm?.simCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (simIso != null) return simIso
        val cachedDetected = prefs.getString("detected_country_code", null)?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (cachedDetected != null) return cachedDetected
        val legacySaved = prefs.getString("user_country_code", null)?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (legacySaved != null) return legacySaved
        val localeCountry = Locale.getDefault().country.trim().uppercase(Locale.US).takeIf { it.length == 2 }
        return localeCountry ?: "US"
    }

    @Suppress("DEPRECATION")
    private suspend fun detectCountryViaLocationIfGranted(): String? = withContext(Dispatchers.IO) {
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse && !hasFine) return@withContext null

        val lm = runCatching {
            context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        }.getOrNull() ?: return@withContext null

        val providers = buildList {
            if (hasCoarse) add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
            if (hasFine) add(LocationManager.GPS_PROVIDER)
        }.distinct()

        var bestLocation: Location? = null
        for (provider in providers) {
            val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (bestLocation == null || loc.time > bestLocation.time) {
                bestLocation = loc
            }
        }
        val targetLoc = bestLocation ?: return@withContext null
        val country = runCatching {
            val geocoder = Geocoder(context, Locale.US)
            geocoder.getFromLocation(targetLoc.latitude, targetLoc.longitude, 1)
                ?.firstOrNull()
                ?.countryCode
                ?.trim()
                ?.uppercase(Locale.US)
                ?.takeIf { it.length == 2 }
        }.getOrNull()

        if (country != null) {
            val now = System.currentTimeMillis()
            prefs.edit()
                .putString("location_country_code", country)
                .putLong("location_country_at_ms", now)
                .putString("detected_country_code", country)
                .putLong("detected_country_at_ms", now)
                .apply()
        }
        country
    }

    private suspend fun detectCountryViaIpIfNeeded(): String = withContext(Dispatchers.IO) {
        val locCountry = detectCountryViaLocationIfGranted()
        if (locCountry != null) return@withContext locCountry

        val tm = runCatching { context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager }.getOrNull()
        val simOrNet = tm?.networkCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
            ?: tm?.simCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (simOrNet != null) {
            prefs.edit().putString("detected_country_code", simOrNet).apply()
            return@withContext simOrNet
        }
        val lastAt = prefs.getLong("detected_country_at_ms", 0L)
        val cached = prefs.getString("detected_country_code", null)?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }
        if (cached != null && (System.currentTimeMillis() - lastAt) < 6 * 3600_000L) {
            return@withContext cached
        }
        val traceCountry = runCatching {
            val req = Request.Builder().url("https://www.cloudflare.com/cdn-cgi/trace").get().build()
            BeyondApplication.httpClient(connectTimeoutSec = 5L, readTimeoutSec = 5L).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                body.lineSequence()
                    .firstOrNull { it.startsWith("loc=") }
                    ?.substringAfter("loc=")
                    ?.trim()
                    ?.uppercase(Locale.US)
                    ?.takeIf { it.length == 2 }
            }
        }.getOrNull()
        if (traceCountry != null) {
            prefs.edit()
                .putString("detected_country_code", traceCountry)
                .putLong("detected_country_at_ms", System.currentTimeMillis())
                .apply()
            return@withContext traceCountry
        }
        currentCountryCode()
    }

    fun hasFeatureAccess(featureKey: String, defaultIfUnknown: Boolean = true): Boolean {
        val current = _state.value
        if (!current.isFeatureGloballyEnabled(featureKey)) return false
        if (!current.globalConfig.freeContentConfig.strictPaywallEnabled) return true
        return current.entitlements.canUseFeature(featureKey, defaultIfUnknown = defaultIfUnknown)
    }

    fun isMediaPlayable(mediaId: String, imdbId: String? = null, title: String? = null, mediaType: String = "MOVIE"): Boolean {
        return _state.value.isMediaPlayable(mediaId = mediaId, imdbId = imdbId, title = title, mediaType = mediaType)
    }

    fun isLiveChannelPlayable(channelId: String, channelName: String = ""): Boolean {
        return _state.value.isLiveChannelPlayable(channelId = channelId, channelName = channelName)
    }

    fun isDownloadsAllowed(): Boolean {
        return _state.value.isDownloadsAllowed()
    }

    fun clearSessionStateOnSignOut() {
        prefs.edit().remove(KEY_ACCOUNT_CREATED_AT).apply()
        val detected = currentCountryCode()
        _state.value = BeyondBootstrapState(
            userCountryCode = detected,
            detectedCountryCode = detected,
            plans = _state.value.plans,
            regionalPricing = _state.value.regionalPricing,
            globalConfig = _state.value.globalConfig,
            versionPolicy = _state.value.versionPolicy,
            featurePermissions = _state.value.featurePermissions,
            cmsChannelsState = _state.value.cmsChannelsState
        )
    }

    suspend fun refreshBootstrap(isSignedIn: Boolean): Result<BeyondBootstrapState> = withContext(Dispatchers.IO) {
        val locationCountry = detectCountryViaLocationIfGranted()
        val detectedCountry = locationCountry ?: detectCountryViaIpIfNeeded()
        if (!client.isConfigured()) {
            val mergedCfg = _state.value.globalConfig.let { cfg ->
                cfg.copy(paymentMethods = mergeCachedBankLogos(cfg.paymentMethods))
            }
            return@withContext Result.success(
                _state.value.copy(
                    userCountryCode = detectedCountry,
                    detectedCountryCode = detectedCountry,
                    globalConfig = mergedCfg
                )
            )
        }
        _state.value = _state.value.copy(
            isLoading = true,
            lastError = null,
            userCountryCode = detectedCountry,
            detectedCountryCode = detectedCountry
        )
        val payload = JSONObject().apply {
            put("countryCode", detectedCountry)
            put("timezone", TimeZone.getDefault().id)
        }
        val action = if (isSignedIn) "get_bootstrap" else "get_public_bootstrap"
        val res = client.invokeClientApi(action, payload, requireUserToken = isSignedIn)
        res.fold(
            onSuccess = { json ->
                val next = parseBootstrapResponse(json, isSignedIn, detectedCountry, locationCountry)
                _state.value = next
                if (isSignedIn) {
                    runCatching {
                        val minTs = com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
                            .parseIsoMillis(next.accountCreatedAt)
                        com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
                            .dispatchUnseenRemoteNotifications(
                                context = context,
                                entries = next.notificationHistory,
                                minTimestampMs = minTs,
                                userId = next.userId
                            )
                    }
                }
                runCatching { com.example.widget.BeyondWidgetHelpers.requestAllUpdates(context) }
                Result.success(next)
            },
            onFailure = { err ->
                _state.value = _state.value.copy(isLoading = false, lastError = err.message)
                Result.failure(err)
            }
        )
    }

    private fun persistBankLogosCache(methods: List<LocalBankMethodConfig>, overwriteCleared: Boolean = false) {
        val editor = bankLogoPrefs.edit()
        methods.forEach { m ->
            val key = m.methodKey.trim().lowercase(Locale.US)
            if (key.isBlank()) return@forEach
            val logo = m.logoUrl.trim()
            if (logo.isNotBlank()) {
                editor.putString(key, logo)
            } else if (overwriteCleared) {
                editor.remove(key)
            }
        }
        editor.apply()
    }

    private fun mergeCachedBankLogos(methods: List<LocalBankMethodConfig>): List<LocalBankMethodConfig> {
        return methods.map { m ->
            val key = m.methodKey.trim().lowercase(Locale.US)
            val remoteLogo = m.logoUrl.trim()
            if (remoteLogo.isNotBlank()) {
                m
            } else {
                val cachedLogo = bankLogoPrefs.getString(key, null)?.trim().orEmpty()
                if (cachedLogo.isNotBlank()) m.copy(logoUrl = cachedLogo) else m
            }
        }
    }

    private fun parseBootstrapResponse(
        json: JSONObject,
        isSignedIn: Boolean,
        fallbackDetectedCountry: String = currentCountryCode(),
        locationCountry: String? = null
    ): BeyondBootstrapState {
        val plans = SupabaseBusinessClient.parsePlans(json.optJSONArray("plans"))
            .ifEmpty { BeyondBootstrapState.defaultSeedPlans() }
        val regPricing = SupabaseBusinessClient.parseRegionalPricing(json.optJSONArray("regionalPricing"))
            .ifEmpty { BeyondBootstrapState.defaultSeedRegionalPricing() }
        val globalConfigJson = json.optJSONObject("globalConfig")
        val rawGlobalCfg = SupabaseBusinessClient.parseGlobalConfig(globalConfigJson)
        persistBankLogosCache(rawGlobalCfg.paymentMethods, overwriteCleared = false)
        val withinOptimisticWindow = (System.currentTimeMillis() - lastLocalFreeContentSaveAtMs) < 10_000L
        val resolvedFreeCfg = when {
            withinOptimisticWindow -> readCachedFreeContentConfig(prefs) ?: _state.value.globalConfig.freeContentConfig
            globalConfigJson?.optJSONObject("free_content_config") != null -> {
                persistFreeContentSnapshot(prefs, rawGlobalCfg.freeContentConfig)
                rawGlobalCfg.freeContentConfig
            }
            else -> readCachedFreeContentConfig(prefs) ?: rawGlobalCfg.freeContentConfig
        }
        val resolvedAddonsCfg = when {
            withinOptimisticWindow -> readCachedAddonsConfig(prefs).ifEmpty { _state.value.globalConfig.addonsConfig }
            globalConfigJson?.optJSONArray("addons_config") != null -> {
                persistAddonsSnapshot(prefs, rawGlobalCfg.addonsConfig)
                rawGlobalCfg.addonsConfig
            }
            else -> readCachedAddonsConfig(prefs).ifEmpty { rawGlobalCfg.addonsConfig }
        }
        val resolvedAppIcon = rawGlobalCfg.appIconUrl.trim().ifBlank {
            prefs.getString(KEY_APP_ICON_URL, "").orEmpty()
        }.also { icon ->
            if (icon.isNotBlank()) prefs.edit().putString(KEY_APP_ICON_URL, icon).apply()
        }
        val resolvedStoreLinks = if (globalConfigJson?.optJSONObject("store_links_config") != null) {
            persistStoreLinksSnapshot(prefs, rawGlobalCfg.storeLinksConfig)
            rawGlobalCfg.storeLinksConfig
        } else {
            readCachedStoreLinks(prefs)
        }
        val resolvedPatchCfg = if (globalConfigJson?.optJSONObject("channels_patch_config") != null) {
            persistChannelsPatchSnapshot(prefs, rawGlobalCfg.channelsPatchConfig)
            rawGlobalCfg.channelsPatchConfig
        } else {
            readCachedChannelsPatch(prefs)
        }
        val paymentWithinOptimistic = (System.currentTimeMillis() - lastLocalPaymentSaveAtMs) < 10_000L
        val resolvedMethods = if (paymentWithinOptimistic) {
            _state.value.globalConfig.paymentMethods.ifEmpty { mergeCachedBankLogos(rawGlobalCfg.paymentMethods) }
        } else {
            mergeCachedBankLogos(rawGlobalCfg.paymentMethods)
        }
        val globalCfg = rawGlobalCfg.copy(
            paymentMethods = resolvedMethods,
            freeContentConfig = resolvedFreeCfg,
            addonsConfig = resolvedAddonsCfg,
            appIconUrl = resolvedAppIcon,
            storeLinksConfig = resolvedStoreLinks,
            channelsPatchConfig = resolvedPatchCfg
        )
        val versionPolicy = SupabaseBusinessClient.parseVersionPolicy(json.optJSONObject("versionPolicy"))
        val featurePermissions = SupabaseBusinessClient.parseFeaturePermissions(json.optJSONArray("featurePermissions"))
        val serverCountry = json.optString("detectedCountryCode")
            .trim()
            .uppercase(Locale.US)
            .takeIf { it.length == 2 && it != "XX" }
        val resolvedCountry = locationCountry ?: serverCountry ?: fallbackDetectedCountry
        if (resolvedCountry.length == 2) {
            prefs.edit()
                .putString("detected_country_code", resolvedCountry)
                .putLong("detected_country_at_ms", System.currentTimeMillis())
                .apply()
        }

        val announcementsArr = json.optJSONArray("announcements")
        val announcements = buildList {
            if (announcementsArr != null) {
                for (i in 0 until announcementsArr.length()) {
                    val o = announcementsArr.optJSONObject(i) ?: continue
                    add(
                        AppAnnouncement(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            body = o.optString("body"),
                            ctaLabel = o.optString("cta_label").takeIf { it.isNotBlank() && it != "null" },
                            ctaRoute = o.optString("cta_route").takeIf { it.isNotBlank() && it != "null" },
                            targetTier = o.optString("target_tier", "ALL"),
                            isActive = o.optBoolean("is_active", true),
                            createdAt = o.optString("created_at")
                        )
                    )
                }
            }
        }

        val refRules = parseReferralConfigs(json.optJSONArray("referralConfig"))
        val cardProviders = parseCardProviders(json.optJSONArray("cardProviders"))
        val cmsChannelsState = if (
            json.has("channelsMasterEnabled") ||
            json.has("channelCategories") ||
            json.has("publishedChannels")
        ) {
            SupabaseBusinessClient.parseCmsLiveChannelsState(json).also {
                persistCmsChannelsSnapshot(prefs, it)
            }
        } else {
            readCachedCmsChannelsState(prefs)
        }

        if (!isSignedIn) {
            return _state.value.copy(
                isLoading = false,
                isLoadedFromServer = true,
                userId = null,
                userEmail = null,
                userCountryCode = resolvedCountry,
                detectedCountryCode = resolvedCountry,
                adminAccess = AdminAccessState(),
                entitlements = UserEntitlements(),
                plans = plans,
                regionalPricing = regPricing,
                globalConfig = globalCfg,
                versionPolicy = versionPolicy,
                announcements = announcements,
                referralConfigs = refRules,
                cardProviders = cardProviders,
                featurePermissions = featurePermissions,
                cmsChannelsState = cmsChannelsState,
                lastError = null
            )
        }

        val userObj = json.optJSONObject("user")
        val adminAccess = SupabaseBusinessClient.parseAdminAccess(json.optJSONObject("adminAccess"))
        val entitlements = SupabaseBusinessClient.parseEntitlements(json.optJSONObject("entitlements"))
        val notifPrefs = SupabaseBusinessClient.parseNotificationPreferences(json.optJSONObject("notificationPreferences"))
        val follows = SupabaseBusinessClient.parseFollows(json.optJSONArray("follows"))
        persistNotificationSnapshot(prefs, notifPrefs, follows)
        persistEntitlementSnapshot(prefs, entitlements, globalCfg.freeContentConfig.strictPaywallEnabled)

        val paymentsArr = json.optJSONArray("myPayments")
        val myPayments = buildList {
            if (paymentsArr != null) {
                for (i in 0 until paymentsArr.length()) {
                    paymentsArr.optJSONObject(i)?.let { add(SupabaseBusinessClient.parseBankilyPayment(it)) }
                }
            }
        }

        val referrals = parseReferrals(json.optJSONArray("referrals"))
        val rewards = parseReferralRewards(json.optJSONArray("referralRewards"))
        val notifHist = parseNotifHistory(json.optJSONArray("notificationHistory"))

        val accountCreatedAt = userObj?.optString("created_at")?.takeIf { it.isNotBlank() && it != "null" }
        if (accountCreatedAt != null) {
            prefs.edit().putString(KEY_ACCOUNT_CREATED_AT, accountCreatedAt).apply()
        }
        val accountCreatedAtMs = com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
            .parseIsoMillis(accountCreatedAt)
        val filteredAnnouncements = filterAnnouncementsForAccount(announcements, accountCreatedAtMs)

        return BeyondBootstrapState(
            isLoading = false,
            isLoadedFromServer = true,
            userId = userObj?.optString("user_id"),
            userEmail = userObj?.optString("email"),
            userCountryCode = resolvedCountry,
            detectedCountryCode = resolvedCountry,
            accountCreatedAt = accountCreatedAt,
            accountStatus = userObj?.optString("account_status", "ACTIVE") ?: "ACTIVE",
            suspensionReason = userObj?.optString("suspension_reason")?.takeIf { it.isNotBlank() && it != "null" },
            myReferralCode = resolveUniqueUserReferralCode(
                userObj?.optString("user_id"),
                userObj?.optString("referral_code")
            ),
            referredByUserId = userObj?.optString("referred_by_user_id")?.takeIf { it.isNotBlank() && it != "null" },
            adminAccess = adminAccess,
            entitlements = entitlements,
            plans = plans,
            regionalPricing = regPricing,
            globalConfig = globalCfg,
            versionPolicy = versionPolicy,
            announcements = filteredAnnouncements,
            referralConfigs = refRules,
            referrals = referrals,
            referralRewards = rewards,
            myPayments = myPayments,
            notificationPreferences = notifPrefs,
            follows = follows,
            notificationHistory = notifHist,
            cardProviders = cardProviders,
            featurePermissions = featurePermissions,
            cmsChannelsState = cmsChannelsState,
            lastError = null
        )
    }

    suspend fun registerDeviceToken(fcmToken: String): Result<Unit> {
        if (fcmToken.isBlank() || !client.isConfigured()) return Result.success(Unit)
        val payload = JSONObject().apply {
            put("fcmToken", fcmToken)
            put("appVersionCode", BuildConfig.VERSION_CODE)
            put("timezone", TimeZone.getDefault().id)
        }
        return client.invokeClientApi("register_device_token", payload).map { }
    }

    suspend fun syncPendingRemoteNotifications(): Int = withContext(Dispatchers.IO) {
        if (!client.isConfigured()) return@withContext 0
        val res = client.invokeClientApi(
            action = "get_pending_notifications",
            payload = JSONObject(),
            requireUserToken = true
        )
        res.fold(
            onSuccess = { json ->
                val serverCreatedAt = json.optString("userCreatedAt")
                    .takeIf { it.isNotBlank() && it != "null" }
                    ?: _state.value.accountCreatedAt
                    ?: prefs.getString(KEY_ACCOUNT_CREATED_AT, null)
                if (!serverCreatedAt.isNullOrBlank()) {
                    prefs.edit().putString(KEY_ACCOUNT_CREATED_AT, serverCreatedAt).apply()
                }
                val minTs = com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
                    .parseIsoMillis(serverCreatedAt)
                val history = parseNotifHistory(json.optJSONArray("notificationHistory"))
                com.example.beyond.notifications.BeyondRemoteNotificationDispatcher
                    .dispatchUnseenRemoteNotifications(
                        context = context,
                        entries = history,
                        minTimestampMs = minTs,
                        userId = _state.value.userId
                    )
            },
            onFailure = { 0 }
        )
    }

    suspend fun applyReferralCode(code: String): Result<String> {
        val payload = JSONObject().apply { put("referralCode", code.trim().uppercase(Locale.US)) }
        return client.invokeClientApi("apply_referral_code", payload).map { json ->
            json.optString("message", "Referral code linked!")
        }.onSuccess {
            refreshBootstrap(isSignedIn = true)
        }
    }

    suspend fun redeemCode(code: String): Result<String> {
        val payload = JSONObject().apply { put("code", code.trim().uppercase(Locale.US)) }
        return client.invokeClientApi("redeem_code", payload).map { json ->
            val days = json.optJSONObject("redemption")?.optInt("duration_days", 30) ?: 30
            "Premium activated for $days days!"
        }.also {
            refreshBootstrap(isSignedIn = true)
        }
    }

    suspend fun encodeImageUriToBase64Jpeg(uri: Uri): Result<String> =
        encodeImageUriToBase64JpegInternal(uri = uri, maxDim = 1280, quality = 82, maxBytes = 4_800_000)

    suspend fun encodeBankLogoUriToBase64(uri: Uri): Result<String> =
        encodeImageUriToBase64JpegInternal(uri = uri, maxDim = 160, quality = 76, maxBytes = 120_000)

    suspend fun encodeAppIconUriToBase64(uri: Uri): Result<String> =
        encodeImageUriToBase64JpegInternal(uri = uri, maxDim = 192, quality = 80, maxBytes = 150_000)

    private suspend fun encodeImageUriToBase64JpegInternal(
        uri: Uri,
        maxDim: Int,
        quality: Int,
        maxBytes: Int
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Unable to read selected image")
                val original = stream.use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalStateException("Unsupported image format")
                val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
                val targetW = (original.width * scale).toInt().coerceAtLeast(1)
                val targetH = (original.height * scale).toInt().coerceAtLeast(1)
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(original, targetW, targetH, true) else original
                val flattened = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).also { canvasBmp ->
                    val canvas = android.graphics.Canvas(canvasBmp)
                    canvas.drawColor(android.graphics.Color.WHITE)
                    canvas.drawBitmap(scaled, 0f, 0f, null)
                }
                var currentQuality = quality
                var bytes: ByteArray
                do {
                    val out = ByteArrayOutputStream()
                    flattened.compress(Bitmap.CompressFormat.JPEG, currentQuality, out)
                    bytes = out.toByteArray()
                    currentQuality -= 10
                } while (bytes.size > maxBytes && currentQuality >= 40)
                if (flattened !== scaled && flattened !== original) flattened.recycle()
                if (scaled !== original) scaled.recycle()
                original.recycle()
                if (bytes.size > maxBytes && maxBytes > 500_000) {
                    throw IllegalStateException("Receipt image is too large even after compression.")
                }
                "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            }
        }

    suspend fun submitBankilyPayment(
        planKey: String,
        paymentMethod: String = "bankily",
        senderPhone: String,
        transactionReference: String,
        activationMode: String,
        screenshotUri: Uri?,
        clientReference: String,
        preferredWhatsapp: String? = null
    ): Result<BankilySubmitResult> {
        val b64 = if (screenshotUri != null) {
            encodeImageUriToBase64Jpeg(screenshotUri).getOrElse { return Result.failure(it) }
        } else {
            ""
        }

        val payload = JSONObject().apply {
            put("planKey", planKey)
            put("paymentMethod", paymentMethod.trim().lowercase(Locale.US))
            put("countryCode", currentCountryCode())
            put("senderPhone", senderPhone.trim())
            put("transactionReference", transactionReference.trim())
            put("activationMode", activationMode)
            put("clientReference", clientReference)
            if (!preferredWhatsapp.isNullOrBlank()) put("preferredWhatsapp", preferredWhatsapp.trim())
            if (b64.isNotBlank()) put("screenshotBase64", b64)
        }

        return client.invokeClientApi("submit_bankily_payment", payload).map { json ->
            val pObj = json.getJSONObject("payment")
            BankilySubmitResult(
                payment = SupabaseBusinessClient.parseBankilyPayment(pObj),
                whatsappAutoSent = json.optBoolean("whatsappAutoSent", false),
                whatsappShareText = json.optString("whatsappShareText"),
                whatsappTargetNumber = json.optString("whatsappTargetNumber", "+22226749039")
            )
        }.also {
            refreshBootstrap(isSignedIn = true)
        }
    }

    suspend fun initiateCardCheckout(planKey: String, providerKey: String = "stripe"): Result<String> {
        val payload = JSONObject().apply {
            put("planKey", planKey)
            put("providerKey", providerKey)
        }
        val remote = client.invokeClientApi("initiate_card_checkout", payload).map { json ->
            json.optString("checkoutUrl")
        }
        if (remote.isSuccess && !remote.getOrNull().isNullOrBlank()) {
            return remote
        }
        val directLink = _state.value.globalConfig.cardPaymentLink.trim()
        if (_state.value.globalConfig.cardPaymentsEnabled && directLink.isNotBlank()) {
            val uid = _state.value.userId.orEmpty()
            val email = _state.value.userEmail.orEmpty()
            val url = directLink
                .replace("{plan_key}", Uri.encode(planKey))
                .replace("{plan}", Uri.encode(planKey))
                .replace("{user_id}", Uri.encode(uid))
                .replace("{email}", Uri.encode(email))
            return Result.success(url)
        }
        return remote
    }

    suspend fun updateNotificationPreferences(prefsModel: NotificationPreferences): Result<NotificationPreferences> {
        val pObj = JSONObject().apply {
            put("push_enabled", prefsModel.pushEnabled)
            put("new_movies", prefsModel.newMovies)
            put("new_tv_shows", prefsModel.newTvShows)
            put("personalized_recs", prefsModel.personalizedRecs)
            put("match_reminders", prefsModel.matchReminders)
            put("reminder_minutes_before", prefsModel.reminderMinutesBefore)
            put("morning_schedule", prefsModel.morningSchedule)
            put("morning_hour_local", prefsModel.morningHourLocal)
            put("lineup_alerts", prefsModel.lineupAlerts)
            put("highlights_alerts", prefsModel.highlightsAlerts)
            put("live_goals_cards", prefsModel.liveGoalsCards)
            put("live_halftime_fulltime", prefsModel.liveHalftimeFulltime)
            put("quiet_hours_enabled", prefsModel.quietHoursEnabled)
            put("quiet_start_hour", prefsModel.quietStartHour)
            put("quiet_end_hour", prefsModel.quietEndHour)
            put("daily_cap", prefsModel.dailyCap)
            put("timezone", TimeZone.getDefault().id)
        }
        return client.invokeClientApi("update_notification_preferences", JSONObject().apply {
            put("preferences", pObj)
        }).map { json ->
            val parsed = SupabaseBusinessClient.parseNotificationPreferences(json.optJSONObject("preferences"))
            _state.value = _state.value.copy(notificationPreferences = parsed)
            persistNotificationSnapshot(prefs, parsed, _state.value.follows)
            parsed
        }
    }

    suspend fun toggleFollow(
        followType: String,
        entityId: String,
        entityName: String
    ): Result<Boolean> {
        val payload = JSONObject().apply {
            put("followType", followType)
            put("entityId", entityId)
            put("entityName", entityName)
        }
        return client.invokeClientApi("toggle_follow", payload).map { json ->
            val follows = SupabaseBusinessClient.parseFollows(json.optJSONArray("follows"))
            _state.value = _state.value.copy(follows = follows)
            persistNotificationSnapshot(prefs, _state.value.notificationPreferences, follows)
            json.optBoolean("following", false)
        }
    }

    // =========================================================================
    // Owner & Delegated Staff Admin Control Centre APIs (All server RBAC checked)
    // =========================================================================

    suspend fun adminFetchOverview(): Result<AdminOverviewAnalytics> {
        return client.invokeAdminApi("get_overview").map { json ->
            val o = json.optJSONObject("overview") ?: JSONObject()
            AdminOverviewAnalytics(
                totalUsers = o.optInt("totalUsers"),
                activeUsers7d = o.optInt("activeUsers7d"),
                activePremiumUsers = o.optInt("activePremiumUsers"),
                freeOrExpiredUsers = o.optInt("freeOrExpiredUsers"),
                suspendedUsers = o.optInt("suspendedUsers"),
                confirmedRevenueMru = o.optDouble("confirmedRevenueMru", 0.0),
                confirmedRevenueUsd = o.optDouble("confirmedRevenueUsd", 0.0),
                pendingBankilyCount = o.optInt("pendingBankilyCount"),
                pendingBankilyMru = o.optDouble("pendingBankilyMru", 0.0),
                totalRedemptions = o.optInt("totalRedemptions"),
                totalReferrals = o.optInt("totalReferrals"),
                successfulReferrals = o.optInt("successfulReferrals"),
                notificationsDelivered = o.optInt("notificationsDelivered"),
                activeAnnouncements = o.optInt("activeAnnouncements")
            )
        }
    }

    suspend fun adminListUsers(query: String = ""): Result<List<AdminUserSummary>> {
        val payload = JSONObject().apply { put("query", query.trim()) }
        return client.invokeAdminApi("list_users", payload).map { json ->
            val arr = json.optJSONArray("users") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val u = arr.optJSONObject(i) ?: continue
                    add(parseAdminUser(u))
                }
            }
        }
    }

    suspend fun adminGetUserDetail(userId: String): Result<AdminUserDetail> {
        return client.invokeAdminApi("get_user_detail", JSONObject().apply { put("userId", userId) }).map { json ->
            val u = parseAdminUser(json.getJSONObject("user"))
            val paysArr = json.optJSONArray("payments") ?: JSONArray()
            val payments = buildList {
                for (i in 0 until paysArr.length()) {
                    paysArr.optJSONObject(i)?.let { add(SupabaseBusinessClient.parseBankilyPayment(it)) }
                }
            }
            val refs = parseReferrals(json.optJSONArray("referralsMade"))
            val ovArr = json.optJSONArray("featureOverrides") ?: JSONArray()
            val overrides = buildMap {
                for (i in 0 until ovArr.length()) {
                    val ov = ovArr.optJSONObject(i) ?: continue
                    put(ov.optString("feature_key"), ov.optBoolean("granted"))
                }
            }
            AdminUserDetail(
                user = u,
                payments = payments,
                referralsMade = refs,
                featureOverrides = overrides
            )
        }
    }

    suspend fun adminManageUserStatus(userId: String, suspend: Boolean, reason: String?): Result<Unit> {
        return client.invokeAdminApi("manage_user_status", JSONObject().apply {
            put("userId", userId)
            put("suspend", suspend)
            put("reason", reason ?: "")
        }).map { }
    }

    suspend fun adminManageUserSubscription(
        userId: String,
        operation: String,
        planKey: String,
        days: Int,
        reason: String,
        countsAsPaid: Boolean = false
    ): Result<Unit> {
        return client.invokeAdminApi("manage_user_subscription", JSONObject().apply {
            put("userId", userId)
            put("operation", operation)
            put("planKey", planKey)
            put("days", days)
            put("reason", reason)
            put("countsAsPaid", countsAsPaid)
        }).map { }
    }

    suspend fun adminListPlans(): Result<Pair<List<SubscriptionPlan>, List<RegionalPrice>>> {
        return client.invokeAdminApi("list_plans_admin").map { json ->
            SupabaseBusinessClient.parsePlans(json.optJSONArray("plans")) to
                SupabaseBusinessClient.parseRegionalPricing(json.optJSONArray("regionalPricing"))
        }
    }

    suspend fun adminUpsertPlan(plan: SubscriptionPlan): Result<Unit> {
        return client.invokeAdminApi("upsert_plan", JSONObject().apply {
            put("planKey", plan.planKey)
            put("title", plan.title)
            put("durationMonths", plan.durationMonths)
            put("durationDays", plan.durationDays)
            put("priceUsd", plan.priceUsd)
            put("priceMru", plan.priceMru)
            put("discountPercent", plan.discountPercent)
            put("promoLabel", plan.promoLabel ?: "")
            put("trialDays", plan.trialDays)
            put("isActive", plan.isActive)
            put("sortOrder", plan.sortOrder)
        }).map { }
    }

    suspend fun adminUpsertRegionalPrice(
        countryCode: String,
        currencyCode: String,
        planKey: String,
        amount: Double,
        isActive: Boolean = true
    ): Result<Unit> {
        return client.invokeAdminApi("upsert_regional_pricing", JSONObject().apply {
            put("countryCode", countryCode)
            put("currencyCode", currencyCode)
            put("planKey", planKey)
            put("amount", amount)
            put("isActive", isActive)
        }).map { }
    }

    suspend fun adminListPayments(statusFilter: String = "ALL"): Result<Triple<List<BankilyPaymentSubmission>, List<CardProviderConfig>, Int>> {
        return client.invokeAdminApi("list_payments", JSONObject().apply {
            put("status", statusFilter)
        }).map { json ->
            val arr = json.optJSONArray("bankilyPayments") ?: JSONArray()
            val payments = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(SupabaseBusinessClient.parseBankilyPayment(it)) }
                }
            }
            val cards = parseCardProviders(json.optJSONArray("cardProviders"))
            val cardTxCount = json.optJSONArray("cardTransactions")?.length() ?: 0
            Triple(payments, cards, cardTxCount)
        }
    }

    suspend fun adminReviewBankilyPayment(
        paymentId: String,
        decision: String, // APPROVE_DIRECT | APPROVE_CODE | REJECT | REQUEST_MORE_PROOF
        adminNote: String?
    ): Result<String?> {
        return client.invokeAdminApi("review_bankily_payment", JSONObject().apply {
            put("paymentId", paymentId)
            put("decision", decision)
            put("adminNote", adminNote.orEmpty())
        }).map { json ->
            json.optString("generatedCode").takeIf { it.isNotBlank() && it != "null" }
        }
    }

    suspend fun adminUpsertCardProvider(config: CardProviderConfig): Result<Unit> {
        return client.invokeAdminApi("upsert_card_provider", JSONObject().apply {
            put("providerKey", config.providerKey)
            put("displayName", config.displayName)
            put("isEnabled", config.isEnabled)
            put("mode", config.mode)
            put("checkoutUrlTemplate", config.checkoutUrlTemplate ?: "")
        }).map { }
    }

    suspend fun adminListReferrals(): Result<Triple<List<ReferralConfigRule>, List<ReferralEntry>, List<ReferralRewardEntry>>> {
        return client.invokeAdminApi("list_referrals_admin").map { json ->
            Triple(
                parseReferralConfigs(json.optJSONArray("referralConfigs")),
                parseReferrals(json.optJSONArray("referrals")),
                parseReferralRewards(json.optJSONArray("rewards"))
            )
        }
    }

    suspend fun adminUpdateReferralConfig(rule: ReferralConfigRule): Result<Unit> {
        return client.invokeAdminApi("update_referral_config", JSONObject().apply {
            put("planKey", rule.planKey)
            put("inviterRewardType", rule.inviterRewardType)
            put("inviterRewardValue", rule.inviterRewardValue)
            put("milestoneThreshold", rule.milestoneThreshold)
            put("invitedDiscountPercent", rule.invitedDiscountPercent)
            put("invitedBonusDays", rule.invitedBonusDays)
            put("isActive", rule.isActive)
        }).map { }
    }

    suspend fun adminReverseReferral(referralId: String, flagFraud: Boolean, reason: String): Result<Unit> {
        return client.invokeAdminApi("reverse_referral", JSONObject().apply {
            put("referralId", referralId)
            put("flagFraud", flagFraud)
            put("reason", reason)
        }).map { }
    }

    suspend fun adminListCodes(query: String = ""): Result<List<RedemptionCodeEntry>> {
        return client.invokeAdminApi("list_codes", JSONObject().apply { put("query", query) }).map { json ->
            parseCodes(json.optJSONArray("codes"))
        }
    }

    suspend fun adminGenerateCodes(
        planKey: String,
        count: Int,
        codeType: String,
        campaignName: String?,
        expiresInDays: Int
    ): Result<List<RedemptionCodeEntry>> {
        return client.invokeAdminApi("generate_codes", JSONObject().apply {
            put("planKey", planKey)
            put("count", count)
            put("codeType", codeType)
            put("campaignName", campaignName.orEmpty())
            put("expiresInDays", expiresInDays)
        }).map { json ->
            parseCodes(json.optJSONArray("codes"))
        }
    }

    suspend fun adminRevokeCode(code: String): Result<Unit> {
        return client.invokeAdminApi("revoke_code", JSONObject().apply { put("code", code) }).map { }
    }

    suspend fun adminListFeatures(): Result<List<FeaturePermissionRule>> {
        return client.invokeAdminApi("list_features").map { json ->
            val arr = json.optJSONArray("features") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        FeaturePermissionRule(
                            featureKey = o.optString("feature_key"),
                            label = o.optString("label"),
                            description = o.optString("description"),
                            accessTier = o.optString("access_tier", "FREE"),
                            isGloballyEnabled = o.optBoolean("is_globally_enabled", true),
                            rolloutPercent = o.optInt("rollout_percent", 100)
                        )
                    )
                }
            }
        }
    }

    suspend fun adminUpdateFeature(rule: FeaturePermissionRule): Result<Unit> {
        return client.invokeAdminApi("update_feature_permission", JSONObject().apply {
            put("featureKey", rule.featureKey)
            put("label", rule.label)
            put("description", rule.description)
            put("accessTier", rule.accessTier)
            put("isGloballyEnabled", rule.isGloballyEnabled)
            put("rolloutPercent", rule.rolloutPercent)
        }).map { }
    }

    suspend fun adminSetUserFeatureOverride(
        userId: String,
        featureKey: String,
        granted: Boolean?,
        reason: String = ""
    ): Result<Unit> {
        return client.invokeAdminApi("set_user_feature_override", JSONObject().apply {
            put("userId", userId)
            put("featureKey", featureKey)
            if (granted == null) {
                put("clear", true)
            } else {
                put("clear", false)
                put("granted", granted)
                put("reason", reason)
            }
        }).map { }
    }

    suspend fun adminListNotifications(): Result<Triple<List<NotificationCampaign>, List<AutomationCategoryConfig>, List<NotificationHistoryEntry>>> {
        return client.invokeAdminApi("list_notifications_admin").map { json ->
            val campArr = json.optJSONArray("campaigns") ?: JSONArray()
            val camps = buildList {
                for (i in 0 until campArr.length()) {
                    val o = campArr.optJSONObject(i) ?: continue
                    add(
                        NotificationCampaign(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            body = o.optString("body"),
                            targetAudience = o.optString("target_audience", "ALL"),
                            targetUserId = o.optString("target_user_id").takeIf { it.isNotBlank() && it != "null" },
                            deepLinkType = o.optString("deep_link_type", "HOME"),
                            deepLinkId = o.optString("deep_link_id").takeIf { it.isNotBlank() && it != "null" },
                            scheduledFor = o.optString("scheduled_for").takeIf { it.isNotBlank() && it != "null" },
                            status = o.optString("status", "DRAFT"),
                            sentCount = o.optInt("sent_count"),
                            failedCount = o.optInt("failed_count"),
                            createdAt = o.optString("created_at")
                        )
                    )
                }
            }
            val autoArr = json.optJSONArray("automationConfig") ?: JSONArray()
            val autos = buildList {
                for (i in 0 until autoArr.length()) {
                    val o = autoArr.optJSONObject(i) ?: continue
                    add(
                        AutomationCategoryConfig(
                            categoryKey = o.optString("category_key"),
                            label = o.optString("label"),
                            isEnabled = o.optBoolean("is_enabled", true),
                            defaultLeadMinutes = o.optInt("default_lead_minutes", 45),
                            maxPerDay = o.optInt("max_per_day", 3),
                            cooldownMinutes = o.optInt("cooldown_minutes", 60)
                        )
                    )
                }
            }
            Triple(camps, autos, parseNotifHistory(json.optJSONArray("recentHistory")))
        }
    }

    suspend fun adminUpdateNotificationAutomation(cfg: AutomationCategoryConfig): Result<Unit> {
        return client.invokeAdminApi("update_notification_automation", JSONObject().apply {
            put("categoryKey", cfg.categoryKey)
            put("isEnabled", cfg.isEnabled)
            put("defaultLeadMinutes", cfg.defaultLeadMinutes)
            put("maxPerDay", cfg.maxPerDay)
            put("cooldownMinutes", cfg.cooldownMinutes)
        }).map { }
    }

    suspend fun adminCreateAndSendCampaign(
        title: String,
        body: String,
        targetAudience: String,
        targetUserId: String?,
        deepLinkType: String,
        deepLinkId: String?,
        sendNow: Boolean,
        scheduledForIso: String?
    ): Result<String> {
        return client.invokeAdminApi("create_and_send_campaign", JSONObject().apply {
            put("title", title)
            put("body", body)
            put("targetAudience", targetAudience)
            if (!targetUserId.isNullOrBlank()) put("targetUserId", targetUserId)
            put("deepLinkType", deepLinkType)
            if (!deepLinkId.isNullOrBlank()) put("deepLinkId", deepLinkId)
            put("sendNow", sendNow)
            if (!scheduledForIso.isNullOrBlank()) put("scheduledFor", scheduledForIso)
        }).map { json ->
            formatCampaignDeliverySummary(sendNow, json.optJSONObject("deliveryStats"))
        }
    }

    suspend fun adminCancelCampaign(campaignId: String): Result<Unit> {
        return client.invokeAdminApi("cancel_campaign", JSONObject().apply { put("campaignId", campaignId) }).map { }
    }

    suspend fun adminUpdateGlobalConfig(cfg: GlobalAppConfig): Result<Unit> {
        persistBankLogosCache(cfg.paymentMethods, overwriteCleared = true)
        persistStoreLinksSnapshot(prefs, cfg.storeLinksConfig)
        prefs.edit().putString(KEY_APP_ICON_URL, cfg.appIconUrl.trim()).apply()
        val sectionsJson = JSONObject().apply {
            cfg.sectionsConfig.forEach { (k, v) -> put(k, v) }
        }
        val methodsArr = SupabaseBusinessClient.serializePaymentMethods(cfg.paymentMethods)
        return client.invokeAdminApi("update_global_config", JSONObject().apply {
            put("maintenance_mode", cfg.maintenanceMode)
            put("maintenance_message", cfg.maintenanceMessage)
            put("bankily_enabled", cfg.bankilyEnabled)
            put("bankily_phone", cfg.bankilyPhone)
            put("bankily_account_name", cfg.bankilyAccountName)
            put("bankily_instructions", cfg.bankilyInstructions)
            put("whatsapp_number", cfg.whatsappNumber)
            put("whatsapp_business_enabled", cfg.whatsappBusinessEnabled)
            put("card_payments_enabled", cfg.cardPaymentsEnabled)
            put("card_payment_link", cfg.cardPaymentLink.trim())
            put("payment_methods_config", methodsArr)
            put("referrals_enabled", cfg.referralsEnabled)
            put("promo_banner_enabled", cfg.promoBannerEnabled)
            put("promo_banner_title", cfg.promoBannerTitle)
            put("promo_banner_subtitle", cfg.promoBannerSubtitle)
            put("sections_config", sectionsJson)
            put("free_content_config", SupabaseBusinessClient.serializeFreeContentConfig(cfg.freeContentConfig))
            put("addons_config", SupabaseBusinessClient.serializeAddonsConfig(cfg.addonsConfig))
            put("app_icon_url", cfg.appIconUrl.trim())
            put("store_links_config", SupabaseBusinessClient.serializeStoreLinksConfig(cfg.storeLinksConfig))
        }).map { json ->
            json.optJSONObject("globalConfig")?.let { updatedObj ->
                val parsed = SupabaseBusinessClient.parseGlobalConfig(updatedObj)
                _state.value = _state.value.copy(
                    globalConfig = parsed.copy(paymentMethods = mergeCachedBankLogos(parsed.paymentMethods))
                )
            }
        }
    }

    suspend fun adminUpdateChannelsAndPatch(
        patch: AdminPatchRelease,
        notifyUsers: Boolean
    ): Result<AdminPatchRelease> {
        val nextVersion = if (patch.patchVersion > _state.value.globalConfig.channelsPatchConfig.patchVersion) {
            patch.patchVersion
        } else {
            _state.value.globalConfig.channelsPatchConfig.patchVersion + 1
        }
        val optimisticPatch = patch.copy(patchVersion = nextVersion)
        persistChannelsPatchSnapshot(prefs, optimisticPatch)
        _state.value = _state.value.copy(
            globalConfig = _state.value.globalConfig.copy(channelsPatchConfig = optimisticPatch)
        )
        if (!client.isConfigured()) {
            return Result.success(optimisticPatch)
        }
        return client.invokeAdminApi("update_channels_and_patch", JSONObject().apply {
            put("channels_patch_config", SupabaseBusinessClient.serializeChannelsPatchConfig(optimisticPatch))
            put("notifyUsers", notifyUsers)
        }).map { json ->
            val savedPatch = json.optJSONObject("patch")
                ?.let { SupabaseBusinessClient.parseChannelsPatchConfig(it) }
                ?: optimisticPatch
            persistChannelsPatchSnapshot(prefs, savedPatch)
            _state.value = _state.value.copy(
                globalConfig = _state.value.globalConfig.copy(channelsPatchConfig = savedPatch)
            )
            savedPatch
        }
    }

    fun markPatchInstalled(version: Int) {
        if (version <= 0) return
        val current = _installedPatchVersion.value
        val next = maxOf(current, version)
        _installedPatchVersion.value = next
        prefs.edit().putInt(KEY_INSTALLED_PATCH_VERSION, next).apply()
    }

    suspend fun adminUpdateFreeContentAndAddons(
        freeContentConfig: FreeContentConfig,
        addonsConfig: List<AdminAddonConfig>? = null
    ): Result<Unit> {
        lastLocalFreeContentSaveAtMs = System.currentTimeMillis()
        persistFreeContentSnapshot(prefs, freeContentConfig)
        addonsConfig?.let { persistAddonsSnapshot(prefs, it) }
        val optimisticCfg = _state.value.globalConfig.copy(
            freeContentConfig = freeContentConfig,
            addonsConfig = addonsConfig ?: _state.value.globalConfig.addonsConfig
        )
        _state.value = _state.value.copy(globalConfig = optimisticCfg)
        persistEntitlementSnapshot(prefs, _state.value.entitlements, freeContentConfig.strictPaywallEnabled)
        if (!client.isConfigured()) {
            return Result.success(Unit)
        }
        return client.invokeAdminApi("update_free_content_and_addons", JSONObject().apply {
            put("free_content_config", SupabaseBusinessClient.serializeFreeContentConfig(freeContentConfig))
            if (addonsConfig != null) {
                put("addons_config", SupabaseBusinessClient.serializeAddonsConfig(addonsConfig))
            }
        }).map { json ->
            json.optJSONObject("globalConfig")?.let { updatedObj ->
                val parsed = SupabaseBusinessClient.parseGlobalConfig(updatedObj)
                val mergedFree = if (updatedObj.optJSONObject("free_content_config") != null) {
                    parsed.freeContentConfig
                } else {
                    freeContentConfig
                }
                val mergedAddons = if (updatedObj.optJSONArray("addons_config") != null) {
                    parsed.addonsConfig
                } else {
                    addonsConfig ?: parsed.addonsConfig
                }
                persistFreeContentSnapshot(prefs, mergedFree)
                persistAddonsSnapshot(prefs, mergedAddons)
                _state.value = _state.value.copy(
                    globalConfig = parsed.copy(
                        paymentMethods = mergeCachedBankLogos(parsed.paymentMethods),
                        freeContentConfig = mergedFree,
                        addonsConfig = mergedAddons
                    )
                )
            }
            Unit
        }.recoverCatching {
            adminUpdateGlobalConfig(optimisticCfg).getOrThrow()
            Unit
        }
    }

    suspend fun adminUpdatePaymentSettings(
        bankilyEnabled: Boolean,
        cardPaymentsEnabled: Boolean,
        cardPaymentLink: String,
        whatsappNumber: String,
        paymentMethods: List<LocalBankMethodConfig>
    ): Result<Unit> {
        lastLocalPaymentSaveAtMs = System.currentTimeMillis()
        persistBankLogosCache(paymentMethods, overwriteCleared = true)
        val optimisticCfg = _state.value.globalConfig.copy(
            bankilyEnabled = bankilyEnabled,
            cardPaymentsEnabled = cardPaymentsEnabled,
            cardPaymentLink = cardPaymentLink.trim(),
            whatsappNumber = whatsappNumber.trim(),
            paymentMethods = paymentMethods
        )
        _state.value = _state.value.copy(globalConfig = optimisticCfg)
        if (!client.isConfigured()) {
            return Result.success(Unit)
        }
        val methodsArr = SupabaseBusinessClient.serializePaymentMethods(paymentMethods)
        return client.invokeAdminApi("update_payment_settings", JSONObject().apply {
            put("bankily_enabled", bankilyEnabled)
            put("card_payments_enabled", cardPaymentsEnabled)
            put("card_payment_link", cardPaymentLink.trim())
            put("whatsapp_number", whatsappNumber.trim())
            put("payment_methods_config", methodsArr)
        }).map { json ->
            val updatedObj = json.optJSONObject("globalConfig")
            val parsedCfg = if (updatedObj != null) {
                SupabaseBusinessClient.parseGlobalConfig(updatedObj)
            } else {
                optimisticCfg
            }
            val mergedMethods = paymentMethods.map { local ->
                val remote = parsedCfg.paymentMethods.firstOrNull { it.methodKey.equals(local.methodKey, ignoreCase = true) }
                if (remote != null && remote.logoUrl.isNotBlank()) remote
                else local
            }
            _state.value = _state.value.copy(globalConfig = parsedCfg.copy(paymentMethods = mergedMethods))
        }
    }

    suspend fun adminCreateAnnouncement(
        title: String,
        body: String,
        targetTier: String = "ALL",
        ctaLabel: String? = null
    ): Result<Unit> {
        return client.invokeAdminApi("upsert_announcement", JSONObject().apply {
            put("title", title)
            put("body", body)
            put("targetTier", targetTier)
            if (!ctaLabel.isNullOrBlank()) put("ctaLabel", ctaLabel)
        }).map { }
    }

    suspend fun adminUpdateVersionPolicy(policy: AppVersionPolicy): Result<Unit> {
        return client.invokeAdminApi("update_app_version_policy", JSONObject().apply {
            put("minSupportedVersionCode", policy.minSupportedVersionCode)
            put("minSupportedVersionName", policy.minSupportedVersionName)
            put("latestVersionCode", policy.latestVersionCode)
            put("latestVersionName", policy.latestVersionName)
            put("updateTitle", policy.updateTitle)
            put("updateNotes", policy.updateNotes)
            put("downloadUrl", policy.downloadUrl ?: "")
            put("forceUpdate", policy.forceUpdate)
        }).map { }
    }

    suspend fun adminListRoles(): Result<List<AdminRoleRecord>> {
        return client.invokeAdminApi("list_admin_roles").map { json ->
            val arr = json.optJSONArray("roles") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val pObj = o.optJSONObject("permissions")
                    val pMap = buildMap {
                        if (pObj != null) {
                            val keys = pObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                put(k, pObj.optBoolean(k, false))
                            }
                        }
                    }
                    add(
                        AdminRoleRecord(
                            email = o.optString("email"),
                            displayName = o.optString("display_name").takeIf { it.isNotBlank() && it != "null" },
                            whatsappNumber = o.optString("whatsapp_number").takeIf { it.isNotBlank() && it != "null" },
                            notes = o.optString("notes").takeIf { it.isNotBlank() && it != "null" },
                            roleName = o.optString("role_name"),
                            permissions = pMap,
                            isActive = o.optBoolean("is_active", true)
                        )
                    )
                }
            }
        }
    }

    suspend fun adminUpsertStaffRole(
        email: String,
        roleName: String,
        permissions: Map<String, Boolean>,
        isActive: Boolean,
        displayName: String = "",
        whatsappNumber: String = "",
        notes: String = ""
    ): Result<Unit> {
        val pObj = JSONObject().apply { permissions.forEach { (k, v) -> put(k, v) } }
        return client.invokeAdminApi("upsert_admin_role", JSONObject().apply {
            put("email", email.trim().lowercase(Locale.US))
            put("roleName", roleName)
            put("permissions", pObj)
            put("isActive", isActive)
            put("displayName", displayName.trim())
            put("whatsappNumber", whatsappNumber.trim())
            put("notes", notes.trim())
        }).map { }
    }

    suspend fun adminRemoveStaffRole(email: String): Result<Unit> {
        return client.invokeAdminApi("remove_admin_role", JSONObject().apply { put("email", email) }).map { }
    }

    suspend fun adminListAuditLogs(): Result<List<AuditLogEntry>> {
        return client.invokeAdminApi("list_audit_logs").map { json ->
            val arr = json.optJSONArray("auditLogs") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AuditLogEntry(
                            id = o.optString("id"),
                            actorEmail = o.optString("actor_email"),
                            actorRole = o.optString("actor_role"),
                            action = o.optString("action"),
                            targetType = o.optString("target_type").takeIf { it.isNotBlank() && it != "null" },
                            targetId = o.optString("target_id").takeIf { it.isNotBlank() && it != "null" },
                            detailsJson = o.optJSONObject("details")?.toString() ?: "{}",
                            createdAt = o.optString("created_at")
                        )
                    )
                }
            }
        }
    }

    // Internal parsers
    private fun parseAdminUser(u: JSONObject): AdminUserSummary = AdminUserSummary(
        userId = u.optString("user_id"),
        email = u.optString("email").takeIf { it.isNotBlank() && it != "null" },
        displayName = u.optString("display_name").takeIf { it.isNotBlank() && it != "null" },
        handle = u.optString("handle").takeIf { it.isNotBlank() && it != "null" },
        countryCode = u.optString("country_code", "US"),
        accountStatus = u.optString("account_status", "ACTIVE"),
        referralCode = u.optString("referral_code"),
        isPremium = u.optBoolean("isPremium", false),
        activePlanKey = u.optString("activePlanKey").takeIf { it.isNotBlank() && it != "null" },
        premiumExpiresAt = u.optString("premiumExpiresAt").takeIf { it.isNotBlank() && it != "null" },
        lastActiveAt = u.optString("last_active_at")
    )

    private fun parseReferralConfigs(arr: JSONArray?): List<ReferralConfigRule> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ReferralConfigRule(
                        planKey = o.optString("plan_key"),
                        inviterRewardType = o.optString("inviter_reward_type"),
                        inviterRewardValue = o.optDouble("inviter_reward_value", 0.0),
                        milestoneThreshold = o.optInt("milestone_threshold", 1),
                        invitedDiscountPercent = o.optDouble("invited_discount_percent", 0.0),
                        invitedBonusDays = o.optInt("invited_bonus_days", 0),
                        isActive = o.optBoolean("is_active", true)
                    )
                )
            }
        }
    }

    private fun parseReferrals(arr: JSONArray?): List<ReferralEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ReferralEntry(
                        id = o.optString("id"),
                        inviterUserId = o.optString("inviter_user_id"),
                        invitedUserId = o.optString("invited_user_id"),
                        referralCodeUsed = o.optString("referral_code_used"),
                        qualifyingPlanKey = o.optString("qualifying_plan_key").takeIf { it.isNotBlank() && it != "null" },
                        status = o.optString("status"),
                        fraudReason = o.optString("fraud_reason").takeIf { it.isNotBlank() && it != "null" },
                        createdAt = o.optString("created_at")
                    )
                )
            }
        }
    }

    private fun parseReferralRewards(arr: JSONArray?): List<ReferralRewardEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    ReferralRewardEntry(
                        id = o.optString("id"),
                        userId = o.optString("user_id"),
                        rewardType = o.optString("reward_type"),
                        rewardValue = o.optDouble("reward_value", 0.0),
                        planKey = o.optString("plan_key"),
                        status = o.optString("status"),
                        createdAt = o.optString("created_at")
                    )
                )
            }
        }
    }

    private fun parseCardProviders(arr: JSONArray?): List<CardProviderConfig> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    CardProviderConfig(
                        providerKey = o.optString("provider_key"),
                        displayName = o.optString("display_name"),
                        isEnabled = o.optBoolean("is_enabled", false),
                        mode = o.optString("mode", "TEST"),
                        checkoutUrlTemplate = o.optString("checkout_url_template").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
    }

    private fun parseCodes(arr: JSONArray?): List<RedemptionCodeEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RedemptionCodeEntry(
                        code = o.optString("code"),
                        planKey = o.optString("plan_key"),
                        durationDays = o.optInt("duration_days", 30),
                        codeType = o.optString("code_type", "PROMO"),
                        isRevoked = o.optBoolean("is_revoked", false),
                        usesCount = o.optInt("uses_count", 0),
                        maxUses = o.optInt("max_uses", 1),
                        expiresAt = o.optString("expires_at").takeIf { it.isNotBlank() && it != "null" },
                        campaignName = o.optString("campaign_name").takeIf { it.isNotBlank() && it != "null" },
                        redeemedByUserId = o.optString("redeemed_by_user_id").takeIf { it.isNotBlank() && it != "null" },
                        redeemedAt = o.optString("redeemed_at").takeIf { it.isNotBlank() && it != "null" },
                        createdAt = o.optString("created_at")
                    )
                )
            }
        }
    }

    private fun parseNotifHistory(arr: JSONArray?): List<NotificationHistoryEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    NotificationHistoryEntry(
                        id = o.optString("id"),
                        categoryKey = o.optString("category_key"),
                        title = o.optString("title"),
                        body = o.optString("body"),
                        deepLinkType = o.optString("deep_link_type").takeIf { it.isNotBlank() && it != "null" },
                        deepLinkId = o.optString("deep_link_id").takeIf { it.isNotBlank() && it != "null" },
                        status = o.optString("status", "SENT"),
                        sentAt = o.optString("sent_at")
                    )
                )
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "beyond_business_snapshot"
        private const val KEY_NOTIF_PREFS_JSON = "cached_notification_prefs_json"
        private const val KEY_FOLLOWS_JSON = "cached_follows_json"
        private const val KEY_FREE_CONTENT_JSON = "cached_free_content_json"
        private const val KEY_ADDONS_CONFIG_JSON = "cached_addons_config_json"
        private const val KEY_APP_ICON_URL = "cached_app_icon_url"
        private const val KEY_STORE_LINKS_JSON = "cached_store_links_json"
        private const val KEY_CHANNELS_PATCH_JSON = "cached_channels_patch_json"
        private const val KEY_INSTALLED_PATCH_VERSION = "installed_patch_version"
        private const val KEY_ACCOUNT_CREATED_AT = "cached_account_created_at"
        private const val KEY_CMS_CHANNELS_JSON = "cached_cms_channels_json"

        internal fun persistCmsChannelsSnapshot(
            prefs: android.content.SharedPreferences,
            state: CmsLiveChannelsState
        ) {
            prefs.edit()
                .putString(KEY_CMS_CHANNELS_JSON, SupabaseBusinessClient.serializeCmsLiveChannelsState(state).toString())
                .apply()
        }

        internal fun readCachedCmsChannelsState(
            prefs: android.content.SharedPreferences
        ): CmsLiveChannelsState {
            val raw = prefs.getString(KEY_CMS_CHANNELS_JSON, null)
            if (raw.isNullOrBlank()) return CmsLiveChannelsState()
            return runCatching { SupabaseBusinessClient.parseCmsLiveChannelsState(JSONObject(raw)) }
                .getOrDefault(CmsLiveChannelsState())
        }

        internal fun persistStoreLinksSnapshot(
            prefs: android.content.SharedPreferences,
            cfg: StoreLinksConfig
        ) {
            prefs.edit()
                .putString(KEY_STORE_LINKS_JSON, SupabaseBusinessClient.serializeStoreLinksConfig(cfg).toString())
                .apply()
        }

        internal fun readCachedStoreLinks(
            prefs: android.content.SharedPreferences
        ): StoreLinksConfig {
            val raw = prefs.getString(KEY_STORE_LINKS_JSON, null)
            if (raw.isNullOrBlank()) return StoreLinksConfig()
            return runCatching { SupabaseBusinessClient.parseStoreLinksConfig(JSONObject(raw)) }
                .getOrDefault(StoreLinksConfig())
        }

        internal fun persistChannelsPatchSnapshot(
            prefs: android.content.SharedPreferences,
            patch: AdminPatchRelease
        ) {
            prefs.edit()
                .putString(KEY_CHANNELS_PATCH_JSON, SupabaseBusinessClient.serializeChannelsPatchConfig(patch).toString())
                .apply()
        }

        internal fun readCachedChannelsPatch(
            prefs: android.content.SharedPreferences
        ): AdminPatchRelease {
            val raw = prefs.getString(KEY_CHANNELS_PATCH_JSON, null)
            if (raw.isNullOrBlank()) return AdminPatchRelease()
            return runCatching { SupabaseBusinessClient.parseChannelsPatchConfig(JSONObject(raw)) }
                .getOrDefault(AdminPatchRelease())
        }

        fun resolveUniqueUserReferralCode(userId: String?, serverCode: String?): String {
            val cleanUid = userId?.trim().takeIf { !it.isNullOrBlank() && it != "null" } ?: return ""
            val cleanServer = serverCode?.trim()?.uppercase(Locale.US).orEmpty()
            if (cleanServer.isNotBlank() && cleanServer != "NULL" && cleanServer != "BEYOND") {
                return cleanServer
            }
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(cleanUid.toByteArray(Charsets.UTF_8))
            val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val suffix = buildString(7) {
                for (i in 0 until 7) {
                    val b = digest[i].toInt() and 0xFF
                    append(alphabet[b % alphabet.length])
                }
            }
            return "BYD$suffix"
        }

        internal fun persistFreeContentSnapshot(
            prefs: android.content.SharedPreferences,
            cfg: FreeContentConfig
        ) {
            prefs.edit()
                .putString(KEY_FREE_CONTENT_JSON, SupabaseBusinessClient.serializeFreeContentConfig(cfg).toString())
                .putBoolean("cached_strict_paywall", cfg.strictPaywallEnabled)
                .apply()
        }

        internal fun readCachedFreeContentConfig(
            prefs: android.content.SharedPreferences
        ): FreeContentConfig? {
            val raw = prefs.getString(KEY_FREE_CONTENT_JSON, null)
            if (raw.isNullOrBlank()) return null
            return runCatching { SupabaseBusinessClient.parseFreeContentConfig(JSONObject(raw)) }.getOrNull()
        }

        internal fun persistAddonsSnapshot(
            prefs: android.content.SharedPreferences,
            addons: List<AdminAddonConfig>
        ) {
            prefs.edit()
                .putString(KEY_ADDONS_CONFIG_JSON, SupabaseBusinessClient.serializeAddonsConfig(addons).toString())
                .apply()
        }

        internal fun readCachedAddonsConfig(
            prefs: android.content.SharedPreferences
        ): List<AdminAddonConfig> {
            val raw = prefs.getString(KEY_ADDONS_CONFIG_JSON, null)
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching { SupabaseBusinessClient.parseAddonsConfig(JSONArray(raw)) }.getOrDefault(emptyList())
        }

        internal fun persistNotificationSnapshot(
            prefs: android.content.SharedPreferences,
            notifPrefs: NotificationPreferences,
            follows: List<UserFollowEntry>
        ) {
            val pObj = JSONObject().apply {
                put("push_enabled", notifPrefs.pushEnabled)
                put("new_movies", notifPrefs.newMovies)
                put("new_tv_shows", notifPrefs.newTvShows)
                put("personalized_recs", notifPrefs.personalizedRecs)
                put("match_reminders", notifPrefs.matchReminders)
                put("reminder_minutes_before", notifPrefs.reminderMinutesBefore)
                put("morning_schedule", notifPrefs.morningSchedule)
                put("morning_hour_local", notifPrefs.morningHourLocal)
                put("lineup_alerts", notifPrefs.lineupAlerts)
                put("highlights_alerts", notifPrefs.highlightsAlerts)
                put("live_goals_cards", notifPrefs.liveGoalsCards)
                put("live_halftime_fulltime", notifPrefs.liveHalftimeFulltime)
                put("quiet_hours_enabled", notifPrefs.quietHoursEnabled)
                put("quiet_start_hour", notifPrefs.quietStartHour)
                put("quiet_end_hour", notifPrefs.quietEndHour)
                put("daily_cap", notifPrefs.dailyCap)
                put("timezone", notifPrefs.timezone)
            }
            val fArr = JSONArray()
            follows.forEach { f ->
                fArr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("follow_type", f.followType)
                        put("entity_id", f.entityId)
                        put("entity_name", f.entityName)
                    }
                )
            }
            prefs.edit()
                .putString(KEY_NOTIF_PREFS_JSON, pObj.toString())
                .putString(KEY_FOLLOWS_JSON, fArr.toString())
                .apply()
        }

        fun cachedNotificationPreferences(context: Context): NotificationPreferences {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_NOTIF_PREFS_JSON, null)
            return if (raw.isNullOrBlank()) {
                NotificationPreferences()
            } else {
                runCatching { SupabaseBusinessClient.parseNotificationPreferences(JSONObject(raw)) }
                    .getOrDefault(NotificationPreferences())
            }
        }

        fun cachedFollows(context: Context): List<UserFollowEntry> {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_FOLLOWS_JSON, null)
            return if (raw.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching { SupabaseBusinessClient.parseFollows(JSONArray(raw)) }
                    .getOrDefault(emptyList())
            }
        }

        internal fun persistEntitlementSnapshot(
            prefs: android.content.SharedPreferences,
            entitlements: UserEntitlements,
            strictPaywallEnabled: Boolean
        ) {
            prefs.edit()
                .putBoolean("cached_is_premium", entitlements.effectiveIsPremium())
                .putInt("cached_days_remaining", entitlements.daysRemaining)
                .putString("cached_tier", entitlements.tier)
                .putBoolean("cached_strict_paywall", strictPaywallEnabled)
                .apply()
        }

        fun cachedMembershipSummary(context: Context): Triple<Boolean, Int, Boolean> {
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return Triple(
                sp.getBoolean("cached_is_premium", false),
                sp.getInt("cached_days_remaining", 0),
                sp.getBoolean("cached_strict_paywall", false)
            )
        }

        internal fun formatCampaignDeliverySummary(sendNow: Boolean, stats: JSONObject?): String {
            if (!sendNow || stats == null) return "Campaign saved."
            val sent = stats.optInt("sent", 0)
            val queued = stats.optInt("queued", 0)
            val deliveredTotal = stats.optInt("deliveredTotal", sent + queued)
            val skipped = stats.optInt("skipped", 0)
            return when {
                deliveredTotal > 0 ->
                    "Delivered/queued to $deliveredTotal account(s) ($sent push, $queued offline/in-app queue)."
                skipped > 0 ->
                    "No eligible user accounts found ($skipped skipped)."
                else -> "Broadcast saved & queued."
            }
        }

        internal fun filterAnnouncementsForAccount(
            announcements: List<AppAnnouncement>,
            accountCreatedAtMs: Long?
        ): List<AppAnnouncement> {
            if (accountCreatedAtMs == null || accountCreatedAtMs <= 0L) return announcements
            return announcements.filter { ann ->
                val annMs = com.example.beyond.notifications.BeyondRemoteNotificationDispatcher.parseIsoMillis(ann.createdAt)
                annMs == null || annMs >= accountCreatedAtMs
            }
        }
    }
}
