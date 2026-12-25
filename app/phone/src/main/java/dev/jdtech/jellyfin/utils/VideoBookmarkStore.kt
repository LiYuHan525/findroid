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

@Serializable
data class VideoBookmark(
    val id: String,
    val itemId: String,
    val positionMs: Long,
    val title: String = "",
    val thumbnailPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

object VideoBookmarkStore {
    private const val BOOKMARKS_FILE = "video_bookmarks.json"
    private const val THUMBS_DIR = "bookmark_thumbs"

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val lock = Any()
    @Volatile private var loaded = false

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
                        json.decodeFromString<Map<String, List<VideoBookmark>>>(file.readText())
                    } catch (_: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }
            _bookmarksByItem.value = parsed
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
        val bookmarkId = UUID.randomUUID().toString()
        val thumbPath = thumbnailBitmap?.let { saveThumbnail(appContext, bookmarkId, it) }
        val bookmark =
            VideoBookmark(
                id = bookmarkId,
                itemId = itemId.toString(),
                positionMs = positionMs.coerceAtLeast(0L),
                title = title.trim(),
                thumbnailPath = thumbPath,
            )
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val list = (map[bookmark.itemId].orEmpty() + bookmark).sortedBy { it.positionMs }
            map[bookmark.itemId] = list
            _bookmarksByItem.value = map
            persistLocked(appContext, map)
        }
        return bookmark
    }

    fun updateBookmarkTitle(context: Context, itemId: UUID, bookmarkId: String, title: String) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            val updated =
                map[key].orEmpty().map { bookmark ->
                    if (bookmark.id == bookmarkId) {
                        bookmark.copy(title = title.trim())
                    } else {
                        bookmark
                    }
                }
            map[key] = updated
            _bookmarksByItem.value = map
            persistLocked(appContext, map)
        }
    }

    fun deleteBookmark(context: Context, itemId: UUID, bookmarkId: String) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            val current = map[key].orEmpty()
            current
                .firstOrNull { it.id == bookmarkId }
                ?.thumbnailPath
                ?.let { runCatching { File(it).delete() } }
            val remaining = current.filterNot { it.id == bookmarkId }
            if (remaining.isEmpty()) {
                map.remove(key)
            } else {
                map[key] = remaining
            }
            _bookmarksByItem.value = map
            persistLocked(appContext, map)
        }
    }

    fun deleteAllForItem(context: Context, itemId: UUID) {
        ensureLoaded(context)
        val appContext = context.applicationContext
        synchronized(lock) {
            val map = _bookmarksByItem.value.toMutableMap()
            val key = itemId.toString()
            map.remove(key)?.forEach { bookmark ->
                bookmark.thumbnailPath?.let { runCatching { File(it).delete() } }
            }
            _bookmarksByItem.value = map
            persistLocked(appContext, map)
        }
    }

    private fun saveThumbnail(context: Context, bookmarkId: String, bitmap: Bitmap): String? {
        return try {
            val dir = File(context.filesDir, THUMBS_DIR)
            if (!dir.exists()) dir.mkdirs()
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
            val outFile = File(dir, "$bookmarkId.jpg")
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

    private fun persistLocked(context: Context, map: Map<String, List<VideoBookmark>>) {
        try {
            val file = File(context.filesDir, BOOKMARKS_FILE)
            file.writeText(json.encodeToString(map))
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
