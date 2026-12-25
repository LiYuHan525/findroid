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
    val aliases: String? = null,
    val remainingOverview: String,
)

private val PERSON_TAG_REGEX =
    Regex("^(身高|三围|罩杯|Height|BWH|Measurements|Cup)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE)

private val PERSON_ALIAS_REGEX =
    Regex("^(别名|Alias|Aliases)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE)

fun parsePersonOverviewTags(overview: String): ParsedPersonOverview {
    if (overview.isBlank()) return ParsedPersonOverview(emptyList(), null, "")

    val tags = mutableListOf<String>()
    var aliases: String? = null
    val remainingLines = mutableListOf<String>()

    overview.lines().forEach { line ->
        val trimmed = line.trim()
        val tagMatch = PERSON_TAG_REGEX.matchEntire(trimmed)
        val aliasMatch = PERSON_ALIAS_REGEX.matchEntire(trimmed)
        when {
            tagMatch != null -> {
                val label = tagMatch.groupValues[1].trim()
                val value = tagMatch.groupValues[2].trim()
                if (value.isNotEmpty()) {
                    tags.add("$label: $value")
                }
            }
            aliasMatch != null -> {
                val value = aliasMatch.groupValues[2].trim()
                if (value.isNotEmpty()) {
                    aliases = value
                }
            }
            else -> remainingLines.add(line)
        }
    }

    return ParsedPersonOverview(
        tags = tags,
        aliases = aliases,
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
    val hasAliases = !parsed.aliases.isNullOrBlank()
    val hasBirthday = person.premiereDate != null
    val hasBirthplace = person.productionLocations.isNotEmpty()
    val hasTags = parsed.tags.isNotEmpty()

    if (!hasAliases && !hasBirthday && !hasBirthplace && !hasTags) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.small),
    ) {
        parsed.aliases?.let { aliases ->
            Text(
                text = "别名: $aliases",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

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
