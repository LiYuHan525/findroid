package dev.jdtech.jellyfin.presentation.film.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.models.LibraryFilter
import dev.jdtech.jellyfin.models.LibraryFilterOptions
import dev.jdtech.jellyfin.models.WatchStateFilter
import dev.jdtech.jellyfin.presentation.theme.spacings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryFilterDialog(
    currentFilter: LibraryFilter,
    options: LibraryFilterOptions,
    onApply: (LibraryFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(currentFilter) { mutableStateOf(currentFilter) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("多维筛选") },
        text = {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
            ) {
                Text("观看状态", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.watchState == WatchStateFilter.ALL,
                        onClick = { draft = draft.copy(watchState = WatchStateFilter.ALL) },
                        label = { Text("全部") },
                    )
                    FilterChip(
                        selected = draft.watchState == WatchStateFilter.UNPLAYED,
                        onClick = { draft = draft.copy(watchState = WatchStateFilter.UNPLAYED) },
                        label = { Text("未看") },
                    )
                    FilterChip(
                        selected = draft.watchState == WatchStateFilter.PLAYED,
                        onClick = { draft = draft.copy(watchState = WatchStateFilter.PLAYED) },
                        label = { Text("已看") },
                    )
                }

                Text("快捷条件", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.onlyFavorite,
                        onClick = { draft = draft.copy(onlyFavorite = !draft.onlyFavorite) },
                        label = { Text("仅收藏") },
                    )
                    FilterChip(
                        selected = draft.only4K,
                        onClick = { draft = draft.copy(only4K = !draft.only4K) },
                        label = { Text("仅 4K") },
                    )
                }

                if (options.tags.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("标签", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        options.tags.take(40).forEach { tag ->
                            val selected = tag in draft.selectedTags
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next =
                                        if (selected) draft.selectedTags - tag
                                        else draft.selectedTags + tag
                                    draft = draft.copy(selectedTags = next)
                                },
                                label = { Text(tag) },
                            )
                        }
                    }
                }

                if (options.genres.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text("类型", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        options.genres.take(30).forEach { genre ->
                            val selected = genre in draft.selectedGenres
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next =
                                        if (selected) draft.selectedGenres - genre
                                        else draft.selectedGenres + genre
                                    draft = draft.copy(selectedGenres = next)
                                },
                                label = { Text(genre) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(draft)
                    onDismiss()
                },
            ) {
                Text("应用")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        onApply(LibraryFilter())
                        onDismiss()
                    },
                ) {
                    Text("重置")
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}
