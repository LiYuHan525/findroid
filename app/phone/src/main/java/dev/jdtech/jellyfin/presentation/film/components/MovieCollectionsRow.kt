package dev.jdtech.jellyfin.presentation.film.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.jdtech.jellyfin.models.FindroidBoxSet
import dev.jdtech.jellyfin.presentation.theme.spacings

@Composable
fun MovieCollectionsRow(
    collections: List<FindroidBoxSet>,
    onCollectionClick: (FindroidBoxSet) -> Unit,
    contentPadding: PaddingValues,
) {
    if (collections.isEmpty()) return

    Column(modifier = Modifier.padding(contentPadding)) {
        Text(
            text = "所属合集",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(MaterialTheme.spacings.small))
    }
    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.medium),
    ) {
        items(items = collections, key = { it.id }) { collection ->
            ItemCard(
                item = collection,
                direction = Direction.VERTICAL,
                onClick = { onCollectionClick(collection) },
            )
        }
    }
}
