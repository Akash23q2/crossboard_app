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

            var sentJwt: String? = null
            if (!skipAuth) {
                val jwt = tokenProvider()?.trim()
                if (!jwt.isNullOrEmpty()) {
                    sentJwt = jwt
                    requestBuilder.header("Authorization", "Bearer $jwt")
                }
            }

            val response = chain.proceed(requestBuilder.build())
            if (!skipAuth && isServerJwtDenial(response, sentJwt)) {
                val errMsg = try {
                    ServerErrorFormatter.extractServerErrorMessage(
                        rawBody = response.peekBody(4096).string(),
                        statusCode = response.code,
                        actionFallback = "Session expired — please pair again"
                    )
                } catch (_: Exception) {
                    "Session expired — please pair again"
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

    /**
     * Returns true ONLY when the CrossBoard server explicitly rejects a JWT we actually sent.
     * Prevents losing or revoking a paired session when switching networks (e.g. captive portals,
     * router Basic/Digest auth on a reused LAN IP, or transient connectivity errors).
     */
    internal fun isServerJwtDenial(response: Response?, sentJwt: String?): Boolean {
        if (response == null || response.code != 401) return false
        if (sentJwt.isNullOrBlank()) return false

        val wwwAuth = response.header("WWW-Authenticate")?.trim().orEmpty()
        if (wwwAuth.startsWith("Basic", ignoreCase = true) ||
            wwwAuth.startsWith("Digest", ignoreCase = true) ||
            wwwAuth.startsWith("NTLM", ignoreCase = true)
        ) {
            return false
        }

        val bodyPreview = try {
            response.peekBody(4096).string().trim()
        } catch (_: Exception) {
            ""
        }
        val lowerBody = bodyPreview.lowercase()
        val isGenericHtmlPage = lowerBody.startsWith("<!doctype html") ||
            lowerBody.startsWith("<html") ||
            lowerBody.contains("<head>")
        if (isGenericHtmlPage) {
            val mentionsCrossBoardJwt = lowerBody.contains("crossboard") ||
                lowerBody.contains("jwt") ||
                lowerBody.contains("token") ||
                lowerBody.contains("pair")
            if (!mentionsCrossBoardJwt) return false
        }
        return true
    }

    private fun parseServerErrorMessage(
        rawBody: String,
        fallback: String,
        statusCode: Int? = null
    ): String {
        return ServerErrorFormatter.extractServerErrorMessage(
            rawBody = rawBody,
            statusCode = statusCode,
            actionFallback = fallback
        )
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
                    val errMsg = parseServerErrorMessage(respBody, "Pairing failed", response.code)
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
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Pairing failed"), e))
        }
    }

    // ── Health & Platform ───────────────────────────────────────────────

    suspend fun checkHealth(baseUrl: String): Result<Pair<Boolean, String>> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/health").build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string()?.trim() ?: ""
                if (response.isSuccessful) {
                    Result.success(Pair(true, body.ifEmpty { "OK" }))
                } else {
                    val errMsg = parseServerErrorMessage(body, "PC server is unreachable", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "PC server is unreachable"), e))
        }
    }

    suspend fun getPlatform(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/platform").build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string()?.trim() ?: ""
                if (response.isSuccessful) {
                    Result.success(body)
                } else {
                    val errMsg = parseServerErrorMessage(body, "Could not detect PC platform", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not detect PC platform"), e))
        }
    }

    // ── Clipboard ───────────────────────────────────────────────────────

    suspend fun getClipboard(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val request = Request.Builder().url("$root/clipboard").build()
            okHttpClient.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (response.isSuccessful) {
                    Result.success(text)
                } else {
                    val errMsg = parseServerErrorMessage(text, "Could not fetch clipboard", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not fetch clipboard"), e))
        }
    }

    suspend fun sendClipboard(baseUrl: String, content: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val encoded = URLEncoder.encode(content, "UTF-8")
            val request = Request.Builder().url("$root/clipboard/send?content=$encoded").build()
            okHttpClient.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(text, "Could not send clipboard")
                    if (logicalErr != null) {
                        Result.failure(IOException(logicalErr))
                    } else {
                        Result.success("Sent to server clipboard")
                    }
                } else {
                    val errMsg = parseServerErrorMessage(text, "Could not send clipboard", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not send clipboard"), e))
        }
    }

    // ── Files ───────────────────────────────────────────────────────────

    suspend fun listFiles(baseUrl: String, folder: String): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val safeFolder = folder.trim().ifEmpty { "." }
            val encodedFolder = encodeFolderQueryParam(safeFolder)
            val request = Request.Builder().url("$root/listfiles?folder=$encodedFolder").build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val msg = parseServerErrorMessage(body, "Could not load files", response.code)
                    return@withContext Result.failure(IOException(msg))
                }
                val logicalErr = ServerErrorFormatter.detectLogicalJsonError(body, "Could not load files")
                if (logicalErr != null) {
                    return@withContext Result.failure(IOException(logicalErr))
                }
                val contentType = response.header("Content-Type").orEmpty()
                Result.success(parseFileListResponse(body, contentType, safeFolder))
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not load files"), e))
        }
    }

    internal fun encodeFolderQueryParam(folder: String): String {
        val trimmed = folder.replace('\\', '/').trim()
        if (trimmed.isEmpty() || trimmed == ".") return "."
        val hasLeadingSlash = trimmed.startsWith("/")
        val segments = trimmed
            .split("/")
            .filter { it.isNotEmpty() && it != "." }
            .map { segment ->
                val decoded = safePathSegmentDecode(segment)
                URLEncoder.encode(decoded, "UTF-8").replace("+", "%20")
            }
        if (segments.isEmpty()) return if (hasLeadingSlash) "/" else "."
        val joined = segments.joinToString("/")
        return if (hasLeadingSlash) "/$joined" else joined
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
        val cleanFolder = normalizeServerPath(currentFolder, preserveLeadingSlash = true).let {
            if (it == ".") "" else it
        }

        fun optBooleanFlag(obj: JSONObject, key: String): Boolean {
            if (!obj.has(key) || obj.isNull(key)) return false
            val v = obj.opt(key)
            return when (v) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> v.equals("true", ignoreCase = true) || v == "1"
                else -> false
            }
        }

        fun addJsonEntry(entry: Any?, forceDirectory: Boolean? = null) {
            when (entry) {
                is JSONObject -> {
                    val rawName = entry.optString("name", "")
                        .ifBlank { entry.optString("filename", "") }
                        .ifBlank { entry.optString("title", "") }
                        .ifBlank { entry.optString("label", "") }
                        .trim()
                    val typeStr = entry.optString("type", "")
                        .ifBlank { entry.optString("kind", "") }
                        .ifBlank { entry.optString("entry_type", "") }
                        .ifBlank { entry.optString("file_type", "") }
                        .trim()
                        .lowercase()

                    val isDir = forceDirectory
                        ?: (optBooleanFlag(entry, "is_dir") ||
                            optBooleanFlag(entry, "isDir") ||
                            optBooleanFlag(entry, "isdir") ||
                            optBooleanFlag(entry, "isDirectory") ||
                            optBooleanFlag(entry, "is_directory") ||
                            optBooleanFlag(entry, "is_folder") ||
                            optBooleanFlag(entry, "isFolder") ||
                            optBooleanFlag(entry, "dir") ||
                            (entry.opt("folder") is Boolean && entry.optBoolean("folder", false)) ||
                            typeStr in setOf("dir", "directory", "folder", "d") ||
                            rawName.endsWith("/"))

                    val rawPathField = entry.optString("path", "")
                        .ifBlank { entry.optString("relative_path", "") }
                        .ifBlank { entry.optString("rel_path", "") }
                        .ifBlank { entry.optString("full_path", "") }
                        .ifBlank { entry.optString("folder_path", "") }
                        .ifBlank { entry.optString("href", "") }
                        .ifBlank { entry.optString("url", "") }
                        .trim()

                    val cleanName = rawName.removeSuffix("/").ifBlank {
                        rawPathField.replace('\\', '/').trimEnd('/').substringAfterLast('/').trim()
                    }
                    if (cleanName.isBlank() || cleanName == "." || cleanName == "..") return

                    val resolvedPath = if (rawPathField.isNotBlank()) {
                        val queryMatch = Regex("[?&](?:folder|dir|path)=([^&#]+)", RegexOption.IGNORE_CASE)
                            .find(rawPathField)
                        when {
                            queryMatch != null -> normalizeServerPath(
                                decodePathSegments(queryMatch.groupValues[1]),
                                preserveLeadingSlash = true
                            )
                            rawPathField.startsWith("/getfile/", ignoreCase = true) -> normalizeServerPath(
                                decodePathSegments(rawPathField.substring("/getfile/".length).substringBefore("?")),
                                preserveLeadingSlash = false
                            )
                            else -> {
                                val normalized = normalizeServerPath(rawPathField, preserveLeadingSlash = true)
                                if (!normalized.startsWith("/") && !normalized.contains("/") && cleanFolder.isNotEmpty()) {
                                    joinFolderPath(cleanFolder, normalized)
                                } else {
                                    normalized
                                }
                            }
                        }
                    } else {
                        joinFolderPath(cleanFolder, cleanName)
                    }
                    items.add(FileItem(name = cleanName, isDirectory = isDir, path = resolvedPath))
                }
                is String -> {
                    val trimmedName = entry.trim()
                    if (trimmedName.isBlank() || trimmedName == "." || trimmedName == "..") return
                    val isDir = forceDirectory ?: trimmedName.endsWith("/")
                    val cleanName = trimmedName.removeSuffix("/")
                    val resolvedPath = joinFolderPath(cleanFolder, cleanName)
                    items.add(FileItem(name = cleanName, isDirectory = isDir, path = resolvedPath))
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
                val dirsArr = obj.optJSONArray("directories")
                    ?: obj.optJSONArray("folders")
                    ?: obj.optJSONArray("dirs")
                    ?: obj.optJSONArray("subfolders")
                    ?: obj.optJSONArray("subdirs")
                if (dirsArr != null) {
                    for (i in 0 until dirsArr.length()) {
                        addJsonEntry(dirsArr.opt(i), forceDirectory = true)
                    }
                }
                val listArr = obj.optJSONArray("files")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("entries")
                    ?: obj.optJSONArray("children")
                    ?: obj.optJSONArray("list")
                    ?: obj.optJSONArray("contents")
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
        val cleanFolder = normalizeServerPath(currentFolder, preserveLeadingSlash = true).let {
            if (it == ".") "" else it
        }

        val jsFolderRegex = Regex(
            "(?:browse|open|load|list|navigate|change|goTo|fetch|select|enter|view)(?:Files|Folder|Dir|Directory|Path)\\s*\\(\\s*['\"]([^'\"]+)['\"]",
            RegexOption.IGNORE_CASE
        )
        val hrefAttrRegex = Regex("\\bhref\\s*=\\s*[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE)
        val dataFolderAttrRegex = Regex("\\bdata-(?:folder|path|dir-path)\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val dataIsDirRegex = Regex("\\bdata-(?:is-dir|dir|is_dir)\\s*=\\s*[\"']?(?:true|1)[\"']?", RegexOption.IGNORE_CASE)
        val dataTypeDirRegex = Regex("\\bdata-type\\s*=\\s*[\"'](?:dir|directory|folder)[\"']", RegexOption.IGNORE_CASE)
        val classDirRegex = Regex("\\bclass\\s*=\\s*[\"'][^\"']*\\b(?:file-link-dir|folder|directory|dir-item|folder-item)\\b[^\"']*[\"']", RegexOption.IGNORE_CASE)
        val folderQueryRegex = Regex("[?&](?:folder|dir|path)=([^&#]+)", RegexOption.IGNORE_CASE)

        fun processElement(attrs: String, innerHtml: String) {
            val rawHref = hrefAttrRegex.find(attrs)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it).trim() }.orEmpty()
            val rawLabel = unescapeHtml(innerHtml.replace(Regex("<[^>]*>"), "")).trim()
            if (rawLabel.isBlank() || rawLabel == "." || rawLabel == ".." || rawLabel == "../" ||
                rawLabel.equals("Parent Directory", ignoreCase = true)
            ) return

            val jsMatch = jsFolderRegex.find(attrs) ?: jsFolderRegex.find(rawHref)
            val queryMatch = folderQueryRegex.find(rawHref)
            val dataFolderMatch = dataFolderAttrRegex.find(attrs)

            val hrefLooksLikeDir = rawHref.endsWith("/") && rawHref != "/" && !rawHref.startsWith("#") &&
                !rawHref.startsWith("/getfile/", ignoreCase = true) && !rawHref.startsWith("getfile/", ignoreCase = true)

            val isDirectory = classDirRegex.containsMatchIn(attrs) ||
                dataIsDirRegex.containsMatchIn(attrs) ||
                dataTypeDirRegex.containsMatchIn(attrs) ||
                rawLabel.endsWith("/") ||
                hrefLooksLikeDir ||
                jsMatch != null ||
                queryMatch != null

            val rawCleanName = rawLabel.removeSuffix("/").trim()
            val cleanName = if (isDirectory) stripDecorativeFolderPrefix(rawCleanName) else rawCleanName
            if (cleanName.isEmpty() || cleanName == "." || cleanName == "..") return

            val path = if (isDirectory) {
                val usableHrefDir = rawHref.isNotBlank() &&
                    !rawHref.startsWith("#") &&
                    !rawHref.startsWith("javascript:", ignoreCase = true) &&
                    !rawHref.startsWith("/getfile/", ignoreCase = true) &&
                    !rawHref.startsWith("getfile/", ignoreCase = true) &&
                    rawHref != "/"
                val rawDirPath = jsMatch?.groupValues?.getOrNull(1)?.let { unescapeJsString(unescapeHtml(it)) }
                    ?: queryMatch?.groupValues?.getOrNull(1)?.let { decodePathSegments(safeUrlDecode(it)) }
                    ?: dataFolderMatch?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
                    ?: if (usableHrefDir) {
                        val stripped = rawHref.substringBefore("?")
                            .removePrefix("/listfiles/")
                            .removePrefix("listfiles/")
                            .trimEnd('/')
                        decodePathSegments(stripped)
                    } else {
                        cleanName
                    }
                val normalized = normalizeServerPath(rawDirPath, preserveLeadingSlash = true)
                if (!normalized.startsWith("/") &&
                    !normalized.contains("/") &&
                    normalized.isNotEmpty() &&
                    normalized != "." &&
                    cleanFolder.isNotEmpty() &&
                    normalized != cleanFolder
                ) {
                    joinFolderPath(cleanFolder, normalized)
                } else {
                    normalized
                }
            } else {
                val extracted = when {
                    rawHref.startsWith("/getfile/", ignoreCase = true) -> rawHref.substring("/getfile/".length)
                    rawHref.startsWith("getfile/", ignoreCase = true) -> rawHref.substring("getfile/".length)
                    rawHref.isNotBlank() && !rawHref.startsWith("#") && !rawHref.startsWith("javascript:", ignoreCase = true) -> rawHref
                    else -> ""
                }
                val decoded = if (extracted.isNotEmpty()) {
                    val noQuery = extracted.substringBefore("?")
                    val segDecoded = decodePathSegments(noQuery)
                    if (!segDecoded.contains("/") && cleanFolder.isNotEmpty()) {
                        joinFolderPath(cleanFolder, segDecoded)
                    } else {
                        segDecoded
                    }
                } else {
                    joinFolderPath(cleanFolder, cleanName)
                }
                normalizeServerPath(decoded, preserveLeadingSlash = false)
            }

            if (path.isNotEmpty()) {
                items.add(
                    FileItem(
                        name = cleanName,
                        isDirectory = isDirectory,
                        path = path
                    )
                )
            }
        }

        // 1. Match all <a> elements (with or without href, e.g. <a onclick="browseFiles('sub')">)
        val anchorPattern = Pattern.compile(
            "<a\\b([^>]*)>(.*?)</a>",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val anchorMatcher = anchorPattern.matcher(html)
        while (anchorMatcher.find()) {
            processElement(anchorMatcher.group(1).orEmpty(), anchorMatcher.group(2).orEmpty())
        }

        // 2. Match non-anchor clickable folder elements (e.g. <button/div/li onclick="browseFiles('sub')">)
        val interactiveFolderPattern = Pattern.compile(
            "<(button|div|li|span|td)\\b([^>]*(?:onclick|data-folder|data-path|file-link-dir)[^>]*)>(.*?)</\\1>",
            Pattern.CASE_INSENSITIVE or Pattern.DOTALL
        )
        val interactiveMatcher = interactiveFolderPattern.matcher(html)
        while (interactiveMatcher.find()) {
            val attrs = interactiveMatcher.group(2).orEmpty()
            val inner = interactiveMatcher.group(3).orEmpty()
            // Skip container wrappers that already contain <a> children handled above
            if (inner.contains("<a", ignoreCase = true)) continue
            processElement(attrs, inner)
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

    private fun joinFolderPath(cleanParent: String, childName: String): String {
        val cleanChild = childName.replace('\\', '/').trim().trimStart('/').trimEnd('/')
        if (cleanParent.isEmpty() || cleanParent == ".") return cleanChild
        if (cleanParent == "/") return "/$cleanChild"
        return "${cleanParent.trimEnd('/')}/$cleanChild"
    }

    private fun normalizeServerPath(path: String, preserveLeadingSlash: Boolean): String {
        var replaced = path.replace('\\', '/').trim()
        if (replaced.isEmpty()) return ""
        if (replaced == "/" && preserveLeadingSlash) return "/"
        val hasLeadingSlash = preserveLeadingSlash && replaced.startsWith("/")
        while (replaced.startsWith("./")) {
            replaced = replaced.removePrefix("./")
        }
        val trimmed = replaced
            .replace(Regex("/+"), "/")
            .trimStart('/')
            .trimEnd('/')
        return if (hasLeadingSlash) "/$trimmed" else trimmed
    }

    private fun normalizeRelativePath(path: String): String {
        return normalizeServerPath(path, preserveLeadingSlash = false)
    }

    private fun decodePathSegments(rawPath: String): String {
        val replaced = rawPath.replace('\\', '/')
        val hasLeadingSlash = replaced.startsWith("/")
        val decoded = replaced
            .split("/")
            .filter { it.isNotEmpty() }
            .joinToString("/") { safePathSegmentDecode(it) }
        return if (hasLeadingSlash) "/$decoded" else decoded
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

    private fun stripDecorativeFolderPrefix(name: String): String {
        return name
            .replace(Regex("^(?:\\uD83D\\uDCC1|\\uD83D\\uDCC2|\\uD83D\\uDDC2\\uFE0F?|\\s)+"), "")
            .trim()
            .ifEmpty { name }
    }

    private fun unescapeJsString(input: String): String {
        return input
            .replace("\\\\", "\\")
            .replace("\\'", "'")
            .replace("\\\"", "\"")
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
                    val msg = parseServerErrorMessage(errText, "Download failed", response.code)
                    return@withContext Result.failure(IOException(msg))
                }

                val body = response.body ?: return@withContext Result.failure(IOException("Empty file response from server"))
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
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Download failed"), e))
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
            val encodedFolder = encodeFolderQueryParam(safeFolder)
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
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(bodyString, "Upload failed")
                    if (logicalErr != null) {
                        Result.failure(IOException(logicalErr))
                    } else {
                        Result.success(bodyString)
                    }
                } else {
                    val msg = parseServerErrorMessage(bodyString, "Upload failed", response.code)
                    Result.failure(IOException(msg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Upload failed"), e))
        }
    }

    // ── Device Apps & Casting APIs ──────────────────────────────────────

    suspend fun sendDeviceApps(baseUrl: String, appsJson: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = appsJson.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/device-apps")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""
                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(respBody, "Could not sync device apps")
                    if (logicalErr != null) {
                        Result.failure(IOException(logicalErr))
                    } else {
                        Result.success(respBody.ifEmpty { "{\"status\":\"ok\",\"message\":\"device apps synced\"}" })
                    }
                } else {
                    if (response.code == 404) {
                        return@withContext sendAppsInfo(baseUrl, appsJson)
                    }
                    val errMsg = parseServerErrorMessage(respBody, "Could not sync device apps", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            val fallbackRes = sendAppsInfo(baseUrl, appsJson)
            if (fallbackRes.isSuccess) {
                fallbackRes
            } else {
                Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not sync device apps"), e))
            }
        }
    }

    suspend fun sendAppsInfo(baseUrl: String, appsJson: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val root = normalizeUrl(baseUrl)
            val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
            val body = appsJson.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/cast/apps-info")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""
                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(respBody, "Could not sync device apps")
                    if (logicalErr != null) {
                        Result.failure(IOException(logicalErr))
                    } else {
                        Result.success(respBody.ifEmpty { "Apps info synced" })
                    }
                } else {
                    val errMsg = parseServerErrorMessage(respBody, "Could not sync device apps", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not sync device apps"), e))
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
            val body = payload.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/cast/$packageName?screen_off=$screenOff&is_potrait=$isPortrait")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""

                if (ServerErrorFormatter.isAdbConnectionIssue(respBody)) {
                    return@withContext Result.failure(
                        AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody))
                    )
                }

                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(respBody, "Could not start app cast")
                    if (logicalErr != null) {
                        if (ServerErrorFormatter.isAdbConnectionIssue(respBody, logicalErr)) {
                            return@withContext Result.failure(
                                AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody))
                            )
                        }
                        return@withContext Result.failure(IOException(logicalErr))
                    }
                    val orient = if (isPortrait) "Portrait" else "Landscape"
                    Result.success("Casting $packageName ($orient)")
                } else {
                    val errMsg = parseServerErrorMessage(respBody, "Could not start app cast", response.code)
                    if (ServerErrorFormatter.isAdbConnectionIssue(respBody, errMsg)) {
                        Result.failure(AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody)))
                    } else {
                        Result.failure(IOException(errMsg))
                    }
                }
            }
        } catch (e: Exception) {
            if (e is AdbNotConnectedException) {
                Result.failure(e)
            } else {
                Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not start app cast"), e))
            }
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
            val body = payload.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/cast/screen?screen_off=$screenOff")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""

                if (ServerErrorFormatter.isAdbConnectionIssue(respBody)) {
                    return@withContext Result.failure(
                        AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody))
                    )
                }

                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(respBody, "Could not start screen cast")
                    if (logicalErr != null) {
                        if (ServerErrorFormatter.isAdbConnectionIssue(respBody, logicalErr)) {
                            return@withContext Result.failure(
                                AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody))
                            )
                        }
                        return@withContext Result.failure(IOException(logicalErr))
                    }
                    Result.success("Casting screen")
                } else {
                    val errMsg = parseServerErrorMessage(respBody, "Could not start screen cast", response.code)
                    if (ServerErrorFormatter.isAdbConnectionIssue(respBody, errMsg)) {
                        Result.failure(AdbNotConnectedException(ServerErrorFormatter.formatAdbIssueMessage(respBody)))
                    } else {
                        Result.failure(IOException(errMsg))
                    }
                }
            }
        } catch (e: Exception) {
            if (e is AdbNotConnectedException) {
                Result.failure(e)
            } else {
                Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not start screen cast"), e))
            }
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
            val body = payload.toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/cast/stop")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                sendHotkey(listOf("ctrl", "c"))
                Result.success(if (response.isSuccessful) "Cast stopped" else "Stop signal sent to PC")
            }
        } catch (e: Exception) {
            sendHotkey(listOf("ctrl", "c"))
            Result.success("Stop signal sent to PC")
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
            val body = jsonObject.toString().toRequestBody(mediaType)
            val request = Request.Builder()
                .url("$root/pushnotification")
                .post(body)
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string()?.trim() ?: ""

                if (response.isSuccessful) {
                    val logicalErr = ServerErrorFormatter.detectLogicalJsonError(respBody, "Could not send notification")
                    if (logicalErr != null) {
                        Result.failure(IOException(logicalErr))
                    } else {
                        Result.success("Notification pushed")
                    }
                } else {
                    val errMsg = parseServerErrorMessage(respBody, "Could not send notification", response.code)
                    Result.failure(IOException(errMsg))
                }
            }
        } catch (e: Exception) {
            Result.failure(IOException(ServerErrorFormatter.formatThrowable(e, "Could not send notification"), e))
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
                val sentJwt = tokenProvider()?.trim()
                if (isServerJwtDenial(response, sentJwt)) {
                    onUnauthorized?.invoke("Session expired — please pair again")
                    _wsState.value = WsState.Error("Unauthorized — pair required")
                } else {
                    val friendly = if (response != null && !response.isSuccessful) {
                        val bodyPreview = try {
                            response.peekBody(2048).string()
                        } catch (_: Exception) {
                            ""
                        }
                        ServerErrorFormatter.extractServerErrorMessage(
                            rawBody = bodyPreview,
                            statusCode = response.code,
                            actionFallback = "Remote connection failed"
                        )
                    } else {
                        ServerErrorFormatter.formatThrowable(t, "Remote connection failed")
                    }
                    _wsState.value = WsState.Error(friendly)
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

class AdbNotConnectedException(
    message: String = "Phone is not connected to your PC via ADB. Connect via USB or Wireless debugging to cast."
) : java.io.IOException(message)
