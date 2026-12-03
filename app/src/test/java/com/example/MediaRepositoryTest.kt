package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.repository.MediaRepository
import com.example.data.stremio.AddonManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaRepositoryTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: MediaRepository
    private lateinit var repoScope: CoroutineScope

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        repository = MediaRepository(
            database = database,
            addonManager = AddonManager(database.addonDao(), scope = repoScope),
            scope = repoScope
        )
    }

    @After
    fun tearDown() {
        repoScope.cancel()
        database.close()
    }

    @Test
    fun testContinueWatchingStartsEmptyWithoutFakeItems() = runBlocking {
        val items = repository.continueWatching.first()
        assertTrue(items.isEmpty())
    }

    @Test
    fun testSaveAndRemoveWatchProgress() = runBlocking {
        val movie = MediaItem(
            id = "tt0133093",
            title = "The Matrix",
            type = MediaType.MOVIE,
            provider = "Cinemeta",
            year = "1999",
            category = "Sci-Fi"
        )
        repository.updateWatchProgress(movie, positionMs = 300_000L, durationMs = 1_200_000L)

        val saved = repository.continueWatching.first()
        assertEquals(1, saved.size)
        assertEquals("The Matrix", saved[0].title)
        assertEquals(0.25f, saved[0].progressFraction, 0.01f)

        repository.removeFromContinueWatching("tt0133093")
        val updated = repository.continueWatching.first()
        assertTrue(updated.isEmpty())
    }

    @Test
    fun testBookmarkTogglePersistsToProfile() = runBlocking {
        val show = MediaItem(
            id = "tt0944947",
            title = "Game of Thrones",
            type = MediaType.TV_SHOW,
            provider = "Cinemeta",
            year = "2011",
            category = "Drama"
        )

        val added = repository.toggleBookmark(show)
        assertTrue(added)
        assertTrue(repository.isBookmarked("tt0944947"))
        assertEquals(1, repository.bookmarks.first().size)

        val removed = repository.toggleBookmark(show)
        assertFalse(removed)
        assertFalse(repository.isBookmarked("tt0944947"))
        assertTrue(repository.bookmarks.first().isEmpty())
    }
}
