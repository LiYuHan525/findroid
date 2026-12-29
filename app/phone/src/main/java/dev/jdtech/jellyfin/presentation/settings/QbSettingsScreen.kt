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
import dev.jdtech.jellyfin.qb.QbClient
import dev.jdtech.jellyfin.qb.QbConfig
import dev.jdtech.jellyfin.qb.QbConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QbSettingsScreen(
    navigateToTasks: () -> Unit,
    navigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { QbConfigStore.load(context) }
    val savedConfig by QbConfigStore.config.collectAsStateWithLifecycle()

    var serverUrl by remember { mutableStateOf(savedConfig.serverUrl) }
    var username by remember { mutableStateOf(savedConfig.username) }
    var password by remember { mutableStateOf(savedConfig.password) }
    var defaultCategory by remember { mutableStateOf(savedConfig.defaultCategory) }
    var defaultSavePath by remember { mutableStateOf(savedConfig.defaultSavePath) }
    var defaultTags by remember { mutableStateOf(savedConfig.defaultTags) }
    var showInBottomBar by remember { mutableStateOf(savedConfig.showInBottomBar) }
    var autoDupCheck by remember { mutableStateOf(savedConfig.autoDupCheck) }
    var formInitialized by remember { mutableStateOf(false) }

    var showPassword by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }

    LaunchedEffect(savedConfig) {
        if (!formInitialized) {
            serverUrl = savedConfig.serverUrl
            username = savedConfig.username
            password = savedConfig.password
            defaultCategory = savedConfig.defaultCategory
            defaultSavePath = savedConfig.defaultSavePath
            defaultTags = savedConfig.defaultTags
            showInBottomBar = savedConfig.showInBottomBar
            autoDupCheck = savedConfig.autoDupCheck
            formInitialized = true
        }
    }

    fun persistCurrentForm(): QbConfig =
        QbConfigStore.saveSettings(
            context = context,
            serverUrl = serverUrl,
            username = username,
            password = password,
            defaultCategory = defaultCategory,
            defaultSavePath = defaultSavePath,
            defaultTags = defaultTags,
            showInBottomBar = showInBottomBar,
            autoDupCheck = autoDupCheck,
        )

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier =
            Modifier.fillMaxSize()
                .recalculateWindowInsets()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("qBittorrent 设置") },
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
                        Text(text = "连接配置", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "凭据仅保存在手机本地（Android Keystore 加密）。支持 qBittorrent 4.x / 5.x。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        OutlinedTextField(
                            value = serverUrl,
                            onValueChange = { serverUrl = it },
                            label = { Text("qBittorrent WebUI 地址") },
                            placeholder = { Text("http://192.168.1.100:8080") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("用户名（子网免密可留空）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("密码") },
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
                        Text(text = "默认下载参数", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = defaultCategory,
                            onValueChange = { defaultCategory = it },
                            label = { Text("默认分类（可选）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = defaultSavePath,
                            onValueChange = { defaultSavePath = it },
                            label = { Text("默认保存路径（可选）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = defaultTags,
                            onValueChange = { defaultTags = it },
                            label = { Text("默认标签（逗号分隔，可选）") },
                            singleLine = true,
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
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacings.medium),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "在底部导航栏显示 qB",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = "关闭后可仍从此处或磁力链接跳转进入",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(MaterialTheme.spacings.small))
                        Switch(
                            checked = showInBottomBar,
                            onCheckedChange = {
                                showInBottomBar = it
                                persistCurrentForm()
                            },
                        )
                    }
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(
                                    start = MaterialTheme.spacings.medium,
                                    end = MaterialTheme.spacings.medium,
                                    bottom = MaterialTheme.spacings.medium,
                                ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "添加下载前自动查重",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = "自动提取磁链番号，联动查询 Jellyfin / Amane / qB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(MaterialTheme.spacings.small))
                        Switch(
                            checked = autoDupCheck,
                            onCheckedChange = {
                                autoDupCheck = it
                                persistCurrentForm()
                            },
                        )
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
                            enabled = !isTesting,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保存配置")
                        }
                        OutlinedButton(
                            onClick = {
                                val cfg = persistCurrentForm()
                                scope.launch {
                                    isTesting = true
                                    val result =
                                        withContext(Dispatchers.IO) {
                                            runCatching { QbClient(cfg).testConnection() }
                                        }
                                    isTesting = false
                                    snackbarHostState.showSnackbar(
                                        result.getOrElse { it.message ?: "连接失败" },
                                    )
                                }
                            },
                            enabled = !isTesting,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text("测试连接")
                            }
                        }
                    }

                    Button(
                        onClick = {
                            persistCurrentForm()
                            navigateToTasks()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("打开 qBittorrent 任务列表")
                    }
                }
            }
        }
    }
}
