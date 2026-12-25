package dev.jdtech.jellyfin.film.presentation.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.models.CollectionType
import dev.jdtech.jellyfin.models.LibraryFilter
import dev.jdtech.jellyfin.models.SortBy
import dev.jdtech.jellyfin.models.SortOrder
import dev.jdtech.jellyfin.repository.JellyfinRepository
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind

@HiltViewModel
class LibraryViewModel
@Inject
constructor(
    private val jellyfinRepository: JellyfinRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryState())
    val state = _state.asStateFlow()

    private val eventsChannel = Channel<LibraryEvent>()
    val events = eventsChannel.receiveAsFlow()

    lateinit var parentId: UUID
    lateinit var libraryType: CollectionType

    lateinit var sortBy: SortBy
    lateinit var sortOrder: SortOrder
    private var currentFilter: LibraryFilter = LibraryFilter()
    private var filterOptionsLoaded: Boolean = false

    fun setup(parentId: UUID, libraryType: CollectionType) {
        this.parentId = parentId
        this.libraryType = libraryType
    }

    private fun resolveItemTypes(): List<BaseItemKind>? =
        when (libraryType) {
            CollectionType.Movies -> listOf(BaseItemKind.MOVIE)
            CollectionType.TvShows -> listOf(BaseItemKind.SERIES)
            CollectionType.BoxSets -> listOf(BaseItemKind.BOX_SET)
            CollectionType.Mixed,
            CollectionType.Folders ->
                listOf(BaseItemKind.FOLDER, BaseItemKind.MOVIE, BaseItemKind.SERIES)
            else -> null
        }

    fun loadItems() {
        val itemType = resolveItemTypes()
        val recursive = itemType == null || !itemType.contains(BaseItemKind.FOLDER)

        viewModelScope.launch {
            _state.emit(_state.value.copy(isLoading = true, error = null))

            initSorting()
            loadFilterOptionsIfNeeded(itemType)

            try {
                val items =
                    jellyfinRepository
                        .getItemsPaging(
                            parentId = parentId,
                            includeTypes = itemType,
                            recursive = recursive,
                            sortBy =
                                if (
                                    libraryType == CollectionType.TvShows &&
                                        sortBy == SortBy.DATE_PLAYED
                                )
                                    SortBy.SERIES_DATE_PLAYED
                                else sortBy, // Jellyfin uses a different enum for sorting series by
                            // data played
                            sortOrder = sortOrder,
                            filter = currentFilter.takeIf { it.isActive },
                        )
                        .cachedIn(viewModelScope)
                _state.emit(_state.value.copy(items = items))
            } catch (e: Exception) {
                _state.emit(_state.value.copy(error = e))
            }
        }
    }

    private fun loadFilterOptionsIfNeeded(itemTypes: List<BaseItemKind>?) {
        if (filterOptionsLoaded) return
        filterOptionsLoaded = true
        viewModelScope.launch {
            val options =
                jellyfinRepository.getLibraryFilterOptions(
                    parentId = parentId,
                    includeTypes = itemTypes,
                )
            _state.emit(_state.value.copy(filterOptions = options))
        }
    }

    private fun pickRandomItem() {
        val itemTypes =
            when (libraryType) {
                CollectionType.Movies -> listOf(BaseItemKind.MOVIE)
                CollectionType.TvShows -> listOf(BaseItemKind.SERIES)
                CollectionType.BoxSets -> listOf(BaseItemKind.BOX_SET)
                else -> listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES)
            }
        viewModelScope.launch {
            try {
                val item =
                    jellyfinRepository.getRandomItem(
                        parentId = parentId,
                        includeTypes = itemTypes,
                        recursive = true,
                        filter = currentFilter.takeIf { it.isActive },
                    )
                if (item != null) {
                    eventsChannel.send(LibraryEvent.OpenRandomItem(item))
                } else {
                    eventsChannel.send(LibraryEvent.NoRandomItemFound)
                }
            } catch (_: Exception) {
                eventsChannel.send(LibraryEvent.NoRandomItemFound)
            }
        }
    }

    private suspend fun initSorting() {
        if (!::sortBy.isInitialized || !::sortOrder.isInitialized) {
            sortBy = SortBy.fromString(appPreferences.getValue(appPreferences.sortBy))
            sortOrder = SortOrder.fromString(appPreferences.getValue(appPreferences.sortOrder))
            _state.emit(_state.value.copy(sortBy = sortBy, sortOrder = sortOrder))
        }
    }

    private fun setSorting(sortBy: SortBy, sortOrder: SortOrder) {
        this.sortBy = sortBy
        this.sortOrder = sortOrder
        viewModelScope.launch {
            _state.emit(_state.value.copy(sortBy = sortBy, sortOrder = sortOrder))
            appPreferences.setValue(appPreferences.sortBy, sortBy.toString())
            appPreferences.setValue(appPreferences.sortOrder, sortOrder.toString())
        }
    }

    fun onAction(action: LibraryAction) {
        when (action) {
            is LibraryAction.ChangeSorting -> {
                if (action.sortBy != this.sortBy || action.sortOrder != this.sortOrder) {
                    setSorting(sortBy = action.sortBy, sortOrder = action.sortOrder)
                    loadItems()
                }
            }
            is LibraryAction.ChangeFilter -> {
                if (action.filter != currentFilter) {
                    currentFilter = action.filter
                    viewModelScope.launch {
                        _state.emit(_state.value.copy(filter = currentFilter))
                    }
                    loadItems()
                }
            }
            is LibraryAction.PickRandomItem -> pickRandomItem()
            else -> Unit
        }
    }
}
