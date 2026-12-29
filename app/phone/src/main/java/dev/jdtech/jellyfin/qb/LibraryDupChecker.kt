package dev.jdtech.jellyfin.qb

import dev.jdtech.jellyfin.amane.AmaneClient
import dev.jdtech.jellyfin.amane.AmaneConfig
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.repository.JellyfinRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

enum class DupSource(val shortLabel: String, val displayLabel: String) {
    JELLYFIN("JF", "Jellyfin"),
    AMANE("AM", "Amane"),
    QB("qB", "qBittorrent"),
}

data class DupHit(
    val id: String,
    val source: DupSource,
    val title: String,
    val subtitle: String? = null,
    val tags: Set<String> = emptySet(),
    val sizeBytes: Long? = null,
    val statusBadge: String? = null,
    val comparison: VersionComparison,
    val jellyfinMovieId: String? = null,
    val amaneDetailUrl: String? = null,
    val qbHash: String? = null,
    val isExactHashMatch: Boolean = false,
)

data class DupCheckResult(
    val query: String,
    val incomingTags: Set<String>,
    val hits: List<DupHit>,
    val sourceErrors: List<String> = emptyList(),
)

object LibraryDupChecker {

    suspend fun check(
        query: String,
        incomingHashes: Set<String>,
        incomingTags: Set<String>,
        jellyfinRepository: JellyfinRepository?,
        isOfflineMode: Boolean,
        amaneConfig: AmaneConfig,
        qbTorrents: List<QbTorrent>,
    ): DupCheckResult = coroutineScope {
        val cleanQuery = query.trim()
        val normalizedQuery = normalizeKey(cleanQuery)
        val normalizedIncomingHashes = incomingHashes.map { it.lowercase() }.toSet()

        val jfDeferred = async {
            if (isOfflineMode || jellyfinRepository == null || cleanQuery.isEmpty()) {
                emptyList<DupHit>() to null
            } else {
                checkJellyfin(cleanQuery, normalizedQuery, incomingTags, jellyfinRepository)
            }
        }

        val amaneDeferred = async {
            if (!amaneConfig.isConfigured || cleanQuery.isEmpty()) {
                emptyList<DupHit>() to null
            } else {
                checkAmane(cleanQuery, normalizedQuery, incomingTags, amaneConfig)
            }
        }

        val qbDeferred = async {
            checkQbTorrents(
                cleanQuery = cleanQuery,
                normalizedQuery = normalizedQuery,
                incomingHashes = normalizedIncomingHashes,
                incomingTags = incomingTags,
                torrents = qbTorrents,
            )
        }

        val (jfHits, jfErr) = jfDeferred.await()
        val (amaneHits, amaneErr) = amaneDeferred.await()
        val qbHits = qbDeferred.await()

        val errors = listOfNotNull(jfErr, amaneErr)
        val hits = qbHits + jfHits + amaneHits

        DupCheckResult(
            query = cleanQuery,
            incomingTags = incomingTags,
            hits = hits,
            sourceErrors = errors,
        )
    }

    private suspend fun checkJellyfin(
        query: String,
        normalizedQuery: String,
        incomingTags: Set<String>,
        repository: JellyfinRepository,
    ): Pair<List<DupHit>, String?> =
        withContext(Dispatchers.IO) {
            try {
                val items = repository.getSearchItems(query)
                val hits =
                    items
                        .filterIsInstance<FindroidMovie>()
                        .filter { movie ->
                            // Avoid noisy tag/genre-only hits from global getSearchItems
                            val hay = buildString {
                                append(movie.name)
                                append(' ')
                                append(movie.originalTitle.orEmpty())
                                movie.sources.forEach {
                                    append(' ')
                                    append(it.name)
                                    append(' ')
                                    append(it.path)
                                }
                            }
                            normalizeKey(hay).contains(normalizedQuery) ||
                                hay.contains(query, ignoreCase = true)
                        }
                        .take(8)
                        .map { movie ->
                            val tags = ReleaseParser.extractVersionTagsFromJellyfin(movie)
                            val primarySource = movie.sources.firstOrNull()
                            val sizeBytes = primarySource?.size?.takeIf { it > 0L }
                            val fileName =
                                primarySource
                                    ?.path
                                    ?.substringAfterLast('/')
                                    ?.substringAfterLast('\\')
                            DupHit(
                                id = "jf_${movie.id}",
                                source = DupSource.JELLYFIN,
                                title = movie.name,
                                subtitle = fileName?.takeIf { it.isNotBlank() },
                                tags = tags,
                                sizeBytes = sizeBytes,
                                comparison = ReleaseParser.compareVersions(incomingTags, tags),
                                jellyfinMovieId = movie.id.toString(),
                            )
                        }
                hits to null
            } catch (e: Exception) {
                emptyList<DupHit>() to "Jellyfin 查询失败"
            }
        }

