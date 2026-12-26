package dev.jdtech.jellyfin.utils

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
data class VideoBookmark(
    val id: String,
    val itemId: String,
    val positionMs: Long,
    val title: String = "",
    val thumbnailPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
)

@Serializable
data class BookmarkSyncPayload(
    val version: Int = 1,
    val bookmarks: Map<String, List<VideoBookmark>> = emptyMap(),
    val deletedIds: Map<String, Long> = emptyMap(),
)

data class BookmarkMergeResult(
    val mergedPayload: BookmarkSyncPayload,
    val changedLocal: Boolean,
    val needsPush: Boolean,
    val activeBookmarks: List<VideoBookmark>,
    val deletedIds: Set<String>,
)

object VideoBookmarkStore {
    private const val BOOKMARKS_FILE = "video_bookmarks.json"
    private const val THUMBS_DIR = "bookmark_thumbs"
    private const val TOMBSTONE_MAX_AGE_MS = 90L * 24L * 60L * 60L * 1000L

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val lock = Any()
    @Volatile private var loaded = false
    @Volatile private var deletedIds: Map<String, Long> = emptyMap()

    @Volatile var onMutated: ((Context) -> Unit)? = null

    private val _bookmarksByItem = MutableStateFlow<Map<String, List<VideoBookmark>>>(emptyMap())
    val bookmarksByItem: StateFlow<Map<String, List<VideoBookmark>>> =
        _bookmarksByItem.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val file = File(context.applicationContext.filesDir, BOOKMARKS_FILE)
            val parsed =
                if (file.exists()) {
                    try {
                        val element = json.parseToJsonElement(file.readText())
                        if (
                            element is JsonObject && "version" in element && "bookmarks" in element
                        ) {
                            json.decodeFromJsonElement<BookmarkSyncPayload>(element)
                        } else {
                            val legacy =
                                json.decodeFromJsonElement<Map<String, List<VideoBookmark>>>(
                                    element,
                                )
                            BookmarkSyncPayload(bookmarks = legacy)
                        }
                    } catch (_: Exception) {
                        BookmarkSyncPayload()
                    }
                } else {
                    BookmarkSyncPayload()
                }
            _bookmarksByItem.value = parsed.bookmarks
            deletedIds = pruneTombstones(parsed.deletedIds)
            loaded = true
        }
    }

    fun getBookmarks(context: Context, itemId: UUID): List<VideoBookmark> {
        ensureLoaded(context)
        return _bookmarksByItem.value[itemId.toString()].orEmpty().sortedBy { it.positionMs }
    }

    fun addBookmark(
        context: Context,
        itemId: UUID,
        positionMs: Long,
        title: String = "",
        thumbnailBitmap: Bitmap? = null,
    ): VideoBookmark {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        val bookmarkId = UUID.randomUUID().toString()
        val thumbPath = thumbnailBitmap?.let { saveThumbnail(appContext, bookmarkId, it) }
        val bookmark =
            VideoBookmark(
                id = bookmarkId,
                itemId = itemId.toString(),
                positionMs = positionMs.coerceAtLeast(0L),
                title = title.trim(),
                thumbnailPath = thumbPath,
                createdAt = now,
                updatedAt = now,
            )
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val list = (map[bookmark.itemId].orEmpty() + bookmark).sortedBy { it.positionMs }
            map[bookmark.itemId] = list
            val prunedDeleted = pruneTombstones(deletedIds - bookmarkId)
            _bookmarksByItem.value = map
            deletedIds = prunedDeleted
            persistLocked(appContext, map, prunedDeleted)
        }
        onMutated?.invoke(appContext)
        return bookmark
    }

    fun updateBookmarkTitle(context: Context, itemId: UUID, bookmarkId: String, title: String) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            val updated =
                map[key].orEmpty().map { bookmark ->
                    if (bookmark.id == bookmarkId) {
                        changed = true
                        bookmark.copy(title = title.trim(), updatedAt = now)
                    } else {
                        bookmark
                    }
                }
            if (changed) {
                map[key] = updated
                val prunedDeleted = pruneTombstones(deletedIds)
                _bookmarksByItem.value = map
                deletedIds = prunedDeleted
                persistLocked(appContext, map, prunedDeleted)
            }
        }
        if (changed) {
            onMutated?.invoke(appContext)
        }
    }

    fun deleteBookmark(context: Context, itemId: UUID, bookmarkId: String) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        var changed = false
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            val current = map[key].orEmpty()
            val target = current.firstOrNull { it.id == bookmarkId }
            if (target != null) {
                changed = true
                target.thumbnailPath?.let { tryDeleteFile(File(it)) }
                tryDeleteFile(getThumbnailFile(appContext, bookmarkId))
                val remaining = current.filterNot { it.id == bookmarkId }
                if (remaining.isEmpty()) {
                    map.remove(key)
                } else {
                    map[key] = remaining
                }
                val updatedDeleted = pruneTombstones(deletedIds + (bookmarkId to now))
                _bookmarksByItem.value = map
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
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            val removed = map.remove(key)
            if (!removed.isNullOrEmpty()) {
                changed = true
                val newTombstones = mutableMapOf<String, Long>()
                removed.forEach { bookmark ->
                    bookmark.thumbnailPath?.let { tryDeleteFile(File(it)) }
                    tryDeleteFile(getThumbnailFile(appContext, bookmark.id))
                    newTombstones[bookmark.id] = now
                }
                val updatedDeleted = pruneTombstones(deletedIds + newTombstones)
                _bookmarksByItem.value = map
                deletedIds = updatedDeleted
                persistLocked(appContext, map, updatedDeleted)
            }
        }
        if (changed) {
            onMutated?.invoke(appContext)
        }
    }

    fun exportPayload(context: Context): BookmarkSyncPayload {
        ensureLoaded(context)
        synchronized(lock) {
            val prunedDeleted = pruneTombstones(deletedIds)
            val stripped =
                _bookmarksByItem.value.mapValues { (_, list) ->
                    list.map { it.copy(thumbnailPath = null) }.sortedBy { it.positionMs }
                }
            return BookmarkSyncPayload(
                version = 1,
                bookmarks = stripped,
                deletedIds = prunedDeleted,
            )
        }
    }

    fun mergeRemotePayload(context: Context, remote: BookmarkSyncPayload): BookmarkMergeResult {
        ensureLoaded(context)
        val appContext = context.applicationContext
        synchronized(lock) {
            val localMap = _bookmarksByItem.value
            val localDeleted = pruneTombstones(deletedIds)
            val remoteDeleted = pruneTombstones(remote.deletedIds)

            val mergedDeleted = linkedMapOf<String, Long>()
            (localDeleted.keys + remoteDeleted.keys).forEach { id ->
                val maxTime = maxOf(localDeleted[id] ?: 0L, remoteDeleted[id] ?: 0L)
                if (maxTime > 0L) mergedDeleted[id] = maxTime
            }

            val localById = localMap.values.flatten().associateBy { it.id }
            val remoteById = remote.bookmarks.values.flatten().associateBy { it.id }
            val allIds =
                linkedSetOf<String>().apply {
                    addAll(localById.keys)
                    addAll(remoteById.keys)
                }

            val mergedBookmarksByItem = linkedMapOf<String, MutableList<VideoBookmark>>()
            val finalDeleted = mergedDeleted.toMutableMap()
            val deletedToRemoveLocalThumb = mutableListOf<String>()

            for (id in allIds) {
                val localItem = localById[id]
                val remoteItem = remoteById[id]
                val latestUpdate = maxOf(localItem?.updatedAt ?: 0L, remoteItem?.updatedAt ?: 0L)
                val deletedAt = finalDeleted[id]

                if (deletedAt != null && deletedAt >= latestUpdate) {
                    if (localItem != null) {
                        localItem.thumbnailPath?.let { tryDeleteFile(File(it)) }
                        deletedToRemoveLocalThumb.add(id)
                    }
                    continue
                }

                // Bookmark is newer than any tombstone; discard stale tombstone.
                finalDeleted.remove(id)

                val winner =
                    when {
                        localItem == null -> remoteItem!!
                        remoteItem == null -> localItem
                        remoteItem.updatedAt > localItem.updatedAt -> remoteItem
                        else -> localItem
                    }
                val thumbFile = getThumbnailFile(appContext, winner.id)
                val resolvedThumbPath = if (thumbFile.exists()) thumbFile.absolutePath else null
                val resolved = winner.copy(thumbnailPath = resolvedThumbPath)
                mergedBookmarksByItem.getOrPut(resolved.itemId) { mutableListOf() }.add(resolved)
            }

            deletedToRemoveLocalThumb.forEach { id ->
                tryDeleteFile(getThumbnailFile(appContext, id))
            }

            val sortedMerged = mergedBookmarksByItem.mapValues { (_, list) ->
                list.sortedBy { it.positionMs }
            }
            val prunedFinalDeleted = pruneTombstones(finalDeleted)

            val strippedLocal = localMap.mapValues { (_, list) ->
                list.map { it.copy(thumbnailPath = null) }.sortedBy { it.positionMs }
            }
            val strippedMerged = sortedMerged.mapValues { (_, list) ->
                list.map { it.copy(thumbnailPath = null) }.sortedBy { it.positionMs }
            }
            val strippedRemote =
                remote.bookmarks.mapValues { (_, list) ->
                    list.map { it.copy(thumbnailPath = null) }.sortedBy { it.positionMs }
                }

            val changedLocal = strippedLocal != strippedMerged || localDeleted != prunedFinalDeleted
            val needsPush = strippedRemote != strippedMerged || remoteDeleted != prunedFinalDeleted

            if (changedLocal || sortedMerged != localMap) {
                _bookmarksByItem.value = sortedMerged
                deletedIds = prunedFinalDeleted
                persistLocked(appContext, sortedMerged, prunedFinalDeleted)
            }

            return BookmarkMergeResult(
                mergedPayload =
                    BookmarkSyncPayload(
                        version = 1,
                        bookmarks = strippedMerged,
                        deletedIds = prunedFinalDeleted,
                    ),
                changedLocal = changedLocal,
                needsPush = needsPush,
                activeBookmarks = sortedMerged.values.flatten(),
                deletedIds = prunedFinalDeleted.keys,
            )
        }
    }

    fun getThumbnailFile(context: Context, bookmarkId: String): File {
        val dir = File(context.applicationContext.filesDir, THUMBS_DIR)
        return File(dir, "$bookmarkId.jpg")
    }

    fun saveThumbnailBytes(context: Context, bookmarkId: String, bytes: ByteArray): String? {
        val appContext = context.applicationContext
        return try {
            val outFile = getThumbnailFile(appContext, bookmarkId)
            outFile.parentFile?.let { parent -> if (!parent.exists()) parent.mkdirs() }
            outFile.writeBytes(bytes)
            val path = outFile.absolutePath
            synchronized(lock) {
                var updatedAny = false
                val updatedMap =
                    _bookmarksByItem.value.mapValues { (_, list) ->
                        list.map { bookmark ->
                            if (bookmark.id == bookmarkId && bookmark.thumbnailPath != path) {
                                updatedAny = true
                                bookmark.copy(thumbnailPath = path)
                            } else {
                                bookmark
                            }
                        }
                    }
                if (updatedAny) {
                    _bookmarksByItem.value = updatedMap
                    persistLocked(appContext, updatedMap, deletedIds)
                }
            }
            path
        } catch (_: Exception) {
            null
        }
    }

    private fun pruneTombstones(
        source: Map<String, Long>,
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, Long> {
        val cutoff = nowMs - TOMBSTONE_MAX_AGE_MS
        return source.filterValues { it >= cutoff }
    }

    private fun saveThumbnail(context: Context, bookmarkId: String, bitmap: Bitmap): String? {
        return try {
            val outFile = getThumbnailFile(context, bookmarkId)
            outFile.parentFile?.let { parent -> if (!parent.exists()) parent.mkdirs() }
            val targetWidth = 480
            val targetHeight =
                if (bitmap.width > 0 && bitmap.height > 0) {
                    (targetWidth.toFloat() * bitmap.height / bitmap.width)
                        .toInt()
                        .coerceIn(120, 480)
                } else {
                    270
                }
            val scaled =
                if (bitmap.width > targetWidth) {
                    Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
                } else {
                    bitmap
                }
            FileOutputStream(outFile).use { stream ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, stream)
            }
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun tryDeleteFile(file: File) {
        try {
            if (file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
            // Ignore delete errors
        }
    }

    private fun persistLocked(
        context: Context,
        map: Map<String, List<VideoBookmark>>,
        tombstones: Map<String, Long>,
    ) {
        try {
            val file = File(context.filesDir, BOOKMARKS_FILE)
            val payload =
                BookmarkSyncPayload(
                    version = 1,
                    bookmarks = map,
                    deletedIds = tombstones,
                )
            file.writeText(json.encodeToString(payload))
        } catch (_: Exception) {
            // Ignore write errors
        }
    }

    fun formatTimestamp(positionMs: Long): String {
        val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
