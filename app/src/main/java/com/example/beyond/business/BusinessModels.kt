package com.example.beyond.business

import java.util.Locale

data class AdminAccessState(
    val isAdmin: Boolean = false,
    val isOwner: Boolean = false,
    val roleName: String = "USER",
    val permissions: Map<String, Boolean> = emptyMap()
) {
    fun hasPermission(key: String): Boolean {
        if (!isAdmin) return false
        if (isOwner) return true
        return permissions[key] == true
    }
}

object BeyondBusinessOwnerRegistry {
    val OWNER_EMAILS: Set<String> = setOf(
        "salemmoustapha15@gmail.com",
        "salemmoustapha18@gmail.com"
    )

    fun isOwnerEmail(email: String?): Boolean {
        val clean = email?.trim()?.lowercase(Locale.US).orEmpty()
        return clean.isNotBlank() && clean in OWNER_EMAILS
    }
}

data class SubscriptionPlan(
    val planKey: String,
    val title: String,
    val durationMonths: Int,
    val durationDays: Int,
    val priceUsd: Double,
    val priceMru: Double,
    val discountPercent: Double = 0.0,
    val promoLabel: String? = null,
    val trialDays: Int = 0,
    val isActive: Boolean = true,
    val sortOrder: Int = 0
)

data class RegionalPrice(
    val countryCode: String,
    val currencyCode: String,
    val planKey: String,
    val amount: Double,
    val isActive: Boolean = true
)

data class ResolvedPlanPrice(
    val amount: Double,
    val currency: String,
    val formatted: String
)

data class UserEntitlements(
    val tier: String = "FREE",
    val isPremium: Boolean = false,
    val activePlanKey: String? = null,
    val subscriptionSource: String? = null,
    val expiresAt: String? = null,
    val expiresAtEpochMs: Long = 0L,
    val daysRemaining: Int = 0,
    val features: Map<String, Boolean> = emptyMap()
) {
    fun effectiveIsPremium(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isPremium) return false
        return expiresAtEpochMs == 0L || expiresAtEpochMs > nowMs
    }

    fun canUseFeature(featureKey: String, defaultIfUnknown: Boolean = true, nowMs: Long = System.currentTimeMillis()): Boolean {
        val activePrem = effectiveIsPremium(nowMs)
        val serverAllowed = features[featureKey]
        if (serverAllowed != null) {
            if (!activePrem && isPremiumGatedFeatureDefault(featureKey)) {
                return serverAllowed && activePrem
            }
            return serverAllowed
        }
        return if (isPremiumGatedFeatureDefault(featureKey)) activePrem else defaultIfUnknown
    }

    companion object {
        fun isPremiumGatedFeatureDefault(featureKey: String): Boolean {
            return featureKey in setOf("offline_downloads", "batch_downloads", "4k_hdr_streams", "ad_free_experience")
        }
    }
}

data class FeaturePermissionRule(
    val featureKey: String,
    val label: String,
    val description: String = "",
    val accessTier: String = "FREE", // FREE | PREMIUM | DISABLED | ADMIN_ONLY
    val isGloballyEnabled: Boolean = true,
    val rolloutPercent: Int = 100
)

