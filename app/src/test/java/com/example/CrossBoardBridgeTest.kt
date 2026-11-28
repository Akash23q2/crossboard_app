package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import com.example.network.DeviceHttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrossBoardBridgeTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private var testServer: DeviceHttpServer? = null
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context)
    }

    @After
    fun tearDown() {
        testServer?.stop()
        testServer = null
    }

    @Test
    fun `preferences stores and retrieves device port`() {
        prefs.devicePort = 9090
        assertEquals(9090, prefs.devicePort)
    }

    @Test
    fun `embedded server handles postclipboard and invokes callback`() = runBlocking {
        var receivedText = ""
        val receivedSignal = CompletableDeferred<Boolean>()

        testServer = DeviceHttpServer(
            onPostClipboard = { text, _ ->
                receivedText = text
                receivedSignal.complete(true)
                true
            },
            onGetClipboardRequested = { "sample phone clipboard" },
            getDeviceIp = { "192.168.1.42" }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()
        assertTrue(port > 0)

        val samplePayload = "Hello from CrossBoard PC desktop!"
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/postclipboard")
            .post(samplePayload.toRequestBody("text/plain; charset=utf-8".toMediaType()))
            .build()

        val response = httpClient.newCall(request).execute()
        assertEquals(200, response.code)
        assertTrue(receivedSignal.await())
        assertEquals(samplePayload, receivedText)
    }

    @Test
    fun `embedded server handles getclipboard returning plain text`() = runBlocking {
        val expectedPhoneText = "Copied on phone"

        testServer = DeviceHttpServer(
            onPostClipboard = { _, _ -> true },
            onGetClipboardRequested = { expectedPhoneText },
            getDeviceIp = { "192.168.1.42" }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()

        val request = Request.Builder()
            .url("http://127.0.0.1:$port/getclipboard")
            .get()
            .build()

        val response = httpClient.newCall(request).execute()
        assertEquals(200, response.code)
        val body = response.body?.string() ?: ""
        assertEquals(expectedPhoneText, body)
    }

    @Test
    fun `embedded server health endpoint returns device json`() = runBlocking {
        testServer = DeviceHttpServer(
            onPostClipboard = { _, _ -> true },
            onGetClipboardRequested = { "" },
            getDeviceIp = { "192.168.1.42" }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()

        val request = Request.Builder()
            .url("http://127.0.0.1:$port/health")
            .get()
            .build()

        val response = httpClient.newCall(request).execute()
        assertEquals(200, response.code)
        val body = response.body?.string() ?: ""
        assertTrue(body.contains("192.168.1.42"))
        assertTrue(body.contains("\"is_app\": true"))
    }

    @Test
    fun `embedded server returns empty string when clipboard request denied`() = runBlocking {
        testServer = DeviceHttpServer(
            onPostClipboard = { _, _ -> true },
            onGetClipboardRequested = { "" },
            getDeviceIp = { "192.168.1.42" }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()

        val request = Request.Builder()
            .url("http://127.0.0.1:$port/getclipboard")
            .get()
            .build()

        val response = httpClient.newCall(request).execute()
        assertEquals(200, response.code)
        val body = response.body?.string() ?: ""
        assertEquals("", body)
    }

    @Test
    fun `bridge manager initializes server state properly`() {
        com.example.service.CrossBoardBridgeManager.initialize(context)
        val state = com.example.service.CrossBoardBridgeManager.serverState.value
        assertNotNull(state)
    }

    @Test
    fun `formatServerUrl correctly formats QR code and manual URLs`() {
        val testIp = "192.168.1.50"
        assertEquals("http://192.168.1.50:8080", com.example.camera.formatServerUrl(testIp))

        val testIpWithHttp = "http://192.168.1.50"
        assertEquals("http://192.168.1.50:8080", com.example.camera.formatServerUrl(testIpWithHttp))

        val testIpWithPort = "http://192.168.1.50:9000"
        assertEquals("http://192.168.1.50:9000", com.example.camera.formatServerUrl(testIpWithPort))

        val cloudflareUrl = "my-tunnel.trycloudflare.com"
        assertEquals("https://my-tunnel.trycloudflare.com", com.example.camera.formatServerUrl(cloudflareUrl))

        val cloudflareWithPort = "https://my-tunnel.trycloudflare.com:8080"
        assertEquals("https://my-tunnel.trycloudflare.com", com.example.camera.formatServerUrl(cloudflareWithPort))
    }

    @Test
    fun `embedded server handles POST device-apps route`() = runBlocking {
        val testAppsJson = """[{"name":"WhatsApp","package":"com.whatsapp","icon":"b64data"}]"""

        testServer = DeviceHttpServer(
            onPostClipboard = { _, _ -> true },
            onGetClipboardRequested = { "" },
            getDeviceIp = { "127.0.0.1" },
            onGetDeviceApps = { testAppsJson }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()

        val client = OkHttpClient()
        val requestBody = testAppsJson.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/device-apps")
            .post(requestBody)
            .build()

        val response = client.newCall(request).execute()
        assertTrue(response.isSuccessful)
        val body = response.body?.string() ?: ""
        assertTrue(body.contains("ok"))
        assertTrue(body.contains("/device-apps"))
        response.close()
    }

    @Test
    fun `CrossBoardClient attaches is_app header on device-apps upload`() = runBlocking {
        val serverSocket = java.net.ServerSocket(0)
        val serverPort = serverSocket.localPort
        var capturedIsAppHeader = false
        var capturedXIsAppHeader = false

        val serverThread = Thread {
            try {
                val client = serverSocket.accept()
                val reader = java.io.BufferedReader(java.io.InputStreamReader(client.getInputStream()))
                var line = reader.readLine()
                while (!line.isNullOrEmpty()) {
                    if (line.contains("is_app: true", ignoreCase = true)) {
                        capturedIsAppHeader = true
                    }
                    if (line.contains("X-Is-App: true", ignoreCase = true)) {
                        capturedXIsAppHeader = true
                    }
                    line = reader.readLine()
                }

                val responseBody = """{"status":"ok","message":"device apps synced"}"""
                val output = client.getOutputStream()
                val response = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${responseBody.toByteArray().size}\r\n" +
                        "\r\n" +
                        responseBody
                output.write(response.toByteArray())
                output.flush()
                client.close()
            } catch (ignored: Exception) {}
        }
        serverThread.start()

        val crossBoardClient = com.example.network.CrossBoardClient()
        val result = crossBoardClient.sendDeviceApps("http://127.0.0.1:$serverPort", "[{\"name\":\"App\",\"package\":\"com.test\"}]")

        assertTrue(result.isSuccess)
        assertTrue(capturedIsAppHeader)
        assertTrue(capturedXIsAppHeader)

        serverSocket.close()
        serverThread.join(1000)
    }

    @Test
    fun `CrossBoardClient attaches is_app header on all generic routes`() = runBlocking {
        val serverSocket = java.net.ServerSocket(0)
        val serverPort = serverSocket.localPort
        val capturedHeaders = java.util.Collections.synchronizedList(mutableListOf<String>())

        val serverThread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val client = serverSocket.accept()
                    val reader = java.io.BufferedReader(java.io.InputStreamReader(client.getInputStream()))
                    var line = reader.readLine()
                    val reqLines = mutableListOf<String>()
                    while (!line.isNullOrEmpty()) {
                        reqLines.add(line)
                        line = reader.readLine()
                    }
                    val isAppHeader = reqLines.find { it.contains("is_app: true", ignoreCase = true) }
                    val xIsAppHeader = reqLines.find { it.contains("X-Is-App: true", ignoreCase = true) }
                    if (isAppHeader != null && xIsAppHeader != null) {
                        capturedHeaders.add("OK: ${reqLines.firstOrNull()}")
                    } else {
                        capturedHeaders.add("FAIL: ${reqLines.firstOrNull()}")
                    }

                    val responseBody = """{"status":"ok"}"""
                    val output = client.getOutputStream()
                    val response = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: application/json\r\n" +
                            "Content-Length: ${responseBody.toByteArray().size}\r\n" +
                            "\r\n" +
                            responseBody
                    output.write(response.toByteArray())
                    output.flush()
                    client.close()
                }
            } catch (ignored: Exception) {}
        }
        serverThread.start()

        val crossBoardClient = com.example.network.CrossBoardClient()
        val baseUrl = "http://127.0.0.1:$serverPort"

        crossBoardClient.checkHealth(baseUrl)
        crossBoardClient.getPlatform(baseUrl)
        crossBoardClient.getClipboard(baseUrl)
        crossBoardClient.sendClipboard(baseUrl, "test")
        crossBoardClient.castApp(baseUrl, "com.test.app")
        crossBoardClient.stopCast(baseUrl)

        serverSocket.close()
        serverThread.interrupt()
        serverThread.join(1000)

        assertEquals(6, capturedHeaders.size)
        assertTrue(capturedHeaders.all { it.startsWith("OK:") })
    }

    @Test
    fun `CrossBoardClient pushNotification sends is_app header and payload`() = runBlocking {
        val serverSocket = java.net.ServerSocket(0)
        val serverPort = serverSocket.localPort
        var isAppFound = false
        var receivedPayload = ""

        val serverThread = Thread {
            try {
                val client = serverSocket.accept()
                val reader = java.io.BufferedReader(java.io.InputStreamReader(client.getInputStream()))
                var line = reader.readLine()
                var contentLength = 0
                while (!line.isNullOrEmpty()) {
                    if (line.contains("is_app: true", ignoreCase = true)) isAppFound = true
                    if (line.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                    }
                    line = reader.readLine()
                }

                if (contentLength > 0) {
                    val buffer = CharArray(contentLength)
                    reader.read(buffer, 0, contentLength)
                    receivedPayload = String(buffer)
                }

                val responseBody = """{"status":"ok","message":"notification received"}"""
                val output = client.getOutputStream()
                val response = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${responseBody.toByteArray().size}\r\n\r\n" +
                        responseBody
                output.write(response.toByteArray())
                output.flush()
                client.close()
            } catch (ignored: Exception) {}
        }
        serverThread.start()

        val crossBoardClient = com.example.network.CrossBoardClient()
        val payload = com.example.data.PushNotificationPayload(
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            title = "Test User",
            text = "Hello from phone!",
            icon = "fake_icon_base64"
        )

        val result = crossBoardClient.pushNotification("http://127.0.0.1:$serverPort", payload)
        assertTrue(result.isSuccess)
        assertTrue(isAppFound)
        assertTrue(receivedPayload.contains("com.whatsapp"))
        assertTrue(receivedPayload.contains("Hello from phone!"))
        assertTrue(receivedPayload.contains("fake_icon_base64"))

        serverSocket.close()
        serverThread.join(1000)
    }

    @Test
    fun `DeviceHttpServer handles POST pushnotification route`() = runBlocking {
        var callbackReceived = false
        testServer = DeviceHttpServer(
            onPostClipboard = { _, _ -> true },
            onGetClipboardRequested = { "" },
            getDeviceIp = { "127.0.0.1" },
            onPushNotificationReceived = { body, _ ->
                callbackReceived = body.contains("WhatsApp")
                true
            }
        )

        val startResult = testServer!!.start(0)
        assertTrue(startResult.isSuccess)
        val port = startResult.getOrThrow()

        val client = OkHttpClient()
        val testPayload = """{"package":"com.whatsapp","app_name":"WhatsApp","title":"Alice","text":"Hey"}"""
        val requestBody = testPayload.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/pushnotification")
            .header("is_app", "true")
            .post(requestBody)
            .build()

        val response = client.newCall(request).execute()
        assertEquals(200, response.code)
        val body = response.body?.string() ?: ""
        assertTrue(body.contains("ok"))
        assertTrue(callbackReceived)
        response.close()
    }
}
