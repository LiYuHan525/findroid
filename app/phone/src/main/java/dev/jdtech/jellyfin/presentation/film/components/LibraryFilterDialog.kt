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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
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
    var searchQuery by remember { mutableStateOf("") }

    val trimmedQuery = searchQuery.trim()
    val filteredTags =
        remember(options.tags, draft.selectedTags, trimmedQuery) {
            val base =
                if (trimmedQuery.isBlank()) {
                    options.tags
                } else {
                    options.tags.filter { it.contains(trimmedQuery, ignoreCase = true) }
                }
            val selected = draft.selectedTags.filter { it in base || trimmedQuery.isBlank() }
            val unselected = base.filterNot { it in selected }
            (selected + unselected).distinct()
        }
    val filteredGenres =
        remember(options.genres, draft.selectedGenres, trimmedQuery) {
            val base =
                if (trimmedQuery.isBlank()) {
                    options.genres
                } else {
                    options.genres.filter { it.contains(trimmedQuery, ignoreCase = true) }
                }
            val selected = draft.selectedGenres.filter { it in base || trimmedQuery.isBlank() }
            val unselected = base.filterNot { it in selected }
            (selected + unselected).distinct()
        }

    val maxUnfilteredTags = 60
    val visibleTags =
        if (trimmedQuery.isBlank() && filteredTags.size > maxUnfilteredTags) {
            val selectedCount = draft.selectedTags.size
            filteredTags.take(maxOf(maxUnfilteredTags, selectedCount))
        } else {
            filteredTags
        }

    val maxUnfilteredGenres = 40
    val visibleGenres =
        if (trimmedQuery.isBlank() && filteredGenres.size > maxUnfilteredGenres) {
            val selectedCount = draft.selectedGenres.size
            filteredGenres.take(maxOf(maxUnfilteredGenres, selectedCount))
        } else {
            filteredGenres
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("多维筛选") },
        text = {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(max = 460.dp)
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

                if (options.tags.isNotEmpty() || options.genres.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索标签或类型...") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(
                                painter = painterResource(CoreR.drawable.ic_search),
                                contentDescription = null,
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        painter = painterResource(CoreR.drawable.ic_x),
                                        contentDescription = "清除",
                                    )
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (options.tags.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text =
                            if (trimmedQuery.isBlank()) {
                                "标签 (${options.tags.size})"
                            } else {
                                "标签 (${filteredTags.size}/${options.tags.size})"
                            },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (visibleTags.isEmpty()) {
                        Text(
                            text = "没有匹配的标签",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            visibleTags.forEach { tag ->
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
                        if (visibleTags.size < filteredTags.size) {
                            Text(
                                text =
                                    "已显示前 ${visibleTags.size} 个，输入上方关键字可筛选全部 ${filteredTags.size} 个标签",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (options.genres.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text =
                            if (trimmedQuery.isBlank()) {
                                "类型 (${options.genres.size})"
                            } else {
                                "类型 (${filteredGenres.size}/${options.genres.size})"
                            },
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (visibleGenres.isEmpty()) {
                        Text(
                            text = "没有匹配的类型",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            visibleGenres.forEach { genre ->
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
                        if (visibleGenres.size < filteredGenres.size) {
                            Text(
                                text =
                                    "已显示前 ${visibleGenres.size} 个，输入上方关键字可筛选全部 ${filteredGenres.size} 个类型",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
