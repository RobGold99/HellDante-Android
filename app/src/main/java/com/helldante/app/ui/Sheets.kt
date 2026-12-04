@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helldante.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun SheetHost(vm: AppViewModel) {
    val cur = vm.sheet ?: return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val p = pal
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { vm.sheet = null } }
    ModalBottomSheet(
        onDismissRequest = { vm.sheet = null },
        sheetState = state,
        containerColor = p.surface,
        contentColor = p.on,
        shape = RoundedCornerShape(topStart = (th.radius + 6).dp, topEnd = (th.radius + 6).dp),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(36.dp).height(4.dp).background(p.line, RoundedCornerShape(2.dp)))
        },
    ) {
        Column(Modifier.imePadding().navigationBarsPadding().padding(bottom = 12.dp)) {
            when (cur) {
                is Sheet.SongMenu -> SongMenuSheet(vm, cur, close)
                is Sheet.GroupMenu -> GroupMenuSheet(vm, cur, close)
                is Sheet.AddTo -> AddToSheet(vm, cur, close)
                is Sheet.NewPlaylist -> NameSheet("New playlist", "Create", "", { n -> if (vm.createPlaylist(n, cur.songs)) close() }, close)
                is Sheet.Rename -> NameSheet("Rename playlist", "Save", cur.name, { n -> if (vm.renamePlaylist(cur.name, n)) close() }, close)
                is Sheet.Sort -> SortSheet(vm, cur)
                is Sheet.Info -> InfoSheet(cur.song)
                is Sheet.Queue -> QueueSheet(vm, close)
                is Sheet.Choice -> ChoiceSheet(cur, close)
                is Sheet.Confirm -> ConfirmSheet(cur, close)
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Txt(text, 20, head = true)
        if (sub != null) { Spacer(Modifier.height(2.dp)); Txt(sub, 13, color = pal.muted) }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = pal.on, trailing: String? = null) {
    Row(
        Modifier.fillMaxWidth().tappable(onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, 22.dp, tint)
        Spacer(Modifier.width(18.dp))
        Txt(label, 15, Modifier.weight(1f), color = tint, weight = FontWeight.Medium)
        if (trailing != null) Txt(trailing, 13, color = pal.muted)
    }
}

@Composable
private fun SongMenuSheet(vm: AppViewModel, s: Sheet.SongMenu, close: () -> Unit) {
    val song = s.song
    val fav = song.key in vm.user.favSet
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Art(song, Modifier.size(56.dp), px = 128)
        Spacer(Modifier.width(14.dp))
        Column {
            Txt(song.title, 16, weight = FontWeight.Bold)
            Txt("${song.artist} · ${song.album}", 13, color = pal.muted)
        }
    }
    Spacer(Modifier.height(6.dp))
    ActionRow(Icons.Rounded.PlaylistPlay, "Play next", { vm.playNext(listOf(song)); close() })
    ActionRow(Icons.Rounded.QueueMusic, "Add to queue", { vm.enqueue(listOf(song)); close() })
    ActionRow(Icons.Rounded.AutoAwesome, "Start song mix", { vm.startSongMix(song); close() }, trailing = "Similar songs")
    ActionRow(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (fav) "Remove from favorites" else "Add to favorites", { vm.toggleFav(song); close() })
    ActionRow(Icons.Rounded.PlaylistAdd, "Add to playlist", { vm.sheet = Sheet.AddTo(listOf(song)) })
    if (s.playlist != null && !s.playlist.startsWith("#"))
        ActionRow(Icons.Rounded.RemoveCircleOutline, "Remove from this playlist", { vm.removeFromPlaylist(s.playlist, song.key); close() })
    val albumGroup = vm.lib.albums.firstOrNull { it.songs.any { x -> x.key == song.key } }
    if (albumGroup != null) ActionRow(Icons.Rounded.Album, "Go to album", { vm.openGroup(Kind.Album, albumGroup.key); vm.sheet = null })
    val artistName = song.artists(vm.settings.splitArtists).firstOrNull()
    if (artistName != null) ActionRow(Icons.Rounded.Person, "Go to artist", { vm.openGroup(Kind.Artist, artistName); vm.sheet = null })
    ActionRow(Icons.Rounded.Info, "Song info", { vm.sheet = Sheet.Info(song) })
}

@Composable
private fun GroupMenuSheet(vm: AppViewModel, s: Sheet.GroupMenu, close: () -> Unit) {
    val g = s.group
    SheetTitle(g.title, "${g.songs.size} songs · ${fmtLong(g.totalMs)}")
    ActionRow(Icons.Rounded.PlayArrow, "Play", { vm.player.play(g.songs, 0, false); close() })
    ActionRow(Icons.Rounded.Shuffle, "Shuffle", { vm.player.shuffleAll(g.songs); close() })
    ActionRow(Icons.Rounded.PlaylistPlay, "Play next", { vm.playNext(g.songs); close() })
    ActionRow(Icons.Rounded.QueueMusic, "Add to queue", { vm.enqueue(g.songs); close() })
    ActionRow(Icons.Rounded.PlaylistAdd, "Add to playlist", { vm.sheet = Sheet.AddTo(g.songs) })
    if (g.kind == Kind.Playlist && g.system && g.songs.isNotEmpty()) ActionRow(Icons.Rounded.PlaylistAdd, "Save as playlist", {
        val day = java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date())
        vm.createPlaylist(g.title + " · " + day, g.songs); close()
    })
    if (g.kind == Kind.Folder) ActionRow(Icons.Rounded.VisibilityOff, "Hide this folder from library", {
        vm.settings.setExcluded(vm.settings.excludedSet() + g.key); vm.rescan(); close()
    })
    if (g.kind == Kind.Playlist && !g.system) {
        ActionRow(Icons.Rounded.Edit, "Rename", { vm.sheet = Sheet.Rename(g.key) })
        ActionRow(Icons.Rounded.Delete, "Delete playlist", {
            vm.sheet = Sheet.Confirm("Delete \"${g.title}\"?", "The songs stay on your device.", "Delete") {
                vm.deletePlaylist(g.key)
                vm.stack.removeAll { r -> r is Route.Detail && r.kind == Kind.Playlist && r.key == g.key }
            }
        }, tint = Color(0xFFFF5A4A))
    }
}

