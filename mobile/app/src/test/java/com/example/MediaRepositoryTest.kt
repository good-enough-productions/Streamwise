package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.repository.MediaRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * In-memory Room + MediaRepository integration tests.
 * Verifies real SQL queries, Flow emissions, starring, status filtering, and deduplication.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: MediaRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MediaRepository(db.mediaDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun insertAndRetrieveMediaItem_roundTripsCleanly() = runBlocking {
        val item = MediaItem(
            title = "Heat",
            status = MediaStatus.WATCHLIST.name,
            tmdbId = "949",
            releaseDate = "1995-12-15",
            providerIds = "netflix,hulu"
        )
        val id = repository.insertMediaItem(item)
        val loaded = repository.getMediaItemById(id)

        assertNotNull(loaded)
        assertEquals("Heat", loaded!!.title)
        assertEquals("949", loaded.tmdbId)
        assertEquals(listOf("netflix", "hulu"), loaded.providersList)
    }

    @Test
    fun updateStarredStatus_updatesCountAndEntity() = runBlocking {
        val id1 = repository.insertMediaItem(
            MediaItem(title = "The Matrix", status = MediaStatus.WATCHLIST.name, isStarred = false)
        )
        val id2 = repository.insertMediaItem(
            MediaItem(title = "Inception", status = MediaStatus.WATCHED.name, isStarred = true)
        )

        repository.updateStarredStatus(id1, true)
        val updated = repository.getMediaItemById(id1)
        assertTrue(updated?.isStarred == true)

        // Only non-WATCHED starred items count toward starredWatchlistCount
        val starredWatchlistCount = db.mediaDao().getStarredWatchlistCount()
        assertEquals(1, starredWatchlistCount)
        assertNotNull(repository.getMediaItemById(id2))
    }

    @Test
    fun getMediaByStatus_filtersWatchlistVsWatched() = runBlocking {
        repository.insertMediaItem(MediaItem(title = "Dune", status = MediaStatus.WATCHLIST.name))
        repository.insertMediaItem(MediaItem(title = "Alien", status = MediaStatus.WATCHED.name))

        val watchlist = repository.getMediaByStatus(MediaStatus.WATCHLIST).first()
        val watched = repository.getMediaByStatus(MediaStatus.WATCHED).first()

        assertEquals(1, watchlist.size)
        assertEquals("Dune", watchlist.first().title)
        assertEquals(1, watched.size)
        assertEquals("Alien", watched.first().title)
    }

    @Test
    fun deduplicateMediaItems_mergesDuplicatesAndPreservesUserMetadata() = runBlocking {
        repository.insertMediaItem(
            MediaItem(
                title = "The Abyss",
                status = MediaStatus.WATCHLIST.name,
                releaseDate = "1989-08-09",
                userNotes = "Extended cut"
            )
        )
        repository.insertMediaItem(
            MediaItem(
                title = "The Abyss",
                status = MediaStatus.WATCHED.name,
                releaseDate = "1989-08-09",
                isStarred = true,
                providerIds = "hulu"
            )
        )

        val deletedCount = repository.deduplicateMediaItems()
        val remaining = db.mediaDao().getAllMediaItemsList()

        assertEquals(1, deletedCount)
        assertEquals(1, remaining.size)
        val merged = remaining.first()
        assertEquals(MediaStatus.WATCHED.name, merged.status)
        assertTrue(merged.isStarred)
        assertTrue(merged.userNotes?.contains("Extended cut") == true)
    }

    @Test
    fun newlyArrivedWatchlistItems_queriesAndAcknowledgesCleanly() = runBlocking {
        val now = System.currentTimeMillis()
        val id1 = repository.insertMediaItem(
            MediaItem(
                title = "Arrival",
                status = MediaStatus.WATCHLIST.name,
                providerIds = "netflix,hulu",
                previousProviderIds = "hulu",
                newlyArrivedAt = now
            )
        )
        repository.insertMediaItem(
            MediaItem(
                title = "Already Watched",
                status = MediaStatus.WATCHED.name,
                providerIds = "netflix",
                previousProviderIds = "",
                newlyArrivedAt = now
            )
        )

        val arrived = repository.newlyArrivedWatchlistItems.first()
        assertEquals(1, arrived.size)
        assertEquals("Arrival", arrived.first().title)
        assertEquals(listOf("netflix"), arrived.first().newlyAddedProviderIds)

        repository.acknowledgeNewlyArrived(id1)
        val afterAck = repository.newlyArrivedWatchlistItems.first()
        assertTrue(afterAck.isEmpty())
    }
}
