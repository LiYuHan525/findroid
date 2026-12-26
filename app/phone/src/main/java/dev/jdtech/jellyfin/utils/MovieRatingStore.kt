package dev.jdtech.jellyfin.utils

import android.content.Context
import androidx.compose.ui.graphics.Color
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class MovieRatingEntry(
    val id: String,
    val itemId: String,
    val score: Int, // 1 = 差, 2 = 中, 3 = 好
    val createdAt: Long = System.currentTimeMillis(),
)

data class MovieRatingSummary(
    val itemId: String,
    val average: Float,
    val count: Int,
    val badCount: Int,
    val midCount: Int,
    val goodCount: Int,
    val latestAt: Long,
) {
    val averageFormatted: String
        get() = String.format(Locale.US, "%.1f", average)
}

@Serializable
data class MovieRatingSyncPayload(
    val version: Int = 1,
    val ratings: Map<String, List<MovieRatingEntry>> = emptyMap(),
    val deletedIds: Map<String, Long> = emptyMap(),
)

data class MovieRatingMergeResult(
    val mergedPayload: MovieRatingSyncPayload,
    val changedLocal: Boolean,
    val needsPush: Boolean,
    val totalEntries: Int,
    val totalMovies: Int,
)

object MovieRatingStore {
    const val SCORE_BAD = 1
    const val SCORE_MID = 2
    const val SCORE_GOOD = 3

    private const val RATINGS_FILE = "movie_ratings.json"
    private const val TOMBSTONE_MAX_AGE_MS = 90L * 24L * 60L * 60L * 1000L

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val lock = Any()
    @Volatile private var loaded = false
    @Volatile private var deletedIds: Map<String, Long> = emptyMap()

    @Volatile var onMutated: ((Context) -> Unit)? = null

    private val _ratingsByItem = MutableStateFlow<Map<String, List<MovieRatingEntry>>>(emptyMap())
    val ratingsByItem: StateFlow<Map<String, List<MovieRatingEntry>>> = _ratingsByItem.asStateFlow()

