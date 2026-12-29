package dev.jdtech.jellyfin.qb

import android.content.Context
import android.content.SharedPreferences
import dev.jdtech.jellyfin.webdav.WebDavCrypto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class QbConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val defaultCategory: String = "",
    val defaultSavePath: String = "",
    val defaultTags: String = "",
    val showInBottomBar: Boolean = true,
    val autoDupCheck: Boolean = true,
) {
    val isConfigured: Boolean
        get() = serverUrl.trim().isNotEmpty()
}

object QbConfigStore {
    private const val PREFS_NAME = "qb_remote_prefs"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD_ENC = "password_enc"
    private const val KEY_DEFAULT_CATEGORY = "default_category"
    private const val KEY_DEFAULT_SAVE_PATH = "default_save_path"
    private const val KEY_DEFAULT_TAGS = "default_tags"
    private const val KEY_SHOW_IN_BOTTOM_BAR = "show_in_bottom_bar"
    private const val KEY_AUTO_DUP_CHECK = "auto_dup_check"

    private val lock = Any()
    @Volatile private var loaded = false

    private val _config = MutableStateFlow(QbConfig())
    val config: StateFlow<QbConfig> = _config.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): QbConfig {
        if (loaded) return _config.value
        synchronized(lock) {
            if (loaded) return _config.value
            val p = prefs(context)
            val loadedConfig =
                QbConfig(
                    serverUrl = p.getString(KEY_SERVER_URL, "").orEmpty(),
                    username = p.getString(KEY_USERNAME, "").orEmpty(),
                    password =
                        WebDavCrypto.decryptLocal(p.getString(KEY_PASSWORD_ENC, "").orEmpty()),
                    defaultCategory = p.getString(KEY_DEFAULT_CATEGORY, "").orEmpty(),
                    defaultSavePath = p.getString(KEY_DEFAULT_SAVE_PATH, "").orEmpty(),
                    defaultTags = p.getString(KEY_DEFAULT_TAGS, "").orEmpty(),
                    showInBottomBar = p.getBoolean(KEY_SHOW_IN_BOTTOM_BAR, true),
                    autoDupCheck = p.getBoolean(KEY_AUTO_DUP_CHECK, true),
                )
            _config.value = loadedConfig
            loaded = true
            return loadedConfig
        }
    }

    fun saveSettings(
        context: Context,
        serverUrl: String,
        username: String,
        password: String,
        defaultCategory: String,
        defaultSavePath: String,
        defaultTags: String,
        showInBottomBar: Boolean,
        autoDupCheck: Boolean = true,
    ): QbConfig {
        synchronized(lock) {
            val updated =
                QbConfig(
                    serverUrl = serverUrl.trim().trimEnd('/'),
                    username = username.trim(),
                    password = password,
                    defaultCategory = defaultCategory.trim(),
                    defaultSavePath = defaultSavePath.trim(),
                    defaultTags = defaultTags.trim(),
                    showInBottomBar = showInBottomBar,
                    autoDupCheck = autoDupCheck,
                )
            prefs(context)
                .edit()
                .putString(KEY_SERVER_URL, updated.serverUrl)
                .putString(KEY_USERNAME, updated.username)
                .putString(KEY_PASSWORD_ENC, WebDavCrypto.encryptLocal(updated.password))
                .putString(KEY_DEFAULT_CATEGORY, updated.defaultCategory)
                .putString(KEY_DEFAULT_SAVE_PATH, updated.defaultSavePath)
                .putString(KEY_DEFAULT_TAGS, updated.defaultTags)
                .putBoolean(KEY_SHOW_IN_BOTTOM_BAR, updated.showInBottomBar)
                .putBoolean(KEY_AUTO_DUP_CHECK, updated.autoDupCheck)
                .apply()
            _config.value = updated
            loaded = true
            return updated
        }
    }
}
