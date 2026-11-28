package com.example.network

import android.util.Log
import com.example.data.FileItem
import com.example.data.JwtUtils
import com.example.data.PairingResult
import com.example.data.PushNotificationPayload
import com.example.data.WsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

class CrossBoardClient(
    private val tokenProvider: () -> String? = { null },
    private val onUnauthorized: ((reason: String) -> Unit)? = null
) {

    private object SkipAuthTag

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val original = chain.request()
            val skipAuth = original.tag(SkipAuthTag::class.java) != null
            val requestBuilder = original.newBuilder()
                .header("is_app", "true")
                .header("X-Is-App", "true")

            if (!skipAuth) {
                val jwt = tokenProvider()?.trim()
                if (!jwt.isNullOrEmpty()) {
                    requestBuilder.header("Authorization", "Bearer $jwt")
                }
            }

            val response = chain.proceed(requestBuilder.build())
            if (!skipAuth && response.code == 401) {
                val errMsg = try {
                    parseServerErrorMessage(
                        response.peekBody(4096).string(),
                        "Unauthorized (HTTP 401)"
                    )
                } catch (_: Exception) {
                    "Unauthorized (HTTP 401)"
                }
                onUnauthorized?.invoke(errMsg)
            }
            response
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    // Dedicated client sharing the exact same JWT auth interceptor, with extended timeouts for large file transfers
    private val fileTransferClient = okHttpClient.newBuilder()
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    private val _wsState = MutableStateFlow<WsState>(WsState.Disconnected)
    val wsState: StateFlow<WsState> = _wsState.asStateFlow()

    private var activeWebSocket: WebSocket? = null
    private var currentConnectedUrl: String? = null

    private fun normalizeUrl(baseUrl: String): String {
        var clean = baseUrl.trim()
        val isCloudflare = clean.contains("trycloudflare.com") || clean.contains("cloudflare")
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
            clean = if (isCloudflare) "https://$clean" else "http://$clean"
        }
        clean = clean.trimEnd('/')
        if (clean.contains("trycloudflare.com:8080")) {
            clean = clean.replace(":8080", "")
        }
        return clean
    }

    private fun parseServerErrorMessage(rawBody: String, fallback: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return fallback
        return try {
            val json = JSONObject(trimmed)
            val err = json.optString("error").takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: json.optString("detail").takeIf { it.isNotBlank() }
            err ?: fallback
        } catch (_: Exception) {
            trimmed.take(180)
        }
    }

    // ── Pairing (JWT Issuance) ──────────────────────────────────────────

    suspend fun pairDevice(
        baseUrl: String,
        code: String,
        deviceName: String = android.os.Build.MODEL ?: "Android Device"
    ): Result<PairingResult> = withContext(Dispatchers.IO) {
        try {
            val trimmedCode = code.trim()
            if (trimmedCode.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Pairing code cannot be empty"))
            }

            val root = normalizeUrl(baseUrl)
            val payload = JSONObject().apply {
                put("code", trimmedCode)
                put("device_name", deviceName.trim().ifEmpty { "Android Device" })
                put("platform", "android")
            }.toString()

            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = payload.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/pair")
                .tag(SkipAuthTag::class.java, SkipAuthTag)
                .post(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""
                if (!response.isSuccessful) {
                    val errMsg = parseServerErrorMessage(respBody, "Pairing failed (HTTP ${response.code})")
                    return@withContext Result.failure(IOException(errMsg))
                }

                val rootJson = try {
                    JSONObject(respBody)
                } catch (_: Exception) {
                    return@withContext Result.failure(IOException("Invalid pairing response from server"))
                }

                val container = rootJson.optJSONObject("data") ?: rootJson
                val rawToken = container.optString("token").takeIf { it.isNotBlank() }
                    ?: container.optString("jwt").takeIf { it.isNotBlank() }
                    ?: container.optString("access_token").takeIf { it.isNotBlank() }
                    ?: rootJson.optString("token").takeIf { it.isNotBlank() }
                    ?: rootJson.optString("jwt").takeIf { it.isNotBlank() }
                    ?: rootJson.optString("access_token").takeIf { it.isNotBlank() }
                    ?: ""

                if (!JwtUtils.isValidJwtFormat(rawToken)) {
                    return@withContext Result.failure(IOException("Server did not return a valid JWT token"))
                }

                val jwtClaims = JwtUtils.extractDisplayClaims(rawToken)
                val version = when {
                    container.has("ver") && !container.isNull("ver") -> container.optInt("ver", -1).takeIf { it >= 0 }
                    container.has("version") && !container.isNull("version") -> container.optInt("version", -1).takeIf { it >= 0 }
                    container.has("current_version") && !container.isNull("current_version") -> container.optInt("current_version", -1).takeIf { it >= 0 }
                    rootJson.has("ver") && !rootJson.isNull("ver") -> rootJson.optInt("ver", -1).takeIf { it >= 0 }
                    else -> null
                } ?: jwtClaims.version

                val pairId = container.optString("pair_id").takeIf { it.isNotBlank() }
                    ?: container.optString("pairId").takeIf { it.isNotBlank() }
                    ?: rootJson.optString("pair_id").takeIf { it.isNotBlank() }
                    ?: rootJson.optString("pairId").takeIf { it.isNotBlank() }
                    ?: jwtClaims.pairId

                val message = rootJson.optString("message").takeIf { it.isNotBlank() }
                    ?: container.optString("message").takeIf { it.isNotBlank() }
                    ?: "Paired successfully"

                Result.success(
                    PairingResult(
                        token = rawToken.trim(),
                        version = version,
                        pairId = pairId,
                        message = message
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Health & Platform ───────────────────────────────────────────────

    suspend fun checkHealth(baseUrl: String): Result<Pair<Boolean, String>> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/health").build()
            val response = okHttpClient.newCall(request).execute()
            val body = response.body?.string()?.trim() ?: ""
            if (response.isSuccessful) {
                Result.success(Pair(true, body.ifEmpty { "OK" }))
            } else {
                Result.failure(IOException("Server error HTTP ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPlatform(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/platform").build()
            val response = okHttpClient.newCall(request).execute()
            val body = response.body?.string()?.trim() ?: ""
            if (response.isSuccessful) {
                Result.success(body)
            } else {
                Result.failure(IOException("HTTP ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Clipboard ───────────────────────────────────────────────────────

    suspend fun getClipboard(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/clipboard").build()
            val response = okHttpClient.newCall(request).execute()
            val text = response.body?.string() ?: ""
            if (response.isSuccessful) {
                Result.success(text)
            } else {
                Result.failure(IOException("HTTP ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendClipboard(baseUrl: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val encoded = URLEncoder.encode(content, "UTF-8")
            val request = Request.Builder().url("$root/clipboard/send?content=$encoded").build()
            val response = okHttpClient.newCall(request).execute()
            val text = response.body?.string() ?: ""
            if (response.isSuccessful) {
                Result.success(text.ifBlank { "Sent to server clipboard" })
            } else {
                Result.failure(IOException("Failed: HTTP ${response.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Files ───────────────────────────────────────────────────────────

    suspend fun listFiles(baseUrl: String, folder: String): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val encodedFolder = URLEncoder.encode(folder, "UTF-8")
            val request = Request.Builder().url("$root/listfiles?folder=$encodedFolder").build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val msg = parseServerErrorMessage(body, "HTTP ${response.code}")
                    return@withContext Result.failure(IOException(msg))
                }
                val contentType = response.header("Content-Type").orEmpty()
                Result.success(parseFileListResponse(body, contentType, folder))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseFileListResponse(body: String, contentType: String, currentFolder: String): List<FileItem> {
        val trimmed = body.trim()
        val items = if (
            contentType.contains("json", ignoreCase = true) ||
            trimmed.startsWith("[") ||
            trimmed.startsWith("{")
        ) {
            parseFileListJson(trimmed, currentFolder)
        } else {
            parseFileListHtml(body, currentFolder)
        }
        return items
            .distinctBy { "${it.isDirectory}:${it.path}" }
            .sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private fun parseFileListJson(jsonStr: String, currentFolder: String): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val cleanFolder = normalizeRelativePath(currentFolder).let { if (it == ".") "" else it }

        fun addJsonEntry(entry: Any?, forceDirectory: Boolean? = null) {
            when (entry) {
                is JSONObject -> {
                    val rawName = entry.optString("name", "")
                        .ifBlank { entry.optString("filename", "") }
                        .ifBlank { entry.optString("title", "") }
                        .trim()
                    val typeStr = entry.optString("type", "").trim().lowercase()
                    val isDir = forceDirectory
                        ?: (entry.optBoolean("is_dir", false) ||
                            entry.optBoolean("isDirectory", false) ||
                            entry.optBoolean("is_directory", false) ||
                            entry.optBoolean("dir", false) ||
                            typeStr == "dir" ||
                            typeStr == "directory" ||
                            typeStr == "folder" ||
                            rawName.endsWith("/"))
                    val cleanName = rawName.removeSuffix("/")
                    if (cleanName.isBlank() || cleanName == "." || cleanName == "..") return

                    val rawPath = entry.optString("path", "")
                        .ifBlank { entry.optString("relative_path", "") }
                        .ifBlank { entry.optString("rel_path", "") }
                        .ifBlank { entry.optString("full_path", "") }
                        .trim()
                    val normalizedPath = if (rawPath.isNotBlank()) {
                        normalizeRelativePath(rawPath)
                    } else if (cleanFolder.isEmpty()) {
                        cleanName
                    } else {
                        "$cleanFolder/$cleanName"
                    }
                    items.add(FileItem(name = cleanName, isDirectory = isDir, path = normalizedPath))
                }
                is String -> {
                    val trimmedName = entry.trim()
                    if (trimmedName.isBlank() || trimmedName == "." || trimmedName == "..") return
                    val isDir = forceDirectory ?: trimmedName.endsWith("/")
                    val cleanName = trimmedName.removeSuffix("/")
                    val normalizedPath = if (cleanFolder.isEmpty()) cleanName else "$cleanFolder/$cleanName"
                    items.add(FileItem(name = cleanName, isDirectory = isDir, path = normalizedPath))
                }
            }
        }

        try {
            if (jsonStr.startsWith("[")) {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    addJsonEntry(arr.opt(i))
                }
            } else if (jsonStr.startsWith("{")) {
                val obj = JSONObject(jsonStr)
                val dirsArr = obj.optJSONArray("directories") ?: obj.optJSONArray("folders")
                if (dirsArr != null) {
                    for (i in 0 until dirsArr.length()) {
                        addJsonEntry(dirsArr.opt(i), forceDirectory = true)
                    }
                }
                val listArr = obj.optJSONArray("files")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("entries")
                    ?: obj.optJSONArray("data")
                if (listArr != null) {
                    val onlyFiles = dirsArr != null
                    for (i in 0 until listArr.length()) {
                        val el = listArr.opt(i)
                        val forcedDir = if (onlyFiles && el is String && !el.endsWith("/")) false else null
                        addJsonEntry(el, forceDirectory = forcedDir)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("CrossBoardClient", "Failed parsing JSON file list: ${e.message}")
        }
        return items
    }

    private fun parseFileListHtml(html: String, currentFolder: String): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val cleanFolder = normalizeRelativePath(currentFolder).let { if (it == ".") "" else it }
        val anchorPattern = Pattern.compile(
            "<a\\s+([^>]*?)href=[\"']([^\"']*)[\"']([^>]*?)>(.*?)</a>",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val matcher = anchorPattern.matcher(html)

        while (matcher.find()) {
            val fullAttributes = (matcher.group(1) ?: "") + " " + (matcher.group(3) ?: "")
            val rawHref = unescapeHtml(matcher.group(2) ?: "").trim()
            val rawLabel = unescapeHtml(
                (matcher.group(4) ?: "").replace(Regex("<[^>]*>"), "")
            ).trim()

            if (rawLabel.isBlank() || rawLabel == "." || rawLabel == ".." || rawLabel == "../") continue

            val listFilesFolderMatch = Regex("[?&]folder=([^&#]+)", RegexOption.IGNORE_CASE).find(rawHref)
            val isDirectory = fullAttributes.contains("file-link-dir", ignoreCase = true) ||
                    rawLabel.endsWith("/") ||
                    fullAttributes.contains("browseFiles", ignoreCase = true) ||
                    (rawHref.contains("/listfiles", ignoreCase = true) && listFilesFolderMatch != null)

            val cleanName = rawLabel.removeSuffix("/")
            val path = if (isDirectory) {
                val onclickMatch = Regex("browseFiles\\(['\"]([^'\"]+)['\"]\\)").find(fullAttributes)
                val rawDirPath = onclickMatch?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
                    ?: listFilesFolderMatch?.groupValues?.getOrNull(1)?.let { safeUrlDecode(it) }
                    ?: if (cleanFolder.isEmpty()) cleanName else "$cleanFolder/$cleanName"
                normalizeRelativePath(rawDirPath)
            } else {
                val extracted = when {
                    rawHref.startsWith("/getfile/", ignoreCase = true) -> rawHref.substring("/getfile/".length)
                    rawHref.startsWith("getfile/", ignoreCase = true) -> rawHref.substring("getfile/".length)
                    else -> ""
                }
                val decoded = if (extracted.isNotEmpty()) {
                    decodePathSegments(extracted.substringBefore("?"))
                } else {
                    if (cleanFolder.isEmpty()) cleanName else "$cleanFolder/$cleanName"
                }
                normalizeRelativePath(decoded)
            }

            if (cleanName.isNotEmpty()) {
                items.add(
                    FileItem(
                        name = cleanName,
                        isDirectory = isDirectory,
                        path = path
                    )
                )
            }
        }
        return items
    }

    internal fun encodeFilePathForUrl(relativePath: String): String {
        val normalized = normalizeRelativePath(relativePath)
        return normalized
            .split("/")
            .filter { it.isNotEmpty() && it != "." }
            .joinToString("/") { segment ->
                // Decode once if segment was already percent-encoded (preserving literal '+'), then RFC-3986 encode
                val decoded = safePathSegmentDecode(segment)
                URLEncoder.encode(decoded, "UTF-8").replace("+", "%20")
            }
    }

    private fun normalizeRelativePath(path: String): String {
        return path
            .replace('\\', '/')
            .trim()
            .trimStart('/')
            .trimEnd('/')
    }

    private fun decodePathSegments(rawPath: String): String {
        return rawPath
            .replace('\\', '/')
            .split("/")
            .filter { it.isNotEmpty() }
            .joinToString("/") { safePathSegmentDecode(it) }
    }

    private fun safePathSegmentDecode(segment: String): String {
        return try {
            // Preserve literal '+' characters in file names (e.g. "C++.pdf")
            URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            segment
        }
    }

    private fun safeUrlDecode(value: String): String {
        return try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            value
        }
    }

    private fun unescapeHtml(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
    }

    suspend fun downloadFile(
        baseUrl: String,
        relativePath: String,
        destinationFile: File,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            FileOutputStream(destinationFile).use { output ->
                val result = downloadFileToStream(baseUrl, relativePath, output, onProgress)
                if (result.isFailure) {
                    destinationFile.delete()
                    return@withContext Result.failure(result.exceptionOrNull() ?: IOException("Download failed"))
                }
            }
            Result.success(destinationFile)
        } catch (e: Exception) {
            destinationFile.delete()
            Result.failure(e)
        }
    }

    suspend fun downloadFileToStream(
        baseUrl: String,
        relativePath: String,
        outputStream: OutputStream,
        onProgress: (Int) -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val cleanPath = encodeFilePathForUrl(relativePath)
            val request = Request.Builder().url("$root/getfile/$cleanPath").build()
            fileTransferClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errText = response.body?.string().orEmpty()
                    val msg = parseServerErrorMessage(errText, "Download failed: HTTP ${response.code}")
                    return@withContext Result.failure(IOException(msg))
                }

                val body = response.body ?: return@withContext Result.failure(IOException("Empty response body"))
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L

                body.byteStream().use { input ->
                    val buffer = ByteArray(16384)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        outputStream.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        if (totalBytes > 0) {
                            val percent = ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                            onProgress(percent)
                        }
                    }
                    outputStream.flush()
                }
                Result.success(downloadedBytes)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadFile(
        baseUrl: String,
        file: File,
        folder: String,
        mimeType: String = "application/octet-stream",
        displayName: String = file.name
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val safeFolder = folder.ifBlank { "." }
            val encodedFolder = URLEncoder.encode(safeFolder, "UTF-8")
            val safeName = displayName.ifBlank { file.name }
            val requestBody = file.asRequestBody(mimeType.toMediaTypeOrNull())
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", safeName, requestBody)
                .addFormDataPart("folder", safeFolder)
                .build()

            val request = Request.Builder()
                .url("$root/uploadfile?folder=$encodedFolder")
                .post(multipart)
                .build()

            fileTransferClient.newCall(request).execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                if (response.isSuccessful) {
                    Result.success(bodyString)
                } else {
                    val msg = parseServerErrorMessage(bodyString, "Upload failed: HTTP ${response.code}")
                    Result.failure(IOException(msg))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── Device Apps & Casting APIs ──────────────────────────────────────

    suspend fun sendDeviceApps(baseUrl: String, appsJson: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = okhttp3.RequestBody.create(mediaType, appsJson)
            val request = Request.Builder()
                .url("$root/device-apps")
                .post(body)
                .build()
            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""
            if (response.isSuccessful) {
                Result.success(respBody.ifEmpty { "{\"status\":\"ok\",\"message\":\"device apps synced\"}" })
            } else {
                if (response.code == 404) {
                    return@withContext sendAppsInfo(baseUrl, appsJson)
                }
                Result.failure(IOException("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            try {
                sendAppsInfo(baseUrl, appsJson)
            } catch (fallbackEx: Exception) {
                Result.failure(e)
            }
        }
    }

    suspend fun sendAppsInfo(baseUrl: String, appsJson: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = okhttp3.RequestBody.create(mediaType, appsJson)
            val request = Request.Builder()
                .url("$root/cast/apps-info")
                .post(body)
                .build()
            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""
            if (response.isSuccessful) {
                Result.success(respBody.ifEmpty { "Apps info synced" })
            } else {
                Result.failure(IOException("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun castApp(
        baseUrl: String,
        packageName: String,
        screenOff: Boolean = false,
        isPortrait: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val payload = JSONObject().apply {
                put("package", packageName)
                put("screen_off", screenOff)
                put("is_potrait", isPortrait)
            }.toString()
            val body = okhttp3.RequestBody.create(mediaType, payload)
            val request = Request.Builder()
                .url("$root/cast/$packageName?screen_off=$screenOff&is_potrait=$isPortrait")
                .post(body)
                .build()
            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""

            if (respBody.contains("adb_not_connected", ignoreCase = true)) {
                return@withContext Result.failure(AdbNotConnectedException("adb_not_connected: Phone not connected to PC via ADB"))
            }

            if (response.isSuccessful) {
                val orient = if (isPortrait) "Portrait" else "Landscape"
                Result.success(respBody.ifEmpty { "Casting $packageName ($orient)" })
            } else {
                Result.failure(IOException("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun castScreen(
        baseUrl: String,
        screenOff: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val payload = JSONObject().apply {
                put("type", "screen")
                put("screen_off", screenOff)
            }.toString()
            val body = okhttp3.RequestBody.create(mediaType, payload)
            val request = Request.Builder()
                .url("$root/cast/screen?screen_off=$screenOff")
                .post(body)
                .build()
            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""

            if (respBody.contains("adb_not_connected", ignoreCase = true)) {
                return@withContext Result.failure(AdbNotConnectedException("adb_not_connected: Phone not connected to PC via ADB"))
            }

            if (response.isSuccessful) {
                Result.success(respBody.ifEmpty { "Casting screen" })
            } else {
                Result.failure(IOException("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun stopCast(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val payload = JSONObject().apply {
                put("action", "stop")
                put("signal", "SIGINT")
                put("key", "ctrl+c")
            }.toString()
            val body = okhttp3.RequestBody.create(mediaType, payload)
            val request = Request.Builder()
                .url("$root/cast/stop")
                .post(body)
                .build()
            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""

            sendHotkey(listOf("ctrl", "c"))

            Result.success(if (response.isSuccessful) respBody.ifEmpty { "Cast stopped" } else "Sent Ctrl+C to terminate scrcpy")
        } catch (e: Exception) {
            sendHotkey(listOf("ctrl", "c"))
            Result.success("Sent Ctrl+C to terminate scrcpy")
        }
    }

    // ── Push Notification API ───────────────────────────────────────────

    suspend fun pushNotification(
        baseUrl: String,
        payload: PushNotificationPayload
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val jsonObject = JSONObject().apply {
                put("id", payload.id)
                put("package", payload.packageName)
                put("package_name", payload.packageName)
                put("packageName", payload.packageName)
                put("app_name", payload.appName)
                put("appName", payload.appName)
                put("title", payload.title)
                put("text", payload.text)
                put("message", payload.text)
                put("sub_text", payload.subText)
                put("timestamp", payload.timestamp)
                put("icon", payload.icon)
            }
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = okhttp3.RequestBody.create(mediaType, jsonObject.toString())
            val request = Request.Builder()
                .url("$root/pushnotification")
                .post(body)
                .build()

            val response = okHttpClient.newCall(request).execute()
            val respBody = response.body?.string()?.trim() ?: ""

            if (response.isSuccessful) {
                Result.success(respBody.ifEmpty { "{\"status\":\"ok\",\"message\":\"Notification pushed\"}" })
            } else {
                Result.failure(IOException("HTTP ${response.code}: $respBody"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ── WebSocket ───────────────────────────────────────────────────────

    fun connectWs(baseUrl: String, forceReconnect: Boolean = false) {
        val root = normalizeUrl(baseUrl)
        val wsUrl = if (root.startsWith("https://")) {
            root.replaceFirst("https://", "wss://") + "/ws"
        } else {
            root.replaceFirst("http://", "ws://") + "/ws"
        }

        if (!forceReconnect && activeWebSocket != null && currentConnectedUrl == wsUrl && _wsState.value is WsState.Connected) {
            return
        }

        disconnectWs()
        _wsState.value = WsState.Connecting
        currentConnectedUrl = wsUrl

        val request = Request.Builder().url(wsUrl).build()
        activeWebSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d("CrossBoardClient", "WebSocket Connected: $wsUrl")
                _wsState.value = WsState.Connected
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d("CrossBoardClient", "WS Message: $text")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                _wsState.value = WsState.Disconnected
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _wsState.value = WsState.Disconnected
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e("CrossBoardClient", "WS Failure: ${t.message}", t)
                if (response?.code == 401) {
                    onUnauthorized?.invoke("WebSocket unauthorized (HTTP 401)")
                    _wsState.value = WsState.Error("Unauthorized — pair required")
                } else {
                    _wsState.value = WsState.Error(t.message ?: "Connection failure")
                }
            }
        })
    }

    fun disconnectWs() {
        try {
            activeWebSocket?.close(1000, "App closed")
        } catch (ignored: Exception) {}
        activeWebSocket = null
        currentConnectedUrl = null
        _wsState.value = WsState.Disconnected
    }

    fun sendKey(key: String) {
        val json = JSONObject()
        json.put("type", "key")
        json.put("value", key)
        activeWebSocket?.send(json.toString())
    }

    fun sendType(text: String) {
        if (text.isEmpty()) return
        val json = JSONObject()
        json.put("type", "type")
        json.put("value", text)
        activeWebSocket?.send(json.toString())
    }

    fun sendMouse(x: Float, y: Float, click: Boolean, button: String = "left", scale: Float = 1.0f) {
        val json = JSONObject()
        json.put("type", "mouse")
        json.put("x", x.toDouble())
        json.put("y", y.toDouble())
        json.put("scale", scale.toDouble())
        json.put("click", click)
        json.put("button", button)
        activeWebSocket?.send(json.toString())
    }

    fun sendScroll(deltaX: Int, deltaY: Int) {
        if (deltaX == 0 && deltaY == 0) return
        val json = JSONObject()
        json.put("type", "scroll")
        json.put("deltaX", deltaX)
        json.put("deltaY", deltaY)
        activeWebSocket?.send(json.toString())
    }

    fun sendHotkey(keys: List<String>) {
        if (keys.isEmpty()) return
        val json = JSONObject()
        json.put("type", "hotkey")
        val arr = JSONArray()
        keys.forEach { arr.put(it) }
        json.put("keys", arr)
        activeWebSocket?.send(json.toString())
    }
}

class AdbNotConnectedException(message: String = "adb_not_connected") : java.io.IOException(message)
