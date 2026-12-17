package app.didar.ui

import java.util.Calendar
import java.util.Locale

/** Persian (Eastern Arabic-Indic) digits and Jalali (Solar Hijri) dates. */
object Persian {
    private const val DIGITS = "۰۱۲۳۴۵۶۷۸۹"

    fun digits(s: String): String = buildString(s.length) {
        for (ch in s) append(if (ch in '0'..'9') DIGITS[ch - '0'] else ch)
    }

    fun digits(n: Number): String = digits(n.toString())

    fun duration(totalSec: Long): String {
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        val txt = if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
        return digits(txt)
    }

    val MONTHS = listOf(
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند",
    )

    /** Gregorian → Jalali. Returns (year, month 1..12, day). */
    fun toJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1]
        var jy = -1595 + 33 * (days / 12053)
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm = if (days < 186) 1 + days / 31 else 7 + (days - 186) / 30
        val jd = 1 + if (days < 186) days % 31 else (days - 186) % 30
        return Triple(jy, jm, jd)
    }

    fun time(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return digits(String.format(Locale.ROOT, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
    }

    /** "امروز، ۱۴:۰۵" / "دیروز، …" / "۲۶ آذر ۱۴۰۵، …" */
    fun dateTime(ms: Long, today: String, yesterday: String, now: Long = System.currentTimeMillis()): String =
        "${day(ms, today, yesterday, now)}، ${time(ms)}"

    /** "امروز" / "دیروز" / "۲۶ آذر" / "۲۶ آذر ۱۴۰۴" — the day part of [dateTime]. */
    fun day(ms: Long, today: String, yesterday: String, now: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val n = Calendar.getInstance().apply { timeInMillis = now }
        val sameDay = { a: Calendar, b: Calendar -> a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) }
        val y = (n.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val day = when {
            sameDay(c, n) -> today
            sameDay(c, y) -> yesterday
            else -> {
                val (jy, jm, jd) = toJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
                val (ny, _, _) = toJalali(n.get(Calendar.YEAR), n.get(Calendar.MONTH) + 1, n.get(Calendar.DAY_OF_MONTH))
                digits("$jd") + " " + MONTHS[jm - 1] + if (jy != ny) " " + digits("$jy") else ""
            }
        }
        return day
    }
}
