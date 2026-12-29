package dev.jdtech.jellyfin.qb

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class QbTorrent(
    val hash: String = "",
    val name: String = "",
    val size: Long = 0L,
    val progress: Float = 0f,
    @SerialName("dlspeed") val dlSpeed: Long = 0L,
    @SerialName("upspeed") val upSpeed: Long = 0L,
    val eta: Long = 0L,
    val state: String = "",
    val category: String = "",
    @SerialName("save_path") val savePath: String = "",
    val tags: String = "",
    @SerialName("added_on") val addedOn: Long = 0L,
) {
    val isPaused: Boolean
        get() =
            state == "pausedDL" ||
                state == "pausedUP" ||
                state == "stoppedDL" ||
                state == "stoppedUP"

    val isCompleted: Boolean
        get() = progress >= 0.9999f || state.endsWith("UP")

    val isActive: Boolean
        get() =
            !isPaused &&
                state in
                    setOf(
                        "downloading",
                        "forcedDL",
                        "metaDL",
                        "forcedMetaDL",
                        "allocating",
                        "checkingDL",
                        "checkingUP",
                        "checkingResumeData",
                        "moving",
                        "queuedDL",
                        "stalledDL",
                    )

    val stateLabel: String
        get() =
            when (state) {
                "downloading",
                "forcedDL" -> "下载中"
                "metaDL",
                "forcedMetaDL" -> "获取元数据"
                "stalledDL" -> "等待资源"
                "queuedDL" -> "排队下载"
                "pausedDL",
                "stoppedDL" -> "已暂停"
                "uploading",
                "forcedUP" -> "做种中"
                "stalledUP" -> "已完成"
                "queuedUP" -> "排队做种"
                "pausedUP",
                "stoppedUP" -> "已完成(暂停)"
                "checkingDL",
                "checkingUP",
                "checkingResumeData" -> "校验中"
                "allocating" -> "分配空间"
                "moving" -> "移动中"
                "error",
                "missingFiles" -> "出错"
                else -> state.ifBlank { "未知" }
            }
}

