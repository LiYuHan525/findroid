package dev.jdtech.jellyfin.film.presentation.library

import dev.jdtech.jellyfin.models.FindroidItem

sealed interface LibraryEvent {
    data class OpenRandomItem(val item: FindroidItem) : LibraryEvent

    data object NoRandomItemFound : LibraryEvent
}