data class LocalBankMethodConfig(
    val methodKey: String,
    val displayName: String,
    val phone: String = "26749039",
    val whatsappNumber: String = "+22226749039",
    val accountName: String = "Beyond",
    val instructions: String = "",
    val isEnabled: Boolean = true,
    val logoUrl: String = ""
) {
    companion object {
        fun defaultMauritanianMethods(
            defaultPhone: String = "26749039",
            defaultWhatsapp: String = "+22226749039",
            defaultAccountName: String = "Beyond"
        ): List<LocalBankMethodConfig> {
            val cleanPhone = defaultPhone.ifBlank { "26749039" }
            val cleanWa = defaultWhatsapp.ifBlank { "+22226749039" }
            val cleanAccount = defaultAccountName.ifBlank { "Beyond" }
            return listOf(
                LocalBankMethodConfig(
                    methodKey = "bankily",
                    displayName = "Bankily",
                    phone = cleanPhone,
                    whatsappNumber = cleanWa,
                    accountName = cleanAccount,
                    instructions = "Transfer the exact amount via Bankily to $cleanPhone, then send your payment screenshot on WhatsApp.",
                    isEnabled = true
                ),
                LocalBankMethodConfig(
                    methodKey = "sedad",
                    displayName = "Sedad",
                    phone = cleanPhone,
                    whatsappNumber = cleanWa,
                    accountName = cleanAccount,
                    instructions = "Transfer the exact amount via Sedad to $cleanPhone, then send your payment screenshot on WhatsApp.",
                    isEnabled = true
                ),
                LocalBankMethodConfig(
                    methodKey = "masrivi",
                    displayName = "Masrivi",
                    phone = cleanPhone,
                    whatsappNumber = cleanWa,
                    accountName = cleanAccount,
                    instructions = "Transfer the exact amount via Masrivi to $cleanPhone, then send your payment screenshot on WhatsApp.",
                    isEnabled = true
                ),
                LocalBankMethodConfig(
                    methodKey = "bimbank",
                    displayName = "Bimbank",
                    phone = cleanPhone,
                    whatsappNumber = cleanWa,
                    accountName = cleanAccount,
                    instructions = "Transfer the exact amount via Bimbank to $cleanPhone, then send your payment screenshot on WhatsApp.",
                    isEnabled = true
                )
            )
        }
    }
}

data class FreeContentConfig(
    val strictPaywallEnabled: Boolean = true,
    val freeMovies: List<String> = emptyList(),
    val freeChannels: List<String> = emptyList(),
    val freeSections: List<String> = emptyList()
)

data class AdminAddonConfig(
    val id: String,
    val name: String,
    val manifestUrl: String,
    val category: String = "Catalogs",
    val isEnabled: Boolean = true
)

data class StoreLinksConfig(
    val directDownloadUrl: String = "",
    val playStoreUrl: String = "",
    val appStoreUrl: String = "",
    val appGalleryUrl: String = "",
    val websiteUrl: String = ""
) {
    fun primaryShareLink(): String {
        return directDownloadUrl.trim()
            .ifBlank { playStoreUrl.trim() }
            .ifBlank { websiteUrl.trim() }
            .ifBlank { appGalleryUrl.trim() }
            .ifBlank { appStoreUrl.trim() }
    }
}

data class ChannelPatchOverride(
    val channelId: String,
    val channelName: String = "",
    val streamUrl: String = "",
    val logoUrl: String = "",
    val category: String = ""
)

data class AdminPlaylistPatchEntry(
    val id: String,
    val name: String,
    val playlistUrl: String = "",
    val m3uContent: String = "",
    val category: String = "Live",
    val enabled: Boolean = true
)

data class AdminPatchRelease(
    val patchVersion: Int = 0,
    val title: String = "",
    val notes: String = "",
    val featureHighlights: List<String> = emptyList(),
    val channelOverrides: List<ChannelPatchOverride> = emptyList(),
    val playlists: List<AdminPlaylistPatchEntry> = emptyList(),
    val publishedAt: String = ""
) {
    fun hasPendingPatch(installedVersion: Int): Boolean {
        if (patchVersion <= 0 || patchVersion <= installedVersion) return false
        return channelOverrides.isNotEmpty() ||
            playlists.any { it.enabled && (it.playlistUrl.isNotBlank() || it.m3uContent.isNotBlank()) } ||
            notes.isNotBlank() ||
            featureHighlights.isNotEmpty() ||
            title.isNotBlank()
    }
}

