package com.magicube.app

import java.time.Instant
import java.time.Year
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.zone.ZoneOffsetTransitionRule
import kotlin.math.abs

/** Telefonun saat dilimini küpün anladığı POSIX TZ biçimine çevirir (ör. "CET-1CEST,M3.5.0,M10.5.0/3"). */
object TimeZones {
    private fun name(o: ZoneOffset): String {
        val s = o.totalSeconds
        val h = abs(s) / 3600; val m = abs(s) % 3600 / 60
        return "<" + (if (s < 0) "-" else "+") + "%02d".format(h) + (if (m != 0) "%02d".format(m) else "") + ">"
    }

    // POSIX'te işaret terstir: UTC+3 -> "-3"
    private fun offset(o: ZoneOffset): String {
        val s = -o.totalSeconds
        val h = abs(s) / 3600; val m = abs(s) % 3600 / 60
        return (if (s < 0) "-" else "") + h + (if (m != 0) ":%02d".format(m) else "")
    }

    private fun rule(r: ZoneOffsetTransitionRule, year: Int): String {
        val monthLen = r.month.length(Year.isLeap(year.toLong()))
        val dom = r.dayOfMonthIndicator
        val week = when {
            dom < 0 || dom + 6 >= monthLen -> 5
            else -> (dom - 1) / 7 + 1
        }
        val dow = (r.dayOfWeek?.value ?: 7) % 7   // Pazar = 0
        val t = r.createTransition(year).dateTimeBefore.toLocalTime()
        val time = if (t.minute != 0) "${t.hour}:%02d".format(t.minute) else "${t.hour}"
        return "M${r.month.value}.$week.$dow/$time"
    }

    fun phonePosix(zone: ZoneId = ZoneId.systemDefault()): String {
        val rules = zone.rules
        val now = Instant.now()
        val std = rules.getStandardOffset(now)
        val tr = rules.transitionRules
        if (tr.size == 2) {
            val start = tr.firstOrNull { it.offsetAfter.totalSeconds > it.offsetBefore.totalSeconds }
            val end = tr.firstOrNull { it.offsetAfter.totalSeconds < it.offsetBefore.totalSeconds }
            if (start != null && end != null && start.dayOfWeek != null && end.dayOfWeek != null) {
                val y = Year.now().value
                val dst = start.offsetAfter
                return name(std) + offset(std) + name(dst) + "," + rule(start, y) + "," + rule(end, y)
            }
        }
        // yaz saati kuralı yoksa (veya çözülemezse) şu anki farkı kullan
        val cur = rules.getOffset(now)
        return name(cur) + offset(cur)
    }
}
