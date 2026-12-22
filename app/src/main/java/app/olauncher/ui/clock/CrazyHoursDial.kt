package app.olauncher.ui.clock

internal object CrazyHoursDial {
    val dialNumbers = intArrayOf(8, 1, 6, 11, 4, 9, 2, 7, 12, 5, 10, 3)

    fun angleForHour(hour: Int): Float {
        val normalized = ((hour % 12) + 12) % 12
        val label = if (normalized == 0) 12 else normalized
        return dialNumbers.indexOf(label) * 30f
    }
}