data class GlobalAppConfig(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val bankilyEnabled: Boolean = true,
    val bankilyPhone: String = "26749039",
    val bankilyAccountName: String = "Beyond",
    val bankilyInstructions: String = "Send exact MRU via Bankily, Sedad, Masrivi, or Bimbank and send your receipt via WhatsApp.",
    val whatsappNumber: String = "+22226749039",
    val whatsappBusinessEnabled: Boolean = false,
    val cardPaymentsEnabled: Boolean = false,
    val cardPaymentLink: String = "",
    val paymentMethods: List<LocalBankMethodConfig> = LocalBankMethodConfig.defaultMauritanianMethods(),
    val referralsEnabled: Boolean = true,
    val promoBannerEnabled: Boolean = false,
    val promoBannerTitle: String = "",
    val promoBannerSubtitle: String = "",
    val sectionsConfig: Map<String, Boolean> = mapOf(
        "live_tv" to true,
        "football" to true,
        "movies" to true,
        "anime" to true,
        "manga" to true,
        "downloads" to true,
        "smart_remote" to true
    ),
    val freeContentConfig: FreeContentConfig = FreeContentConfig(),
    val addonsConfig: List<AdminAddonConfig> = emptyList(),
    val appIconUrl: String = "",
    val storeLinksConfig: StoreLinksConfig = StoreLinksConfig(),
    val channelsPatchConfig: AdminPatchRelease = AdminPatchRelease()
) {
    fun enabledPaymentMethods(): List<LocalBankMethodConfig> {
        val base = paymentMethods.ifEmpty {
            LocalBankMethodConfig.defaultMauritanianMethods(bankilyPhone, whatsappNumber, bankilyAccountName)
        }
        return base.filter { it.isEnabled }
    }

    fun methodOrDefault(methodKey: String): LocalBankMethodConfig {
        val all = paymentMethods.ifEmpty {
            LocalBankMethodConfig.defaultMauritanianMethods(bankilyPhone, whatsappNumber, bankilyAccountName)
        }
        return all.firstOrNull { it.methodKey.equals(methodKey, ignoreCase = true) }
            ?: all.first()
    }
}

object WhatsAppPaymentRedirectHelper {
    fun normalizePhoneDigits(phone: String): String {
        val digits = phone.replace(Regex("[^0-9]"), "")
        return if (digits.length == 8 && !digits.startsWith("222")) "222$digits" else digits
    }

    fun buildFallbackMessage(
        methodDisplayName: String,
        targetPhone: String,
        planTitle: String,
        amountFormatted: String,
        referenceCode: String,
        userEmail: String? = null,
        senderPhone: String? = null,
        transactionReference: String? = null
    ): String = buildString {
        append("Beyond Subscription Payment ($referenceCode)\n")
        append("Method: $methodDisplayName (To: $targetPhone)\n")
        append("Plan: $planTitle\n")
        append("Amount: $amountFormatted\n")
        if (!userEmail.isNullOrBlank()) append("Account Email: $userEmail\n")
        if (!senderPhone.isNullOrBlank()) append("Sender Phone: $senderPhone\n")
        if (!transactionReference.isNullOrBlank()) append("Transaction ID: $transactionReference\n")
        append("\nPlease find my $methodDisplayName payment screenshot attached below.")
    }

    fun buildWhatsAppUrl(targetNumber: String, messageText: String): String {
        val digits = normalizePhoneDigits(targetNumber)
        val encoded = java.net.URLEncoder.encode(messageText, "UTF-8")
        return "https://wa.me/$digits?text=$encoded"
    }
}

data class AppAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    val ctaLabel: String? = null,
    val ctaRoute: String? = null,
    val targetTier: String = "ALL",
    val isActive: Boolean = true,
    val createdAt: String = ""
)

enum class AppUpdateRequirement {
    UP_TO_DATE,
    RECOMMENDED_UPDATE,
    REQUIRED_UPDATE
}

