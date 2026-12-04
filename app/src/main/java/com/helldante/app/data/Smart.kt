package com.helldante.app.data

import androidx.compose.runtime.Immutable
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** A generated playlist. `tone` picks one of the flat tile colors in the theme. */
@Immutable
class Mix(val id: String, val title: String, val subtitle: String, val songs: List<Song>, val tone: Int)

class SongStat(val song: Song, val plays: Int)
class ArtistStat(val name: String, val art: Song?, val ms: Long, val plays: Int)

@Immutable
class Stats(
    val listenedMs: Long, val plays: Int, val unique: Int, val skips: Int, val discoveries: Int,
    val topSongs: List<SongStat>, val topArtists: List<ArtistStat>, val topGenres: List<Pair<String, Int>>,
    val hours: IntArray, val weekdays: IntArray, val last7: LongArray, val streak: Int,
) {
    /** Hour of day (0-23) with the most plays, or -1 when there is nothing yet. */
    val peakHour: Int get() {
        if (plays == 0) return -1
        var best = 0
        for (i in hours.indices) if (hours[i] > hours[best]) best = i
        return best
    }
}

/**
 * Small, explainable recommender. Everything is computed on the phone from the tags the app already reads and from
 * the listening log, so there is nothing to train and nothing leaves the device.
 *
 *  - taste score per song: plays (log-scaled) + recent plays (30-day half-life style decay) + favorite - skips
 *  - similarity between two songs: shared artist, album, genre and release-year closeness
 *  - mixes: take the highest-scoring songs as seeds, rank the rest by similarity to them, then cap how many songs
 *    one artist can contribute so a mix doesn't turn into one album
 *  - mixes are seeded by the calendar day, so they stay put until tomorrow or until you refresh them
 */
object Smart {
    private const val DAY = 86_400_000L

    private class Feat(val artists: Set<String>, val genres: Set<String>, val decade: Int, val year: Int, val albumId: Long)

    private fun genreNames(s: Song): List<String> = s.genre.split(';').map { it.trim() }.filter { it.isNotEmpty() }

    private fun feat(s: Song, split: Boolean): Feat = Feat(
        s.artists(split).map { fold(it) }.toSet(),
        genreNames(s).map { fold(it) }.toSet(),
        if (s.year > 0) s.year / 10 * 10 else 0,
        s.year,
        s.albumId,
    )

    private fun sim(a: Feat, b: Feat): Float {
        var v = 0f
        if (a.artists.any { it in b.artists }) v += 3f
        if (a.albumId == b.albumId) v += 1f
        if (a.genres.any { it in b.genres }) v += 2f
        if (a.year > 0 && b.year > 0) {
            val d = abs(a.year - b.year)
            v += if (d <= 2) 1.2f else if (d <= 6) 0.6f else if (a.decade == b.decade) 0.3f else 0f
        }
        return v
    }

    fun dayKey(t: Long): Long = (t + TimeZone.getDefault().getOffset(t)) / DAY

    private fun <T> rankBy(list: List<T>, f: (T) -> Float): List<T> =
        list.map { it to f(it) }.sortedByDescending { it.second }.map { it.first }

    /** Keeps order, but allows at most [perArtist] songs per main artist, and avoids the same artist twice in a row. */
    private fun diversify(ranked: List<Song>, limit: Int, perArtist: Int, split: Boolean): List<Song> {
        val out = ArrayList<Song>(limit)
        val count = HashMap<String, Int>()
        for (s in ranked) {
            if (out.size >= limit) break
            val a = s.artists(split).firstOrNull() ?: s.artist
            val n = count[a] ?: 0
            if (n >= perArtist) continue
            count[a] = n + 1
            out.add(s)
        }
        for (i in 1 until out.size) {
            if (out[i].artist != out[i - 1].artist) continue
            var j = i + 1
            while (j < out.size && out[j].artist == out[i - 1].artist) j++
            if (j < out.size) { val tmp = out[i]; out[i] = out[j]; out[j] = tmp }
        }
        return out
    }

