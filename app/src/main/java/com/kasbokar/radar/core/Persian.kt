package com.kasbokar.radar.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Persian digits, money formatting and Jalali (Solar Hijri) calendar — pure Kotlin, unit-tested. */
object Fa {
    private const val FA_DIGITS = "۰۱۲۳۴۵۶۷۸۹"

    fun digits(s: String): String = buildString(s.length) {
        for (c in s) append(if (c in '0'..'9') FA_DIGITS[c - '0'] else c)
    }

    fun num(n: Long): String = digits(group(n))
    fun num(n: Int): String = num(n.toLong())

    /** 12500000 -> "12٬500٬000" (Persian thousands separator). */
    fun group(n: Long): String {
        val neg = n < 0
        val s = kotlin.math.abs(n).toString()
        val out = StringBuilder()
        for ((i, c) in s.withIndex()) {
            if (i > 0 && (s.length - i) % 3 == 0) out.append('٬')
            out.append(c)
        }
        return (if (neg) "−" else "") + out
    }

    /** Converts Persian/Arabic digits to ASCII and strips separators: "۱۲٬۵۰۰" -> "12500". */
    fun normalizeDigits(s: String): String = buildString {
        for (c in s) when (c) {
            in '۰'..'۹' -> append('0' + (c - '۰'))
            in '٠'..'٩' -> append('0' + (c - '٠'))
            else -> append(c)
        }
    }

    fun parseAmount(s: String): Long? {
        val clean = normalizeDigits(s).filter { it.isDigit() }
        if (clean.isEmpty() || clean.length > 15) return null
        return clean.toLongOrNull()
    }

    fun money(amount: Long, currency: String = "تومان"): String = "${num(amount)} $currency"

    /** Compact money for cards: 12,500,000 -> "۱۲٫۵ میلیون". */
    fun moneyShort(amount: Long, currency: String = "تومان"): String {
        val a = kotlin.math.abs(amount)
        val sign = if (amount < 0) "−" else ""
        val txt = when {
            a >= 1_000_000_000L -> trim(a / 1_000_000_000.0) + " میلیارد"
            a >= 1_000_000L -> trim(a / 1_000_000.0) + " میلیون"
            a >= 10_000L -> trim(a / 1_000.0) + " هزار"
            else -> group(a)
        }
        return digits(sign + txt) + " " + currency
    }

    private fun trim(v: Double): String {
        val r = Math.round(v * 10) / 10.0
        return if (r == Math.floor(r)) r.toLong().toString() else r.toString().replace('.', '٫')
    }

    fun percent(p: Int): String = digits("$p") + "٪"
}

data class JDate(val y: Int, val m: Int, val d: Int)

object Jalali {
    val MONTHS = listOf("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند")
    private val BREAKS = intArrayOf(-61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181, 1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178)

    private data class Cal(val leap: Int, val gy: Int, val march: Int)

