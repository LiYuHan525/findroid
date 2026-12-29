package dev.jdtech.jellyfin.qb

import dev.jdtech.jellyfin.amane.AmaneMediaFile
import dev.jdtech.jellyfin.amane.AmaneMetadataItem
import dev.jdtech.jellyfin.models.FindroidMovie
import dev.jdtech.jellyfin.presentation.film.components.extractAmaneBadges
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.jellyfin.sdk.model.api.MediaStreamType

data class ParsedRelease(
    val rawUrl: String,
    val displayName: String,
    val infoHash: String?,
    val number: String?,
    val tags: Set<String>,
)

enum class VersionDiffStatus(val label: String) {
    UPGRADE("有版本差异"),
    DUPLICATE("疑似重复"),
    UNKNOWN("请人工确认"),
}

data class VersionComparison(
    val status: VersionDiffStatus,
    val newTags: List<String>,
    val missingInIncoming: List<String>,
    val summary: String,
)

object ReleaseParser {
    private val BTIH_REGEX =
        Regex("""xt=urn:btih:([a-fA-F0-9]{40}|[a-zA-Z2-7]{32})""", RegexOption.IGNORE_CASE)
    private val DN_REGEX = Regex("""[?&]dn=([^&]+)""", RegexOption.IGNORE_CASE)

    // Ordered from most specific to most general
    private val FC2_REGEX = Regex("""(?i)\b(FC2)[-_ ]?(?:PPV[-_ ]?)?(\d{5,8})\b""")
    private val NUMERIC_CODE_REGEX = Regex("""(?<!\d)(\d{6})[-_](\d{2,3})(?!\d)""")
    private val STANDARD_CODE_REGEX =
        Regex("""(?i)(?<![A-Za-z0-9])([A-Za-z]{2,6})[-_]?(\d{2,5})(?![A-Za-z0-9])""")

    private val NON_CODE_PREFIXES =
        setOf("HTTP", "HTTPS", "MP", "MKV", "AVI", "WMV", "MOV", "MPEG", "HEVC", "X", "H")
    private val TOKEN_SPLIT_REGEX = Regex("""[\s.\-_\[\]()/\\,;:]+""")

    // Resolution ranking for upgrade detection
    private val RES_RANK =
        mapOf("8K" to 6, "4K" to 5, "1440p" to 4, "1080p" to 3, "720p" to 2, "480p" to 1)
    private val MOSAIC_RANK = mapOf("流出" to 4, "破解" to 3, "无码" to 2, "有码" to 1)

    fun parseUrl(rawUrl: String): ParsedRelease {
        val trimmed = rawUrl.trim()
        val infoHash = BTIH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase()
        val displayName = extractDisplayName(trimmed)
        val number = extractNumber(displayName)
        val tags = extractVersionTagsFromText(displayName)
        return ParsedRelease(
            rawUrl = trimmed,
            displayName = displayName,
            infoHash = infoHash,
            number = number,
            tags = tags,
        )
    }

