package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.widget.RemoteViews
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

data class WidgetMovieEntry(
    val id: String,
    val title: String,
    val posterUrl: String?,
    val year: String,
    val category: String,
    val overview: String
)

class BeyondMovieWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                advanceMovieIndex(context)
                val views = buildRemoteViews(context)
                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_NEXT_MOVIE || intent.action == ACTION_REFRESH_MOVIE) {
            val pendingResult = goAsync()
            widgetScope.launch {
                try {
                    if (intent.action == ACTION_NEXT_MOVIE) {
                        advanceMovieIndex(context)
                    }
                    val manager = AppWidgetManager.getInstance(context)
                    val ids = manager.getAppWidgetIds(
                        ComponentName(context, BeyondMovieWidgetProvider::class.java)
                    )
                    if (ids.isNotEmpty()) {
                        val views = buildRemoteViews(context)
                        ids.forEach { manager.updateAppWidget(it, views) }
                    }
                } finally {
                    runCatching { pendingResult.finish() }
                }
            }
        }
    }

    companion object {
        const val ACTION_NEXT_MOVIE = "com.example.widget.ACTION_NEXT_MOVIE"
        const val ACTION_REFRESH_MOVIE = "com.example.widget.ACTION_REFRESH_MOVIE"
        private val widgetScope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
        )

        const val EXTRA_WATCH_MOVIE_ID = "extra_watch_movie_id"
        const val EXTRA_WATCH_MOVIE_TITLE = "extra_watch_movie_title"
        const val EXTRA_WATCH_MOVIE_POSTER = "extra_watch_movie_poster"
        const val EXTRA_WATCH_MOVIE_YEAR = "extra_watch_movie_year"
        const val EXTRA_WATCH_MOVIE_OVERVIEW = "extra_watch_movie_overview"

        private val CURATED_MOVIES = listOf(
            WidgetMovieEntry(
                id = "tt0816692",
                title = "Interstellar",
                posterUrl = "https://images.metahub.space/poster/medium/tt0816692/img",
                year = "2014",
                category = "Sci-Fi · Adventure",
                overview = "A team of explorers travel through a wormhole in space in an attempt to ensure humanity's survival."
            ),
            WidgetMovieEntry(
                id = "tt15239678",
                title = "Dune: Part Two",
                posterUrl = "https://images.metahub.space/poster/medium/tt15239678/img",
                year = "2024",
                category = "Sci-Fi · Action",
                overview = "Paul Atreides unites with the Fremen while on a warpath of revenge against the conspirators who destroyed his family."
            ),
            WidgetMovieEntry(
                id = "tt9362722",
                title = "Spider-Man: Across the Spider-Verse",
                posterUrl = "https://images.metahub.space/poster/medium/tt9362722/img",
                year = "2023",
                category = "Animation · Action",
                overview = "Miles Morales catapults across the Multiverse, where he encounters a team of Spider-People."
            ),
            WidgetMovieEntry(
                id = "tt1877830",
                title = "The Batman",
                posterUrl = "https://images.metahub.space/poster/medium/tt1877830/img",
                year = "2022",
                category = "Action · Thriller",
                overview = "Batman ventures into Gotham City's underworld when a sadistic killer leaves behind a trail of cryptic clues."
            ),
            WidgetMovieEntry(
                id = "tt1375666",
                title = "Inception",
                posterUrl = "https://images.metahub.space/poster/medium/tt1375666/img",
                year = "2010",
                category = "Sci-Fi · Thriller",
                overview = "A thief who steals corporate secrets through the use of dream-sharing technology."
            )
        )

        fun requestUpdate(context: Context) {
            try {
                val appCtx = context.applicationContext
                val manager = AppWidgetManager.getInstance(appCtx)
                val ids = manager.getAppWidgetIds(
                    ComponentName(appCtx, BeyondMovieWidgetProvider::class.java)
                )
                if (ids.isEmpty()) return
                widgetScope.launch {
                    runCatching {
                        val views = buildRemoteViews(appCtx)
                        ids.forEach { manager.updateAppWidget(it, views) }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        internal fun loadMovieCatalog(context: Context): List<WidgetMovieEntry> {
            val prefs = context.getSharedPreferences("beyond_widget_catalog", Context.MODE_PRIVATE)
            val raw = prefs.getString("movies_json", null)
            val parsed = if (!raw.isNullOrBlank()) {
                runCatching {
                    val arr = JSONArray(raw)
                    (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        val id = o.optString("id")
                        val title = o.optString("title")
                        if (id.isBlank() || title.isBlank()) return@mapNotNull null
                        WidgetMovieEntry(
                            id = id,
                            title = title,
                            posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                            year = o.optString("year", "2024"),
                            category = o.optString("category", "Featured Movie"),
                            overview = o.optString("overview", "")
                        )
                    }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            return parsed.ifEmpty { CURATED_MOVIES }
        }

        private fun advanceMovieIndex(context: Context): Int {
            val catalog = loadMovieCatalog(context)
            val prefs = context.getSharedPreferences("beyond_widget_catalog", Context.MODE_PRIVATE)
            val next = (prefs.getInt("movie_widget_index", -1) + 1) % catalog.size.coerceAtLeast(1)
            prefs.edit().putInt("movie_widget_index", next).apply()
            return next
        }

        internal suspend fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_beyond_movie)
            val catalog = loadMovieCatalog(context)
            val prefs = context.getSharedPreferences("beyond_widget_catalog", Context.MODE_PRIVATE)
            val idx = prefs.getInt("movie_widget_index", 0).coerceIn(0, (catalog.size - 1).coerceAtLeast(0))
            val movie = catalog[idx]

            views.setTextViewText(R.id.widget_movie_title, movie.title)
            val meta = listOf(movie.year, movie.category).filter { it.isNotBlank() }.joinToString(" · ")
            views.setTextViewText(R.id.widget_movie_meta, meta.ifBlank { "Featured Movie" })

            val loadedBitmap = loadRemoteBitmap(context, movie.posterUrl)
            if (loadedBitmap != null) {
                views.setImageViewBitmap(R.id.widget_movie_banner, loadedBitmap)
            } else {
                val fallbackRes = when (idx % 3) {
                    0 -> R.drawable.brothers_poster
                    1 -> R.drawable.i_robot_poster
                    else -> R.drawable.sixth_sense_poster
                }
                views.setImageViewResource(R.id.widget_movie_banner, fallbackRes)
            }

            val watchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_WATCH_MOVIE_ID, movie.id)
                putExtra(EXTRA_WATCH_MOVIE_TITLE, movie.title)
                putExtra(EXTRA_WATCH_MOVIE_POSTER, movie.posterUrl ?: "")
                putExtra(EXTRA_WATCH_MOVIE_YEAR, movie.year)
                putExtra(EXTRA_WATCH_MOVIE_OVERVIEW, movie.overview)
            }
            val watchPi = PendingIntent.getActivity(
                context,
                600 + idx,
                watchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_movie_watch_btn, watchPi)
            views.setOnClickPendingIntent(R.id.widget_movie_root, watchPi)

            val nextIntent = Intent(context, BeyondMovieWidgetProvider::class.java).apply {
                action = ACTION_NEXT_MOVIE
            }
            val nextPi = PendingIntent.getBroadcast(
                context,
                620,
                nextIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_movie_next_btn, nextPi)

            return views
        }

        private suspend fun loadRemoteBitmap(context: Context, url: String?): Bitmap? {
            if (url.isNullOrBlank()) return null
            if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return null
            return withTimeoutOrNull(4500L) {
                runCatching {
                    val loader = Coil.imageLoader(context.applicationContext)
                    val req = ImageRequest.Builder(context)
                        .data(url)
                        .size(720, 400)
                        .allowHardware(false)
                        .build()
                    val res = loader.execute(req)
                    if (res is SuccessResult) {
                        (res.drawable as? BitmapDrawable)?.bitmap
                    } else {
                        null
                    }
                }.getOrNull()
            }
        }
    }
}
