package com.example.beyond.business

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.beyond.notifications.BeyondFirebaseMessagingService
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BeyondBusinessViewModel(application: Application) : AndroidViewModel(application) {

    private val safeHandler = CoroutineExceptionHandler { _, _ -> }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch(safeHandler) {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusMessage.value = t.message
            }
        }
    }

    val repository = BeyondBusinessRepository(application.applicationContext)
    val state: StateFlow<BeyondBootstrapState> = repository.state
    val installedPatchVersion: StateFlow<Int> = repository.installedPatchVersion

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun postStatusMessage(message: String) {
        val clean = message.trim()
        if (clean.isNotBlank() && clean != "[object Object]") {
            _statusMessage.value = clean
        }
    }

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _latestBankilySubmitResult = MutableStateFlow<BankilySubmitResult?>(null)
    val latestBankilySubmitResult: StateFlow<BankilySubmitResult?> = _latestBankilySubmitResult.asStateFlow()

    // Admin Control Centre StateFlows
    private val _isAdminBusy = MutableStateFlow(false)
    val isAdminBusy: StateFlow<Boolean> = _isAdminBusy.asStateFlow()

    private val _adminOverview = MutableStateFlow<AdminOverviewAnalytics?>(null)
    val adminOverview: StateFlow<AdminOverviewAnalytics?> = _adminOverview.asStateFlow()

    private val _adminUsers = MutableStateFlow<List<AdminUserSummary>>(emptyList())
    val adminUsers: StateFlow<List<AdminUserSummary>> = _adminUsers.asStateFlow()

    private val _selectedAdminUserDetail = MutableStateFlow<AdminUserDetail?>(null)
    val selectedAdminUserDetail: StateFlow<AdminUserDetail?> = _selectedAdminUserDetail.asStateFlow()

    private val _adminPayments = MutableStateFlow<List<BankilyPaymentSubmission>>(emptyList())
    val adminPayments: StateFlow<List<BankilyPaymentSubmission>> = _adminPayments.asStateFlow()

    private val _adminCardProviders = MutableStateFlow<List<CardProviderConfig>>(emptyList())
    val adminCardProviders: StateFlow<List<CardProviderConfig>> = _adminCardProviders.asStateFlow()

    private val _adminPlans = MutableStateFlow<List<SubscriptionPlan>>(emptyList())
    val adminPlans: StateFlow<List<SubscriptionPlan>> = _adminPlans.asStateFlow()

    private val _adminRegionalPricing = MutableStateFlow<List<RegionalPrice>>(emptyList())
    val adminRegionalPricing: StateFlow<List<RegionalPrice>> = _adminRegionalPricing.asStateFlow()

    private val _adminReferralConfigs = MutableStateFlow<List<ReferralConfigRule>>(emptyList())
    val adminReferralConfigs: StateFlow<List<ReferralConfigRule>> = _adminReferralConfigs.asStateFlow()

    private val _adminReferrals = MutableStateFlow<List<ReferralEntry>>(emptyList())
    val adminReferrals: StateFlow<List<ReferralEntry>> = _adminReferrals.asStateFlow()

    private val _adminReferralRewards = MutableStateFlow<List<ReferralRewardEntry>>(emptyList())
    val adminReferralRewards: StateFlow<List<ReferralRewardEntry>> = _adminReferralRewards.asStateFlow()

    private val _adminCodes = MutableStateFlow<List<RedemptionCodeEntry>>(emptyList())
    val adminCodes: StateFlow<List<RedemptionCodeEntry>> = _adminCodes.asStateFlow()

    private val _adminFeatures = MutableStateFlow<List<FeaturePermissionRule>>(emptyList())
    val adminFeatures: StateFlow<List<FeaturePermissionRule>> = _adminFeatures.asStateFlow()

    private val _adminCampaigns = MutableStateFlow<List<NotificationCampaign>>(emptyList())
    val adminCampaigns: StateFlow<List<NotificationCampaign>> = _adminCampaigns.asStateFlow()

    private val _adminAutomationConfigs = MutableStateFlow<List<AutomationCategoryConfig>>(emptyList())
    val adminAutomationConfigs: StateFlow<List<AutomationCategoryConfig>> = _adminAutomationConfigs.asStateFlow()

    private val _adminNotifHistory = MutableStateFlow<List<NotificationHistoryEntry>>(emptyList())
    val adminNotifHistory: StateFlow<List<NotificationHistoryEntry>> = _adminNotifHistory.asStateFlow()

    private val _adminRoles = MutableStateFlow<List<AdminRoleRecord>>(emptyList())
    val adminRoles: StateFlow<List<AdminRoleRecord>> = _adminRoles.asStateFlow()

    private val _adminAuditLogs = MutableStateFlow<List<AuditLogEntry>>(emptyList())
    val adminAuditLogs: StateFlow<List<AuditLogEntry>> = _adminAuditLogs.asStateFlow()

    private var lastUserUid: String? = null

    init {
        launchSafely {
            BeyondFirebaseMessagingService.ensureNotificationChannels(application)
            repository.refreshBootstrap(isSignedIn = false)
        }
    }

    fun onAuthUserChanged(user: FirebaseUser?) {
        val uid = user?.uid
        val shouldRetryOwnerBootstrap = user != null &&
            com.example.beyond.business.BeyondBusinessOwnerRegistry.isOwnerEmail(user.email) &&
            !state.value.adminAccess.isAdmin
        if (uid == lastUserUid && uid != null && state.value.isLoadedFromServer &&
            state.value.lastError == null && !shouldRetryOwnerBootstrap
        ) {
            return
        }
        lastUserUid = uid
        if (user == null) {
            repository.clearSessionStateOnSignOut()
            launchSafely { repository.refreshBootstrap(isSignedIn = false) }
        } else {
            launchSafely {
                repository.refreshBootstrap(isSignedIn = true)
                BeyondFirebaseMessagingService.syncCurrentFcmToken(getApplication())
            }
        }
    }

    fun refreshNow(isSignedIn: Boolean) {
        launchSafely {
            repository.refreshBootstrap(isSignedIn)
        }
    }

    fun onLocationPermissionUpdated(isSignedIn: Boolean) {
        refreshNow(isSignedIn)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearLatestBankilyResult() {
        _latestBankilySubmitResult.value = null
    }

    fun hasFeatureAccess(featureKey: String, defaultIfUnknown: Boolean = true): Boolean {
        return repository.hasFeatureAccess(featureKey, defaultIfUnknown)
    }

    fun isMediaPlayable(
        mediaId: String,
        imdbId: String? = null,
        title: String? = null,
        mediaType: String = "MOVIE"
    ): Boolean = repository.isMediaPlayable(mediaId, imdbId, title, mediaType)

    fun isLiveChannelPlayable(channelId: String, channelName: String = ""): Boolean =
        repository.isLiveChannelPlayable(channelId, channelName)

    fun isDownloadsAllowed(): Boolean = repository.isDownloadsAllowed()

    fun isFollowing(followType: String, entityId: String): Boolean {
        return state.value.follows.any {
            it.followType.equals(followType, ignoreCase = true) &&
                it.entityId.equals(entityId, ignoreCase = true)
        }
    }

    fun toggleFollow(followType: String, entityId: String, entityName: String) {
        launchSafely {
            val res = repository.toggleFollow(followType, entityId, entityName)
            if (res.getOrNull() == true) {
                com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(getApplication())
            }
            _statusMessage.value = res.fold(
                onSuccess = { added -> if (added) "Following $entityName for alerts" else "Unfollowed $entityName" },
                onFailure = { it.message ?: "Sign in to follow for alerts" }
            )
        }
    }

    fun applyReferralCode(code: String) {
        launchSafely {
            _isBusy.value = true
            try {
                val res = repository.applyReferralCode(code)
                _statusMessage.value = res.fold(
                    onSuccess = { it },
                    onFailure = { it.message ?: "Unable to apply referral code" }
                )
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun redeemCode(code: String, onSuccess: () -> Unit = {}) {
        launchSafely {
            _isBusy.value = true
            try {
                val res = repository.redeemCode(code)
                res.fold(
                    onSuccess = { msg ->
                        _statusMessage.value = msg
                        onSuccess()
                    },
                    onFailure = { err ->
                        _statusMessage.value = err.message ?: "Unable to redeem code"
                    }
                )
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun submitBankilyPayment(
        planKey: String,
        paymentMethod: String = "bankily",
        senderPhone: String,
        transactionReference: String,
        activationMode: String,
        screenshotUri: Uri?,
        clientReference: String,
        preferredWhatsapp: String? = null
    ) {
        launchSafely {
            _isBusy.value = true
            try {
                val res = repository.submitBankilyPayment(
                    planKey = planKey,
                    paymentMethod = paymentMethod,
                    senderPhone = senderPhone,
                    transactionReference = transactionReference,
                    activationMode = activationMode,
                    screenshotUri = screenshotUri,
                    clientReference = clientReference,
                    preferredWhatsapp = preferredWhatsapp
                )
                res.fold(
                    onSuccess = { submitResult ->
                        _latestBankilySubmitResult.value = submitResult
                        _statusMessage.value = if (submitResult.whatsappAutoSent) {
                            "Payment logged and sent for review."
                        } else {
                            "Payment logged — continuing to WhatsApp..."
                        }
                    },
                    onFailure = { err ->
                        _statusMessage.value = err.message ?: "Payment submission failed"
                    }
                )
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun initiateCardCheckout(planKey: String, onUrlReady: (String) -> Unit) {
        launchSafely {
            _isBusy.value = true
            try {
                val res = repository.initiateCardCheckout(planKey)
                res.fold(
                    onSuccess = { url ->
                        if (url.isNotBlank()) onUrlReady(url)
                        else _statusMessage.value = "Card checkout URL is not configured."
                    },
                    onFailure = { _statusMessage.value = it.message }
                )
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun updateNotificationPreferences(prefs: NotificationPreferences) {
        launchSafely {
            val res = repository.updateNotificationPreferences(prefs)
            if (res.isSuccess) {
                com.example.beyond.notifications.BeyondNotificationSyncWorker.enqueueImmediate(getApplication())
            } else {
                _statusMessage.value = res.exceptionOrNull()?.message ?: "Unable to save preferences"
            }
        }
    }

    // =========================================================================
    // Owner & Delegated Staff Admin Panel Operations
    // =========================================================================

    fun loadAdminSection(sectionIndex: Int) {
        val access = state.value.adminAccess
        if (!access.isAdmin) return
        launchSafely {
            _isAdminBusy.value = true
            try {
                when (sectionIndex) {
                    0 -> repository.adminFetchOverview().onSuccess { _adminOverview.value = it }
                        .onFailure { _statusMessage.value = it.message }
                    1, 2 -> repository.adminListUsers().onSuccess { _adminUsers.value = it }
                        .onFailure { _statusMessage.value = it.message }
                    3 -> repository.adminListPlans().onSuccess { (p, r) ->
                        _adminPlans.value = p
                        _adminRegionalPricing.value = r
                    }.onFailure { _statusMessage.value = it.message }
                    4 -> repository.adminListPayments().onSuccess { (pays, cards, _) ->
                        _adminPayments.value = pays
                        _adminCardProviders.value = cards
                    }.onFailure { _statusMessage.value = it.message }
                    5 -> repository.adminListReferrals().onSuccess { (cfg, refs, rewards) ->
                        _adminReferralConfigs.value = cfg
                        _adminReferrals.value = refs
                        _adminReferralRewards.value = rewards
                    }.onFailure { _statusMessage.value = it.message }
                    6 -> repository.adminListCodes().onSuccess { _adminCodes.value = it }
                        .onFailure { _statusMessage.value = it.message }
                    7 -> repository.adminListFeatures().onSuccess { _adminFeatures.value = it }
                        .onFailure { _statusMessage.value = it.message }
                    8 -> repository.adminListNotifications().onSuccess { (camps, autos, hist) ->
                        _adminCampaigns.value = camps
                        _adminAutomationConfigs.value = autos
                        _adminNotifHistory.value = hist
                    }.onFailure { _statusMessage.value = it.message }
                    9, 10 -> repository.refreshBootstrap(isSignedIn = true)
                    11 -> repository.adminListRoles().onSuccess { _adminRoles.value = it }
                        .onFailure { _statusMessage.value = it.message }
                    12 -> repository.adminListAuditLogs().onSuccess { _adminAuditLogs.value = it }
                        .onFailure { _statusMessage.value = it.message }
                }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminSearchUsers(query: String) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminListUsers(query)
                    .onSuccess { _adminUsers.value = it }
                    .onFailure { _statusMessage.value = it.message }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminOpenUserDetail(userId: String) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminGetUserDetail(userId)
                    .onSuccess { _selectedAdminUserDetail.value = it }
                    .onFailure { _statusMessage.value = it.message }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminDismissUserDetail() {
        _selectedAdminUserDetail.value = null
    }

    fun adminSetUserSuspended(userId: String, suspend: Boolean, reason: String?) {
        launchSafely {
            repository.adminManageUserStatus(userId, suspend, reason).onSuccess {
                _statusMessage.value = if (suspend) "User suspended" else "User reactivated"
                adminOpenUserDetail(userId)
                adminSearchUsers("")
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminModifyUserSubscription(
        userId: String,
        operation: String,
        planKey: String,
        days: Int,
        reason: String,
        countsAsPaid: Boolean
    ) {
        launchSafely {
            repository.adminManageUserSubscription(userId, operation, planKey, days, reason, countsAsPaid).onSuccess {
                _statusMessage.value = "Subscription updated ($operation)"
                adminOpenUserDetail(userId)
                adminSearchUsers("")
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSetUserFeatureOverride(userId: String, featureKey: String, granted: Boolean?, reason: String) {
        launchSafely {
            repository.adminSetUserFeatureOverride(userId, featureKey, granted, reason).onSuccess {
                _statusMessage.value = "User permission updated"
                adminOpenUserDetail(userId)
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSavePlan(plan: SubscriptionPlan) {
        launchSafely {
            repository.adminUpsertPlan(plan).onSuccess {
                _statusMessage.value = "Plan saved"
                loadAdminSection(3)
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSaveRegionalPrice(countryCode: String, currency: String, planKey: String, amount: Double) {
        launchSafely {
            repository.adminUpsertRegionalPrice(countryCode, currency, planKey, amount).onSuccess {
                _statusMessage.value = "Regional price updated"
                loadAdminSection(3)
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminReviewBankilyPayment(paymentId: String, decision: String, note: String?) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminReviewBankilyPayment(paymentId, decision, note).onSuccess { code ->
                    _statusMessage.value = if (!code.isNullOrBlank()) {
                        "Approved! Generated code: $code"
                    } else {
                        "Payment updated ($decision)"
                    }
                    loadAdminSection(4)
                    repository.refreshBootstrap(isSignedIn = true)
                }.onFailure { _statusMessage.value = it.message }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminSaveCardProvider(config: CardProviderConfig) {
        launchSafely {
            repository.adminUpsertCardProvider(config).onSuccess {
                _statusMessage.value = "Card provider updated"
                loadAdminSection(4)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSavePaymentSettings(
        bankilyEnabled: Boolean,
        cardPaymentsEnabled: Boolean,
        cardPaymentLink: String,
        whatsappNumber: String,
        paymentMethods: List<LocalBankMethodConfig>
    ) {
        launchSafely {
            repository.adminUpdatePaymentSettings(
                bankilyEnabled = bankilyEnabled,
                cardPaymentsEnabled = cardPaymentsEnabled,
                cardPaymentLink = cardPaymentLink,
                whatsappNumber = whatsappNumber,
                paymentMethods = paymentMethods
            ).onSuccess {
                _statusMessage.value = "Payment numbers & card link saved"
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSaveReferralConfig(rule: ReferralConfigRule) {
        launchSafely {
            repository.adminUpdateReferralConfig(rule).onSuccess {
                _statusMessage.value = "Referral rule updated"
                loadAdminSection(5)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminReverseReferral(referralId: String, flagFraud: Boolean, reason: String) {
        launchSafely {
            repository.adminReverseReferral(referralId, flagFraud, reason).onSuccess {
                _statusMessage.value = if (flagFraud) "Referral flagged as fraud" else "Referral reward reversed"
                loadAdminSection(5)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminGenerateCodes(planKey: String, count: Int, codeType: String, campaignName: String?, expiresInDays: Int) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminGenerateCodes(planKey, count, codeType, campaignName, expiresInDays).onSuccess { created ->
                    _statusMessage.value = "Generated ${created.size} redemption code(s)"
                    loadAdminSection(6)
                }.onFailure { _statusMessage.value = it.message }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminRevokeCode(code: String) {
        launchSafely {
            repository.adminRevokeCode(code).onSuccess {
                _statusMessage.value = "Code $code revoked"
                loadAdminSection(6)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminUpdateFeature(rule: FeaturePermissionRule) {
        launchSafely {
            repository.adminUpdateFeature(rule).onSuccess {
                _statusMessage.value = "Feature permission saved"
                loadAdminSection(7)
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminUpdateNotifAutomation(cfg: AutomationCategoryConfig) {
        launchSafely {
            repository.adminUpdateNotificationAutomation(cfg).onSuccess {
                _statusMessage.value = "Automation rule updated"
                loadAdminSection(8)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminCreateAndSendCampaign(
        title: String,
        body: String,
        targetAudience: String,
        targetUserId: String?,
        deepLinkType: String,
        deepLinkId: String?,
        sendNow: Boolean,
        scheduledForIso: String?
    ) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminCreateAndSendCampaign(
                    title, body, targetAudience, targetUserId, deepLinkType, deepLinkId, sendNow, scheduledForIso
                ).onSuccess { msg ->
                    if (sendNow) {
                        com.example.beyond.notifications.BeyondRemoteNotificationDispatcher.dispatchAdminSelfBroadcast(
                            context = getApplication(),
                            title = title,
                            body = body,
                            deepLinkType = deepLinkType,
                            deepLinkId = deepLinkId
                        )
                    }
                    _statusMessage.value = msg
                    loadAdminSection(8)
                    repository.refreshBootstrap(isSignedIn = true)
                }.onFailure { _statusMessage.value = it.message }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminCancelCampaign(campaignId: String) {
        launchSafely {
            repository.adminCancelCampaign(campaignId).onSuccess {
                _statusMessage.value = "Campaign cancelled"
                loadAdminSection(8)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSaveGlobalConfig(cfg: GlobalAppConfig) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminUpdateGlobalConfig(cfg).onSuccess {
                    _statusMessage.value = "Global config saved"
                    repository.refreshBootstrap(isSignedIn = true)
                }.onFailure { _statusMessage.value = it.message ?: "Failed to save global config" }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun adminSaveChannelsAndPatch(
        patch: AdminPatchRelease,
        notifyUsers: Boolean
    ) {
        launchSafely {
            _isAdminBusy.value = true
            try {
                repository.adminUpdateChannelsAndPatch(patch, notifyUsers).onSuccess { saved ->
                    _statusMessage.value = if (notifyUsers) {
                        "Patch v${saved.patchVersion} published & users notified"
                    } else {
                        "Channels & patch v${saved.patchVersion} saved"
                    }
                    repository.refreshBootstrap(isSignedIn = true)
                }.onFailure { _statusMessage.value = it.message ?: "Failed to publish patch" }
            } finally {
                _isAdminBusy.value = false
            }
        }
    }

    fun markPatchInstalled(version: Int) {
        repository.markPatchInstalled(version)
    }

    fun adminSaveFreeContentAndAddons(
        freeContentConfig: FreeContentConfig,
        addonsConfig: List<AdminAddonConfig>? = null
    ) {
        launchSafely {
            repository.adminUpdateFreeContentAndAddons(freeContentConfig, addonsConfig).onSuccess {
                _statusMessage.value = "Paywall exceptions & add-ons saved"
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminPublishAnnouncement(title: String, body: String, targetTier: String, ctaLabel: String?) {
        launchSafely {
            repository.adminCreateAnnouncement(title, body, targetTier, ctaLabel).onSuccess {
                _statusMessage.value = "Announcement published"
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSaveVersionPolicy(policy: AppVersionPolicy) {
        launchSafely {
            repository.adminUpdateVersionPolicy(policy).onSuccess {
                _statusMessage.value = "Version policy saved"
                repository.refreshBootstrap(isSignedIn = true)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminSaveStaffRole(
        email: String,
        roleName: String,
        permissions: Map<String, Boolean>,
        isActive: Boolean,
        displayName: String = "",
        whatsappNumber: String = "",
        notes: String = ""
    ) {
        launchSafely {
            repository.adminUpsertStaffRole(
                email = email,
                roleName = roleName,
                permissions = permissions,
                isActive = isActive,
                displayName = displayName,
                whatsappNumber = whatsappNumber,
                notes = notes
            ).onSuccess {
                _statusMessage.value = "Staff role saved"
                loadAdminSection(11)
            }.onFailure { _statusMessage.value = it.message }
        }
    }

    fun adminRemoveStaffRole(email: String) {
        launchSafely {
            repository.adminRemoveStaffRole(email).onSuccess {
                _statusMessage.value = "Staff role removed"
                loadAdminSection(11)
            }.onFailure { _statusMessage.value = it.message }
        }
    }
}
