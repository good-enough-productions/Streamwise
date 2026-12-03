package com.example.util

import android.content.Context
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Transport abstraction for posting telemetry batches so tests can run offline.
 */
fun interface TelemetryTransport {
    fun postJson(url: String, jsonBody: String): Boolean
}

/**
 * Shared offline-first Android click, screen, and session telemetry tracker.
 * Buffers structured JSONL events locally and flushes batches to the Master Hub
 * `/api/feedback` endpoint (`category: "Usage Telemetry"`).
 */
class TelemetryTracker(
    private val queueFile: File,
    private val appName: String = "Streamwise",
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val endpointUrl: String = DEFAULT_ENDPOINT,
    private val transport: TelemetryTransport = DefaultHttpTransport(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val lock = Any()
    private var lastScreenName: String? = null
    private var lastScreenEnteredMs: Long = System.currentTimeMillis()

    fun trackLaunch(source: String = "foreground") {
        record(eventType = "LAUNCH", action = "app_open:$source", screen = lastScreenName ?: "Home")
    }

    fun trackScreen(screenName: String) {
        val now = System.currentTimeMillis()
        val prev = lastScreenName
        val dwellMs = if (prev != null && prev != screenName) now - lastScreenEnteredMs else null
        lastScreenName = screenName
        lastScreenEnteredMs = now
        record(
            eventType = "SCREEN",
            action = "view:$screenName",
            screen = screenName,
            durationMs = dwellMs,
            extra = if (prev != null && prev != screenName) mapOf("previous_screen" to prev) else emptyMap()
        )
    }

    fun trackClick(target: String, screen: String? = null, extra: Map<String, String> = emptyMap()) {
        record(
            eventType = "CLICK",
            action = target,
            screen = screen ?: lastScreenName ?: "Home",
            extra = extra
        )
    }

    fun trackError(action: String, message: String, screen: String? = null) {
        record(
            eventType = "ERROR",
            action = action,
            screen = screen ?: lastScreenName ?: "Home",
            error = message
        )
    }

    internal fun record(
        eventType: String,
        action: String,
        screen: String,
        durationMs: Long? = null,
        error: String? = null,
        extra: Map<String, String> = emptyMap()
    ) {
        val obj = JSONObject().apply {
            put("id", "at_${UUID.randomUUID().toString().replace("-", "").take(10)}")
            put("timestamp", isoNow())
            put("app", appName)
            put("event_type", eventType.uppercase(Locale.US))
            put("action", action.take(120))
            if (durationMs != null) put("duration_ms", durationMs)
            if (!error.isNullOrBlank()) put("error", error.take(300))
            val details = JSONObject().apply {
                put("screen", screen)
                put("version", appVersion)
                extra.forEach { (k, v) -> put(k, v) }
            }
            put("details", details)
        }

        val countAfterAppend = synchronized(lock) {
            queueFile.parentFile?.mkdirs()
            queueFile.appendText(obj.toString() + "\n")
            val lines = queueFile.readLines().filter { it.isNotBlank() }
            if (lines.size > MAX_QUEUE_LINES) {
                queueFile.writeText(lines.takeLast(MAX_QUEUE_LINES).joinToString("\n") + "\n")
                MAX_QUEUE_LINES
            } else {
                lines.size
            }
        }

        if (countAfterAppend >= AUTO_FLUSH_THRESHOLD) {
            flushAsync()
        }
    }

    fun flushAsync() {
        scope.launch {
            flushSync()
        }
    }

    fun flushSync(): Int {
        val lines = synchronized(lock) {
            if (!queueFile.exists()) return 0
            queueFile.readLines().filter { it.isNotBlank() }
        }
        if (lines.isEmpty()) return 0

        val batchLines = lines.take(MAX_BATCH_SIZE)
        val eventsArray = JSONArray()
        batchLines.forEach { line ->
            runCatching { JSONObject(line) }.getOrNull()?.let { eventsArray.put(it) }
        }
        if (eventsArray.length() == 0) return 0

        val batchId = "ab_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val feedbackJson = JSONObject().apply {
            put("batch_id", batchId)
            put("app", appName)
            put("events", eventsArray)
        }
        val payload = JSONObject().apply {
            put("selector", "telemetry:$appName:${lastScreenName ?: "Home"}")
            put("element_text", "${eventsArray.length()} Android event(s)")
            put("section", "App Telemetry: $appName")
            put("category", "Usage Telemetry")
            put("feedback", feedbackJson.toString())
            put("author", "Telemetry")
        }.toString()

        val sent = runCatching { transport.postJson(endpointUrl, payload) }.getOrDefault(false)
        if (!sent) return 0

        synchronized(lock) {
            val remaining = if (queueFile.exists()) {
                queueFile.readLines().filter { it.isNotBlank() }.drop(batchLines.size)
            } else {
                emptyList()
            }
            if (remaining.isEmpty()) {
                queueFile.writeText("")
            } else {
                queueFile.writeText(remaining.joinToString("\n") + "\n")
            }
        }
        return eventsArray.length()
    }

    fun queuedCount(): Int = synchronized(lock) {
        if (!queueFile.exists()) 0 else queueFile.readLines().count { it.isNotBlank() }
    }

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    private class DefaultHttpTransport : TelemetryTransport {
        override fun postJson(url: String, jsonBody: String): Boolean {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            return try {
                conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://dannyschmidgall.com/api/feedback"
        private const val MAX_QUEUE_LINES = 500
        private const val MAX_BATCH_SIZE = 20
        private const val AUTO_FLUSH_THRESHOLD = 5

        @Volatile
        private var instance: TelemetryTracker? = null

        fun getInstance(context: Context): TelemetryTracker {
            return instance ?: synchronized(this) {
                instance ?: TelemetryTracker(
                    queueFile = File(context.applicationContext.filesDir, "telemetry_queue.jsonl")
                ).also { instance = it }
            }
        }
    }
}
