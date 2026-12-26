package dev.jdtech.jellyfin.presentation.film.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.utils.MovieRatingEntry
import dev.jdtech.jellyfin.utils.MovieRatingStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun MovieRatingSection(
    movieId: UUID,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { MovieRatingStore.ensureLoaded(context) }

    val summaries by MovieRatingStore.summariesByItem.collectAsState()
    val allRatings by MovieRatingStore.ratingsByItem.collectAsState()
    val summary = summaries[movieId.toString()]
    val entries = allRatings[movieId.toString()].orEmpty()

    var showHistoryDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier =
                    Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable(
                        enabled = entries.isNotEmpty(),
                    ) {
                        showHistoryDialog = true
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "我的评价",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (summary != null) {
                        Text(
                            text = summary.averageFormatted,
                            color = Color.White,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                            modifier =
                                Modifier.background(
                                        color = MovieRatingStore.tierColor(summary.average),
                                        shape = RoundedCornerShape(4.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text =
                        if (summary != null) {
                            "共 ${summary.count} 次 · 好${summary.goodCount} 中${summary.midCount} 差${summary.badCount}（点击管理）"
                        } else {
                            "尚未评价，点击右侧快速记录"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickRatingButton(
                    label = "差",
                    color = MovieRatingStore.scoreColor(MovieRatingStore.SCORE_BAD),
                    onClick = {
                        val updated =
                            MovieRatingStore.addRating(
                                context,
                                movieId,
                                MovieRatingStore.SCORE_BAD,
                            )
                        Toast.makeText(
                                context,
                                "已评价：差 · 均分 ${updated.averageFormatted} (${updated.count}次)",
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    },
                )
                QuickRatingButton(
                    label = "中",
                    color = MovieRatingStore.scoreColor(MovieRatingStore.SCORE_MID),
                    onClick = {
                        val updated =
                            MovieRatingStore.addRating(
                                context,
                                movieId,
                                MovieRatingStore.SCORE_MID,
                            )
                        Toast.makeText(
                                context,
                                "已评价：中 · 均分 ${updated.averageFormatted} (${updated.count}次)",
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    },
                )
                QuickRatingButton(
                    label = "好",
                    color = MovieRatingStore.scoreColor(MovieRatingStore.SCORE_GOOD),
                    onClick = {
                        val updated =
                            MovieRatingStore.addRating(
                                context,
                                movieId,
                                MovieRatingStore.SCORE_GOOD,
                            )
                        Toast.makeText(
                                context,
                                "已评价：好 · 均分 ${updated.averageFormatted} (${updated.count}次)",
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    },
                )
            }
        }
    }

    if (showHistoryDialog) {
        RatingHistoryDialog(
            entries = entries,
            onDeleteEntry = { entryId ->
                MovieRatingStore.deleteEntry(context, movieId, entryId)
            },
            onDismiss = { showHistoryDialog = false },
        )
    }
}

@Composable
private fun QuickRatingButton(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.9f),
    ) {
        Text(
            text = label,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun RatingHistoryDialog(
    entries: List<MovieRatingEntry>,
    onDeleteEntry: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("历次评价 (${entries.size})") },
        text = {
            if (entries.isEmpty()) {
                Text("暂无评价记录")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
                ) {
                    items(entries, key = { it.id }) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = MovieRatingStore.scoreLabel(entry.score),
                                color = Color.White,
                                style =
                                    MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                modifier =
                                    Modifier.background(
                                            color = MovieRatingStore.scoreColor(entry.score),
                                            shape = RoundedCornerShape(4.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                            Text(
                                text = dateFormat.format(Date(entry.createdAt)),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onDeleteEntry(entry.id) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_trash),
                                    contentDescription = "删除此条评价",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
