package dev.jdtech.jellyfin.amane

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class AmaneFilePhaseSummary(
    @SerialName("has_subtitle") val hasSubtitle: Boolean = false,
    val censored: Boolean = false,
    val uncensored: Boolean = false,
    val mosaics: List<String> = emptyList(),
    val definition: String? = null,
)

@Serializable
data class AmaneMetadataItem(
    val id: Int,
    val number: String = "",
    @SerialName("content_type") val contentType: String = "",
    val title: String? = null,
    val vr: Boolean = false,
    @SerialName("file_count") val fileCount: Int = 0,
    @SerialName("file_phase") val filePhase: AmaneFilePhaseSummary = AmaneFilePhaseSummary(),
    val tags: List<String> = emptyList(),
)

@Serializable
data class AmaneMetadataListResponse(
    val items: List<AmaneMetadataItem> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class AmaneMediaFile(
    val id: Int,
    @SerialName("library_id") val libraryId: Int = 0,
    val path: String = "",
    val size: Long? = null,
    val duration: Double? = null,
    val codec: String? = null,
    val number: String? = null,
    val status: String = "",
    val mosaic: String? = null,
    val censored: Boolean = false,
    val uncensored: Boolean = false,
    @SerialName("has_subtitle") val hasSubtitle: Boolean = false,
    val definition: String? = null,
    @SerialName("metadata_id") val metadataId: Int? = null,
) {
    val statusLabel: String
        get() =
            when (status) {
                "pending" -> "待刮削"
                "scraped" -> "已刮削"
                "failed" -> "刮削失败"
                "skip" -> "已跳过"
                else -> status
            }
}

@Serializable
data class AmaneMediaListResponse(
    val items: List<AmaneMediaFile> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class AmaneMetadataDetailResponse(
    val metadata: AmaneMetadataItem,
    val files: List<AmaneMediaFile> = emptyList(),
)

/** Client for Amane REST API v0.33.2 (matches uploaded amane-openapi.json). */
class AmaneClient(private val config: AmaneConfig) {
    private val baseUrl: String = config.serverUrl.trim().trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val httpClient: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()

    fun detailUrl(metadataId: Int): String = "$baseUrl/meta/$metadataId"

    fun searchMetadata(query: String, limit: Int = 20): List<AmaneMetadataItem> {
        val url =
            "$baseUrl/api/metadata"
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search", query)
                ?.addQueryParameter("limit", limit.toString())
                ?.build() ?: throw IOException("无效的 Amane 服务器地址")
        val body = executeGet(url.toString())
        return json.decodeFromString<AmaneMetadataListResponse>(body).items
    }

    fun getMetadataDetail(metadataId: Int): AmaneMetadataDetailResponse {
        val body = executeGet("$baseUrl/api/metadata/$metadataId")
        return json.decodeFromString(body)
    }

    fun searchMedia(query: String, limit: Int = 50): List<AmaneMediaFile> {
        val url =
            "$baseUrl/api/media"
                .toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("search", query)
                ?.addQueryParameter("limit", limit.toString())
                ?.build() ?: throw IOException("无效的 Amane 服务器地址")
        val body = executeGet(url.toString())
        return json.decodeFromString<AmaneMediaListResponse>(body).items
    }

    private fun executeGet(url: String): String {
        val requestBuilder = Request.Builder().url(url).get()
        if (config.apiToken.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer ${config.apiToken.trim()}")
        }
        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(
                    when (response.code) {
                        401,
                        403 -> "Amane 鉴权失败 (${response.code})"
                        else -> "Amane 请求失败 (HTTP ${response.code})"
                    },
                )
            }
            return response.body.string()
        }
    }
}
