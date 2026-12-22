package app.olauncher.ui.clock

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CrazyHoursDialTest {
    @Test
    fun `dial uses the Crazy Hours numeral order`() {
        assertArrayEquals(
            intArrayOf(8, 1, 6, 11, 4, 9, 2, 7, 12, 5, 10, 3),
            CrazyHoursDial.dialNumbers,
        )
    }

    @Test
    fun `hour hand jumps 150 degrees clockwise every hour`() {
        for (hour in 1..12) {
            val next = if (hour == 12) 1 else hour + 1
            val delta = (
                CrazyHoursDial.angleForHour(next) - CrazyHoursDial.angleForHour(hour) + 360f
            ) % 360f
            assertEquals(150f, delta, 0.001f)
        }
    }

    @Test
    fun `every hour points at its scrambled numeral`() {
        for (position in CrazyHoursDial.dialNumbers.indices) {
            val label = CrazyHoursDial.dialNumbers[position]
            assertEquals(
                position * 30f,
                CrazyHoursDial.angleForHour(label),
                0f,
            )
        }
    }

    @Test
    fun `midnight uses twelve at the eight o'clock position`() {
        assertEquals(240f, CrazyHoursDial.angleForHour(0), 0f)
        assertEquals(240f, CrazyHoursDial.angleForHour(12), 0f)
    }
}