data class AppVersionPolicy(
    val minSupportedVersionCode: Int = 1,
    val minSupportedVersionName: String = "1.0",
    val latestVersionCode: Int = 1,
    val latestVersionName: String = "1.0",
    val updateTitle: String = "Update Available",
    val updateNotes: String = "",
    val downloadUrl: String? = null,
    val forceUpdate: Boolean = false
) {
    fun evaluate(currentVersionCode: Int): AppUpdateRequirement {
        return when {
            currentVersionCode < minSupportedVersionCode || (forceUpdate && currentVersionCode < latestVersionCode) ->
                AppUpdateRequirement.REQUIRED_UPDATE
            currentVersionCode < latestVersionCode ->
                AppUpdateRequirement.RECOMMENDED_UPDATE
            else -> AppUpdateRequirement.UP_TO_DATE
        }
    }
}

data class BankilyPaymentSubmission(
    val id: String,
    val userId: String,
    val userEmail: String? = null,
    val userDisplayName: String? = null,
    val planKey: String,
    val paymentMethod: String = "bankily",
    val targetPhone: String? = null,
    val targetWhatsapp: String? = null,
    val countryCode: String,
    val amountExpected: Double,
    val currency: String,
    val referenceCode: String,
    val senderPhone: String? = null,
    val transactionReference: String? = null,
    val screenshotPreviewUrl: String? = null,
    val activationMode: String = "DIRECT",
    val status: String = "PENDING",
    val adminNote: String? = null,
    val generatedCode: String? = null,
    val whatsappForwarded: Boolean = false,
    val reviewedBy: String? = null,
    val createdAt: String = ""
)

data class BankilySubmitResult(
    val payment: BankilyPaymentSubmission,
    val whatsappAutoSent: Boolean,
    val whatsappShareText: String,
    val whatsappTargetNumber: String
)

data class CardProviderConfig(
    val providerKey: String,
    val displayName: String,
    val isEnabled: Boolean,
    val mode: String = "TEST",
    val checkoutUrlTemplate: String? = null
)

data class RedemptionCodeEntry(
    val code: String,
    val planKey: String,
    val durationDays: Int,
    val codeType: String,
    val isRevoked: Boolean,
    val usesCount: Int,
    val maxUses: Int,
    val expiresAt: String? = null,
    val campaignName: String? = null,
    val redeemedByUserId: String? = null,
    val redeemedAt: String? = null,
    val createdAt: String = ""
)

data class ReferralConfigRule(
    val planKey: String,
    val inviterRewardType: String, // MILESTONE_FREE_MONTH | PERCENT_DISCOUNT | FREE_MONTHS
    val inviterRewardValue: Double,
    val milestoneThreshold: Int = 1,
    val invitedDiscountPercent: Double = 0.0,
    val invitedBonusDays: Int = 0,
    val isActive: Boolean = true
)

data class ReferralEntry(
    val id: String,
    val inviterUserId: String,
    val invitedUserId: String,
    val referralCodeUsed: String,
    val qualifyingPlanKey: String? = null,
    val status: String,
    val fraudReason: String? = null,
    val createdAt: String = ""
)

data class ReferralRewardEntry(
    val id: String,
    val userId: String,
    val rewardType: String,
    val rewardValue: Double,
    val planKey: String,
    val status: String,
    val createdAt: String = ""
)

data class NotificationPreferences(
    val pushEnabled: Boolean = true,
    val newMovies: Boolean = true,
    val newTvShows: Boolean = true,
    val personalizedRecs: Boolean = true,
    val matchReminders: Boolean = true,
    val reminderMinutesBefore: Int = 45,
    val morningSchedule: Boolean = true,
    val morningHourLocal: Int = 9,
    val lineupAlerts: Boolean = true,
    val highlightsAlerts: Boolean = true,
    val liveGoalsCards: Boolean = false,
    val liveHalftimeFulltime: Boolean = false,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val dailyCap: Int = 10,
    val timezone: String = "UTC"
)

