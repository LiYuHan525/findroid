package dev.jdtech.jellyfin.film.presentation.movie

import dev.jdtech.jellyfin.models.FindroidBoxSet
import dev.jdtech.jellyfin.models.FindroidItemPerson
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.models.VideoMetadata

data class MovieState(
    val movie: FindroidMovie? = null,
    val videoMetadata: VideoMetadata? = null,
    val actors: List<FindroidItemPerson> = emptyList(),
    val director: FindroidItemPerson? = null,
    val writers: List<FindroidItemPerson> = emptyList(),
    val collections: List<FindroidBoxSet> = emptyList(),
    val displayExtraInfo: Boolean = false,
    val backdropImageTags: List<String> = emptyList(),
    val thumbTag: String? = null,
    val primaryTag: String? = null,
    val serverBaseUrl: String = "",
    val isDeleting: Boolean = false,
    val error: Exception? = null,
)
