package dev.jdtech.jellyfin.qb

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object QbPendingMagnet {
    private val _pendingUrl = MutableStateFlow<String?>(null)
    val pendingUrl: StateFlow<String?> = _pendingUrl.asStateFlow()

    fun set(url: String?) {
        val trimmed = url?.trim()?.takeIf { it.startsWith("magnet:", ignoreCase = true) }
        if (trimmed != null) {
            _pendingUrl.value = trimmed
        }
    }

    fun consume(): String? {
        val current = _pendingUrl.value
        _pendingUrl.value = null
        return current
    }
}
