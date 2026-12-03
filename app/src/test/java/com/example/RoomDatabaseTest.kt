package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BookmarkEntity
import com.example.data.local.WatchProgressEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomDatabaseTest {

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun testSaveAndRetrieveWatchProgress() = runBlocking {
        val entity = WatchProgressEntity(
            mediaId = "severance_s1e2",
            title = "Severance",
            lastPositionMs = 2160000L,
            totalDurationMs = 3180000L,
            progressFraction = 0.68f
        )
        database.watchProgressDao().saveProgress(entity)

        val retrieved = database.watchProgressDao().getProgress("severance_s1e2")
        assertNotNull(retrieved)
        assertEquals(2160000L, retrieved?.lastPositionMs)
        assertEquals(0.68f, retrieved?.progressFraction ?: 0f, 0.01f)
    }

    @Test
    fun testBookmarkOperations() = runBlocking {
        val bookmark = BookmarkEntity(
            mediaId = "i_robot",
            title = "I, Robot",
            category = "Sci-Fi",
            type = "MOVIE"
        )
        database.bookmarkDao().addBookmark(bookmark)

        assertTrue(database.bookmarkDao().isBookmarked("i_robot"))

        val all = database.bookmarkDao().getAllBookmarks().first()
        assertEquals(1, all.size)
        assertEquals("I, Robot", all[0].title)

        database.bookmarkDao().removeBookmark("i_robot")
        assertFalse(database.bookmarkDao().isBookmarked("i_robot"))
    }
}