    class Taste(val score: Map<String, Float>, val max: Float, val artistWeight: Map<String, Float>, val genreWeight: Map<String, Float>)

    fun taste(
        songs: List<Song>, plays: Map<String, Int>, favs: Set<String>, events: List<PlayEvent>, split: Boolean, now: Long,
    ): Taste {
        val recent = HashMap<String, Float>()
        val skips = HashMap<String, Int>()
        for (e in events) {
            if (e.counted) {
                val age = (now - e.t).coerceAtLeast(0L) / DAY.toFloat()
                recent[e.key] = (recent[e.key] ?: 0f) + exp(-age / 30f)
            } else if (e.skipped) skips[e.key] = (skips[e.key] ?: 0) + 1
        }
        val score = HashMap<String, Float>(songs.size * 2)
        val aw = HashMap<String, Float>()
        val gw = HashMap<String, Float>()
        var max = 0f
        for (s in songs) {
            val p = plays[s.key] ?: 0
            var v = ln(1f + p) + 1.5f * (recent[s.key] ?: 0f)
            if (s.key in favs) v += 2f
            v -= 0.7f * minOf(skips[s.key] ?: 0, 4)
            if (v < 0f) v = 0f
            score[s.key] = v
            if (v > max) max = v
            if (v > 0f) {
                for (a in s.artists(split)) aw[a] = (aw[a] ?: 0f) + v
                for (g in genreNames(s)) gw[g] = (gw[g] ?: 0f) + v
            }
        }
        return Taste(score, max, aw, gw)
    }

