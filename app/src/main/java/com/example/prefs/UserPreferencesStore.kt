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

data class AppStrings(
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
    val backLabel: String
)

fun stringsFor(language: AppLanguage): AppStrings = when (language) {
    AppLanguage.EN -> AppStrings(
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
        searchLiveChannels = "Search live channels & matches",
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
        backLabel = "Back"
    )

    AppLanguage.AR -> AppStrings(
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
        filterLiveNow = "حالة البث المباشر",
        filterSports = "الرياضة",
        filterCategories = "التصنيفات والميزات",
        filterRegion = "المنطقة",
        filterLanguages = "اللغات",
        filterApply = "تطبيق",
        filterReset = "إعادة ضبط",
        searchingFixtures = "جاري البحث عن المباريات المباشرة والقادمة…",
        connectionBeyondError = "اتصال الإنترنت لديك يتجاوز قدراتنا الحالية. نواصل البحث…",
        retryLabel = "إعادة المحاولة",
        anticipateAction = "ترقّب",
        anticipatedLabel = "قيد الترقّب",
        remindMeAction = "ذكّرني",
        reminderArmedLabel = "تم ضبط التذكير",
        rateAndReviewTitle = "تقييمك وتعليقك",
        saveReviewAction = "حفظ المراجعة",
        playerLowCapacity = "Low Capacity",
        backLabel = "رجوع"
    )

    AppLanguage.FR -> AppStrings(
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
        backLabel = "Retour"
    )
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
