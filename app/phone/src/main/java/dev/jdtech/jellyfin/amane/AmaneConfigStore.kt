package dev.jdtech.jellyfin.amane

import android.content.Context
import android.content.SharedPreferences
import dev.jdtech.jellyfin.webdav.WebDavCrypto
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class AmaneConfig(
    val serverUrl: String = "",
    val apiToken: String = "",
    val showInBottomBar: Boolean = true,
) {
    val isConfigured: Boolean
        get() = serverUrl.trim().isNotEmpty()
}

object AmaneConfigStore {
    private const val PREFS_NAME = "amane_remote_prefs"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_API_TOKEN_ENC = "api_token_enc"
    private const val KEY_SHOW_IN_BOTTOM_BAR = "show_in_bottom_bar"

    private val lock = Any()
    @Volatile private var loaded = false

    private val _config = MutableStateFlow(AmaneConfig())
    val config: StateFlow<AmaneConfig> = _config.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): AmaneConfig {
        if (loaded) return _config.value
        synchronized(lock) {
            if (loaded) return _config.value
            val p = prefs(context)
            val loadedConfig =
                AmaneConfig(
                    serverUrl = p.getString(KEY_SERVER_URL, "").orEmpty(),
                    apiToken =
                        WebDavCrypto.decryptLocal(p.getString(KEY_API_TOKEN_ENC, "").orEmpty()),
                    showInBottomBar = p.getBoolean(KEY_SHOW_IN_BOTTOM_BAR, true),
                )
            _config.value = loadedConfig
            loaded = true
            return loadedConfig
        }
    }

    fun saveSettings(
        context: Context,
        serverUrl: String,
        apiToken: String,
        showInBottomBar: Boolean,
    ): AmaneConfig {
        synchronized(lock) {
            val updated =
                AmaneConfig(
                    serverUrl = serverUrl.trim().trimEnd('/'),
                    apiToken = apiToken.trim(),
                    showInBottomBar = showInBottomBar,
                )
            prefs(context)
                .edit()
                .putString(KEY_SERVER_URL, updated.serverUrl)
                .putString(KEY_API_TOKEN_ENC, WebDavCrypto.encryptLocal(updated.apiToken))
                .putBoolean(KEY_SHOW_IN_BOTTOM_BAR, updated.showInBottomBar)
                .apply()
            _config.value = updated
            loaded = true
            return updated
        }
    }

    suspend fun testConnection(config: AmaneConfig): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = config.serverUrl.trim().trimEnd('/')
                if (baseUrl.isBlank()) {
                    throw IOException("请先填写 Amane 服务器地址")
                }
                if (
                    !baseUrl.startsWith("http://", ignoreCase = true) &&
                        !baseUrl.startsWith("https://", ignoreCase = true)
                ) {
                    throw IOException("服务器地址需以 http:// 或 https:// 开头")
                }
                val client =
                    OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(15, TimeUnit.SECONDS)
                        .build()

                val requestBuilder = Request.Builder().url("$baseUrl/api/config").get()
                if (config.apiToken.isNotBlank()) {
                    requestBuilder.header("Authorization", "Bearer ${config.apiToken.trim()}")
                }
                client.newCall(requestBuilder.build()).execute().use { response ->
                    when {
                        response.isSuccessful -> "连接成功，Amane API 鉴权通过"
                        response.code == 401 || response.code == 403 ->
                            throw IOException("鉴权失败 (${response.code})：请检查 API Token")
                        response.code == 404 -> {
                            // Fallback probe on FastAPI /openapi.json if /api/config path differs
                            val probeReq =
                                Request.Builder().url("$baseUrl/openapi.json").get().build()
                            client.newCall(probeReq).execute().use { probeRes ->
                                if (probeRes.isSuccessful) {
                                    "服务可达（HTTP ${probeRes.code}）"
                                } else {
                                    throw IOException("连接失败：HTTP ${response.code}")
                                }
                            }
                        }
                        else -> throw IOException("连接失败：HTTP ${response.code}")
                    }
                }
            }
        }
}