data class UserFollowEntry(
    val id: String,
    val followType: String, // TEAM | COMPETITION | MATCH | MEDIA
    val entityId: String,
    val entityName: String
)

data class NotificationHistoryEntry(
    val id: String,
    val categoryKey: String,
    val title: String,
    val body: String,
    val deepLinkType: String? = null,
    val deepLinkId: String? = null,
    val status: String = "SENT",
    val sentAt: String = ""
)

data class NotificationCampaign(
    val id: String,
    val title: String,
    val body: String,
    val targetAudience: String,
    val targetUserId: String? = null,
    val deepLinkType: String = "HOME",
    val deepLinkId: String? = null,
    val scheduledFor: String? = null,
    val status: String = "DRAFT",
    val sentCount: Int = 0,
    val failedCount: Int = 0,
    val createdAt: String = ""
)

data class AutomationCategoryConfig(
    val categoryKey: String,
    val label: String,
    val isEnabled: Boolean,
    val defaultLeadMinutes: Int,
    val maxPerDay: Int,
    val cooldownMinutes: Int
)

data class AdminOverviewAnalytics(
    val totalUsers: Int = 0,
    val activeUsers7d: Int = 0,
    val activePremiumUsers: Int = 0,
    val freeOrExpiredUsers: Int = 0,
    val suspendedUsers: Int = 0,
    val confirmedRevenueMru: Double = 0.0,
    val confirmedRevenueUsd: Double = 0.0,
    val pendingBankilyCount: Int = 0,
    val pendingBankilyMru: Double = 0.0,
    val totalRedemptions: Int = 0,
    val totalReferrals: Int = 0,
    val successfulReferrals: Int = 0,
    val notificationsDelivered: Int = 0,
    val activeAnnouncements: Int = 0
)

data class AdminUserSummary(
    val userId: String,
    val email: String?,
    val displayName: String?,
    val handle: String?,
    val countryCode: String,
    val accountStatus: String,
    val referralCode: String,
    val isPremium: Boolean,
    val activePlanKey: String?,
    val premiumExpiresAt: String?,
    val lastActiveAt: String
)

data class AdminUserDetail(
    val user: AdminUserSummary,
    val subscriptions: List<Map<String, Any?>> = emptyList(),
    val payments: List<BankilyPaymentSubmission> = emptyList(),
    val redemptions: List<Map<String, Any?>> = emptyList(),
    val referralsMade: List<ReferralEntry> = emptyList(),
    val featureOverrides: Map<String, Boolean> = emptyMap()
)

data class AdminRoleRecord(
    val email: String,
    val displayName: String? = null,
    val whatsappNumber: String? = null,
    val notes: String? = null,
    val roleName: String,
    val permissions: Map<String, Boolean>,
    val isActive: Boolean
)

data class AuditLogEntry(
    val id: String,
    val actorEmail: String,
    val actorRole: String,
    val action: String,
    val targetType: String?,
    val targetId: String?,
    val detailsJson: String,
    val createdAt: String
)

data class CmsCategoryConfig(
    val id: String,
    val name: String,
    val slug: String,
    val iconName: String = "tv",
    val displayOrder: Int = 0,
    val isEnabled: Boolean = true,
    val imageUrl: String = ""
)

data class CmsChannelSourceConfig(
    val id: String,
    val channelId: String,
    val label: String,
    val streamUrl: String,
    val streamType: String = "HLS",
    val qualityLabel: String = "HD",
    val referer: String? = null,
    val userAgent: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val priorityOrder: Int = 0,
    val healthStatus: String = "UNVERIFIED"
)

data class CmsPublishedChannelConfig(
    val id: String,
    val categoryId: String? = null,
    val categoryName: String = "Live",
    val name: String,
    val slug: String = "",
    val logoUrl: String? = null,
    val countryCode: String? = null,
    val language: String = "Arabic",
    val sortOrder: Int = 0,
    val healthStatus: String = "UNVERIFIED",
    val sources: List<CmsChannelSourceConfig> = emptyList()
)

