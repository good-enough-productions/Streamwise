package com.example.data.remote

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class CloudServiceState(
    val id: String,
    val name: String,
    val monthlyPrice: Double,
    val active: Boolean,
    val free: Boolean,
    val color: String,
    val updatedAt: Long
)

data class ThrownTvItem(
    val timestamp: String,
    val title: String,
    val provider: String,
    val providerId: String,
    val url: String = "",
    val targetTv: String = "living_room"
)

/**
 * Dual-path client for Streamwise's "Sent to TV" shelf:
 * 1. Primary: $0/mo Cloud TV Queue via Apps Script ledger (`?action=getTvQueue`) — works anywhere with zero home PC setup.
 * 2. Optional Smart Home power-up: local LAN TV Bridge (`scripts/tv_watch_monitor.py` on port 8787).
 */
object TvQueueBridgeClient {
    private const val TAG = "TvQueueBridgeClient"
    private const val CONNECT_TIMEOUT_MS = 1800
    private const val READ_TIMEOUT_MS = 2200
    private const val CLOUD_TIMEOUT_MS = 4000

    fun normalizeBridgeBaseUrl(rawHost: String): String? {
        val trimmed = rawHost.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return try {
            val parsed = URL(withScheme)
            val host = parsed.host
            if (host.isNullOrBlank()) return null
            val port = if (parsed.port > 0 && parsed.port != 11434) parsed.port else 8787
            "${parsed.protocol}://$host:$port"
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchCloudTvQueue(webhookUrl: String?): List<ThrownTvItem> = withContext(Dispatchers.IO) {
        val base = webhookUrl?.trim().orEmpty()
        if (base.isBlank() || !base.startsWith("http")) return@withContext emptyList()
        val sep = if (base.contains("?")) "&" else "?"
        val target = "$base${sep}action=getTvQueue"
        try {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CLOUD_TIMEOUT_MS
                readTimeout = CLOUD_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                return@withContext parseQueueJson(body)
            }
            conn.disconnect()
        } catch (e: Exception) {
            Log.d(TAG, "Cloud TV queue fetch failed: ${e.message}")
        }
        emptyList()
    }

    suspend fun fetchMergedTvQueue(
        cloudWebhookUrl: String?,
        lanHosts: List<String> = emptyList()
    ): List<ThrownTvItem> = withContext(Dispatchers.IO) {
        val cloudItems = fetchCloudTvQueue(cloudWebhookUrl)
        val lanItems = if (lanHosts.isNotEmpty()) fetchThrownQueue(lanHosts) else emptyList()
        val seen = mutableSetOf<String>()
        val merged = mutableListOf<ThrownTvItem>()
        for (item in (lanItems + cloudItems)) {
            val key = item.title.trim().lowercase()
            if (key.isNotBlank() && seen.add(key)) {
                merged.add(item)
            }
        }
        merged.take(20)
    }

    suspend fun fetchThrownQueue(candidateHosts: List<String>): List<ThrownTvItem> = withContext(Dispatchers.IO) {
        val baseUrls = candidateHosts
            .mapNotNull { normalizeBridgeBaseUrl(it) }
            .distinct()

        for (baseUrl in baseUrls) {
            try {
                val conn = (URL("$baseUrl/tv-queue").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()
                    return@withContext parseQueueJson(body)
                }
                conn.disconnect()
            } catch (e: Exception) {
                Log.d(TAG, "TV bridge unreachable at $baseUrl: ${e.message}")
            }
        }
        emptyList()
    }

    internal fun parseQueueJson(rawJson: String): List<ThrownTvItem> {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("items") ?: return emptyList()
            val out = mutableListOf<ThrownTvItem>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue
                val norm = title.lowercase()
                if (!seen.add(norm)) continue
                out.add(
                    ThrownTvItem(
                        timestamp = obj.optString("timestamp", ""),
                        title = title,
                        provider = obj.optString("provider", "Streaming"),
                        providerId = obj.optString("provider_id", ""),
                        url = obj.optString("url", ""),
                        targetTv = obj.optString("target_tv", "living_room")
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchCloudServices(webhookUrl: String?): List<CloudServiceState> = withContext(Dispatchers.IO) {
        val base = webhookUrl?.trim().orEmpty()
        if (base.isBlank() || !base.startsWith("http")) return@withContext emptyList()
        val sep = if (base.contains("?")) "&" else "?"
        val target = "$base${sep}action=getServices"
        try {
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CLOUD_TIMEOUT_MS
                readTimeout = CLOUD_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                return@withContext parseServicesJson(body)
            }
            conn.disconnect()
        } catch (e: Exception) {
            Log.d(TAG, "Cloud services fetch failed: ${e.message}")
        }
        emptyList()
    }

    suspend fun pushCloudServices(webhookUrl: String?, services: List<CloudServiceState>): Boolean = withContext(Dispatchers.IO) {
        val base = webhookUrl?.trim().orEmpty()
        if (base.isBlank() || !base.startsWith("http") || services.isEmpty()) return@withContext false
        try {
            val arr = JSONArray()
            for (s in services) {
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("monthlyPrice", s.monthlyPrice)
                    put("active", s.active)
                    put("free", s.free)
                    put("color", s.color)
                    put("updatedAt", s.updatedAt)
                })
            }
            val payload = JSONObject().apply {
                put("action", "syncServices")
                put("services", arr)
            }.toString()
            val conn = (URL(base).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                instanceFollowRedirects = true
                doOutput = true
                connectTimeout = CLOUD_TIMEOUT_MS
                readTimeout = CLOUD_TIMEOUT_MS
                setRequestProperty("Content-Type", "text/plain;charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..299
        } catch (e: Exception) {
            Log.d(TAG, "Cloud services push failed: ${e.message}")
            false
        }
    }

    internal fun parseServicesJson(rawJson: String): List<CloudServiceState> {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("services") ?: return emptyList()
            val out = mutableListOf<CloudServiceState>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim().lowercase()
                if (id.isBlank()) continue
                out.add(
                    CloudServiceState(
                        id = id,
                        name = obj.optString("name", id),
                        monthlyPrice = obj.optDouble("monthlyPrice", 0.0),
                        active = obj.optBoolean("active", false),
                        free = obj.optBoolean("free", false),
                        color = obj.optString("color", "#38bdf8"),
                        updatedAt = obj.optLong("updatedAt", 0L)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }
}
