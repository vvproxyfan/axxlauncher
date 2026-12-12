package app.olauncher.ui.coded

import android.content.Context
import android.content.Intent
import android.icu.text.Collator
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.annotation.Keep
import app.olauncher.BuildConfig
import app.olauncher.R
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.isDarkThemeOn
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Keep
class CodedHomeBridge(
    private val context: Context,
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        fun openApps()
        fun openSettings()
        fun lock()
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val dataPrefs = context.getSharedPreferences("coded_home_data", Context.MODE_PRIVATE)

    @Volatile
    private var cachedApps: String? = null
    @Volatile
    private var cachedAppsAt = 0L

    @JavascriptInterface
    fun state(): String {
        val now = Date()
        val battery = batteryState()
        return JSONObject().apply {
            put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(now))
            put("time12", SimpleDateFormat("h:mm", Locale.getDefault()).format(now))
            put("seconds", SimpleDateFormat("ss", Locale.getDefault()).format(now))
            put("date", SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now))
            put("dateLong", SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now))
            put("epoch", now.time)
            put("battery", battery.first)
            put("charging", battery.second)
            put("accent", colorHex(R.attr.primaryColor))
            put("accentSoft", colorHex(R.attr.primaryColorTrans50))
            put("background", colorHex(android.R.attr.colorBackground))
            put("dark", context.isDarkThemeOn())
            put("width", context.resources.displayMetrics.widthPixels)
            put("height", context.resources.displayMetrics.heightPixels)
            put("density", context.resources.displayMetrics.density.toDouble())
            put("version", BuildConfig.VERSION_NAME)
        }.toString()
    }

    @JavascriptInterface
    fun apps(): String {
        val now = SystemClock.elapsedRealtime()
        cachedApps?.let {
            if (now - cachedAppsAt < 30_000L) return it
        }

        val pm = context.packageManager
        val collator = Collator.getInstance(Locale.getDefault())
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { it.activityInfo?.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != context.packageName }
            .map {
                JSONObject().apply {
                    put("label", pm.getApplicationLabel(it).toString())
                    put("package", it.packageName)
                }
            }
            .sortedWith(Comparator { first, second ->
                collator.compare(first.optString("label"), second.optString("label"))
            })

        val result = JSONArray(apps).toString()
        cachedApps = result
        cachedAppsAt = now
        return result
    }

    @JavascriptInterface
    fun launchApp(packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        mainHandler.post {
            runCatching { context.startActivity(intent) }
        }
        return true
    }

    @JavascriptInterface
    fun openApps() {
        mainHandler.post { callbacks.openApps() }
    }

    @JavascriptInterface
    fun openSettings() {
        mainHandler.post { callbacks.openSettings() }
    }

    @JavascriptInterface
    fun lock() {
        mainHandler.post { callbacks.lock() }
    }

    @JavascriptInterface
    fun toast(message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun openUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (uri.scheme != "http" && uri.scheme != "https") return false
        mainHandler.post {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            }
        }
        return true
    }

    @JavascriptInterface
    fun dataGet(key: String): String? = dataPrefs.getString(key, null)

    @JavascriptInterface
    fun dataSet(key: String, value: String) {
        dataPrefs.edit().putString(key, value).apply()
    }

    @JavascriptInterface
    fun version(): String = BuildConfig.VERSION_NAME

    private fun batteryState(): Pair<Int, Boolean> {
        return try {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            level to manager.isCharging
        } catch (e: Exception) {
            0 to false
        }
    }

    private fun colorHex(attr: Int): String {
        val color = context.getColorFromAttr(attr)
        return String.format("#%06X", 0xFFFFFF and color)
    }
}
