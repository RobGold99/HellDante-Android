package com.helldante.app.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.helldante.app.data.*
import com.helldante.app.player.PlayerController
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

enum class Dest { Home, Library, Search, Settings }

sealed interface Route {
    data class Detail(val kind: Kind, val key: String) : Route
    data object Stats : Route
}

sealed interface Sheet {
    data class SongMenu(val song: Song, val playlist: String? = null) : Sheet
    data class GroupMenu(val group: Group) : Sheet
    data class AddTo(val songs: List<Song>) : Sheet
    data class NewPlaylist(val songs: List<Song> = emptyList()) : Sheet
    data class Rename(val name: String) : Sheet
    data class Sort(val scope: String, val songs: Boolean) : Sheet
    data class Info(val song: Song) : Sheet
    data object Queue : Sheet
    data class Choice(val title: String, val options: List<Pair<String, String>>, val current: String, val onPick: (String) -> Unit) : Sheet
    data class Confirm(val title: String, val body: String, val action: String, val onOk: () -> Unit) : Sheet
}

class SortCache(val base: List<Song>, val spec: SortSpec, val dep: Any?, val out: List<Song>)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context = app.applicationContext
    val settings = Settings(ctx)
    val user = UserStore(File(ctx.filesDir, "user.json"), viewModelScope)
    val haptics = Haptics(ctx, settings)
    private val tagCache = TagCache(File(ctx.filesDir, "tags.json"))
    private val tagPool = Executors.newFixedThreadPool(3).asCoroutineDispatcher()

    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var byKey: Map<String, Song> = emptyMap(); private set
    var lib by mutableStateOf(Library()); private set
    var ready by mutableStateOf(false); private set
    var scanning by mutableStateOf(false); private set
    var enrich by mutableStateOf<Pair<Int, Int>?>(null); private set
    var hasPermission by mutableStateOf(checkPermission())

    var tab by mutableStateOf(Dest.Home)
    val stack = mutableStateListOf<Route>()
    var libTab by mutableStateOf("songs")
    var sheet by mutableStateOf<Sheet?>(null)
    var toastMsg by mutableStateOf<String?>(null); private set
    var toastId by mutableIntStateOf(0); private set
    var scrollTop by mutableIntStateOf(0)
    var query by mutableStateOf("")
    val sortCache = HashMap<String, SortCache>()
    var mixes by mutableStateOf<List<Mix>>(emptyList()); private set
    private var mixJob: Job? = null
    private var sessionsSinceMix = 0

    val player = PlayerController(ctx, viewModelScope) { byKey[it] }
    private var scanJob: Job? = null
    private var enrichJob: Job? = null
    private var restored = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { scheduleRescan() }
    }
    private var rescanJob: Job? = null

    init {
        player.onStarted = { user.markStarted(it) }
        player.onCounted = { user.markCounted(it) }
        player.onMessage = { toast(it) }
        player.onListenSeconds = { user.seconds += 5; user.touch() }
        player.onSnapshot = { user.queue = it; user.touch() }
        player.onSession = { e ->
            user.log(e)
            sessionsSinceMix++
            if (sessionsSinceMix >= 8) refreshMixes()
        }
        player.onConnected = { tryRestore() }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { user.load(); tagCache.load() }
            if (hasPermission) scan(false) else ready = true
            player.connect()
        }
        try { ctx.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer) } catch (_: Exception) {}
    }

    override fun onCleared() {
        try { ctx.contentResolver.unregisterContentObserver(observer) } catch (_: Exception) {}
        user.flush()
        player.release()
    }

    private fun checkPermission(): Boolean {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    }

    fun onPermissionResult() {
        hasPermission = checkPermission()
        if (hasPermission) rescan()
    }

    fun notificationsGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun rescan() { scanJob?.cancel(); scanJob = viewModelScope.launch { scan(false) } }
    private fun scheduleRescan() {
        rescanJob?.cancel()
        rescanJob = viewModelScope.launch { delay(2000); scanJob?.cancel(); scanJob = launch { scan(true) } }
    }

    fun rebuildGroups() { viewModelScope.launch { publish(songs) } }

    private suspend fun scan(silent: Boolean) {
        if (!hasPermission) { ready = true; return }
        if (!silent) scanning = true
        val list = try {
            MediaScanner.scan(ctx, settings.minDurationSec * 1000L, settings.excludedSet())
        } catch (e: Exception) { emptyList() }
        publish(list.map { tagCache.apply(it) })
        scanning = false
        ready = true
        tryRestore()
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch { enrichTags(songs) }
    }

    private suspend fun publish(list: List<Song>) {
        val split = settings.splitArtists
        val (l, sorted) = withContext(Dispatchers.Default) {
            val l = Groups.build(list, split)
            val spec = settings.sortOf("songs")
            l to Sorter.songs(list, spec, emptyMap(), emptyMap())
        }
        byKey = list.associateBy { it.key }
        songs = list
        lib = l
        sortCache["songs"] = SortCache(list, settings.sortOf("songs"), null, sorted)
        refreshMixes()
    }

    /** Rebuilds the generated mixes off the main thread. Debounced, because tag enrichment publishes many times. */
    fun refreshMixes(now: Boolean = false) {
        mixJob?.cancel()
        mixJob = viewModelScope.launch {
            if (!now) delay(1500)
            val list = songs
            val plays = user.plays; val last = user.lastPlayed; val favs = user.favSet
            val ev = user.events; val split = settings.splitArtists
            sessionsSinceMix = 0
            mixes = withContext(Dispatchers.Default) { Smart.mixes(list, plays, last, favs, ev, split, System.currentTimeMillis()) }
        }
    }

    fun startSongMix(seed: Song) {
        viewModelScope.launch {
            val list = songs; val plays = user.plays; val favs = user.favSet; val ev = user.events; val split = settings.splitArtists
            val mix = withContext(Dispatchers.Default) { Smart.songMix(seed, list, plays, favs, ev, split, System.currentTimeMillis()) }
            player.play(mix, 0, false)
            toast("Mix started from \"${seed.title}\"")
        }
    }

    fun openStats() { stack.add(Route.Stats) }

    private suspend fun enrichTags(list: List<Song>) {
        val todo = list.filter { tagCache.needs(it) }
        if (todo.isEmpty()) return
        var done = 0
        enrich = 0 to todo.size
        for (chunk in todo.chunked(400)) {
            val res = coroutineScope {
                chunk.map { s -> async(tagPool) { s to Tags.read(ctx, s) } }.awaitAll()
            }
            res.forEach { (s, x) -> tagCache.put(s, x ?: Extra()) }
            done += chunk.size
            enrich = done to todo.size
            publish(songs.map { tagCache.apply(it) })
        }
        withContext(Dispatchers.IO) { tagCache.save() }
        enrich = null
    }

    private fun tryRestore() {
        if (restored || !player.connected || songs.isEmpty()) return
        restored = true
        val q = user.queue
        if (settings.resumeOnLaunch && q != null && q.keys.isNotEmpty()) player.restore(q.keys, q.index, q.positionMs)
    }

    // ---- UI helpers -------------------------------------------------------------------------------------------
    fun toast(msg: String) { toastMsg = msg; toastId++ }
    fun clearToast() { toastMsg = null }

    fun openGroup(kind: Kind, key: String) { stack.add(Route.Detail(kind, key)) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun selectTab(d: Dest) {
        if (tab == d && stack.isEmpty()) scrollTop++
        else { tab = d; stack.clear() }
    }

    fun tapSong(list: List<Song>, index: Int) {
        if (settings.tapPlaysList) player.play(list, index) else player.play(listOf(list[index]), 0)
    }

    fun songOf(key: String?): Song? = if (key == null) null else byKey[key]

    fun toggleFav(s: Song) {
        user.toggleFav(s.key)
        toast(if (s.key in user.favSet) "Added to favorites" else "Removed from favorites")
    }

    fun playNext(l: List<Song>) { player.playNext(l); toast(if (l.size == 1) "Plays next" else "${l.size} songs play next") }
    fun enqueue(l: List<Song>) { player.enqueue(l); toast(if (l.size == 1) "Added to queue" else "${l.size} songs added to queue") }

    // ---- playlists --------------------------------------------------------------------------------------------
    fun createPlaylist(name: String, songs: List<Song>): Boolean {
        val n = name.trim()
        if (n.isEmpty() || n.startsWith("#")) return false
        val cur = user.playlists
        user.setPlaylists(cur + (n to ((cur[n] ?: emptyList()) + songs.map { it.key }).distinct()))
        toast("Playlist \"$n\" saved")
        return true
    }
    fun addToPlaylist(name: String, songs: List<Song>) {
        val cur = user.playlists
        user.setPlaylists(cur + (name to ((cur[name] ?: emptyList()) + songs.map { it.key }).distinct()))
        toast("Added to $name")
    }
    fun removeFromPlaylist(name: String, key: String) {
        user.setPlaylists(user.playlists + (name to (user.playlists[name] ?: emptyList()).filter { it != key }))
    }
    fun deletePlaylist(name: String) { user.setPlaylists(user.playlists - name); toast("Deleted $name") }
    fun renamePlaylist(old: String, new: String): Boolean {
        val n = new.trim()
        if (n.isEmpty() || n.startsWith("#") || (n != old && n in user.playlists)) return false
        val m = LinkedHashMap<String, List<String>>()
        user.playlists.forEach { (k, v) -> m[if (k == old) n else k] = v }
        user.setPlaylists(m)
        for (i in stack.indices) {
            val r = stack[i]
            if (r is Route.Detail && r.kind == Kind.Playlist && r.key == old) stack[i] = Route.Detail(Kind.Playlist, n)
        }
        return true
    }

    fun virtualPlaylists(): List<Group> = listOf(
        groupFor(Kind.Playlist, "#fav"), groupFor(Kind.Playlist, "#recent"),
        groupFor(Kind.Playlist, "#top"), groupFor(Kind.Playlist, "#new"),
    ).filterNotNull()

    fun userPlaylists(): List<Group> = user.playlists.keys.mapNotNull { groupFor(Kind.Playlist, it) }

    fun groupFor(kind: Kind, key: String): Group? {
        fun mk(title: String, sub: String, l: List<Song>, system: Boolean = false) = Group(
            Kind.Playlist, key, title, sub, l, l.firstOrNull(), l.sumOf { it.durationMs },
            l.maxOfOrNull { it.addedSec } ?: 0, l.maxOfOrNull { it.modifiedSec } ?: 0, system
        )
        return when (kind) {
            Kind.Album -> lib.albums.firstOrNull { it.key == key }
            Kind.Artist -> lib.artists.firstOrNull { it.key == key }
            Kind.Genre -> lib.genres.firstOrNull { it.key == key }
            Kind.Folder -> lib.folders.firstOrNull { it.key == key }
            Kind.Playlist -> when (key) {
                "#fav" -> mk("Favorites", "Songs you've hearted", user.favs.mapNotNull { byKey[it] }.reversed(), true)
                "#recent" -> mk("Recently played", "Latest first",
                    user.lastPlayed.entries.sortedByDescending { it.value }.take(100).mapNotNull { byKey[it.key] }, true)
                "#top" -> mk("Most played", "By play count",
                    user.plays.entries.sortedByDescending { it.value }.take(100).mapNotNull { byKey[it.key] }, true)
                "#new" -> mk("Recently added", "Newest files first",
                    songs.sortedByDescending { it.addedSec }.take(100), true)
                "#untagged" -> mk("Needs tags", "Missing artist or album", songs.filter { it.untagged }, true)
                else -> if (key.startsWith("#mix:")) mixes.firstOrNull { "#" + it.id == key }?.let { m -> mk(m.title, m.subtitle, m.songs, true) }
                else user.playlists[key]?.let { keys -> mk(key, "Playlist", keys.mapNotNull { byKey[it] }) }
            }
        }
    }

    // ---- backup -----------------------------------------------------------------------------------------------
    fun exportTo(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(user.toJson().toString(2).toByteArray()) }
                withContext(Dispatchers.Main) { toast("Backup saved") }
            } catch (e: Exception) { withContext(Dispatchers.Main) { toast("Couldn't save backup") } }
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("empty")
                val o = JSONObject(text)
                withContext(Dispatchers.Main) {
                    if (o.has("v") && o.optInt("v") >= 2) user.fromJson(o, merge = true) else importV1(o)
                    toast("Backup imported")
                }
            } catch (e: Exception) { withContext(Dispatchers.Main) { toast("That file isn't a HellDante backup") } }
        }
    }

    /** Best-effort import of a v1 (PWA) backup. v1 identified songs by path; we match the path, then the file name. */
    private fun importV1(o: JSONObject) {
        val byName = songs.groupBy { it.fileName.lowercase() }
        fun map(id: String): String? {
            byKey[id]?.let { return it.key }
            val name = id.substringAfterLast('/').lowercase()
            val c = byName[name] ?: return null
            return (c.firstOrNull { id.endsWith(it.key) || it.key.endsWith(id) } ?: c.first()).key
        }
        val fav = o.optJSONArray("fav")?.let { a -> (0 until a.length()).mapNotNull { map(a.getString(it)) } } ?: emptyList()
        user.setFavs((user.favs + fav).distinct())
        val pm = LinkedHashMap(user.playlists)
        o.optJSONObject("pls")?.let { po ->
            po.keys().forEach { n ->
                val a = po.optJSONArray(n) ?: return@forEach
                pm[n] = ((pm[n] ?: emptyList()) + (0 until a.length()).mapNotNull { map(a.getString(it)) }).distinct()
            }
        }
        user.setPlaylists(pm)
        val plays = HashMap<String, Int>()
        o.optJSONObject("plays")?.let { po -> po.keys().forEach { k -> map(k)?.let { plays[it] = po.optInt(k) } } }
        user.mergePlays(plays)
        user.seconds = maxOf(user.seconds, o.optLong("sec"))
    }
}
