package com.example.wpalarm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.ZonedDateTime

/** days: 0 = Пн ... 6 = Вс. Пустое множество = один раз. */
data class Alarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val name: String = "",
    val days: Set<Int> = emptySet(),
    val enabled: Boolean = true,
    val sound: String = "",   // пусто = мелодия по умолчанию
    val snooze: Int = 10      // минуты, 0 = выкл.
)

fun Alarm.nextTrigger(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime {
    val base = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    if (days.isEmpty()) return if (base.isAfter(now)) base else base.plusDays(1)
    for (i in 0..7L) {
        val c = base.plusDays(i)
        if (c.isAfter(now) && (c.dayOfWeek.value - 1) in days) return c
    }
    return base.plusDays(7)
}

fun Alarm.untilText(): String {
    val min = Duration.between(ZonedDateTime.now(), nextTrigger()).toMinutes() + 1
    val d = min / 1440; val h = (min % 1440) / 60; val m = min % 60
    val parts = buildList {
        if (d > 0) add("$d д")
        if (h > 0) add("$h ч")
        if (m > 0 || isEmpty()) add("$m мин")
    }
    return "Сигнал через " + parts.joinToString(" ")
}

object Store {
    private fun sp(c: Context) = c.getSharedPreferences("wp", Context.MODE_PRIVATE)

    fun alarms(c: Context): MutableList<Alarm> {
        val arr = JSONArray(sp(c).getString("alarms", "[]"))
        return MutableList(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val d = o.getJSONArray("d")
            Alarm(
                o.getInt("id"), o.getInt("h"), o.getInt("m"), o.getString("n"),
                (0 until d.length()).map { d.getInt(it) }.toSet(),
                o.getBoolean("e"), o.getString("s"), o.getInt("z")
            )
        }
    }

    fun saveAlarms(c: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject().put("id", a.id).put("h", a.hour).put("m", a.minute).put("n", a.name)
                    .put("d", JSONArray(a.days.toList())).put("e", a.enabled)
                    .put("s", a.sound).put("z", a.snooze)
            )
        }
        sp(c).edit().putString("alarms", arr.toString()).apply()
    }

    fun zones(c: Context): List<String> =
        (sp(c).getString("zones", null) ?: "Europe/Moscow,America/New_York,Asia/Tokyo").split(",").filter { it.isNotBlank() }

    fun saveZones(c: Context, z: List<String>) = sp(c).edit().putString("zones", z.joinToString(",")).apply()
    fun accent(c: Context) = sp(c).getInt("accent", 0)
    fun saveAccent(c: Context, i: Int) = sp(c).edit().putInt("accent", i).apply()
    fun fullScreen(c: Context) = sp(c).getBoolean("full", true)
    fun saveFullScreen(c: Context, v: Boolean) = sp(c).edit().putBoolean("full", v).apply()
    fun is24(c: Context) = sp(c).getBoolean("is24", true)
    fun save24(c: Context, v: Boolean) = sp(c).edit().putBoolean("is24", v).apply()
    fun isDark(c: Context) = sp(c).getBoolean("dark", true)
    fun saveDark(c: Context, v: Boolean) = sp(c).edit().putBoolean("dark", v).apply()
    fun timerEnd(c: Context) = sp(c).getLong("timerEnd", 0L)
    fun saveTimerEnd(c: Context, t: Long) = sp(c).edit().putLong("timerEnd", t).apply()
}
