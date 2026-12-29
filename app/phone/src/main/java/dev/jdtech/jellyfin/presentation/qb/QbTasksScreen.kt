package dev.jdtech.jellyfin.presentation.qb

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jdtech.jellyfin.amane.AmaneConfig
import dev.jdtech.jellyfin.amane.AmaneConfigStore
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.presentation.utils.LocalOfflineMode
import dev.jdtech.jellyfin.qb.DupCheckResult
import dev.jdtech.jellyfin.qb.DupHit
import dev.jdtech.jellyfin.qb.DupSource
import dev.jdtech.jellyfin.qb.QbClient
import dev.jdtech.jellyfin.qb.QbConfig
import dev.jdtech.jellyfin.qb.QbConfigStore
import dev.jdtech.jellyfin.qb.QbPendingMagnet
import dev.jdtech.jellyfin.qb.QbTorrent
import dev.jdtech.jellyfin.qb.ReleaseParser
import dev.jdtech.jellyfin.qb.VersionDiffStatus
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class QbFilter(val label: String) {
    ALL("全部"),
    ACTIVE("下载中"),
    COMPLETED("已完成"),
    PAUSED("已暂停"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QbTasksScreen(
    navigateToSettings: () -> Unit,
    navigateToMovie: (String) -> Unit = {},
    dupCheckViewModel: QbDupCheckViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOfflineMode = LocalOfflineMode.current

    LaunchedEffect(context) {
        QbConfigStore.load(context)
        AmaneConfigStore.load(context)
    }
    val config by QbConfigStore.config.collectAsStateWithLifecycle()
    val amaneConfig by AmaneConfigStore.config.collectAsStateWithLifecycle()
    val pendingMagnet by QbPendingMagnet.pendingUrl.collectAsStateWithLifecycle()

    val client = remember(config) { if (config.isConfigured) QbClient(config) else null }

    var torrents by remember { mutableStateOf<List<QbTorrent>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasLoadedOnce by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var filter by remember { mutableStateOf(QbFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialUrls by remember { mutableStateOf("") }
    var isSubmittingAdd by remember { mutableStateOf(false) }

    var pendingDeleteTorrent by remember { mutableStateOf<QbTorrent?>(null) }
    var busyHash by remember { mutableStateOf<String?>(null) }

    suspend fun fetchTorrents(activeClient: QbClient, showSpinner: Boolean) {
        if (showSpinner) isLoading = true
        val result =
            withContext(Dispatchers.IO) {
                runCatching { activeClient.listTorrents() }
            }
        result.fold(
            onSuccess = { list ->
                torrents = list
                errorMessage = null
                hasLoadedOnce = true
            },
            onFailure = { e ->
                errorMessage = e.message ?: "无法连接到 qBittorrent"
                hasLoadedOnce = true
            },
        )
        isLoading = false
    }

    LaunchedEffect(client) {
        if (client == null) {
            torrents = emptyList()
            errorMessage = null
            hasLoadedOnce = false
            return@LaunchedEffect
        }
        fetchTorrents(client, showSpinner = !hasLoadedOnce)
        while (true) {
            delay(3_000L)
            fetchTorrents(client, showSpinner = false)
        }
    }

    LaunchedEffect(pendingMagnet) {
        if (!pendingMagnet.isNullOrBlank()) {
            val url = QbPendingMagnet.consume()
            if (url != null) {
                addDialogInitialUrls = url
                showAddDialog = true
            }
        }
    }

    val filteredTorrents =
        remember(torrents, filter, searchQuery) {
            val q = searchQuery.trim()
            torrents.filter { torrent ->
                val matchesFilter =
                    when (filter) {
                        QbFilter.ALL -> true
                        QbFilter.ACTIVE -> torrent.isActive
                        QbFilter.COMPLETED -> torrent.isCompleted
                        QbFilter.PAUSED -> torrent.isPaused
                    }
                val matchesQuery =
                    q.isEmpty() ||
                        torrent.name.contains(q, ignoreCase = true) ||
                        torrent.category.contains(q, ignoreCase = true) ||
                        torrent.tags.contains(q, ignoreCase = true)
                matchesFilter && matchesQuery
            }
        }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier =
            Modifier.fillMaxSize()
                .recalculateWindowInsets()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("qBittorrent") },
                actions = {
                    if (client != null) {
                        IconButton(
                            onClick = {
                                scope.launch { fetchTorrents(client, showSpinner = true) }
                            },
                            enabled = !isLoading,
                        ) {
                            Icon(
                                painter = painterResource(CoreR.drawable.ic_rotate_ccw),
                                contentDescription = "刷新",
                            )
                        }
                    }
                    IconButton(onClick = navigateToSettings) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_settings),
                            contentDescription = "qBittorrent 设置",
                        )
                    }
                },
                windowInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout),
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (config.isConfigured) {
                FloatingActionButton(
                    onClick = {
                        addDialogInitialUrls = readMagnetFromClipboard(context).orEmpty()
                        showAddDialog = true
                    },
                ) {
                    Icon(
                        painter = painterResource(CoreR.drawable.ic_plus),
                        contentDescription = "添加下载",
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout),
    ) { innerPadding ->
        when {
            !config.isConfigured -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_download),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = "尚未配置 qBittorrent",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "配置 WebUI 地址与账号密码后，可推送磁力链接并查看下载进度",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = navigateToSettings) { Text("前往配置") }
                    }
                }
            }
            errorMessage != null && torrents.isEmpty() && !isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_server_off),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = "连接 qBittorrent 失败",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = {
                                    client?.let {
                                        scope.launch { fetchTorrents(it, showSpinner = true) }
                                    }
                                },
                            ) {
                                Text("重试")
                            }
                            Button(onClick = navigateToSettings) { Text("检查配置") }
                        }
                    }
                }
            }
            isLoading && !hasLoadedOnce -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索任务名、分类或标签...") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                painter = painterResource(CoreR.drawable.ic_search),
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        painter = painterResource(CoreR.drawable.ic_x),
                                        contentDescription = "清除",
                                    )
                                }
                            }
                        },
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(horizontal = MaterialTheme.spacings.default),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = MaterialTheme.spacings.default),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        QbFilter.entries.forEach { item ->
                            FilterChip(
                                selected = filter == item,
                                onClick = { filter = item },
                                label = { Text(item.label) },
                            )
                        }
                    }

                    if (errorMessage != null) {
                        Text(
                            text = "刷新失败：$errorMessage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier.padding(
                                    horizontal = MaterialTheme.spacings.default,
                                    vertical = 4.dp,
                                ),
                        )
                    }

                    if (filteredTorrents.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (torrents.isEmpty()) "暂无下载任务" else "没有匹配的任务",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding =
                                PaddingValues(
                                    start = MaterialTheme.spacings.default,
                                    end = MaterialTheme.spacings.default,
                                    top = 8.dp,
                                    bottom = 88.dp,
                                ),
                            verticalArrangement =
                                Arrangement.spacedBy(MaterialTheme.spacings.small),
                        ) {
                            items(filteredTorrents, key = { it.hash }) { torrent ->
                                QbTorrentCard(
                                    torrent = torrent,
                                    isBusy = busyHash == torrent.hash,
                                    onTogglePause = {
                                        val activeClient = client ?: return@QbTorrentCard
                                        scope.launch {
                                            busyHash = torrent.hash
                                            val result =
                                                withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        if (torrent.isPaused) {
                                                            activeClient.resumeTorrent(torrent.hash)
                                                        } else {
                                                            activeClient.pauseTorrent(torrent.hash)
                                                        }
                                                    }
                                                }
                                            result.onFailure { e ->
                                                Toast.makeText(
                                                        context,
                                                        e.message ?: "操作失败",
                                                        Toast.LENGTH_SHORT,
                                                    )
                                                    .show()
                                            }
                                            fetchTorrents(activeClient, showSpinner = false)
                                            busyHash = null
                                        }
                                    },
                                    onDeleteClick = { pendingDeleteTorrent = torrent },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        QbAddDownloadDialog(
            initialUrls = addDialogInitialUrls,
            config = config,
            amaneConfig = amaneConfig,
            isOfflineMode = isOfflineMode,
            qbTorrents = torrents,
            dupCheckViewModel = dupCheckViewModel,
            isSubmitting = isSubmittingAdd,
            onOpenJellyfinMovie = { movieId ->
                showAddDialog = false
                addDialogInitialUrls = ""
                navigateToMovie(movieId)
            },
            onOpenAmaneUrl = { url -> openExternalUrl(context, url) },
            onFocusQbTorrent = { query ->
                searchQuery = query
                filter = QbFilter.ALL
                showAddDialog = false
                addDialogInitialUrls = ""
            },
            onConfirm = { urls, category, savePath, tags ->
                val activeClient = client
                if (activeClient == null) {
                    showAddDialog = false
                    navigateToSettings()
                    return@QbAddDownloadDialog
                }
                scope.launch {
                    isSubmittingAdd = true
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                activeClient.addTorrentUrls(
                                    urls = urls,
                                    category = category,
                                    savePath = savePath,
                                    tags = tags,
                                )
                            }
                        }
                    isSubmittingAdd = false
                    result.fold(
                        onSuccess = {
                            showAddDialog = false
                            addDialogInitialUrls = ""
                            Toast.makeText(context, "已添加到 qBittorrent", Toast.LENGTH_SHORT).show()
                            fetchTorrents(activeClient, showSpinner = false)
                        },
                        onFailure = { e ->
                            Toast.makeText(
                                    context,
                                    e.message ?: "添加失败",
                                    Toast.LENGTH_SHORT,
                                )
                                .show()
                        },
                    )
                }
            },
            onDismiss = {
                if (!isSubmittingAdd) {
                    showAddDialog = false
                    addDialogInitialUrls = ""
                }
            },
        )
    }

    pendingDeleteTorrent?.let { torrent ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTorrent = null },
            title = { Text("删除任务") },
            text = {
                Text(
                    text = "请选择如何删除「${torrent.name}」：",
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            val activeClient = client ?: return@TextButton
                            pendingDeleteTorrent = null
                            scope.launch {
                                busyHash = torrent.hash
                                val result =
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            activeClient.deleteTorrent(
                                                torrent.hash,
                                                deleteFiles = false,
                                            )
                                        }
                                    }
                                result.fold(
                                    onSuccess = {
                                        Toast.makeText(context, "已删除任务记录", Toast.LENGTH_SHORT)
                                            .show()
                                    },
                                    onFailure = { e ->
                                        Toast.makeText(
                                                context,
                                                e.message ?: "删除失败",
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    },
                                )
                                fetchTorrents(activeClient, showSpinner = false)
                                busyHash = null
                            }
                        },
                    ) {
                        Text("删除记录")
                    }
                    TextButton(
                        onClick = {
                            val activeClient = client ?: return@TextButton
                            pendingDeleteTorrent = null
                            scope.launch {
                                busyHash = torrent.hash
                                val result =
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            activeClient.deleteTorrent(
                                                torrent.hash,
                                                deleteFiles = true,
                                            )
                                        }
                                    }
                                result.fold(
                                    onSuccess = {
                                        Toast.makeText(
                                                context,
                                                "已删除记录和磁盘文件",
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    },
                                    onFailure = { e ->
                                        Toast.makeText(
                                                context,
                                                e.message ?: "删除失败",
                                                Toast.LENGTH_SHORT,
                                            )
                                            .show()
                                    },
                                )
                                fetchTorrents(activeClient, showSpinner = false)
                                busyHash = null
                            }
                        },
                        colors =
                            ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                    ) {
                        Text("删除记录+文件")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteTorrent = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun QbTorrentCard(
    torrent: QbTorrent,
    isBusy: Boolean,
    onTogglePause: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val context = LocalContext.current
    val progressPercent = (torrent.progress.coerceIn(0f, 1f) * 100f)
    val downloadedBytes = (torrent.size * torrent.progress.coerceIn(0f, 1f)).toLong()
    val stateColor =
        when {
            torrent.state == "error" || torrent.state == "missingFiles" -> Color(0xFFDC2626)
            torrent.isPaused -> Color(0xFF64748B)
            torrent.isCompleted -> Color(0xFF059669)
            else -> MaterialTheme.colorScheme.primary
        }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = torrent.name.ifBlank { torrent.hash },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = torrent.stateLabel,
                    color = Color.White,
                    style =
                        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier =
                        Modifier.background(
                                color = stateColor,
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }

            LinearProgressIndicator(
                progress = { torrent.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val sizeText =
                        "${Formatter.formatFileSize(context, downloadedBytes)} / ${Formatter.formatFileSize(context, torrent.size)} · ${String.format(Locale.US, "%.1f", progressPercent)}%"
                    Text(
                        text = sizeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val speedParts = buildList {
                        if (torrent.dlSpeed > 0L) {
                            add("↓ ${Formatter.formatFileSize(context, torrent.dlSpeed)}/s")
                        }
                        if (torrent.upSpeed > 0L) {
                            add("↑ ${Formatter.formatFileSize(context, torrent.upSpeed)}/s")
                        }
                        if (
                            torrent.eta in 1 until 8_640_000L &&
                                !torrent.isCompleted &&
                                !torrent.isPaused
                        ) {
                            add("剩 ${formatEta(torrent.eta)}")
                        }
                    }
                    if (speedParts.isNotEmpty() || torrent.category.isNotBlank()) {
                        val meta = buildList {
                            addAll(speedParts)
                            if (torrent.category.isNotBlank()) add("分类：${torrent.category}")
                        }
                            .joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp).padding(end = 4.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            painter =
                                painterResource(
                                    if (torrent.isPaused) CoreR.drawable.ic_play
                                    else CoreR.drawable.ic_pause,
                                ),
                            contentDescription = if (torrent.isPaused) "继续" else "暂停",
                        )
                    }
                    IconButton(onClick = onDeleteClick) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_trash),
                            contentDescription = "删除",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QbAddDownloadDialog(
    initialUrls: String,
    config: QbConfig,
    amaneConfig: AmaneConfig,
    isOfflineMode: Boolean,
    qbTorrents: List<QbTorrent>,
    dupCheckViewModel: QbDupCheckViewModel,
    isSubmitting: Boolean,
    onOpenJellyfinMovie: (String) -> Unit,
    onOpenAmaneUrl: (String) -> Unit,
    onFocusQbTorrent: (String) -> Unit,
    onConfirm: (urls: String, category: String, savePath: String, tags: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var urls by remember(initialUrls) { mutableStateOf(initialUrls) }
    var category by remember(config) { mutableStateOf(config.defaultCategory) }
    var savePath by remember(config) { mutableStateOf(config.defaultSavePath) }
    var tags by remember(config) { mutableStateOf(config.defaultTags) }

    val parsedReleases =
        remember(urls) {
            urls
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { ReleaseParser.parseUrl(it) }
                .toList()
        }
    val primaryRelease = parsedReleases.firstOrNull()
    val incomingHashes =
        remember(parsedReleases) { parsedReleases.mapNotNull { it.infoHash }.toSet() }
    val incomingTags =
        remember(parsedReleases) {
            parsedReleases.flatMap { it.tags }.toCollection(linkedSetOf())
        }
    val autoDetectedQuery =
        remember(primaryRelease) {
            primaryRelease?.number
                ?: primaryRelease
                    ?.displayName
                    ?.takeIf {
                        it.isNotBlank() && !it.startsWith("magnet:", ignoreCase = true)
                    }
                    ?.take(40)
                ?: ""
        }

    var checkQuery by remember(initialUrls) { mutableStateOf(autoDetectedQuery) }
    var userEditedQuery by remember(initialUrls) { mutableStateOf(false) }

    LaunchedEffect(autoDetectedQuery) {
        if (!userEditedQuery) {
            checkQuery = autoDetectedQuery
        }
    }

    var isCheckingDup by remember { mutableStateOf(false) }
    var dupResult by remember { mutableStateOf<DupCheckResult?>(null) }
    var manualCheckTrigger by remember { mutableIntStateOf(0) }
    var showDupConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(
        checkQuery,
        incomingHashes,
        incomingTags,
        config.autoDupCheck,
        manualCheckTrigger,
        amaneConfig,
        isOfflineMode,
    ) {
        val shouldCheck = config.autoDupCheck || manualCheckTrigger > 0
        if (!shouldCheck || (checkQuery.isBlank() && incomingHashes.isEmpty())) {
            isCheckingDup = false
            dupResult = null
            return@LaunchedEffect
        }
        isCheckingDup = true
        if (manualCheckTrigger == 0) {
            delay(400L)
        }
        dupResult =
            dupCheckViewModel.checkDuplicates(
                query = checkQuery,
                incomingHashes = incomingHashes,
                incomingTags = incomingTags,
                isOfflineMode = isOfflineMode,
                amaneConfig = amaneConfig,
                qbTorrents = qbTorrents,
            )
        isCheckingDup = false
    }

    val handleHitClick: (DupHit) -> Unit = { hit ->
        when (hit.source) {
            DupSource.JELLYFIN -> hit.jellyfinMovieId?.let(onOpenJellyfinMovie)
            DupSource.AMANE ->
                hit.amaneDetailUrl?.let(onOpenAmaneUrl)
                    ?: Toast.makeText(context, "该文件尚未关联 Amane 影片详情", Toast.LENGTH_SHORT).show()
            DupSource.QB -> onFocusQbTorrent(hit.title.take(40))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加下载到 qBittorrent") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = urls,
                    onValueChange = { urls = it },
                    label = { Text("磁力链接 / .torrent 链接") },
                    placeholder = { Text("magnet:?xt=urn:btih:...（支持多行）") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Extracted release info & editable dup-check keyword
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = checkQuery,
                        onValueChange = {
                            checkQuery = it
                            userEditedQuery = true
                        },
                        label = { Text("查重关键词 / 番号（自动提取）") },
                        placeholder = { Text("未识别到番号时可手动输入") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { manualCheckTrigger += 1 },
                        enabled =
                            !isCheckingDup &&
                                (checkQuery.isNotBlank() || incomingHashes.isNotEmpty()),
                    ) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_search),
                            contentDescription = "立即查重",
                        )
                    }
                }

                if (primaryRelease != null && primaryRelease.displayName.isNotBlank()) {
                    Text(
                        text = "识别名称：${primaryRelease.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (incomingTags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "待下版本：",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        incomingTags.forEach { tag ->
                            SmallTagPill(
                                text = tag,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                DupCheckSummarySection(
                    isChecking = isCheckingDup,
                    result = dupResult,
                    hasInput = checkQuery.isNotBlank() || incomingHashes.isNotEmpty(),
                    autoEnabled = config.autoDupCheck || manualCheckTrigger > 0,
                    onHitClick = handleHitClick,
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("分类（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = savePath,
                    onValueChange = { savePath = it },
                    label = { Text("保存路径（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("标签（逗号分隔，可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val hitCount = dupResult?.hits?.size ?: 0
            TextButton(
                onClick = {
                    if (hitCount > 0) {
                        showDupConfirmDialog = true
                    } else {
                        onConfirm(urls, category, savePath, tags)
                    }
                },
                enabled = !isSubmitting && urls.isNotBlank(),
            ) {
                Text(
                    when {
                        isSubmitting -> "添加中..."
                        hitCount > 0 -> "添加 ($hitCount 相似)"
                        else -> "添加"
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) { Text("取消") }
        },
    )

    if (showDupConfirmDialog && dupResult != null) {
        val currentResult = dupResult!!
        AlertDialog(
            onDismissRequest = { showDupConfirmDialog = false },
            title = { Text("检测到已有相似资源 (${currentResult.hits.size})") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text =
                            if (incomingTags.isNotEmpty()) {
                                "待下载识别标签：${incomingTags.joinToString(" · ")}"
                            } else {
                                "待下载链接未标明版本标签，请人工核对下方已有资源："
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    currentResult.hits.take(6).forEach { hit ->
                        DupHitCard(hit = hit, onClick = { handleHitClick(hit) })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDupConfirmDialog = false
                        onConfirm(urls, category, savePath, tags)
                    },
                ) {
                    Text("仍要下载")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDupConfirmDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun DupCheckSummarySection(
    isChecking: Boolean,
    result: DupCheckResult?,
    hasInput: Boolean,
    autoEnabled: Boolean,
    onHitClick: (DupHit) -> Unit,
) {
    when {
        isChecking -> {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Text(
                    text = "正在联动查询 Jellyfin / Amane / qB…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        !autoEnabled -> {
            Text(
                text = "已关闭自动查重，可点击右侧放大镜手动查询",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        !hasInput -> {
            Text(
                text = "未从链接中识别到番号，可手动输入查重关键词",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        result == null -> Unit
        result.hits.isEmpty() -> {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "✓ 未在 Jellyfin / Amane / qB 中找到重复",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF059669),
                )
                if (result.sourceErrors.isNotEmpty()) {
                    Text(
                        text = "提示：${result.sourceErrors.joinToString("、")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        else -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "发现 ${result.hits.size} 条已有记录（点击可查看详情）：",
                    style =
                        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color(0xFFD97706),
                )
                result.hits.take(4).forEach { hit ->
                    DupHitCard(hit = hit, onClick = { onHitClick(hit) })
                }
                if (result.hits.size > 4) {
                    Text(
                        text = "还有 ${result.hits.size - 4} 条相似结果未展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (result.sourceErrors.isNotEmpty()) {
                    Text(
                        text = "提示：${result.sourceErrors.joinToString("、")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DupHitCard(hit: DupHit, onClick: () -> Unit) {
    val context = LocalContext.current
    val sourceColor =
        when (hit.source) {
            DupSource.JELLYFIN -> Color(0xFF2563EB)
            DupSource.AMANE -> Color(0xFF7C3AED)
            DupSource.QB -> Color(0xFF475569)
        }
    val diffColor =
        when (hit.comparison.status) {
            VersionDiffStatus.UPGRADE -> Color(0xFF059669)
            VersionDiffStatus.DUPLICATE -> Color(0xFFD97706)
            VersionDiffStatus.UNKNOWN -> Color(0xFF64748B)
        }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SmallTagPill(
                    text = hit.source.shortLabel,
                    containerColor = sourceColor,
                    contentColor = Color.White,
                )
                SmallTagPill(
                    text = hit.comparison.status.label,
                    containerColor = diffColor.copy(alpha = 0.16f),
                    contentColor = diffColor,
                )
                hit.statusBadge?.let { badge ->
                    SmallTagPill(
                        text = badge,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.weight(1f))
                hit.sizeBytes?.let { size ->
                    Text(
                        text = Formatter.formatFileSize(context, size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = hit.title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            hit.subtitle
                ?.takeIf { it.isNotBlank() }
                ?.let { sub ->
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            if (hit.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    hit.tags.forEach { tag ->
                        SmallTagPill(
                            text = tag,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Text(
                text = hit.comparison.summary,
                style = MaterialTheme.typography.labelSmall,
                color = diffColor,
            )
        }
    }
}

@Composable
private fun SmallTagPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Text(
        text = text,
        color = contentColor,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        modifier =
            Modifier.background(color = containerColor, shape = RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

private fun openExternalUrl(context: Context, url: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "无法打开链接：$url", Toast.LENGTH_SHORT).show()
    }
}

private fun readMagnetFromClipboard(context: Context): String? {
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (text != null && text.startsWith("magnet:", ignoreCase = true)) text else null
    } catch (_: Exception) {
        null
    }
}

private fun formatEta(seconds: Long): String {
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    val s = seconds % 60L
    return when {
        h > 0 -> "${h}h${m}m"
        m > 0 -> "${m}m${s}s"
        else -> "${s}s"
    }
}
