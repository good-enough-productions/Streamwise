package com.example.data.util

import com.example.data.local.ProviderUsageStats
import com.example.data.model.MediaItem
import com.example.data.model.StreamingProvider
import java.util.Calendar

data class ServiceValueSummary(
    val provider: StreamingProvider,
    val actualWatchedHours: Double,
    val watchedTitleCount: Int,
    val sessionMinutes: Long,
    val actualCostPerHour: Double,
    val priorityQueueCount: Int,
    val totalQueueCount: Int,
    val verdictLabel: String,
    val isLowValueCandidate: Boolean
)

data class PausedServiceSwapCandidate(
    val provider: StreamingProvider,
    val priorityQueueCount: Int,
    val totalQueueCount: Int
)

data class SubscriptionRotationPlan(
    val rankedActive: List<ServiceValueSummary>,
    val paidActive: List<ServiceValueSummary>,
    val rankedPaused: List<PausedServiceSwapCandidate>,
    val bestActiveToKeep: ServiceValueSummary?,
    val weakestActiveToPause: ServiceValueSummary?,
    val bestPausedSwap: PausedServiceSwapCandidate?,
    val totalMonthlySpend: Double,
    val potentialMonthlySavings: Double,
    val annualSavings: Double,
    val totalActiveQueued: Int
)

/**
 * Computes blended service value using BOTH:
 * 1. Actual Watched History this month (Letterboxd / Marked Watched + WatchSessions, deduplicated)
 * 2. Watchlist Queue Depth (Priority + Total available titles)
 *
 * Multi-night viewing (watching 45m tonight and logging the 110m film tomorrow) balances out
 * naturally over a monthly billing window without requiring manual per-night timestamps.
 */
object ServiceValueCalculator {

    private const val DEFAULT_FILM_MINUTES = 110L

