package dev.jdtech.jellyfin.webdav

import android.content.Context
import dev.jdtech.jellyfin.utils.BookmarkSyncPayload
import dev.jdtech.jellyfin.utils.MovieRatingStore
import dev.jdtech.jellyfin.utils.MovieRatingSyncPayload
import dev.jdtech.jellyfin.utils.VideoBookmarkStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

object WebDavSyncManager {
    private const val BOOKMARKS_REMOTE_FILE = "bookmarks.enc"
    private const val RATINGS_REMOTE_FILE = "ratings.enc"
    private const val THUMBS_REMOTE_DIR = WebDavClient.THUMBS_SUBDIR
    private const val AUTO_SYNC_DEBOUNCE_MS = 2_000L
    private const val PULL_ON_START_COOLDOWN_MS = 60_000L

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    @Volatile private var initialized = false
    @Volatile private var autoSyncJob: Job? = null
    @Volatile private var lastPullOnStartMs = 0L

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        WebDavConfigStore.load(appContext)
        VideoBookmarkStore.onMutated = { ctx -> scheduleAutoSync(ctx) }
        MovieRatingStore.onMutated = { ctx -> scheduleAutoSync(ctx) }
        initialized = true
    }

    fun scheduleAutoSync(context: Context) {
        val appContext = context.applicationContext
        val config = WebDavConfigStore.load(appContext)
        if (!config.autoSyncEnabled || !config.isConfigured) return

        autoSyncJob?.cancel()
        autoSyncJob = scope.launch {
            delay(AUTO_SYNC_DEBOUNCE_MS)
            syncTwoWay(appContext, isAuto = true)
        }
    }

    fun pullOnStartIfEnabled(context: Context) {
        val appContext = context.applicationContext
        init(appContext)
        val config = WebDavConfigStore.load(appContext)
        if (!config.pullOnStartEnabled || !config.isConfigured) return

        val now = System.currentTimeMillis()
        if (now - lastPullOnStartMs < PULL_ON_START_COOLDOWN_MS) return
        lastPullOnStartMs = now

        scope.launch { downloadAndMergeOnly(appContext, isAuto = true) }
    }

    suspend fun testConnection(config: WebDavConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (config.passphrase.isEmpty()) {
                    throw WebDavCryptoException("请先填写同步加密口令")
                }
                val client = createClient(config)
                client.testConnection()
                "连接成功，目录可正常读写"
            }
        }

    suspend fun syncTwoWay(context: Context, isAuto: Boolean = false): Result<String> =
        runLocked(context.applicationContext, isAuto) { appContext, config ->
            val client = createClient(config)
            client.ensureSyncDirectories()

            val remoteBytes = client.getBytes(BOOKMARKS_REMOTE_FILE)
            val remotePayload =
                if (remoteBytes != null) {
                    val plain = WebDavCrypto.decryptRemote(remoteBytes, config.passphrase)
                    json.decodeFromString<BookmarkSyncPayload>(plain.toString(Charsets.UTF_8))
                } else {
                    null
                }

            val mergeResult =
                if (remotePayload != null) {
                    VideoBookmarkStore.mergeRemotePayload(appContext, remotePayload)
                } else {
                    val local = VideoBookmarkStore.exportPayload(appContext)
                    VideoBookmarkStore.mergeRemotePayload(appContext, local)
                }

            if (remotePayload == null || mergeResult.needsPush) {
                val payloadJson = json.encodeToString(mergeResult.mergedPayload)
                val encrypted =
                    WebDavCrypto.encryptRemote(
                        payloadJson.toByteArray(Charsets.UTF_8),
                        config.passphrase,
                    )
                client.putBytes(BOOKMARKS_REMOTE_FILE, encrypted)
            }

            val remoteThumbs = client.listFileNames(THUMBS_REMOTE_DIR)
            var uploadedThumbs = 0
            var downloadedThumbs = 0
            var deletedRemoteThumbs = 0

            for (bookmark in mergeResult.activeBookmarks) {
                val remoteName = "${bookmark.id}.enc"
                val localFile = VideoBookmarkStore.getThumbnailFile(appContext, bookmark.id)
                val existsRemote = remoteName in remoteThumbs
                val existsLocal = localFile.exists()

                if (existsLocal && !existsRemote) {
                    val encryptedThumb =
                        WebDavCrypto.encryptRemote(localFile.readBytes(), config.passphrase)
                    client.putBytes("$THUMBS_REMOTE_DIR/$remoteName", encryptedThumb)
                    uploadedThumbs++
                } else if (!existsLocal && existsRemote) {
                    val remoteThumbBytes = client.getBytes("$THUMBS_REMOTE_DIR/$remoteName")
                    if (remoteThumbBytes != null) {
                        val plainThumb =
                            WebDavCrypto.decryptRemote(remoteThumbBytes, config.passphrase)
                        VideoBookmarkStore.saveThumbnailBytes(appContext, bookmark.id, plainThumb)
                        downloadedThumbs++
                    }
                }
            }

            for (deletedId in mergeResult.deletedIds) {
                val remoteName = "$deletedId.enc"
                if (remoteName in remoteThumbs) {
                    client.delete("$THUMBS_REMOTE_DIR/$remoteName")
                    deletedRemoteThumbs++
                }
            }

            val ratedMovies = syncRatingsTwoWay(appContext, client, config.passphrase)

            val prefix = if (isAuto) "自动同步成功" else "同步成功"
            buildString {
                append("$prefix：书签 ${mergeResult.activeBookmarks.size} 条")
                if (ratedMovies > 0) append("，评价 $ratedMovies 部")
                if (uploadedThumbs > 0) append("，上传 $uploadedThumbs 张图")
                if (downloadedThumbs > 0) append("，下载 $downloadedThumbs 张图")
                if (deletedRemoteThumbs > 0) append("，清理 $deletedRemoteThumbs 张远端图")
            }
        }

    suspend fun uploadOnly(context: Context): Result<String> =
        runLocked(context.applicationContext, isAuto = false) { appContext, config ->
            val client = createClient(config)
            client.ensureSyncDirectories()

            val localPayload = VideoBookmarkStore.exportPayload(appContext)
            val payloadJson = json.encodeToString(localPayload)
            val encrypted =
                WebDavCrypto.encryptRemote(
                    payloadJson.toByteArray(Charsets.UTF_8),
                    config.passphrase,
                )
            client.putBytes(BOOKMARKS_REMOTE_FILE, encrypted)

            val remoteThumbs = client.listFileNames(THUMBS_REMOTE_DIR)
            val activeBookmarks = localPayload.bookmarks.values.flatten()
            var uploadedThumbs = 0
            var deletedRemoteThumbs = 0

            for (bookmark in activeBookmarks) {
                val remoteName = "${bookmark.id}.enc"
                val localFile = VideoBookmarkStore.getThumbnailFile(appContext, bookmark.id)
                if (localFile.exists() && remoteName !in remoteThumbs) {
                    val encryptedThumb =
                        WebDavCrypto.encryptRemote(localFile.readBytes(), config.passphrase)
                    client.putBytes("$THUMBS_REMOTE_DIR/$remoteName", encryptedThumb)
                    uploadedThumbs++
                }
            }

            for (deletedId in localPayload.deletedIds.keys) {
                val remoteName = "$deletedId.enc"
                if (remoteName in remoteThumbs) {
                    client.delete("$THUMBS_REMOTE_DIR/$remoteName")
                    deletedRemoteThumbs++
                }
            }

            val ratedMovies = uploadRatingsOnly(appContext, client, config.passphrase)

            buildString {
                append("上传成功：书签 ${activeBookmarks.size} 条")
                if (ratedMovies > 0) append("，评价 $ratedMovies 部")
                if (uploadedThumbs > 0) append("，上传 $uploadedThumbs 张图")
                if (deletedRemoteThumbs > 0) append("，清理 $deletedRemoteThumbs 张远端图")
            }
        }

    suspend fun downloadAndMergeOnly(
        context: Context,
        isAuto: Boolean = false,
    ): Result<String> =
        runLocked(context.applicationContext, isAuto) { appContext, config ->
            val client = createClient(config)
            val remoteBytes = client.getBytes(BOOKMARKS_REMOTE_FILE)
            var activeBookmarksCount = 0
            var downloadedThumbs = 0

            if (remoteBytes != null) {
                val plain = WebDavCrypto.decryptRemote(remoteBytes, config.passphrase)
                val remotePayload =
                    json.decodeFromString<BookmarkSyncPayload>(plain.toString(Charsets.UTF_8))
                val mergeResult = VideoBookmarkStore.mergeRemotePayload(appContext, remotePayload)
                activeBookmarksCount = mergeResult.activeBookmarks.size

                val remoteThumbs = client.listFileNames(THUMBS_REMOTE_DIR)
                for (bookmark in mergeResult.activeBookmarks) {
                    val remoteName = "${bookmark.id}.enc"
                    val localFile = VideoBookmarkStore.getThumbnailFile(appContext, bookmark.id)
                    if (!localFile.exists() && remoteName in remoteThumbs) {
                        val remoteThumbBytes = client.getBytes("$THUMBS_REMOTE_DIR/$remoteName")
                        if (remoteThumbBytes != null) {
                            val plainThumb =
                                WebDavCrypto.decryptRemote(remoteThumbBytes, config.passphrase)
                            VideoBookmarkStore.saveThumbnailBytes(
                                appContext,
                                bookmark.id,
                                plainThumb,
                            )
                            downloadedThumbs++
                        }
                    }
                }
            }

            val ratedMovies = pullRatingsOnly(appContext, client, config.passphrase)

            if (remoteBytes == null && ratedMovies == null) {
                return@runLocked if (isAuto) "远端暂无同步数据" else "远端暂无同步文件"
            }

            val prefix = if (isAuto) "自动拉取成功" else "拉取合并成功"
            buildString {
                append("$prefix：书签 $activeBookmarksCount 条")
                if ((ratedMovies ?: 0) > 0) append("，评价 $ratedMovies 部")
                if (downloadedThumbs > 0) append("，下载 $downloadedThumbs 张图")
            }
        }

    private fun syncRatingsTwoWay(
        appContext: Context,
        client: WebDavClient,
        passphrase: String,
    ): Int {
        val remoteBytes = client.getBytes(RATINGS_REMOTE_FILE)
        val remotePayload =
            if (remoteBytes != null) {
                val plain = WebDavCrypto.decryptRemote(remoteBytes, passphrase)
                json.decodeFromString<MovieRatingSyncPayload>(plain.toString(Charsets.UTF_8))
            } else {
                null
            }
        val mergeResult =
            if (remotePayload != null) {
                MovieRatingStore.mergeRemotePayload(appContext, remotePayload)
            } else {
                val local = MovieRatingStore.exportPayload(appContext)
                MovieRatingStore.mergeRemotePayload(appContext, local)
            }
        if (remotePayload == null || mergeResult.needsPush) {
            if (
                mergeResult.totalMovies > 0 ||
                    mergeResult.mergedPayload.deletedIds.isNotEmpty() ||
                    remotePayload != null
            ) {
                val encrypted =
                    WebDavCrypto.encryptRemote(
                        json.encodeToString(mergeResult.mergedPayload).toByteArray(Charsets.UTF_8),
                        passphrase,
                    )
                client.putBytes(RATINGS_REMOTE_FILE, encrypted)
            }
        }
        return mergeResult.totalMovies
    }

    private fun uploadRatingsOnly(
        appContext: Context,
        client: WebDavClient,
        passphrase: String,
    ): Int {
        val localPayload = MovieRatingStore.exportPayload(appContext)
        if (localPayload.ratings.isEmpty() && localPayload.deletedIds.isEmpty()) {
            return 0
        }
        val encrypted =
            WebDavCrypto.encryptRemote(
                json.encodeToString(localPayload).toByteArray(Charsets.UTF_8),
                passphrase,
            )
        client.putBytes(RATINGS_REMOTE_FILE, encrypted)
        return localPayload.ratings.size
    }

    private fun pullRatingsOnly(
        appContext: Context,
        client: WebDavClient,
        passphrase: String,
    ): Int? {
        val remoteBytes = client.getBytes(RATINGS_REMOTE_FILE) ?: return null
        val plain = WebDavCrypto.decryptRemote(remoteBytes, passphrase)
        val remotePayload =
            json.decodeFromString<MovieRatingSyncPayload>(plain.toString(Charsets.UTF_8))
        return MovieRatingStore.mergeRemotePayload(appContext, remotePayload).totalMovies
    }

    private suspend fun runLocked(
        appContext: Context,
        isAuto: Boolean,
        block: (Context, WebDavConfig) -> String,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            if (isAuto && !syncMutex.tryLock()) {
                return@withContext Result.failure(IllegalStateException("同步进行中"))
            }
            if (!isAuto) {
                syncMutex.lock()
            }
            _isSyncing.value = true
            try {
                val config = WebDavConfigStore.load(appContext)
                if (!config.isConfigured) {
                    val msg = "请先配置 WebDAV 地址和同步加密口令"
                    if (!isAuto) {
                        WebDavConfigStore.updateSyncStatus(appContext, msg, success = false)
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val summary = block(appContext, config)
                WebDavConfigStore.updateSyncStatus(appContext, summary, success = true)
                Result.success(summary)
            } catch (e: Exception) {
                Timber.e(e, "WebDAV sync failed")
                val msg = e.message ?: "同步失败，请检查网络或配置"
                val statusPrefix = if (isAuto) "自动同步失败：" else ""
                WebDavConfigStore.updateSyncStatus(
                    appContext,
                    "$statusPrefix$msg",
                    success = false,
                )
                Result.failure(e)
            } finally {
                _isSyncing.value = false
                syncMutex.unlock()
            }
        }

    private fun createClient(config: WebDavConfig): WebDavClient =
        WebDavClient(
            serverUrl = config.serverUrl,
            remoteDir = config.remoteDir,
            username = config.username,
            password = config.password,
        )
}