data class CmsLiveChannelsState(
    val channelsMasterEnabled: Boolean = true,
    val channelsCmsVersion: Int = 1,
    val categories: List<CmsCategoryConfig> = emptyList(),
    val publishedChannels: List<CmsPublishedChannelConfig> = emptyList(),
    val suppressedChannelKeys: List<String> = emptyList(),
    val suppressedChannelNames: List<String> = emptyList()
)

data class BeyondBootstrapState(
    val isLoading: Boolean = false,
    val isLoadedFromServer: Boolean = false,
    val userId: String? = null,
    val userEmail: String? = null,
    val userCountryCode: String = "US",
    val detectedCountryCode: String? = null,
    val accountCreatedAt: String? = null,
    val accountStatus: String = "ACTIVE",
    val suspensionReason: String? = null,
    val myReferralCode: String = "",
    val referredByUserId: String? = null,
    val adminAccess: AdminAccessState = AdminAccessState(),
    val entitlements: UserEntitlements = UserEntitlements(),
    val plans: List<SubscriptionPlan> = defaultSeedPlans(),
    val regionalPricing: List<RegionalPrice> = defaultSeedRegionalPricing(),
    val globalConfig: GlobalAppConfig = GlobalAppConfig(),
    val versionPolicy: AppVersionPolicy = AppVersionPolicy(),
    val announcements: List<AppAnnouncement> = emptyList(),
    val referralConfigs: List<ReferralConfigRule> = emptyList(),
    val referrals: List<ReferralEntry> = emptyList(),
    val referralRewards: List<ReferralRewardEntry> = emptyList(),
    val myPayments: List<BankilyPaymentSubmission> = emptyList(),
    val notificationPreferences: NotificationPreferences = NotificationPreferences(),
    val follows: List<UserFollowEntry> = emptyList(),
    val notificationHistory: List<NotificationHistoryEntry> = emptyList(),
    val cardProviders: List<CardProviderConfig> = emptyList(),
    val featurePermissions: List<FeaturePermissionRule> = emptyList(),
    val cmsChannelsState: CmsLiveChannelsState = CmsLiveChannelsState(),
    val lastError: String? = null
) {
    fun effectiveCountryCode(): String {
        val raw = (detectedCountryCode ?: userCountryCode).trim().uppercase(Locale.US)
        return if (raw.length == 2) raw else "US"
    }

    fun isFeatureGloballyEnabled(featureKey: String): Boolean {
        if (globalConfig.sectionsConfig[featureKey] == false) return false
        val rule = featurePermissions.firstOrNull { it.featureKey == featureKey }
        if (rule != null && (!rule.isGloballyEnabled || rule.accessTier.equals("DISABLED", ignoreCase = true))) {
            return false
        }
        return true
    }

    private fun isTokenMatched(allowList: List<String>, candidates: List<String?>): Boolean {
        val cleanCandidates = candidates.mapNotNull { it?.trim()?.takeIf { s -> s.isNotBlank() } }
        if (cleanCandidates.isEmpty() || allowList.isEmpty()) return false
        return allowList.any { rawToken ->
            val token = rawToken.trim()
            token.isNotBlank() && cleanCandidates.any { cand ->
                cand.equals(token, ignoreCase = true) || cand.contains(token, ignoreCase = true)
            }
        }
    }

    fun isMediaPlayable(
        mediaId: String,
        imdbId: String? = null,
        title: String? = null,
        mediaType: String = "MOVIE",
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val normalized = mediaType.trim().uppercase(Locale.US)
        val featureKey = if (normalized == "ANIME") "anime_playback" else "movies_series_playback"
        if (!isFeatureGloballyEnabled(featureKey)) return false
        val freeCfg = globalConfig.freeContentConfig
        if (!freeCfg.strictPaywallEnabled) return true
        if (entitlements.effectiveIsPremium(nowMs)) return true
        if (entitlements.features[featureKey] == true) return true
        if (isTokenMatched(freeCfg.freeMovies, listOf(mediaId, imdbId, title))) return true
        val sectionKey = when (normalized) {
            "ANIME" -> "anime"
            "TV_SHOW", "SERIES" -> "series"
            else -> "movies"
        }
        if (freeCfg.freeSections.any {
                it.equals(sectionKey, ignoreCase = true) ||
                    (sectionKey == "series" && it.equals("movies", ignoreCase = true))
            }
        ) {
            return true
        }
        return false
    }

    fun isLiveChannelPlayable(
        channelId: String,
        channelName: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!isFeatureGloballyEnabled("live_tv_playback")) return false
        val freeCfg = globalConfig.freeContentConfig
        if (!freeCfg.strictPaywallEnabled) return true
        if (entitlements.effectiveIsPremium(nowMs)) return true
        if (entitlements.features["live_tv_playback"] == true) return true
        if (isTokenMatched(freeCfg.freeChannels, listOf(channelId, channelName))) return true
        if (freeCfg.freeSections.any { it.equals("live_tv", ignoreCase = true) }) return true
        return false
    }

    fun isDownloadsAllowed(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isFeatureGloballyEnabled("offline_downloads")) return false
        val freeCfg = globalConfig.freeContentConfig
        if (!freeCfg.strictPaywallEnabled) return true
        if (entitlements.effectiveIsPremium(nowMs)) return true
        if (entitlements.features["offline_downloads"] == true) return true
        if (freeCfg.freeSections.any { it.equals("downloads", ignoreCase = true) }) return true
        return false
    }

    fun resolvePrice(plan: SubscriptionPlan, countryCode: String): ResolvedPlanPrice {
        val code = countryCode.uppercase(Locale.US)
        val regional = regionalPricing.firstOrNull {
            it.isActive && it.countryCode.equals(code, ignoreCase = true) && it.planKey == plan.planKey
        }
        return if (regional != null) {
            val amt = regional.amount
            ResolvedPlanPrice(amt, regional.currencyCode, "${formatAmount(amt)} ${regional.currencyCode}")
        } else if (code == "MR") {
            val amt = plan.priceMru
            ResolvedPlanPrice(amt, "MRU", "${formatAmount(amt)} MRU")
        } else {
            ResolvedPlanPrice(plan.priceUsd, "USD", "$${formatAmount(plan.priceUsd)} USD")
        }
    }

    fun countOneMonthMilestoneProgress(): Int {
        return referrals.count {
            it.qualifyingPlanKey == "1_month" && it.status == "QUALIFIED"
        }
    }

    companion object {
        private fun formatAmount(v: Double): String {
            return if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)
        }

        fun defaultSeedPlans(): List<SubscriptionPlan> = listOf(
            SubscriptionPlan("1_month", "1 Month Premium", 1, 30, 5.0, 150.0, 0.0, null, 0, true, 1),
            SubscriptionPlan("3_months", "3 Months Premium", 3, 90, 13.0, 400.0, 13.0, "Save 13%", 0, true, 2),
            SubscriptionPlan("6_months", "6 Months Premium", 6, 180, 25.0, 750.0, 17.0, "Popular", 0, true, 3),
            SubscriptionPlan("12_months", "12 Months Premium", 12, 365, 50.0, 1200.0, 33.0, "Best Value", 0, true, 4)
        )

        fun defaultSeedRegionalPricing(): List<RegionalPrice> = listOf(
            RegionalPrice("MR", "MRU", "1_month", 150.0, true),
            RegionalPrice("MR", "MRU", "3_months", 400.0, true),
            RegionalPrice("MR", "MRU", "6_months", 750.0, true),
            RegionalPrice("MR", "MRU", "12_months", 1200.0, true)
        )
    }
}
