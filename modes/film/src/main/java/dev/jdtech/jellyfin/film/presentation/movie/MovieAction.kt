package dev.jdtech.jellyfin.film.presentation.movie

import java.util.UUID

sealed interface MovieAction {
    data class Play(val startFromBeginning: Boolean = false) : MovieAction

    data class PlayAtPosition(val positionMs: Long) : MovieAction

    data class PlayTrailer(val trailer: String) : MovieAction

    data object MarkAsPlayed : MovieAction

    data object UnmarkAsPlayed : MovieAction

    data object MarkAsFavorite : MovieAction

    data object UnmarkAsFavorite : MovieAction

    data object DeleteMovie : MovieAction

    data object OnBackClick : MovieAction

    data object OnHomeClick : MovieAction

    data class NavigateToPerson(val personId: UUID) : MovieAction

    data class NavigateToFilter(
        val title: String,
        val tag: String? = null,
        val studio: String? = null,
        val genre: String? = null,
    ) : MovieAction

    data class NavigateToCollection(
        val collectionId: UUID,
        val collectionName: String,
    ) : MovieAction
}
