package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("CrossBoard", appName)
    }

    @Test
    fun `preferences manager persists server url and gestures`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesManager(context)

        prefs.serverUrl = "http://192.168.1.150:8080"
        assertEquals("http://192.168.1.150:8080", prefs.serverUrl)

        val gestures = prefs.getGestures()
        assertNotNull(gestures)
        assertEquals("alt+tab", gestures["3-right"])

        prefs.saveGesture("3-right", "win+tab")
        assertEquals("win+tab", prefs.getGestures()["3-right"])
    }
}
