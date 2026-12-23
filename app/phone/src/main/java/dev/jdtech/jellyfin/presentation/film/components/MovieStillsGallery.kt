package dev.jdtech.jellyfin.presentation.film.components

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.window.core.layout.WindowSizeClass
import coil3.compose.AsyncImage
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.presentation.theme.spacings
import java.util.UUID

@Composable
fun MovieStillsGallery(
    movieId: UUID,
    serverBaseUrl: String,
    backdropImageTags: List<String>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    if (backdropImageTags.isEmpty() || serverBaseUrl.isBlank()) return

    var selectedIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val configuration = LocalConfiguration.current
    val columns =
        when {
            windowSizeClass.isWidthAtLeastBreakpoint(
                WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND,
            ) -> 4
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ||
                configuration.orientation == Configuration.ORIENTATION_LANDSCAPE -> 3
            else -> 2
        }

    val thumbnailUrls =
        remember(movieId, serverBaseUrl, backdropImageTags) {
            backdropImageTags.mapIndexed { index, tag ->
                buildBackdropImageUrl(
                    baseUrl = serverBaseUrl,
                    movieId = movieId,
                    index = index,
                    tag = tag,
                    maxWidth = 600,
                    quality = 90,
                )
            }
        }

    val originalUrls =
        remember(movieId, serverBaseUrl, backdropImageTags) {
            backdropImageTags.mapIndexed { index, tag ->
                buildBackdropImageUrl(
                    baseUrl = serverBaseUrl,
                    movieId = movieId,
                    index = index,
                    tag = tag,
                )
            }
        }

    Column(modifier = modifier.fillMaxWidth().padding(contentPadding)) {
        Text(
            text = stringResource(CoreR.string.stills_count, backdropImageTags.size),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(MaterialTheme.spacings.small))
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val spacing = MaterialTheme.spacings.small
            val rowCount = (thumbnailUrls.size + columns - 1) / columns
            val itemWidth = (maxWidth - spacing * (columns - 1)) / columns
            val itemHeight = itemWidth * 9f / 16f
            val gridHeight = itemHeight * rowCount + spacing * (rowCount - 1).coerceAtLeast(0)

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxWidth().height(gridHeight),
                userScrollEnabled = false,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                itemsIndexed(
                    items = thumbnailUrls,
                    key = { index, uri -> "$index:$uri" },
                ) { index, thumbnailUri ->
                    AsyncImage(
                        model = thumbnailUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier.fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { selectedIndex = index },
                    )
                }
            }
        }
    }

    selectedIndex?.let { index ->
        StillsLightboxDialog(
            imageUrls = originalUrls,
            initialIndex = index,
            onDismiss = { selectedIndex = null },
        )
    }
}

private fun buildBackdropImageUrl(
    baseUrl: String,
    movieId: UUID,
    index: Int,
    tag: String,
    maxWidth: Int? = null,
    quality: Int? = null,
): Uri {
    val builder =
        Uri.parse(baseUrl)
            .buildUpon()
            .appendEncodedPath("Items/$movieId/Images/Backdrop/$index")
            .appendQueryParameter("tag", tag)
    if (maxWidth != null) {
        builder.appendQueryParameter("maxWidth", maxWidth.toString())
    }
    if (quality != null) {
        builder.appendQueryParameter("quality", quality.toString())
    }
    return builder.build()
}