    private suspend fun checkAmane(
        query: String,
        normalizedQuery: String,
        incomingTags: Set<String>,
        config: AmaneConfig,
    ): Pair<List<DupHit>, String?> =
        withContext(Dispatchers.IO) {
            try {
                val client = AmaneClient(config)
                val metaItems =
                    client.searchMetadata(query = query, limit = 15).filter { item ->
                        normalizeKey(item.number).contains(normalizedQuery) ||
                            normalizeKey(item.title.orEmpty()).contains(normalizedQuery) ||
                            item.number.contains(query, ignoreCase = true) ||
                            item.title.orEmpty().contains(query, ignoreCase = true)
                    }

                val hits = mutableListOf<DupHit>()
                val coveredFileIds = mutableSetOf<Int>()

                metaItems.take(5).forEach { item ->
                    val detailUrl = client.detailUrl(item.id)
                    if (item.fileCount > 0) {
                        val detail = runCatching { client.getMetadataDetail(item.id) }.getOrNull()
                        val files = detail?.files.orEmpty()
                        if (files.isNotEmpty()) {
                            files.forEach { file ->
                                coveredFileIds.add(file.id)
                                val tags =
                                    ReleaseParser.extractVersionTagsFromAmaneFile(file, item.vr)
                                val fileName =
                                    file.path.substringAfterLast('/').substringAfterLast('\\')
                                val title = buildString {
                                    append(item.number)
                                    if (!item.title.isNullOrBlank()) {
                                        append(" ")
                                        append(item.title)
                                    }
                                }
                                hits.add(
                                    DupHit(
                                        id = "am_file_${file.id}",
                                        source = DupSource.AMANE,
                                        title = title,
                                        subtitle = fileName.ifBlank { file.path },
                                        tags = tags,
                                        sizeBytes = file.size?.takeIf { it > 0L },
                                        statusBadge =
                                            file.statusLabel.takeIf {
                                                file.status != "scraped" && it.isNotBlank()
                                            },
                                        comparison =
                                            ReleaseParser.compareVersions(incomingTags, tags),
                                        amaneDetailUrl = detailUrl,
                                    ),
                                )
                            }
                        } else {
                            val tags = ReleaseParser.extractVersionTagsFromAmaneItem(item)
                            hits.add(
                                DupHit(
                                    id = "am_meta_${item.id}",
                                    source = DupSource.AMANE,
                                    title =
                                        listOfNotNull(
                                                item.number,
                                                item.title?.takeIf { it.isNotBlank() },
                                            )
                                            .joinToString(" "),
                                    subtitle = "关联 ${item.fileCount} 个本地文件",
                                    tags = tags,
                                    comparison = ReleaseParser.compareVersions(incomingTags, tags),
                                    amaneDetailUrl = detailUrl,
                                ),
                            )
                        }
                    } else {
                        val tags = ReleaseParser.extractVersionTagsFromAmaneItem(item)
                        hits.add(
                            DupHit(
                                id = "am_meta_${item.id}",
                                source = DupSource.AMANE,
                                title =
                                    listOfNotNull(
                                            item.number,
                                            item.title?.takeIf { it.isNotBlank() },
                                        )
                                        .joinToString(" "),
                                subtitle = "Amane 仅有元数据记录，暂无本地文件",
                                tags = tags,
                                statusBadge = "无文件",
                                comparison =
                                    VersionComparison(
                                        status = VersionDiffStatus.UNKNOWN,
                                        newTags = emptyList(),
                                        missingInIncoming = emptyList(),
                                        summary = "仅刮削记录，尚未关联本地视频",
                                    ),
                                amaneDetailUrl = detailUrl,
                            ),
                        )
                    }
                }

                // Fallback: unlinked / pending / failed files from /api/media
                val mediaFiles = runCatching {
                    client.searchMedia(query = query, limit = 30)
                }
                    .getOrDefault(emptyList())
                mediaFiles
                    .filter { file ->
                        file.id !in coveredFileIds &&
                            (normalizeKey(file.number.orEmpty()).contains(normalizedQuery) ||
                                normalizeKey(file.path).contains(normalizedQuery))
                    }
                    .take(5)
                    .forEach { file ->
                        val tags = ReleaseParser.extractVersionTagsFromAmaneFile(file)
                        val fileName = file.path.substringAfterLast('/').substringAfterLast('\\')
                        hits.add(
                            DupHit(
                                id = "am_media_${file.id}",
                                source = DupSource.AMANE,
                                title = file.number?.takeIf { it.isNotBlank() } ?: fileName,
                                subtitle = fileName.ifBlank { file.path },
                                tags = tags,
                                sizeBytes = file.size?.takeIf { it > 0L },
                                statusBadge = file.statusLabel.takeIf { it.isNotBlank() },
                                comparison = ReleaseParser.compareVersions(incomingTags, tags),
                                amaneDetailUrl = file.metadataId?.let { client.detailUrl(it) },
                            ),
                        )
                    }

                hits to null
            } catch (e: Exception) {
                emptyList<DupHit>() to "Amane 查询失败"
            }
        }

