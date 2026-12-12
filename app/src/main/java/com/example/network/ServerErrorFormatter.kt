package com.example.network

import org.json.JSONArray
import org.json.JSONObject
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Centralizes server response error parsing, ADB failure detection, and exception
 * formatting so users always see clear, human-readable explanations instead of raw
 * JSON payloads, HTML error pages, HTTP status codes, or Java socket exceptions.
 */
object ServerErrorFormatter {

    private val GENERIC_STATUS_VALUES = setOf(
        "error", "err", "failed", "fail", "false", "ko", "ng", "bad_request", "internal_error"
    )

    private val MACHINE_CODE_REGEX = Regex("^[a-z0-9]+(?:[_-][a-z0-9]+)+$", RegexOption.IGNORE_CASE)

    private val ADB_DIRECT_MARKERS = listOf(
        "adb_not_connected",
        "adb_not_paired",
        "adb_unauthorized",
        "adb_offline",
        "adb_device_not_found",
        "no_adb_device",
        "adb not connected",
        "adb is not connected",
        "adb not paired",
        "adb is not paired",
        "adb device not found",
        "adb: device unauthorized",
        "adb: no devices",
        "no adb device",
        "no adb devices",
        "no devices/emulators found",
        "no devices found",
        "device unauthorized",
        "device offline",
        "failed to find adb device",
        "phone not connected",
        "usb debugging"
    )

    /**
     * Returns true when a server response body or extracted error message indicates that
     * the Android device is not connected, paired, or authorized over ADB.
     */
    fun isAdbConnectionIssue(rawBody: String, parsedMessage: String = ""): Boolean {
        val combined = buildString {
            append(rawBody)
            if (parsedMessage.isNotBlank()) {
                append(' ')
                append(parsedMessage)
            }
        }.lowercase()

        if (combined.isBlank()) return false

        if (ADB_DIRECT_MARKERS.any { combined.contains(it) }) {
            return true
        }

        if (combined.contains("adb")) {
            val adbFailureHints = listOf(
                "not connected",
                "not paired",
                "unpaired",
                "unauthorized",
                "offline",
                "not found",
                "no device",
                "disconnected",
                "connect your",
                "pair your"
            )
            if (adbFailureHints.any { combined.contains(it) }) {
                return true
            }
        }

        return false
    }

    /**
     * Produces a clear, actionable message for ADB connection/pairing failures.
     */
    fun formatAdbIssueMessage(rawBody: String): String {
        val lower = rawBody.lowercase()
        return when {
            lower.contains("unauthorized") ->
                "USB debugging is not authorized yet. Tap Allow on the USB debugging prompt on your phone."
            lower.contains("offline") ->
                "ADB connection is offline. Reconnect your USB cable or re-enable Wireless debugging."
            lower.contains("not installed") || lower.contains("not in path") || lower.contains("command not found") ->
                "ADB is not installed or not in PATH on your PC. Install Android platform-tools to cast."
            lower.contains("not paired") || lower.contains("unpaired") || lower.contains("adb_not_paired") ->
                "Phone is not paired via ADB. Connect over USB or pair Wireless debugging with your PC."
            else ->
                "Phone is not connected to your PC via ADB. Connect via USB or Wireless debugging to cast."
        }
    }

    /**
     * Checks whether a 2xx JSON response actually represents an application-level error
     * (e.g. `{"status":"error","message":"..."}` or `{"ok":false,"error":"..."}`).
     * Returns a sanitized human-readable error message, or null if the response is successful.
     */
    fun detectLogicalJsonError(rawBody: String, actionFallback: String): String? {
        val trimmed = rawBody.trim()
        if (!trimmed.startsWith("{")) return null

        val json = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            return null
        }

