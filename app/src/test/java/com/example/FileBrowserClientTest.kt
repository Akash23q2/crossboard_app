package com.example

import com.example.network.CrossBoardClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileBrowserClientTest {

    @Test
    fun parseFileListHtml_decodesEncodedPathsAndDirectories() {
        val client = CrossBoardClient()
        val html = """
            <ul>
              <li><a href=".." class="file-link-dir">../</a></li>
              <li><a href="#" class="file-link-dir" onclick="browseFiles('my docs')">my docs/</a></li>
              <li><a href="/listfiles?folder=sub%2Fdir">sub/</a></li>
              <li><a href="/getfile/my%20report%20C%2B%2B.pdf">my report C++.pdf</a></li>
              <li><a href="/getfile/notes%20%26%20todo.txt">notes &amp; todo.txt</a></li>
            </ul>
        """.trimIndent()

        val items = client.parseFileListResponse(html, "text/html", ".")
        assertEquals(4, items.size)

        // Directories sorted first
        assertTrue(items[0].isDirectory)
        assertEquals("my docs", items[0].name)
        assertEquals("my docs", items[0].path)

        assertTrue(items[1].isDirectory)
        assertEquals("sub", items[1].name)
        assertEquals("sub/dir", items[1].path)

        // Files sorted next with decoded paths
        assertEquals(false, items[2].isDirectory)
        assertEquals("my report C++.pdf", items[2].name)
        assertEquals("my report C++.pdf", items[2].path)

        assertEquals(false, items[3].isDirectory)
        assertEquals("notes & todo.txt", items[3].name)
        assertEquals("notes & todo.txt", items[3].path)
    }

    @Test
    fun parseFileListJson_handlesArrayAndObjectFormats() {
        val client = CrossBoardClient()
        val json = """
            {
              "directories": ["Photos"],
              "files": [
                {"name": "budget 2026.xlsx", "path": "docs\\budget 2026.xlsx", "is_dir": false},
                {"name": "Archive", "type": "directory"}
              ]
            }
        """.trimIndent()

        val items = client.parseFileListResponse(json, "application/json", "docs")
        assertEquals(3, items.size)

        assertTrue(items[0].isDirectory)
        assertEquals("Archive", items[0].name)
        assertEquals("docs/Archive", items[0].path)

        assertTrue(items[1].isDirectory)
        assertEquals("Photos", items[1].name)
        assertEquals("docs/Photos", items[1].path)

        assertEquals(false, items[2].isDirectory)
        assertEquals("budget 2026.xlsx", items[2].name)
        assertEquals("docs/budget 2026.xlsx", items[2].path)
    }

    @Test
    fun encodeFilePathForUrl_usesRfc3986WithoutDoubleEncoding() {
        val client = CrossBoardClient()
        assertEquals(
            "docs/my%20report%20C%2B%2B.pdf",
            client.encodeFilePathForUrl("docs/my report C++.pdf")
        )
        assertEquals(
            "docs/my%20report.pdf",
            client.encodeFilePathForUrl("/docs/my%20report.pdf")
        )
        assertEquals(
            "sub/file%20name.txt",
            client.encodeFilePathForUrl("sub\\file name.txt")
        )
    }

    @Test
    fun endToEnd_listDownloadAndUploadOverHttpWithJwt() = runBlocking {
        val capturedRequestLine = AtomicReference<String>("")
        val capturedAuthHeader = AtomicReference<String>("")
        val capturedBody = AtomicReference<String>("")
        val expectedDownloadBytes = "CrossBoard file payload 12345!".toByteArray(StandardCharsets.UTF_8)

        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val executor = Executors.newSingleThreadExecutor()

        val serverTask = executor.submit {
            repeat(3) {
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
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) {
                            break
                        }
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                    }
                    val headerText = headerBuf.toString(StandardCharsets.UTF_8.name())
                    val lines = headerText.split("\r\n")
                    val reqLine = lines.firstOrNull().orEmpty()
                    capturedRequestLine.set(reqLine)
                    val auth = lines.firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }.orEmpty()
                    capturedAuthHeader.set(auth)
                    val contentLength = lines
                        .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()?.toIntOrNull() ?: 0

                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var readTotal = 0
                        while (readTotal < contentLength) {
                            val r = input.read(bodyBytes, readTotal, contentLength - readTotal)
                            if (r <= 0) break
                            readTotal += r
                        }
                        capturedBody.set(String(bodyBytes, 0, readTotal, StandardCharsets.UTF_8))
                    }

                    val out = socket.getOutputStream()
                    when {
                        reqLine.startsWith("GET /listfiles") -> {
                            val resp = """{"files":[{"name":"hello world.txt","is_dir":false,"path":"docs/hello world.txt"}]}"""
                            val respBytes = resp.toByteArray(StandardCharsets.UTF_8)
                            out.write(
                                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(respBytes)
                        }
                        reqLine.startsWith("GET /getfile/") -> {
                            out.write(
                                "HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: ${expectedDownloadBytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(expectedDownloadBytes)
                        }
                        reqLine.startsWith("POST /uploadfile") -> {
                            val resp = """{"status":"ok"}"""
                            val respBytes = resp.toByteArray(StandardCharsets.UTF_8)
                            out.write(
                                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(respBytes)
                        }
                    }
                    out.flush()
                }
            }
        }

        try {
            val client = CrossBoardClient(tokenProvider = { "test.jwt.token" })
            val baseUrl = "http://127.0.0.1:$port"

            // 1. List files
            val listRes = client.listFiles(baseUrl, "docs")
            assertTrue("List failed: ${listRes.exceptionOrNull()}", listRes.isSuccess)
            assertEquals("Authorization: Bearer test.jwt.token", capturedAuthHeader.get())
            val listed = listRes.getOrThrow()
            assertEquals(1, listed.size)
            assertEquals("hello world.txt", listed[0].name)

            // 2. Download file
            val downloadedStream = ByteArrayOutputStream()
            val dlRes = client.downloadFileToStream(baseUrl, listed[0].path, downloadedStream)
            assertTrue("Download failed: ${dlRes.exceptionOrNull()}", dlRes.isSuccess)
            assertTrue(
                "Expected RFC-3986 path, got: ${capturedRequestLine.get()}",
                capturedRequestLine.get().startsWith("GET /getfile/docs/hello%20world.txt ")
            )
            assertEquals("Authorization: Bearer test.jwt.token", capturedAuthHeader.get())
            assertEquals(String(expectedDownloadBytes, StandardCharsets.UTF_8), downloadedStream.toString(StandardCharsets.UTF_8.name()))

            // 3. Upload file
            val tempFile = File.createTempFile("cb_test_upload_", ".tmp")
            tempFile.writeText("uploaded-body-content")
            try {
                val upRes = client.uploadFile(
                    baseUrl = baseUrl,
                    file = tempFile,
                    folder = "docs",
                    mimeType = "text/plain",
                    displayName = "my upload.txt"
                )
                assertTrue("Upload failed: ${upRes.exceptionOrNull()}", upRes.isSuccess)
                assertTrue(
                    "Expected folder query param, got: ${capturedRequestLine.get()}",
                    capturedRequestLine.get().startsWith("POST /uploadfile?folder=docs ")
                )
                assertEquals("Authorization: Bearer test.jwt.token", capturedAuthHeader.get())
                assertTrue(capturedBody.get().contains("filename=\"my upload.txt\""))
                assertTrue(capturedBody.get().contains("name=\"folder\""))
                assertTrue(capturedBody.get().contains("uploaded-body-content"))
            } finally {
                tempFile.delete()
            }
        } finally {
            serverSocket.close()
            serverTask.cancel(true)
            executor.shutdownNow()
        }
    }

    @Test
    fun encodeFolderQueryParam_preservesSlashesAndEncodesSpacesAsPercent20() {
        val client = CrossBoardClient()
        assertEquals(".", client.encodeFolderQueryParam(""))
        assertEquals(".", client.encodeFolderQueryParam("."))
        assertEquals("Projects/My%20App/Sub%20Dir", client.encodeFolderQueryParam("Projects/My App/Sub Dir"))
        assertEquals("Projects/My%20App/Sub%20Dir", client.encodeFolderQueryParam("Projects\\My App\\Sub Dir"))
        assertEquals("/home/user/My%20Docs", client.encodeFolderQueryParam("/home/user/My Docs"))
    }

    @Test
    fun parseFileListHtml_handlesNestedSubfoldersAcrossInteractiveMarkupVariants() {
        val client = CrossBoardClient()
        val html = """
            <div>
              <button onclick="browseFiles('docs/sub one')">sub one</button>
              <a href="?folder=docs/sub%20two">sub two</a>
              <a href="javascript:openFolder('docs/sub three')">sub three</a>
              <a href="child/">child/</a>
              <a onclick="openDir('docs/sub four')">sub four</a>
              <a href="/getfile/docs/readme.txt">readme.txt</a>
            </div>
        """.trimIndent()

        val items = client.parseFileListResponse(html, "text/html", "docs")
        assertEquals(6, items.size)

        val dirs = items.filter { it.isDirectory }
        assertEquals(5, dirs.size)
        assertEquals(
            setOf("docs/child", "docs/sub four", "docs/sub one", "docs/sub three", "docs/sub two"),
            dirs.map { it.path }.toSet()
        )

        val files = items.filter { !it.isDirectory }
        assertEquals(1, files.size)
        assertEquals("docs/readme.txt", files[0].path)
    }

    @Test
    fun parseFileListJson_handlesCamelCaseAndNestedSubfolderPaths() {
        val client = CrossBoardClient()
        val json = """
            {
              "folders": [{"name": "2026", "path": "2026"}],
              "entries": [
                {"name": "Reports", "isDir": true},
                {"name": "Drafts", "kind": "folder", "path": "/srv/shared/Drafts"},
                {"name": "summary.pdf", "isDir": false, "path": "summary.pdf"}
              ]
            }
        """.trimIndent()

        val items = client.parseFileListResponse(json, "application/json", "work/q4")
        assertEquals(4, items.size)

        val byName = items.associateBy { it.name }
        assertTrue(byName.getValue("2026").isDirectory)
        assertEquals("work/q4/2026", byName.getValue("2026").path)

        assertTrue(byName.getValue("Reports").isDirectory)
        assertEquals("work/q4/Reports", byName.getValue("Reports").path)

        assertTrue(byName.getValue("Drafts").isDirectory)
        assertEquals("/srv/shared/Drafts", byName.getValue("Drafts").path)

        assertEquals(false, byName.getValue("summary.pdf").isDirectory)
        assertEquals("work/q4/summary.pdf", byName.getValue("summary.pdf").path)
    }

    @Test
    fun endToEnd_nestedSubfolderTraversalPreservesSlashInQuery() = runBlocking {
        val capturedLines = mutableListOf<String>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val executor = Executors.newSingleThreadExecutor()

        val serverTask = executor.submit {
            repeat(2) {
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
                    val reqLine = headerBuf.toString(StandardCharsets.UTF_8.name()).substringBefore("\r\n")
                    synchronized(capturedLines) { capturedLines.add(reqLine) }

                    val resp = if (reqLine.contains("folder=parent/child%20dir")) {
                        """{"files":[{"name":"deep.txt","isDir":false,"path":"parent/child dir/deep.txt"}]}"""
                    } else {
                        """{"files":[{"name":"child dir","isDir":true,"path":"parent/child dir"}]}"""
                    }
                    val respBytes = resp.toByteArray(StandardCharsets.UTF_8)
                    val out = socket.getOutputStream()
                    out.write(
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                            .toByteArray(StandardCharsets.UTF_8)
                    )
                    out.write(respBytes)
                    out.flush()
                }
            }
        }

        try {
            val client = CrossBoardClient()
            val baseUrl = "http://127.0.0.1:$port"

            val parentRes = client.listFiles(baseUrl, "parent")
            assertTrue("Parent list failed: ${parentRes.exceptionOrNull()}", parentRes.isSuccess)
            val subFolder = parentRes.getOrThrow().single()
            assertTrue(subFolder.isDirectory)
            assertEquals("parent/child dir", subFolder.path)

            val childRes = client.listFiles(baseUrl, subFolder.path)
            assertTrue("Child list failed: ${childRes.exceptionOrNull()}", childRes.isSuccess)
            val deepFile = childRes.getOrThrow().single()
            assertEquals(false, deepFile.isDirectory)
            assertEquals("parent/child dir/deep.txt", deepFile.path)

            assertEquals(2, capturedLines.size)
            assertTrue(capturedLines[0].startsWith("GET /listfiles?folder=parent "))
            assertTrue(
                "Expected raw slash and %20 in subfolder query, got: ${capturedLines[1]}",
                capturedLines[1].startsWith("GET /listfiles?folder=parent/child%20dir ")
            )
        } finally {
            serverSocket.close()
            serverTask.cancel(true)
            executor.shutdownNow()
        }
    }

    @Test
    fun parseFileListHtml_joinsBareSubchildFolderWithCurrentFolderAndStripsFolderEmoji() {
        val client = CrossBoardClient()
        val html = """
            <ul>
              <li><a href="#" class="file-link-dir" onclick="browseFiles('nested child')">📁 nested child/</a></li>
              <li><a href="?folder=deep">📂 deep/</a></li>
              <li><a href="/listfiles?folder=gradia-capture/already-nested">already-nested/</a></li>
            </ul>
        """.trimIndent()

        val items = client.parseFileListResponse(html, "text/html", "gradia-capture")
        assertEquals(3, items.size)

        val byName = items.associateBy { it.name }
        assertEquals("gradia-capture/nested child", byName.getValue("nested child").path)
        assertEquals("gradia-capture/deep", byName.getValue("deep").path)
        assertEquals("gradia-capture/already-nested", byName.getValue("already-nested").path)
        assertTrue(items.all { it.isDirectory })
    }

    @Test
    fun sessionPreservedOnNetworkErrorsAndCaptivePortal401_revokedOnlyOnServerJwtDenial() = runBlocking {
        val revokedReasons = mutableListOf<String>()
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        val executor = Executors.newSingleThreadExecutor()

        val serverTask = executor.submit {
            repeat(3) { idx ->
                serverSocket.accept().use { socket ->
                    val input = BufferedInputStream(socket.getInputStream())
                    var prev3 = 0
                    var prev2 = 0
                    var prev1 = 0
                    while (true) {
                        val b = input.read()
                        if (b == -1) break
                        if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                        prev3 = prev2
                        prev2 = prev1
                        prev1 = b
                    }
                    val out = socket.getOutputStream()
                    when (idx) {
                        0 -> {
                            // Router Basic Auth 401 on a different Wi-Fi network
                            val body = "<html><head><title>Router Login</title></head><body>Auth Required</body></html>"
                            val bytes = body.toByteArray(StandardCharsets.UTF_8)
                            out.write(
                                "HTTP/1.1 401 Unauthorized\r\nWWW-Authenticate: Basic realm=\"Router\"\r\nContent-Type: text/html\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(bytes)
                        }
                        1 -> {
                            // Captive portal HTML 401 without CrossBoard JWT markers
                            val body = "<!DOCTYPE html><html><head></head><body>Sign in to Wi-Fi</body></html>"
                            val bytes = body.toByteArray(StandardCharsets.UTF_8)
                            out.write(
                                "HTTP/1.1 401 Unauthorized\r\nContent-Type: text/html\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(bytes)
                        }
                        else -> {
                            // Genuine CrossBoard server JWT denial
                            val body = """{"error":"token version revoked"}"""
                            val bytes = body.toByteArray(StandardCharsets.UTF_8)
                            out.write(
                                "HTTP/1.1 401 Unauthorized\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                                    .toByteArray(StandardCharsets.UTF_8)
                            )
                            out.write(bytes)
                        }
                    }
                    out.flush()
                }
            }
        }

        try {
            val client = CrossBoardClient(
                tokenProvider = { "valid.jwt.token" },
                onUnauthorized = { reason -> revokedReasons.add(reason) }
            )
            val baseUrl = "http://127.0.0.1:$port"

            // 1. Router Basic Auth 401 -> MUST NOT revoke session
            client.checkHealth(baseUrl)
            assertEquals(0, revokedReasons.size)

            // 2. Captive portal HTML 401 -> MUST NOT revoke session
            client.checkHealth(baseUrl)
            assertEquals(0, revokedReasons.size)

            // 3. Genuine CrossBoard JSON 401 -> MUST revoke session
            client.checkHealth(baseUrl)
            assertEquals(1, revokedReasons.size)
            assertTrue(revokedReasons[0].contains("revoked", ignoreCase = true))
        } finally {
            serverSocket.close()
            serverTask.cancel(true)
            executor.shutdownNow()
        }
    }
}
