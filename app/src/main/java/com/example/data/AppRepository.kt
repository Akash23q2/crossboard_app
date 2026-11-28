package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Build
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Data class representing an installed application for UI and Cast payloads.
 */
data class AppInfoItem(
    val name: String,
    val packageName: String,
    val iconBase64: String
) {
    /**
     * Decodes the base64 WebP icon into an Android Bitmap for UI display.
     */
    fun decodeBitmap(): Bitmap? {
        if (iconBase64.isBlank()) return null
        return try {
            val bytes = Base64.decode(iconBase64, Base64.NO_WRAP)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Lists launcher-visible apps and caches their icons.
 * Output JSON is the exact shape the Go server expects:
 *   [{"name": "...", "package": "...", "icon": "<base64 webp>"}]
 *
 * Call from a background thread (Dispatchers.IO); first run renders icons,
 * later runs are mostly cache hits.
 */
class AppRepository(private val ctx: Context) {

    private val pm: PackageManager = ctx.packageManager
    private val iconDir = File(ctx.cacheDir, "app_icons").apply { mkdirs() }

    // package -> (lastUpdateTime, base64 icon). Survives until process death;
    // the disk cache covers the rest.
    private val memory = HashMap<String, Pair<Long, String>>()

    /**
     * Returns the launchable apps list as a JSON string for POST /cast/apps-info.
     */
    fun listJson(withIcons: Boolean = true): String {
        val arr = JSONArray()
        for (app in launchableApps()) {
            val icon = if (withIcons) iconFor(app.pkg, app.ri) else ""
            arr.put(
                JSONObject()
                    .put("name", app.name)
                    .put("package", app.pkg)
                    .put("icon", icon)
            )
        }
        return arr.toString()
    }

    /**
     * Returns the launchable apps as structured AppInfoItem objects for Compose UI.
     */
    fun listApps(withIcons: Boolean = true): List<AppInfoItem> {
        val apps = launchableApps()
        return apps.map { app ->
            val icon = if (withIcons) iconFor(app.pkg, app.ri) else ""
            AppInfoItem(
                name = app.name,
                packageName = app.pkg,
                iconBase64 = icon
            )
        }
    }

    /** Call from a PACKAGE_REMOVED receiver so stale icon files don't pile up. */
    fun forget(pkg: String) {
        memory.remove(pkg)
        iconDir.listFiles { f -> f.name.startsWith("${pkg}_") }?.forEach { it.delete() }
    }

    private class App(val name: String, val pkg: String, val ri: ResolveInfo)

    private fun launchableApps(): List<App> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val infos: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        return infos
            .distinctBy { it.activityInfo.packageName } // some apps expose several launcher activities
            .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName, it) }
            .sortedBy { it.name.lowercase() }
    }

    private fun lastUpdate(pkg: String): Long = try {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0)).lastUpdateTime
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0).lastUpdateTime
        }
    } catch (e: Exception) {
        0L
    }

    /**
     * Gets or caches the Base64 WebP icon for any given package name.
     * Useful for notifications and background pushes.
     */
    fun getIconBase64ForPackage(pkg: String): String {
        val stamp = lastUpdate(pkg)
        memory[pkg]?.let { (s, b64) -> if (s == stamp) return b64 }

        val file = File(iconDir, "${pkg}_$stamp.b64")
        if (file.exists()) {
            val b64 = file.readText()
            memory[pkg] = stamp to b64
            return b64
        }

        return try {
            val appInfo = pm.getApplicationInfo(pkg, 0)
            val d = pm.getApplicationIcon(appInfo)
            val b64 = renderDrawable(d) ?: ""
            if (b64.isNotEmpty()) {
                iconDir.listFiles { f -> f.name.startsWith("${pkg}_") }?.forEach { it.delete() }
                file.writeText(b64)
                memory[pkg] = stamp to b64
            }
            b64
        } catch (e: Exception) {
            ""
        }
    }

    private fun iconFor(pkg: String, ri: ResolveInfo): String {
        val stamp = lastUpdate(pkg)

        memory[pkg]?.let { (s, b64) -> if (s == stamp) return b64 }

        val file = File(iconDir, "${pkg}_$stamp.b64")
        if (file.exists()) {
            val b64 = file.readText()
            memory[pkg] = stamp to b64
            return b64
        }

        val d = ri.loadIcon(pm) ?: return ""
        val b64 = renderDrawable(d) ?: return ""
        // drop older renders of this package (app was updated), then save the new one
        iconDir.listFiles { f -> f.name.startsWith("${pkg}_") }?.forEach { it.delete() }
        file.writeText(b64)
        memory[pkg] = stamp to b64
        return b64
    }

    private fun renderDrawable(d: android.graphics.drawable.Drawable): String? {
        var bmp: Bitmap? = null
        return try {
            bmp = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, ICON_SIZE, ICON_SIZE) // adaptive icons draw fine this way
            d.draw(Canvas(bmp))

            val fmt = if (Build.VERSION.SDK_INT >= 30) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            val out = ByteArrayOutputStream()
            bmp.compress(fmt, ICON_QUALITY, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Throwable) {
            null // one bad icon must not break the list
        } finally {
            bmp?.recycle()
        }
    }

    private companion object {
        const val ICON_SIZE = 96
        const val ICON_QUALITY = 80
    }
}
