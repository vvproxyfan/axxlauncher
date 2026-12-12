package app.olauncher.data

import android.view.Gravity

enum class HomeStyle(val key: String, val label: String) {
    CLASSIC("classic", "Classic"),
    ZEN("zen", "Zen"),
    ESSENTIAL("essential", "Essential"),
    HUD("hud", "HUD"),
    SOMETHING("something", "Something"),
    CODED("coded", "Coded");

    fun apply(prefs: Prefs) {
        prefs.lateGravity = true
        prefs.lateQuote = LateQuotes.AUTO
        prefs.showStatusBar = false

        when (this) {
            CLASSIC -> {
                prefs.clockStyle = ClockStyle.DIGITAL.value
                prefs.clockFont = "grotesk"
                prefs.clockScale = 1.0f
                prefs.clockAccent = "auto"
                prefs.showSeconds = false
                prefs.dateTimeVisibility = Constants.DateTime.ON
                prefs.homeAppsNum = 8
                prefs.homeAlignment = Gravity.START
                prefs.homeBottomAlignment = false
            }

            ZEN -> {
                prefs.clockStyle = ClockStyle.ANALOG.value
                prefs.clockFont = "serif"
                prefs.clockScale = 0.95f
                prefs.clockAccent = "mint"
                prefs.showSeconds = false
                prefs.dateTimeVisibility = Constants.DateTime.DATE_ONLY
                prefs.homeAppsNum = 4
                prefs.homeAlignment = Gravity.CENTER
                prefs.homeBottomAlignment = true
            }

            ESSENTIAL -> {
                prefs.clockStyle = ClockStyle.DIGITAL.value
                prefs.clockFont = "grotesk"
                prefs.clockScale = 1.0f
                prefs.clockAccent = "ice"
                prefs.showSeconds = false
                prefs.dateTimeVisibility = Constants.DateTime.ON
                prefs.homeAppsNum = 6
                prefs.homeAlignment = Gravity.START
                prefs.homeBottomAlignment = false
            }

            HUD -> {
                prefs.clockStyle = ClockStyle.SPINNING.value
                prefs.clockFont = "mono"
                prefs.clockScale = 1.0f
                prefs.clockAccent = "mint"
                prefs.showSeconds = true
                prefs.dateTimeVisibility = Constants.DateTime.ON
                prefs.homeAppsNum = 8
                prefs.homeAlignment = Gravity.START
                prefs.homeBottomAlignment = false
            }

            SOMETHING -> {
                prefs.clockStyle = ClockStyle.LATE.value
                prefs.clockFont = "grotesk"
                prefs.clockScale = 1.0f
                prefs.clockAccent = "auto"
                prefs.showSeconds = false
                prefs.dateTimeVisibility = Constants.DateTime.ON
                prefs.homeAppsNum = 4
                prefs.homeAlignment = Gravity.START
                prefs.homeBottomAlignment = false
            }

            CODED -> {
                prefs.clockStyle = ClockStyle.DIGITAL.value
                prefs.clockFont = "grotesk"
                prefs.clockScale = 1.0f
                prefs.clockAccent = "auto"
                prefs.showSeconds = false
                prefs.dateTimeVisibility = Constants.DateTime.OFF
                prefs.homeAppsNum = 4
                prefs.homeAlignment = Gravity.START
                prefs.homeBottomAlignment = false
            }
        }
    }

    companion object {
        fun from(key: String): HomeStyle = entries.firstOrNull { it.key == key } ?: SOMETHING
    }
}
