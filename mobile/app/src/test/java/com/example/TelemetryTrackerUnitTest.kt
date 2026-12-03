package com.example

import com.example.util.TelemetryTracker
import com.example.util.TelemetryTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TelemetryTrackerUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun trackAndFlush_buffersOfflineAndClearsOnSuccess() {
        val queueFile = tempFolder.newFile("telemetry_queue.jsonl")
        val postedPayloads = mutableListOf<String>()
        var shouldSucceed = false

        val tracker = TelemetryTracker(
            queueFile = queueFile,
            appName = "Streamwise",
            appVersion = "1.0.0",
            transport = TelemetryTransport { _, body ->
                postedPayloads.add(body)
                shouldSucceed
            },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        tracker.trackLaunch("cold")
        tracker.trackScreen("Watchlist")
        tracker.trackClick("open_triage", screen = "Watchlist")
        assertEquals(3, tracker.queuedCount())

        // Offline failure preserves queued events
        val failedSent = tracker.flushSync()
        assertEquals(0, failedSent)
        assertEquals(3, tracker.queuedCount())

        // Subsequent flush succeeds and clears queue
        shouldSucceed = true
        val sentCount = tracker.flushSync()
        assertEquals(3, sentCount)
        assertEquals(0, tracker.queuedCount())

        val envelope = JSONObject(postedPayloads.last())
        assertEquals("Usage Telemetry", envelope.getString("category"))
        val batch = JSONObject(envelope.getString("feedback"))
        assertEquals(3, batch.getJSONArray("events").length())
        assertTrue(batch.getString("batch_id").startsWith("ab_"))
    }
}