@Composable
private fun AddToSheet(vm: AppViewModel, s: Sheet.AddTo, close: () -> Unit) {
    SheetTitle("Add to playlist", if (s.songs.size == 1) s.songs[0].title else "${s.songs.size} songs")
    ActionRow(Icons.Rounded.Add, "New playlist", { vm.sheet = Sheet.NewPlaylist(s.songs) }, tint = pal.ink)
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        vm.user.playlists.forEach { (name, keys) ->
            ActionRow(Icons.Rounded.QueueMusic, name, { vm.addToPlaylist(name, s.songs); close() }, trailing = "${keys.size}")
        }
    }
}

@Composable
private fun NameSheet(title: String, action: String, initial: String, onDone: (String) -> Unit, close: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val fr = remember { FocusRequester() }
    val p = pal
    LaunchedEffect(Unit) { fr.requestFocus() }
    SheetTitle(title)
    Box(
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).fillMaxWidth().clip(cardShape(0.6f)).background(p.raised)
            .then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape(0.6f)) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        BasicTextField(
            text, { text = it }, Modifier.fillMaxWidth().focusRequester(fr), singleLine = true,
            textStyle = TextStyle(color = p.on, fontSize = 16.sp, fontFamily = th.font),
            cursorBrush = SolidColor(p.ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone(text) }),
        )
        if (text.isEmpty()) Txt("Name", 16, color = p.muted)
    }
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Cancel", null, close, Modifier.weight(1f), filled = false)
        PrimaryButton(action, null, { onDone(text) }, Modifier.weight(1f))
    }
}

@Composable
private fun SortSheet(vm: AppViewModel, s: Sheet.Sort) {
    val spec = vm.settings.sortOf(s.scope)
    val p = pal
    SheetTitle("Sort by")
    Segmented(
        listOf(true to "Ascending", false to "Descending"), spec.asc,
        { vm.settings.setSort(s.scope, spec.copy(asc = it)) }, Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
    )
    Spacer(Modifier.height(6.dp))
    val options: List<Pair<String, String>> =
        if (s.songs) SongKey.entries.filter { it != SongKey.Default || s.scope == "detail" }.map { it.name to it.label }
        else GroupKey.entries.map { it.name to it.label }
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        options.forEach { (k, label) ->
            val on = spec.key == k
            Row(
                Modifier.fillMaxWidth().tappable({ vm.settings.setSort(s.scope, spec.copy(key = k)) }).padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(label, 15, Modifier.weight(1f), color = if (on) p.ink else p.on, weight = if (on) FontWeight.Bold else FontWeight.Medium)
                if (on) Ic(Icons.Rounded.Check, 20.dp, p.ink)
            }
        }
    }
}

