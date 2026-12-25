package dev.jdtech.jellyfin.film.presentation.library

import androidx.paging.PagingData
import dev.jdtech.jellyfin.models.FindroidItem
import dev.jdtech.jellyfin.models.LibraryFilter
import dev.jdtech.jellyfin.models.LibraryFilterOptions
import dev.jdtech.jellyfin.models.SortBy
import dev.jdtech.jellyfin.models.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

data class LibraryState(
    val items: Flow<PagingData<FindroidItem>> = emptyFlow(),
    val sortBy: SortBy = SortBy.NAME,
    val sortOrder: SortOrder = SortOrder.ASCENDING,
    val filter: LibraryFilter = LibraryFilter(),
    val filterOptions: LibraryFilterOptions = LibraryFilterOptions(),
    val isLoading: Boolean = false,
    val error: Exception? = null,
)
