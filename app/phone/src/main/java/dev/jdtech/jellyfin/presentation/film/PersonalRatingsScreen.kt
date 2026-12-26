package dev.jdtech.jellyfin.presentation.film

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.recalculateWindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.presentation.film.components.DeleteMovieDialog
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.presentation.utils.LocalOfflineMode
import dev.jdtech.jellyfin.presentation.utils.plus
import dev.jdtech.jellyfin.utils.MovieRatingStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonalRatingsScreen(
    onMovieClick: (FindroidMovie) -> Unit,
    navigateBack: () -> Unit,
    viewModel: PersonalRatingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val isOfflineMode = LocalOfflineMode.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val summaries by MovieRatingStore.summariesByItem.collectAsState()

    var pendingDeleteMovie by remember { mutableStateOf<FindroidMovie?>(null) }

    val filteredItems =
        remember(state.moviesById, summaries, state.filter, state.minTwoRatings, state.sort) {
            val combined =
                summaries.values.mapNotNull { summary ->
                    val movie = state.moviesById[summary.itemId] ?: return@mapNotNull null
                    RatedMovieItem(movie = movie, summary = summary)
                }
            val filtered = combined.filter { item ->
                val matchesTier =
                    when (state.filter) {
                        PersonalRatingFilter.ALL -> true
                        PersonalRatingFilter.BAD -> item.summary.average <= 1.5f
                        PersonalRatingFilter.MID ->
                            item.summary.average > 1.5f && item.summary.average < 2.5f
                        PersonalRatingFilter.GOOD -> item.summary.average >= 2.5f
                    }
                val matchesCount = !state.minTwoRatings || item.summary.count >= 2
                matchesTier && matchesCount
            }
            when (state.sort) {
                PersonalRatingSort.AVG_ASC ->
                    filtered.sortedWith(
                        compareBy<RatedMovieItem> { it.summary.average }
                            .thenByDescending { it.summary.count },
                    )
                PersonalRatingSort.AVG_DESC ->
                    filtered.sortedWith(
                        compareByDescending<RatedMovieItem> { it.summary.average }
                            .thenByDescending { it.summary.count },
                    )
                PersonalRatingSort.COUNT_DESC ->
                    filtered.sortedWith(
                        compareByDescending<RatedMovieItem> { it.summary.count }
                            .thenBy { it.summary.average },
                    )
                PersonalRatingSort.LATEST_DESC ->
                    filtered.sortedByDescending { it.summary.latestAt }
            }
        }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier =
            Modifier.fillMaxSize()
                .recalculateWindowInsets()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("我的评价 (${filteredItems.size})") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_arrow_left),
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.loadRatedMovies() }) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_rotate_ccw),
                            contentDescription = "刷新",
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacings.default),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PersonalRatingFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.filter == filter,
                        onClick = { viewModel.setFilter(filter) },
                        label = { Text(filter.label) },
                    )
                }
                FilterChip(
                    selected = state.minTwoRatings,
                    onClick = { viewModel.toggleMinTwoRatings() },
                    label = { Text("评价 ≥ 2 次") },
                )
            }

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacings.default),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PersonalRatingSort.entries.forEach { sort ->
                    FilterChip(
                        selected = state.sort == sort,
                        onClick = { viewModel.setSort(sort) },
                        label = { Text(sort.label) },
                    )
                }
            }

            if (state.missingIds.isNotEmpty() && !state.isLoading) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(horizontal = MaterialTheme.spacings.default, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "有 ${state.missingIds.size} 条已失效记录（服务器已删除或暂不可达）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.cleanMissingRatings() }) {
                        Text("清理")
                    }
                }
            }

            when {
                state.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text =
                                if (summaries.isEmpty()) {
                                    "还没有评价记录，在播放时或详情页点「差 / 中 / 好」即可积累"
                                } else {
                                    "当前筛选条件下没有影片"
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(MaterialTheme.spacings.default),
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding =
                            PaddingValues(all = MaterialTheme.spacings.default) +
                                PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
                    ) {
                        items(filteredItems, key = { it.movie.id }) { item ->
                            RatedMovieRow(
                                item = item,
                                isDeleting = state.isDeletingId == item.movie.id,
                                canDelete = item.movie.canDelete && !isOfflineMode,
                                onClick = { onMovieClick(item.movie) },
                                onDeleteClick = { pendingDeleteMovie = item.movie },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteMovie?.let { movie ->
        DeleteMovieDialog(
            onDelete = {
                pendingDeleteMovie = null
                viewModel.deleteMovieFromServer(movie) { success, err ->
                    Toast.makeText(
                            context,
                            if (success) "已删除：${movie.name}" else (err ?: "删除失败"),
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                }
            },
            onDismiss = { pendingDeleteMovie = null },
        )
    }
}

@Composable
private fun RatedMovieRow(
    item: RatedMovieItem,
    isDeleting: Boolean,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()) }
    val movie = item.movie
    val summary = item.summary

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier.width(72.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                val imageModel = movie.images.primary ?: movie.images.backdrop
                if (imageModel != null) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = movie.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = summary.averageFormatted,
                        color = Color.White,
                        style =
                            MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier =
                            Modifier.background(
                                    color = MovieRatingStore.tierColor(summary.average),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    movie.communityRating
                        ?.takeIf { it > 0f }
                        ?.let { communityRating ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_star),
                                    contentDescription = null,
                                    tint = Color(0xFFF2C94C),
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = String.format(Locale.US, "%.1f", communityRating),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                }
                Text(
                    text =
                        "共 ${summary.count} 次 · 好${summary.goodCount} 中${summary.midCount} 差${summary.badCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "最近评价：${dateFormat.format(Date(summary.latestAt))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (canDelete) {
                if (isDeleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = onDeleteClick) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_trash),
                            contentDescription = "从服务器删除",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
