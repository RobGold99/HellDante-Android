@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helldante.app.data.*

@Composable
fun SettingsScreen(vm: AppViewModel, onExport: () -> Unit, onImport: () -> Unit, requestMic: () -> Unit) {
    val st = vm.settings
    val state = LocalScroll.current.list("settings")
    ScrollTopEffect(vm) { state.smoothTop() }
    val p = pal
    val h = LocalHaptics.current

    @Composable
    fun Card(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Txt(title.uppercase(), 12, Modifier.padding(start = 8.dp, bottom = 8.dp), color = p.muted, weight = FontWeight.Bold, spacing = 1f)
            Column(
                Modifier.fillMaxWidth().clip(cardShape()).background(p.surface)
                    .then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape()) else Modifier).padding(vertical = 6.dp),
                content = content,
            )
        }
    }

    @Composable
    fun SwitchRow(title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().tappable({ set(!on) }).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(title, 15, weight = FontWeight.Medium)
                if (sub != null) Txt(sub, 12, color = p.muted, lines = 2)
            }
            Spacer(Modifier.width(12.dp))
            Toggle(on, set)
        }
    }

    @Composable
    fun ChoiceRow(title: String, current: String, options: List<Pair<String, String>>, set: (String) -> Unit) {
        Row(
            Modifier.fillMaxWidth().tappable({ vm.sheet = Sheet.Choice(title, options, current, set) }).padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(title, 15, Modifier.weight(1f), weight = FontWeight.Medium)
            Txt(options.firstOrNull { it.first == current }?.second ?: current, 14, color = p.muted)
            Spacer(Modifier.width(4.dp))
            Ic(Icons.Rounded.ChevronRight, 18.dp, p.muted)
        }
    }

    @Composable
    fun Pad(content: @Composable ColumnScope.() -> Unit) =
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), content = content)

    val swipeOptions = listOf("next" to "Play next", "queue" to "Add to queue", "fav" to "Favorite", "none" to "Off")

    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 16.dp)) {
        item { Txt("Settings", 28, Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), head = true) }

        // ---------------------------------------------------------------- Appearance
        item {
            Card("Theme") {
                Txt("Each theme sets colors, corners, typeface, navigation and artwork shape.", 12, Modifier.padding(horizontal = 18.dp, vertical = 4.dp), color = p.muted, lines = 2)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Themes.forEach { t -> ThemeCard(t, t.id == st.theme) { st.theme = t.id } }
                }
                Pad { Segmented(listOf(0 to "System", 1 to "Light", 2 to "Dark"), st.mode, { st.mode = it }) }
                SwitchRow("Pure black in dark mode", "Saves battery on OLED screens", st.amoled) { st.amoled = it }
                Txt("Accent", 13, Modifier.padding(horizontal = 18.dp, vertical = 6.dp), color = p.muted)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).border(2.dp, if (st.accent == 0) p.on else p.line, CircleShape).tappable({ st.accent = 0 }),
                        contentAlignment = Alignment.Center,
                    ) { Txt("Auto", 10, color = p.muted, weight = FontWeight.Bold) }
                    AccentChoices.forEach { c ->
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Color(c)).border(if (st.accent == c) 3.dp else 0.dp, p.on, CircleShape).tappable({ st.accent = c }))
                    }
                }
                Spacer(Modifier.height(6.dp))
                SwitchRow("Compact lists", "Smaller rows, more songs on screen", st.compact) { st.compact = it }
            }
        }
        item {
            Card("Now playing") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("cover" to "Cover", "poster" to "Poster", "vinyl" to "Vinyl", "spectrum" to "Spectrum", "minimal" to "Minimal").forEach { (id, label) ->
                        NpStyleCard(id, label, st.npStyle == id) { st.npStyle = id; if (id == "spectrum") requestMic() }
                    }
                }
                SwitchRow("Waveform seek bar", "Bars instead of a line. A visual texture, not the file's real waveform", st.waveSeek) { st.waveSeek = it }
                SwitchRow("Format tags", "Show FLAC, hi-res and MP3 bitrate tags in lists and the player", st.formatTags) { st.formatTags = it }
                Pad {
                    Txt("Colors", 13, Modifier.padding(bottom = 6.dp), color = p.muted)
                    Segmented(listOf("album" to "From album art", "theme" to "From theme"), st.npColor, { st.npColor = it })
                }
            }
        }

        // ---------------------------------------------------------------- Insights
        item {
            Card("Insights") {
                Row(Modifier.fillMaxWidth().tappable({ vm.openStats() }).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Listening stats", 15, weight = FontWeight.Medium)
                        Txt("${vm.user.events.size} sessions logged on this phone", 12, color = p.muted)
                    }
                    Ic(Icons.Rounded.ChevronRight, 18.dp, p.muted)
                }
                Row(Modifier.fillMaxWidth().tappable({ vm.refreshMixes(true); vm.toast("Mixes refreshed") }).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Refresh mixes", 15, weight = FontWeight.Medium)
                        Txt("Mixes stay the same for a day unless you refresh", 12, color = p.muted, lines = 2)
                    }
                    Ic(Icons.Rounded.Refresh, 20.dp, p.muted)
                }
            }
        }

        // ---------------------------------------------------------------- Gestures
        item {
            Card("Gestures") {
                SwitchRow("Swipe cover to change song", "Also works on the mini player", st.swipeArt) { st.swipeArt = it; st.swipeMini = it }
                SwitchRow("Double-tap to seek", "Double-tap the left or right half of the cover", st.doubleTapSeek) { st.doubleTapSeek = it }
                SwitchRow("Swipe songs in lists", null, st.rowSwipe) { st.rowSwipe = it }
                if (st.rowSwipe) {
                    ChoiceRow("Swipe right", st.rowRight, swipeOptions) { st.rowRight = it }
                    ChoiceRow("Swipe left", st.rowLeft, swipeOptions) { st.rowLeft = it }
                }
                Pad {
                    Txt("Seek step (double-tap, long-press prev/next)", 13, Modifier.padding(bottom = 6.dp), color = p.muted)
                    Segmented(listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"), st.seekStep, { st.seekStep = it })
                }
                SwitchRow("Tapping a song plays the whole list", "Off: plays only that song", st.tapPlaysList) { st.tapPlaysList = it }
            }
        }

        // ---------------------------------------------------------------- Haptics
        item {
            Card("Haptics") {
                SwitchRow("Haptic feedback", null, st.hapticsOn) { st.hapticsOn = it; if (it) h.fire(Hap.Tap) }
                if (st.hapticsOn) {
                    Pad {
                        Txt("Strength", 13, Modifier.padding(bottom = 6.dp), color = p.muted)
                        Segmented(listOf(1 to "Light", 2 to "Medium", 3 to "Strong"), st.hapticStrength, { st.hapticStrength = it; h.fire(Hap.Tap) })
                    }
                    SwitchRow("Taps and long-presses", null, st.hapTaps) { st.hapTaps = it }
                    SwitchRow("Swipes and gestures", null, st.hapGestures) { st.hapGestures = it }
                    SwitchRow("Seek bar ticks", null, st.hapSeek) { st.hapSeek = it }
                    SwitchRow("Playback buttons", "Play, pause, previous, next", st.hapPlayback) { st.hapPlayback = it }
                }
            }
        }

        // ---------------------------------------------------------------- Playback
        item {
            Card("Playback") {
                SwitchRow("Skip silence", "Trims silent gaps inside tracks", st.skipSilence) { st.skipSilence = it }
                SwitchRow("Resume where you left off", "Restores the queue when the app opens", st.resumeOnLaunch) { st.resumeOnLaunch = it }
            }
        }

        // ---------------------------------------------------------------- Library
        item {
            Card("Library") {
                ChoiceRow("Ignore songs shorter than", "${st.minDurationSec}", listOf("0" to "Show all", "15" to "15 seconds", "30" to "30 seconds", "60" to "1 minute")) {
                    st.minDurationSec = it.toInt(); vm.rescan()
                }
                SwitchRow("Split artists", "Treat “A; B” and “A feat. B” as separate artists", st.splitArtists) { st.splitArtists = it; vm.rebuildGroups() }
                Txt("Library tabs", 13, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = p.muted)
                val full = st.tabsFull()
                val hidden = st.tabsHidden.split(",").toSet()
                val names = mapOf("songs" to "Songs", "albums" to "Albums", "artists" to "Artists", "playlists" to "Playlists", "genres" to "Genres", "folders" to "Folders")
                full.forEachIndexed { i, t ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(names[t] ?: t, 15, Modifier.weight(1f), color = if (t in hidden) p.muted else p.on)
                        IconBtn(Icons.Rounded.ArrowUpward, "Move up", { if (i > 0) st.tabsOrder = full.toMutableList().also { l -> l.add(i - 1, l.removeAt(i)) }.joinToString(",") }, size = 36.dp, iconSize = 18.dp, tint = p.muted)
                        IconBtn(Icons.Rounded.ArrowDownward, "Move down", { if (i < full.lastIndex) st.tabsOrder = full.toMutableList().also { l -> l.add(i + 1, l.removeAt(i)) }.joinToString(",") }, size = 36.dp, iconSize = 18.dp, tint = p.muted)
                        Spacer(Modifier.width(6.dp))
                        Toggle(t !in hidden) { on ->
                            val nh = if (on) hidden - t else hidden + t
                            if (full.count { it !in nh } >= 1) st.tabsHidden = nh.filter { it.isNotBlank() }.joinToString(",")
                        }
                    }
                }
                val ex = st.excludedSet()
                if (ex.isNotEmpty()) {
                    Txt("Hidden folders", 13, Modifier.padding(horizontal = 18.dp, vertical = 8.dp), color = p.muted)
                    ex.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Txt(f, 14, Modifier.weight(1f))
                            IconBtn(Icons.Rounded.Close, "Show again", { st.setExcluded(ex - f); vm.rescan() }, size = 36.dp, iconSize = 18.dp, tint = p.muted)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().tappable({ vm.rescan() }).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Rescan library", 15, weight = FontWeight.Medium)
                        val e = vm.enrich
                        Txt(
                            when { vm.scanning -> "Scanning…"; e != null -> "Reading tags ${e.first} / ${e.second}"; else -> "${"%,d".format(vm.songs.size)} songs · tags up to date" },
                            12, color = p.muted,
                        )
                    }
                    Ic(Icons.Rounded.Refresh, 20.dp, p.muted)
                }
            }
        }

        // ---------------------------------------------------------------- Backup
        item {
            Card("Backup") {
                Row(Modifier.fillMaxWidth().tappable(onExport).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Export favorites, playlists and history", 15, weight = FontWeight.Medium, lines = 2)
                    }
                    Ic(Icons.Rounded.Upload, 20.dp, p.muted)
                }
                Row(Modifier.fillMaxWidth().tappable(onImport).padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt("Import a backup", 15, weight = FontWeight.Medium)
                        Txt("Works with v2 files and backups from the v1 web app", 12, color = p.muted, lines = 2)
                    }
                    Ic(Icons.Rounded.Download, 20.dp, p.muted)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("HellDante 2.0", 13, color = p.muted, weight = FontWeight.SemiBold)
                Txt("Made by Robera Worku", 12, color = p.muted)
            }
        }
    }
}

