package dev.jdtech.jellyfin.presentation.film.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.utils.VideoBookmark
import dev.jdtech.jellyfin.utils.VideoBookmarkStore
import java.io.File
import java.util.UUID

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MovieBookmarksRow(
    movieId: UUID,
    onBookmarkClick: (positionMs: Long) -> Unit,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    VideoBookmarkStore.ensureLoaded(context)
    val allBookmarks by VideoBookmarkStore.bookmarksByItem.collectAsState()
    val bookmarks =
        remember(allBookmarks, movieId) {
            allBookmarks[movieId.toString()].orEmpty().sortedBy { it.positionMs }
        }

    if (bookmarks.isEmpty()) return

    var editingBookmark by remember { mutableStateOf<VideoBookmark?>(null) }

    Column(modifier = Modifier.padding(contentPadding)) {
        Text(
            text = "收藏时间点 (${bookmarks.size})",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(MaterialTheme.spacings.small))
    }

    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.medium),
    ) {
        items(items = bookmarks, key = { it.id }) { bookmark ->
            val thumbFile =
                remember(bookmark.thumbnailPath) {
                    bookmark.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                }
            Column(
                modifier =
                    Modifier.width(160.dp)
                        .clip(MaterialTheme.shapes.small)
                        .combinedClickable(
                            onClick = { onBookmarkClick(bookmark.positionMs) },
                            onLongClick = { editingBookmark = bookmark },
                        ),
            ) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    if (thumbFile != null) {
                        AsyncImage(
                            model = thumbFile,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Text(
                        text = VideoBookmarkStore.formatTimestamp(bookmark.positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier =
                            Modifier.align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .background(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (bookmark.title.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = bookmark.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(MaterialTheme.spacings.medium))

    editingBookmark?.let { target ->
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { editingBookmark = null },
            title = { Text("编辑时间点 (${VideoBookmarkStore.formatTimestamp(target.positionMs)})") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text("标题（可选）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        VideoBookmarkStore.updateBookmarkTitle(
                            context = context,
                            itemId = movieId,
                            bookmarkId = target.id,
                            title = titleInput,
                        )
                        editingBookmark = null
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        VideoBookmarkStore.deleteBookmark(
                            context = context,
                            itemId = movieId,
                            bookmarkId = target.id,
                        )
                        editingBookmark = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}
