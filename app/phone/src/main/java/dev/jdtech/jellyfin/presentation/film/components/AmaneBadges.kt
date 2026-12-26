package dev.jdtech.jellyfin.presentation.film.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.jdtech.jellyfin.core.R as CoreR
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.presentation.theme.spacings
import dev.jdtech.jellyfin.utils.MovieRatingStore
import java.util.Locale
import org.jellyfin.sdk.model.api.MediaStreamType

data class AmaneBadge(
    val label: String,
    val containerColor: Color,
    val contentColor: Color = Color.White,
)

private val SUFFIX_C_REGEX = Regex("(?:^|[-_])U?C(?:$|[-_.])", RegexOption.IGNORE_CASE)
private val SUFFIX_U_REGEX = Regex("(?:^|[-_])U(?:$|[-_.])", RegexOption.IGNORE_CASE)
private val CHINESE_LANGS = setOf("zh", "chi", "zho", "chs", "cht", "zh-cn", "zh-tw", "zh-hk")

fun extractAmaneBadges(movie: FindroidMovie): List<AmaneBadge> {
    val badges = mutableListOf<AmaneBadge>()
    val labels = (movie.tags + movie.genres).map { it.trim() }.filter { it.isNotEmpty() }
    val lowerLabels = labels.map { it.lowercase() }
    val sourceTexts = movie.sources.flatMap { listOf(it.name, it.path) }.filter { it.isNotBlank() }

    fun hasLabel(vararg keywords: String): Boolean = lowerLabels.any { label ->
        keywords.any { kw -> label.contains(kw) }
    }

    fun hasSourceText(vararg keywords: String): Boolean = sourceTexts.any { text ->
        val lower = text.lowercase()
        keywords.any { kw -> lower.contains(kw) }
    }

    // 1. Mosaic / Release status (mutually exclusive by specificity)
    when {
        hasLabel("无码破解", "破解", "decensored") || hasSourceText("无码破解", "破解", "decensored") ->
            badges.add(
                AmaneBadge(
                    label = "破解",
                    containerColor = Color(0xFFD97706).copy(alpha = 0.9f),
                ),
            )
        hasLabel("无码流出", "流出", "leaked") || hasSourceText("无码流出", "流出", "leaked") ->
            badges.add(
                AmaneBadge(
                    label = "流出",
                    containerColor = Color(0xFFDC2626).copy(alpha = 0.9f),
                ),
            )
        hasLabel("无码", "uncensored") ||
            hasSourceText("无码", "uncensored") ||
            sourceTexts.any { SUFFIX_U_REGEX.containsMatchIn(it) } ->
            badges.add(
                AmaneBadge(
                    label = "无码",
                    containerColor = Color(0xFF7C3AED).copy(alpha = 0.9f),
                ),
            )
        hasLabel("有码", "censored") ->
            badges.add(
                AmaneBadge(
                    label = "有码",
                    containerColor = Color(0xFF475569).copy(alpha = 0.9f),
                ),
            )
    }

    // 2. Chinese subtitle indicator
    val hasChineseSubStream =
        movie.sources.any { source ->
            source.mediaStreams.any { stream ->
                stream.type == MediaStreamType.SUBTITLE &&
                    stream.language.lowercase() in CHINESE_LANGS
            }
        }
    val hasChineseSub =
        hasChineseSubStream ||
            hasLabel("中字", "中文字幕", "chinese sub") ||
            hasSourceText("中字") ||
            sourceTexts.any { SUFFIX_C_REGEX.containsMatchIn(it) }

    if (hasChineseSub) {
        badges.add(
            AmaneBadge(
                label = "中字",
                containerColor = Color(0xFF059669).copy(alpha = 0.9f),
            ),
        )
    }

    // 3. Video quality badges (4K / HDR / DV)
    val videoStreams =
        movie.sources.flatMap { it.mediaStreams }.filter { it.type == MediaStreamType.VIDEO }
    val is4K =
        videoStreams.any { (it.width ?: 0) >= 3800 || (it.height ?: 0) >= 2000 } ||
            hasLabel("4k", "2160p") ||
            hasSourceText("2160p", "4k")
    if (is4K) {
        badges.add(
            AmaneBadge(
                label = "4K",
                containerColor = Color(0xFF2563EB).copy(alpha = 0.9f),
            ),
        )
    }
    val isDoVi = videoStreams.any {
        it.videoDoViTitle != null ||
            it.videoRangeType?.name?.contains("DOVI", ignoreCase = true) == true
    }
    val isHdr =
        !isDoVi &&
            videoStreams.any {
                val range = it.videoRangeType?.name.orEmpty()
                range.contains("HDR", ignoreCase = true)
            }
    if (isDoVi) {
        badges.add(
            AmaneBadge(
                label = "DV",
                containerColor = Color(0xFF0D9488).copy(alpha = 0.9f),
            ),
        )
    } else if (isHdr) {
        badges.add(
            AmaneBadge(
                label = "HDR",
                containerColor = Color(0xFF0D9488).copy(alpha = 0.9f),
            ),
        )
    }

    return badges
}

@Composable
fun AmanePosterBadges(
    movie: FindroidMovie,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LaunchedEffect(context) { MovieRatingStore.ensureLoaded(context) }

    val badges =
        remember(movie.id, movie.tags, movie.genres, movie.sources) { extractAmaneBadges(movie) }
    val rating = movie.communityRating?.takeIf { it > 0f }
    val personalSummaries by MovieRatingStore.summariesByItem.collectAsState()
    val personalSummary = personalSummaries[movie.id.toString()]

    if (badges.isEmpty() && rating == null && personalSummary == null) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (badges.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                badges.forEach { badge ->
                    Text(
                        text = badge.label,
                        color = badge.contentColor,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        modifier =
                            Modifier.background(
                                    color = badge.containerColor,
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }
        if (rating != null || personalSummary != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (rating != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier =
                            Modifier.background(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_star),
                            contentDescription = null,
                            tint = Color(0xFFF2C94C),
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = String.format(Locale.US, "%.1f", rating),
                            color = Color.White,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                        )
                    }
                }
                if (personalSummary != null) {
                    Text(
                        text = personalSummary.averageFormatted,
                        color = Color.White,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                        modifier =
                            Modifier.background(
                                    color =
                                        MovieRatingStore.tierColor(personalSummary.average)
                                            .copy(alpha = 0.92f),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmaneDetailBadges(
    movie: FindroidMovie,
    modifier: Modifier = Modifier,
) {
    val badges =
        remember(movie.id, movie.tags, movie.genres, movie.sources) { extractAmaneBadges(movie) }
    if (badges.isEmpty()) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacings.extraSmall),
    ) {
        badges.forEach { badge ->
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badge.containerColor,
            ) {
                Text(
                    text = badge.label,
                    color = badge.contentColor,
                    style =
                        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}