@Composable
private fun ThemeCard(t: ThemeSpec, selected: Boolean, onClick: () -> Unit) {
    val dark = LocalIsDark.current
    val c = if (dark) t.dark else t.light
    val r = (t.radius * 0.6f).dp
    Column(
        Modifier.width(112.dp).clip(RoundedCornerShape((t.radius * 0.7f + 4).dp)).background(c.bg)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) pal.ink else pal.line, RoundedCornerShape((t.radius * 0.7f + 4).dp))
            .tappable(onClick).padding(10.dp),
    ) {
        Text("Aa", t.font, c.on, t.head)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(r)).background(c.raised))
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(18.dp).clip(if (t.art == ArtShape.Circle) CircleShape else RoundedCornerShape(r)).background(c.accent))
            Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(r)).background(c.surface))
        }
        Spacer(Modifier.height(8.dp))
        Txt(t.name, 12, color = c.on, weight = FontWeight.Bold)
    }
}

@Composable
private fun Text(s: String, font: androidx.compose.ui.text.font.FontFamily, color: Color, w: FontWeight) {
    androidx.compose.material3.Text(s, color = color, fontFamily = font, fontWeight = w, fontSize = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp))
}

@Composable
private fun NpStyleCard(id: String, label: String, selected: Boolean, onClick: () -> Unit) {
    val p = pal
    Column(
        Modifier.width(84.dp).clip(cardShape(0.7f)).background(p.raised)
            .border(if (selected) 2.5.dp else 1.dp, if (selected) p.ink else p.line, cardShape(0.7f))
            .tappable(onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(width = 60.dp, height = 74.dp)) {
            val w = size.width; val hh = size.height
            val ink = p.on.copy(alpha = 0.55f); val acc = p.accent
            when (id) {
                "cover" -> { drawRoundRect(ink, Offset(4f, 4f), Size(w - 8f, w - 8f), CornerRadius(8f)); drawRoundRect(acc, Offset(4f, hh - 22f), Size(w * 0.5f, 6f), CornerRadius(3f)); drawRoundRect(p.muted, Offset(4f, hh - 10f), Size(w * 0.8f, 5f), CornerRadius(3f)) }
                "poster" -> { drawRoundRect(ink, Offset(0f, 0f), Size(w, hh * 0.62f), CornerRadius(12f)); drawRoundRect(acc, Offset(4f, hh * 0.72f), Size(w * 0.5f, 6f), CornerRadius(3f)); drawRoundRect(p.muted, Offset(4f, hh * 0.86f), Size(w * 0.8f, 5f), CornerRadius(3f)) }
                "vinyl" -> { drawCircle(ink, w / 2 - 2f, Offset(w / 2, w / 2)); drawCircle(acc, w * 0.16f, Offset(w / 2, w / 2)); drawCircle(p.raised, w * 0.28f, Offset(w / 2, w / 2), style = Stroke(2f)); drawRoundRect(p.muted, Offset(4f, hh - 14f), Size(w * 0.8f, 5f), CornerRadius(3f)) }
                "spectrum" -> { drawRoundRect(ink, Offset(w * 0.2f, 2f), Size(w * 0.6f, w * 0.6f), CornerRadius(8f)); val bw = w / 9f; listOf(0.3f, 0.6f, 0.9f, 0.5f, 0.7f, 0.4f).forEachIndexed { i, f -> val bh = hh * 0.3f * f; drawRoundRect(acc, Offset(i * (bw + 2f) + 2f, hh - bh), Size(bw, bh), CornerRadius(2f)) } }
                else -> { drawRoundRect(ink, Offset(4f, 4f), Size(w * 0.3f, w * 0.3f), CornerRadius(6f)); drawRoundRect(acc, Offset(4f, hh * 0.45f), Size(w * 0.9f, 10f), CornerRadius(4f)); drawRoundRect(ink, Offset(4f, hh * 0.45f + 16f), Size(w * 0.6f, 10f), CornerRadius(4f)); drawRoundRect(p.muted, Offset(4f, hh - 10f), Size(w * 0.5f, 5f), CornerRadius(3f)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Txt(label, 12, weight = FontWeight.SemiBold)
    }
}
