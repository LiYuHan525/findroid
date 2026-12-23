package dev.jdtech.jellyfin.presentation.film.components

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.models.FindroidPerson
import dev.jdtech.jellyfin.presentation.theme.spacings
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter

data class ParsedPersonOverview(
    val tags: List<String>,
    val remainingOverview: String,
)

private val PERSON_TAG_REGEX =
    Regex("^(三围|罩杯|BWH|Measurements|Cup)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE)

fun parsePersonOverviewTags(overview: String): ParsedPersonOverview {
    if (overview.isBlank()) return ParsedPersonOverview(emptyList(), "")

    val tags = mutableListOf<String>()
    val remainingLines = mutableListOf<String>()

    overview.lines().forEach { line ->
        val trimmed = line.trim()
        val match = PERSON_TAG_REGEX.matchEntire(trimmed)
        if (match != null) {
            val label = match.groupValues[1].trim()
            val value = match.groupValues[2].trim()
            if (value.isNotEmpty()) {
                tags.add("$label: $value")
            }
        } else {
            remainingLines.add(line)
        }
    }

    return ParsedPersonOverview(
        tags = tags,
        remainingOverview = remainingLines.joinToString("\n").trim(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonMetadataSection(
    person: FindroidPerson,
    modifier: Modifier = Modifier,
) {
    val parsed = remember(person.overview) { parsePersonOverviewTags(person.overview) }
    val hasBirthday = person.premiereDate != null
    val hasBirthplace = person.productionLocations.isNotEmpty()
    val hasTags = parsed.tags.isNotEmpty()

    if (!hasBirthday && !hasBirthplace && !hasTags) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
    ) {
        person.premiereDate?.let { birthday ->
            val birthDate = birthday.toLocalDate()
            val age = Period.between(birthDate, LocalDate.now()).years
            val dateText = birthDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val displayText = if (age > 0) "$dateText ($age)" else dateText
            Text(
                text = "${stringResource(CoreR.string.birthday)}: $displayText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (hasBirthplace) {
            Text(
                text =
                    "${stringResource(CoreR.string.birthplace)}: ${person.productionLocations.joinToString()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (hasTags) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
            ) {
                parsed.tags.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
