package com.example.beyond.business

import com.example.BeyondApplication
import com.example.live.data.database.LiveCredentialVault
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class SupabaseBusinessClient(
    private val credentialVault: LiveCredentialVault,
    private val httpClient: OkHttpClient = BeyondApplication.httpClient(
        connectTimeoutSec = 10L,
        readTimeoutSec = 20L
    ),
    private val idTokenProvider: (suspend () -> String?)? = null
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun isConfigured(): Boolean = credentialVault.getSupabaseConfig().isConfigured

    private suspend fun resolveUserIdToken(): String? {
        if (idTokenProvider != null) return idTokenProvider.invoke()
        return runCatching {
            Firebase.auth.currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull()
    }

    suspend fun invokeClientApi(
        action: String,
        payload: JSONObject = JSONObject(),
        requireUserToken: Boolean = true
    ): Result<JSONObject> = invokeFunction("beyond-client-api", action, payload, requireUserToken)

    suspend fun invokeAdminApi(
        action: String,
        payload: JSONObject = JSONObject()
    ): Result<JSONObject> = invokeFunction("beyond-admin-api", action, payload, requireUserToken = true)

    private suspend fun invokeFunction(
        functionName: String,
        action: String,
        payload: JSONObject,
        requireUserToken: Boolean
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val cfg = credentialVault.getSupabaseConfig()
        if (!cfg.isConfigured) {
            return@withContext Result.failure(IllegalStateException("Backend service is not configured."))
        }

        val token = if (requireUserToken) resolveUserIdToken() else null
        if (requireUserToken && token.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Please sign in with Google first."))
        }

        val requestJson = JSONObject(payload.toString()).apply {
            put("action", action)
        }

        val reqBuilder = Request.Builder()
            .url("${cfg.baseUrl}/functions/v1/$functionName")
            .header("apikey", cfg.cleanAnonKey)
            .header("Content-Type", "application/json")
            .post(requestJson.toString().toRequestBody(jsonMediaType))

        if (cfg.isJwtKey) {
            reqBuilder.header("Authorization", "Bearer ${cfg.cleanAnonKey}")
        }
        if (!token.isNullOrBlank()) {
            reqBuilder.header("x-beyond-user-token", token)
        }

        runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!resp.isSuccessful) {
                    val errMsg = extractJsonErrorMessage(obj, resp.code)
                    throw IllegalStateException(errMsg)
                }
                obj
            }
        }
    }

    companion object {
        internal fun extractJsonErrorMessage(obj: JSONObject, statusCode: Int): String {
            fun unwrap(value: Any?): String? {
                return when (value) {
                    null, JSONObject.NULL -> null
                    is JSONObject -> {
                        val candidates = listOf(
                            value.opt("message"),
                            value.opt("error"),
                            value.opt("error_description"),
                            value.opt("details"),
                            value.opt("hint")
                        )
                        candidates.firstNotNullOfOrNull { unwrap(it) }
                    }
                    is String -> {
                        val clean = value.trim()
                        if (clean.isNotBlank() && clean != "null" && clean != "[object Object]") clean else null
                    }
                    else -> {
                        val clean = value.toString().trim()
                        if (clean.isNotBlank() && clean != "null" && clean != "[object Object]") clean else null
                    }
                }
            }
            return unwrap(obj.opt("error"))
                ?: unwrap(obj.opt("message"))
                ?: unwrap(obj.opt("details"))
                ?: "Request failed ($statusCode)"
        }

        fun parseIsoEpochMs(raw: String?): Long {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank()) return 0L
            var normalized = clean
            if (normalized.length > 10 && normalized[10] == ' ') {
                normalized = normalized.substring(0, 10) + "T" + normalized.substring(11)
            }
            if (Regex(".*[+-]\\d{2}$").matches(normalized)) {
                normalized += ":00"
            }
            runCatching { return java.time.Instant.parse(normalized).toEpochMilli() }
            runCatching { return java.time.OffsetDateTime.parse(normalized).toInstant().toEpochMilli() }
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
            )
            for (p in patterns) {
                runCatching {
                    val fmt = SimpleDateFormat(p, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val d = fmt.parse(normalized)
                    if (d != null) return d.time
                }
            }
            return 0L
        }

        fun parsePlans(arr: JSONArray?): List<SubscriptionPlan> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        SubscriptionPlan(
                            planKey = o.optString("plan_key"),
                            title = o.optString("title"),
                            durationMonths = o.optInt("duration_months", 1),
                            durationDays = o.optInt("duration_days", 30),
                            priceUsd = o.optDouble("price_usd", 0.0),
                            priceMru = o.optDouble("price_mru", 0.0),
                            discountPercent = o.optDouble("discount_percent", 0.0),
                            promoLabel = o.optString("promo_label").takeIf { it.isNotBlank() && it != "null" },
                            trialDays = o.optInt("trial_days", 0),
                            isActive = o.optBoolean("is_active", true),
                            sortOrder = o.optInt("sort_order", i)
                        )
                    )
                }
            }.sortedBy { it.sortOrder }
        }

        fun parseRegionalPricing(arr: JSONArray?): List<RegionalPrice> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        RegionalPrice(
                            countryCode = o.optString("country_code"),
                            currencyCode = o.optString("currency_code"),
                            planKey = o.optString("plan_key"),
                            amount = o.optDouble("amount", 0.0),
                            isActive = o.optBoolean("is_active", true)
                        )
                    )
                }
            }
        }

        fun parsePaymentMethods(
            arr: JSONArray?,
            defaultPhone: String = "26749039",
            defaultWhatsapp: String = "+22226749039",
            defaultAccountName: String = "Beyond"
        ): List<LocalBankMethodConfig> {
            val defaults = LocalBankMethodConfig.defaultMauritanianMethods(defaultPhone, defaultWhatsapp, defaultAccountName)
            if (arr == null || arr.length() == 0) return defaults
            val parsedByKey = mutableMapOf<String, LocalBankMethodConfig>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val key = o.optString("method_key").trim().lowercase(Locale.US)
                if (key.isBlank()) continue
                parsedByKey[key] = LocalBankMethodConfig(
                    methodKey = key,
                    displayName = o.optString("display_name").ifBlank { key.replaceFirstChar { it.uppercaseChar() } },
                    phone = o.optString("phone", defaultPhone).ifBlank { defaultPhone },
                    whatsappNumber = o.optString("whatsapp_number", defaultWhatsapp).ifBlank { defaultWhatsapp },
                    accountName = o.optString("account_name", defaultAccountName).ifBlank { defaultAccountName },
                    instructions = o.optString("instructions"),
                    isEnabled = o.optBoolean("is_enabled", true),
                    logoUrl = o.optString("logo_url").takeIf { it != "null" }.orEmpty()
                )
            }
            if (parsedByKey.isEmpty()) return defaults
            val merged = defaults.map { def -> parsedByKey[def.methodKey] ?: def }
            val extras = parsedByKey.values.filter { extra -> defaults.none { it.methodKey == extra.methodKey } }
            return merged + extras
        }

        fun serializePaymentMethods(methods: List<LocalBankMethodConfig>): JSONArray {
            return JSONArray().apply {
                methods.forEach { m ->
                    put(
                        JSONObject().apply {
                            put("method_key", m.methodKey)
                            put("display_name", m.displayName)
                            put("phone", m.phone.trim())
                            put("whatsapp_number", m.whatsappNumber.trim())
                            put("account_name", m.accountName.trim())
                            put("instructions", m.instructions.trim())
                            put("is_enabled", m.isEnabled)
                            put("logo_url", m.logoUrl.trim())
                        }
                    )
                }
            }
        }

        fun parseFreeContentConfig(o: JSONObject?): FreeContentConfig {
            if (o == null) return FreeContentConfig()
            fun readStringList(key: String): List<String> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank() && s != "null") add(s)
                    }
                }
            }
            return FreeContentConfig(
                strictPaywallEnabled = o.optBoolean("strict_paywall_enabled", true),
                freeMovies = readStringList("free_movies"),
                freeChannels = readStringList("free_channels"),
                freeSections = readStringList("free_sections")
            )
        }

        fun serializeFreeContentConfig(cfg: FreeContentConfig): JSONObject {
            return JSONObject().apply {
                put("strict_paywall_enabled", cfg.strictPaywallEnabled)
                put("free_movies", JSONArray(cfg.freeMovies.map { it.trim() }.filter { it.isNotBlank() }.distinct()))
                put("free_channels", JSONArray(cfg.freeChannels.map { it.trim() }.filter { it.isNotBlank() }.distinct()))
                put("free_sections", JSONArray(cfg.freeSections.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.distinct()))
            }
        }

        fun parseAddonsConfig(arr: JSONArray?): List<AdminAddonConfig> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    val name = o.optString("name").trim()
                    val url = o.optString("manifest_url").ifBlank { o.optString("manifestUrl") }.trim()
                    if (id.isBlank() && url.isBlank()) continue
                    add(
                        AdminAddonConfig(
                            id = id.ifBlank { "addon.$i" },
                            name = name.ifBlank { id },
                            manifestUrl = url,
                            category = o.optString("category", "Catalogs").ifBlank { "Catalogs" },
                            isEnabled = o.optBoolean("is_enabled", o.optBoolean("isEnabled", true))
                        )
                    )
                }
            }
        }

        fun serializeAddonsConfig(addons: List<AdminAddonConfig>): JSONArray {
            return JSONArray().apply {
                addons.forEach { a ->
                    put(
                        JSONObject().apply {
                            put("id", a.id)
                            put("name", a.name)
                            put("manifest_url", a.manifestUrl.trim())
                            put("category", a.category)
                            put("is_enabled", a.isEnabled)
                        }
                    )
                }
            }
        }

        fun parseFeaturePermissions(arr: JSONArray?): List<FeaturePermissionRule> {
            if (arr == null) return emptyList()
            return buildList {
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

        fun parseStoreLinksConfig(o: JSONObject?): StoreLinksConfig {
            if (o == null) return StoreLinksConfig()
            fun clean(k: String): String = o.optString(k).takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            return StoreLinksConfig(
                directDownloadUrl = clean("direct_download_url"),
                playStoreUrl = clean("play_store_url"),
                appStoreUrl = clean("app_store_url"),
                appGalleryUrl = clean("app_gallery_url"),
                websiteUrl = clean("website_url")
            )
        }

        fun serializeStoreLinksConfig(cfg: StoreLinksConfig): JSONObject {
            return JSONObject().apply {
                put("direct_download_url", cfg.directDownloadUrl.trim())
                put("play_store_url", cfg.playStoreUrl.trim())
                put("app_store_url", cfg.appStoreUrl.trim())
                put("app_gallery_url", cfg.appGalleryUrl.trim())
                put("website_url", cfg.websiteUrl.trim())
            }
        }

        fun parseChannelsPatchConfig(o: JSONObject?): AdminPatchRelease {
            if (o == null) return AdminPatchRelease()
            val highlightsArr = o.optJSONArray("feature_highlights")
            val highlights = buildList {
                if (highlightsArr != null) {
                    for (i in 0 until highlightsArr.length()) {
                        val s = highlightsArr.optString(i).trim()
                        if (s.isNotBlank() && s != "null") add(s)
                    }
                }
            }
            val overridesArr = o.optJSONArray("channel_overrides")
            val overrides = buildList {
                if (overridesArr != null) {
                    for (i in 0 until overridesArr.length()) {
                        val item = overridesArr.optJSONObject(i) ?: continue
                        val chId = item.optString("channel_id").ifBlank { item.optString("channelId") }.trim()
                        val chName = item.optString("channel_name").ifBlank { item.optString("channelName") }.trim()
                        if (chId.isBlank() && chName.isBlank()) continue
                        add(
                            ChannelPatchOverride(
                                channelId = chId,
                                channelName = chName,
                                streamUrl = item.optString("stream_url").ifBlank { item.optString("streamUrl") }.takeIf { it != "null" }.orEmpty().trim(),
                                logoUrl = item.optString("logo_url").ifBlank { item.optString("logoUrl") }.takeIf { it != "null" }.orEmpty().trim(),
                                category = item.optString("category").takeIf { it != "null" }.orEmpty().trim()
                            )
                        )
                    }
                }
            }
            val playlistsArr = o.optJSONArray("playlists")
            val playlists = buildList {
                if (playlistsArr != null) {
                    for (i in 0 until playlistsArr.length()) {
                        val item = playlistsArr.optJSONObject(i) ?: continue
                        val name = item.optString("name").trim()
                        val url = item.optString("playlist_url").ifBlank { item.optString("playlistUrl") }.takeIf { it != "null" }.orEmpty().trim()
                        val content = item.optString("m3u_content").ifBlank { item.optString("m3uContent") }.takeIf { it != "null" }.orEmpty().trim()
                        if (url.isBlank() && content.isBlank()) continue
                        add(
                            AdminPlaylistPatchEntry(
                                id = item.optString("id").ifBlank { "pl_$i" },
                                name = name.ifBlank { "Patch Playlist ${i + 1}" },
                                playlistUrl = url,
                                m3uContent = content,
                                category = item.optString("category", "Live").ifBlank { "Live" },
                                enabled = item.optBoolean("enabled", true)
                            )
                        )
                    }
                }
            }
            return AdminPatchRelease(
                patchVersion = o.optInt("patch_version", 0),
                title = o.optString("title").takeIf { it != "null" }.orEmpty(),
                notes = o.optString("notes").takeIf { it != "null" }.orEmpty(),
                featureHighlights = highlights,
                channelOverrides = overrides,
                playlists = playlists,
                publishedAt = o.optString("published_at").takeIf { it != "null" }.orEmpty()
            )
        }

        fun serializeChannelsPatchConfig(patch: AdminPatchRelease): JSONObject {
            return JSONObject().apply {
                put("patch_version", patch.patchVersion)
                put("title", patch.title.trim())
                put("notes", patch.notes.trim())
                put("feature_highlights", JSONArray(patch.featureHighlights.map { it.trim() }.filter { it.isNotBlank() }))
                put("channel_overrides", JSONArray().apply {
                    patch.channelOverrides.forEach { ov ->
                        put(JSONObject().apply {
                            put("channel_id", ov.channelId.trim())
                            put("channel_name", ov.channelName.trim())
                            put("stream_url", ov.streamUrl.trim())
                            put("logo_url", ov.logoUrl.trim())
                            put("category", ov.category.trim())
                        })
                    }
                })
                put("playlists", JSONArray().apply {
                    patch.playlists.forEach { pl ->
                        put(JSONObject().apply {
                            put("id", pl.id.trim())
                            put("name", pl.name.trim())
                            put("playlist_url", pl.playlistUrl.trim())
                            put("m3u_content", pl.m3uContent)
                            put("category", pl.category.trim())
                            put("enabled", pl.enabled)
                        })
                    }
                })
                put("published_at", patch.publishedAt)
            }
        }

        fun parseGlobalConfig(o: JSONObject?): GlobalAppConfig {
            if (o == null) return GlobalAppConfig()
            val secObj = o.optJSONObject("sections_config")
            val secMap = buildMap<String, Boolean> {
                if (secObj != null) {
                    val keys = secObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, secObj.optBoolean(k, true))
                    }
                }
            }.ifEmpty { GlobalAppConfig().sectionsConfig }

            val bankilyPhone = o.optString("bankily_phone", "26749039").ifBlank { "26749039" }
            val bankilyAccount = o.optString("bankily_account_name", "Beyond").ifBlank { "Beyond" }
            val whatsappNum = o.optString("whatsapp_number", "+22226749039").ifBlank { "+22226749039" }
            val methods = parsePaymentMethods(
                o.optJSONArray("payment_methods_config"),
                defaultPhone = bankilyPhone,
                defaultWhatsapp = whatsappNum,
                defaultAccountName = bankilyAccount
            )

            return GlobalAppConfig(
                maintenanceMode = o.optBoolean("maintenance_mode", false),
                maintenanceMessage = o.optString("maintenance_message"),
                bankilyEnabled = o.optBoolean("bankily_enabled", true),
                bankilyPhone = bankilyPhone,
                bankilyAccountName = bankilyAccount,
                bankilyInstructions = o.optString("bankily_instructions"),
                whatsappNumber = whatsappNum,
                whatsappBusinessEnabled = o.optBoolean("whatsapp_business_enabled", false),
                cardPaymentsEnabled = o.optBoolean("card_payments_enabled", false),
                cardPaymentLink = o.optString("card_payment_link").takeIf { it != "null" }.orEmpty(),
                paymentMethods = methods,
                referralsEnabled = o.optBoolean("referrals_enabled", true),
                promoBannerEnabled = o.optBoolean("promo_banner_enabled", false),
                promoBannerTitle = o.optString("promo_banner_title"),
                promoBannerSubtitle = o.optString("promo_banner_subtitle"),
                sectionsConfig = secMap,
                freeContentConfig = parseFreeContentConfig(o.optJSONObject("free_content_config")),
                addonsConfig = parseAddonsConfig(o.optJSONArray("addons_config")),
                appIconUrl = o.optString("app_icon_url").takeIf { it != "null" }.orEmpty(),
                storeLinksConfig = parseStoreLinksConfig(o.optJSONObject("store_links_config")),
                channelsPatchConfig = parseChannelsPatchConfig(o.optJSONObject("channels_patch_config"))
            )
        }

        fun parseVersionPolicy(o: JSONObject?): AppVersionPolicy {
            if (o == null) return AppVersionPolicy()
            return AppVersionPolicy(
                minSupportedVersionCode = o.optInt("min_supported_version_code", 1),
                minSupportedVersionName = o.optString("min_supported_version_name", "1.0"),
                latestVersionCode = o.optInt("latest_version_code", 1),
                latestVersionName = o.optString("latest_version_name", "1.0"),
                updateTitle = o.optString("update_title", "Update Available"),
                updateNotes = o.optString("update_notes"),
                downloadUrl = o.optString("download_url").takeIf { it.isNotBlank() && it != "null" },
                forceUpdate = o.optBoolean("force_update", false)
            )
        }

        fun parseAdminAccess(o: JSONObject?): AdminAccessState {
            if (o == null) return AdminAccessState()
            val permsObj = o.optJSONObject("permissions")
            val perms = buildMap {
                if (permsObj != null) {
                    val keys = permsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, permsObj.optBoolean(k, false))
                    }
                }
            }
            return AdminAccessState(
                isAdmin = o.optBoolean("isAdmin", false),
                isOwner = o.optBoolean("isOwner", false),
                roleName = o.optString("roleName", "USER"),
                permissions = perms
            )
        }

        fun parseEntitlements(o: JSONObject?): UserEntitlements {
            if (o == null) return UserEntitlements()
            val featObj = o.optJSONObject("features")
            val featMap = buildMap {
                if (featObj != null) {
                    val keys = featObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        put(k, featObj.optBoolean(k, false))
                    }
                }
            }
            val expRaw = o.optString("expiresAt").takeIf { it.isNotBlank() && it != "null" }
            return UserEntitlements(
                tier = o.optString("tier", "FREE"),
                isPremium = o.optBoolean("isPremium", false),
                activePlanKey = o.optString("activePlanKey").takeIf { it.isNotBlank() && it != "null" },
                subscriptionSource = o.optString("subscriptionSource").takeIf { it.isNotBlank() && it != "null" },
                expiresAt = expRaw,
                expiresAtEpochMs = parseIsoEpochMs(expRaw),
                daysRemaining = o.optInt("daysRemaining", 0),
                features = featMap
            )
        }

        fun parseBankilyPayment(o: JSONObject): BankilyPaymentSubmission {
            val userObj = o.optJSONObject("beyond_users")
            return BankilyPaymentSubmission(
                id = o.optString("id"),
                userId = o.optString("user_id"),
                userEmail = userObj?.optString("email")?.takeIf { it.isNotBlank() && it != "null" },
                userDisplayName = userObj?.optString("display_name")?.takeIf { it.isNotBlank() && it != "null" },
                planKey = o.optString("plan_key"),
                paymentMethod = o.optString("payment_method", "bankily").ifBlank { "bankily" },
                targetPhone = o.optString("target_phone").takeIf { it.isNotBlank() && it != "null" },
                targetWhatsapp = o.optString("target_whatsapp").takeIf { it.isNotBlank() && it != "null" },
                countryCode = o.optString("country_code", "MR"),
                amountExpected = o.optDouble("amount_expected", 0.0),
                currency = o.optString("currency", "MRU"),
                referenceCode = o.optString("reference_code"),
                senderPhone = o.optString("sender_phone").takeIf { it.isNotBlank() && it != "null" },
                transactionReference = o.optString("transaction_reference").takeIf { it.isNotBlank() && it != "null" },
                screenshotPreviewUrl = o.optString("screenshot_preview_url").takeIf { it.isNotBlank() && it != "null" },
                activationMode = o.optString("activation_mode", "DIRECT"),
                status = o.optString("status", "PENDING"),
                adminNote = o.optString("admin_note").takeIf { it.isNotBlank() && it != "null" },
                generatedCode = o.optString("generated_code").takeIf { it.isNotBlank() && it != "null" },
                whatsappForwarded = o.optBoolean("whatsapp_forwarded", false),
                reviewedBy = o.optString("reviewed_by").takeIf { it.isNotBlank() && it != "null" },
                createdAt = o.optString("created_at")
            )
        }

        fun parseNotificationPreferences(o: JSONObject?): NotificationPreferences {
            if (o == null) return NotificationPreferences()
            return NotificationPreferences(
                pushEnabled = o.optBoolean("push_enabled", true),
                newMovies = o.optBoolean("new_movies", true),
                newTvShows = o.optBoolean("new_tv_shows", true),
                personalizedRecs = o.optBoolean("personalized_recs", true),
                matchReminders = o.optBoolean("match_reminders", true),
                reminderMinutesBefore = o.optInt("reminder_minutes_before", 45),
                morningSchedule = o.optBoolean("morning_schedule", true),
                morningHourLocal = o.optInt("morning_hour_local", 9),
                lineupAlerts = o.optBoolean("lineup_alerts", true),
                highlightsAlerts = o.optBoolean("highlights_alerts", true),
                liveGoalsCards = o.optBoolean("live_goals_cards", false),
                liveHalftimeFulltime = o.optBoolean("live_halftime_fulltime", false),
                quietHoursEnabled = o.optBoolean("quiet_hours_enabled", false),
                quietStartHour = o.optInt("quiet_start_hour", 23),
                quietEndHour = o.optInt("quiet_end_hour", 7),
                dailyCap = o.optInt("daily_cap", 10),
                timezone = o.optString("timezone", "UTC")
            )
        }

        fun parseFollows(arr: JSONArray?): List<UserFollowEntry> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        UserFollowEntry(
                            id = o.optString("id"),
                            followType = o.optString("follow_type"),
                            entityId = o.optString("entity_id"),
                            entityName = o.optString("entity_name")
                        )
                    )
                }
            }
        }

        fun parseCmsLiveChannelsState(root: JSONObject?): CmsLiveChannelsState {
            if (root == null) return CmsLiveChannelsState()
            val masterEnabled = if (root.has("channelsMasterEnabled")) {
                root.optBoolean("channelsMasterEnabled", true)
            } else {
                root.optJSONObject("globalConfig")?.optBoolean("channels_master_enabled", true) ?: true
            }
            val cmsVersion = if (root.has("channelsCmsVersion")) {
                root.optInt("channelsCmsVersion", 1)
            } else {
                root.optJSONObject("globalConfig")?.optInt("channels_cms_version", 1) ?: 1
            }

            val catArr = root.optJSONArray("channelCategories")
            val categories = buildList {
                if (catArr != null) {
                    for (i in 0 until catArr.length()) {
                        val o = catArr.optJSONObject(i) ?: continue
                        val name = o.optString("name").trim()
                        if (name.isBlank()) continue
                        add(
                            CmsCategoryConfig(
                                id = o.optString("id"),
                                name = name,
                                slug = o.optString("slug"),
                                iconName = o.optString("icon_name", "tv").ifBlank { "tv" },
                                displayOrder = o.optInt("display_order", i),
                                isEnabled = o.optBoolean("is_enabled", true),
                                imageUrl = o.optString("image_url").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
                            )
                        )
                    }
                }
            }.sortedBy { it.displayOrder }

            val chArr = root.optJSONArray("publishedChannels")
            val channels = buildList {
                if (chArr != null) {
                    for (i in 0 until chArr.length()) {
                        val o = chArr.optJSONObject(i) ?: continue
                        val id = o.optString("id").trim()
                        val name = o.optString("name").trim()
                        if (id.isBlank() || name.isBlank()) continue
                        val srcArr = o.optJSONArray("sources")
                        val sources = buildList {
                            if (srcArr != null) {
                                for (j in 0 until srcArr.length()) {
                                    val s = srcArr.optJSONObject(j) ?: continue
                                    val streamUrl = s.optString("stream_url").trim()
                                    if (streamUrl.isBlank()) continue
                                    val headersObj = s.optJSONObject("headers_json")
                                    val hdrs = buildMap {
                                        if (headersObj != null) {
                                            val keys = headersObj.keys()
                                            while (keys.hasNext()) {
                                                val k = keys.next()
                                                val v = headersObj.optString(k)
                                                if (v.isNotBlank() && v != "null") put(k, v)
                                            }
                                        }
                                    }
                                    add(
                                        CmsChannelSourceConfig(
                                            id = s.optString("id"),
                                            channelId = s.optString("channel_id", id).ifBlank { id },
                                            label = s.optString("label", "Source ${j + 1}").ifBlank { "Source ${j + 1}" },
                                            streamUrl = streamUrl,
                                            streamType = s.optString("stream_type", "HLS").ifBlank { "HLS" },
                                            qualityLabel = s.optString("quality_label", "HD").ifBlank { "HD" },
                                            referer = s.optString("referer").takeIf { it.isNotBlank() && it != "null" },
                                            userAgent = s.optString("user_agent").takeIf { it.isNotBlank() && it != "null" },
                                            headers = hdrs,
                                            priorityOrder = s.optInt("priority_order", j),
                                            healthStatus = s.optString("health_status", "UNVERIFIED").ifBlank { "UNVERIFIED" }
                                        )
                                    )
                                }
                            }
                        }.sortedBy { it.priorityOrder }

                        if (sources.isEmpty()) continue
                        add(
                            CmsPublishedChannelConfig(
                                id = id,
                                categoryId = o.optString("category_id").takeIf { it.isNotBlank() && it != "null" },
                                categoryName = o.optString("category_name", "Live").ifBlank { "Live" },
                                name = name,
                                slug = o.optString("slug"),
                                logoUrl = o.optString("logo_url").takeIf { it.isNotBlank() && it != "null" },
                                countryCode = o.optString("country_code").takeIf { it.isNotBlank() && it != "null" },
                                language = o.optString("language", "Arabic").ifBlank { "Arabic" },
                                sortOrder = o.optInt("sort_order", i),
                                healthStatus = o.optString("health_status", "UNVERIFIED").ifBlank { "UNVERIFIED" },
                                sources = sources
                            )
                        )
                    }
                }
            }.sortedBy { it.sortOrder }

            val supKeyArr = root.optJSONArray("suppressedChannelKeys")
            val suppressedKeys = buildList {
                if (supKeyArr != null) {
                    for (i in 0 until supKeyArr.length()) {
                        val k = supKeyArr.optString(i).trim()
                        if (k.isNotBlank()) add(k)
                    }
                }
            }
            val supNameArr = root.optJSONArray("suppressedChannelNames")
            val suppressedNames = buildList {
                if (supNameArr != null) {
                    for (i in 0 until supNameArr.length()) {
                        val n = supNameArr.optString(i).trim()
                        if (n.isNotBlank()) add(n)
                    }
                }
            }

            return CmsLiveChannelsState(
                channelsMasterEnabled = masterEnabled,
                channelsCmsVersion = cmsVersion,
                categories = categories,
                publishedChannels = channels,
                suppressedChannelKeys = suppressedKeys,
                suppressedChannelNames = suppressedNames
            )
        }

        fun serializeCmsLiveChannelsState(state: CmsLiveChannelsState): JSONObject {
            val catArr = JSONArray().apply {
                state.categories.forEach { c ->
                    put(
                        JSONObject().apply {
                            put("id", c.id)
                            put("name", c.name)
                            put("slug", c.slug)
                            put("icon_name", c.iconName)
                            put("display_order", c.displayOrder)
                            put("is_enabled", c.isEnabled)
                            put("image_url", c.imageUrl)
                        }
                    )
                }
            }
            val chArr = JSONArray().apply {
                state.publishedChannels.forEach { ch ->
                    put(
                        JSONObject().apply {
                            put("id", ch.id)
                            put("category_id", ch.categoryId ?: "")
                            put("category_name", ch.categoryName)
                            put("name", ch.name)
                            put("slug", ch.slug)
                            put("logo_url", ch.logoUrl ?: "")
                            put("country_code", ch.countryCode ?: "")
                            put("language", ch.language)
                            put("sort_order", ch.sortOrder)
                            put("health_status", ch.healthStatus)
                            put(
                                "sources",
                                JSONArray().apply {
                                    ch.sources.forEach { s ->
                                        put(
                                            JSONObject().apply {
                                                put("id", s.id)
                                                put("channel_id", s.channelId)
                                                put("label", s.label)
                                                put("stream_url", s.streamUrl)
                                                put("stream_type", s.streamType)
                                                put("quality_label", s.qualityLabel)
                                                put("referer", s.referer ?: "")
                                                put("user_agent", s.userAgent ?: "")
                                                put("headers_json", JSONObject(s.headers))
                                                put("priority_order", s.priorityOrder)
                                                put("health_status", s.healthStatus)
                                            }
                                        )
                                    }
                                }
                            )
                        }
                    )
                }
            }
            return JSONObject().apply {
                put("channelsMasterEnabled", state.channelsMasterEnabled)
                put("channelsCmsVersion", state.channelsCmsVersion)
                put("channelCategories", catArr)
                put("publishedChannels", chArr)
                put("suppressedChannelKeys", JSONArray(state.suppressedChannelKeys))
                put("suppressedChannelNames", JSONArray(state.suppressedChannelNames))
            }
        }
    }
}
