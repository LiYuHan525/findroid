package dev.jdtech.jellyfin.presentation.film

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.repository.JellyfinRepository
import dev.jdtech.jellyfin.utils.MovieRatingStore
import dev.jdtech.jellyfin.utils.MovieRatingSummary
import dev.jdtech.jellyfin.utils.VideoBookmarkStore
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

enum class PersonalRatingFilter(val label: String) {
    ALL("全部"),
    BAD("差 ≤1.5"),
    MID("中"),
    GOOD("好 ≥2.5"),
}

enum class PersonalRatingSort(val label: String) {
    AVG_ASC("均分从低到高"),
    AVG_DESC("均分从高到低"),
    COUNT_DESC("评价次数"),
    LATEST_DESC("最近评价"),
}

data class RatedMovieItem(
    val movie: FindroidMovie,
    val summary: MovieRatingSummary,
)

data class PersonalRatingsState(
    val isLoading: Boolean = false,
    val isDeletingId: UUID? = null,
    val moviesById: Map<String, FindroidMovie> = emptyMap(),
    val missingIds: List<String> = emptyList(),
    val errorMessage: String? = null,
    val filter: PersonalRatingFilter = PersonalRatingFilter.ALL,
    val minTwoRatings: Boolean = false,
    val sort: PersonalRatingSort = PersonalRatingSort.AVG_ASC,
)

@HiltViewModel
class PersonalRatingsViewModel
@Inject
constructor(
    private val repository: JellyfinRepository,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _state = MutableStateFlow(PersonalRatingsState())
    val state: StateFlow<PersonalRatingsState> = _state.asStateFlow()

    init {
        MovieRatingStore.ensureLoaded(appContext)
        loadRatedMovies()
    }

    fun loadRatedMovies() {
        MovieRatingStore.ensureLoaded(appContext)
        val ratedIds = MovieRatingStore.summariesByItem.value.keys.toList()
        if (ratedIds.isEmpty()) {
            _state.update {
                it.copy(
                    isLoading = false,
                    moviesById = emptyMap(),
                    missingIds = emptyList(),
                    errorMessage = null,
                )
            }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val semaphore = Semaphore(6)
            val loadedMap = mutableMapOf<String, FindroidMovie>()
            val missing = mutableListOf<String>()

            val results = coroutineScope {
                ratedIds
                    .map { idStr ->
                        async {
                            semaphore.withPermit {
                                val uuid =
                                    try {
                                        UUID.fromString(idStr)
                                    } catch (_: Exception) {
                                        return@withPermit idStr to null
                                    }
                                val movie =
                                    try {
                                        repository.getMovie(uuid)
                                    } catch (_: Exception) {
                                        null
                                    }
                                idStr to movie
                            }
                        }
                    }
                    .awaitAll()
            }

            results.forEach { (idStr, movie) ->
                if (movie != null) {
                    loadedMap[idStr] = movie
                } else {
                    missing.add(idStr)
                }
            }

            _state.update {
                it.copy(
                    isLoading = false,
                    moviesById = loadedMap,
                    missingIds = missing,
                )
            }
        }
    }

    fun setFilter(filter: PersonalRatingFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun toggleMinTwoRatings() {
        _state.update { it.copy(minTwoRatings = !it.minTwoRatings) }
    }

    fun setSort(sort: PersonalRatingSort) {
        _state.update { it.copy(sort = sort) }
    }

    fun deleteMovieFromServer(movie: FindroidMovie, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(isDeletingId = movie.id) }
            try {
                repository.deleteItem(movie.id)
                VideoBookmarkStore.deleteAllForItem(appContext, movie.id)
                MovieRatingStore.deleteAllForItem(appContext, movie.id)
                _state.update { current ->
                    current.copy(
                        isDeletingId = null,
                        moviesById = current.moviesById - movie.id.toString(),
                    )
                }
                onResult(true, null)
            } catch (e: Exception) {
                _state.update { it.copy(isDeletingId = null) }
                onResult(false, e.message ?: "删除失败")
            }
        }
    }

    fun cleanMissingRatings() {
        val missing = _state.value.missingIds
        missing.forEach { idStr ->
            try {
                MovieRatingStore.deleteAllForItem(appContext, UUID.fromString(idStr))
            } catch (_: Exception) {
                // Ignore invalid UUID
            }
        }
        _state.update { it.copy(missingIds = emptyList()) }
    }
}