class QbClient(private val config: QbConfig) {
    private val baseUrl = config.serverUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }

    private val cookieStore = mutableMapOf<String, MutableList<Cookie>>()
    private val cookieJar =
        object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                synchronized(cookieStore) {
                    val hostCookies = cookieStore.getOrPut(url.host) { mutableListOf() }
                    cookies.forEach { cookie ->
                        hostCookies.removeAll { it.name == cookie.name }
                        hostCookies.add(cookie)
                    }
                }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> {
                synchronized(cookieStore) {
                    return cookieStore[url.host].orEmpty().toList()
                }
            }
        }

    private val client =
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    @Volatile private var loggedIn = false

    fun testConnection(): String {
        validateUrl()
        login()
        val request = requestBuilder("$baseUrl/api/v2/app/version").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("获取版本失败：HTTP ${response.code}")
            }
            val version = response.body.string().trim()
            return "连接成功（qBittorrent $version）"
        }
    }

    fun listTorrents(): List<QbTorrent> {
        return executeWithAuth {
            val request =
                requestBuilder("$baseUrl/api/v2/torrents/info?sort=added_on&reverse=true")
                    .get()
                    .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 403) throw UnauthorizedException()
                if (!response.isSuccessful) {
                    throw IOException("获取任务列表失败：HTTP ${response.code}")
                }
                val body = response.body.string()
                json.decodeFromString<List<QbTorrent>>(body)
            }
        }
    }

    fun addTorrentUrls(
        urls: String,
        category: String = "",
        savePath: String = "",
        tags: String = "",
    ) {
        val cleanedUrls =
            urls.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        if (cleanedUrls.isEmpty()) {
            throw IOException("请至少填写一条磁力或种子链接")
        }
        executeWithAuth {
            val bodyBuilder =
                MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("urls", cleanedUrls)
            if (category.isNotBlank()) bodyBuilder.addFormDataPart("category", category.trim())
            if (savePath.isNotBlank()) bodyBuilder.addFormDataPart("savepath", savePath.trim())
            if (tags.isNotBlank()) bodyBuilder.addFormDataPart("tags", tags.trim())

            val request =
                requestBuilder("$baseUrl/api/v2/torrents/add").post(bodyBuilder.build()).build()
            client.newCall(request).execute().use { response ->
                if (response.code == 403) throw UnauthorizedException()
                if (!response.isSuccessful) {
                    throw IOException("添加下载失败：HTTP ${response.code}")
                }
                val text = response.body.string().trim()
                if (text.equals("Fails.", ignoreCase = true)) {
                    throw IOException("qBittorrent 拒绝了该链接，请检查链接格式或路径权限")
                }
            }
        }
    }

    fun pauseTorrent(hash: String) {
        executeWithAuth {
            // qBittorrent 5.0+ uses /stop, 4.x uses /pause
            val stopCode = postHashes("$baseUrl/api/v2/torrents/stop", hash)
            if (stopCode == 403) throw UnauthorizedException()
            if (stopCode == 404) {
                val pauseCode = postHashes("$baseUrl/api/v2/torrents/pause", hash)
                if (pauseCode == 403) throw UnauthorizedException()
                if (pauseCode !in 200..299) {
                    throw IOException("暂停任务失败：HTTP $pauseCode")
                }
            } else if (stopCode !in 200..299) {
                throw IOException("暂停任务失败：HTTP $stopCode")
            }
        }
    }

    fun resumeTorrent(hash: String) {
        executeWithAuth {
            // qBittorrent 5.0+ uses /start, 4.x uses /resume
            val startCode = postHashes("$baseUrl/api/v2/torrents/start", hash)
            if (startCode == 403) throw UnauthorizedException()
            if (startCode == 404) {
                val resumeCode = postHashes("$baseUrl/api/v2/torrents/resume", hash)
                if (resumeCode == 403) throw UnauthorizedException()
                if (resumeCode !in 200..299) {
                    throw IOException("继续任务失败：HTTP $resumeCode")
                }
            } else if (startCode !in 200..299) {
                throw IOException("继续任务失败：HTTP $startCode")
            }
        }
    }

    fun deleteTorrent(hash: String, deleteFiles: Boolean) {
        executeWithAuth {
            val form =
                FormBody.Builder()
                    .add("hashes", hash)
                    .add("deleteFiles", deleteFiles.toString())
                    .build()
            val request = requestBuilder("$baseUrl/api/v2/torrents/delete").post(form).build()
            client.newCall(request).execute().use { response ->
                if (response.code == 403) throw UnauthorizedException()
                if (!response.isSuccessful) {
                    throw IOException("删除任务失败：HTTP ${response.code}")
                }
            }
        }
    }

    private fun postHashes(url: String, hash: String): Int {
        val form = FormBody.Builder().add("hashes", hash).build()
        val request = requestBuilder(url).post(form).build()
        client.newCall(request).execute().use { response ->
            return response.code
        }
    }

    private fun <T> executeWithAuth(block: () -> T): T {
        validateUrl()
        if (!loggedIn && (config.username.isNotEmpty() || config.password.isNotEmpty())) {
            login()
        }
        return try {
            block()
        } catch (_: UnauthorizedException) {
            loggedIn = false
            login()
            block()
        }
    }

    private fun login() {
        if (config.username.isEmpty() && config.password.isEmpty()) {
            // Subnet whitelist auth (no credentials required)
            loggedIn = true
            return
        }
        val form =
            FormBody.Builder()
                .add("username", config.username)
                .add("password", config.password)
                .build()
        val request = requestBuilder("$baseUrl/api/v2/auth/login").post(form).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("登录失败：HTTP ${response.code}")
            }
            val text = response.body.string().trim()
            if (!text.equals("Ok.", ignoreCase = true)) {
                throw IOException("登录失败：账号或密码错误（$text）")
            }
            loggedIn = true
        }
    }

    private fun requestBuilder(url: String): Request.Builder {
        return Request.Builder().url(url).header("Referer", baseUrl).header("Origin", baseUrl)
    }

    private fun validateUrl() {
        if (baseUrl.isBlank()) {
            throw IOException("请先在设置中填写 qBittorrent 服务器地址")
        }
        if (
            !baseUrl.startsWith("http://", ignoreCase = true) &&
                !baseUrl.startsWith("https://", ignoreCase = true)
        ) {
            throw IOException("服务器地址需以 http:// 或 https:// 开头")
        }
    }

    private class UnauthorizedException : Exception()
}
