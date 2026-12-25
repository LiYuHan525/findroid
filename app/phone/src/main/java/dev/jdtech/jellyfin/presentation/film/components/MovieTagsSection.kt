package dev.jdtech.jellyfin.presentation.film.components

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.models.FindroidSource
import dev.jdtech.jellyfin.presentation.theme.spacings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MovieTagsSection(
    studios: List<String>,
    tags: List<String>,
    providerIds: Map<String, String> = emptyMap(),
    sources: List<FindroidSource> = emptyList(),
    onStudioClick: ((String) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current

    if (studios.isEmpty() && tags.isEmpty() && providerIds.isEmpty() && sources.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
    ) {
        if (studios.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
            ) {
                Text(
                    text = "${stringResource(CoreR.string.studios)}:",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(end = 2.dp, top = 3.dp),
                )
                studios.forEach { studio ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier =
                            Modifier.clip(RoundedCornerShape(50)).let {
                                if (onStudioClick != null) {
                                    it.clickable { onStudioClick(studio) }
                                } else {
                                    it
                                }
                            },
                    ) {
                        Text(
                            text = studio,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (providerIds.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
            ) {
                providerIds.forEach { (sourceName, idValue) ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier =
                            Modifier.clip(RoundedCornerShape(50)).clickable {
                                clipboardManager.setText(AnnotatedString(idValue))
                                Toast.makeText(
                                        context,
                                        "已复制 $idValue",
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                    ) {
                        Text(
                            text = "$sourceName: $idValue",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
            ) {
                tags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier =
                            Modifier.clip(RoundedCornerShape(50)).let {
                                if (onTagClick != null) {
                                    it.clickable { onTagClick(tag) }
                                } else {
                                    it
                                }
                            },
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        sources.forEach { source ->
            val sizeText =
                if (source.size > 0L) {
                    " (${Formatter.formatFileSize(context, source.size)})"
                } else {
                    ""
                }
            val displayName =
                source.path.substringAfterLast('/').substringAfterLast('\\').ifBlank { source.name }
            if (displayName.isNotBlank()) {
                Text(
                    text = "文件: $displayName$sizeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
