package dev.jdtech.jellyfin.film.presentation.filtered

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.jdtech.jellyfin.models.FindroidItem
import dev.jdtech.jellyfin.repository.JellyfinRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class FilteredItemsState(
    val items: List<FindroidItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: Exception? = null,
)

@HiltViewModel
class FilteredItemsViewModel
@Inject
constructor(
    private val repository: JellyfinRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(FilteredItemsState())
    val state = _state.asStateFlow()

    fun loadItems(
        tag: String? = null,
        studio: String? = null,
        genre: String? = null,
    ) {
        viewModelScope.launch {
            _state.emit(_state.value.copy(isLoading = true, error = null))
            try {
                val items =
                    repository.getItemsByFilter(
                        tag = tag,
                        studio = studio,
                        genre = genre,
                    )
                _state.emit(_state.value.copy(items = items, isLoading = false))
            } catch (e: Exception) {
                _state.emit(_state.value.copy(isLoading = false, error = e))
            }
        }
    }
}
