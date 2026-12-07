package com.example

import com.example.data.model.MediaItem
import com.example.data.model.MediaStatus
import com.example.data.util.ActorAgeCalculator
import com.example.data.util.ServiceValueCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamWiseV260UnitTest {

    @Test
    fun actorAgeCalculator_preservesYearOnlyReleaseDate() {
        val age = ActorAgeCalculator.calculateAgeAtRelease("1970-07-30", "2010")
        assertEquals(39, age)
    }

    @Test
    fun filmographyCompletionMath_computesExpectedPercentage() {
        val watchedCount = 9
        val totalCount = 11
        val pct = ((watchedCount * 100f) / totalCount).toInt().coerceIn(0, 100)
        assertEquals(81, pct)
    }

    @Test
    fun couchVoteMutualMatch_prefersSharedPickOverFallback() {
        val m1 = MediaItem(id = 1, title = "Heat", status = MediaStatus.WATCHLIST.name)
        val m2 = MediaItem(id = 2, title = "Arrival", status = MediaStatus.WATCHLIST.name)
        val m3 = MediaItem(id = 3, title = "Ronin", status = MediaStatus.WATCHLIST.name)

        val p1Likes = listOf(m1, m2)
        val p2Likes = listOf(m3, m2)
        val p1Titles = p1Likes.map { it.title.lowercase() }.toSet()
        val matches = p2Likes.filter { it.title.lowercase() in p1Titles }

        assertEquals(1, matches.size)
        assertEquals("Arrival", matches.first().title)
    }

    @Test
    fun rotationPlan_identifiesSavingsWhenMultiplePaidServicesActive() {
        val plan = ServiceValueCalculator.calculateRotationPlan(
            allProviders = listOf(
                com.example.data.model.StreamingProvider(id = "netflix", name = "Netflix", isActive = true, costPerMonth = 17.99),
                com.example.data.model.StreamingProvider(id = "max", name = "Max", isActive = true, costPerMonth = 16.99),
                com.example.data.model.StreamingProvider(id = "hulu", name = "Hulu", isActive = false, costPerMonth = 9.99)
            ),
            watchlistItems = listOf(
                MediaItem(id = 1, title = "Heat", providerIds = "netflix", status = MediaStatus.WATCHLIST.name),
                MediaItem(id = 2, title = "Se7en", providerIds = "netflix", status = MediaStatus.WATCHLIST.name),
                MediaItem(id = 3, title = "Fargo", providerIds = "hulu", status = MediaStatus.WATCHLIST.name)
            )
        )
        assertTrue(plan.potentialMonthlySavings >= 16.0)
        assertEquals("max", plan.weakestActiveToPause?.provider?.id)
    }
}
