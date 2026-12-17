package app.didar

import app.didar.ui.Persian
import org.junit.Assert.assertEquals
import org.junit.Test

class PersianTest {
    @Test
    fun digits() {
        assertEquals("۰۱۲۳۴۵۶۷۸۹", Persian.digits("0123456789"))
        assertEquals("۰۵:۰۷", Persian.duration(307))
        assertEquals("۱:۰۱:۰۱", Persian.duration(3661))
    }

    @Test
    fun jalali() {
        assertEquals(Triple(1403, 1, 1), Persian.toJalali(2024, 3, 20))
        assertEquals(Triple(1405, 9, 26), Persian.toJalali(2026, 12, 17))
        assertEquals(Triple(1379, 10, 11), Persian.toJalali(2000, 12, 31))
    }
}
