package com.example

import com.example.data.PushNotificationPayload
import com.example.network.AdbNotConnectedException
import com.example.network.CrossBoardClient
import com.example.network.ServerErrorFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import javax.net.ssl.SSLException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ErrorHandlingTest {

    private val rawHttpCodeRegex = Regex("HTTP\\s+\\d{3}", RegexOption.IGNORE_CASE)

    private fun assertCleanUserMessage(message: String?, context: String = "") {
        assertNotNull("Expected non-null error message ($context)", message)
        val msg = message!!.trim()
        assertTrue("Expected non-blank error message ($context)", msg.isNotEmpty())
        assertFalse("Raw JSON '{' leaked in ($context): $msg", msg.contains("{"))
        assertFalse("Raw JSON '}' leaked in ($context): $msg", msg.contains("}"))
        assertFalse("Raw HTML leaked in ($context): $msg", msg.lowercase().contains("<html") || msg.lowercase().contains("<!doctype"))
        assertFalse("Raw HTTP status code leaked in ($context): $msg", rawHttpCodeRegex.containsMatchIn(msg))
        assertFalse("Raw machine code 'adb_not_connected' leaked in ($context): $msg", msg.contains("adb_not_connected"))
    }

    // ── ServerErrorFormatter unit tests ─────────────────────────────────

    @Test
    fun adbIssueDetection_recognizesAllServerJsonPhrasings() {
        val adbPayloads = listOf(
            """{"error":"adb_not_connected"}""",
            """{"status":"error","error":"ADB not paired"}""",
            """{"error":"adb: device unauthorized"}""",
            """{"error":{"code":"adb_offline","message":"device offline"}}""",
            """{"message":"error: no devices/emulators found"}""",
            """{"detail":"ADB device not found. Enable USB debugging."}""",
            """{"error":"adb: command not found"}"""
        )

        adbPayloads.forEach { payload ->
            assertTrue("Should detect ADB issue for: $payload", ServerErrorFormatter.isAdbConnectionIssue(payload))
            val formatted = ServerErrorFormatter.formatAdbIssueMessage(payload)
            assertCleanUserMessage(formatted, "adb payload $payload")
            val extracted = ServerErrorFormatter.extractServerErrorMessage(payload, 400, "Could not start cast")
            assertCleanUserMessage(extracted, "extracted adb payload $payload")
        }

        assertTrue(
            ServerErrorFormatter.formatAdbIssueMessage("""{"error":"device unauthorized"}""")
                .contains("Allow", ignoreCase = true)
        )
        assertTrue(
            ServerErrorFormatter.formatAdbIssueMessage("""{"error":"device offline"}""")
                .contains("offline", ignoreCase = true)
        )
        assertTrue(
            ServerErrorFormatter.formatAdbIssueMessage("""{"error":"ADB not paired"}""")
                .contains("paired", ignoreCase = true)
        )
        assertTrue(
            ServerErrorFormatter.formatAdbIssueMessage("""{"error":"adb: command not found"}""")
                .contains("installed", ignoreCase = true)
        )
    }

    @Test
    fun extractServerErrorMessage_handlesJsonHtmlMalformedAndStatusFallbacks() {
        val scrcpyMsg = ServerErrorFormatter.extractServerErrorMessage(
            """{"error":"exec: \"scrcpy\": executable file not found in ${'$'}PATH"}""",
            500,
            "Could not start screen cast"
        )
        assertCleanUserMessage(scrcpyMsg, "scrcpy missing")
        assertTrue(scrcpyMsg.contains("scrcpy", ignoreCase = true))

        val nestedErr = ServerErrorFormatter.extractServerErrorMessage(
            """{"error":{"code":"bad_request","message":"Target folder is read-only"}}""",
            400,
            "Upload failed"
        )
        assertCleanUserMessage(nestedErr, "nested error object")
        assertTrue(nestedErr.contains("read-only", ignoreCase = true))

        val nestedData = ServerErrorFormatter.extractServerErrorMessage(
            """{"status":"error","data":{"detail":"Upload quota exceeded"}}""",
            400,
            "Upload failed"
        )
        assertCleanUserMessage(nestedData, "nested data object")
        assertTrue(nestedData.contains("quota", ignoreCase = true))

        val arrayErr = ServerErrorFormatter.extractServerErrorMessage(
            """[{"message":"Invalid file name"}]""",
            400,
            "Upload failed"
        )
        assertCleanUserMessage(arrayErr, "json array error")
        assertTrue(arrayErr.contains("Invalid file name", ignoreCase = true))

        val invalidCode = ServerErrorFormatter.extractServerErrorMessage(
            """{"error":"invalid_code"}""",
            401,
            "Pairing failed"
        )
        assertCleanUserMessage(invalidCode, "invalid_code")
        assertTrue(invalidCode.contains("pairing code", ignoreCase = true))

        val unknownMachineCode = ServerErrorFormatter.extractServerErrorMessage(
            """{"error":"storage_full"}""",
            500,
            "Upload failed"
        )
        assertCleanUserMessage(unknownMachineCode, "unknown machine code")
        assertTrue(unknownMachineCode.equals("Storage full", ignoreCase = true))

        val malformedJson = ServerErrorFormatter.extractServerErrorMessage(
            """{"error":"broken truncated""",
            500,
            "Could not start cast"
        )
        assertCleanUserMessage(malformedJson, "malformed json")

        val cloudflareHtml = ServerErrorFormatter.extractServerErrorMessage(
            "<!DOCTYPE html><html><head><title>502 Bad Gateway</title></head><body>Cloudflare tunnel error</body></html>",
            502,
            "Could not load files"
        )
        assertCleanUserMessage(cloudflareHtml, "cloudflare html")
        assertTrue(cloudflareHtml.contains("tunnel", ignoreCase = true))

        val genericHtml = ServerErrorFormatter.extractServerErrorMessage(
            "<html><body><h1>502 Bad Gateway</h1></body></html>",
            502,
            "Could not load files"
        )
        assertCleanUserMessage(genericHtml, "generic html")

        listOf(400, 401, 403, 404, 408, 413, 429, 500, 502, 503).forEach { code ->
            val msg = ServerErrorFormatter.extractServerErrorMessage("", code, "Action failed")
            assertCleanUserMessage(msg, "empty body HTTP $code")
        }
    }

    @Test
    fun detectLogicalJsonError_catchesHttp200JsonErrorsAndIgnoresSuccess() {
        val logicalErr = ServerErrorFormatter.detectLogicalJsonError(
            """{"status":"error","error":"adb_not_connected"}""",
            "Could not start screen cast"
        )
        assertCleanUserMessage(logicalErr, "logical error 200")

        val okFalse = ServerErrorFormatter.detectLogicalJsonError(
            """{"ok":false,"message":"Disk is full"}""",
            "Upload failed"
        )
        assertCleanUserMessage(okFalse, "ok=false 200")
        assertTrue(okFalse!!.contains("Disk is full", ignoreCase = true))

        assertNull(ServerErrorFormatter.detectLogicalJsonError("""{"status":"ok","message":"Casting started"}""", "Cast failed"))
        assertNull(ServerErrorFormatter.detectLogicalJsonError("""{"ok":true}""", "Action failed"))
    }

    @Test
    fun formatThrowable_sanitizesNetworkAndWrappedRawJsonExceptions() {
        val throwables = listOf(
            ConnectException("Failed to connect to /192.168.1.25:8080"),
            UnknownHostException("Unable to resolve host \"my-pc.local\": No address associated with hostname"),
            SocketTimeoutException("timeout"),
            SSLException("SSL handshake aborted"),
            EOFException("unexpected end of stream"),
            AdbNotConnectedException("adb_not_connected: phone not paired"),
            IOException("""HTTP 400: {"error":"ADB not paired"}"""),
            IOException("""HTTP 500: {"status":"error","detail":"scrcpy not found"}"""),
            IOException("""{"error":"token_revoked"}""")
        )

        throwables.forEach { t ->
            val formatted = ServerErrorFormatter.formatThrowable(t, "Request failed")
            assertCleanUserMessage(formatted, "throwable ${t.javaClass.simpleName}: ${t.message}")
            assertFalse("Socket IP leaked: $formatted", formatted.contains("192.168.1.25"))
        }
    }

    // ── End-to-end CrossBoardClient tests over local HTTP server ────────

    private data class MockResponse(
        val statusCode: Int,
        val statusText: String,
        val contentType: String,
        val body: String
    )

    private fun runWithMockServer(
        responses: List<MockResponse>,
        block: suspend (baseUrl: String) -> Unit
    ) = runBlocking {
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val executor = Executors.newSingleThreadExecutor()

        val serverTask = executor.submit {
            responses.forEach { resp ->
                serverSocket.accept().use { socket ->
                    val input = BufferedInputStream(socket.getInputStream())
                    val headerBuf = ByteArrayOutputStream()
                    var prev3 = 0
                    var prev2 = 0
                    var prev1 = 0
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        headerBuf.write(b)
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                    }
                    val headers = headerBuf.toString(StandardCharsets.UTF_8.name()).split("\r\n")
                    val contentLength = headers
                        .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0
                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val r = input.read(bodyBytes, read, contentLength - read)
                            if (r <= 0) break
                            read += r
                        }
                    }

                    val respBytes = resp.body.toByteArray(StandardCharsets.UTF_8)
                    val out = socket.getOutputStream()
                    out.write(
                        "HTTP/1.1 ${resp.statusCode} ${resp.statusText}\r\nContent-Type: ${resp.contentType}\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                            .toByteArray(StandardCharsets.UTF_8)
                    )
                    out.write(respBytes)
                    out.flush()
                }
            }
        }

        try {
            block("http://127.0.0.1:$port")
        } finally {
            serverSocket.close()
            serverTask.cancel(true)
            executor.shutdownNow()
        }
    }

    @Test
    fun castEndpoints_unpairedOrUnauthorizedAdb_returnAdbExceptionWithoutRawJson() {
        val responses = listOf(
            MockResponse(400, "Bad Request", "application/json", """{"error":"ADB not paired"}"""),
            MockResponse(500, "Internal Server Error", "application/json", """{"error":"adb: device unauthorized"}"""),
            MockResponse(200, "OK", "application/json", """{"status":"error","message":"no devices/emulators found"}"""),
            MockResponse(500, "Internal Server Error", "application/json", """{"error":"scrcpy: command not found"}"""),
            MockResponse(500, "Internal Server Error", "text/plain", "")
        )

        runWithMockServer(responses) { baseUrl ->
            val client = CrossBoardClient(tokenProvider = { "test.jwt.token" })

            // 1. castApp with HTTP 400 JSON "ADB not paired"
            val r1 = client.castApp(baseUrl, "com.example.music")
            assertTrue(r1.isFailure)
            assertTrue("Expected AdbNotConnectedException, got ${r1.exceptionOrNull()}", r1.exceptionOrNull() is AdbNotConnectedException)
            assertCleanUserMessage(r1.exceptionOrNull()?.message, "castApp adb not paired")
            assertTrue(r1.exceptionOrNull()!!.message!!.contains("paired", ignoreCase = true))

            // 2. castScreen with HTTP 500 JSON "adb: device unauthorized"
            val r2 = client.castScreen(baseUrl)
            assertTrue(r2.isFailure)
            assertTrue("Expected AdbNotConnectedException, got ${r2.exceptionOrNull()}", r2.exceptionOrNull() is AdbNotConnectedException)
            assertCleanUserMessage(r2.exceptionOrNull()?.message, "castScreen unauthorized")
            assertTrue(r2.exceptionOrNull()!!.message!!.contains("Allow", ignoreCase = true))

            // 3. castScreen with HTTP 200 logical JSON error
            val r3 = client.castScreen(baseUrl)
            assertTrue(r3.isFailure)
            assertTrue("Expected AdbNotConnectedException, got ${r3.exceptionOrNull()}", r3.exceptionOrNull() is AdbNotConnectedException)
            assertCleanUserMessage(r3.exceptionOrNull()?.message, "castScreen 200 logical adb error")

            // 4. castApp with scrcpy missing JSON
            val r4 = client.castApp(baseUrl, "com.example.music")
            assertTrue(r4.isFailure)
            assertFalse(r4.exceptionOrNull() is AdbNotConnectedException)
            assertCleanUserMessage(r4.exceptionOrNull()?.message, "castApp scrcpy missing")
            assertTrue(r4.exceptionOrNull()!!.message!!.contains("scrcpy", ignoreCase = true))

            // 5. castScreen with empty HTTP 500
            val r5 = client.castScreen(baseUrl)
            assertTrue(r5.isFailure)
            assertCleanUserMessage(r5.exceptionOrNull()?.message, "castScreen empty 500")
        }
    }

    @Test
    fun allOtherEndpoints_neverLeakRawJsonHtmlOrHttpCodes() {
        val responses = listOf(
            // pairDevice -> 400 JSON
            MockResponse(400, "Bad Request", "application/json", """{"error":"invalid_code"}"""),
            // checkHealth -> 502 HTML
            MockResponse(502, "Bad Gateway", "text/html", "<html><body>Cloudflare 502 Bad Gateway</body></html>"),
            // getPlatform -> 500 JSON
            MockResponse(500, "Internal Server Error", "application/json", """{"error":"platform_unavailable"}"""),
            // getClipboard -> 403 JSON
            MockResponse(403, "Forbidden", "application/json", """{"error":"permission_denied"}"""),
            // sendClipboard -> 500 empty
            MockResponse(500, "Internal Server Error", "text/plain", ""),
            // listFiles -> 404 JSON
            MockResponse(404, "Not Found", "application/json", """{"error":"file_not_found"}"""),
            // downloadFileToStream -> 403 HTML
            MockResponse(403, "Forbidden", "text/html", "<!DOCTYPE html><html><body>Forbidden</body></html>"),
            // uploadFile -> 413 JSON
            MockResponse(413, "Payload Too Large", "application/json", """{"message":"File exceeds 50MB limit"}"""),
            // pushNotification -> 400 JSON
            MockResponse(400, "Bad Request", "application/json", """{"status":"error","detail":"Desktop notifications disabled"}"""),
            // sendDeviceApps -> 500 JSON
            MockResponse(500, "Internal Server Error", "application/json", """{"error":"Failed to store app list"}""")
        )

        val tempFile = File.createTempFile("cb_err_upload_", ".txt")
        tempFile.writeText("sample")

        try {
            runWithMockServer(responses) { baseUrl ->
                val client = CrossBoardClient(tokenProvider = { "test.jwt.token" })

                val pairRes = client.pairDevice(baseUrl, "123456", "Pixel")
                assertTrue(pairRes.isFailure)
                assertCleanUserMessage(pairRes.exceptionOrNull()?.message, "pairDevice")

                val healthRes = client.checkHealth(baseUrl)
                assertTrue(healthRes.isFailure)
                assertCleanUserMessage(healthRes.exceptionOrNull()?.message, "checkHealth")

                val platformRes = client.getPlatform(baseUrl)
                assertTrue(platformRes.isFailure)
                assertCleanUserMessage(platformRes.exceptionOrNull()?.message, "getPlatform")

                val getClipRes = client.getClipboard(baseUrl)
                assertTrue(getClipRes.isFailure)
                assertCleanUserMessage(getClipRes.exceptionOrNull()?.message, "getClipboard")

                val sendClipRes = client.sendClipboard(baseUrl, "hello")
                assertTrue(sendClipRes.isFailure)
                assertCleanUserMessage(sendClipRes.exceptionOrNull()?.message, "sendClipboard")

                val listRes = client.listFiles(baseUrl, "missing")
                assertTrue(listRes.isFailure)
                assertCleanUserMessage(listRes.exceptionOrNull()?.message, "listFiles")

                val dlRes = client.downloadFileToStream(baseUrl, "secret.txt", ByteArrayOutputStream())
                assertTrue(dlRes.isFailure)
                assertCleanUserMessage(dlRes.exceptionOrNull()?.message, "downloadFileToStream")

                val upRes = client.uploadFile(baseUrl, tempFile, ".", "text/plain", "sample.txt")
                assertTrue(upRes.isFailure)
                assertCleanUserMessage(upRes.exceptionOrNull()?.message, "uploadFile")
                assertTrue(upRes.exceptionOrNull()!!.message!!.contains("50MB", ignoreCase = true))

                val pushRes = client.pushNotification(
                    baseUrl,
                    PushNotificationPayload(
                        packageName = "com.example",
                        appName = "Test",
                        title = "Hi",
                        text = "Body"
                    )
                )
                assertTrue(pushRes.isFailure)
                assertCleanUserMessage(pushRes.exceptionOrNull()?.message, "pushNotification")
                assertTrue(pushRes.exceptionOrNull()!!.message!!.contains("notifications disabled", ignoreCase = true))

                val appsRes = client.sendDeviceApps(baseUrl, "[]")
                assertTrue(appsRes.isFailure)
                assertCleanUserMessage(appsRes.exceptionOrNull()?.message, "sendDeviceApps")
            }
        } finally {
            tempFile.delete()
        }
    }
}
