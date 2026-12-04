package com.helldante.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One finished listening session of one song. `listened` is wall-clock time the song was actually playing. */
class PlayEvent(val t: Long, val key: String, val listened: Long, val dur: Long, val done: Boolean) {
    /** Counts as a play: heard at least 30 s, or half of a short track. */
    val counted: Boolean get() = listened >= minOf(30_000L, dur / 2L)
    /** Left early: not a play and not played to the end. */
    val skipped: Boolean get() = !counted && !done
}

/** Favorites, playlists, play history and saved queue. Keyed by file path, so it survives MediaStore re-indexing. */
class UserStore(private val file: File, private val scope: CoroutineScope) {
    var favs by mutableStateOf<List<String>>(emptyList()); private set
    var favSet by mutableStateOf<Set<String>>(emptySet()); private set
    var playlists by mutableStateOf<Map<String, List<String>>>(emptyMap()); private set
    var plays by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var lastPlayed by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    var seconds by mutableLongStateOf(0L)
    var queue: SavedQueue? = null

    /** Newest last. Kept to the most recent [MAX_EVENTS] sessions; persisted as lines in history.log. */
    var events by mutableStateOf<List<PlayEvent>>(emptyList()); private set
    private val logFile = File(file.parentFile, "history.log")

    private var job: Job? = null

    fun touch() {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) { delay(700); write() }
    }

    fun flush() { try { write() } catch (_: Exception) {} }

    fun log(e: PlayEvent) {
        events = (events + e).takeLast(MAX_EVENTS)
        scope.launch(Dispatchers.IO) {
            try {
                synchronized(logFile) { logFile.appendText("${e.t}|${e.listened}|${e.dur}|${if (e.done) 1 else 0}|${e.key}\n") }
            } catch (_: Exception) {}
        }
    }

    fun clearEvents() {
        events = emptyList()
        scope.launch(Dispatchers.IO) { try { synchronized(logFile) { logFile.delete() } } catch (_: Exception) {} }
    }

    private fun parseEvent(line: String): PlayEvent? {
        val p = line.split('|', limit = 5)
        if (p.size < 5) return null
        val t = p[0].toLongOrNull() ?: return null
        val l = p[1].toLongOrNull() ?: return null
        val d = p[2].toLongOrNull() ?: return null
        return PlayEvent(t, p[4], l, d, p[3] == "1")
    }

    private fun loadEvents() {
        try {
            if (!logFile.exists()) return
            val all = logFile.readLines().mapNotNull { parseEvent(it) }
            events = all.takeLast(MAX_EVENTS)
            if (all.size > MAX_EVENTS + 5000) {   // compact the file now and then
                val keep = events
                synchronized(logFile) { logFile.writeText(keep.joinToString("") { "${it.t}|${it.listened}|${it.dur}|${if (it.done) 1 else 0}|${it.key}\n" }) }
            }
        } catch (_: Exception) {}
    }

    fun setFavs(l: List<String>) { favs = l; favSet = l.toSet(); touch() }
    fun toggleFav(key: String) = setFavs(if (key in favSet) favs - key else favs + key)
    fun setPlaylists(m: Map<String, List<String>>) { playlists = m; touch() }
    fun markStarted(key: String) { lastPlayed = lastPlayed + (key to System.currentTimeMillis()); touch() }
    fun markCounted(key: String) { plays = plays + (key to ((plays[key] ?: 0) + 1)); touch() }
    fun mergePlays(p: Map<String, Int>) { plays = plays.toMutableMap().also { m -> p.forEach { (k, v) -> m[k] = maxOf(m[k] ?: 0, v) } }; touch() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("v", 2)
        put("fav", JSONArray(favs))
        put("pls", JSONObject().also { o -> playlists.forEach { (n, l) -> o.put(n, JSONArray(l)) } })
        put("plays", JSONObject().also { o -> plays.forEach { (k, v) -> o.put(k, v) } })
        put("last", JSONObject().also { o -> lastPlayed.forEach { (k, v) -> o.put(k, v) } })
        put("sec", seconds)
        put("hist", JSONArray().also { a ->
            events.takeLast(5000).forEach { e -> a.put(JSONArray().put(e.t).put(e.listened).put(e.dur).put(if (e.done) 1 else 0).put(e.key)) }
        })
        queue?.let { q ->
            put("queue", JSONObject().put("keys", JSONArray(q.keys)).put("index", q.index).put("pos", q.positionMs))
        }
    }

    fun fromJson(o: JSONObject, merge: Boolean = false) {
        fun strList(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
        val f = strList(o.optJSONArray("fav"))
        setFavs(if (merge) (favs + f).distinct() else f)
        val pm = LinkedHashMap<String, List<String>>(if (merge) playlists else emptyMap())
        o.optJSONObject("pls")?.let { po -> po.keys().forEach { n -> pm[n] = strList(po.optJSONArray(n)) } }
        setPlaylists(pm)
        val p = HashMap<String, Int>()
        o.optJSONObject("plays")?.let { po -> po.keys().forEach { k -> p[k] = po.optInt(k) } }
        if (merge) mergePlays(p) else { plays = p }
        val l = HashMap<String, Long>(if (merge) lastPlayed else emptyMap())
        o.optJSONObject("last")?.let { lo -> lo.keys().forEach { k -> l[k] = lo.optLong(k) } }
        lastPlayed = l
        seconds = maxOf(seconds, o.optLong("sec"))
        o.optJSONArray("hist")?.let { a ->
            val seen = events.mapTo(HashSet()) { "${it.t}|${it.key}" }
            val add = ArrayList<PlayEvent>()
            for (i in 0 until a.length()) {
                val r = a.optJSONArray(i) ?: continue
                val e = PlayEvent(r.optLong(0), r.optString(4), r.optLong(1), r.optLong(2), r.optInt(3) == 1)
                if (seen.add("${e.t}|${e.key}")) add.add(e)
            }
            if (add.isNotEmpty()) {
                events = (events + add).sortedBy { it.t }.takeLast(MAX_EVENTS)
                val all = events
                scope.launch(Dispatchers.IO) {
                    try { synchronized(logFile) { logFile.writeText(all.joinToString("") { "${it.t}|${it.listened}|${it.dur}|${if (it.done) 1 else 0}|${it.key}\n" }) } } catch (_: Exception) {}
                }
            }
        }
        o.optJSONObject("queue")?.let { q ->
            queue = SavedQueue(strList(q.optJSONArray("keys")), q.optInt("index"), q.optLong("pos"))
        }
    }

    fun load() {
        loadEvents()
        if (!file.exists()) return
        try {
            fromJson(JSONObject(file.readText()))
        } catch (e: Exception) {
            try { file.copyTo(File(file.parentFile, "user.json.bak"), overwrite = true) } catch (_: Exception) {}
        }
    }

    private fun write() {
        val tmp = File(file.parentFile, "user.json.tmp")
        tmp.writeText(toJson().toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }

    companion object { const val MAX_EVENTS = 20_000 }
}