    // ------------------------------------------------------------------------------------------------ mixes
    fun mixes(
        songs: List<Song>, plays: Map<String, Int>, last: Map<String, Long>, favs: Set<String>,
        events: List<PlayEvent>, split: Boolean, now: Long,
    ): List<Mix> {
        if (songs.size < 8) return emptyList()
        val rnd = Random(dayKey(now))
        val t = taste(songs, plays, favs, events, split, now)
        val feats = HashMap<String, Feat>(songs.size * 2)
        for (s in songs) feats[s.key] = feat(s, split)
        val out = ArrayList<Mix>()
        fun add(id: String, title: String, sub: String, list: List<Song>, tone: Int) {
            if (list.size >= 8) out.add(Mix(id, title, sub, list, tone))
        }

        val seeds = rankBy(songs.filter { (t.score[it.key] ?: 0f) > 0f }) { t.score[it.key] ?: 0f }.take(12)
        val seedFeats = seeds.map { feats.getValue(it.key) }
        fun affinity(s: Song): Float {
            val f = feats.getValue(s.key)
            val sims = seedFeats.map { sim(f, it) }.sortedDescending()
            return ((sims.getOrNull(0) ?: 0f) + (sims.getOrNull(1) ?: 0f) + (sims.getOrNull(2) ?: 0f)) / 3f
        }

        if (seeds.size >= 3) {
            // Daily mix: two familiar songs, then one you haven't played, repeated.
            val familiar = rankBy(songs.filter { (t.score[it.key] ?: 0f) > 0.5f }) { (t.score[it.key] ?: 0f) + rnd.nextFloat() * 0.8f }
            val fam = diversify(familiar, 40, 3, split)
            val unplayed = songs.filter { (plays[it.key] ?: 0) == 0 }
            val dis = diversify(rankBy(unplayed) { affinity(it) + rnd.nextFloat() * 0.5f }.take(80), 20, 2, split)
            val merged = ArrayList<Song>()
            var fi = 0
            var di = 0
            while (merged.size < 30 && (fi < fam.size || di < dis.size)) {
                repeat(2) { if (fi < fam.size && merged.size < 30) { merged.add(fam[fi]); fi++ } }
                if (di < dis.size && merged.size < 30) { merged.add(dis[di]); di++ }
            }
            add("mix:daily", "Daily Mix", "${merged.size} songs from what you play most, plus a few new", merged, 0)
        }

        // On repeat: most played in the last two weeks.
        val since = now - 14 * DAY
        val rep = HashMap<String, Int>()
        for (e in events) if (e.t >= since && e.counted) rep[e.key] = (rep[e.key] ?: 0) + 1
        val repSongs = songs.filter { (rep[it.key] ?: 0) >= 2 }.sortedByDescending { rep[it.key] ?: 0 }.take(25)
        add("mix:repeat", "On repeat", "What you've played the most these two weeks", repSongs, 1)

        // Around this time of day.
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val tod = HashMap<String, Int>()
        var todN = 0
        for (e in events) {
            if (!e.counted) continue
            cal.timeInMillis = e.t
            val d = abs(cal.get(Calendar.HOUR_OF_DAY) - hour)
            if (minOf(d, 24 - d) <= 2) { tod[e.key] = (tod[e.key] ?: 0) + 1; todN++ }
        }
        if (todN >= 10) {
            val name = when (hour) { in 5..10 -> "Morning rotation"; in 11..16 -> "Afternoon rotation"; in 17..21 -> "Evening rotation"; else -> "Late night rotation" }
            val l = diversify(songs.filter { it.key in tod }.sortedByDescending { tod[it.key] ?: 0 }, 25, 3, split)
            add("mix:time", name, "What you usually play around this time", l, 2)
        }

        // Rediscover: loved, but not played in a while.
        val cutoff = now - 45 * DAY
        val old = songs.filter { s -> ((plays[s.key] ?: 0) >= 3 || s.key in favs) && (last[s.key] ?: 0L) < cutoff }
        add("mix:rediscover", "Rediscover", "Songs you loved and haven't played lately",
            diversify(rankBy(old) { (t.score[it.key] ?: 0f) + rnd.nextFloat() }.take(60), 25, 2, split), 3)

        // Fresh finds: new files you haven't played, matched to your taste.
        val fresh = songs.filter { (plays[it.key] ?: 0) == 0 && it.addedSec * 1000L >= now - 45 * DAY }
        val freshRanked = if (seeds.size >= 3) rankBy(fresh) { affinity(it) + rnd.nextFloat() * 0.3f } else fresh.sortedByDescending { it.addedSec }
        add("mix:fresh", "Fresh finds", "New in your library, matched to your taste", diversify(freshRanked, 25, 2, split), 4)

        // Your top genres and your top artist.
        val topGenres = t.genreWeight.entries.sortedByDescending { it.value }.take(2).map { it.key }
        topGenres.forEachIndexed { i, g ->
            val inGenre = songs.filter { s -> genreNames(s).contains(g) }
            val l = diversify(rankBy(inGenre) { (t.score[it.key] ?: 0f) + rnd.nextFloat() }, 30, 3, split)
            add("mix:genre$i", "Your $g", "What you play most in $g", l, 5 + i)
        }
        val topArtist = t.artistWeight.entries.maxByOrNull { it.value }?.key
        if (topArtist != null && topArtist != UNKNOWN_ARTIST) {
            val own = songs.filter { s -> s.artists(split).contains(topArtist) }
            val ownRanked = rankBy(own) { (t.score[it.key] ?: 0f) + rnd.nextFloat() * 0.5f }.take(12)
            val ownFeats = ownRanked.take(5).map { feats.getValue(it.key) }
            val others = songs.filter { s -> !s.artists(split).contains(topArtist) }
            val similar = diversify(rankBy(others) { s ->
                val f = feats.getValue(s.key)
                (ownFeats.maxOfOrNull { sim(f, it) } ?: 0f) + rnd.nextFloat() * 0.5f
            }.take(60), 12, 2, split)
            val merged = ArrayList<Song>()
            for (i in 0 until maxOf(ownRanked.size, similar.size)) {
                if (i < ownRanked.size) merged.add(ownRanked[i])
                if (i < similar.size) merged.add(similar[i])
            }
            add("mix:artist", "$topArtist & more", "Plus songs from similar genres and years", merged, 7)
        }

        // No listening history yet: still give the home screen something to offer.
        if (seeds.isEmpty()) {
            add("mix:random", "Surprise me", "A mixed bag from your library, different every day",
                diversify(songs.shuffled(rnd).take(120), 30, 2, split), 0)
        }
        return out
    }