@Composable
private fun InfoSheet(song: Song) {
    val ctx = LocalContext.current
    val extra by produceState<List<Pair<String, String>>>(emptyList(), song.key) {
        value = withContext(Dispatchers.IO) { Tags.readFull(ctx, song) }
    }
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val rows = buildList {
        add("Title" to song.title); add("Artist" to song.artist); add("Album" to song.album)
        if (song.albumArtist.isNotBlank()) add("Album artist" to song.albumArtist)
        if (song.genre.isNotBlank()) add("Genre" to song.genre)
        if (song.year > 0) add("Year" to song.year.toString())
        if (song.track > 0) add("Track" to (if (song.disc > 0) "${song.disc}-${song.track}" else "${song.track}"))
        if (song.composer.isNotBlank()) add("Composer" to song.composer)
        add("Length" to fmtTime(song.durationMs))
        if (song.quality != Quality.Unknown) add("Quality" to song.qualityLine())
        if (song.missingTags.isNotEmpty()) add("Missing tags" to song.missingTags.joinToString(", "))
        addAll(extra.filter { e -> this@buildList.none { it.first == e.first } })
        add("File size" to "%.1f MB".format(song.size / 1048576.0))
        add("Folder" to song.folder.ifBlank { "Storage" })
        add("File name" to song.fileName)
        add("Added" to df.format(Date(song.addedSec * 1000)))
        add("Modified" to df.format(Date(song.modifiedSec * 1000)))
    }
    SheetTitle("Song info")
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        rows.forEach { (k, v) ->
            Row(Modifier.padding(vertical = 7.dp)) {
                Txt(k, 13, Modifier.width(110.dp), color = pal.muted)
                Txt(v, 14, Modifier.weight(1f), lines = 3)
            }
        }
    }
}

@Composable
private fun QueueSheet(vm: AppViewModel, close: () -> Unit) {
    val pc = vm.player
    val keys = pc.queueKeys
    val st = rememberLazyListState()
    LaunchedEffect(Unit) { if (pc.queueIndex > 2) st.scrollToItem(pc.queueIndex - 1) }
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt("Queue", 20, head = true)
            Txt("${keys.size} songs", 13, color = pal.muted)
        }
        if (pc.queueIndex + 1 < keys.size)
            Box(Modifier.clip(cardShape(0.6f)).tappable({ pc.clearUpcoming() }).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Txt("Clear upcoming", 13, color = pal.ink, weight = FontWeight.SemiBold)
            }
    }
    LazyColumn(Modifier.heightIn(max = 560.dp), state = st) {
        itemsIndexed(keys, key = { i, k -> "$i|$k" }) { i, k ->
            val song = vm.byKey[k]
            if (song != null) {
                val cur = i == pc.queueIndex
                Row(
                    Modifier.fillMaxWidth().tappable({ pc.skipTo(i) }).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(song, Modifier.size(44.dp), px = 96)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(song.title, 14, color = if (cur) pal.ink else pal.on, weight = FontWeight.SemiBold)
                        Txt(song.artist, 12, color = pal.muted)
                    }
                    if (!cur) IconBtn(Icons.Rounded.Close, "Remove", { pc.removeAt(i) }, size = 36.dp, iconSize = 18.dp, tint = pal.muted)
                }
            }
        }
    }
}

@Composable
private fun ChoiceSheet(c: Sheet.Choice, close: () -> Unit) {
    SheetTitle(c.title)
    c.options.forEach { (k, label) ->
        val on = k == c.current
        Row(
            Modifier.fillMaxWidth().tappable({ c.onPick(k); close() }).padding(horizontal = 24.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(label, 15, Modifier.weight(1f), color = if (on) pal.ink else pal.on, weight = if (on) FontWeight.Bold else FontWeight.Medium)
            if (on) Ic(Icons.Rounded.Check, 20.dp, pal.ink)
        }
    }
}

@Composable
private fun ConfirmSheet(c: Sheet.Confirm, close: () -> Unit) {
    SheetTitle(c.title, c.body)
    Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Cancel", null, close, Modifier.weight(1f), filled = false)
        PrimaryButton(c.action, null, { c.onOk(); close() }, Modifier.weight(1f))
    }
}
