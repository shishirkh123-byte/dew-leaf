package com.example.namaz

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

data class NamazCity(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timeZoneOffsetHours: Double,
    val hanafiAsr: Boolean = true
)

data class WaqtTime(
    val name: String,
    val hour24: Int,
    val minute: Int,
    val displayTime: String,
    val compactTime: String,
    val triggerAtMillis: Long
)

data class NamazScheduleState(
    val city: NamazCity,
    val waqtList: List<WaqtTime>,
    val nextWaqt: WaqtTime,
    val remainingLabel: String
)

object NamazTimeCalculator {

    val supportedCities = listOf(
        NamazCity("Dhaka", 23.8103, 90.4125, 6.0, hanafiAsr = true),
        NamazCity("Chattogram", 22.3569, 91.7832, 6.0, hanafiAsr = true),
        NamazCity("Sylhet", 24.8949, 91.8687, 6.0, hanafiAsr = true),
        NamazCity("Makkah", 21.3891, 39.8579, 3.0, hanafiAsr = false),
        NamazCity("Kuala Lumpur", 3.1390, 101.6869, 8.0, hanafiAsr = false),
        NamazCity("London", 51.5072, -0.1276, 0.0, hanafiAsr = true),
        NamazCity("New York", 40.7128, -74.0060, -5.0, hanafiAsr = true)
    )

    fun computeSchedule(
        cityIndex: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): NamazScheduleState {
        val city = supportedCities.getOrElse(cityIndex) { supportedCities[0] }
        val tzOffsetMs = (city.timeZoneOffsetHours * 3600_000.0).toLong()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMillis + tzOffsetMs
        }

        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)

        val todayTimes = calculateDayWaqt(year, month, day, city, nowMillis)
        val upcoming = todayTimes.firstOrNull { it.triggerAtMillis > nowMillis }

        val nextWaqt = if (upcoming != null) {
            upcoming
        } else {
            val tomorrowCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
            val tomorrowFajr = calculateDayWaqt(
                tomorrowCal.get(Calendar.YEAR),
                tomorrowCal.get(Calendar.MONTH) + 1,
                tomorrowCal.get(Calendar.DAY_OF_MONTH),
                city,
                nowMillis + 24 * 3600_000L
            ).first()
            tomorrowFajr
        }

        val diffMillis = (nextWaqt.triggerAtMillis - nowMillis).coerceAtLeast(0L)
        val totalMinutes = (diffMillis / 60_000L).toInt()
        val hrs = totalMinutes / 60
        val mins = totalMinutes % 60
        val remainingLabel = if (hrs > 0) "in ${hrs}h ${mins}m" else "in ${mins}m"

        return NamazScheduleState(
            city = city,
            waqtList = todayTimes,
            nextWaqt = nextWaqt,
            remainingLabel = remainingLabel
        )
    }

    private fun calculateDayWaqt(
        year: Int,
        month: Int,
        day: Int,
        city: NamazCity,
        refDayMillis: Long
    ): List<WaqtTime> {
        val jd = julianDate(year, month, day) - city.longitude / (15.0 * 24.0)
        val fajrAngle = 18.0
        val ishaAngle = 18.0

        val dhuhrHours = midDay(jd, city.longitude, city.timeZoneOffsetHours)
        val fajrHours = sunAngleTime(jd, fajrAngle, dhuhrHours, city.latitude, isMorning = true)
        val asrHours = asrTime(jd, if (city.hanafiAsr) 2.0 else 1.0, dhuhrHours, city.latitude)
        val maghribHours = sunAngleTime(jd, 0.833, dhuhrHours, city.latitude, isMorning = false)
        val ishaHours = sunAngleTime(jd, ishaAngle, dhuhrHours, city.latitude, isMorning = false)

        val entries = listOf(
            "Fajr" to fajrHours,
            "Dhuhr" to dhuhrHours + (2.0 / 60.0), // 2 min ihtiyat
            "Asr" to asrHours,
            "Maghrib" to maghribHours + (2.0 / 60.0),
            "Isha" to ishaHours
        )

        val tzOffsetMs = (city.timeZoneOffsetHours * 3600_000.0).toLong()
        val dayStartUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = refDayMillis + tzOffsetMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis - tzOffsetMs

        return entries.map { (name, decimalHour) ->
            val wrapped = ((decimalHour % 24.0) + 24.0) % 24.0
            val totalMins = floor(wrapped * 60.0 + 0.5).toInt()
            val h = (totalMins / 60) % 24
            val m = totalMins % 60
            val triggerMillis = dayStartUtc + (h * 3600_000L) + (m * 60_000L)
            val amPm = if (h >= 12) "PM" else "AM"
            val h12 = when {
                h == 0 -> 12
                h > 12 -> h - 12
                else -> h
            }
            val compact = String.format(Locale.US, "%d:%02d", h12, m)
            WaqtTime(
                name = name,
                hour24 = h,
                minute = m,
                displayTime = "$compact $amPm",
                compactTime = compact,
                triggerAtMillis = triggerMillis
            )
        }
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * dSin(g) + 0.020 * dSin(2 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = dAtan2(dCos(e) * dSin(l), dCos(l)) / 15.0
        val eqt = q / 15.0 - fixHour(ra)
        val decl = dAsin(dSin(e) * dSin(l))
        return decl to eqt
    }

    private fun midDay(jd: Double, longitude: Double, tz: Double): Double {
        val (_, eqt) = sunPosition(jd + 0.5)
        return fixHour(12.0 - eqt) + tz - longitude / 15.0
    }

    private fun sunAngleTime(
        jd: Double,
        angle: Double,
        dhuhr: Double,
        latitude: Double,
        isMorning: Boolean
    ): Double {
        val (decl, _) = sunPosition(jd + 0.5)
        val numerator = -dSin(angle) - dSin(decl) * dSin(latitude)
        val denominator = dCos(decl) * dCos(latitude)
        val ratio = (numerator / denominator).coerceIn(-1.0, 1.0)
        val t = (1.0 / 15.0) * dAcos(ratio)
        return if (isMorning) dhuhr - t else dhuhr + t
    }

    private fun asrTime(jd: Double, factor: Double, dhuhr: Double, latitude: Double): Double {
        val (decl, _) = sunPosition(jd + 0.5)
        val angle = -dAcot(factor + dTan(kotlin.math.abs(latitude - decl)))
        return sunAngleTime(jd, angle, dhuhr, latitude, isMorning = false)
    }

    private fun dSin(d: Double) = sin(Math.toRadians(d))
    private fun dCos(d: Double) = cos(Math.toRadians(d))
    private fun dTan(d: Double) = tan(Math.toRadians(d))
    private fun dAsin(x: Double) = Math.toDegrees(asin(x))
    private fun dAcos(x: Double) = Math.toDegrees(acos(x))
    private fun dAtan2(y: Double, x: Double) = Math.toDegrees(atan2(y, x))
    private fun dAcot(x: Double) = Math.toDegrees(atan(1.0 / x))
    private fun fixAngle(a: Double) = ((a % 360.0) + 360.0) % 360.0
    private fun fixHour(a: Double) = ((a % 24.0) + 24.0) % 24.0
}
