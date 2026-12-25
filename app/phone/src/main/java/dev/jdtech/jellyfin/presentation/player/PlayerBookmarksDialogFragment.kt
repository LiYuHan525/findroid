package dev.jdtech.jellyfin.presentation.player

import android.app.Dialog
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.DialogFragment
import coil3.compose.AsyncImage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.presentation.theme.FindroidTheme
import dev.jdtech.jellyfin.utils.VideoBookmark
import dev.jdtech.jellyfin.utils.VideoBookmarkStore
import java.io.File
import java.util.UUID

class PlayerBookmarksDialogFragment(
    private val itemId: UUID,
    private val onSeekTo: (Long) -> Unit,
    private val onBookmarksChanged: () -> Unit,
) : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val composeView =
            ComposeView(requireContext()).apply {
                setContent {
                    FindroidTheme(dynamicColor = false) {
                        PlayerBookmarksDialogContent(
                            itemId = itemId,
                            onSeekTo = { positionMs ->
                                onSeekTo(positionMs)
                                dismiss()
                            },
                            onBookmarksChanged = onBookmarksChanged,
                            onClose = { dismiss() },
                        )
                    }
                }
            }

        return MaterialAlertDialogBuilder(requireContext()).setView(composeView).create()
    }
}

@Composable
private fun PlayerBookmarksDialogContent(
    itemId: UUID,
    onSeekTo: (Long) -> Unit,
    onBookmarksChanged: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    VideoBookmarkStore.ensureLoaded(context)
    val allBookmarks by VideoBookmarkStore.bookmarksByItem.collectAsState()
    val bookmarks =
        remember(allBookmarks, itemId) {
            allBookmarks[itemId.toString()].orEmpty().sortedBy { it.positionMs }
        }

    var editingBookmark by remember { mutableStateOf<VideoBookmark?>(null) }

    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "收藏时间点 (${bookmarks.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onClose) { Text("关闭") }
            }

            Spacer(Modifier.height(8.dp))

            if (bookmarks.isEmpty()) {
                Text(
                    text = "暂无收藏时间点，点击顶部书签+按钮即可无感收藏当前画面与时间。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = bookmarks, key = { it.id }) { bookmark ->
                        PlayerBookmarkRow(
                            bookmark = bookmark,
                            onClick = { onSeekTo(bookmark.positionMs) },
                            onEditClick = { editingBookmark = bookmark },
                            onDeleteClick = {
                                VideoBookmarkStore.deleteBookmark(context, itemId, bookmark.id)
                                onBookmarksChanged()
                            },
                        )
                    }
                }
            }
        }
    }

    editingBookmark?.let { target ->
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { editingBookmark = null },
            title = { Text("编辑时间点标题") },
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
                            itemId = itemId,
                            bookmarkId = target.id,
                            title = titleInput,
                        )
                        editingBookmark = null
                        onBookmarksChanged()
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingBookmark = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PlayerBookmarkRow(
    bookmark: VideoBookmark,
    onClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onClick)
                .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.width(96.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val thumbFile = bookmark.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
            if (thumbFile != null) {
                AsyncImage(
                    model = thumbFile,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
            } else {
                Text(
                    text = VideoBookmarkStore.formatTimestamp(bookmark.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = VideoBookmarkStore.formatTimestamp(bookmark.positionMs),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (bookmark.title.isNotBlank()) {
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = "点击跳转播放",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        TextButton(onClick = onEditClick) { Text("标题") }

        IconButton(onClick = onDeleteClick) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_trash),
                contentDescription = "删除",
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}
