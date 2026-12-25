package dev.jdtech.jellyfin.models

enum class WatchStateFilter {
    ALL,
    UNPLAYED,
    PLAYED,
}

data class LibraryFilter(
    val watchState: WatchStateFilter = WatchStateFilter.ALL,
    val onlyFavorite: Boolean = false,
    val only4K: Boolean = false,
    val selectedTags: Set<String> = emptySet(),
    val selectedGenres: Set<String> = emptySet(),
) {
    val isActive: Boolean
        get() =
            watchState != WatchStateFilter.ALL ||
                onlyFavorite ||
                only4K ||
                selectedTags.isNotEmpty() ||
                selectedGenres.isNotEmpty()
}

data class LibraryFilterOptions(
    val tags: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
)
