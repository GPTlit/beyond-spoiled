package com.example.prefs

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AppLanguage(val code: String, val nativeLabel: String, val isRtl: Boolean) {
    EN("en", "English", false),
    AR("ar", "العربية", true),
    FR("fr", "Français", false)
}

data class CoreStrings(
    val language: AppLanguage = AppLanguage.EN,
    val navHome: String,
    val navMovies: String,
    val navLive: String,
    val navAnime: String,
    val navDownloads: String,
    val profileTitle: String,
    val searchUsersHint: String,
    val appearanceTitle: String,
    val themeDark: String,
    val themeLight: String,
    val themeSystem: String,
    val languageTitle: String,
    val editProfile: String,
    val signInWithGoogle: String,
    val signOut: String,
    val signInSubtitle: String,
    val tabFavorites: String,
    val tabMovies: String,
    val tabShows: String,
    val tabAnime: String,
    val tabAnticipation: String,
    val tabRatings: String,
    val tabTournaments: String,
    val deviceMediaTitle: String,
    val openDeviceMediaQueue: String,
    val importDeviceMedia: String,
    val homeWidgetsTitle: String,
    val addBeyondHomeWidget: String,
    val addFeaturedMovieWidget: String,
    val privacyPolicy: String,
    val copyrightPolicy: String,
    val contactTitle: String,
    val footerCredit: String,
    val liveMatchesTab: String,
    val liveChannelsTab: String,
    val searchLiveChannels: String,
    val filterTitle: String,
    val filterLiveNow: String,
    val filterSports: String,
    val filterCategories: String,
    val filterRegion: String,
    val filterLanguages: String,
    val filterApply: String,
    val filterReset: String,
    val searchingFixtures: String,
    val connectionBeyondError: String,
    val retryLabel: String,
    val anticipateAction: String,
    val anticipatedLabel: String,
    val remindMeAction: String,
    val reminderArmedLabel: String,
    val rateAndReviewTitle: String,
    val saveReviewAction: String,
    val playerLowCapacity: String,
    val backLabel: String,
    // Home & Discovery
    val homeSearchPlaceholder: String,
    val loadingCatalogs: String,
    val noCatalogFeeds: String,
    val watchNow: String,
    val detailsLabel: String,
    val titlesCountFormat: String,
    // Movies & Anime & Manga
    val continueWatchingTitle: String,
    val popularMovies: String,
    val newReleases: String,
    val loadingMovies: String,
    val genreAction: String,
    val genreSciFi: String,
    val genreThriller: String,
    val genreDrama: String,
    val genreComedy: String,
    val animeAndMangaTitle: String,
    val animeCatalogTab: String,
    val mangaTab: String,
    val popularAnime: String,
    val dramaDarkFantasy: String,
    val animeAdventure: String,
    val animeMovies: String,
    val noAnimeCatalogs: String,
    val mangaSubtitleBar: String,
    val searchMangaPlaceholder: String,
    val fetchingManga: String,
    val mangaNewest: String,
    val mangaPopular: String,
    // Media Details
    val playLabel: String,
    val resumeLabel: String,
    val downloadLabel: String,
    val castPrefix: String,
    val seasonsAndEpisodes: String,
    val seasonWord: String,
    val episodeWord: String,
    val writeReviewPlaceholder: String,
    val similarMovies: String,
    val similarShows: String,
    val similarAnime: String,
    val recommendedMovies: String,
    val topRatedMovies: String,
    // Downloads
    val noDownloadsYet: String,
    val noDownloadsDesc: String,
    val offlineReady: String,
    val downloadingLabel: String,
    val pausedLabel: String,
    val failedTapResume: String,
    val phoneLabel: String,
    val freeSpaceLabel: String,
    val deviceAudioLabel: String,
    val deviceVideoLabel: String,
    val selectedWord: String,
    val deleteWord: String,
    // Search
    val searchTitle: String,
    val universalSearchPlaceholder: String,
    val popularAndSuggested: String,
    val resultsHeader: String,
    val playersHeader: String,
    val profileBadge: String,
    val liveBadge: String,
    // Live Hub & Football
    val loadEarlierMatchdays: String,
    val todayLabel: String,
    val yesterdayLabel: String,
    val tomorrowLabel: String,
    val compAll: String,
    val compLaLiga: String,
    val compPremierLeague: String,
    val compChampionsLeague: String,
    val compSaudiPro: String,
    val compSerieA: String,
    val compBundesliga: String,
    val compLigue1: String,
    val compEuropa: String,
    val compOther: String,
    // Profile & Membership entries
    val beyondMembershipTitle: String,
    val beyondPremiumActive: String,
    val controlCentreTitle: String,
    val manageBillingTitle: String,
    val upgradeToPremiumTitle: String,
    val upgradeToPremiumSub: String,
    val redeemSingleUseCodeTitle: String,
    val redeemSingleUseCodeSub: String,
    val inviteFriendsGiftTitle: String,
    val inviteFriendsGiftSub: String,
    val notificationsAlertsTitle: String,
    val tvRemoteAudioSection: String,
    val tvRemoteTitle: String,
    val tvRemoteSub: String,
    val bluetoothAudioTitle: String,
    val bluetoothAudioSub: String,
    val pairPhoneQrTitle: String,
    val pairPhoneQrSub: String,
    val profileCollectionsTitle: String
)

data class BillingAndProfileStrings(
    val paywallTitle: String,
    val paywallPlaybackBody: String,
    val paywallLiveBody: String,
    val paywallDownloadBody: String,
    val subscribeUpgradeAction: String,
    val redeemCodeAction: String,
    val closeAction: String,
    val detectedRegionLabel: String,
    val choosePlanAction: String,
    val checkoutTitle: String,
    val paymentProofReferenceLabel: String,
    val changePlanAction: String,
    val submitAndWhatsAppAction: String,
    val notificationSettingsTitle: String,
    val masterPushTitle: String,
    val moviesShowsSectionTitle: String,
    val footballAlertsSectionTitle: String,
    val matchKickoffRemindersTitle: String,
    val morningMatchScheduleTitle: String,
    val lineupAlertsTitle: String,
    val highlightsAlertsTitle: String,
    val quietHoursTitle: String,
    val newMoviesAlertTitle: String,
    val newTvShowsAlertTitle: String,
    val personalizedRecsTitle: String,
    val subscriptionHeaderTitle: String,
    val plansAndPayTab: String,
    val referralsTab: String,
    val signInNeededTitle: String,
    val signInToSubscribeMsg: String,
    val regionDetectedBadge: String,
    val swipePlansHint: String,
    val includedInPlanTitle: String,
    val benefitAllMoviesShows: String,
    val benefitLiveSportsTv: String,
    val benefitMatchHighlights: String,
    val benefitOfflineDownloads: String,
    val benefitPrioritySupport: String,
    val savePrefix: String,
    val choosePlanPrefix: String,
    val selectedPlanPrefix: String,
    val payViaMauritanianBankTitle: String,
    val payViaInternationalCardTitle: String,
    val paymentInstructionsPrefix: String,
    val mauritanianBankDefaultInstructions: String,
    val selectBankMethodLabel: String,
    val receiverNumberBoxLabel: String,
    val copyNumberAction: String,
    val numberCopiedToast: String,
    val activateMyAccountLabel: String,
    val sendSingleUseCodeLabel: String,
    val senderPhoneLabel: String,
    val txIdLabel: String,
    val attachScreenshotLabel: String,
    val changeScreenshotLabel: String,
    val sendWhatsappDirectLabel: String,
    val bankLogoAltSuffix: String,
    val bankAppOpeningMsg: String,
    val myPaymentSubmissionsLabel: String,
    val cardPayDesc: String,
    val cardPayButtonLabel: String,
    val cardPayUnavailableMsg: String,
    val promoCodeTabDesc: String,
    val promoCodeInputLabel: String,
    val promoCodeSingleUseHint: String,
    val redeemNowAction: String,
    val planOneMonthTitle: String,
    val planThreeMonthsTitle: String,
    val planSixMonthsTitle: String,
    val planOneYearTitle: String,
    val daysCountFormat: String,
    val inviteEarnTitle: String,
    val yourInviteCodeLabel: String,
    val shareInviteAction: String,
    val totalReferralsLabel: String,
    val qualifiedReferralsLabel: String,
    val rewardDaysEarnedLabel: String,
    val rewardTiersTitle: String,
    val friendsNeededFormat: String,
    val daysRewardFormat: String,
    val nextMilestoneFormat: String,
    val referralRulesTitle: String,
    val referralRule1: String,
    val referralRule2: String,
    val referralRule3: String,
    val applyFriendReferralTitle: String,
    val enterReferralCodeHint: String,
    val applyCodeAction: String,
    val referralAppliedBadge: String,
    val referralActivityTitle: String,
    val noReferralsYetMsg: String,
    val referralFriendLabel: String,
    val referralRewardedMsg: String,
    val referralQualifiedMsg: String,
    val referralPendingMsg: String,
    val statusPending: String,
    val statusApproved: String,
    val statusRejected: String,
    val statusActive: String,
    val statusExpired: String,
    val statusRevoked: String,
    val statusNone: String,
    val homeWidgetSub: String,
    val featuredMovieWidgetSub: String,
    val widgetToastHomeFallback: String,
    val widgetToastMovieFallback: String,
    val contactWhatsApp: String,
    val contactSnapchat: String,
    val contactInstagram: String,
    val privacyPolicySub: String,
    val copyrightPolicySub: String,
    val privacyPolicyDialogBody: String,
    val copyrightPolicyDialogBody: String,
    val searchingUsersMsg: String,
    val noUsersFoundMsg: String,
    val libraryEmptyFormat: String,
    val editProfileDialogTitle: String,
    val displayNameLabel: String,
    val handleLabel: String,
    val bioLabel: String,
    val saveAction: String,
    val cancelAction: String,
    val signInPhoneQrAction: String,
    val memberFallbackName: String,
    val adminDashboardSub: String,
    val activePlanUntilFormat: String,
    val redeemGiftCodeTitle: String,
    val maintenanceTitle: String,
    val maintenanceDefaultMsg: String,
    val checkAgainAction: String,
    val ownerAdminSignInAction: String,
    val accountSuspendedTitle: String,
    val accountSuspendedDefaultMsg: String,
    val updateAvailableTitle: String,
    val updateRequiredBanner: String,
    val updateNowAction: String,
    val laterAction: String,
    val dismissAction: String,
    val syncedWithAccountSub: String,
    val signInToSyncAlertsSub: String,
    val masterPushSub: String,
    val newMoviesAlertSub: String,
    val newTvShowsAlertSub: String,
    val personalizedRecsSub: String,
    val kickoffBeforeFormat: String,
    val morningAtFormat: String,
    val lineupAlertsSub: String,
    val highlightsAlertsSub: String,
    val liveGoalsCardsTitle: String,
    val liveGoalsCardsSub: String,
    val halftimeFulltimeTitle: String,
    val halftimeFulltimeSub: String,
    val quietHoursSub: String,
    val maxAlertsPerDayFormat: String,
    val followedItemsTitle: String,
    val followedEmptyHint: String,
    val recentNotificationsTitle: String,
    val unfollowAction: String
)

data class AdminAndLiveStrings(
    val adminTabOverview: String,
    val adminTabUsers: String,
    val adminTabSubscriptions: String,
    val adminTabPlans: String,
    val adminTabPayments: String,
    val adminTabReferrals: String,
    val adminTabCodes: String,
    val adminTabPaywall: String,
    val adminTabAddons: String,
    val adminTabAlerts: String,
    val adminTabConfig: String,
    val adminTabVersions: String,
    val adminTabRoles: String,
    val adminTabLogs: String,
    val adminNoAccessMsg: String,
    val adminSetupDiagnosticsTitle: String,
    val adminTotalUsersLabel: String,
    val adminActiveSubsLabel: String,
    val adminPendingPaymentsLabel: String,
    val adminApprovedMruLabel: String,
    val adminRefreshAction: String,
    val adminSearchUsersHint: String,
    val adminGrantDaysHint: String,
    val adminGrantAction: String,
    val adminRevokeAction: String,
    val adminBanAction: String,
    val adminUnbanAction: String,
    val adminPlanNameLabel: String,
    val adminPriceLabel: String,
    val adminSavePlanAction: String,
    val adminBankMethodsTitle: String,
    val adminUploadLogoAction: String,
    val adminAutoSavedHint: String,
    val adminPaymentReceiverLabel: String,
    val adminSavePaymentSettingsAction: String,
    val adminPendingSubmissionsTitle: String,
    val adminApproveAction: String,
    val adminRejectAction: String,
    val adminCreateCodeTitle: String,
    val adminGenerateSingleUseCode: String,
    val adminCodeSingleUseNotice: String,
    val adminUsedLabel: String,
    val adminRevokedLabel: String,
    val adminAvailableLabel: String,
    val adminGlobalPaywallToggle: String,
    val adminFreeOverridesTitle: String,
    val adminFreeOverrideHint: String,
    val adminAddOverrideAction: String,
    val adminBroadcastTitle: String,
    val adminBroadcastBody: String,
    val adminSendNotificationAction: String,
    val adminMaintenanceModeLabel: String,
    val adminSaveConfigAction: String,
    val adminSaveVersionAction: String,
    val adminGrantRoleAction: String,
    val adminNoLogsMsg: String,
    val todayJumpDownLabel: String,
    val todayJumpUpLabel: String,
    val twoDaysAgoLabel: String,
    val threeDaysAgoLabel: String,
    val delayedLabel: String,
    val fullTimeLabel: String,
    val recommendedBadge: String,
    val watchChannelAction: String,
    val matchingLiveChannelsHeader: String,
    val loadMoreChannelsAction: String,
    val noMatchingChannelsMsg: String,
    val clearSearchAction: String,
    val syncingLiveChannelsTitle: String,
    val liveNowFilterOption: String,
    val matchTabTitle: String,
    val watchAndNotesTabTitle: String,
    val subPillDetails: String,
    val subPillLineups: String,
    val subPillStats: String,
    val subPillStandings: String,
    val matchHighlightsTitle: String,
    val watchHighlightsAction: String,
    val highlightUnavailableTitle: String,
    val highlightLoadingMsg: String,
    val highlightClipsTab: String,
    val highlightCommentsTab: String,
    val highlightCommentsHint: String,
    val highlightSendCommentAction: String,
    val highlightNoCommentsYet: String,
    val highlightWhoWillWinTitle: String,
    val highlightDrawOption: String,
    val highlightShowAllMatchesAction: String,
    val loadingMatchesLabel: String,
    val viewAllAction: String,
    val sportAllLabel: String,
    val sportFootballLabel: String,
    val sportBasketballLabel: String,
    val sportTennisLabel: String,
    val sportMotorSportsLabel: String,
    val sportCombatLabel: String,
    val masterLockTitle: String,
    val masterLockLockedDesc: String,
    val masterLockFreeDesc: String,
    val masterLockLockedBadge: String,
    val masterLockFreeBadge: String,
    val discoverableInSearchLabel: String,
    val changePhotoAction: String,
    val ownerRoleLabel: String,
    val adminFreeSectionsLabel: String,
    val adminFreeMoviesLabel: String,
    val adminFreeChannelsLabel: String,
    val adminSavePaywallRulesAction: String,
    val adminAddonsManagerTitle: String,
    val adminSyncAddonsAction: String,
    val adminFeatureTiersTitle: String,
    val adminManageAllAction: String,
    val adminConfirmedUsdLabel: String,
    val adminRedemptionsLabel: String,
    val adminActive7dLabel: String,
    val adminFreeExpiredLabel: String,
    val adminSuspendedLabel: String,
    val adminReferralsQualLabel: String,
    val adminPushesDeliveredLabel: String,
    val adminActiveBannersLabel: String,
    val adminRevenueSectionTitle: String,
    val adminUsersSectionTitle: String,
    val adminSystemSectionTitle: String,
    val adminFindAction: String,
    val adminPremiumOnlyToggle: String,
    val adminScheduleAction: String,
    val adminRetryConnectionAction: String,
    val adminBackendConnectionNeededTitle: String,
    val compEredivisie: String,
    val compFaCup: String,
    val starredLeaguesTitle: String,
    val starredTeamsTitle: String,
    val addTeamStarHint: String,
    val noStarredTeamsHint: String,
    val referralInviteHeadline: String,
    val referralStep1Title: String,
    val referralStep1Sub: String,
    val referralStep2Title: String,
    val referralStep2Sub: String,
    val referralStep3Title: String,
    val referralStep3Sub: String,
    val viewRewardsAction: String,
    val rewardsBadgeLabel: String,
    val inviteFriendsAction: String,
    val pinAction: String,
    val widgetsGallerySub: String,
    val widgetPinnedFallbackFormat: String,
    val adminSchedulePickDateTimeAction: String,
    val adminScheduleClearAction: String,
    val adminScheduleIn15m: String,
    val adminScheduleIn1h: String,
    val adminScheduleTomorrow9am: String,
    val signInRequiredActionTitle: String,
    val signInRequiredActionBody: String,
    val signInRequiredPromoBody: String
)

