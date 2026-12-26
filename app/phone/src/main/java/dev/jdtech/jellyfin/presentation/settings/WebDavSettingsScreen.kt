package dev.jdtech.jellyfin.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.presentation.utils.plus
import dev.jdtech.jellyfin.webdav.WebDavConfig
import dev.jdtech.jellyfin.webdav.WebDavConfigStore
import dev.jdtech.jellyfin.webdav.WebDavSyncManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavSettingsScreen(navigateBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { WebDavSyncManager.init(context) }

    val savedConfig by WebDavConfigStore.config.collectAsStateWithLifecycle()
    val isSyncing by WebDavSyncManager.isSyncing.collectAsStateWithLifecycle()

    var serverUrl by remember { mutableStateOf(savedConfig.serverUrl) }
    var remoteDir by remember { mutableStateOf(savedConfig.remoteDir) }
    var username by remember { mutableStateOf(savedConfig.username) }
    var password by remember { mutableStateOf(savedConfig.password) }
    var passphrase by remember { mutableStateOf(savedConfig.passphrase) }
    var autoSyncEnabled by remember { mutableStateOf(savedConfig.autoSyncEnabled) }
    var pullOnStartEnabled by remember { mutableStateOf(savedConfig.pullOnStartEnabled) }
    var formInitialized by remember { mutableStateOf(false) }

    var showPassword by remember { mutableStateOf(false) }
    var showPassphrase by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }

    LaunchedEffect(savedConfig) {
        if (!formInitialized) {
            serverUrl = savedConfig.serverUrl
            remoteDir = savedConfig.remoteDir
            username = savedConfig.username
            password = savedConfig.password
            passphrase = savedConfig.passphrase
            autoSyncEnabled = savedConfig.autoSyncEnabled
            pullOnStartEnabled = savedConfig.pullOnStartEnabled
            formInitialized = true
        }
    }

    fun persistCurrentForm(): WebDavConfig {
        return WebDavConfigStore.saveSettings(
            context = context,
            serverUrl = serverUrl,
            remoteDir = remoteDir,
            username = username,
            password = password,
            passphrase = passphrase,
            autoSyncEnabled = autoSyncEnabled,
            pullOnStartEnabled = pullOnStartEnabled,
        )
    }

    val busy = isSyncing || isTesting
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier =
            Modifier.fillMaxSize()
                .recalculateWindowInsets()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("WebDAV 书签同步") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_arrow_left),
                            contentDescription = "返回",
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(all = MaterialTheme.spacings.default) + innerPadding,
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.medium),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(MaterialTheme.spacings.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                    ) {
                        Text(
                            text = "连接与加密配置",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "仅同步时间点书签及对应时间点缩略图，远端文件采用 AES-256-GCM 加密，服务端无法读取内容。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))

                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = { Text("WebDAV 服务器地址") },
                            placeholder = { Text(WebDavConfig.DEFAULT_SERVER_URL) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = remoteDir,
                            onValueChange = { remoteDir = it },
                            label = { Text("远端目录") },
                            placeholder = { Text(WebDavConfig.DEFAULT_REMOTE_DIR) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名（可选）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码 / 应用专用密码") },
                            singleLine = true,
                            visualTransformation =
                                if (showPassword) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                TextButton(onClick = { showPassword = !showPassword }) {
                                    Text(if (showPassword) "隐藏" else "显示")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text("同步加密口令（必填）") },
                            supportingText = {
                                Text("多设备需填写相同口令；忘记口令将无法解密远端数据。")
                            },
                            singleLine = true,
                            visualTransformation =
                                if (showPassphrase) VisualTransformation.None
                                else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                TextButton(onClick = { showPassphrase = !showPassphrase }) {
                                    Text(if (showPassphrase) "隐藏" else "显示")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                ) {
                    Column(modifier = Modifier.padding(MaterialTheme.spacings.medium)) {
                        Text(
                            text = "自动同步",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(MaterialTheme.spacings.small))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "书签变更后自动同步",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "新增、修改或删除书签后防抖 2 秒自动双向同步",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(MaterialTheme.spacings.small))
                            Switch(
                                checked = autoSyncEnabled,
                                onCheckedChange = {
                                    autoSyncEnabled = it
                                    persistCurrentForm()
                                },
                            )
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = MaterialTheme.spacings.small),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "启动 / 回前台自动拉取",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    text = "返回 App 时静默拉取并合并远端书签（60 秒冷却）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(MaterialTheme.spacings.small))
                            Switch(
                                checked = pullOnStartEnabled,
                                onCheckedChange = {
                                    pullOnStartEnabled = it
                                    persistCurrentForm()
                                },
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(MaterialTheme.spacings.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "同步状态",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = if (isTesting) "测试中..." else "同步中...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        val lastTimeText =
                            if (savedConfig.lastSyncTime > 0L) {
                                val fmt =
                                    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                                "最近成功同步：${fmt.format(Date(savedConfig.lastSyncTime))}"
                            } else {
                                "最近成功同步：尚未同步"
                            }
                        Text(
                            text = lastTimeText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (savedConfig.lastSyncStatus.isNotBlank()) {
                            val statusColor =
                                when (savedConfig.lastSyncSuccess) {
                                    true -> MaterialTheme.colorScheme.primary
                                    false -> MaterialTheme.colorScheme.error
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            Text(
                                text = savedConfig.lastSyncStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                            )
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                    ) {
                        OutlinedButton(
                            onClick = {
                                persistCurrentForm()
                                scope.launch { snackbarHostState.showSnackbar("配置已保存") }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保存配置")
                        }
                        OutlinedButton(
                            onClick = {
                                val cfg = persistCurrentForm()
                                scope.launch {
                                    isTesting = true
                                    val result = WebDavSyncManager.testConnection(cfg)
                                    isTesting = false
                                    val message = result.getOrElse { it.message ?: "连接失败" }
                                    snackbarHostState.showSnackbar(message)
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("测试连接")
                        }
                    }

                    Button(
                        onClick = {
                            persistCurrentForm()
                            scope.launch {
                                val result = WebDavSyncManager.syncTwoWay(context)
                                snackbarHostState.showSnackbar(
                                    result.getOrElse { it.message ?: "同步失败" },
                                )
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("立即双向同步")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                    ) {
                        OutlinedButton(
                            onClick = {
                                persistCurrentForm()
                                scope.launch {
                                    val result = WebDavSyncManager.uploadOnly(context)
                                    snackbarHostState.showSnackbar(
                                        result.getOrElse { it.message ?: "上传失败" },
                                    )
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("仅上传")
                        }
                        OutlinedButton(
                            onClick = {
                                persistCurrentForm()
                                scope.launch {
                                    val result = WebDavSyncManager.downloadAndMergeOnly(context)
                                    snackbarHostState.showSnackbar(
                                        result.getOrElse { it.message ?: "拉取失败" },
                                    )
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("仅拉取合并")
                        }
                    }

                    Spacer(modifier = Modifier.height(MaterialTheme.spacings.small))
                    Text(
                        text =
                            "提示：远端文件统一保存为 bookmarks.enc 与 thumbs/<id>.enc，不暴露影片信息与图片后缀；已删除书签的同步记录会自动保留 90 天后静默清理。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
