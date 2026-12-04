package com.helldante.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.reflect.KProperty

class SPString(private val sp: SharedPreferences, private val key: String, private val def: String) {
    private var v by mutableStateOf(sp.getString(key, def) ?: def)
    operator fun getValue(t: Any?, p: KProperty<*>): String = v
    operator fun setValue(t: Any?, p: KProperty<*>, n: String) { v = n; sp.edit().putString(key, n).apply() }
}

class SPBool(private val sp: SharedPreferences, private val key: String, private val def: Boolean) {
    private var v by mutableStateOf(sp.getBoolean(key, def))
    operator fun getValue(t: Any?, p: KProperty<*>): Boolean = v
    operator fun setValue(t: Any?, p: KProperty<*>, n: Boolean) { v = n; sp.edit().putBoolean(key, n).apply() }
}

class SPInt(private val sp: SharedPreferences, private val key: String, private val def: Int) {
    private var v by mutableStateOf(sp.getInt(key, def))
    operator fun getValue(t: Any?, p: KProperty<*>): Int = v
    operator fun setValue(t: Any?, p: KProperty<*>, n: Int) { v = n; sp.edit().putInt(key, n).apply() }
}

class Settings(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("hd_settings", Context.MODE_PRIVATE)

    // Appearance
    var theme by SPString(sp, "theme", "lime")
    var mode by SPInt(sp, "mode", 0)               // 0 system, 1 light, 2 dark
    var amoled by SPBool(sp, "amoled", false)
    var accent by SPInt(sp, "accent", 0)           // 0 = theme default
    var compact by SPBool(sp, "compact", false)
    var npStyle by SPString(sp, "np_style", "cover") // cover vinyl spectrum minimal poster
    var npColor by SPString(sp, "np_color", "album") // album | theme
    var timeRemaining by SPBool(sp, "time_remaining", false)
    var waveSeek by SPBool(sp, "np_wave", false)
    var formatTags by SPBool(sp, "fmt_tags", true)

    // Gestures
    var swipeMini by SPBool(sp, "g_mini", true)
    var swipeArt by SPBool(sp, "g_art", true)
    var doubleTapSeek by SPBool(sp, "g_double", true)
    var rowSwipe by SPBool(sp, "g_row", true)
    var rowRight by SPString(sp, "row_right", "next")  // next queue fav none
    var rowLeft by SPString(sp, "row_left", "queue")
    var seekStep by SPInt(sp, "seek_step", 10)

    // Haptics
    var hapticsOn by SPBool(sp, "h_on", true)
    var hapticStrength by SPInt(sp, "h_str", 2)    // 1 light 2 medium 3 strong
    var hapTaps by SPBool(sp, "h_taps", true)
    var hapGestures by SPBool(sp, "h_gest", true)
    var hapSeek by SPBool(sp, "h_seek", true)
    var hapPlayback by SPBool(sp, "h_play", true)

    // Playback
    var skipSilence by SPBool(sp, "skip_silence", false)
    var resumeOnLaunch by SPBool(sp, "resume", true)
    var speed by SPInt(sp, "speed", 100)
    var tapPlaysList by SPBool(sp, "tap_list", true)

    // Library
    var minDurationSec by SPInt(sp, "min_dur", 30)
    var splitArtists by SPBool(sp, "split_artists", true)
    var excluded by SPString(sp, "excluded", "")
    var tabsOrder by SPString(sp, "tabs", "songs,albums,artists,playlists,genres,folders")
    var tabsHidden by SPString(sp, "tabs_off", "")

    private val sorts = mutableStateMapOf<String, String>().also { m ->
        for (k in listOf("songs", "albums", "artists", "genres", "folders", "playlists", "detail")) {
            sp.getString("sort_$k", null)?.let { m[k] = it }
        }
    }

    fun sortOf(scope: String): SortSpec {
        val def = when (scope) {
            "songs" -> SortSpec("Title", true)
            "detail" -> SortSpec("Default", true)
            else -> SortSpec("Name", true)
        }
        return SortSpec.decode(sorts[scope], def)
    }

    fun setSort(scope: String, spec: SortSpec) {
        sorts[scope] = spec.encode()
        sp.edit().putString("sort_$scope", spec.encode()).apply()
    }

    fun excludedSet(): Set<String> = excluded.split("\n").filter { it.isNotBlank() }.toSet()
    fun setExcluded(s: Set<String>) { excluded = s.joinToString("\n") }

    fun tabs(): List<String> {
        val all = listOf("songs", "albums", "artists", "playlists", "genres", "folders")
        val order = tabsOrder.split(",").filter { it in all }
        val full = order + all.filter { it !in order }
        val hidden = tabsHidden.split(",").toSet()
        return full.filter { it !in hidden }.ifEmpty { listOf("songs") }
    }
    fun tabsFull(): List<String> {
        val all = listOf("songs", "albums", "artists", "playlists", "genres", "folders")
        val order = tabsOrder.split(",").filter { it in all }
        return order + all.filter { it !in order }
    }
}
