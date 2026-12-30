package com.metroplayer.data

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/** Подсчёт «итогов года». */
object YearRecap {
    class Recap(
        val since: LocalDate,
        val listenMs: Long,
        val plays: Int,
        val tracks: Int,
        val artists: Int,
        val bestStreak: Int,
        val bestMonth: Month?,
        val topTracks: List<Pair<Long, Int>>,
        val topArtists: List<Pair<String, Int>>
    )

    /** В январе ещё показываем прошлый год, с февраля — текущий. */
    fun yearFor(today: LocalDate): Int = if (today.month == Month.JANUARY) today.year - 1 else today.year

    /** null — за этот год в журнале ничего нет. */
    fun build(allPlays: List<Play>, allListens: List<Listen>, year: Int, artistOf: (Long) -> String?): Recap? {
        val zone = ZoneId.systemDefault()
        fun date(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val plays = allPlays.filter { date(it.time).year == year }
        val listens = allListens.filter { date(it.time).year == year }
        val days = (plays.map { date(it.time) } + listens.map { date(it.time) }).toSortedSet()
        if (days.isEmpty()) return null

        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in days) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            if (run > best) best = run
            prev = d
        }

        val byTrack = plays.groupingBy { it.id }.eachCount()
        val byArtist = HashMap<String, Int>()
        byTrack.forEach { (id, n) -> artistOf(id)?.let { byArtist[it] = (byArtist[it] ?: 0) + n } }
        val month = listens.groupBy { date(it.time).month }
            .mapValues { e -> e.value.sumOf { it.ms } }
            .maxByOrNull { it.value }?.key

        return Recap(
            since = days.first(),
            listenMs = listens.sumOf { it.ms },
            plays = plays.size,
            tracks = byTrack.size,
            artists = byArtist.size,
            bestStreak = best,
            bestMonth = month,
            // только треки, которые ещё есть в библиотеке
            topTracks = byTrack.entries.filter { artistOf(it.key) != null }
                .sortedByDescending { it.value }.take(30).map { it.key to it.value },
            topArtists = byArtist.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        )
    }
}
