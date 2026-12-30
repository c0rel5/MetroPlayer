package com.metroplayer.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** «Итоги года»: всё считается из журнала прослушиваний на телефоне. */
class YearRecap(
    val year: Int,
    val listenMs: Long,
    val plays: Int,
    val tracks: Int,
    val artists: Int,
    val activeDays: Int,
    val longestStreak: Int,
    /** 1..12 или 0, если времени прослушивания нет. */
    val bestMonth: Int,
    /** 0 — ночь, 1 — утро, 2 — день, 3 — вечер; -1 — нет данных. */
    val dayPart: Int,
    val recordDay: LocalDate?,
    val recordDayMs: Long,
    val topTracks: List<Pair<Long, Int>>,
    val topArtists: List<Pair<String, Int>>
) {
    val isEmpty: Boolean get() = plays == 0

    companion object {
        /** В январе показываем итоги прошедшего года, в остальное время — текущего. */
        fun defaultYear(): Int {
            val d = LocalDate.now()
            return if (d.monthValue == 1) d.year - 1 else d.year
        }

        /** Треки, которых уже нет на устройстве ([artistOf] вернул null), в топ не попадают. */
        fun build(log: PlayLog, year: Int, artistOf: (Long) -> String?): YearRecap {
            val zone = ZoneId.systemDefault()
            fun at(t: Long) = Instant.ofEpochMilli(t).atZone(zone)
            val plays = log.plays.filter { at(it.time).year == year }
            val listens = log.listens.filter { at(it.time).year == year }

            val byDay = HashMap<LocalDate, Long>()
            val byMonth = LongArray(12)
            val byPart = LongArray(4)
            listens.forEach {
                val z = at(it.time)
                val day = z.toLocalDate()
                byDay[day] = (byDay[day] ?: 0L) + it.ms
                byMonth[z.monthValue - 1] += it.ms
                byPart[when (z.hour) { in 5..11 -> 1; in 12..16 -> 2; in 17..22 -> 3; else -> 0 }] += it.ms
            }

            val days = (byDay.keys + plays.map { at(it.time).toLocalDate() }).map { it.toEpochDay() }.sorted()
            var best = 0
            var run = 0
            var prev = Long.MIN_VALUE
            days.distinct().forEach {
                run = if (it == prev + 1) run + 1 else 1
                prev = it
                best = maxOf(best, run)
            }

            val artistCount = HashMap<String, Int>()
            plays.forEach { p -> artistOf(p.id)?.let { artistCount[it] = (artistCount[it] ?: 0) + 1 } }
            val trackCount = plays.groupingBy { it.id }.eachCount()
            val record = byDay.entries.maxByOrNull { it.value }

            return YearRecap(
                year = year,
                listenMs = listens.sumOf { it.ms },
                plays = plays.size,
                tracks = trackCount.size,
                artists = artistCount.size,
                activeDays = days.distinct().size,
                longestStreak = best,
                bestMonth = if (listens.isEmpty()) 0 else byMonth.indices.maxByOrNull { byMonth[it] }!! + 1,
                dayPart = if (listens.isEmpty()) -1 else byPart.indices.maxByOrNull { byPart[it] }!!,
                recordDay = record?.key,
                recordDayMs = record?.value ?: 0L,
                topTracks = trackCount.entries.sortedByDescending { it.value }
                    .filter { artistOf(it.key) != null }.take(25).map { it.key to it.value },
                topArtists = artistCount.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
            )
        }
    }
}
