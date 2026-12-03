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

/** Favorites, playlists, play history and saved queue. Keyed by file path, so it survives MediaStore re-indexing. */
class UserStore(private val file: File, private val scope: CoroutineScope) {
    var favs by mutableStateOf<List<String>>(emptyList()); private set
    var favSet by mutableStateOf<Set<String>>(emptySet()); private set
    var playlists by mutableStateOf<Map<String, List<String>>>(emptyMap()); private set
    var plays by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var lastPlayed by mutableStateOf<Map<String, Long>>(emptyMap()); private set
    var seconds by mutableLongStateOf(0L)
    var queue: SavedQueue? = null

    private var job: Job? = null

    fun touch() {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) { delay(700); write() }
    }

    fun flush() { try { write() } catch (_: Exception) {} }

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
        o.optJSONObject("queue")?.let { q ->
            queue = SavedQueue(strList(q.optJSONArray("keys")), q.optInt("index"), q.optLong("pos"))
        }
    }

    fun load() {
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
}