    private val _summariesByItem = MutableStateFlow<Map<String, MovieRatingSummary>>(emptyMap())
    val summariesByItem: StateFlow<Map<String, MovieRatingSummary>> = _summariesByItem.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val file = File(context.applicationContext.filesDir, RATINGS_FILE)
            val parsed =
                if (file.exists()) {
                    try {
                        json.decodeFromString<MovieRatingSyncPayload>(file.readText())
                    } catch (_: Exception) {
                        MovieRatingSyncPayload()
                    }
                } else {
                    MovieRatingSyncPayload()
                }
            val cleaned =
                parsed.ratings
                    .mapValues { (_, list) ->
                        list
                            .filter { it.score in SCORE_BAD..SCORE_GOOD }
                            .sortedByDescending {
                                it.createdAt
                            }
                    }
                    .filterValues { it.isNotEmpty() }
            _ratingsByItem.value = cleaned
            _summariesByItem.value = computeSummaries(cleaned)
            deletedIds = pruneTombstones(parsed.deletedIds)
            loaded = true
        }
    }

    fun getEntries(context: Context, itemId: UUID): List<MovieRatingEntry> {
        ensureLoaded(context)
        return _ratingsByItem.value[itemId.toString()].orEmpty().sortedByDescending { it.createdAt }
    }

    fun getSummary(context: Context, itemId: UUID): MovieRatingSummary? {
        ensureLoaded(context)
        return _summariesByItem.value[itemId.toString()]
    }

    fun addRating(context: Context, itemId: UUID, score: Int): MovieRatingSummary {
        ensureLoaded(context)
        val clamped = score.coerceIn(SCORE_BAD, SCORE_GOOD)
        val appContext = context.applicationContext
        val key = itemId.toString()
        val entry =
            MovieRatingEntry(
                id = UUID.randomUUID().toString(),
                itemId = key,
                score = clamped,
                createdAt = System.currentTimeMillis(),
            )
        val summary =
            synchronized(lock) {
                val map = _ratingsByItem.value.toMutableMap()
                val updated =
                    (listOf(entry) + map[key].orEmpty()).sortedByDescending {
                        it.createdAt
                    }
                map[key] = updated
                val prunedDeleted = pruneTombstones(deletedIds - entry.id)
                _ratingsByItem.value = map
                val nextSummaries = computeSummaries(map)
                _summariesByItem.value = nextSummaries
                deletedIds = prunedDeleted
                persistLocked(appContext, map, prunedDeleted)
                nextSummaries[key]!!
            }
        onMutated?.invoke(appContext)
        return summary
    }

    fun deleteEntry(context: Context, itemId: UUID, entryId: String) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(lock) {
            val map = _ratingsByItem.value.toMutableMap()
            val key = itemId.toString()
            val current = map[key].orEmpty()
            val remaining = current.filterNot { it.id == entryId }
            if (remaining.size != current.size) {
                changed = true
                if (remaining.isEmpty()) {
                    map.remove(key)
                } else {
                    map[key] = remaining
                }
                val updatedDeleted = pruneTombstones(deletedIds + (entryId to now))
                _ratingsByItem.value = map
                _summariesByItem.value = computeSummaries(map)
                deletedIds = updatedDeleted
                persistLocked(appContext, map, updatedDeleted)
            }
        }
        if (changed) {
            onMutated?.invoke(appContext)
        }
    }

    fun deleteAllForItem(context: Context, itemId: UUID) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(lock) {
            val map = _ratingsByItem.value.toMutableMap()
            val key = itemId.toString()
            val removed = map.remove(key)
            if (!removed.isNullOrEmpty()) {
                changed = true
                val newTombstones = removed.associate { it.id to now }
                val updatedDeleted = pruneTombstones(deletedIds + newTombstones)
                _ratingsByItem.value = map
                _summariesByItem.value = computeSummaries(map)
                deletedIds = updatedDeleted
                persistLocked(appContext, map, updatedDeleted)
            }
        }
        if (changed) {
            onMutated?.invoke(appContext)
        }
    }

    fun exportPayload(context: Context): MovieRatingSyncPayload {
        ensureLoaded(context)
        synchronized(lock) {
            val prunedDeleted = pruneTombstones(deletedIds)
            val sorted =
                _ratingsByItem.value.mapValues { (_, list) ->
                    list.sortedByDescending { it.createdAt }
                }
            return MovieRatingSyncPayload(
                version = 1,
                ratings = sorted,
                deletedIds = prunedDeleted,
            )
        }
    }

    fun mergeRemotePayload(
        context: Context,
        remote: MovieRatingSyncPayload,
    ): MovieRatingMergeResult {
        ensureLoaded(context)
        val appContext = context.applicationContext
        synchronized(lock) {
            val localMap = _ratingsByItem.value
            val localDeleted = pruneTombstones(deletedIds)
            val remoteDeleted = pruneTombstones(remote.deletedIds)

            val mergedDeleted = linkedMapOf<String, Long>()
            (localDeleted.keys + remoteDeleted.keys).forEach { id ->
                val maxTime = maxOf(localDeleted[id] ?: 0L, remoteDeleted[id] ?: 0L)
                if (maxTime > 0L) mergedDeleted[id] = maxTime
            }

            val localById = localMap.values.flatten().associateBy { it.id }
            val remoteById =
                remote.ratings.values
                    .flatten()
                    .filter { it.score in SCORE_BAD..SCORE_GOOD }
                    .associateBy { it.id }
            val allIds =
                linkedSetOf<String>().apply {
                    addAll(localById.keys)
                    addAll(remoteById.keys)
                }

            val mergedByItem = linkedMapOf<String, MutableList<MovieRatingEntry>>()
            val finalDeleted = mergedDeleted.toMutableMap()

            for (id in allIds) {
                val localEntry = localById[id]
                val remoteEntry = remoteById[id]
                val entry = localEntry ?: remoteEntry ?: continue
                val deletedAt = finalDeleted[id]

                if (deletedAt != null && deletedAt >= entry.createdAt) {
                    continue
                }
                finalDeleted.remove(id)
                mergedByItem.getOrPut(entry.itemId) { mutableListOf() }.add(entry)
            }

            val sortedMerged = mergedByItem.mapValues { (_, list) ->
                list.sortedByDescending { it.createdAt }
            }
            val prunedFinalDeleted = pruneTombstones(finalDeleted)

            val normalizedLocal = localMap.mapValues { (_, list) ->
                list.sortedByDescending { it.createdAt }
            }
            val normalizedRemote =
                remote.ratings
                    .mapValues { (_, list) ->
                        list
                            .filter { it.score in SCORE_BAD..SCORE_GOOD }
                            .sortedByDescending {
                                it.createdAt
                            }
                    }
                    .filterValues { it.isNotEmpty() }

            val changedLocal = normalizedLocal != sortedMerged || localDeleted != prunedFinalDeleted
            val needsPush = normalizedRemote != sortedMerged || remoteDeleted != prunedFinalDeleted

            if (changedLocal) {
                _ratingsByItem.value = sortedMerged
                _summariesByItem.value = computeSummaries(sortedMerged)
                deletedIds = prunedFinalDeleted
                persistLocked(appContext, sortedMerged, prunedFinalDeleted)
            }

            return MovieRatingMergeResult(
                mergedPayload =
                    MovieRatingSyncPayload(
                        version = 1,
                        ratings = sortedMerged,
                        deletedIds = prunedFinalDeleted,
                    ),
                changedLocal = changedLocal,
                needsPush = needsPush,
                totalEntries = sortedMerged.values.sumOf { it.size },
                totalMovies = sortedMerged.size,
            )
        }
    }

    fun scoreLabel(score: Int): String =
        when (score) {
            SCORE_BAD -> "差"
            SCORE_MID -> "中"
            SCORE_GOOD -> "好"
            else -> "-"
        }

    fun tierColor(average: Float): Color =
        when {
            average <= 1.5f -> Color(0xFFDC2626) // Red
            average < 2.5f -> Color(0xFFD97706) // Amber
            else -> Color(0xFF059669) // Green
        }

    fun scoreColor(score: Int): Color =
        when (score) {
            SCORE_BAD -> Color(0xFFDC2626)
            SCORE_MID -> Color(0xFFD97706)
            else -> Color(0xFF059669)
        }

    private fun computeSummaries(
        map: Map<String, List<MovieRatingEntry>>,
    ): Map<String, MovieRatingSummary> {
        return map.mapNotNull { (itemId, entries) ->
                if (entries.isEmpty()) return@mapNotNull null
                val bad = entries.count { it.score == SCORE_BAD }
                val mid = entries.count { it.score == SCORE_MID }
                val good = entries.count { it.score == SCORE_GOOD }
                val avg = entries.sumOf { it.score }.toFloat() / entries.size
                val latest = entries.maxOf { it.createdAt }
                itemId to
                    MovieRatingSummary(
                        itemId = itemId,
                        average = avg,
                        count = entries.size,
                        badCount = bad,
                        midCount = mid,
                        goodCount = good,
                        latestAt = latest,
                    )
            }
            .toMap()
    }

    private fun pruneTombstones(
        source: Map<String, Long>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, Long> {
        val cutoff = nowMs - TOMBSTONE_MAX_AGE_MS
        return source.filterValues { it >= cutoff }
    }

    private fun persistLocked(
        context: Context,
        map: Map<String, List<MovieRatingEntry>>,
        tombstones: Map<String, Long>,
    ) {
        try {
            val file = File(context.filesDir, RATINGS_FILE)
            val payload =
                MovieRatingSyncPayload(
                    version = 1,
                    ratings = map,
                    deletedIds = tombstones,
                )
            file.writeText(json.encodeToString(payload))
        } catch (_: Exception) {
            // Ignore write errors
        }
    }
}