    private fun jalCal(jy: Int): Cal {
        val gy = jy + 621
        var leapJ = -14
        var jp = BREAKS[0]
        var jump = 0
        for (i in 1 until BREAKS.size) {
            val jm = BREAKS[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ += jump / 33 * 8 + (jump % 33) / 4
            jp = jm
        }
        var n = jy - jp
        leapJ += n / 33 * 8 + ((n % 33) + 3) / 4
        if (jump % 33 == 4 && jump - n == 4) leapJ += 1
        val leapG = gy / 4 - (gy / 100 + 1) * 3 / 4 - 150
        val march = 20 + leapJ - leapG
        if (jump - n < 6) n = n - jump + (jump + 4) / 33 * 33
        var leap = (((n + 1) % 33) - 1) % 4
        if (leap == -1) leap = 4
        return Cal(leap, gy, march)
    }

    private fun g2d(gy: Int, gm: Int, gd: Int): Int {
        var d = ((gy + (gm - 8) / 6 + 100100) * 1461) / 4 + (153 * ((gm + 9) % 12) + 2) / 5 + gd - 34840408
        d = d - ((gy + 100100 + (gm - 8) / 6) / 100 * 3) / 4 + 752
        return d
    }

    private fun d2g(jdn: Int): LocalDate {
        var j = 4 * jdn + 139361631
        j += (4 * jdn + 183187720) / 146097 * 3 / 4 * 4 - 3908
        val i = (j % 1461) / 4 * 5 + 308
        val gd = (i % 153) / 5 + 1
        val gm = ((i / 153) % 12) + 1
        val gy = j / 1461 - 100100 + (8 - gm) / 6
        return LocalDate.of(gy, gm, gd)
    }

    private fun j2d(jy: Int, jm: Int, jd: Int): Int {
        val r = jalCal(jy)
        return g2d(r.gy, 3, r.march) + (jm - 1) * 31 - jm / 7 * (jm - 7) + jd - 1
    }

    private fun d2j(jdn: Int): JDate {
        val gy = d2g(jdn).year
        var jy = gy - 621
        val r = jalCal(jy)
        val jdn1f = g2d(gy, 3, r.march)
        var k = jdn - jdn1f
        if (k >= 0) {
            if (k <= 185) return JDate(jy, 1 + k / 31, k % 31 + 1)
            k -= 186
        } else {
            jy -= 1
            k += 179
            if (r.leap == 1) k += 1
        }
        return JDate(jy, 7 + k / 30, k % 30 + 1)
    }

    fun fromGregorian(date: LocalDate): JDate = d2j(g2d(date.year, date.monthValue, date.dayOfMonth))
    fun toGregorian(j: JDate): LocalDate = d2g(j2d(j.y, j.m, j.d))
    fun isLeap(jy: Int): Boolean = jalCal(jy).leap == 0
    fun monthLength(jy: Int, jm: Int): Int = when {
        jm <= 6 -> 31
        jm <= 11 -> 30
        isLeap(jy) -> 30
        else -> 29
    }

    fun weekdayName(d: DayOfWeek): String = when (d) {
        DayOfWeek.SATURDAY -> "شنبه"
        DayOfWeek.SUNDAY -> "یکشنبه"
        DayOfWeek.MONDAY -> "دوشنبه"
        DayOfWeek.TUESDAY -> "سه‌شنبه"
        DayOfWeek.WEDNESDAY -> "چهارشنبه"
        DayOfWeek.THURSDAY -> "پنجشنبه"
        DayOfWeek.FRIDAY -> "جمعه"
    }

    /** "یکشنبه ۸ آذر ۱۴۰۵" */
    fun longDate(date: LocalDate): String {
        val j = fromGregorian(date)
        return "${weekdayName(date.dayOfWeek)} ${Fa.num(j.d)} ${MONTHS[j.m - 1]} ${Fa.digits(j.y.toString())}"
    }

    /** "۸ آذر" or with year "۸ آذر ۱۴۰۵" */
    fun shortDate(date: LocalDate, withYear: Boolean = false): String {
        val j = fromGregorian(date)
        return "${Fa.num(j.d)} ${MONTHS[j.m - 1]}" + if (withYear) " ${Fa.digits(j.y.toString())}" else ""
    }

    fun monthTitle(date: LocalDate): String {
        val j = fromGregorian(date)
        return "${MONTHS[j.m - 1]} ${Fa.digits(j.y.toString())}"
    }
}

/** Time helpers working with epoch millis in the device zone. */
object Time {
    var zone: ZoneId = ZoneId.systemDefault()

    fun date(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    fun dateTime(ms: Long): LocalDateTime = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime()
    fun startOfDay(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun endOfDay(d: LocalDate): Long = startOfDay(d.plusDays(1)) - 1
    fun ms(dt: LocalDateTime): Long = dt.atZone(zone).toInstant().toEpochMilli()
    fun daysBetween(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

    /** Start of the Persian week (Saturday). */
    fun weekStart(d: LocalDate): LocalDate {
        val shift = (d.dayOfWeek.value - DayOfWeek.SATURDAY.value + 7) % 7
        return d.minusDays(shift.toLong())
    }

    fun clock(ms: Long): String {
        val t = dateTime(ms)
        return Fa.digits("%02d:%02d".format(t.hour, t.minute))
    }

    /** Relative Persian label for a due date. */
    fun relative(ms: Long, today: LocalDate): String {
        val d = date(ms)
        return when (val diff = daysBetween(today, d)) {
            0L -> "امروز"
            1L -> "فردا"
            2L -> "پس‌فردا"
            -1L -> "دیروز"
            in 3L..6L -> Jalali.weekdayName(d.dayOfWeek)
            else -> if (diff < 0) "${Fa.num(-diff)} روز پیش" else Jalali.shortDate(d)
        }
    }
}