    fun currentMonthRange(nowMs: Long = System.currentTimeMillis()): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        return start to (cal.timeInMillis - 1L)
    }

    fun calculateAll(
        activeProviders: List<StreamingProvider>,
        monthlySessions: List<ProviderUsageStats>,
        watchedItems: List<MediaItem>,
        watchlistItems: List<MediaItem>,
        monthRange: Pair<Long, Long> = currentMonthRange()
    ): List<ServiceValueSummary> {
        val (monthStart, monthEnd) = monthRange
        val sessionMap = monthlySessions.associateBy { it.providerId.lowercase() }
        val thisMonthWatched = watchedItems.filter { item ->
            val ts = item.watchedAt ?: 0L
            ts in monthStart..monthEnd
        }

        return activeProviders.map { provider ->
            val pid = provider.id.lowercase()
            val sessionStat = sessionMap[pid]
            val sessionMinutes = sessionStat?.totalMinutes ?: 0L

            val matchedWatchedThisMonth = thisMonthWatched.filter { item ->
                item.providersList.any { p ->
                    p.equals(pid, ignoreCase = true) || p.contains(provider.name, ignoreCase = true)
                }
            }
            val inferredWatchedMinutes = matchedWatchedThisMonth.size.toLong() * DEFAULT_FILM_MINUTES

            // Use the greater of explicit WatchSessions or Watched-history runtime so multi-night
            // or Letterboxd-synced watches are credited without double-counting the same film.
            val effectiveMinutes = maxOf(sessionMinutes, inferredWatchedMinutes)
            val actualHours = effectiveMinutes / 60.0
            val actualCostPerHour = if (actualHours > 0.0) provider.costPerMonth / actualHours else provider.costPerMonth

            val queueMatches = watchlistItems.filter { item ->
                item.providersList.any { p ->
                    p.equals(pid, ignoreCase = true) || p.contains(provider.name, ignoreCase = true)
                }
            }
            val priorityCount = queueMatches.count { it.isStarred }
            val totalQueue = queueMatches.size

            val verdict: String
            val isLowValue: Boolean
            when {
                provider.costPerMonth <= 0.0 -> {
                    verdict = "Free Tier"
                    isLowValue = false
                }
                actualHours >= 3.0 || (actualHours > 0.0 && actualCostPerHour <= 4.5) -> {
                    verdict = "Great Value"
                    isLowValue = false
                }
                actualHours > 0.0 -> {
                    verdict = "Active"
                    isLowValue = false
                }
                priorityCount >= 2 || totalQueue >= 5 -> {
                    verdict = "Queue Ready"
                    isLowValue = false
                }
                else -> {
                    verdict = "LOW VALUE"
                    isLowValue = true
                }
            }

            ServiceValueSummary(
                provider = provider,
                actualWatchedHours = actualHours,
                watchedTitleCount = matchedWatchedThisMonth.size,
                sessionMinutes = effectiveMinutes,
                actualCostPerHour = actualCostPerHour,
                priorityQueueCount = priorityCount,
                totalQueueCount = totalQueue,
                verdictLabel = verdict,
                isLowValueCandidate = isLowValue
            )
        }.sortedWith(
            compareByDescending<ServiceValueSummary> { it.isLowValueCandidate }
                .thenByDescending { it.actualCostPerHour }
        )
    }

    /**
     * Single source of truth for subscription rotation & savings math across Tonight and My Subs.
     * Ranks active paid services by watchlist depth (tie-breaking on Up Next count, then lower cost)
     * so every tab displays the exact same monthly savings and swap recommendation.
     */
    fun calculateRotationPlan(
        allProviders: List<StreamingProvider>,
        watchlistItems: List<MediaItem>,
        monthlySessions: List<ProviderUsageStats> = emptyList(),
        watchedItems: List<MediaItem> = emptyList(),
        monthRange: Pair<Long, Long> = currentMonthRange()
    ): SubscriptionRotationPlan {
        val activeSubscribed = allProviders.filter { it.isActive }
        val inactiveProviders = allProviders.filter { !it.isActive }
        val totalMonthlySpend = activeSubscribed.sumOf { it.costPerMonth }

        val summaries = calculateAll(
            activeProviders = activeSubscribed,
            monthlySessions = monthlySessions,
            watchedItems = watchedItems,
            watchlistItems = watchlistItems,
            monthRange = monthRange
        )

        val rankedActive = summaries.sortedWith(
            compareByDescending<ServiceValueSummary> { it.totalQueueCount }
                .thenByDescending { it.priorityQueueCount }
                .thenBy { it.provider.costPerMonth }
        )

        val rankedPaused = inactiveProviders.map { provider ->
            val matches = watchlistItems.filter { item ->
                item.providersList.any { p ->
                    p.equals(provider.id, ignoreCase = true) || p.contains(provider.name, ignoreCase = true)
                }
            }
            PausedServiceSwapCandidate(
                provider = provider,
                priorityQueueCount = matches.count { it.isStarred },
                totalQueueCount = matches.size
            )
        }.sortedWith(
            compareByDescending<PausedServiceSwapCandidate> { it.totalQueueCount }
                .thenByDescending { it.priorityQueueCount }
                .thenBy { it.provider.costPerMonth }
        )

        val paidActive = rankedActive.filter { it.provider.costPerMonth > 0.0 }
        val bestActiveToKeep = paidActive.firstOrNull()
        val weakestActiveToPause = if (paidActive.size > 1) paidActive.lastOrNull() else null
        val bestPausedSwap = rankedPaused.firstOrNull { it.provider.costPerMonth > 0.0 && it.totalQueueCount > 0 }

        val paidSpend = paidActive.sumOf { it.provider.costPerMonth }
        val potentialMonthlySavings = if (paidActive.size > 1 && bestActiveToKeep != null) {
            (paidSpend - bestActiveToKeep.provider.costPerMonth).coerceAtLeast(0.0)
        } else 0.0

        val totalActiveQueued = watchlistItems.count { item ->
            item.providersList.any { p ->
                activeSubscribed.any { it.id.equals(p, ignoreCase = true) || p.contains(it.name, ignoreCase = true) }
            }
        }

        return SubscriptionRotationPlan(
            rankedActive = rankedActive,
            paidActive = paidActive,
            rankedPaused = rankedPaused,
            bestActiveToKeep = bestActiveToKeep,
            weakestActiveToPause = weakestActiveToPause,
            bestPausedSwap = bestPausedSwap,
            totalMonthlySpend = totalMonthlySpend,
            potentialMonthlySavings = potentialMonthlySavings,
            annualSavings = potentialMonthlySavings * 12.0,
            totalActiveQueued = totalActiveQueued
        )
    }
}
