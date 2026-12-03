package com.example.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.MediaItem
import com.example.data.model.StreamingProvider
import com.example.data.model.WatchSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

@Database(
    entities = [MediaItem::class, StreamingProvider::class, WatchSession::class],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context, scope: CoroutineScope): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "stream_manager_database"
                )
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
                .fallbackToDestructiveMigration()
                .addCallback(DatabaseCallback(context.applicationContext, scope))
                .build()
                INSTANCE = instance
                instance
            }
        }

        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN trivia TEXT")
            }
        }

        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN userNotes TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN importSource TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN genres TEXT")
            }
        }

        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("INSERT OR IGNORE INTO streaming_providers (id, name, costPerMonth, isActive, updatedAt) VALUES ('tubi', 'Tubi', 0.0, 1, ${System.currentTimeMillis()})")
                db.execSQL("INSERT OR IGNORE INTO streaming_providers (id, name, costPerMonth, isActive, updatedAt) VALUES ('freevee', 'Freevee', 0.0, 1, ${System.currentTimeMillis()})")
                db.execSQL("INSERT OR IGNORE INTO streaming_providers (id, name, costPerMonth, isActive, updatedAt) VALUES ('pluto', 'Pluto TV', 0.0, 1, ${System.currentTimeMillis()})")
            }
        }

        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN watchedAt INTEGER")
            }
        }

        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE streaming_providers ADD COLUMN subscribedSince INTEGER")
                db.execSQL("ALTER TABLE streaming_providers ADD COLUMN planName TEXT")
                db.execSQL("ALTER TABLE streaming_providers ADD COLUMN renewalDayOfMonth INTEGER")
                db.execSQL("ALTER TABLE streaming_providers ADD COLUMN notes TEXT")

                val now = System.currentTimeMillis()
                val expanded = listOf(
                    Triple("paramount", "Paramount+", 5.99),
                    Triple("peacock", "Peacock", 5.99),
                    Triple("criterion", "Criterion Channel", 10.99),
                    Triple("mubi", "MUBI", 14.99),
                    Triple("shudder", "Shudder", 6.99),
                    Triple("starz", "Starz", 9.99),
                    Triple("britbox", "BritBox", 8.99),
                    Triple("amc", "AMC+", 8.99),
                    Triple("kanopy", "Kanopy", 0.0),
                    Triple("hoopla", "Hoopla", 0.0)
                )
                for ((id, name, cost) in expanded) {
                    db.execSQL("INSERT OR IGNORE INTO streaming_providers (id, name, costPerMonth, isActive, updatedAt) VALUES ('$id', '$name', $cost, 0, $now)")
                }
            }
        }

        private val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN releaseDate TEXT")
            }
        }

        private val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Purge non-movie podcast discussions from Watchlist and trim oversized text columns
                db.execSQL("DELETE FROM media_items WHERE status = 'WATCHLIST' AND (tmdbId IS NULL OR tmdbId = '')")
                db.execSQL("UPDATE media_items SET userNotes = substr(userNotes, 1, 300) WHERE length(userNotes) > 300")
                db.execSQL("UPDATE media_items SET overview = substr(overview, 1, 300) WHERE length(overview) > 300")
                db.execSQL("UPDATE media_items SET trivia = NULL WHERE trivia IS NOT NULL")
            }
        }

        private val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN isStarred INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN previousProviderIds TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN newlyArrivedAt INTEGER NOT NULL DEFAULT 0")
            }
        }
    }

    private class DatabaseCallback(
        private val context: Context,
        private val scope: CoroutineScope
    ) : RoomDatabase.Callback() {
        private val isSeeding = java.util.concurrent.atomic.AtomicBoolean(false)

        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            INSTANCE?.let { database ->
                scope.launch(Dispatchers.IO) {
                    populateInitialProvidersAndLetterboxdData(database.mediaDao())
                }
            }
        }

        override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
            super.onDestructiveMigration(db)
            INSTANCE?.let { database ->
                scope.launch(Dispatchers.IO) {
                    populateInitialProvidersAndLetterboxdData(database.mediaDao())
                }
            }
        }

        override fun onOpen(db: SupportSQLiteDatabase) {
            super.onOpen(db)
            try {
                // Only purge legacy unlinked auto-imported podcast entries — NEVER delete Letterboxd/user watchlist titles!
                db.execSQL("DELETE FROM media_items WHERE status = 'WATCHLIST' AND (tmdbId IS NULL OR tmdbId = '') AND importSource LIKE 'Podcast%'")
                db.execSQL("UPDATE media_items SET userNotes = substr(userNotes, 1, 300) WHERE length(userNotes) > 300")
                db.execSQL("UPDATE media_items SET overview = substr(overview, 1, 300) WHERE length(overview) > 300")
                db.execSQL("UPDATE media_items SET trivia = NULL WHERE trivia IS NOT NULL")
                db.execSQL("UPDATE media_items SET imageUrl = NULL WHERE length(imageUrl) > 1000")
                db.execSQL("UPDATE media_items SET sharedUrl = NULL WHERE length(sharedUrl) > 1000")
            } catch (e: Exception) {
                Log.e("AppDatabase", "Error during onOpen integrity scrub", e)
            }
            INSTANCE?.let { database ->
                scope.launch(Dispatchers.IO) {
                    val prefs = context.getSharedPreferences("user_preferences", Context.MODE_PRIVATE)
                    val hasSeededCsv = prefs.getBoolean("has_seeded_initial_csv", false)
                    val totalCount = database.mediaDao().getMediaItemCount()
                    // Only seed bundled CSVs on initial/empty DB so user-deleted Watchlist items NEVER resurrect on reopen
                    if (!hasSeededCsv || totalCount == 0) {
                        populateInitialProvidersAndLetterboxdData(database.mediaDao())
                        prefs.edit().putBoolean("has_seeded_initial_csv", true).apply()
                    }
                    // Ensure all 19 streaming providers exist in database
                    val existing = database.mediaDao().getAllStreamingProviders().map { it.id }.toSet()
                    val missing = DEFAULT_STREAMING_PROVIDERS.filter { !existing.contains(it.id) }
                    if (missing.isNotEmpty()) {
                        database.mediaDao().insertStreamingProviders(missing)
                        Log.d("AppDatabase", "Seeded ${missing.size} missing streaming providers on database open.")
                    }
                    val removed = database.mediaDao().deduplicateMediaItems()
                    if (removed > 0) {
                        Log.d("AppDatabase", "Cleaned up $removed duplicate media items on database open.")
                    }
                    backfillMissingReleaseDates(database.mediaDao(), context)
                }
            }
        }

        private val DEFAULT_STREAMING_PROVIDERS = listOf(
            StreamingProvider("netflix", "Netflix", costPerMonth = 15.49, isActive = true),
            StreamingProvider("hulu", "Hulu", costPerMonth = 14.99, isActive = true),
            StreamingProvider("max", "Max (HBO)", costPerMonth = 15.99, isActive = true),
            StreamingProvider("disney", "Disney+", costPerMonth = 13.99, isActive = true),
            StreamingProvider("prime", "Prime Video", costPerMonth = 8.99, isActive = true),
            StreamingProvider("apple", "Apple TV+", costPerMonth = 9.99, isActive = false),
            StreamingProvider("paramount", "Paramount+", costPerMonth = 5.99, isActive = false),
            StreamingProvider("peacock", "Peacock", costPerMonth = 5.99, isActive = false),
            StreamingProvider("criterion", "Criterion Channel", costPerMonth = 10.99, isActive = false),
            StreamingProvider("mubi", "MUBI", costPerMonth = 14.99, isActive = false),
            StreamingProvider("shudder", "Shudder", costPerMonth = 6.99, isActive = false),
            StreamingProvider("starz", "Starz", costPerMonth = 9.99, isActive = false),
            StreamingProvider("britbox", "BritBox", costPerMonth = 8.99, isActive = false),
            StreamingProvider("amc", "AMC+", costPerMonth = 8.99, isActive = false),
            StreamingProvider("tubi", "Tubi", costPerMonth = 0.0, isActive = true),
            StreamingProvider("freevee", "Freevee", costPerMonth = 0.0, isActive = true),
            StreamingProvider("pluto", "Pluto TV", costPerMonth = 0.0, isActive = true),
            StreamingProvider("kanopy", "Kanopy", costPerMonth = 0.0, isActive = true),
            StreamingProvider("hoopla", "Hoopla", costPerMonth = 0.0, isActive = true)
        )

        private suspend fun populateInitialProvidersAndLetterboxdData(dao: MediaDao) {
            if (!isSeeding.compareAndSet(false, true)) {
                Log.d("AppDatabase", "Database seeding already in progress. Skipping redundant concurrent execution.")
                return
            }
            try {
                dao.insertStreamingProviders(DEFAULT_STREAMING_PROVIDERS)

                val existingList = dao.getAllMediaItemsList()
                val existingByTitleYear = mutableMapOf<String, MediaItem>()
                val existingByTitle = mutableMapOf<String, MediaItem>()
                for (item in existingList) {
                    val norm = item.title.trim().lowercase()
                    if (norm.isBlank()) continue
                    val yr = item.releaseDate?.take(4)?.takeIf { it.length == 4 } ?: ""
                    if (yr.isNotBlank()) {
                        existingByTitleYear["$norm|$yr"] = item
                    }
                    val prev = existingByTitle[norm]
                    if (prev == null || (prev.status != com.example.data.model.MediaStatus.WATCHED.name && item.status == com.example.data.model.MediaStatus.WATCHED.name)) {
                        existingByTitle[norm] = item
                    }
                }

                Log.d("AppDatabase", "Seeding initial Letterboxd watch list entries from CSV...")
                val seedMetaMap = loadWatchlistSeedMetadata(context)
                val watchlistRows = parseCsv(context, "watchlist.csv")
                val watchlistItems = watchlistRows
                    .filter { row ->
                        val norm = row.name.trim().lowercase()
                        val yr = row.year.trim().take(4)
                        val tyKey = if (yr.length == 4) "$norm|$yr" else ""
                        norm.isNotEmpty() &&
                            (tyKey.isEmpty() || !existingByTitleYear.containsKey(tyKey)) &&
                            !existingByTitle.containsKey(norm)
                    }
                    .map { row ->
                        val norm = row.name.trim().lowercase()
                        val meta = seedMetaMap[norm]
                        val item = MediaItem(
                            title = row.name,
                            sharedUrl = row.uri,
                            status = com.example.data.model.MediaStatus.WATCHLIST.name,
                            addedAt = parseDateToTimestamp(row.date),
                            tmdbId = meta?.tmdbId?.ifBlank { null },
                            imageUrl = meta?.posterUrl?.ifBlank { null },
                            providerIds = meta?.providerIds?.ifBlank { null },
                            userNotes = row.notes,
                            importSource = row.source ?: "Letterboxd CSV",
                            releaseDate = row.year.takeIf { it.isNotBlank() },
                            overview = "Queued from your Letterboxd watchlist."
                        )
                        val yr = row.year.trim().take(4)
                        if (yr.length == 4) existingByTitleYear["$norm|$yr"] = item
                        existingByTitle[norm] = item
                        item
                    }
                if (watchlistItems.isNotEmpty()) {
                    dao.insertMediaItems(watchlistItems)
                    Log.d("AppDatabase", "Seeded ${watchlistItems.size} new watchlist items from CSV successfully.")
                }

                Log.d("AppDatabase", "Seeding Letterboxd watched history entries and monthly watch sessions from CSV...")
                val historyRows = parseCsv(context, "watched_history.csv")
                val newHistoryRows = mutableListOf<CsvRow>()
                val itemsToUpdate = mutableListOf<MediaItem>()

                for (row in historyRows) {
                    val norm = row.name.trim().lowercase()
                    if (norm.isBlank()) continue
                    val yr = row.year.trim().take(4)
                    val tyKey = if (yr.length == 4) "$norm|$yr" else ""
                    val watchTimestamp = parseDateToTimestamp(row.date)

                    val matched = if (tyKey.isNotEmpty()) {
                        existingByTitleYear[tyKey] ?: existingByTitle[norm]?.takeIf { it.releaseYear == null }
                    } else {
                        existingByTitle[norm]
                    }

                    if (matched != null) {
                        val needsStatusUpgrade = matched.status != com.example.data.model.MediaStatus.WATCHED.name
                        val hasNewerWatch = watchTimestamp > (matched.watchedAt ?: 0L)
                        if (needsStatusUpgrade || hasNewerWatch) {
                            val updated = matched.copy(
                                status = com.example.data.model.MediaStatus.WATCHED.name,
                                watchedAt = maxOf(watchTimestamp, matched.watchedAt ?: 0L),
                                releaseDate = matched.releaseDate ?: yr.takeIf { it.isNotBlank() },
                                updatedAt = System.currentTimeMillis()
                            )
                            itemsToUpdate.add(updated)
                            if (tyKey.isNotEmpty()) existingByTitleYear[tyKey] = updated
                            existingByTitle[norm] = updated
                        }
                    } else {
                        newHistoryRows.add(row)
                        val placeholder = MediaItem(
                            title = row.name,
                            sharedUrl = row.uri,
                            status = com.example.data.model.MediaStatus.WATCHED.name,
                            addedAt = watchTimestamp,
                            watchedAt = watchTimestamp,
                            releaseDate = row.year.takeIf { it.isNotBlank() }
                        )
                        if (tyKey.isNotEmpty()) existingByTitleYear[tyKey] = placeholder
                        existingByTitle[norm] = placeholder
                    }
                }

                if (itemsToUpdate.isNotEmpty()) {
                    itemsToUpdate.distinctBy { it.id }.chunked(500).forEach { chunk ->
                        dao.updateMediaItems(chunk)
                    }
                    Log.d("AppDatabase", "Updated ${itemsToUpdate.size} watched movies with latest Letterboxd archive timestamps.")
                }

                val historyItems = newHistoryRows.map { row ->
                    val watchTimestamp = parseDateToTimestamp(row.date)
                    MediaItem(
                        title = row.name,
                        sharedUrl = row.uri,
                        status = com.example.data.model.MediaStatus.WATCHED.name,
                        addedAt = watchTimestamp,
                        watchedAt = watchTimestamp,
                        providerIds = null,
                        userNotes = row.notes,
                        importSource = row.source,
                        releaseDate = row.year.takeIf { it.isNotBlank() },
                        overview = "Imported movie logged as watched on ${row.date} from Letterboxd archive."
                    )
                }
                if (historyItems.isNotEmpty()) {
                    val historyIds = dao.insertMediaItems(historyItems)
                    Log.d("AppDatabase", "Inserted ${historyItems.size} watched movies from CSV successfully.")

                    val validMediaIds = dao.getAllMediaItemsList().map { it.id }.toSet()
                    val watchSessions = newHistoryRows.mapIndexedNotNull { index, row ->
                        val mediaItemId = historyIds.getOrElse(index) { -1L }
                        if (mediaItemId <= 0L || mediaItemId !in validMediaIds) return@mapIndexedNotNull null
                        val providerId = DEFAULT_STREAMING_PROVIDERS[index % DEFAULT_STREAMING_PROVIDERS.size].id
                        WatchSession(
                            mediaItemId = mediaItemId,
                            mediaItemTitle = row.name,
                            providerId = providerId,
                            watchedAt = parseDateToTimestamp(row.date),
                            durationMinutes = 120,
                            notes = "Seeded watch session log from Letterboxd movie archive. ${row.notes ?: ""}"
                        )
                    }
                    if (watchSessions.isNotEmpty()) {
                        try {
                            dao.insertWatchSessions(watchSessions)
                            Log.d("AppDatabase", "Seeded ${watchSessions.size} historical watch sessions from CSV successfully.")
                        } catch (e: Exception) {
                            Log.w("AppDatabase", "Skipped conflicting seeded watch sessions: ${e.message}")
                        }
                    }
                }
                dao.deduplicateMediaItems()
            } finally {
                isSeeding.set(false)
            }
        }

        private data class SeedMovieMeta(
            val tmdbId: String,
            val posterUrl: String,
            val providerIds: String
        )

        private fun loadWatchlistSeedMetadata(context: Context): Map<String, SeedMovieMeta> {
            return try {
                val raw = context.assets.open("watchlist_seed_metadata.json").bufferedReader().use { it.readText() }
                val root = org.json.JSONObject(raw)
                val out = mutableMapOf<String, SeedMovieMeta>()
                val keys = root.keys()
                while (keys.hasNext()) {
                    val titleKey = keys.next()
                    val obj = root.optJSONObject(titleKey) ?: continue
                    out[titleKey.trim().lowercase()] = SeedMovieMeta(
                        tmdbId = obj.optString("tmdbId", ""),
                        posterUrl = obj.optString("posterUrl", ""),
                        providerIds = obj.optString("providerIds", "")
                    )
                }
                out
            } catch (e: Exception) {
                Log.w("AppDatabase", "Optional watchlist_seed_metadata.json unavailable: ${e.message}")
                emptyMap()
            }
        }

        private fun parseCsv(context: Context, fileName: String): List<CsvRow> {
            val list = mutableListOf<CsvRow>()
            try {
                context.assets.open(fileName).use { inputStream ->
                    BufferedReader(InputStreamReader(inputStream)).use { reader ->
                        var inQuotes = false
                        val currentField = StringBuilder()
                        val currentRow = mutableListOf<String>()
                        var isHeader = true
                        
                        var charInt: Int
                        while (reader.read().also { charInt = it } != -1) {
                            val c = charInt.toChar()
                            if (inQuotes) {
                                if (c == '"') {
                                    reader.mark(1)
                                    val nextChar = reader.read()
                                    if (nextChar == '"'.code) {
                                        currentField.append('"')
                                    } else {
                                        inQuotes = false
                                        reader.reset()
                                    }
                                } else {
                                    currentField.append(c)
                                }
                            } else {
                                if (c == '"') {
                                    inQuotes = true
                                } else if (c == ',') {
                                    currentRow.add(currentField.toString().trim())
                                    currentField.setLength(0)
                                } else if (c == '\r') {
                                    // Ignore CR
                                } else if (c == '\n') {
                                    currentRow.add(currentField.toString().trim())
                                    currentField.setLength(0)
                                    
                                    if (currentRow.isNotEmpty() && currentRow.any { it.isNotBlank() }) {
                                        if (isHeader && currentRow.any { it.contains("Name", ignoreCase = true) }) {
                                            isHeader = false
                                        } else if (!isHeader || !currentRow.any { it.contains("Name", ignoreCase = true) }) {
                                            isHeader = false
                                            if (currentRow.size >= 3) {
                                                list.add(CsvRow(
                                                    date = currentRow.getOrNull(0) ?: "",
                                                    name = currentRow.getOrNull(1) ?: "",
                                                    year = currentRow.getOrNull(2) ?: "",
                                                    uri = currentRow.getOrNull(3) ?: "",
                                                    notes = currentRow.getOrNull(4),
                                                    source = currentRow.getOrNull(5)
                                                ))
                                            }
                                        }
                                    }
                                    currentRow.clear()
                                } else {
                                    currentField.append(c)
                                }
                            }
                        }
                        // Handle the last line if it doesn't end with a newline
                        if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
                            currentRow.add(currentField.toString().trim())
                            if (currentRow.isNotEmpty() && currentRow.any { it.isNotBlank() }) {
                                if (!isHeader || !currentRow.any { it.contains("Name", ignoreCase = true) }) {
                                    if (currentRow.size >= 3) {
                                        list.add(CsvRow(
                                            date = currentRow.getOrNull(0) ?: "",
                                            name = currentRow.getOrNull(1) ?: "",
                                            year = currentRow.getOrNull(2) ?: "",
                                            uri = currentRow.getOrNull(3) ?: "",
                                            notes = currentRow.getOrNull(4),
                                            source = currentRow.getOrNull(5)
                                        ))
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AppDatabase", "Error parsing CSV file: $fileName", e)
            }
            return list
        }

        private fun parseDateToTimestamp(dateStr: String): Long {
            return try {
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                sdf.parse(dateStr.trim())?.time ?: System.currentTimeMillis()
            } catch (e: Exception) {
                System.currentTimeMillis()
            }
        }

        private suspend fun backfillMissingReleaseDates(dao: MediaDao, context: Context) {
            try {
                val missing = dao.getAllMediaItemsList().filter { it.releaseDate.isNullOrBlank() }
                if (missing.isEmpty()) return

                Log.d("AppDatabase", "Backfilling missing release dates for ${missing.size} media items...")

                val uriToYear = mutableMapOf<String, String>()
                val titleToYear = mutableMapOf<String, String>()

                fun norm(t: String): String = t.replace(Regex("[^a-zA-Z0-9]"), "").lowercase()

                listOf("watched_history.csv", "watchlist.csv").forEach { fileName ->
                    try {
                        val rows = parseCsv(context, fileName)
                        for (row in rows) {
                            val y = row.year.trim()
                            if (y.isNotBlank()) {
                                if (row.uri.isNotBlank()) uriToYear[row.uri.trim()] = y
                                if (row.name.isNotBlank()) titleToYear[norm(row.name)] = y
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("AppDatabase", "Error reading $fileName for release date backfill", e)
                    }
                }

                val parenRegex = Regex("\\((19\\d\\d|20\\d\\d)\\)")
                val urlRegex = Regex("-([12]\\d{3})/?$")

                val updatedItems = mutableListOf<MediaItem>()
                for (item in missing) {
                    val url = item.sharedUrl?.trim()
                    val year = when {
                        !url.isNullOrBlank() && uriToYear.containsKey(url) -> uriToYear[url]
                        titleToYear.containsKey(norm(item.title)) -> titleToYear[norm(item.title)]
                        !item.overview.isNullOrBlank() && parenRegex.find(item.overview) != null ->
                            parenRegex.find(item.overview)?.groupValues?.getOrNull(1)
                        !url.isNullOrBlank() && urlRegex.find(url) != null ->
                            urlRegex.find(url)?.groupValues?.getOrNull(1)
                        parenRegex.find(item.title) != null ->
                            parenRegex.find(item.title)?.groupValues?.getOrNull(1)
                        else -> null
                    }

                    if (!year.isNullOrBlank()) {
                        updatedItems.add(item.copy(releaseDate = year))
                    }
                }

                if (updatedItems.isNotEmpty()) {
                    updatedItems.chunked(500).forEach { chunk ->
                        dao.updateMediaItems(chunk)
                    }
                    Log.d("AppDatabase", "Successfully backfilled release dates for ${updatedItems.size} items.")
                }
            } catch (e: Exception) {
                Log.e("AppDatabase", "Error during release date backfill", e)
            }
        }

        private data class CsvRow(
            val date: String, 
            val name: String, 
            val year: String, 
            val uri: String,
            val notes: String? = null,
            val source: String? = null
        )
    }
}