    private fun checkQbTorrents(
        cleanQuery: String,
        normalizedQuery: String,
        incomingHashes: Set<String>,
        incomingTags: Set<String>,
        torrents: List<QbTorrent>,
    ): List<DupHit> {
        if (torrents.isEmpty()) return emptyList()
        return torrents
            .mapNotNull { torrent ->
                val exactHash =
                    torrent.hash.isNotBlank() && torrent.hash.lowercase() in incomingHashes
                val nameMatches =
                    cleanQuery.isNotEmpty() &&
                        (normalizeKey(torrent.name).contains(normalizedQuery) ||
                            torrent.name.contains(cleanQuery, ignoreCase = true))
                if (!exactHash && !nameMatches) return@mapNotNull null

                val tags = ReleaseParser.extractVersionTagsFromText(torrent.name)
                val comparison =
                    if (exactHash) {
                        VersionComparison(
                            status = VersionDiffStatus.DUPLICATE,
                            newTags = emptyList(),
                            missingInIncoming = emptyList(),
                            summary = "Hash 完全相同，已在 qBittorrent 任务列表中",
                        )
                    } else {
                        ReleaseParser.compareVersions(incomingTags, tags)
                    }
                DupHit(
                    id = "qb_${torrent.hash}",
                    source = DupSource.QB,
                    title = torrent.name.ifBlank { torrent.hash },
                    subtitle =
                        if (torrent.category.isNotBlank()) "分类：${torrent.category}" else null,
                    tags = tags,
                    sizeBytes = torrent.size.takeIf { it > 0L },
                    statusBadge = torrent.stateLabel,
                    comparison = comparison,
                    qbHash = torrent.hash,
                    isExactHashMatch = exactHash,
                )
            }
            .take(8)
    }

    private fun normalizeKey(text: String): String =
        text.lowercase().replace(Regex("""[^a-z0-9\u4e00-\u9fa5]"""), "")
}
