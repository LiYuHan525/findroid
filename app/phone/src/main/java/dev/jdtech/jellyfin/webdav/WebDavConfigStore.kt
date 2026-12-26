package dev.jdtech.jellyfin.webdav

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WebDavConfig(
    val serverUrl: String = DEFAULT_SERVER_URL,
    val remoteDir: String = DEFAULT_REMOTE_DIR,
    val username: String = "",
    val password: String = "",
    val passphrase: String = "",
    val autoSyncEnabled: Boolean = true,
    val pullOnStartEnabled: Boolean = true,
    val lastSyncTime: Long = 0L,
    val lastSyncStatus: String = "",
    val lastSyncSuccess: Boolean? = null,
) {
    val isConfigured: Boolean
        get() = serverUrl.trim().isNotEmpty() && passphrase.isNotEmpty()

    companion object {
        const val DEFAULT_SERVER_URL = "https://alist.323789.xyz:10443/dav/本地/同步"
        const val DEFAULT_REMOTE_DIR = "findroid"
    }
}

object WebDavConfigStore {
    private const val PREFS_NAME = "webdav_sync_prefs"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_REMOTE_DIR = "remote_dir"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD_ENC = "password_enc"
    private const val KEY_PASSPHRASE_ENC = "passphrase_enc"
    private const val KEY_AUTO_SYNC = "auto_sync_enabled"
    private const val KEY_PULL_ON_START = "pull_on_start_enabled"
    private const val KEY_LAST_SYNC_TIME = "last_sync_time"
    private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
    private const val KEY_LAST_SYNC_SUCCESS = "last_sync_success"

    private val lock = Any()
    @Volatile private var loaded = false

    private val _config = MutableStateFlow(WebDavConfig())
    val config: StateFlow<WebDavConfig> = _config.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): WebDavConfig {
        if (loaded) return _config.value
        synchronized(lock) {
            if (loaded) return _config.value
            val p = prefs(context)
            val hasSuccessKey = p.contains(KEY_LAST_SYNC_SUCCESS)
            val loadedConfig =
                WebDavConfig(
                    serverUrl =
                        p.getString(KEY_SERVER_URL, WebDavConfig.DEFAULT_SERVER_URL)
                            .orEmpty()
                            .ifBlank { WebDavConfig.DEFAULT_SERVER_URL },
                    remoteDir =
                        p.getString(KEY_REMOTE_DIR, WebDavConfig.DEFAULT_REMOTE_DIR)
                            .orEmpty()
                            .ifBlank { WebDavConfig.DEFAULT_REMOTE_DIR },
                    username = p.getString(KEY_USERNAME, "").orEmpty(),
                    password =
                        WebDavCrypto.decryptLocal(p.getString(KEY_PASSWORD_ENC, "").orEmpty()),
                    passphrase =
                        WebDavCrypto.decryptLocal(p.getString(KEY_PASSPHRASE_ENC, "").orEmpty()),
                    autoSyncEnabled = p.getBoolean(KEY_AUTO_SYNC, true),
                    pullOnStartEnabled = p.getBoolean(KEY_PULL_ON_START, true),
                    lastSyncTime = p.getLong(KEY_LAST_SYNC_TIME, 0L),
                    lastSyncStatus = p.getString(KEY_LAST_SYNC_STATUS, "").orEmpty(),
                    lastSyncSuccess =
                        if (hasSuccessKey) p.getBoolean(KEY_LAST_SYNC_SUCCESS, false) else null,
                )
            _config.value = loadedConfig
            loaded = true
            return loadedConfig
        }
    }

    fun saveSettings(
        context: Context,
        serverUrl: String,
        remoteDir: String,
        username: String,
        password: String,
        passphrase: String,
        autoSyncEnabled: Boolean,
        pullOnStartEnabled: Boolean,
    ): WebDavConfig {
        synchronized(lock) {
            val current = load(context)
            val normalizedDir =
                remoteDir.trim().trim('/').ifBlank { WebDavConfig.DEFAULT_REMOTE_DIR }
            val updated =
                current.copy(
                    serverUrl = serverUrl.trim(),
                    remoteDir = normalizedDir,
                    username = username.trim(),
                    password = password,
                    passphrase = passphrase,
                    autoSyncEnabled = autoSyncEnabled,
                    pullOnStartEnabled = pullOnStartEnabled,
                )
            prefs(context)
                .edit()
                .putString(KEY_SERVER_URL, updated.serverUrl)
                .putString(KEY_REMOTE_DIR, updated.remoteDir)
                .putString(KEY_USERNAME, updated.username)
                .putString(KEY_PASSWORD_ENC, WebDavCrypto.encryptLocal(updated.password))
                .putString(KEY_PASSPHRASE_ENC, WebDavCrypto.encryptLocal(updated.passphrase))
                .putBoolean(KEY_AUTO_SYNC, updated.autoSyncEnabled)
                .putBoolean(KEY_PULL_ON_START, updated.pullOnStartEnabled)
                .apply()
            _config.value = updated
            return updated
        }
    }

    fun updateSyncStatus(
        context: Context,
        status: String,
        success: Boolean,
        syncTimeMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val current = load(context)
            val effectiveTime = if (success) syncTimeMs else current.lastSyncTime
            val updated =
                current.copy(
                    lastSyncTime = effectiveTime,
                    lastSyncStatus = status,
                    lastSyncSuccess = success,
                )
            val editor =
                prefs(context)
                    .edit()
                    .putString(KEY_LAST_SYNC_STATUS, status)
                    .putBoolean(KEY_LAST_SYNC_SUCCESS, success)
            if (success) {
                editor.putLong(KEY_LAST_SYNC_TIME, effectiveTime)
            }
            editor.apply()
            _config.value = updated
        }
    }
}
