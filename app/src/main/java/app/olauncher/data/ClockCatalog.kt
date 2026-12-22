package app.olauncher.data

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.ColorInt
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import app.olauncher.R

enum class ClockStyle(val value: Int) {
    DIGITAL(0),
    ANALOG(1),
    SPINNING(2),
    LATE(3),
    CASINO(4),
    ROUND(5),
    RAIL(6),
    ROMAN(7),
    ASTRAL(8),
    VFD(9),
    MAGIC(10),
    ECLIPSE(11),
    WRIST(12),
    CUSHION(13),
    FANGS(14),
    CRAZY_HOURS(15);

    companion object {
        fun from(value: Int): ClockStyle = entries.firstOrNull { it.value == value } ?: DIGITAL
    }
}

data class ClockFont(
    val key: String,
    val label: String,
    @FontRes val fontRes: Int?,
)

object ClockFonts {

    val all = listOf(
        ClockFont("default", "Default", null),
        ClockFont("grotesk", "Space Grotesk", R.font.space_grotesk),
        ClockFont("serif", "DM Serif", R.font.dm_serif_display),
        ClockFont("mono", "Space Mono", R.font.space_mono),
        ClockFont("bebas", "Bebas Neue", R.font.bebas_neue),
        ClockFont("fraunces", "Fraunces", R.font.fraunces),
    )

    fun find(key: String): ClockFont = all.firstOrNull { it.key == key } ?: all.first()

    fun typeface(context: Context, key: String, bold: Boolean): Typeface {
        val option = find(key)
        val base = if (option.fontRes != null) {
            ResourcesCompat.getFont(context, option.fontRes) ?: Typeface.DEFAULT
        } else {
            Typeface.create(if (bold) "sans-serif" else "sans-serif-light", Typeface.NORMAL)
        }
        return if (bold && option.fontRes != null) Typeface.create(base, Typeface.BOLD) else base
    }
}

data class ClockAccent(
    val key: String,
    val label: String,
    @ColorInt val color: Int?,
)

object ClockAccents {

    val all = listOf(
        ClockAccent("auto", "Auto", null),
        ClockAccent("ice", "Ice", 0xFFF4F6FB.toInt()),
        ClockAccent("lavender", "Lavender", 0xFFC4B5FD.toInt()),
        ClockAccent("mint", "Mint", 0xFF6EE7B7.toInt()),
        ClockAccent("peach", "Peach", 0xFFFDBA74.toInt()),
        ClockAccent("rose", "Rose", 0xFFFDA4AF.toInt()),
    )

    fun find(key: String): ClockAccent = all.firstOrNull { it.key == key } ?: all.first()
}

object LateQuotes {

    const val AUTO = ""

    val rotation = listOf(
        "who cares, i'm already late",
        "meh, already late",
        "late is a personality",
        "time is a scam",
        "the clock is lying",
        "running on vibes",
        "arriving is optional",
        "already late, still cute",
        "minutes are a suggestion",
        "i'll be there when i'm there",
    )

    val presets = listOf(
        AUTO to "Auto (cycle)",
        "who cares, i'm already late" to "Who cares, I'm already late",
        "meh, already late" to "Meh, already late",
        "time is a scam" to "Time is a scam",
    )
}
