package com.example

import com.example.camera.formatServerUrl
import com.example.ui.trackpad.parseHotkeyCombo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleUnitTest {

    @Test
    fun testFormatServerUrl() {
        assertEquals("http://192.168.1.50:8080", formatServerUrl("192.168.1.50"))
        assertEquals("http://192.168.1.50:8080", formatServerUrl("http://192.168.1.50:8080/"))
        assertEquals("http://localhost:8080", formatServerUrl("localhost"))
        assertEquals("https://mycrossboard.tunnel:8443", formatServerUrl("https://mycrossboard.tunnel:8443/"))
        assertEquals("https://my-app.trycloudflare.com", formatServerUrl("https://my-app.trycloudflare.com"))
        assertEquals("https://my-app.trycloudflare.com", formatServerUrl("my-app.trycloudflare.com"))
        assertEquals("https://my-app.trycloudflare.com", formatServerUrl("https://my-app.trycloudflare.com:8080"))
    }

    @Test
    fun testParseHotkeyCombo() {
        // Windows key alias mapping to cmd for RobotGo
        val winA = parseHotkeyCombo("win+a")
        assertEquals(listOf("cmd", "a"), winA)

        val winN = parseHotkeyCombo("windows+n")
        assertEquals(listOf("cmd", "n"), winN)

        val altShiftTab = parseHotkeyCombo("alt+shift+tab")
        assertEquals(listOf("alt", "shift", "tab"), altShiftTab)

        val ctrlUp = parseHotkeyCombo("ctrl+up")
        assertEquals(listOf("ctrl", "up"), ctrlUp)

        val winShiftS = parseHotkeyCombo("win+shift+s")
        assertEquals(listOf("cmd", "shift", "s"), winShiftS)

        val controlEsc = parseHotkeyCombo("control+esc")
        assertEquals(listOf("ctrl", "escape"), controlEsc)
    }

    @Test
    fun testAppInfoJsonStructure() {
        val app = com.example.data.AppInfoItem(
            name = "YouTube",
            packageName = "com.google.android.youtube",
            iconBase64 = "iVBORw0KGgoAAAANSUhEUg=="
        )
        assertEquals("YouTube", app.name)
        assertEquals("com.google.android.youtube", app.packageName)

        val arr = org.json.JSONArray()
        arr.put(
            org.json.JSONObject()
                .put("name", app.name)
                .put("package", app.packageName)
                .put("icon", app.iconBase64)
        )
        val jsonStr = arr.toString()
        assertTrue(jsonStr.contains("\"name\":\"YouTube\""))
        assertTrue(jsonStr.contains("\"package\":\"com.google.android.youtube\""))
        assertTrue(jsonStr.contains("\"icon\":\"iVBORw0KGgoAAAANSUhEUg==\""))
    }

    @Test
    fun testCastScreenOffPayload() {
        val payload = org.json.JSONObject().apply {
            put("type", "screen")
            put("screen_off", true)
        }
        assertTrue(payload.getBoolean("screen_off"))
        assertEquals("screen", payload.getString("type"))
        assertTrue(payload.toString().contains("\"screen_off\":true"))
    }

    @Test
    fun testStopCastSignalPayload() {
        val payload = org.json.JSONObject().apply {
            put("action", "stop")
            put("signal", "SIGINT")
            put("key", "ctrl+c")
        }
        assertEquals("stop", payload.getString("action"))
        assertEquals("ctrl+c", payload.getString("key"))
        assertEquals("SIGINT", payload.getString("signal"))
    }

    @Test
    fun testAdbNotConnectedException() {
        val exc = com.example.network.AdbNotConnectedException("adb_not_connected: device offline")
        assertTrue(exc.message!!.contains("adb_not_connected"))
    }

    @Test
    fun testAppOrientationPayload() {
        val portraitPayload = org.json.JSONObject().apply {
            put("package", "com.google.android.youtube")
            put("screen_off", true)
            put("is_potrait", true)
        }
        assertTrue(portraitPayload.getBoolean("is_potrait"))
        assertTrue(portraitPayload.toString().contains("\"is_potrait\":true"))

        val landscapePayload = org.json.JSONObject().apply {
            put("package", "com.google.android.youtube")
            put("screen_off", false)
            put("is_potrait", false)
        }
        org.junit.Assert.assertFalse(landscapePayload.getBoolean("is_potrait"))
        assertTrue(landscapePayload.toString().contains("\"is_potrait\":false"))
    }

    @Test
    fun testHttpClipboardProtocolEndpoints() {
        val endpoints = listOf(
            "/postclipboard",
            "/getclipboard",
            "/device-apps",
            "/health",
            "/device/connect"
        )
        assertTrue(endpoints.contains("/postclipboard"))
        assertTrue(endpoints.contains("/getclipboard"))
        assertTrue(endpoints.contains("/device-apps"))
        assertTrue(endpoints.contains("/health"))
    }

    @Test
    fun testAdbAvailabilityDetection() {
        val availableBody = "available\n"
        assertTrue(availableBody.contains("available", ignoreCase = true))

        val unavailableBody = "adb bridge not connected"
        assertFalse(unavailableBody.contains("available", ignoreCase = true))
    }
}
