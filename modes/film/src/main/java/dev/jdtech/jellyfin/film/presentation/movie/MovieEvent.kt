package dev.jdtech.jellyfin.film.presentation.movie

sealed interface MovieEvent {
    data object Deleted : MovieEvent

    data class DeleteError(val message: String?) : MovieEvent
}
