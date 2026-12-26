package dev.jdtech.jellyfin.webdav

import java.io.IOException
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

class WebDavClient(
    serverUrl: String,
    remoteDir: String,
    username: String,
    password: String,
) {
    private val normalizedBaseUrl = serverUrl.trim().trimEnd('/')
    private val normalizedRemoteDir = remoteDir.trim().trim('/')
    private val authHeader: String? =
        if (username.isNotEmpty() || password.isNotEmpty()) {
            Credentials.basic(username, password, Charsets.UTF_8)
        } else {
            null
        }

    private val client =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    fun testConnection() {
        validateServerUrl()
        ensureDirectory(normalizedRemoteDir)
        listFileNames("")
    }

    fun ensureDirectory(relativeDir: String) {
        validateServerUrl()
        val segments = relativeDir.trim('/').split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return

        var currentPath = ""
        for (segment in segments) {
            currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
            val url = buildUrl(currentPath, trailingSlash = true)
            val request =
                requestBuilder(url).method("MKCOL", ByteArray(0).toRequestBody(null)).build()
            client.newCall(request).execute().use { response ->
                val code = response.code
                // 201 Created, 405 Method Not Allowed (already exists), 301/302/409 (exists/parent
                // quirks)
                if (code !in setOf(200, 201, 204, 301, 302, 405)) {
                    throw buildHttpException("创建目录失败", code, url)
                }
            }
        }
    }

    fun ensureSyncDirectories() {
        if (normalizedRemoteDir.isNotEmpty()) {
            ensureDirectory(normalizedRemoteDir)
            ensureDirectory("$normalizedRemoteDir/$THUMBS_SUBDIR")
        } else {
            ensureDirectory(THUMBS_SUBDIR)
        }
    }

    fun getBytes(relativePath: String): ByteArray? {
        validateServerUrl()
        val url = buildSyncUrl(relativePath)
        val request = requestBuilder(url).get().build()
        client.newCall(request).execute().use { response ->
            return when (response.code) {
                200 -> response.body.bytes()
                404 -> null
                else -> throw buildHttpException("下载失败", response.code, url)
            }
        }
    }

    fun putBytes(relativePath: String, bytes: ByteArray) {
        validateServerUrl()
        val url = buildSyncUrl(relativePath)
        val body = bytes.toRequestBody(OCTET_STREAM)
        val request = requestBuilder(url).put(body).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw buildHttpException("上传失败", response.code, url)
            }
        }
    }

    fun delete(relativePath: String) {
        validateServerUrl()
        val url = buildSyncUrl(relativePath)
        val request = requestBuilder(url).delete().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful && response.code != 404) {
                throw buildHttpException("删除远端文件失败", response.code, url)
            }
        }
    }

    fun listFileNames(subDir: String): Set<String> {
        validateServerUrl()
        val combined =
            listOf(normalizedRemoteDir, subDir.trim('/'))
                .filter { it.isNotBlank() }
                .joinToString("/")
        val url = buildUrl(combined, trailingSlash = true)
        val body = PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE)
        val request = requestBuilder(url).header("Depth", "1").method("PROPFIND", body).build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return emptySet()
            if (response.code != 207 && !response.isSuccessful) {
                throw buildHttpException("读取目录列表失败", response.code, url)
            }
            val xml = response.body.string()
            return parsePropfindFileNames(xml)
        }
    }

    private fun parsePropfindFileNames(xml: String): Set<String> {
        val result = linkedSetOf<String>()
        try {
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var insideHref = false
            var insideCollection = false
            var currentHref: String? = null
            var eventType = parser.eventType

            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase()) {
                            "response" -> {
                                currentHref = null
                                insideCollection = false
                            }
                            "href" -> insideHref = true
                            "collection" -> insideCollection = true
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (insideHref) {
                            currentHref = (currentHref.orEmpty() + parser.text).trim()
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase()) {
                            "href" -> insideHref = false
                            "response" -> {
                                val href = currentHref
                                if (
                                    !insideCollection &&
                                        !href.isNullOrBlank() &&
                                        !href.endsWith("/")
                                ) {
                                    val decoded =
                                        try {
                                            URLDecoder.decode(href.substringAfterLast('/'), "UTF-8")
                                        } catch (_: Exception) {
                                            href.substringAfterLast('/')
                                        }
                                    if (decoded.isNotBlank()) {
                                        result.add(decoded)
                                    }
                                }
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {
            // Fallback to empty set if server returns unexpected XML
        }
        return result
    }

    private fun requestBuilder(url: String): Request.Builder {
        return Request.Builder().url(url).apply {
            if (authHeader != null) {
                header("Authorization", authHeader)
            }
        }
    }

    private fun buildSyncUrl(relativePath: String): String {
        val combined =
            listOf(normalizedRemoteDir, relativePath.trim('/'))
                .filter { it.isNotBlank() }
                .joinToString("/")
        return buildUrl(combined, trailingSlash = false)
    }

    private fun buildUrl(path: String, trailingSlash: Boolean): String {
        val encodedPath =
            path
                .trim('/')
                .split('/')
                .filter { it.isNotBlank() }
                .joinToString("/") { segment ->
                    URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
                }
        val base =
            if (encodedPath.isEmpty()) normalizedBaseUrl else "$normalizedBaseUrl/$encodedPath"
        return if (trailingSlash) "$base/" else base
    }

    private fun validateServerUrl() {
        if (normalizedBaseUrl.isBlank()) {
            throw IOException("请先填写 WebDAV 服务器地址")
        }
        if (
            !normalizedBaseUrl.startsWith("https://", ignoreCase = true) &&
                !normalizedBaseUrl.startsWith("http://", ignoreCase = true)
        ) {
            throw IOException("服务器地址需以 http:// 或 https:// 开头")
        }
    }

    private fun buildHttpException(action: String, code: Int, url: String): IOException {
        val hint =
            when (code) {
                401 -> "账号或密码错误 (401)"
                403 -> "无访问权限 (403)"
                404 -> "路径不存在 (404)"
                405 -> "服务器不支持该 WebDAV 方法 (405)"
                409 -> "父目录不存在或冲突 (409)"
                507 -> "服务器存储空间不足 (507)"
                else -> "HTTP $code"
            }
        return IOException("$action：$hint ($url)")
    }

    companion object {
        const val THUMBS_SUBDIR = "thumbs"
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private val PROPFIND_BODY =
            """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop>
                <D:resourcetype/>
              </D:prop>
            </D:propfind>
            """
                .trimIndent()
    }
}
