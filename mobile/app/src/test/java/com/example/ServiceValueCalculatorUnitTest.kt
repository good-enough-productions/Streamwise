package com.example

import com.example.data.local.ProviderUsageStats
import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.model.StreamingProvider
import com.example.data.util.ServiceValueCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceValueCalculatorUnitTest {

    private val netflix = StreamingProvider(id = "netflix", name = "Netflix", costPerMonth = 15.49, isActive = true)
    private val hulu = StreamingProvider(id = "hulu", name = "Hulu", costPerMonth = 14.99, isActive = true)
    private val max = StreamingProvider(id = "max", name = "Max", costPerMonth = 15.99, isActive = true)

    @Test
    fun watchedHistoryCreditsServiceEvenWithoutWatchSessions() {
        val monthRange = 1_000_000L to 2_000_000L
        val watched = listOf(
            MediaItem(title = "Movie A", status = MediaStatus.WATCHED.name, providerIds = "netflix", watchedAt = 1_500_000L),
            MediaItem(title = "Movie B", status = MediaStatus.WATCHED.name, providerIds = "netflix", watchedAt = 1_600_000L)
        )
        val results = ServiceValueCalculator.calculateAll(
            activeProviders = listOf(netflix, max),
            monthlySessions = emptyList(),
            watchedItems = watched,
            watchlistItems = emptyList(),
            monthRange = monthRange
        )

        val netflixSummary = results.first { it.provider.id == "netflix" }
        assertEquals(2, netflixSummary.watchedTitleCount)
        assertTrue(netflixSummary.actualWatchedHours > 3.5)
        assertFalse(netflixSummary.isLowValueCandidate)
        assertEquals("Great Value", netflixSummary.valueVerdictLabelSafe())

        val maxSummary = results.first { it.provider.id == "max" }
        assertEquals(0, maxSummary.watchedTitleCount)
        assertTrue(maxSummary.isLowValueCandidate)
    }

    @Test
    fun watchlistPriorityPreventsFalseLowValueFlag() {
        val monthRange = 1_000_000L to 2_000_000L
        val watchlist = listOf(
            MediaItem(title = "Starred 1", status = MediaStatus.WATCHLIST.name, providerIds = "hulu", isStarred = true),
            MediaItem(title = "Starred 2", status = MediaStatus.WATCHLIST.name, providerIds = "hulu", isStarred = true)
        )
        val results = ServiceValueCalculator.calculateAll(
            activeProviders = listOf(hulu),
            monthlySessions = listOf(ProviderUsageStats("hulu", "Hulu", 14.99, true, 0L)),
            watchedItems = emptyList(),
            watchlistItems = watchlist,
            monthRange = monthRange
        )
        val huluSummary = results.first()
        assertEquals("Queue Ready", huluSummary.verdictLabel)
        assertFalse(huluSummary.isLowValueCandidate)
    }

    private fun com.example.data.util.ServiceValueSummary.valueVerdictLabelSafe() = verdictLabel
}