data class AppStrings(
    val core: CoreStrings,
    val billing: BillingAndProfileStrings,
    val adminLive: AdminAndLiveStrings
) {
    val language: AppLanguage get() = core.language
    val navHome: String get() = core.navHome
    val navMovies: String get() = core.navMovies
    val navLive: String get() = core.navLive
    val navAnime: String get() = core.navAnime
    val navDownloads: String get() = core.navDownloads
    val profileTitle: String get() = core.profileTitle
    val searchUsersHint: String get() = core.searchUsersHint
    val appearanceTitle: String get() = core.appearanceTitle
    val themeDark: String get() = core.themeDark
    val themeLight: String get() = core.themeLight
    val themeSystem: String get() = core.themeSystem
    val languageTitle: String get() = core.languageTitle
    val editProfile: String get() = core.editProfile
    val signInWithGoogle: String get() = core.signInWithGoogle
    val signOut: String get() = core.signOut
    val signInSubtitle: String get() = core.signInSubtitle
    val tabFavorites: String get() = core.tabFavorites
    val tabMovies: String get() = core.tabMovies
    val tabShows: String get() = core.tabShows
    val tabAnime: String get() = core.tabAnime
    val tabAnticipation: String get() = core.tabAnticipation
    val tabRatings: String get() = core.tabRatings
    val tabTournaments: String get() = core.tabTournaments
    val deviceMediaTitle: String get() = core.deviceMediaTitle
    val openDeviceMediaQueue: String get() = core.openDeviceMediaQueue
    val importDeviceMedia: String get() = core.importDeviceMedia
    val homeWidgetsTitle: String get() = core.homeWidgetsTitle
    val addBeyondHomeWidget: String get() = core.addBeyondHomeWidget
    val addFeaturedMovieWidget: String get() = core.addFeaturedMovieWidget
    val privacyPolicy: String get() = core.privacyPolicy
    val copyrightPolicy: String get() = core.copyrightPolicy
    val contactTitle: String get() = core.contactTitle
    val footerCredit: String get() = core.footerCredit
    val liveMatchesTab: String get() = core.liveMatchesTab
    val liveChannelsTab: String get() = core.liveChannelsTab
    val searchLiveChannels: String get() = core.searchLiveChannels
    val filterTitle: String get() = core.filterTitle
    val filterLiveNow: String get() = core.filterLiveNow
    val filterSports: String get() = core.filterSports
    val filterCategories: String get() = core.filterCategories
    val filterRegion: String get() = core.filterRegion
    val filterLanguages: String get() = core.filterLanguages
    val filterApply: String get() = core.filterApply
    val filterReset: String get() = core.filterReset
    val searchingFixtures: String get() = core.searchingFixtures
    val connectionBeyondError: String get() = core.connectionBeyondError
    val retryLabel: String get() = core.retryLabel
    val anticipateAction: String get() = core.anticipateAction
    val anticipatedLabel: String get() = core.anticipatedLabel
    val remindMeAction: String get() = core.remindMeAction
    val reminderArmedLabel: String get() = core.reminderArmedLabel
    val rateAndReviewTitle: String get() = core.rateAndReviewTitle
    val saveReviewAction: String get() = core.saveReviewAction
    val playerLowCapacity: String get() = core.playerLowCapacity
    val backLabel: String get() = core.backLabel
    val homeSearchPlaceholder: String get() = core.homeSearchPlaceholder
    val loadingCatalogs: String get() = core.loadingCatalogs
    val noCatalogFeeds: String get() = core.noCatalogFeeds
    val watchNow: String get() = core.watchNow
    val detailsLabel: String get() = core.detailsLabel
    val titlesCountFormat: String get() = core.titlesCountFormat
    val continueWatchingTitle: String get() = core.continueWatchingTitle
    val popularMovies: String get() = core.popularMovies
    val newReleases: String get() = core.newReleases
    val loadingMovies: String get() = core.loadingMovies
    val genreAction: String get() = core.genreAction
    val genreSciFi: String get() = core.genreSciFi
    val genreThriller: String get() = core.genreThriller
    val genreDrama: String get() = core.genreDrama
    val genreComedy: String get() = core.genreComedy
    val animeAndMangaTitle: String get() = core.animeAndMangaTitle
    val animeCatalogTab: String get() = core.animeCatalogTab
    val mangaTab: String get() = core.mangaTab
    val popularAnime: String get() = core.popularAnime
    val dramaDarkFantasy: String get() = core.dramaDarkFantasy
    val animeAdventure: String get() = core.animeAdventure
    val animeMovies: String get() = core.animeMovies
    val noAnimeCatalogs: String get() = core.noAnimeCatalogs
    val mangaSubtitleBar: String get() = core.mangaSubtitleBar
    val searchMangaPlaceholder: String get() = core.searchMangaPlaceholder
    val fetchingManga: String get() = core.fetchingManga
    val mangaNewest: String get() = core.mangaNewest
    val mangaPopular: String get() = core.mangaPopular
    val playLabel: String get() = core.playLabel
    val resumeLabel: String get() = core.resumeLabel
    val downloadLabel: String get() = core.downloadLabel
    val castPrefix: String get() = core.castPrefix
    val seasonsAndEpisodes: String get() = core.seasonsAndEpisodes
    val seasonWord: String get() = core.seasonWord
    val episodeWord: String get() = core.episodeWord
    val writeReviewPlaceholder: String get() = core.writeReviewPlaceholder
    val similarMovies: String get() = core.similarMovies
    val similarShows: String get() = core.similarShows
    val similarAnime: String get() = core.similarAnime
    val recommendedMovies: String get() = core.recommendedMovies
    val topRatedMovies: String get() = core.topRatedMovies
    val noDownloadsYet: String get() = core.noDownloadsYet
    val noDownloadsDesc: String get() = core.noDownloadsDesc
    val offlineReady: String get() = core.offlineReady
    val downloadingLabel: String get() = core.downloadingLabel
    val pausedLabel: String get() = core.pausedLabel
    val failedTapResume: String get() = core.failedTapResume
    val phoneLabel: String get() = core.phoneLabel
    val freeSpaceLabel: String get() = core.freeSpaceLabel
    val deviceAudioLabel: String get() = core.deviceAudioLabel
    val deviceVideoLabel: String get() = core.deviceVideoLabel
    val selectedWord: String get() = core.selectedWord
    val deleteWord: String get() = core.deleteWord
    val searchTitle: String get() = core.searchTitle
    val universalSearchPlaceholder: String get() = core.universalSearchPlaceholder
    val popularAndSuggested: String get() = core.popularAndSuggested
    val resultsHeader: String get() = core.resultsHeader
    val playersHeader: String get() = core.playersHeader
    val profileBadge: String get() = core.profileBadge
    val liveBadge: String get() = core.liveBadge
    val loadEarlierMatchdays: String get() = core.loadEarlierMatchdays
    val todayLabel: String get() = core.todayLabel
    val yesterdayLabel: String get() = core.yesterdayLabel
    val tomorrowLabel: String get() = core.tomorrowLabel
    val compAll: String get() = core.compAll
    val compLaLiga: String get() = core.compLaLiga
    val compPremierLeague: String get() = core.compPremierLeague
    val compChampionsLeague: String get() = core.compChampionsLeague
    val compSaudiPro: String get() = core.compSaudiPro
    val compSerieA: String get() = core.compSerieA
    val compBundesliga: String get() = core.compBundesliga
    val compLigue1: String get() = core.compLigue1
    val compEuropa: String get() = core.compEuropa
    val compOther: String get() = core.compOther
    val beyondMembershipTitle: String get() = core.beyondMembershipTitle
    val beyondPremiumActive: String get() = core.beyondPremiumActive
    val controlCentreTitle: String get() = core.controlCentreTitle
    val manageBillingTitle: String get() = core.manageBillingTitle
    val upgradeToPremiumTitle: String get() = core.upgradeToPremiumTitle
    val upgradeToPremiumSub: String get() = core.upgradeToPremiumSub
    val redeemSingleUseCodeTitle: String get() = core.redeemSingleUseCodeTitle
    val redeemSingleUseCodeSub: String get() = core.redeemSingleUseCodeSub
    val inviteFriendsGiftTitle: String get() = core.inviteFriendsGiftTitle
    val inviteFriendsGiftSub: String get() = core.inviteFriendsGiftSub
    val notificationsAlertsTitle: String get() = core.notificationsAlertsTitle
    val tvRemoteAudioSection: String get() = core.tvRemoteAudioSection
    val tvRemoteTitle: String get() = core.tvRemoteTitle
    val tvRemoteSub: String get() = core.tvRemoteSub
    val bluetoothAudioTitle: String get() = core.bluetoothAudioTitle
    val bluetoothAudioSub: String get() = core.bluetoothAudioSub
    val pairPhoneQrTitle: String get() = core.pairPhoneQrTitle
    val pairPhoneQrSub: String get() = core.pairPhoneQrSub
    val profileCollectionsTitle: String get() = core.profileCollectionsTitle

    val paywallTitle: String get() = billing.paywallTitle
    val paywallPlaybackBody: String get() = billing.paywallPlaybackBody
    val paywallLiveBody: String get() = billing.paywallLiveBody
    val paywallDownloadBody: String get() = billing.paywallDownloadBody
    val subscribeUpgradeAction: String get() = billing.subscribeUpgradeAction
    val redeemCodeAction: String get() = billing.redeemCodeAction
    val closeAction: String get() = billing.closeAction
    val detectedRegionLabel: String get() = billing.detectedRegionLabel
    val choosePlanAction: String get() = billing.choosePlanAction
    val checkoutTitle: String get() = billing.checkoutTitle
    val paymentProofReferenceLabel: String get() = billing.paymentProofReferenceLabel
    val changePlanAction: String get() = billing.changePlanAction
    val submitAndWhatsAppAction: String get() = billing.submitAndWhatsAppAction
    val notificationSettingsTitle: String get() = billing.notificationSettingsTitle
    val masterPushTitle: String get() = billing.masterPushTitle
    val moviesShowsSectionTitle: String get() = billing.moviesShowsSectionTitle
    val footballAlertsSectionTitle: String get() = billing.footballAlertsSectionTitle
    val matchKickoffRemindersTitle: String get() = billing.matchKickoffRemindersTitle
    val morningMatchScheduleTitle: String get() = billing.morningMatchScheduleTitle
    val lineupAlertsTitle: String get() = billing.lineupAlertsTitle
    val highlightsAlertsTitle: String get() = billing.highlightsAlertsTitle
    val quietHoursTitle: String get() = billing.quietHoursTitle
    val newMoviesAlertTitle: String get() = billing.newMoviesAlertTitle
    val newTvShowsAlertTitle: String get() = billing.newTvShowsAlertTitle
    val personalizedRecsTitle: String get() = billing.personalizedRecsTitle
    val subscriptionHeaderTitle: String get() = billing.subscriptionHeaderTitle
    val plansAndPayTab: String get() = billing.plansAndPayTab
    val referralsTab: String get() = billing.referralsTab
    val signInNeededTitle: String get() = billing.signInNeededTitle
    val signInToSubscribeMsg: String get() = billing.signInToSubscribeMsg
    val regionDetectedBadge: String get() = billing.regionDetectedBadge
    val swipePlansHint: String get() = billing.swipePlansHint
    val includedInPlanTitle: String get() = billing.includedInPlanTitle
    val benefitAllMoviesShows: String get() = billing.benefitAllMoviesShows
    val benefitLiveSportsTv: String get() = billing.benefitLiveSportsTv
    val benefitMatchHighlights: String get() = billing.benefitMatchHighlights
    val benefitOfflineDownloads: String get() = billing.benefitOfflineDownloads
    val benefitPrioritySupport: String get() = billing.benefitPrioritySupport
    val savePrefix: String get() = billing.savePrefix
    val choosePlanPrefix: String get() = billing.choosePlanPrefix
    val selectedPlanPrefix: String get() = billing.selectedPlanPrefix
    val payViaMauritanianBankTitle: String get() = billing.payViaMauritanianBankTitle
    val payViaInternationalCardTitle: String get() = billing.payViaInternationalCardTitle
    val paymentInstructionsPrefix: String get() = billing.paymentInstructionsPrefix
    val mauritanianBankDefaultInstructions: String get() = billing.mauritanianBankDefaultInstructions
    val selectBankMethodLabel: String get() = billing.selectBankMethodLabel
    val receiverNumberBoxLabel: String get() = billing.receiverNumberBoxLabel
    val copyNumberAction: String get() = billing.copyNumberAction
    val numberCopiedToast: String get() = billing.numberCopiedToast
    val activateMyAccountLabel: String get() = billing.activateMyAccountLabel
    val sendSingleUseCodeLabel: String get() = billing.sendSingleUseCodeLabel
    val senderPhoneLabel: String get() = billing.senderPhoneLabel
    val txIdLabel: String get() = billing.txIdLabel
    val attachScreenshotLabel: String get() = billing.attachScreenshotLabel
    val changeScreenshotLabel: String get() = billing.changeScreenshotLabel
    val sendWhatsappDirectLabel: String get() = billing.sendWhatsappDirectLabel
    val bankLogoAltSuffix: String get() = billing.bankLogoAltSuffix
    val bankAppOpeningMsg: String get() = billing.bankAppOpeningMsg
    val myPaymentSubmissionsLabel: String get() = billing.myPaymentSubmissionsLabel
    val cardPayDesc: String get() = billing.cardPayDesc
    val cardPayButtonLabel: String get() = billing.cardPayButtonLabel
    val cardPayUnavailableMsg: String get() = billing.cardPayUnavailableMsg
    val promoCodeTabDesc: String get() = billing.promoCodeTabDesc
    val promoCodeInputLabel: String get() = billing.promoCodeInputLabel
    val promoCodeSingleUseHint: String get() = billing.promoCodeSingleUseHint
    val redeemNowAction: String get() = billing.redeemNowAction
    val planOneMonthTitle: String get() = billing.planOneMonthTitle
    val planThreeMonthsTitle: String get() = billing.planThreeMonthsTitle
    val planSixMonthsTitle: String get() = billing.planSixMonthsTitle
    val planOneYearTitle: String get() = billing.planOneYearTitle
    val daysCountFormat: String get() = billing.daysCountFormat
    val inviteEarnTitle: String get() = billing.inviteEarnTitle
    val yourInviteCodeLabel: String get() = billing.yourInviteCodeLabel
    val shareInviteAction: String get() = billing.shareInviteAction
    val totalReferralsLabel: String get() = billing.totalReferralsLabel
    val qualifiedReferralsLabel: String get() = billing.qualifiedReferralsLabel
    val rewardDaysEarnedLabel: String get() = billing.rewardDaysEarnedLabel
    val rewardTiersTitle: String get() = billing.rewardTiersTitle
    val friendsNeededFormat: String get() = billing.friendsNeededFormat
    val daysRewardFormat: String get() = billing.daysRewardFormat
    val nextMilestoneFormat: String get() = billing.nextMilestoneFormat
    val referralRulesTitle: String get() = billing.referralRulesTitle
    val referralRule1: String get() = billing.referralRule1
    val referralRule2: String get() = billing.referralRule2
    val referralRule3: String get() = billing.referralRule3
    val applyFriendReferralTitle: String get() = billing.applyFriendReferralTitle
    val enterReferralCodeHint: String get() = billing.enterReferralCodeHint
    val applyCodeAction: String get() = billing.applyCodeAction
    val referralAppliedBadge: String get() = billing.referralAppliedBadge
    val referralActivityTitle: String get() = billing.referralActivityTitle
    val noReferralsYetMsg: String get() = billing.noReferralsYetMsg
    val referralFriendLabel: String get() = billing.referralFriendLabel
    val referralRewardedMsg: String get() = billing.referralRewardedMsg
    val referralQualifiedMsg: String get() = billing.referralQualifiedMsg
    val referralPendingMsg: String get() = billing.referralPendingMsg
    val statusPending: String get() = billing.statusPending
    val statusApproved: String get() = billing.statusApproved
    val statusRejected: String get() = billing.statusRejected
    val statusActive: String get() = billing.statusActive
    val statusExpired: String get() = billing.statusExpired
    val statusRevoked: String get() = billing.statusRevoked
    val statusNone: String get() = billing.statusNone
    val homeWidgetSub: String get() = billing.homeWidgetSub
    val featuredMovieWidgetSub: String get() = billing.featuredMovieWidgetSub
    val widgetToastHomeFallback: String get() = billing.widgetToastHomeFallback
    val widgetToastMovieFallback: String get() = billing.widgetToastMovieFallback
    val contactWhatsApp: String get() = billing.contactWhatsApp
    val contactSnapchat: String get() = billing.contactSnapchat
    val contactInstagram: String get() = billing.contactInstagram
    val privacyPolicySub: String get() = billing.privacyPolicySub
    val copyrightPolicySub: String get() = billing.copyrightPolicySub
    val privacyPolicyDialogBody: String get() = billing.privacyPolicyDialogBody
    val copyrightPolicyDialogBody: String get() = billing.copyrightPolicyDialogBody
    val searchingUsersMsg: String get() = billing.searchingUsersMsg
    val noUsersFoundMsg: String get() = billing.noUsersFoundMsg
    val libraryEmptyFormat: String get() = billing.libraryEmptyFormat
    val editProfileDialogTitle: String get() = billing.editProfileDialogTitle
    val displayNameLabel: String get() = billing.displayNameLabel
    val handleLabel: String get() = billing.handleLabel
    val bioLabel: String get() = billing.bioLabel
    val saveAction: String get() = billing.saveAction
    val cancelAction: String get() = billing.cancelAction
    val signInPhoneQrAction: String get() = billing.signInPhoneQrAction
    val memberFallbackName: String get() = billing.memberFallbackName
    val adminDashboardSub: String get() = billing.adminDashboardSub
    val activePlanUntilFormat: String get() = billing.activePlanUntilFormat
    val redeemGiftCodeTitle: String get() = billing.redeemGiftCodeTitle
    val maintenanceTitle: String get() = billing.maintenanceTitle
    val maintenanceDefaultMsg: String get() = billing.maintenanceDefaultMsg
    val checkAgainAction: String get() = billing.checkAgainAction
    val ownerAdminSignInAction: String get() = billing.ownerAdminSignInAction
    val accountSuspendedTitle: String get() = billing.accountSuspendedTitle
    val accountSuspendedDefaultMsg: String get() = billing.accountSuspendedDefaultMsg
    val updateAvailableTitle: String get() = billing.updateAvailableTitle
    val updateRequiredBanner: String get() = billing.updateRequiredBanner
    val updateNowAction: String get() = billing.updateNowAction
    val laterAction: String get() = billing.laterAction
    val dismissAction: String get() = billing.dismissAction
    val syncedWithAccountSub: String get() = billing.syncedWithAccountSub
    val signInToSyncAlertsSub: String get() = billing.signInToSyncAlertsSub
    val masterPushSub: String get() = billing.masterPushSub
    val newMoviesAlertSub: String get() = billing.newMoviesAlertSub
    val newTvShowsAlertSub: String get() = billing.newTvShowsAlertSub
    val personalizedRecsSub: String get() = billing.personalizedRecsSub
    val kickoffBeforeFormat: String get() = billing.kickoffBeforeFormat
    val morningAtFormat: String get() = billing.morningAtFormat
    val lineupAlertsSub: String get() = billing.lineupAlertsSub
    val highlightsAlertsSub: String get() = billing.highlightsAlertsSub
    val liveGoalsCardsTitle: String get() = billing.liveGoalsCardsTitle
    val liveGoalsCardsSub: String get() = billing.liveGoalsCardsSub
    val halftimeFulltimeTitle: String get() = billing.halftimeFulltimeTitle
    val halftimeFulltimeSub: String get() = billing.halftimeFulltimeSub
    val quietHoursSub: String get() = billing.quietHoursSub
    val maxAlertsPerDayFormat: String get() = billing.maxAlertsPerDayFormat
    val followedItemsTitle: String get() = billing.followedItemsTitle
    val followedEmptyHint: String get() = billing.followedEmptyHint
    val recentNotificationsTitle: String get() = billing.recentNotificationsTitle
    val unfollowAction: String get() = billing.unfollowAction

    val adminTabOverview: String get() = adminLive.adminTabOverview
    val adminTabUsers: String get() = adminLive.adminTabUsers
    val adminTabSubscriptions: String get() = adminLive.adminTabSubscriptions
    val adminTabPlans: String get() = adminLive.adminTabPlans
    val adminTabPayments: String get() = adminLive.adminTabPayments
    val adminTabReferrals: String get() = adminLive.adminTabReferrals
    val adminTabCodes: String get() = adminLive.adminTabCodes
    val adminTabPaywall: String get() = adminLive.adminTabPaywall
    val adminTabAddons: String get() = adminLive.adminTabAddons
    val adminTabAlerts: String get() = adminLive.adminTabAlerts
    val adminTabConfig: String get() = adminLive.adminTabConfig
    val adminTabVersions: String get() = adminLive.adminTabVersions
    val adminTabRoles: String get() = adminLive.adminTabRoles
    val adminTabLogs: String get() = adminLive.adminTabLogs
    val adminNoAccessMsg: String get() = adminLive.adminNoAccessMsg
    val adminSetupDiagnosticsTitle: String get() = adminLive.adminSetupDiagnosticsTitle
    val adminTotalUsersLabel: String get() = adminLive.adminTotalUsersLabel
    val adminActiveSubsLabel: String get() = adminLive.adminActiveSubsLabel
    val adminPendingPaymentsLabel: String get() = adminLive.adminPendingPaymentsLabel
    val adminApprovedMruLabel: String get() = adminLive.adminApprovedMruLabel
    val adminRefreshAction: String get() = adminLive.adminRefreshAction
    val adminSearchUsersHint: String get() = adminLive.adminSearchUsersHint
    val adminGrantDaysHint: String get() = adminLive.adminGrantDaysHint
    val adminGrantAction: String get() = adminLive.adminGrantAction
    val adminRevokeAction: String get() = adminLive.adminRevokeAction
    val adminBanAction: String get() = adminLive.adminBanAction
    val adminUnbanAction: String get() = adminLive.adminUnbanAction
    val adminPlanNameLabel: String get() = adminLive.adminPlanNameLabel
    val adminPriceLabel: String get() = adminLive.adminPriceLabel
    val adminSavePlanAction: String get() = adminLive.adminSavePlanAction
    val adminBankMethodsTitle: String get() = adminLive.adminBankMethodsTitle
    val adminUploadLogoAction: String get() = adminLive.adminUploadLogoAction
    val adminAutoSavedHint: String get() = adminLive.adminAutoSavedHint
    val adminPaymentReceiverLabel: String get() = adminLive.adminPaymentReceiverLabel
    val adminSavePaymentSettingsAction: String get() = adminLive.adminSavePaymentSettingsAction
    val adminPendingSubmissionsTitle: String get() = adminLive.adminPendingSubmissionsTitle
    val adminApproveAction: String get() = adminLive.adminApproveAction
    val adminRejectAction: String get() = adminLive.adminRejectAction
    val adminCreateCodeTitle: String get() = adminLive.adminCreateCodeTitle
    val adminGenerateSingleUseCode: String get() = adminLive.adminGenerateSingleUseCode
    val adminCodeSingleUseNotice: String get() = adminLive.adminCodeSingleUseNotice
    val adminUsedLabel: String get() = adminLive.adminUsedLabel
    val adminRevokedLabel: String get() = adminLive.adminRevokedLabel
    val adminAvailableLabel: String get() = adminLive.adminAvailableLabel
    val adminGlobalPaywallToggle: String get() = adminLive.adminGlobalPaywallToggle
    val adminFreeOverridesTitle: String get() = adminLive.adminFreeOverridesTitle
    val adminFreeOverrideHint: String get() = adminLive.adminFreeOverrideHint
    val adminAddOverrideAction: String get() = adminLive.adminAddOverrideAction
    val adminBroadcastTitle: String get() = adminLive.adminBroadcastTitle
    val adminBroadcastBody: String get() = adminLive.adminBroadcastBody
    val adminSendNotificationAction: String get() = adminLive.adminSendNotificationAction
    val adminMaintenanceModeLabel: String get() = adminLive.adminMaintenanceModeLabel
    val adminSaveConfigAction: String get() = adminLive.adminSaveConfigAction
    val adminSaveVersionAction: String get() = adminLive.adminSaveVersionAction
    val adminGrantRoleAction: String get() = adminLive.adminGrantRoleAction
    val adminNoLogsMsg: String get() = adminLive.adminNoLogsMsg
    val todayJumpDownLabel: String get() = adminLive.todayJumpDownLabel
    val todayJumpUpLabel: String get() = adminLive.todayJumpUpLabel
    val twoDaysAgoLabel: String get() = adminLive.twoDaysAgoLabel
    val threeDaysAgoLabel: String get() = adminLive.threeDaysAgoLabel
    val delayedLabel: String get() = adminLive.delayedLabel
    val fullTimeLabel: String get() = adminLive.fullTimeLabel
    val recommendedBadge: String get() = adminLive.recommendedBadge
    val watchChannelAction: String get() = adminLive.watchChannelAction
    val matchingLiveChannelsHeader: String get() = adminLive.matchingLiveChannelsHeader
    val loadMoreChannelsAction: String get() = adminLive.loadMoreChannelsAction
    val noMatchingChannelsMsg: String get() = adminLive.noMatchingChannelsMsg
    val clearSearchAction: String get() = adminLive.clearSearchAction
    val syncingLiveChannelsTitle: String get() = adminLive.syncingLiveChannelsTitle
    val liveNowFilterOption: String get() = adminLive.liveNowFilterOption
    val matchTabTitle: String get() = adminLive.matchTabTitle
    val watchAndNotesTabTitle: String get() = adminLive.watchAndNotesTabTitle
    val subPillDetails: String get() = adminLive.subPillDetails
    val subPillLineups: String get() = adminLive.subPillLineups
    val subPillStats: String get() = adminLive.subPillStats
    val subPillStandings: String get() = adminLive.subPillStandings
    val matchHighlightsTitle: String get() = adminLive.matchHighlightsTitle
    val watchHighlightsAction: String get() = adminLive.watchHighlightsAction
    val highlightUnavailableTitle: String get() = adminLive.highlightUnavailableTitle
    val highlightLoadingMsg: String get() = adminLive.highlightLoadingMsg
    val highlightClipsTab: String get() = adminLive.highlightClipsTab
    val highlightCommentsTab: String get() = adminLive.highlightCommentsTab
    val highlightCommentsHint: String get() = adminLive.highlightCommentsHint
    val highlightSendCommentAction: String get() = adminLive.highlightSendCommentAction
    val highlightNoCommentsYet: String get() = adminLive.highlightNoCommentsYet
    val highlightWhoWillWinTitle: String get() = adminLive.highlightWhoWillWinTitle
    val highlightDrawOption: String get() = adminLive.highlightDrawOption
    val highlightShowAllMatchesAction: String get() = adminLive.highlightShowAllMatchesAction
    val loadingMatchesLabel: String get() = adminLive.loadingMatchesLabel
    val viewAllAction: String get() = adminLive.viewAllAction
    val sportAllLabel: String get() = adminLive.sportAllLabel
    val sportFootballLabel: String get() = adminLive.sportFootballLabel
    val sportBasketballLabel: String get() = adminLive.sportBasketballLabel
    val sportTennisLabel: String get() = adminLive.sportTennisLabel
    val sportMotorSportsLabel: String get() = adminLive.sportMotorSportsLabel
    val sportCombatLabel: String get() = adminLive.sportCombatLabel
    val masterLockTitle: String get() = adminLive.masterLockTitle
    val masterLockLockedDesc: String get() = adminLive.masterLockLockedDesc
    val masterLockFreeDesc: String get() = adminLive.masterLockFreeDesc
    val masterLockLockedBadge: String get() = adminLive.masterLockLockedBadge
    val masterLockFreeBadge: String get() = adminLive.masterLockFreeBadge
    val discoverableInSearchLabel: String get() = adminLive.discoverableInSearchLabel
    val changePhotoAction: String get() = adminLive.changePhotoAction
    val ownerRoleLabel: String get() = adminLive.ownerRoleLabel
    val adminFreeSectionsLabel: String get() = adminLive.adminFreeSectionsLabel
    val adminFreeMoviesLabel: String get() = adminLive.adminFreeMoviesLabel
    val adminFreeChannelsLabel: String get() = adminLive.adminFreeChannelsLabel
    val adminSavePaywallRulesAction: String get() = adminLive.adminSavePaywallRulesAction
    val adminAddonsManagerTitle: String get() = adminLive.adminAddonsManagerTitle
    val adminSyncAddonsAction: String get() = adminLive.adminSyncAddonsAction
    val adminFeatureTiersTitle: String get() = adminLive.adminFeatureTiersTitle
    val adminManageAllAction: String get() = adminLive.adminManageAllAction
    val adminConfirmedUsdLabel: String get() = adminLive.adminConfirmedUsdLabel
    val adminRedemptionsLabel: String get() = adminLive.adminRedemptionsLabel
    val adminActive7dLabel: String get() = adminLive.adminActive7dLabel
    val adminFreeExpiredLabel: String get() = adminLive.adminFreeExpiredLabel
    val adminSuspendedLabel: String get() = adminLive.adminSuspendedLabel
    val adminReferralsQualLabel: String get() = adminLive.adminReferralsQualLabel
    val adminPushesDeliveredLabel: String get() = adminLive.adminPushesDeliveredLabel
    val adminActiveBannersLabel: String get() = adminLive.adminActiveBannersLabel
    val adminRevenueSectionTitle: String get() = adminLive.adminRevenueSectionTitle
    val adminUsersSectionTitle: String get() = adminLive.adminUsersSectionTitle
    val adminSystemSectionTitle: String get() = adminLive.adminSystemSectionTitle
    val adminFindAction: String get() = adminLive.adminFindAction
    val adminPremiumOnlyToggle: String get() = adminLive.adminPremiumOnlyToggle
    val adminScheduleAction: String get() = adminLive.adminScheduleAction
    val adminRetryConnectionAction: String get() = adminLive.adminRetryConnectionAction
    val adminBackendConnectionNeededTitle: String get() = adminLive.adminBackendConnectionNeededTitle
    val compEredivisie: String get() = adminLive.compEredivisie
    val compFaCup: String get() = adminLive.compFaCup
    val starredLeaguesTitle: String get() = adminLive.starredLeaguesTitle
    val starredTeamsTitle: String get() = adminLive.starredTeamsTitle
    val addTeamStarHint: String get() = adminLive.addTeamStarHint
    val noStarredTeamsHint: String get() = adminLive.noStarredTeamsHint
    val referralInviteHeadline: String get() = adminLive.referralInviteHeadline
    val referralStep1Title: String get() = adminLive.referralStep1Title
    val referralStep1Sub: String get() = adminLive.referralStep1Sub
    val referralStep2Title: String get() = adminLive.referralStep2Title
    val referralStep2Sub: String get() = adminLive.referralStep2Sub
    val referralStep3Title: String get() = adminLive.referralStep3Title
    val referralStep3Sub: String get() = adminLive.referralStep3Sub
    val viewRewardsAction: String get() = adminLive.viewRewardsAction
    val rewardsBadgeLabel: String get() = adminLive.rewardsBadgeLabel
    val inviteFriendsAction: String get() = adminLive.inviteFriendsAction
    val pinAction: String get() = adminLive.pinAction
    val widgetsGallerySub: String get() = adminLive.widgetsGallerySub
    val widgetPinnedFallbackFormat: String get() = adminLive.widgetPinnedFallbackFormat
    val adminSchedulePickDateTimeAction: String get() = adminLive.adminSchedulePickDateTimeAction
    val adminScheduleClearAction: String get() = adminLive.adminScheduleClearAction
    val adminScheduleIn15m: String get() = adminLive.adminScheduleIn15m
    val adminScheduleIn1h: String get() = adminLive.adminScheduleIn1h
    val adminScheduleTomorrow9am: String get() = adminLive.adminScheduleTomorrow9am
    val signInRequiredActionTitle: String get() = adminLive.signInRequiredActionTitle
    val signInRequiredActionBody: String get() = adminLive.signInRequiredActionBody
    val signInRequiredPromoBody: String get() = adminLive.signInRequiredPromoBody

    fun localizedCompetition(shortName: String): String = when (shortName) {
        "All" -> compAll
        "La Liga" -> compLaLiga
        "Premier League" -> compPremierLeague
        "UCL" -> compChampionsLeague
        "Saudi Pro" -> compSaudiPro
        "Serie A" -> compSerieA
        "Bundesliga" -> compBundesliga
        "Ligue 1" -> compLigue1
        "Eredivisie" -> compEredivisie
        "FA Cup" -> compFaCup
        "Europa" -> compEuropa
        "Other" -> compOther
        else -> shortName
    }

    fun localizedSportFilter(sport: String): String = when (sport.lowercase()) {
        "all" -> sportAllLabel
        "football", "soccer" -> sportFootballLabel
        "basketball" -> sportBasketballLabel
        "tennis" -> sportTennisLabel
        "motorsport", "motorsports", "formula 1" -> sportMotorSportsLabel
        "combat", "mma", "ufc", "boxing" -> sportCombatLabel
        else -> sport
    }

    fun localizedPlanTitle(planKey: String, fallback: String): String = when (planKey.lowercase()) {
        "1_month", "monthly", "month_1" -> planOneMonthTitle
        "3_months", "quarter", "months_3" -> planThreeMonthsTitle
        "6_months", "half_year", "months_6" -> planSixMonthsTitle
        "1_year", "annual", "yearly", "year_1" -> planOneYearTitle
        else -> if (language == AppLanguage.EN) fallback else when {
            fallback.contains("1 Month", ignoreCase = true) -> planOneMonthTitle
            fallback.contains("3 Month", ignoreCase = true) -> planThreeMonthsTitle
            fallback.contains("6 Month", ignoreCase = true) -> planSixMonthsTitle
            fallback.contains("1 Year", ignoreCase = true) || fallback.contains("Annual", ignoreCase = true) -> planOneYearTitle
            else -> fallback
        }
    }

    fun localizedPlanBenefits(rawFeatures: List<String>): List<String> {
        val localizedDefaults = listOf(
            benefitAllMoviesShows,
            benefitLiveSportsTv,
            benefitMatchHighlights,
            benefitOfflineDownloads,
            benefitPrioritySupport
        )
        if (language == AppLanguage.EN && rawFeatures.isNotEmpty()) return rawFeatures
        if (rawFeatures.isEmpty()) return localizedDefaults
        return rawFeatures.map { feat ->
            val lower = feat.lowercase()
            when {
                "movie" in lower || "series" in lower || "anime" in lower || "catalog" in lower -> benefitAllMoviesShows
                "live" in lower || "sport" in lower || "channel" in lower || "tv" in lower -> benefitLiveSportsTv
                "highlight" in lower || "match" in lower -> benefitMatchHighlights
                "download" in lower || "offline" in lower -> benefitOfflineDownloads
                "support" in lower || "quality" in lower || "4k" in lower || "priority" in lower -> benefitPrioritySupport
                else -> feat
            }
        }.distinct()
    }

    fun localizedPaymentStatus(status: String): String = when (status.lowercase()) {
        "pending" -> statusPending
        "approved", "verified" -> statusApproved
        "rejected", "declined", "failed" -> statusRejected
        "active" -> statusActive
        "expired" -> statusExpired
        "revoked", "banned", "suspended" -> statusRevoked
        "none", "free" -> statusNone
        else -> status
    }

    fun localizedCatalogTitle(raw: String): String {
        val clean = raw.replace(Regex("kitsu", RegexOption.IGNORE_CASE), "Beyond").trim()
        val lower = clean.lowercase()
        return when {
            lower == "popular movies" -> popularMovies
            lower == "new movies" || lower == "new releases" -> newReleases
            lower == "trending series" || lower == "popular series" -> tabShows
            lower == "popular anime" -> popularAnime
            lower == "categories" -> filterCategories
            else -> clean
        }
    }
}

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.EN -> AppStrings(
        core = CoreStrings(
        language = AppLanguage.EN,
        navHome = "Home",
        navMovies = "Movies",
        navLive = "LIVE",
        navAnime = "Anime",
        navDownloads = "Downloads",
        profileTitle = "Profile",
        searchUsersHint = "Search people by name or @handle…",
        appearanceTitle = "APPEARANCE",
        themeDark = "Dark",
        themeLight = "Light",
        themeSystem = "System",
        languageTitle = "LANGUAGE",
        editProfile = "Edit Profile",
        signInWithGoogle = "Sign in with Google",
        signOut = "Sign Out",
        signInSubtitle = "Sign in with Google to customize your profile, rate & comment on titles, and sync your watchlists & tournaments.",
        tabFavorites = "Favorites",
        tabMovies = "Movies",
        tabShows = "TV Shows",
        tabAnime = "Anime",
        tabAnticipation = "Anticipation",
        tabRatings = "Ratings & Comments",
        tabTournaments = "Tournaments",
        deviceMediaTitle = "DEVICE MEDIA PLAYER",
        openDeviceMediaQueue = "Local Media Queue",
        importDeviceMedia = "Import Audio / Video Files",
        homeWidgetsTitle = "HOME SCREEN WIDGETS",
        addBeyondHomeWidget = "Add Beyond Home Widget",
        addFeaturedMovieWidget = "Add Featured Movie Widget",
        privacyPolicy = "Privacy Policy",
        copyrightPolicy = "Copyright Policy & Disclaimer",
        contactTitle = "CONTACT",
        footerCredit = "Beyond: A Native Android App Built by Spoiled Team",
        liveMatchesTab = "Matches",
        liveChannelsTab = "Live Channels",
        searchLiveChannels = "Search live channels",
        filterTitle = "Filter Channels",
        filterLiveNow = "Live Status",
        filterSports = "Sports",
        filterCategories = "Categories & Features",
        filterRegion = "Region",
        filterLanguages = "Languages",
        filterApply = "Apply",
        filterReset = "Reset",
        searchingFixtures = "Researching live & upcoming matches…",
        connectionBeyondError = "Your internet connection is beyond our capabilities. Still searching…",
        retryLabel = "Retry",
        anticipateAction = "Anticipate",
        anticipatedLabel = "Anticipating",
        remindMeAction = "Remind Me",
        reminderArmedLabel = "Reminder Set",
        rateAndReviewTitle = "Your Rating & Comment",
        saveReviewAction = "Save Review",
        playerLowCapacity = "Low Capacity",
        backLabel = "Back",
        homeSearchPlaceholder = "Search movies, shows, anime, live TV...",
        loadingCatalogs = "Loading catalogs from Beyond...",
        noCatalogFeeds = "No Catalog Feeds Loaded",
        watchNow = "Watch Now",
        detailsLabel = "Details",
        titlesCountFormat = "%d titles",
        continueWatchingTitle = "Continue Watching",
        popularMovies = "Popular Movies",
        newReleases = "New Releases",
        loadingMovies = "Loading movie collections...",
        genreAction = "Action",
        genreSciFi = "Sci-Fi",
        genreThriller = "Thriller",
        genreDrama = "Drama",
        genreComedy = "Comedy",
        animeAndMangaTitle = "Anime & Manga",
        animeCatalogTab = "Anime Catalog",
        mangaTab = "Manga",
        popularAnime = "Popular Anime",
        dramaDarkFantasy = "Drama & Dark Fantasy",
        animeAdventure = "Adventure",
        animeMovies = "Anime Movies",
        noAnimeCatalogs = "No Anime Catalogs Loaded",
        mangaSubtitleBar = "Manga • Comics • Manhwa",
        searchMangaPlaceholder = "Search manga, comics & manhwa…",
        fetchingManga = "Fetching manga, comics & manhwa…",
        mangaNewest = "Newest",
        mangaPopular = "Popular",
        playLabel = "Play",
        resumeLabel = "Resume",
        downloadLabel = "Download",
        castPrefix = "Cast",
        seasonsAndEpisodes = "SEASONS & EPISODES",
        seasonWord = "Season",
        episodeWord = "Episode",
        writeReviewPlaceholder = "Write a short thought or review…",
        similarMovies = "Similar Movies",
        similarShows = "Similar Shows",
        similarAnime = "Similar Anime",
        recommendedMovies = "Recommended Movies",
        topRatedMovies = "Top-Rated Movies",
        noDownloadsYet = "No Downloads Yet",
        noDownloadsDesc = "Download movies or seasons for offline playback, or import audio/video files from your phone above.",
        offlineReady = "Offline Ready",
        downloadingLabel = "Downloading...",
        pausedLabel = "Paused",
        failedTapResume = "Failed · Tap resume",
        phoneLabel = "Phone",
        freeSpaceLabel = "free",
        deviceAudioLabel = "Device Audio",
        deviceVideoLabel = "Device Video",
        selectedWord = "selected",
        deleteWord = "Delete",
        searchTitle = "Search",
        universalSearchPlaceholder = "Movies, anime, live TV, footballers...",
        popularAndSuggested = "POPULAR & SUGGESTED",
        resultsHeader = "RESULTS",
        playersHeader = "PLAYERS",
        profileBadge = "PROFILE",
        liveBadge = "LIVE",
        loadEarlierMatchdays = "Load Earlier Matchdays",
        todayLabel = "Today",
        yesterdayLabel = "Yesterday",
        tomorrowLabel = "Tomorrow",
        compAll = "All",
        compLaLiga = "La Liga",
        compPremierLeague = "Premier League",
        compChampionsLeague = "UCL",
        compSaudiPro = "Saudi Pro",
        compSerieA = "Serie A",
        compBundesliga = "Bundesliga",
        compLigue1 = "Ligue 1",
        compEuropa = "Europa",
        compOther = "Other",
        beyondMembershipTitle = "BEYOND MEMBERSHIP",
        beyondPremiumActive = "BEYOND PREMIUM ACTIVE",
        controlCentreTitle = "Beyond Control Centre",
        manageBillingTitle = "Manage Subscription & Billing",
        upgradeToPremiumTitle = "Upgrade to Beyond Premium",
        upgradeToPremiumSub = "Unlock all movies, series, anime, live TV & offline downloads",
        redeemSingleUseCodeTitle = "Redeem Single-Use Code",
        redeemSingleUseCodeSub = "Activate Premium with a single-use gift or promo code",
        inviteFriendsGiftTitle = "Invite Friends & Earn Rewards",
        inviteFriendsGiftSub = "Share your invite code with friends",
        notificationsAlertsTitle = "Notifications & Match Alerts",
        tvRemoteAudioSection = "TV REMOTE & BLUETOOTH AUDIO",
        tvRemoteTitle = "TV Remote",
        tvRemoteSub = "Scan TV QR code to control Beyond TV with cursor & 2-finger scroll",
        bluetoothAudioTitle = "Bluetooth & Dual Audio",
        bluetoothAudioSub = "Connect wireless earbuds & manage TV Bluetooth audio",
        pairPhoneQrTitle = "Pair Phone Remote (QR)",
        pairPhoneQrSub = "Show pairing QR code & manage authorized phones",
        profileCollectionsTitle = "PROFILE COLLECTIONS"
        ),
        billing = BillingAndProfileStrings(
        paywallTitle = "Beyond Premium Required",
        paywallPlaybackBody = "This title requires an active Beyond Premium subscription. Subscribe or redeem a single-use code to start watching.",
        paywallLiveBody = "This live channel requires an active Beyond Premium subscription unless unlocked by the administrator.",
        paywallDownloadBody = "Offline downloads require an active Beyond Premium subscription.",
        subscribeUpgradeAction = "Subscribe / Upgrade",
        redeemCodeAction = "Redeem Code",
        closeAction = "Close",
        detectedRegionLabel = "Detected Region",
        choosePlanAction = "Choose",
        checkoutTitle = "Checkout",
        paymentProofReferenceLabel = "Payment Proof Reference",
        changePlanAction = "Change Plan",
        submitAndWhatsAppAction = "Confirm & Open WhatsApp",
        notificationSettingsTitle = "Notifications & Alerts",
        masterPushTitle = "Master Push Control",
        moviesShowsSectionTitle = "Movies & TV Shows",
        footballAlertsSectionTitle = "Football Alerts",
        matchKickoffRemindersTitle = "Match Kickoff Reminders",
        morningMatchScheduleTitle = "Morning Match Schedule",
        lineupAlertsTitle = "Lineup Alerts",
        highlightsAlertsTitle = "Match Highlights Alerts",
        quietHoursTitle = "Quiet Hours",
        newMoviesAlertTitle = "New Movies Added",
        newTvShowsAlertTitle = "New TV Shows & Episodes",
        personalizedRecsTitle = "Personalized Picks",
        subscriptionHeaderTitle = "Beyond Premium",
        plansAndPayTab = "Plans & Pay",
        referralsTab = "Referrals",
        signInNeededTitle = "Google Sign-In Needed",
        signInToSubscribeMsg = "Sign in with Google on Profile first so your subscription and single-use codes attach safely to your account.",
        regionDetectedBadge = "Auto-detected from device region",
        swipePlansHint = "Swipe left or right to compare plans & benefits",
        includedInPlanTitle = "WHAT YOU GET",
        benefitAllMoviesShows = "All movies, series & anime unlocked",
        benefitLiveSportsTv = "All live football & TV channels",
        benefitMatchHighlights = "Verified match highlights in-app",
        benefitOfflineDownloads = "Offline downloads & local playback",
        benefitPrioritySupport = "Full HD quality & priority support",
        savePrefix = "Save",
        choosePlanPrefix = "Choose",
        selectedPlanPrefix = "Selected",
        payViaMauritanianBankTitle = "Pay via Mauritanian Bank Transfer",
        payViaInternationalCardTitle = "Pay with Debit / Credit Card",
        paymentInstructionsPrefix = "Transfer the exact amount to the number below and confirm via WhatsApp or upload a receipt screenshot.",
        mauritanianBankDefaultInstructions = "Copy the receiver number below, send the exact amount using your bank app, and attach your receipt or transaction ID.",
        selectBankMethodLabel = "Select Banking App",
        receiverNumberBoxLabel = "Receiver Number (Tap to Copy)",
        copyNumberAction = "Copy Number",
        numberCopiedToast = "Number copied",
        activateMyAccountLabel = "Activate my signed-in account directly",
        sendSingleUseCodeLabel = "Request a single-use activation code instead",
        senderPhoneLabel = "Your Sender Phone Number",
        txIdLabel = "Transaction ID (optional)",
        attachScreenshotLabel = "Attach Payment Screenshot",
        changeScreenshotLabel = "Change Screenshot Attached",
        sendWhatsappDirectLabel = "Send Proof Directly via WhatsApp",
        bankLogoAltSuffix = "logo",
        bankAppOpeningMsg = "Opening %s...",
        myPaymentSubmissionsLabel = "My Payment Submissions",
        cardPayDesc = "Pay securely in USD via Stripe for instant activation.",
        cardPayButtonLabel = "Pay with Card",
        cardPayUnavailableMsg = "International card checkout is not configured yet for this app.",
        promoCodeTabDesc = "Enter a single-use gift, reward, or promo code to unlock Beyond Premium immediately.",
        promoCodeInputLabel = "Single-Use Activation Code",
        promoCodeSingleUseHint = "Each code works once only on one account.",
        redeemNowAction = "Redeem Code Now",
        planOneMonthTitle = "1 Month Premium",
        planThreeMonthsTitle = "3 Months Premium",
        planSixMonthsTitle = "6 Months Premium",
        planOneYearTitle = "1 Year Premium",
        daysCountFormat = "%d days",
        inviteEarnTitle = "Invite Friends & Earn Free Days",
        yourInviteCodeLabel = "YOUR INVITE CODE",
        shareInviteAction = "Share Invite",
        totalReferralsLabel = "Invites",
        qualifiedReferralsLabel = "Qualified",
        rewardDaysEarnedLabel = "Days Won",
        rewardTiersTitle = "Reward Tiers & Gifts",
        friendsNeededFormat = "%d Friends",
        daysRewardFormat = "+%d Days Free",
        nextMilestoneFormat = "%d more friend(s) to unlock +%d free days",
        referralRulesTitle = "How Invites Work",
        referralRule1 = "Share your invite code with friends before they subscribe.",
        referralRule2 = "When your friend joins or subscribes, it counts toward your next reward tier.",
        referralRule3 = "Bonus Premium days are added automatically once a tier is reached.",
        applyFriendReferralTitle = "Have a Friend's Referral Code?",
        enterReferralCodeHint = "Enter referral code",
        applyCodeAction = "Apply Code",
        referralAppliedBadge = "Referral Applied",
        referralActivityTitle = "Your Referral Activity",
        noReferralsYetMsg = "No invited friends yet. Share your code above to start earning free Premium days!",
        referralFriendLabel = "Invited Friend",
        referralRewardedMsg = "Reward added",
        referralQualifiedMsg = "Qualified",
        referralPendingMsg = "Pending activation",
        statusPending = "Pending",
        statusApproved = "Approved",
        statusRejected = "Rejected",
        statusActive = "Active",
        statusExpired = "Expired",
        statusRevoked = "Revoked",
        statusNone = "Free",
        homeWidgetSub = "Pin live matches, continue watching & downloads directly to your home screen",
        featuredMovieWidgetSub = "Rotating movie banner & Watch Now launcher on your home screen",
        widgetToastHomeFallback = "Long-press your home screen -> Widgets -> Beyond Home",
        widgetToastMovieFallback = "Long-press your home screen -> Widgets -> Beyond Featured Movie",
        contactWhatsApp = "WhatsApp: +222 26749039",
        contactSnapchat = "Snapchat: myself15_10",
        contactInstagram = "Instagram: ahmedsalem_cam10",
        privacyPolicySub = "View data & privacy notice",
        copyrightPolicySub = "Attribution, trailers & disclaimer",
        privacyPolicyDialogBody = "Beyond respects your privacy. Watch history, favorites, ratings, and preferences stay securely linked to your account or local device. Live TV links come from public catalogs configured by you, and you can delete local data anytime.",
        copyrightPolicyDialogBody = "Beyond uses public metadata catalogs and user-configured sources for informational purposes only. Beyond does not host or store third-party video streams on its servers. Rights remain with their respective owners.",
        searchingUsersMsg = "Searching users...",
        noUsersFoundMsg = "No matching profiles found.",
        libraryEmptyFormat = "No %s saved yet.",
        editProfileDialogTitle = "Edit Profile",
        displayNameLabel = "Display Name",
        handleLabel = "Username (@handle)",
        bioLabel = "Bio",
        saveAction = "Save",
        cancelAction = "Cancel",
        signInPhoneQrAction = "Sign in with Phone QR",
        memberFallbackName = "Beyond Member",
        adminDashboardSub = "Manage users, plans, Bankily receipts, codes & notifications",
        activePlanUntilFormat = "Active until %s",
        redeemGiftCodeTitle = "Redeem Single-Use Code",
        maintenanceTitle = "Maintenance Mode",
        maintenanceDefaultMsg = "Beyond is undergoing quick scheduled maintenance. Please check back in a few moments.",
        checkAgainAction = "Check Again",
        ownerAdminSignInAction = "Owner / Admin Sign-In",
        accountSuspendedTitle = "Account Suspended",
        accountSuspendedDefaultMsg = "Your access to Beyond has been suspended by an administrator.",
        updateAvailableTitle = "Update Available",
        updateRequiredBanner = "This update is required to continue using Beyond.",
        updateNowAction = "Update Now",
        laterAction = "Later",
        dismissAction = "Dismiss",
        syncedWithAccountSub = "Synced to your Google account across devices",
        signInToSyncAlertsSub = "Sign in on Profile to sync alert rules across devices",
        masterPushSub = "Pause or resume all Beyond push notifications",
        newMoviesAlertSub = "Get notified when trending movies are added",
        newTvShowsAlertSub = "Alerts for new series & episode releases",
        personalizedRecsSub = "Handpicked films and anime based on your favorites",
        kickoffBeforeFormat = "Notify %d min before kickoff",
        morningAtFormat = "Daily digest at %02d:00",
        lineupAlertsSub = "Starting XI announced before kickoff",
        highlightsAlertsSub = "Notify when official match highlights are ready",
        liveGoalsCardsTitle = "Live Goals & Red Cards",
        liveGoalsCardsSub = "Instant alerts for goals and key live events",
        halftimeFulltimeTitle = "Halftime & Full-Time Scores",
        halftimeFulltimeSub = "Score updates at halftime and final whistle",
        quietHoursSub = "Silence push notifications overnight (%02d:00 - %02d:00)",
        maxAlertsPerDayFormat = "Max daily alerts: %d",
        followedItemsTitle = "Followed Teams & Matches",
        followedEmptyHint = "Tap Follow on any club, league, match, or movie to receive targeted alerts.",
        recentNotificationsTitle = "Recent Notifications",
        unfollowAction = "Unfollow"
        ),
        adminLive = AdminAndLiveStrings(
        adminTabOverview = "Overview",
        adminTabUsers = "Users",
        adminTabSubscriptions = "Subscriptions",
        adminTabPlans = "Plans",
        adminTabPayments = "Payments",
        adminTabReferrals = "Referrals",
        adminTabCodes = "Codes",
        adminTabPaywall = "Paywall & Free",
        adminTabAddons = "Add-ons",
        adminTabAlerts = "Notifications",
        adminTabConfig = "Config",
        adminTabVersions = "Versions",
        adminTabRoles = "Roles",
        adminTabLogs = "Audit Logs",
        adminNoAccessMsg = "Owner or Admin permissions are required to open the Control Centre.",
        adminSetupDiagnosticsTitle = "Backend Diagnostics",
        adminTotalUsersLabel = "Total Users",
        adminActiveSubsLabel = "Active Subs",
        adminPendingPaymentsLabel = "Pending Receipts",
        adminApprovedMruLabel = "Approved MRU",
        adminRefreshAction = "Refresh",
        adminSearchUsersHint = "Search name, email or @handle...",
        adminGrantDaysHint = "Days",
        adminGrantAction = "Grant",
        adminRevokeAction = "Revoke",
        adminBanAction = "Ban",
        adminUnbanAction = "Unban",
        adminPlanNameLabel = "Plan Title",
        adminPriceLabel = "Price",
        adminSavePlanAction = "Save Plan",
        adminBankMethodsTitle = "Mauritanian Banks & Logos",
        adminUploadLogoAction = "Upload Logo",
        adminAutoSavedHint = "Logo uploads save to Supabase immediately",
        adminPaymentReceiverLabel = "Receiver Phone Number",
        adminSavePaymentSettingsAction = "Save Payment Settings",
        adminPendingSubmissionsTitle = "Pending & Recent Bank Transfers",
        adminApproveAction = "Approve",
        adminRejectAction = "Reject",
        adminCreateCodeTitle = "Create Single-Use Promo Code",
        adminGenerateSingleUseCode = "Generate Single-Use Code",
        adminCodeSingleUseNotice = "Single-use only: valid for 1 account and automatically locked once redeemed or revoked.",
        adminUsedLabel = "Used",
        adminRevokedLabel = "Revoked",
        adminAvailableLabel = "Available",
        adminGlobalPaywallToggle = "Require Beyond Premium Globally",
        adminFreeOverridesTitle = "Free Content Overrides",
        adminFreeOverrideHint = "Movie, Series or Channel ID",
        adminAddOverrideAction = "Allow Free",
        adminBroadcastTitle = "Notification Title",
        adminBroadcastBody = "Message Body",
        adminSendNotificationAction = "Send Notification",
        adminMaintenanceModeLabel = "Maintenance Mode",
        adminSaveConfigAction = "Save Config",
        adminSaveVersionAction = "Save Version",
        adminGrantRoleAction = "Grant Role",
        adminNoLogsMsg = "No audit log entries recorded yet.",
        todayJumpDownLabel = "Today ↓",
        todayJumpUpLabel = "Today ↑",
        twoDaysAgoLabel = "2 Days Ago",
        threeDaysAgoLabel = "3 Days Ago",
        delayedLabel = "Delayed",
        fullTimeLabel = "Full Time",
        recommendedBadge = "Recommended",
        watchChannelAction = "Watch",
        matchingLiveChannelsHeader = "Matching Live Channels",
        loadMoreChannelsAction = "Load More Channels",
        noMatchingChannelsMsg = "No live channels match your search or filters.",
        clearSearchAction = "Clear Search",
        syncingLiveChannelsTitle = "Loading live TV channels...",
        liveNowFilterOption = "Live Now Only",
        matchTabTitle = "Match",
        watchAndNotesTabTitle = "Watch & Notes",
        subPillDetails = "Details",
        subPillLineups = "Lineups",
        subPillStats = "Stats",
        subPillStandings = "Standings",
        matchHighlightsTitle = "Match Highlights",
        watchHighlightsAction = "Watch Highlights",
        highlightUnavailableTitle = "Highlight Clip Unavailable",
        highlightLoadingMsg = "Loading highlight video...",
        highlightClipsTab = "Match Clips",
        highlightCommentsTab = "Comments",
        highlightCommentsHint = "Share your reaction to this highlight...",
        highlightSendCommentAction = "Post",
        highlightNoCommentsYet = "Be the first to comment on this highlight.",
        highlightWhoWillWinTitle = "Who will win?",
        highlightDrawOption = "Draw",
        highlightShowAllMatchesAction = "Show All Matches",
        loadingMatchesLabel = "Loading matches...",
        viewAllAction = "View All",
        sportAllLabel = "All Sports",
        sportFootballLabel = "Football",
        sportBasketballLabel = "Basketball",
        sportTennisLabel = "Tennis",
        sportMotorSportsLabel = "Motorsports",
        sportCombatLabel = "Combat Sports",
        masterLockTitle = "Master App Lock",
        masterLockLockedDesc = "ON: Subscription is required across the entire app (except free exceptions below).",
        masterLockFreeDesc = "OFF: Entire app is 100% FREE — zero subscribe or upgrade prompts anywhere.",
        masterLockLockedBadge = "LOCKED (PREMIUM REQUIRED)",
        masterLockFreeBadge = "ENTIRE APP FREE",
        discoverableInSearchLabel = "Discoverable in User Search",
        changePhotoAction = "Change Photo",
        ownerRoleLabel = "OWNER",
        adminFreeSectionsLabel = "FREE SECTIONS (NO SUBSCRIPTION NEEDED)",
        adminFreeMoviesLabel = "Free Movies / Series (comma-separated titles or IDs)",
        adminFreeChannelsLabel = "Free Live Channels (comma-separated names or IDs)",
        adminSavePaywallRulesAction = "Save Lock & Free Rules",
        adminAddonsManagerTitle = "ADMIN ADD-ONS MANAGER",
        adminSyncAddonsAction = "Sync Add-ons to All Users",
        adminFeatureTiersTitle = "FEATURE ACCESS TIERS",
        adminManageAllAction = "Manage All",
        adminConfirmedUsdLabel = "Confirmed USD",
        adminRedemptionsLabel = "Redemptions",
        adminActive7dLabel = "Active 7d",
        adminFreeExpiredLabel = "Free / Expired",
        adminSuspendedLabel = "Suspended",
        adminReferralsQualLabel = "Referrals (Qual)",
        adminPushesDeliveredLabel = "Pushes Delivered",
        adminActiveBannersLabel = "Active Banners",
        adminRevenueSectionTitle = "REVENUE (CONFIRMED VS PENDING)",
        adminUsersSectionTitle = "USERS & SUBSCRIPTIONS",
        adminSystemSectionTitle = "ENGAGEMENT & SYSTEM",
        adminFindAction = "Find",
        adminPremiumOnlyToggle = "Premium only",
        adminScheduleAction = "Schedule",
        adminRetryConnectionAction = "Retry Supabase Connection",
        adminBackendConnectionNeededTitle = "Supabase Backend Connection Needed",
        compEredivisie = "Eredivisie",
        compFaCup = "FA Cup",
        starredLeaguesTitle = "STARRED LEAGUES (LOADED ON LIVE FEED)",
        starredTeamsTitle = "STARRED TEAMS & CLUB ALERTS",
        addTeamStarHint = "Add club to star (e.g. Real Madrid, Al Hilal)…",
        noStarredTeamsHint = "Star clubs above to follow their matches & receive live alerts.",
        referralInviteHeadline = "Invite friends.\nGet rewarded.",
        referralStep1Title = "Share your invite",
        referralStep1Sub = "Send your personal invite code to a friend.",
        referralStep2Title = "Friend joins",
        referralStep2Sub = "They sign up and activate a Premium plan.",
        referralStep3Title = "You unlock rewards",
        referralStep3Sub = "Free Premium days are added automatically.",
        viewRewardsAction = "View Rewards",
        rewardsBadgeLabel = "Rewards",
        inviteFriendsAction = "Invite Friends",
        pinAction = "Pin",
        widgetsGallerySub = "12 interactive widgets across 2x1, 4x1, 2x2, 4x2 & 4x4 sizes",
        widgetPinnedFallbackFormat = "Long-press home screen -> Widgets -> %s",
        adminSchedulePickDateTimeAction = "Pick Date & Time",
        adminScheduleClearAction = "Clear",
        adminScheduleIn15m = "+15m",
        adminScheduleIn1h = "+1h",
        adminScheduleTomorrow9am = "09:00",
        signInRequiredActionTitle = "Sign In Required",
        signInRequiredActionBody = "Please sign in with Google before watching content, redeeming codes, using referrals, or subscribing.",
        signInRequiredPromoBody = "Sign in with Google first to redeem codes, subscribe, or share referrals."
    ))

    AppLanguage.AR -> AppStrings(
        core = CoreStrings(
        language = AppLanguage.AR,
        navHome = "الرئيسية",
        navMovies = "أفلام",
        navLive = "مباشر",
        navAnime = "أنمي",
        navDownloads = "التنزيلات",
        profileTitle = "الملف الشخصي",
        searchUsersHint = "ابحث عن مستخدم بالاسم أو المعرّف…",
        appearanceTitle = "المظهر",
        themeDark = "داكن",
        themeLight = "فاتح",
        themeSystem = "النظام",
        languageTitle = "اللغة",
        editProfile = "تعديل الملف",
        signInWithGoogle = "تسجيل الدخول عبر Google",
        signOut = "تسجيل الخروج",
        signInSubtitle = "سجّل الدخول بحساب Google لتخصيص ملفك الشخصي وتقييم الأعمال ومزامنة قوائمك وبطولاتك المفضلة.",
        tabFavorites = "المفضلة",
        tabMovies = "الأفلام",
        tabShows = "المسلسلات",
        tabAnime = "الأنمي",
        tabAnticipation = "المنتظَرة",
        tabRatings = "التقييمات والتعليقات",
        tabTournaments = "البطولات",
        deviceMediaTitle = "مشغّل ملفات الجهاز",
        openDeviceMediaQueue = "قائمة الوسائط المحلية",
        importDeviceMedia = "استيراد ملفات فيديو أو صوت",
        homeWidgetsTitle = "أدوات الشاشة الرئيسية",
        addBeyondHomeWidget = "إضافة أداة Beyond الرئيسية",
        addFeaturedMovieWidget = "إضافة أداة الفيلم المميز",
        privacyPolicy = "سياسة الخصوصية",
        copyrightPolicy = "سياسة حقوق النشر وإخلاء المسؤولية",
        contactTitle = "التواصل",
        footerCredit = "Beyond: A Native Android App Built by Spoiled Team",
        liveMatchesTab = "المباريات",
        liveChannelsTab = "القنوات المباشرة",
        searchLiveChannels = "ابحث في القنوات والمباريات",
        filterTitle = "تصفية القنوات",
        filterLiveNow = "البث المباشر الآن",
        filterSports = "الرياضة",
        filterCategories = "التصنيفات والميزات",
        filterRegion = "المنطقة",
        filterLanguages = "اللغات",
        filterApply = "تطبيق",
        filterReset = "إعادة ضبط",
        searchingFixtures = "جاري البحث عن المباريات المباشرة والقادمة…",
        connectionBeyondError = "اتصال الإنترنت لديك ضعيف حالياً. نواصل البحث…",
        retryLabel = "إعادة المحاولة",
        anticipateAction = "ترقّب",
        anticipatedLabel = "قيد الترقّب",
        remindMeAction = "ذكّرني",
        reminderArmedLabel = "تم ضبط التذكير",
        rateAndReviewTitle = "تقييمك وتعليقك",
        saveReviewAction = "حفظ المراجعة",
        playerLowCapacity = "Low Capacity",
        backLabel = "رجوع",
        homeSearchPlaceholder = "ابحث عن الأفلام والمسلسلات والأنمي والبث المباشر…",
        loadingCatalogs = "جاري تحميل القوائم في Beyond…",
        noCatalogFeeds = "لا توجد قوائم محمّلة",
        watchNow = "شاهد الآن",
        detailsLabel = "التفاصيل",
        titlesCountFormat = "%d عمل",
        continueWatchingTitle = "متابعة المشاهدة",
        popularMovies = "أفلام شائعة",
        newReleases = "أحدث الإصدارات",
        loadingMovies = "جاري تحميل مكتبة الأفلام…",
        genreAction = "أكشن",
        genreSciFi = "خيال علمي",
        genreThriller = "إثارة وتشويق",
        genreDrama = "دراما",
        genreComedy = "كوميديا",
        animeAndMangaTitle = "الأنمي والمانجا",
        animeCatalogTab = "قائمة الأنمي",
        mangaTab = "مانجا",
        popularAnime = "أنمي شائع",
        dramaDarkFantasy = "دراما وفانتازيا مظلمة",
        animeAdventure = "مغامرات",
        animeMovies = "أفلام أنمي",
        noAnimeCatalogs = "لا توجد قوائم أنمي محمّلة",
        mangaSubtitleBar = "مانجا • كوميكس • مانهوا",
        searchMangaPlaceholder = "ابحث في المانجا والكوميكس والمانهوا…",
        fetchingManga = "جاري تحميل المانجا والكوميكس…",
        mangaNewest = "الأحدث",
        mangaPopular = "الأكثر شعبية",
        playLabel = "تشغيل",
        resumeLabel = "استئناف",
        downloadLabel = "تنزيل",
        castPrefix = "طاقم التمثيل",
        seasonsAndEpisodes = "المواسم والحلقات",
        seasonWord = "الموسم",
        episodeWord = "الحلقة",
        writeReviewPlaceholder = "اكتب رأيك أو مراجعتك هنا…",
        similarMovies = "أفلام مشابهة",
        similarShows = "مسلسلات مشابهة",
        similarAnime = "أنمي مشابه",
        recommendedMovies = "أفلام مقترحة",
        topRatedMovies = "الأعلى تقييماً",
        noDownloadsYet = "لا توجد تنزيلات بعد",
        noDownloadsDesc = "نزّل الأفلام أو الحلقات للمشاهدة دون إنترنت، أو استورد ملفات الصوت والفيديو من جهازك بالأعلى.",
        offlineReady = "جاهز دون إنترنت",
        downloadingLabel = "جاري التنزيل…",
        pausedLabel = "متوقف مؤقتاً",
        failedTapResume = "فشل التنزيل · اضغط للاستئناف",
        phoneLabel = "الهاتف",
        freeSpaceLabel = "متاح",
        deviceAudioLabel = "صوت الجهاز",
        deviceVideoLabel = "فيديو الجهاز",
        selectedWord = "محدد",
        deleteWord = "حذف",
        searchTitle = "بحث",
        universalSearchPlaceholder = "أفلام، أنمي، قنوات مباشرة، لاعبون…",
        popularAndSuggested = "الأكثر طلباً والمقترح",
        resultsHeader = "النتائج",
        playersHeader = "اللاعبون",
        profileBadge = "الملف",
        liveBadge = "مباشر",
        loadEarlierMatchdays = "تحميل أيام سابقة",
        todayLabel = "اليوم",
        yesterdayLabel = "أمس",
        tomorrowLabel = "غداً",
        compAll = "الكل",
        compLaLiga = "الدوري الإسباني",
        compPremierLeague = "الدوري الإنجليزي",
        compChampionsLeague = "دوري الأبطال",
        compSaudiPro = "دوري روشن",
        compSerieA = "الدوري الإيطالي",
        compBundesliga = "الدوري الألماني",
        compLigue1 = "الدوري الفرنسي",
        compEuropa = "الدوري الأوروبي",
        compOther = "بطولات أخرى",
        beyondMembershipTitle = "عضوية BEYOND",
        beyondPremiumActive = "اشتراك BEYOND PREMIUM مفعّل",
        controlCentreTitle = "لوحة تحكم Beyond",
        manageBillingTitle = "إدارة الاشتراك والفوترة",
        upgradeToPremiumTitle = "الترقية إلى Beyond Premium",
        upgradeToPremiumSub = "افتح جميع الأفلام والمسلسلات والأنمي والقنوات المباشرة والتنزيل",
        redeemSingleUseCodeTitle = "استخدام كود التفعيل",
        redeemSingleUseCodeSub = "تفعيل الاشتراك بكود صالح لمرة واحدة",
        inviteFriendsGiftTitle = "دعوة الأصدقاء والهدايا",
        inviteFriendsGiftSub = "شارك كود الدعوة الخاص بك مع أصدقائك",
        notificationsAlertsTitle = "الإشعارات وتنبيهات المباريات",
        tvRemoteAudioSection = "جهاز التحكم وصوت البلوتوث",
        tvRemoteTitle = "جهاز تحكم التلفاز",
        tvRemoteSub = "امسح رمز QR للتحكم بالتلفاز بالمؤشر والتمرير بإصبعين",
        bluetoothAudioTitle = "البلوتوث والصوت اللاسلكي",
        bluetoothAudioSub = "توصيل السماعات وإدارة صوت البلوتوث للتلفاز",
        pairPhoneQrTitle = "ربط الهاتف عبر QR",
        pairPhoneQrSub = "عرض رمز الاقتران وإدارة الهواتف المرتبطة",
        profileCollectionsTitle = "مكتبتك الشخصية"
        ),
        billing = BillingAndProfileStrings(
        paywallTitle = "يلزم اشتراك Beyond Premium",
        paywallPlaybackBody = "هذا المحتوى يتطلب اشتراك Beyond Premium فعّال. اشترك الآن أو فعّل كود اشتراك للمشاهدة.",
        paywallLiveBody = "هذه القناة المباشرة تتطلب اشتراك Beyond Premium فعّال ما لم يفتحها المسؤول مجاناً.",
        paywallDownloadBody = "ميزة التنزيل للمشاهدة دون إنترنت تتطلب اشتراك Beyond Premium.",
        subscribeUpgradeAction = "اشتراك / ترقية",
        redeemCodeAction = "استخدام كود",
        closeAction = "إغلاق",
        detectedRegionLabel = "المنطقة المكتشفة تلقائياً",
        choosePlanAction = "اختيار",
        checkoutTitle = "إتمام الدفع",
        paymentProofReferenceLabel = "مرجع إثبات الدفع",
        changePlanAction = "تغيير الخطة",
        submitAndWhatsAppAction = "تأكيد وإرسال عبر واتساب",
        notificationSettingsTitle = "الإشعارات والتنبيهات",
        masterPushTitle = "التحكم الرئيسي بالإشعارات",
        moviesShowsSectionTitle = "الأفلام والمسلسلات",
        footballAlertsSectionTitle = "تنبيهات كرة القدم",
        matchKickoffRemindersTitle = "تذكير قبل انطلاق المباراة",
        morningMatchScheduleTitle = "جدول مباريات الصباح",
        lineupAlertsTitle = "إشعارات التشكيلات الرسمية",
        highlightsAlertsTitle = "تنبيهات ملخصات المباريات",
        quietHoursTitle = "ساعات الهدوء",
        newMoviesAlertTitle = "أفلام جديدة مضافة",
        newTvShowsAlertTitle = "مسلسلات وحلقات جديدة",
        personalizedRecsTitle = "ترشيحات مخصصة لك",
        subscriptionHeaderTitle = "عضوية Beyond Premium",
        plansAndPayTab = "الخطط والدفع",
        referralsTab = "دعوة الأصدقاء",
        signInNeededTitle = "يرجى تسجيل الدخول بحساب Google",
        signInToSubscribeMsg = "سجّل الدخول بحساب Google من صفحة الملف الشخصي أولاً لربط اشتراكك وأكواد التفعيل بحسابك بأمان.",
        regionDetectedBadge = "تم الكشف تلقائياً من موقعك",
        swipePlansHint = "اسحب يميناً أو يساراً لمقارنة الخطط والمزايا",
        includedInPlanTitle = "المزايا المشمولة في الخطة",
        benefitAllMoviesShows = "فتح جميع الأفلام والمسلسلات والأنمي",
        benefitLiveSportsTv = "جميع القنوات الرياضية والبث المباشر",
        benefitMatchHighlights = "ملخصات المباريات الرسمية داخل التطبيق",
        benefitOfflineDownloads = "التنزيل والمشاهدة دون إنترنت",
        benefitPrioritySupport = "جودة عالية Full HD وأولوية في الدعم",
        savePrefix = "وفّر",
        choosePlanPrefix = "اختيار",
        selectedPlanPrefix = "تم اختيار",
        payViaMauritanianBankTitle = "الدفع عبر البنوك الموريتانية",
        payViaInternationalCardTitle = "الدفع عبر البطاقة البنكية",
        paymentInstructionsPrefix = "حوّل المبلغ الدقيق إلى الرقم أدناه ثم أرسل الإثبات مباشرة أو أرفق لقطة شاشة التحويل.",
        mauritanianBankDefaultInstructions = "انسخ الرقم أدناه، أرسل المبلغ المحدد من تطبيقك البنكي، ثم أرفق صورة الإيصال أو رقم العملية.",
        selectBankMethodLabel = "اختر التطبيق البنكي",
        receiverNumberBoxLabel = "رقم التحويل (اضغط للنسخ)",
        copyNumberAction = "نسخ الرقم",
        numberCopiedToast = "تم نسخ الرقم",
        activateMyAccountLabel = "تفعيل حسابي المسجّل مباشرة",
        sendSingleUseCodeLabel = "إرسال كود تفعيل صالح لمرة واحدة بدلاً من ذلك",
        senderPhoneLabel = "رقم هاتفك المرسِل",
        txIdLabel = "رقم العملية (اختياري)",
        attachScreenshotLabel = "إرفاق صورة إثبات الدفع",
        changeScreenshotLabel = "تغيير صورة الإيصال",
        sendWhatsappDirectLabel = "إرسال الإثبات مباشرة عبر واتساب",
        bankLogoAltSuffix = "شعار",
        bankAppOpeningMsg = "جاري فتح %s...",
        myPaymentSubmissionsLabel = "طلبات الدفع السابقة",
        cardPayDesc = "دفع آمن بالدولار عبر البطاقة لتفعيل فوري للاشتراك.",
        cardPayButtonLabel = "الدفع بالبطاقة",
        cardPayUnavailableMsg = "الدفع بالبطاقة الدولية غير مفعّل حالياً في التطبيق.",
        promoCodeTabDesc = "أدخل كود هدية أو تفعيل صالح لمرة واحدة لفتح Beyond Premium فوراً.",
        promoCodeInputLabel = "كود التفعيل (لمرة واحدة)",
        promoCodeSingleUseHint = "كل كود يعمل مرة واحدة فقط وعلى حساب واحد.",
        redeemNowAction = "تفعيل الكود الآن",
        planOneMonthTitle = "اشتراك شهر واحد Premium",
        planThreeMonthsTitle = "اشتراك 3 أشهر Premium",
        planSixMonthsTitle = "اشتراك 6 أشهر Premium",
        planOneYearTitle = "اشتراك سنة كاملة Premium",
        daysCountFormat = "%d يوم",
        inviteEarnTitle = "ادعُ أصدقاءك واحصل على أيام مجانية",
        yourInviteCodeLabel = "كود الدعوة الخاص بك",
        shareInviteAction = "مشاركة الدعوة",
        totalReferralsLabel = "الدعوات",
        qualifiedReferralsLabel = "المؤهلون",
        rewardDaysEarnedLabel = "الأيام المكتسبة",
        rewardTiersTitle = "مستويات المكافآت والهدايا",
        friendsNeededFormat = "%d أصدقاء",
        daysRewardFormat = "+%d أيام مجانية",
        nextMilestoneFormat = "تبقّى %d صديق للحصول على +%d أيام مجانية",
        referralRulesTitle = "قواعد برنامج الدعوات",
        referralRule1 = "شارك كود الدعوة الخاص بك مع أصدقائك قبل اشتراكهم.",
        referralRule2 = "عند انضمام صديقك وتفعيل حسابه تُحتسب الدعوة تلقائياً.",
        referralRule3 = "تُضاف أيام الاشتراك المجانية لحسابك تلقائياً عند بلوغ كل مستوى.",
        applyFriendReferralTitle = "هل لديك كود دعوة من صديق؟",
        enterReferralCodeHint = "أدخل كود الدعوة هنا",
        applyCodeAction = "تطبيق الكود",
        referralAppliedBadge = "تم تفعيل كود الدعوة",
        referralActivityTitle = "سجل الدعوات والمكافآت",
        noReferralsYetMsg = "لا توجد دعوات بعد. شارك كودك أعلاه وابدأ بربح أيام مجانية!",
        referralFriendLabel = "صديق مدعو",
        referralRewardedMsg = "تمت إضافة المكافأة",
        referralQualifiedMsg = "مؤهل",
        referralPendingMsg = "بانتظار التفعيل",
        statusPending = "قيد المراجعة",
        statusApproved = "مقبول",
        statusRejected = "مرفوض",
        statusActive = "مفعّل",
        statusExpired = "منتهي",
        statusRevoked = "ملغى",
        statusNone = "مجاني",
        homeWidgetSub = "ثبّت المباريات المباشرة ومتابعة المشاهدة والتنزيلات على شاشتك الرئيسية",
        featuredMovieWidgetSub = "واجهة أفلام متجددة وزر شاهد الآن على الشاشة الرئيسية",
        widgetToastHomeFallback = "اضغط مطولاً على الشاشة الرئيسية -> الأدوات المصغرة -> أداة Beyond الرئيسية",
        widgetToastMovieFallback = "اضغط مطولاً على الشاشة الرئيسية -> الأدوات المصغرة -> أداة الفيلم المميز",
        contactWhatsApp = "واتساب: ‎+222 26749039",
        contactSnapchat = "سناب شات: myself15_10",
        contactInstagram = "إنستغرام: ahmedsalem_cam10",
        privacyPolicySub = "عرض سياسة الخصوصية وحماية البيانات",
        copyrightPolicySub = "حقوق النشر والمصادر وإخلاء المسؤولية",
        privacyPolicyDialogBody = "يحترم Beyond خصوصيتك بالكامل. تبقى قوائم المفضلة وسجل المشاهدة والتقييمات مرتبطة بحسابك أو بجهازك فقط. روابط القنوات المباشرة تعتمد على المصادر التي تضيفها ويمكنك حذف بياناتك المحلية في أي وقت.",
        copyrightPolicyDialogBody = "يستخدم Beyond فهارس بيانات وصفية عامة ومصادر مضافة لأغراض العرض فقط، ولا يستضيف أو يخزّن أي بث فيديو على خوادمه. جميع الحقوق محفوظة لأصحابها الأصليين.",
        searchingUsersMsg = "جاري البحث عن المستخدمين...",
        noUsersFoundMsg = "لم يتم العثور على مستخدمين مطابقين.",
        libraryEmptyFormat = "لا توجد عناصر في %s بعد.",
        editProfileDialogTitle = "تعديل الملف الشخصي",
        displayNameLabel = "الاسم الظاهر",
        handleLabel = "اسم المستخدم (@)",
        bioLabel = "النبذة الشخصية",
        saveAction = "حفظ",
        cancelAction = "إلغاء",
        signInPhoneQrAction = "تسجيل الدخول برمز QR للهاتف",
        memberFallbackName = "عضو Beyond",
        adminDashboardSub = "إدارة المستخدمين والخطط وإيصالات بنكيلي والأكواد والإشعارات",
        activePlanUntilFormat = "مفعّل حتى %s",
        redeemGiftCodeTitle = "استخدام كود التفعيل",
        maintenanceTitle = "التطبيق في وضع الصيانة",
        maintenanceDefaultMsg = "يخضع التطبيق لصيانة سريعة لتحسين الخدمة. يرجى المحاولة بعد قليل.",
        checkAgainAction = "إعادة التحقق",
        ownerAdminSignInAction = "دخول المالك / المسؤول",
        accountSuspendedTitle = "تم تعليق الحساب",
        accountSuspendedDefaultMsg = "تم إيقاف وصول هذا الحساب من قِبل الإدارة.",
        updateAvailableTitle = "تحديث جديد متاح",
        updateRequiredBanner = "هذا التحديث إلزامي لمواصلة استخدام التطبيق.",
        updateNowAction = "تحديث الآن",
        laterAction = "لاحقاً",
        dismissAction = "إغلاق",
        syncedWithAccountSub = "تتم المزامنة مع حساب Google على جميع أجهزتك",
        signInToSyncAlertsSub = "سجّل الدخول من الملف الشخصي لمزامنة تنبيهاتك",
        masterPushSub = "إيقاف أو تشغيل جميع إشعارات التطبيق",
        newMoviesAlertSub = "إشعار فوري عند إضافة أفلام جديدة مميزة",
        newTvShowsAlertSub = "تنبيهات المواسم والحلقات الجديدة",
        personalizedRecsSub = "ترشيحات أفلام وأنمي مخصصة حسب ذوقك",
        kickoffBeforeFormat = "تنبيه قبل البداية بـ %d دقيقة",
        morningAtFormat = "ملخص صباحي يومي الساعة %02d:00",
        lineupAlertsSub = "إشعار عند إعلان التشكيلة الأساسية",
        highlightsAlertsSub = "تنبيه فور توفر ملخص المباراة الرسمي",
        liveGoalsCardsTitle = "الأهداف والبطاقات الحمراء مباشرة",
        liveGoalsCardsSub = "تنبيهات لحظية للأهداف وأحداث المباريات",
        halftimeFulltimeTitle = "نتائج الشوط الأول ونهاية المباراة",
        halftimeFulltimeSub = "تحديثات النتيجة عند الاستراحة وصافرة النهاية",
        quietHoursSub = "كتم الإشعارات ليلاً (%02d:00 - %02d:00)",
        maxAlertsPerDayFormat = "الحد الأقصى اليومي للتنبيهات: %d",
        followedItemsTitle = "الفرق والمباريات المتابَعة",
        followedEmptyHint = "اضغط متابعة على أي فريق أو بطولة أو مباراة أو فيلم لاستلام تنبيهات مخصصة.",
        recentNotificationsTitle = "أحدث الإشعارات",
        unfollowAction = "إلغاء المتابعة"
        ),
        adminLive = AdminAndLiveStrings(
        adminTabOverview = "نظرة عامة",
        adminTabUsers = "المستخدمون",
        adminTabSubscriptions = "الاشتراكات",
        adminTabPlans = "الخطط",
        adminTabPayments = "المدفوعات",
        adminTabReferrals = "الدعوات",
        adminTabCodes = "الأكواد",
        adminTabPaywall = "القفل والمجاني",
        adminTabAddons = "الإضافات",
        adminTabAlerts = "الإشعارات",
        adminTabConfig = "الإعدادات",
        adminTabVersions = "الإصدارات",
        adminTabRoles = "الصلاحيات",
        adminTabLogs = "سجل العمليات",
        adminNoAccessMsg = "يلزم صلاحيات المالك أو المسؤول لفتح لوحة التحكم.",
        adminSetupDiagnosticsTitle = "حالة الاتصال بالخادم",
        adminTotalUsersLabel = "إجمالي المستخدمين",
        adminActiveSubsLabel = "الاشتراكات النشطة",
        adminPendingPaymentsLabel = "إيصالات معلّقة",
        adminApprovedMruLabel = "المقبول (أوقية)",
        adminRefreshAction = "تحديث",
        adminSearchUsersHint = "ابحث بالاسم أو البريد أو المعرّف...",
        adminGrantDaysHint = "الأيام",
        adminGrantAction = "منح اشتراك",
        adminRevokeAction = "إلغاء",
        adminBanAction = "حظر",
        adminUnbanAction = "فك الحظر",
        adminPlanNameLabel = "اسم الخطة",
        adminPriceLabel = "السعر",
        adminSavePlanAction = "حفظ الخطة",
        adminBankMethodsTitle = "وسائل الدفع الموريتانية والشعارات",
        adminUploadLogoAction = "رفع الشعار",
        adminAutoSavedHint = "يتم حفظ الشعار تلقائياً في الخادم فور اختياره",
        adminPaymentReceiverLabel = "رقم الهاتف المستلم",
        adminSavePaymentSettingsAction = "حفظ إعدادات الدفع",
        adminPendingSubmissionsTitle = "تحويلات الدفع المعلّقة والأخيرة",
        adminApproveAction = "قبول",
        adminRejectAction = "رفض",
        adminCreateCodeTitle = "إنشاء كود تفعيل (لمرة واحدة)",
        adminGenerateSingleUseCode = "توليد كود لمرة واحدة",
        adminCodeSingleUseNotice = "صالح لمرة واحدة فقط: يُستخدم لحساب واحد ويُغلق تلقائياً بعد الاستخدام أو الإلغاء.",
        adminUsedLabel = "مستخدم",
        adminRevokedLabel = "ملغى",
        adminAvailableLabel = "متاح",
        adminGlobalPaywallToggle = "تفعيل الاشتراك الإلزامي على كامل التطبيق",
        adminFreeOverridesTitle = "استثناءات المحتوى المجاني",
        adminFreeOverrideHint = "معرّف الفيلم أو المسلسل أو القناة",
        adminAddOverrideAction = "إتاحة مجاناً",
        adminBroadcastTitle = "عنوان الإشعار",
        adminBroadcastBody = "نص الرسالة",
        adminSendNotificationAction = "إرسال الإشعار",
        adminMaintenanceModeLabel = "وضع الصيانة",
        adminSaveConfigAction = "حفظ الإعدادات",
        adminSaveVersionAction = "حفظ الإصدار",
        adminGrantRoleAction = "منح صلاحية",
        adminNoLogsMsg = "لا توجد عمليات مسجّلة حتى الآن.",
        todayJumpDownLabel = "اليوم ↓",
        todayJumpUpLabel = "اليوم ↑",
        twoDaysAgoLabel = "قبل يومين",
        threeDaysAgoLabel = "قبل 3 أيام",
        delayedLabel = "مؤجلة",
        fullTimeLabel = "نهاية المباراة",
        recommendedBadge = "مقترح",
        watchChannelAction = "مشاهدة",
        matchingLiveChannelsHeader = "القنوات الناقلة المباشرة",
        loadMoreChannelsAction = "تحميل المزيد من القنوات",
        noMatchingChannelsMsg = "لا توجد قنوات تطابق البحث أو التصفية الحالية.",
        clearSearchAction = "مسح البحث",
        syncingLiveChannelsTitle = "جاري تحميل القنوات المباشرة...",
        liveNowFilterOption = "قنوات تبث الآن فقط",
        matchTabTitle = "المباراة",
        watchAndNotesTabTitle = "المشاهدة والملاحظات",
        subPillDetails = "التفاصيل",
        subPillLineups = "التشكيلة",
        subPillStats = "الإحصائيات",
        subPillStandings = "الترتيب",
        matchHighlightsTitle = "ملخص المباراة",
        watchHighlightsAction = "مشاهدة الملخص",
        highlightUnavailableTitle = "الملخص غير متوفر حالياً",
        highlightLoadingMsg = "جاري تحميل فيديو الملخص...",
        highlightClipsTab = "لقطات الملخص",
        highlightCommentsTab = "التعليقات",
        highlightCommentsHint = "شارك رأيك حول ملخص المباراة...",
        highlightSendCommentAction = "إرسال",
        highlightNoCommentsYet = "كن أول من يعلّق على هذا الملخص.",
        highlightWhoWillWinTitle = "من سيفوز؟",
        highlightDrawOption = "تعادل",
        highlightShowAllMatchesAction = "عرض كل المباريات",
        loadingMatchesLabel = "جاري تحميل المباريات...",
        viewAllAction = "عرض الكل",
        sportAllLabel = "كل الرياضات",
        sportFootballLabel = "كرة القدم",
        sportBasketballLabel = "كرة السلة",
        sportTennisLabel = "التنس",
        sportMotorSportsLabel = "سباقات السيارات",
        sportCombatLabel = "الرياضات القتالية",
        masterLockTitle = "القفل الشامل للتطبيق",
        masterLockLockedDesc = "مُفعّل: التطبيق مقفول ويتطلب اشتراكاً للمشاهدة والتنزيل (باستثناء ما تحدده كمجاني).",
        masterLockFreeDesc = "مُعطّل: التطبيق بأكمله مجاني ١٠٠٪ — لن تظهر أي رسائل اشتراك أو ترقية للمستخدمين.",
        masterLockLockedBadge = "مقفول (يتطلب اشتراكاً)",
        masterLockFreeBadge = "التطبيق مجاني بالكامل",
        discoverableInSearchLabel = "إظهار ملفي في بحث المستخدمين",
        changePhotoAction = "تغيير الصورة",
        ownerRoleLabel = "المالك",
        adminFreeSectionsLabel = "أقسام مجانية (لا تتطلب اشتراكاً)",
        adminFreeMoviesLabel = "أفلام / مسلسلات مجانية (مفصولة بفاصلة)",
        adminFreeChannelsLabel = "قنوات بث مباشر مجانية (مفصولة بفاصلة)",
        adminSavePaywallRulesAction = "حفظ قواعد القفل والمجاني",
        adminAddonsManagerTitle = "إدارة الإضافات للمشرف",
        adminSyncAddonsAction = "مزامنة الإضافات لجميع المستخدمين",
        adminFeatureTiersTitle = "مستويات الوصول للميزات",
        adminManageAllAction = "إدارة الكل",
        adminConfirmedUsdLabel = "المقبول (دولار)",
        adminRedemptionsLabel = "الأكواد المستخدمة",
        adminActive7dLabel = "نشط آخر 7 أيام",
        adminFreeExpiredLabel = "مجاني / منتهي",
        adminSuspendedLabel = "معلّق",
        adminReferralsQualLabel = "الدعوات (المؤهلة)",
        adminPushesDeliveredLabel = "الإشعارات المرسلة",
        adminActiveBannersLabel = "الإعلانات النشطة",
        adminRevenueSectionTitle = "الإيرادات (المؤكدة مقابل المعلّقة)",
        adminUsersSectionTitle = "المستخدمون والاشتراكات",
        adminSystemSectionTitle = "التفاعل والنظام",
        adminFindAction = "بحث",
        adminPremiumOnlyToggle = "المشتركون فقط",
        adminScheduleAction = "جدولة",
        adminRetryConnectionAction = "إعادة الاتصال بالخادم",
        adminBackendConnectionNeededTitle = "يلزم ربط خادم Supabase",
        compEredivisie = "الدوري الهولندي",
        compFaCup = "كأس الاتحاد الإنجليزي",
        starredLeaguesTitle = "الدوريات المفضلة (تُعرض وتُحمّل في المباشر)",
        starredTeamsTitle = "الفرق المفضلة وتنبيهات الأندية",
        addTeamStarHint = "أضف نادياً للمفضلة (مثل ريال مدريد، الهلال)…",
        noStarredTeamsHint = "ضع نجمة على أنديتك المفضلة لمتابعة مبارياتها واستلام تنبيهات فورية.",
        referralInviteHeadline = "ادعُ أصدقاءك.\nواحصل على مكافآت.",
        referralStep1Title = "شارك دعوتك",
        referralStep1Sub = "أرسل كود الدعوة الخاص بك إلى صديقك.",
        referralStep2Title = "ينضم صديقك",
        referralStep2Sub = "يسجّل حسابه ويفعّل اشتراك Premium.",
        referralStep3Title = "افتح المكافآت",
        referralStep3Sub = "تُضاف أيام الاشتراك المجانية إلى حسابك تلقائياً.",
        viewRewardsAction = "عرض المكافآت",
        rewardsBadgeLabel = "المكافآت",
        inviteFriendsAction = "دعوة الأصدقاء",
        pinAction = "تثبيت",
        widgetsGallerySub = "١٢ أداة تفاعلية بمقاسات متعددة لشاشتك الرئيسية",
        widgetPinnedFallbackFormat = "اضغط مطولاً على الشاشة الرئيسية -> الأدوات المصغرة -> %s",
        adminSchedulePickDateTimeAction = "اختر التاريخ والوقت",
        adminScheduleClearAction = "مسح",
        adminScheduleIn15m = "+١٥ د",
        adminScheduleIn1h = "+١ س",
        adminScheduleTomorrow9am = "٠٩:٠٠",
        signInRequiredActionTitle = "يلزم تسجيل الدخول",
        signInRequiredActionBody = "يرجى تسجيل الدخول بحساب Google أولاً قبل مشاهدة أي محتوى أو تفعيل الأكواد أو استخدام الدعوات أو الاشتراك.",
        signInRequiredPromoBody = "سجّل الدخول بحساب Google أولاً لتفعيل الأكواد أو الاشتراك أو استخدام الدعوات."
    ))

    AppLanguage.FR -> AppStrings(
        core = CoreStrings(
        language = AppLanguage.FR,
        navHome = "Accueil",
        navMovies = "Films",
        navLive = "DIRECT",
        navAnime = "Anime",
        navDownloads = "Téléchargements",
        profileTitle = "Profil",
        searchUsersHint = "Rechercher un profil ou @pseudo…",
        appearanceTitle = "APPARENCE",
        themeDark = "Sombre",
        themeLight = "Clair",
        themeSystem = "Système",
        languageTitle = "LANGUE",
        editProfile = "Modifier le profil",
        signInWithGoogle = "Se connecter avec Google",
        signOut = "Déconnexion",
        signInSubtitle = "Connectez-vous avec Google pour personnaliser votre profil, noter vos films et synchroniser vos listes.",
        tabFavorites = "Favoris",
        tabMovies = "Films",
        tabShows = "Séries",
        tabAnime = "Anime",
        tabAnticipation = "Attendus",
        tabRatings = "Notes & Avis",
        tabTournaments = "Tournois",
        deviceMediaTitle = "LECTEUR MÉDIA LOCAL",
        openDeviceMediaQueue = "File des médias locaux",
        importDeviceMedia = "Importer audio / vidéo",
        homeWidgetsTitle = "WIDGETS D'ACCUEIL",
        addBeyondHomeWidget = "Ajouter le widget Beyond",
        addFeaturedMovieWidget = "Ajouter le widget Film",
        privacyPolicy = "Politique de confidentialité",
        copyrightPolicy = "Droits d'auteur et mentions",
        contactTitle = "CONTACT",
        footerCredit = "Beyond: A Native Android App Built by Spoiled Team",
        liveMatchesTab = "Matchs",
        liveChannelsTab = "Chaînes Direct",
        searchLiveChannels = "Rechercher chaînes et matchs",
        filterTitle = "Filtrer les chaînes",
        filterLiveNow = "En direct",
        filterSports = "Sports",
        filterCategories = "Catégories et options",
        filterRegion = "Région",
        filterLanguages = "Langues",
        filterApply = "Appliquer",
        filterReset = "Réinitialiser",
        searchingFixtures = "Recherche des matchs en direct et à venir…",
        connectionBeyondError = "Votre connexion internet dépasse nos capacités. Recherche en cours…",
        retryLabel = "Réessayer",
        anticipateAction = "Attendre",
        anticipatedLabel = "Dans mes attentes",
        remindMeAction = "Rappel",
        reminderArmedLabel = "Rappel activé",
        rateAndReviewTitle = "Votre note et avis",
        saveReviewAction = "Enregistrer l'avis",
        playerLowCapacity = "Low Capacity",
        backLabel = "Retour",
        homeSearchPlaceholder = "Rechercher films, séries, anime, TV en direct…",
        loadingCatalogs = "Chargement des catalogues Beyond…",
        noCatalogFeeds = "Aucun catalogue chargé",
        watchNow = "Regarder",
        detailsLabel = "Détails",
        titlesCountFormat = "%d titres",
        continueWatchingTitle = "Reprendre la lecture",
        popularMovies = "Films populaires",
        newReleases = "Nouvelles sorties",
        loadingMovies = "Chargement des films…",
        genreAction = "Action",
        genreSciFi = "Science-Fiction",
        genreThriller = "Thriller",
        genreDrama = "Drame",
        genreComedy = "Comédie",
        animeAndMangaTitle = "Anime & Manga",
        animeCatalogTab = "Catalogue Anime",
        mangaTab = "Manga",
        popularAnime = "Anime populaires",
        dramaDarkFantasy = "Drame & Dark Fantasy",
        animeAdventure = "Aventure",
        animeMovies = "Films d'Anime",
        noAnimeCatalogs = "Aucun catalogue anime chargé",
        mangaSubtitleBar = "Manga • Comics • Manhwa",
        searchMangaPlaceholder = "Rechercher manga, comics & manhwa…",
        fetchingManga = "Chargement manga, comics & manhwa…",
        mangaNewest = "Nouveautés",
        mangaPopular = "Populaires",
        playLabel = "Lire",
        resumeLabel = "Reprendre",
        downloadLabel = "Télécharger",
        castPrefix = "Distribution",
        seasonsAndEpisodes = "SAISONS & ÉPISODES",
        seasonWord = "Saison",
        episodeWord = "Épisode",
        writeReviewPlaceholder = "Écrivez un avis ou une note…",
        similarMovies = "Films similaires",
        similarShows = "Séries similaires",
        similarAnime = "Anime similaires",
        recommendedMovies = "Films recommandés",
        topRatedMovies = "Films les mieux notés",
        noDownloadsYet = "Aucun téléchargement",
        noDownloadsDesc = "Téléchargez des films ou séries hors ligne, ou importez vos fichiers locaux ci-dessus.",
        offlineReady = "Prêt hors ligne",
        downloadingLabel = "Téléchargement…",
        pausedLabel = "En pause",
        failedTapResume = "Échec · Appuyer pour reprendre",
        phoneLabel = "Téléphone",
        freeSpaceLabel = "libre",
        deviceAudioLabel = "Audio appareil",
        deviceVideoLabel = "Vidéo appareil",
        selectedWord = "sélectionné(s)",
        deleteWord = "Supprimer",
        searchTitle = "Rechercher",
        universalSearchPlaceholder = "Films, anime, TV en direct, joueurs…",
        popularAndSuggested = "POPULAIRES & SUGGESTIONS",
        resultsHeader = "RÉSULTATS",
        playersHeader = "JOUEURS",
        profileBadge = "PROFIL",
        liveBadge = "DIRECT",
        loadEarlierMatchdays = "Charger les journées précédentes",
        todayLabel = "Aujourd'hui",
        yesterdayLabel = "Hier",
        tomorrowLabel = "Demain",
        compAll = "Tout",
        compLaLiga = "La Liga",
        compPremierLeague = "Premier League",
        compChampionsLeague = "LdC",
        compSaudiPro = "Saudi Pro",
        compSerieA = "Serie A",
        compBundesliga = "Bundesliga",
        compLigue1 = "Ligue 1",
        compEuropa = "Europa",
        compOther = "Autres",
        beyondMembershipTitle = "ABONNEMENT BEYOND",
        beyondPremiumActive = "BEYOND PREMIUM ACTIF",
        controlCentreTitle = "Centre de Contrôle Beyond",
        manageBillingTitle = "Gérer l'abonnement",
        upgradeToPremiumTitle = "Passer à Beyond Premium",
        upgradeToPremiumSub = "Débloquez films, séries, anime, TV en direct et téléchargements",
        redeemSingleUseCodeTitle = "Utiliser un code unique",
        redeemSingleUseCodeSub = "Activer Premium avec un code promo à usage unique",
        inviteFriendsGiftTitle = "Inviter des amis & Cadeaux",
        inviteFriendsGiftSub = "Partagez votre code d'invitation avec vos amis",
        notificationsAlertsTitle = "Notifications & Alertes Matchs",
        tvRemoteAudioSection = "TÉLÉCOMMANDE & AUDIO BLUETOOTH",
        tvRemoteTitle = "Télécommande TV",
        tvRemoteSub = "Scannez le QR code TV pour piloter Beyond TV au curseur",
        bluetoothAudioTitle = "Bluetooth & Double Audio",
        bluetoothAudioSub = "Connectez vos écouteurs et gérez l'audio TV",
        pairPhoneQrTitle = "Associer un téléphone (QR)",
        pairPhoneQrSub = "Afficher le QR d'association et appareils autorisés",
        profileCollectionsTitle = "COLLECTIONS DU PROFIL"
        ),
        billing = BillingAndProfileStrings(
        paywallTitle = "Beyond Premium requis",
        paywallPlaybackBody = "Ce titre nécessite un abonnement Beyond Premium actif. Abonnez-vous ou utilisez un code unique.",
        paywallLiveBody = "Cette chaîne nécessite un abonnement Beyond Premium actif sauf exception de l'administrateur.",
        paywallDownloadBody = "Les téléchargements hors ligne nécessitent un abonnement Beyond Premium.",
        subscribeUpgradeAction = "S'abonner / Mettre à niveau",
        redeemCodeAction = "Utiliser un code",
        closeAction = "Fermer",
        detectedRegionLabel = "Région détectée",
        choosePlanAction = "Choisir",
        checkoutTitle = "Paiement",
        paymentProofReferenceLabel = "Référence de preuve de paiement",
        changePlanAction = "Changer d'offre",
        submitAndWhatsAppAction = "Valider & Ouvrir WhatsApp",
        notificationSettingsTitle = "Notifications & Alertes",
        masterPushTitle = "Contrôle principal des notifications",
        moviesShowsSectionTitle = "Films & Séries",
        footballAlertsSectionTitle = "Alertes Football",
        matchKickoffRemindersTitle = "Rappels coup d'envoi",
        morningMatchScheduleTitle = "Programme du matin",
        lineupAlertsTitle = "Alertes compositions",
        highlightsAlertsTitle = "Alertes résumés vidéo",
        quietHoursTitle = "Heures calmes",
        newMoviesAlertTitle = "Nouveaux films ajoutés",
        newTvShowsAlertTitle = "Nouvelles séries et épisodes",
        personalizedRecsTitle = "Recommandations personnalisées",
        subscriptionHeaderTitle = "Beyond Premium",
        plansAndPayTab = "Offres & Paiement",
        referralsTab = "Parrainage",
        signInNeededTitle = "Connexion Google requise",
        signInToSubscribeMsg = "Connectez-vous avec Google dans Profil pour lier votre abonnement et vos codes en toute sécurité.",
        regionDetectedBadge = "Détectée automatiquement",
        swipePlansHint = "Glissez pour comparer les offres et avantages",
        includedInPlanTitle = "CE QUE VOUS OBTENEZ",
        benefitAllMoviesShows = "Tous les films, séries et animés débloqués",
        benefitLiveSportsTv = "Chaînes de football et TV en direct",
        benefitMatchHighlights = "Résumés officiels des matchs intégrés",
        benefitOfflineDownloads = "Téléchargements et lecture hors ligne",
        benefitPrioritySupport = "Qualité Full HD et support prioritaire",
        savePrefix = "Économisez",
        choosePlanPrefix = "Choisir",
        selectedPlanPrefix = "Sélectionné",
        payViaMauritanianBankTitle = "Payer via Banque Mauritanienne",
        payViaInternationalCardTitle = "Payer par Carte Bancaire",
        paymentInstructionsPrefix = "Transférez le montant exact au numéro ci-dessous puis confirmez via WhatsApp ou capture.",
        mauritanianBankDefaultInstructions = "Copiez le numéro, envoyez le montant exact depuis votre banque et joignez la capture ou l'ID.",
        selectBankMethodLabel = "Choisir la banque",
        receiverNumberBoxLabel = "Numéro bénéficiaire (Copier)",
        copyNumberAction = "Copier",
        numberCopiedToast = "Numéro copié",
        activateMyAccountLabel = "Activer directement mon compte",
        sendSingleUseCodeLabel = "Recevoir un code d'activation unique",
        senderPhoneLabel = "Votre numéro d'envoi",
        txIdLabel = "ID de transaction (optionnel)",
        attachScreenshotLabel = "Joindre une capture de reçu",
        changeScreenshotLabel = "Modifier la capture",
        sendWhatsappDirectLabel = "Envoyer la preuve sur WhatsApp",
        bankLogoAltSuffix = "logo",
        bankAppOpeningMsg = "Ouverture de %s...",
        myPaymentSubmissionsLabel = "Mes paiements envoyés",
        cardPayDesc = "Paiement sécurisé par carte pour activation instantanée.",
        cardPayButtonLabel = "Payer par carte",
        cardPayUnavailableMsg = "Le paiement par carte internationale n'est pas encore configuré.",
        promoCodeTabDesc = "Saisissez un code unique pour débloquer Beyond Premium immédiatement.",
        promoCodeInputLabel = "Code à usage unique",
        promoCodeSingleUseHint = "Chaque code n'est valable qu'une seule fois sur un compte.",
        redeemNowAction = "Activer le code",
        planOneMonthTitle = "Premium 1 Mois",
        planThreeMonthsTitle = "Premium 3 Mois",
        planSixMonthsTitle = "Premium 6 Mois",
        planOneYearTitle = "Premium 1 An",
        daysCountFormat = "%d jours",
        inviteEarnTitle = "Invitez vos amis et gagnez des jours gratuits",
        yourInviteCodeLabel = "VOTRE CODE D'INVITATION",
        shareInviteAction = "Partager le code",
        totalReferralsLabel = "Invités",
        qualifiedReferralsLabel = "Qualifiés",
        rewardDaysEarnedLabel = "Jours gagnés",
        rewardTiersTitle = "Paliers de récompenses",
        friendsNeededFormat = "%d Amis",
        daysRewardFormat = "+%d Jours gratuits",
        nextMilestoneFormat = "Plus que %d ami(s) pour gagner +%d jours",
        referralRulesTitle = "Comment ça marche",
        referralRule1 = "Partagez votre code avant l'inscription ou le paiement de votre ami.",
        referralRule2 = "Lorsque votre ami active son compte, votre compteur progresse.",
        referralRule3 = "Les jours bonus sont ajoutés automatiquement à chaque palier atteint.",
        applyFriendReferralTitle = "Vous avez un code de parrainage ?",
        enterReferralCodeHint = "Entrer le code de parrainage",
        applyCodeAction = "Appliquer",
        referralAppliedBadge = "Code appliqué",
        referralActivityTitle = "Activité de parrainage",
        noReferralsYetMsg = "Aucun parrainage pour le moment. Partagez votre code ci-dessus !",
        referralFriendLabel = "Ami invité",
        referralRewardedMsg = "Récompense ajoutée",
        referralQualifiedMsg = "Qualifié",
        referralPendingMsg = "En attente",
        statusPending = "En attente",
        statusApproved = "Approuvé",
        statusRejected = "Refusé",
        statusActive = "Actif",
        statusExpired = "Expiré",
        statusRevoked = "Révoqué",
        statusNone = "Gratuit",
        homeWidgetSub = "Épinglez les matchs en direct, reprises et téléchargements sur l'accueil",
        featuredMovieWidgetSub = "Bannière de films rotative et lancement rapide sur l'écran d'accueil",
        widgetToastHomeFallback = "Appui long sur l'écran d'accueil -> Widgets -> Beyond Home",
        widgetToastMovieFallback = "Appui long sur l'écran d'accueil -> Widgets -> Beyond Featured Movie",
        contactWhatsApp = "WhatsApp : +222 26749039",
        contactSnapchat = "Snapchat : myself15_10",
        contactInstagram = "Instagram : ahmedsalem_cam10",
        privacyPolicySub = "Voir la politique de confidentialité",
        copyrightPolicySub = "Droits d'auteur, sources et mentions",
        privacyPolicyDialogBody = "Beyond respecte votre vie privée. Votre historique, vos favoris et vos notes restent liés en toute sécurité à votre compte ou appareil.",
        copyrightPolicyDialogBody = "Beyond utilise des catalogues publics à titre informatif uniquement et ne stocke aucun flux vidéo tiers sur ses serveurs.",
        searchingUsersMsg = "Recherche d'utilisateurs...",
        noUsersFoundMsg = "Aucun profil trouvé.",
        libraryEmptyFormat = "Aucun élément dans %s pour l'instant.",
        editProfileDialogTitle = "Modifier le profil",
        displayNameLabel = "Nom affiché",
        handleLabel = "Identifiant (@)",
        bioLabel = "Bio",
        saveAction = "Enregistrer",
        cancelAction = "Annuler",
        signInPhoneQrAction = "Connexion par QR Téléphone",
        memberFallbackName = "Membre Beyond",
        adminDashboardSub = "Gérer utilisateurs, offres, reçus Bankily, codes et alertes",
        activePlanUntilFormat = "Actif jusqu'au %s",
        redeemGiftCodeTitle = "Utiliser un code unique",
        maintenanceTitle = "Maintenance en cours",
        maintenanceDefaultMsg = "Beyond est en maintenance rapide. Merci de réessayer dans quelques instants.",
        checkAgainAction = "Vérifier à nouveau",
        ownerAdminSignInAction = "Connexion Propriétaire / Admin",
        accountSuspendedTitle = "Compte suspendu",
        accountSuspendedDefaultMsg = "Votre accès à Beyond a été suspendu par un administrateur.",
        updateAvailableTitle = "Mise à jour disponible",
        updateRequiredBanner = "Cette mise à jour est obligatoire pour continuer.",
        updateNowAction = "Mettre à jour",
        laterAction = "Plus tard",
        dismissAction = "Fermer",
        syncedWithAccountSub = "Synchronisé avec votre compte Google",
        signInToSyncAlertsSub = "Connectez-vous dans Profil pour synchroniser vos alertes",
        masterPushSub = "Activer ou suspendre toutes les notifications",
        newMoviesAlertSub = "Alerte lors de l'ajout de nouveaux films",
        newTvShowsAlertSub = "Alertes pour nouvelles séries et épisodes",
        personalizedRecsSub = "Sélections de films et animés selon vos goûts",
        kickoffBeforeFormat = "Notifier %d min avant le coup d'envoi",
        morningAtFormat = "Résumé quotidien à %02d:00",
        lineupAlertsSub = "Annonce des compositions avant le match",
        highlightsAlertsSub = "Notifier dès que le résumé vidéo est prêt",
        liveGoalsCardsTitle = "Buts & Cartons en direct",
        liveGoalsCardsSub = "Alertes instantanées de buts et faits marquants",
        halftimeFulltimeTitle = "Scores mi-temps et fin de match",
        halftimeFulltimeSub = "Mises à jour à la pause et au coup de sifflet final",
        quietHoursSub = "Silencieux la nuit (%02d:00 - %02d:00)",
        maxAlertsPerDayFormat = "Alertes max par jour : %d",
        followedItemsTitle = "Équipes & Matchs suivis",
        followedEmptyHint = "Suivez un club, tournoi, match ou film pour recevoir des alertes ciblées.",
        recentNotificationsTitle = "Notifications récentes",
        unfollowAction = "Ne plus suivre"
        ),
        adminLive = AdminAndLiveStrings(
        adminTabOverview = "Aperçu",
        adminTabUsers = "Utilisateurs",
        adminTabSubscriptions = "Abonnements",
        adminTabPlans = "Offres",
        adminTabPayments = "Paiements",
        adminTabReferrals = "Parrainages",
        adminTabCodes = "Codes",
        adminTabPaywall = "Accès & Gratuit",
        adminTabAddons = "Extensions",
        adminTabAlerts = "Notifications",
        adminTabConfig = "Configuration",
        adminTabVersions = "Versions",
        adminTabRoles = "Rôles",
        adminTabLogs = "Journaux",
        adminNoAccessMsg = "Droits Propriétaire ou Admin requis.",
        adminSetupDiagnosticsTitle = "Diagnostic Serveur",
        adminTotalUsersLabel = "Utilisateurs",
        adminActiveSubsLabel = "Abonnements Actifs",
        adminPendingPaymentsLabel = "Reçus en attente",
        adminApprovedMruLabel = "Approuvé (MRU)",
        adminRefreshAction = "Actualiser",
        adminSearchUsersHint = "Rechercher nom, e-mail ou @pseudo...",
        adminGrantDaysHint = "Jours",
        adminGrantAction = "Accorder",
        adminRevokeAction = "Révoquer",
        adminBanAction = "Bannir",
        adminUnbanAction = "Débannir",
        adminPlanNameLabel = "Nom de l'offre",
        adminPriceLabel = "Prix",
        adminSavePlanAction = "Enregistrer",
        adminBankMethodsTitle = "Banques Mauritaniennes & Logos",
        adminUploadLogoAction = "Importer Logo",
        adminAutoSavedHint = "Chaque logo importé est enregistré automatiquement",
        adminPaymentReceiverLabel = "Numéro bénéficiaire",
        adminSavePaymentSettingsAction = "Enregistrer Paiements",
        adminPendingSubmissionsTitle = "Paiements bancaires récents",
        adminApproveAction = "Approuver",
        adminRejectAction = "Refuser",
        adminCreateCodeTitle = "Créer un code unique",
        adminGenerateSingleUseCode = "Générer code unique",
        adminCodeSingleUseNotice = "Usage unique : valable pour 1 compte et verrouillé après utilisation ou révocation.",
        adminUsedLabel = "Utilisé",
        adminRevokedLabel = "Révoqué",
        adminAvailableLabel = "Disponible",
        adminGlobalPaywallToggle = "Exiger Beyond Premium globalement",
        adminFreeOverridesTitle = "Exceptions Gratuites",
        adminFreeOverrideHint = "ID Film, Série ou Chaîne",
        adminAddOverrideAction = "Rendre gratuit",
        adminBroadcastTitle = "Titre de notification",
        adminBroadcastBody = "Message",
        adminSendNotificationAction = "Envoyer",
        adminMaintenanceModeLabel = "Mode Maintenance",
        adminSaveConfigAction = "Enregistrer",
        adminSaveVersionAction = "Enregistrer Version",
        adminGrantRoleAction = "Accorder Rôle",
        adminNoLogsMsg = "Aucune entrée dans le journal.",
        todayJumpDownLabel = "Aujourd'hui ↓",
        todayJumpUpLabel = "Aujourd'hui ↑",
        twoDaysAgoLabel = "Il y a 2 jours",
        threeDaysAgoLabel = "Il y a 3 jours",
        delayedLabel = "Reporté",
        fullTimeLabel = "Terminé",
        recommendedBadge = "Recommandé",
        watchChannelAction = "Regarder",
        matchingLiveChannelsHeader = "Chaînes en direct associées",
        loadMoreChannelsAction = "Charger plus de chaînes",
        noMatchingChannelsMsg = "Aucune chaîne ne correspond à votre recherche.",
        clearSearchAction = "Effacer",
        syncingLiveChannelsTitle = "Chargement des chaînes en direct...",
        liveNowFilterOption = "En direct uniquement",
        matchTabTitle = "Match",
        watchAndNotesTabTitle = "Regarder & Notes",
        subPillDetails = "Détails",
        subPillLineups = "Compos",
        subPillStats = "Stats",
        subPillStandings = "Classement",
        matchHighlightsTitle = "Résumé du match",
        watchHighlightsAction = "Voir le résumé",
        highlightUnavailableTitle = "Résumé indisponible",
        highlightLoadingMsg = "Chargement du résumé vidéo...",
        highlightClipsTab = "Extraits",
        highlightCommentsTab = "Commentaires",
        highlightCommentsHint = "Partagez votre avis sur ce résumé...",
        highlightSendCommentAction = "Publier",
        highlightNoCommentsYet = "Soyez le premier à commenter.",
        highlightWhoWillWinTitle = "Qui va gagner ?",
        highlightDrawOption = "Nul",
        highlightShowAllMatchesAction = "Voir tous les matchs",
        loadingMatchesLabel = "Chargement des matchs...",
        viewAllAction = "Tout voir",
        sportAllLabel = "Tous sports",
        sportFootballLabel = "Football",
        sportBasketballLabel = "Basketball",
        sportTennisLabel = "Tennis",
        sportMotorSportsLabel = "Sports auto",
        sportCombatLabel = "Sports de combat",
        masterLockTitle = "Verrouillage global de l'app",
        masterLockLockedDesc = "ACTIVÉ : Abonnement requis dans toute l'application (sauf exceptions gratuites).",
        masterLockFreeDesc = "DÉSACTIVÉ : Toute l'app est 100% GRATUITE — aucune invitation à s'abonner.",
        masterLockLockedBadge = "VERROUILLÉ (PREMIUM REQUIS)",
        masterLockFreeBadge = "TOUTE L'APP GRATUITE",
        discoverableInSearchLabel = "Visible dans la recherche",
        changePhotoAction = "Changer la photo",
        ownerRoleLabel = "PROPRIÉTAIRE",
        adminFreeSectionsLabel = "SECTIONS GRATUITES (SANS ABONNEMENT)",
        adminFreeMoviesLabel = "Films / Séries gratuits (séparés par virgule)",
        adminFreeChannelsLabel = "Chaînes en direct gratuites (séparées par virgule)",
        adminSavePaywallRulesAction = "Enregistrer règles d'accès",
        adminAddonsManagerTitle = "GESTION DES EXTENSIONS",
        adminSyncAddonsAction = "Synchroniser pour tous",
        adminFeatureTiersTitle = "NIVEAUX D'ACCÈS DES FONCTIONS",
        adminManageAllAction = "Tout gérer",
        adminConfirmedUsdLabel = "Confirmé (USD)",
        adminRedemptionsLabel = "Codes utilisés",
        adminActive7dLabel = "Actifs 7j",
        adminFreeExpiredLabel = "Gratuit / Expiré",
        adminSuspendedLabel = "Suspendus",
        adminReferralsQualLabel = "Parrainages (Qual.)",
        adminPushesDeliveredLabel = "Notifications livrées",
        adminActiveBannersLabel = "Bannières actives",
        adminRevenueSectionTitle = "REVENUS (CONFIRMÉS VS EN ATTENTE)",
        adminUsersSectionTitle = "UTILISATEURS & ABONNEMENTS",
        adminSystemSectionTitle = "ENGAGEMENT & SYSTÈME",
        adminFindAction = "Rechercher",
        adminPremiumOnlyToggle = "Premium uniquement",
        adminScheduleAction = "Planifier",
        adminRetryConnectionAction = "Réessayer la connexion",
        adminBackendConnectionNeededTitle = "Connexion Supabase requise",
        compEredivisie = "Eredivisie",
        compFaCup = "FA Cup",
        starredLeaguesTitle = "LIGUES FAVORITES (CHARGÉES EN DIRECT)",
        starredTeamsTitle = "ÉQUIPES FAVORITES & ALERTES",
        addTeamStarHint = "Ajouter un club (ex. Real Madrid, Al Hilal)…",
        noStarredTeamsHint = "Ajoutez vos clubs favoris pour suivre leurs matchs et recevoir des alertes.",
        referralInviteHeadline = "Invitez vos amis.\nSoyez récompensé.",
        referralStep1Title = "Partagez votre invitation",
        referralStep1Sub = "Envoyez votre code d'invitation personnel à un ami.",
        referralStep2Title = "Votre ami rejoint",
        referralStep2Sub = "Il s'inscrit et active un abonnement Premium.",
        referralStep3Title = "Débloquez vos récompenses",
        referralStep3Sub = "Des jours Premium gratuits sont ajoutés automatiquement.",
        viewRewardsAction = "Voir les récompenses",
        rewardsBadgeLabel = "Récompenses",
        inviteFriendsAction = "Inviter des amis",
        pinAction = "Épingler",
        widgetsGallerySub = "12 widgets interactifs aux formats 2x1, 4x1, 2x2, 4x2 et 4x4",
        widgetPinnedFallbackFormat = "Appui long sur l'écran d'accueil -> Widgets -> %s",
        adminSchedulePickDateTimeAction = "Choisir date et heure",
        adminScheduleClearAction = "Effacer",
        adminScheduleIn15m = "+15 min",
        adminScheduleIn1h = "+1 h",
        adminScheduleTomorrow9am = "09:00",
        signInRequiredActionTitle = "Connexion requise",
        signInRequiredActionBody = "Veuillez vous connecter avec Google avant de regarder, utiliser un code, parrainer ou vous abonner.",
        signInRequiredPromoBody = "Connectez-vous avec Google d'abord pour utiliser un code, vous abonner ou parrainer."
    ))
}

val LocalAppStrings = staticCompositionLocalOf { stringsFor(AppLanguage.EN) }

class UserPreferencesStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _appLanguage = MutableStateFlow(readAppLanguage())
    val appLanguage: StateFlow<AppLanguage> = _appLanguage.asStateFlow()

    private fun readThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
    }

    private fun readAppLanguage(): AppLanguage {
        val raw = prefs.getString(KEY_APP_LANGUAGE, AppLanguage.EN.name)
        return AppLanguage.entries.firstOrNull { it.name == raw } ?: AppLanguage.EN
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setAppLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_APP_LANGUAGE, language.name).apply()
        _appLanguage.value = language
    }

    companion object {
        private const val PREFS_NAME = "beyond_user_preferences"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_APP_LANGUAGE = "app_language"
    }
}