    /** "Start song mix": the seed first, then songs ranked by how much they share with it and with your taste. */
    fun songMix(
        seed: Song, songs: List<Song>, plays: Map<String, Int>, favs: Set<String>,
        events: List<PlayEvent>, split: Boolean, now: Long,
    ): List<Song> {
        val t = taste(songs, plays, favs, events, split, now)
        val sf = feat(seed, split)
        val rnd = Random(seed.key.hashCode().toLong() + dayKey(now))
        val denom = if (t.max < 1f) 1f else t.max
        val ranked = rankBy(songs.filter { it.key != seed.key }) { s ->
            sim(feat(s, split), sf) + 0.6f * (t.score[s.key] ?: 0f) / denom + rnd.nextFloat() * 0.5f
        }
        return listOf(seed) + diversify(ranked, 40, 3, split)
    }

    // ------------------------------------------------------------------------------------------------ stats
    fun stats(events: List<PlayEvent>, byKey: Map<String, Song>, rangeDays: Int, split: Boolean, now: Long): Stats {
        val since = if (rangeDays <= 0) Long.MIN_VALUE else now - rangeDays * DAY
        val today = dayKey(now)

        val firstSeen = HashMap<String, Long>()
        val allDays = HashSet<Long>()
        for (e in events) {
            if (!e.counted) continue
            allDays.add(dayKey(e.t))
            val f = firstSeen[e.key]
            if (f == null || e.t < f) firstSeen[e.key] = e.t
        }
        var streak = 0
        var d = today
        if (d !in allDays) d -= 1
        while (d in allDays) { streak++; d-- }

        var listened = 0L
        var plays = 0
        var skips = 0
        val songPlays = HashMap<String, Int>()
        val artistMs = HashMap<String, Long>()
        val artistPlays = HashMap<String, Int>()
        val genrePlays = HashMap<String, Int>()
        val hours = IntArray(24)
        val weekdays = IntArray(7)
        val last7 = LongArray(7)
        val cal = Calendar.getInstance()

        for (e in events) {
            if (e.t < since) continue
            listened += e.listened
            val ago = (today - dayKey(e.t)).toInt()
            if (ago in 0..6) last7[6 - ago] += e.listened
            if (e.skipped) skips++
            val song = byKey[e.key]
            if (song != null) {
                val names = song.artists(split)
                val share = e.listened / maxOf(names.size, 1)
                for (a in names) artistMs[a] = (artistMs[a] ?: 0L) + share
            }
            if (!e.counted) continue
            plays++
            songPlays[e.key] = (songPlays[e.key] ?: 0) + 1
            cal.timeInMillis = e.t
            hours[cal.get(Calendar.HOUR_OF_DAY)]++
            weekdays[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7]++
            if (song != null) {
                for (a in song.artists(split)) artistPlays[a] = (artistPlays[a] ?: 0) + 1
                for (g in genreNames(song)) genrePlays[g] = (genrePlays[g] ?: 0) + 1
            }
        }

        val topSongs = songPlays.entries.sortedByDescending { it.value }.mapNotNull { e -> byKey[e.key]?.let { SongStat(it, e.value) } }.take(10)
        val topNames = artistMs.entries.sortedByDescending { it.value }.take(10)
        val want = topNames.mapTo(HashSet()) { it.key }
        val artOf = HashMap<String, Song>()
        for (s in byKey.values) for (a in s.artists(split)) if (a in want && a !in artOf) artOf[a] = s
        val topArtists = topNames.map { e -> ArtistStat(e.key, artOf[e.key], e.value, artistPlays[e.key] ?: 0) }
        val topGenres = genrePlays.entries.sortedByDescending { it.value }.take(5).map { it.key to it.value }
        val discoveries = if (rangeDays <= 0) songPlays.size else firstSeen.count { it.value >= since }

        return Stats(listened, plays, songPlays.size, skips, discoveries, topSongs, topArtists, topGenres, hours, weekdays, last7, streak)
    }
}