        val status = json.optString("status", "").trim().lowercase()
        val okFlag = if (json.has("ok") && json.opt("ok") is Boolean) json.optBoolean("ok") else null
        val successFlag = if (json.has("success") && json.opt("success") is Boolean) json.optBoolean("success") else null
        val hasExplicitErrorField = json.has("error") && !json.isNull("error") &&
            json.optString("error", "").trim().isNotEmpty() &&
            !json.optString("error", "").equals("false", ignoreCase = true)

        val isLogicalError = status in setOf("error", "fail", "failed") ||
            okFlag == false ||
            successFlag == false ||
            (status.isEmpty() && hasExplicitErrorField)

        if (!isLogicalError) return null

        return extractServerErrorMessage(trimmed, statusCode = null, actionFallback = actionFallback)
    }

    /**
     * Parses a server error response (JSON, HTML, or plain text) into a clean, user-facing
     * message. Never leaks raw JSON objects/arrays, HTML tags, or `HTTP 400: {...}` strings.
     */
    fun extractServerErrorMessage(
        rawBody: String,
        statusCode: Int? = null,
        actionFallback: String
    ): String {
        val trimmed = rawBody.trim()

        if (trimmed.isNotEmpty()) {
            // 1. JSON object or array
            if (trimmed.startsWith("{")) {
                val extracted = extractFromJsonObjectString(trimmed)
                if (!extracted.isNullOrBlank()) {
                    return humanizeMessage(extracted, statusCode, actionFallback)
                }
                return friendlyStatusMessage(statusCode, actionFallback)
            }

            if (trimmed.startsWith("[")) {
                val extracted = extractFromJsonArrayString(trimmed)
                if (!extracted.isNullOrBlank()) {
                    return humanizeMessage(extracted, statusCode, actionFallback)
                }
                return friendlyStatusMessage(statusCode, actionFallback)
            }

            // 2. HTML error pages (Cloudflare tunnel, nginx, captive portals, etc.)
            if (looksLikeHtml(trimmed)) {
                return friendlyHtmlMessage(trimmed, statusCode, actionFallback)
            }

            // 3. Plain text error message
            val cleaned = stripTechnicalPrefixes(trimmed)
            if (cleaned.isNotEmpty() && !looksLikeRawJson(cleaned)) {
                return humanizeMessage(cleaned, statusCode, actionFallback)
            }
        }

        return friendlyStatusMessage(statusCode, actionFallback)
    }

    /**
     * Formats any Throwable (network exceptions, IOExceptions, etc.) into a clean,
     * user-friendly error message without leaking class names, socket paths, or raw JSON.
     */
    fun formatThrowable(t: Throwable?, fallback: String): String {
        if (t == null) return fallback
        if (t is AdbNotConnectedException) {
            val raw = t.message.orEmpty()
            return if (raw.isBlank() || raw.startsWith("adb_not_connected", ignoreCase = true)) {
                formatAdbIssueMessage(raw)
            } else {
                raw
            }
        }

        return when (t) {
            is UnknownHostException -> "Cannot reach PC server — check the server address and Wi-Fi"
            is ConnectException -> "Cannot connect to PC server — make sure it is running on the same network"
            is SocketTimeoutException -> "Connection timed out — PC server did not respond"
            is SSLException -> "Secure connection failed — check the server URL"
            is NoRouteToHostException -> "Network unreachable — make sure phone and PC are on the same Wi-Fi"
            is EOFException -> "Connection closed unexpectedly by PC server"
            is SocketException -> {
                val lower = t.message.orEmpty().lowercase()
                when {
                    lower.contains("reset") -> "Connection was reset by PC server"
                    lower.contains("broken pipe") -> "Connection to PC server was interrupted"
                    lower.contains("network is unreachable") -> "Network unreachable — check your Wi-Fi connection"
                    else -> "Network connection error — check your Wi-Fi and server status"
                }
            }
            else -> {
                val raw = t.message?.trim().orEmpty()
                if (raw.isEmpty()) return fallback
                sanitizeExceptionMessage(raw, fallback)
            }
        }
    }

    private fun sanitizeExceptionMessage(raw: String, fallback: String): String {
        val lower = raw.lowercase()

        // Catch wrapped network / OkHttp errors
        when {
            lower.contains("failed to connect to") || lower.contains("econnrefused") ->
                return "Cannot connect to PC server — make sure it is running on the same network"
            lower.contains("unable to resolve host") || lower.contains("nodename nor servname") ->
                return "Cannot reach PC server — check the server address and Wi-Fi"
            lower.contains("timed out") || lower == "timeout" ->
                return "Connection timed out — PC server did not respond"
            lower.contains("unexpected end of stream") ->
                return "Connection closed unexpectedly by PC server"
            lower.contains("cleartext http traffic") ->
                return "Connection blocked by device network policy"
            lower.contains("expected url scheme") || lower.contains("invalid url") ->
                return "Invalid server URL — check the PC server address in Settings"
        }

        // Catch any legacy "HTTP 400: {...}" or raw JSON/HTML strings
        val httpPrefixMatch = Regex("^HTTP\\s+(\\d{3})\\s*:?\\s*(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(raw)
        if (httpPrefixMatch != null) {
            val code = httpPrefixMatch.groupValues[1].toIntOrNull()
            val remainder = httpPrefixMatch.groupValues[2].trim()
            return extractServerErrorMessage(remainder, statusCode = code, actionFallback = fallback)
        }

        if (looksLikeRawJson(raw) || looksLikeHtml(raw)) {
            return extractServerErrorMessage(raw, statusCode = null, actionFallback = fallback)
        }

        val cleaned = stripTechnicalPrefixes(raw)
        if (cleaned.isEmpty()) return fallback
        return humanizeMessage(cleaned, statusCode = null, actionFallback = fallback)
    }

    private fun extractFromJsonObjectString(jsonStr: String): String? {
        return try {
            extractFromJsonObject(JSONObject(jsonStr))
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFromJsonObject(json: JSONObject): String? {
        // Check nested "error" object first (e.g. {"error": {"code": "...", "message": "..."}})
        val nestedError = json.optJSONObject("error")
        if (nestedError != null) {
            extractFromJsonObject(nestedError)?.let { return it }
        }

        // Collect descriptive human-readable keys in priority order
        val descriptiveKeys = listOf(
            "message", "detail", "details", "reason",
            "error_description", "description", "msg",
            "error", "err", "stderr"
        )
        val candidates = mutableListOf<String>()
        for (key in descriptiveKeys) {
            if (!json.has(key) || json.isNull(key)) continue
            val value = json.opt(key)
            if (value is String) {
                val trimmed = value.trim()
                if (trimmed.isNotEmpty() && trimmed.lowercase() !in GENERIC_STATUS_VALUES && !looksLikeRawJson(trimmed)) {
                    candidates.add(trimmed)
                }
            }
        }

        // Prefer a descriptive sentence over a snake_case machine code
        candidates.firstOrNull { !MACHINE_CODE_REGEX.matches(it) }?.let { return it }
        candidates.firstOrNull()?.let { return it }

        // Check nested "data" object if top-level didn't have a message
        val nestedData = json.optJSONObject("data")
        if (nestedData != null) {
            extractFromJsonObject(nestedData)?.let { return it }
        }

        // Fall back to explicit machine error code fields
        for (codeKey in listOf("error_code", "code")) {
            val codeVal = json.opt(codeKey)
            if (codeVal is String) {
                val trimmed = codeVal.trim()
                if (trimmed.isNotEmpty() && trimmed.lowercase() !in GENERIC_STATUS_VALUES) {
                    return trimmed
                }
            }
        }

        return null
    }

    private fun extractFromJsonArrayString(jsonStr: String): String? {
        return try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                when (val item = arr.opt(i)) {
                    is JSONObject -> extractFromJsonObject(item)?.let { return it }
                    is String -> {
                        val trimmed = item.trim()
                        if (trimmed.isNotEmpty() && !looksLikeRawJson(trimmed)) return trimmed
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun humanizeMessage(raw: String, statusCode: Int?, actionFallback: String): String {
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return friendlyStatusMessage(statusCode, actionFallback)

        if (isAdbConnectionIssue(cleaned)) {
            return formatAdbIssueMessage(cleaned)
        }

        val lower = cleaned.lowercase()
        return when {
            lower.contains("scrcpy") && (
                lower.contains("not found") ||
                lower.contains("not installed") ||
                lower.contains("no such file") ||
                lower.contains("not recognized") ||
                lower.contains("executable file not found")
            ) -> "scrcpy is not installed on your PC. Install scrcpy to use remote casting."

            lower == "unauthorized" || lower == "invalid_token" || lower == "token_expired" || lower == "token_revoked" ->
                "Pairing session expired or unauthorized — please pair again"

            lower == "invalid_code" || lower == "invalid_pairing_code" || lower == "wrong_code" ->
                "Invalid pairing code — press 'p' in the PC terminal for a new code"

            lower == "pairing_code_expired" || lower == "code_expired" ->
                "Pairing code expired — press 'p' in the PC terminal for a new code"

            lower == "rate_limited" || lower == "too_many_requests" ->
                "Too many attempts — please wait a moment and try again"

            lower == "file_not_found" || lower == "not_found" || lower.contains("enoent") || lower.contains("no such file or directory") ->
                "File or folder not found on PC"

            lower == "permission_denied" || lower == "access_denied" || lower == "forbidden" || lower.contains("eacces") ->
                "Access denied by PC server"

            lower == "directory_not_allowed" || lower == "path_outside_root" || lower == "invalid_path" ->
                "This folder cannot be accessed on the PC server"

            MACHINE_CODE_REGEX.matches(cleaned) -> {
                val words = cleaned.replace('_', ' ').replace('-', ' ').trim()
                words.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }

            else -> {
                val singleLine = cleaned.take(160)
                singleLine.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }
    }

    private fun friendlyStatusMessage(statusCode: Int?, actionFallback: String): String {
        return when (statusCode) {
            400 -> "$actionFallback — invalid request"
            401 -> "Unauthorized — please pair your device again"
            403 -> "Access denied by PC server"
            404 -> "$actionFallback — not found on PC server"
            408 -> "Request timed out — check your connection"
            413 -> "File is too large for the PC server"
            429 -> "Too many attempts — please wait a moment and try again"
            502, 503, 504 -> "PC server is temporarily unreachable"
            in 500..599 -> "$actionFallback — PC server encountered an error"
            else -> actionFallback
        }
    }

    private fun friendlyHtmlMessage(html: String, statusCode: Int?, actionFallback: String): String {
        val lower = html.lowercase()
        if (lower.contains("cloudflare") && (statusCode == 502 || statusCode == 530 || statusCode == 503)) {
            return "PC server tunnel is offline — make sure CrossBoard is running on your PC"
        }
        return friendlyStatusMessage(statusCode, actionFallback)
    }

    private fun looksLikeHtml(text: String): Boolean {
        val lower = text.trimStart().lowercase()
        return lower.startsWith("<!doctype html") ||
            lower.startsWith("<html") ||
            lower.contains("<head>") ||
            lower.contains("<body") ||
            lower.contains("<title>")
    }

    private fun looksLikeRawJson(text: String): Boolean {
        val t = text.trim()
        return (t.startsWith("{") && t.endsWith("}")) ||
            (t.startsWith("[") && t.endsWith("]")) ||
            t.startsWith("{\"") ||
            t.startsWith("[{")
    }

    private fun stripTechnicalPrefixes(text: String): String {
        return text
            .replace(Regex("^(?:Server error\\s+)?HTTP\\s+\\d{3}\\s*:?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:Failed|Error)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
    }
}