    fun extractDisplayName(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.startsWith("magnet:", ignoreCase = true)) {
            val encodedDn = DN_REGEX.find(trimmed)?.groupValues?.getOrNull(1) ?: return ""
            return runCatching {
                    URLDecoder.decode(encodedDn.replace("+", "%2B"), StandardCharsets.UTF_8.name())
                }
                .getOrDefault(encodedDn)
                .trim()
        }
        val withoutQuery = trimmed.substringBefore('?').substringBefore('#')
        if (withoutQuery.contains('/')) {
            val last = withoutQuery.substringAfterLast('/')
            return runCatching {
                    URLDecoder.decode(last.replace("+", "%2B"), StandardCharsets.UTF_8.name())
                }
                .getOrDefault(last)
                .removeSuffix(".torrent")
                .trim()
        }
        return trimmed
    }

    fun extractNumber(text: String): String? {
        if (text.isBlank()) return null
        val cleaned =
            text
                .replace(Regex("""\[[^\]]*]"""), " ")
                .replace(
                    Regex(
                        """\b(?:2160p|1440p|1080p|720p|480p|x264|x265|h264|h265)\b""",
                        RegexOption.IGNORE_CASE,
                    ),
                    " ",
                )

        FC2_REGEX.find(cleaned)?.let { match ->
            return "FC2-PPV-${match.groupValues[2]}"
        }
        NUMERIC_CODE_REGEX.find(cleaned)?.let { match ->
            return "${match.groupValues[1]}-${match.groupValues[2]}"
        }
        STANDARD_CODE_REGEX.findAll(cleaned).forEach { match ->
            val prefix = match.groupValues[1].uppercase()
            val digits = match.groupValues[2]
            if (prefix in NON_CODE_PREFIXES) return@forEach
            if (prefix == "PPV" && digits.length >= 5) return@forEach
            if (prefix == "HDR" || prefix == "FPS" || prefix == "BIT" || prefix == "CH") {
                return@forEach
            }
            if (digits.length == 4 && (digits.startsWith("19") || digits.startsWith("20"))) {
                // Skip obvious release years unless there are no other candidates?
                // Keep checking later matches first.
                return@forEach
            }
            return "$prefix-$digits"
        }
        return null
    }

    fun extractVersionTagsFromText(text: String): Set<String> {
        if (text.isBlank()) return emptySet()
        val tags = linkedSetOf<String>()
        val lower = text.lowercase()
        val tokens = text.split(TOKEN_SPLIT_REGEX).map { it.uppercase() }.filter { it.isNotEmpty() }
        val tokenSet = tokens.toSet()

        // Mosaic / release type
        val hasUcSuffix =
            "UC" in tokenSet ||
                Regex("""(?i)(?:^|[\s.\-_])(?:\d+[-_]?)?UC(?:$|[\s.\-_])""").containsMatchIn(text)
        when {
            lower.contains("无码破解") ||
                lower.contains("破解") ||
                lower.contains("decensored") ||
                lower.contains("cracked") ||
                hasUcSuffix -> {
                tags.add("破解")
            }
            lower.contains("无码流出") ||
                lower.contains("流出") ||
                lower.contains("leaked") ||
                "LEAK" in tokenSet -> {
                tags.add("流出")
            }
            lower.contains("无码") || lower.contains("uncensored") || "U" in tokenSet -> {
                tags.add("无码")
            }
            lower.contains("有码") || lower.contains("censored") -> {
                tags.add("有码")
            }
        }

        // Subtitle
        if (
            lower.contains("中字") ||
                lower.contains("中文字幕") ||
                lower.contains("chinese sub") ||
                "CHS" in tokenSet ||
                "CHT" in tokenSet ||
                "CN" in tokenSet ||
                hasUcSuffix ||
                Regex("""(?i)[-_]C(?:$|[\s.\-_])""").containsMatchIn(text) ||
                ("C" in tokenSet && extractNumber(text) != null)
        ) {
            tags.add("中字")
        }

        // LTX marker
        if (
            "LTX" in tokenSet ||
                Regex("""(?i)(?:^|[\s.\-_])LTX(?:$|[\s.\-_])""").containsMatchIn(text)
        ) {
            tags.add("LTX")
        }

        // Resolution
        when {
            "8K" in tokenSet || lower.contains("4320p") -> tags.add("8K")
            "4K" in tokenSet || lower.contains("2160p") || "UHD" in tokenSet -> tags.add("4K")
            lower.contains("1440p") || "2K" in tokenSet -> tags.add("1440p")
            lower.contains("1080p") || "FHD" in tokenSet -> tags.add("1080p")
            lower.contains("720p") || "HD" in tokenSet -> tags.add("720p")
            lower.contains("480p") || "SD" in tokenSet -> tags.add("480p")
        }

        // Dynamic range & VR
        if ("DV" in tokenSet || lower.contains("dovi") || lower.contains("dolby.vision")) {
            tags.add("DV")
        } else if ("HDR" in tokenSet || "HDR10" in tokenSet || "HDR10+" in tokenSet) {
            tags.add("HDR")
        }
        if ("VR" in tokenSet || lower.contains("sbs") || lower.contains("180")) {
            if ("VR" in tokenSet) tags.add("VR")
        }

        return orderTags(tags)
    }

    fun extractVersionTagsFromJellyfin(movie: FindroidMovie): Set<String> {
        val tags = linkedSetOf<String>()
        extractAmaneBadges(movie).forEach { tags.add(it.label) }
        val extraTexts = buildList {
            add(movie.name)
            movie.originalTitle?.let { add(it) }
            addAll(movie.tags)
            movie.sources.forEach { src ->
                add(src.name)
                add(src.path)
            }
        }
        extraTexts.forEach { text ->
            val parsed = extractVersionTagsFromText(text)
            if ("LTX" in parsed) tags.add("LTX")
            if ("VR" in parsed) tags.add("VR")
            if ("8K" in parsed) tags.add("8K")
            if ("1440p" in parsed) tags.add("1440p")
            if ("1080p" in parsed) tags.add("1080p")
            if ("720p" in parsed) tags.add("720p")
            if ("480p" in parsed) tags.add("480p")
        }
        // Fallback resolution from video stream dimensions if not already marked 4K/8K
        val videoStreams =
            movie.sources.flatMap { it.mediaStreams }.filter { it.type == MediaStreamType.VIDEO }
        if (tags.none { it in RES_RANK.keys }) {
            val maxW = videoStreams.maxOfOrNull { it.width ?: 0 } ?: 0
            val maxH = videoStreams.maxOfOrNull { it.height ?: 0 } ?: 0
            when {
                maxW >= 7000 || maxH >= 4000 -> tags.add("8K")
                maxW >= 3800 || maxH >= 2000 -> tags.add("4K")
                maxW >= 2500 || maxH >= 1400 -> tags.add("1440p")
                maxW >= 1900 || maxH >= 1000 -> tags.add("1080p")
                maxW >= 1200 || maxH >= 700 -> tags.add("720p")
                maxW > 0 || maxH > 0 -> tags.add("480p")
            }
        }
        return orderTags(tags)
    }

    fun extractVersionTagsFromAmaneItem(item: AmaneMetadataItem): Set<String> {
        val tags = linkedSetOf<String>()
        val phase = item.filePhase
        when {
            "cracked" in phase.mosaics -> tags.add("破解")
            "leaked" in phase.mosaics -> tags.add("流出")
            "uncensored" in phase.mosaics || phase.uncensored -> tags.add("无码")
            phase.censored -> tags.add("有码")
        }
        if (phase.hasSubtitle) tags.add("中字")
        phase.definition?.takeIf { it.isNotBlank() }?.let { tags.add(normalizeDefinition(it)) }
        if (item.vr) tags.add("VR")
        item.tags.forEach { t ->
            if (t.contains("LTX", ignoreCase = true)) tags.add("LTX")
        }
        return orderTags(tags)
    }

    fun extractVersionTagsFromAmaneFile(file: AmaneMediaFile, vr: Boolean = false): Set<String> {
        val tags = linkedSetOf<String>()
        when {
            file.mosaic == "cracked" -> tags.add("破解")
            file.mosaic == "leaked" -> tags.add("流出")
            file.mosaic == "uncensored" || file.uncensored -> tags.add("无码")
            file.censored -> tags.add("有码")
        }
        if (file.hasSubtitle) tags.add("中字")
        file.definition?.takeIf { it.isNotBlank() }?.let { tags.add(normalizeDefinition(it)) }
        if (vr) tags.add("VR")
        val pathTags = extractVersionTagsFromText(file.path)
        if ("LTX" in pathTags) tags.add("LTX")
        if ("DV" in pathTags) tags.add("DV") else if ("HDR" in pathTags) tags.add("HDR")
        if ("VR" in pathTags) tags.add("VR")
        if (tags.none { it in RES_RANK.keys }) {
            pathTags.firstOrNull { it in RES_RANK.keys }?.let { tags.add(it) }
        }
        return orderTags(tags)
    }

    fun compareVersions(incomingTags: Set<String>, existingTags: Set<String>): VersionComparison {
        if (incomingTags.isEmpty()) {
            return VersionComparison(
                status = VersionDiffStatus.UNKNOWN,
                newTags = emptyList(),
                missingInIncoming = existingTags.toList(),
                summary = "待下载链接未标明版本，请人工确认",
            )
        }

        val diffs = mutableListOf<String>()
        val missing = mutableListOf<String>()

        val incomingRes = incomingTags.maxByOrNull { RES_RANK[it] ?: 0 }?.takeIf { it in RES_RANK }
        val existingRes = existingTags.maxByOrNull { RES_RANK[it] ?: 0 }?.takeIf { it in RES_RANK }
        if (incomingRes != null && existingRes != null) {
            val ir = RES_RANK[incomingRes] ?: 0
            val er = RES_RANK[existingRes] ?: 0
            if (ir > er) diffs.add("画质 $existingRes → $incomingRes")
            else if (er > ir) missing.add(existingRes)
        } else if (incomingRes != null && existingRes == null) {
            diffs.add(incomingRes)
        } else if (existingRes != null) {
            missing.add(existingRes)
        }

        val incomingMosaic =
            incomingTags.maxByOrNull { MOSAIC_RANK[it] ?: 0 }?.takeIf { it in MOSAIC_RANK }
        val existingMosaic =
            existingTags.maxByOrNull { MOSAIC_RANK[it] ?: 0 }?.takeIf { it in MOSAIC_RANK }
        if (incomingMosaic != null && existingMosaic != null) {
            if (incomingMosaic != existingMosaic) {
                diffs.add("$existingMosaic → $incomingMosaic")
            }
        } else if (incomingMosaic != null && existingMosaic == null) {
            diffs.add(incomingMosaic)
        } else if (existingMosaic != null) {
            missing.add(existingMosaic)
        }

        for (flag in listOf("LTX", "中字", "DV", "HDR", "VR")) {
            val hasIn = flag in incomingTags
            val hasEx = flag in existingTags
            if (hasIn && !hasEx) diffs.add(flag) else if (!hasIn && hasEx) missing.add(flag)
        }

        return if (diffs.isNotEmpty()) {
            VersionComparison(
                status = VersionDiffStatus.UPGRADE,
                newTags = diffs,
                missingInIncoming = missing,
                summary = "差异：${diffs.joinToString("、")}",
            )
        } else {
            VersionComparison(
                status = VersionDiffStatus.DUPLICATE,
                newTags = emptyList(),
                missingInIncoming = missing,
                summary =
                    if (missing.isEmpty()) "标签与现有版本一致，疑似重复"
                    else "现有版本已有 ${missing.joinToString("、")}",
            )
        }
    }

    private fun normalizeDefinition(def: String): String =
        when (def.trim().lowercase()) {
            "8k" -> "8K"
            "4k",
            "2160p" -> "4K"
            "1440p",
            "2k" -> "1440p"
            "1080p" -> "1080p"
            "720p" -> "720p"
            "480p" -> "480p"
            else -> def.trim()
        }

    private fun orderTags(tags: Set<String>): Set<String> {
        val order =
            listOf(
                "8K",
                "4K",
                "1440p",
                "1080p",
                "720p",
                "480p",
                "DV",
                "HDR",
                "破解",
                "流出",
                "无码",
                "有码",
                "LTX",
                "中字",
                "VR",
            )
        val sorted = linkedSetOf<String>()
        order.forEach { if (it in tags) sorted.add(it) }
        tags.forEach { if (it !in order) sorted.add(it) }
        return sorted
    }
}
