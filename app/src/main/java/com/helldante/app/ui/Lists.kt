@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helldante.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScrollStates {
    private val l = HashMap<String, LazyListState>()
    private val g = HashMap<String, LazyGridState>()
    fun list(k: String) = l.getOrPut(k) { LazyListState() }
    fun grid(k: String) = g.getOrPut(k) { LazyGridState() }
}

val LocalScroll = staticCompositionLocalOf { ScrollStates() }

@Composable
fun ScrollTopEffect(vm: AppViewModel, go: suspend () -> Unit) {
    var seen by remember { mutableIntStateOf(vm.scrollTop) }
    LaunchedEffect(vm.scrollTop) { if (vm.scrollTop != seen) { seen = vm.scrollTop; go() } }
}

/** Sorted songs, computed off the main thread, with a cache so revisiting a tab never flashes unsorted content. */
@Composable
fun sortedSongs(vm: AppViewModel, scope: String, base: List<Song>, spec: SortSpec): List<Song> {
    val dyn = spec.key == "Plays" || spec.key == "LastPlayed"
    val dep: Any? = if (dyn) (if (spec.key == "Plays") vm.user.plays else vm.user.lastPlayed) else null
    val cached = vm.sortCache[scope]
    val fresh = cached != null && cached.base === base && cached.spec == spec && cached.dep === dep
    val state = produceState(
        initialValue = if (cached != null && cached.base === base) cached.out else base, base, spec, dep,
    ) {
        if (!fresh) {
            val out = withContext(Dispatchers.Default) { Sorter.songs(base, spec, vm.user.plays, vm.user.lastPlayed) }
            vm.sortCache[scope] = SortCache(base, spec, dep, out)
            value = out
        }
    }
    return state.value
}

@Composable
fun SongList(
    vm: AppViewModel, list: List<Song>, state: LazyListState, modifier: Modifier = Modifier,
    playlist: String? = null, header: (LazyListScope.() -> Unit)? = null,
    headerCount: Int = 0, label: ((Song) -> String)? = null, numbered: Boolean = false,
) {
    val st = vm.settings
    val pc = vm.player
    val favs = vm.user.favSet
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 16.dp)) {
            header?.invoke(this)
            itemsIndexed(list, key = { _, s -> s.key }, contentType = { _, _ -> "song" }) { i, s ->
                SwipeRow(
                    st.rowSwipe, st.rowRight, st.rowLeft,
                    onRight = { rowAction(vm, st.rowRight, s) }, onLeft = { rowAction(vm, st.rowLeft, s) },
                ) {
                    SongRow(
                        s, current = pc.currentKey == s.key, playing = pc.isPlaying, fav = s.key in favs, compact = st.compact,
                        onClick = { vm.tapSong(list, i) }, onMore = { vm.sheet = Sheet.SongMenu(s, playlist) },
                        rank = if (numbered) i + 1 else 0, showTag = st.formatTags,
                    )
                }
            }
        }
        if (label != null) FastScroller(state, { idx -> list.getOrNull(idx - headerCount)?.let(label) ?: "" })
    }
}

fun rowAction(vm: AppViewModel, action: String, s: Song) {
    when (action) {
        "next" -> vm.playNext(listOf(s))
        "queue" -> vm.enqueue(listOf(s))
        "fav" -> vm.toggleFav(s)
    }
}

@Composable
fun PlayShuffleHeader(vm: AppViewModel, list: List<Song>, count: String, onSort: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(count, 13, Modifier.weight(1f), color = pal.muted)
        if (onSort != null) IconBtn(Icons.Rounded.Sort, "Sort", onSort, size = 40.dp, tint = pal.on)
        Spacer(Modifier.width(4.dp))
        IconBtn(Icons.Rounded.Shuffle, "Shuffle", { vm.player.shuffleAll(list) }, size = 40.dp, bg = pal.raised)
        Spacer(Modifier.width(8.dp))
        IconBtn(Icons.Rounded.PlayArrow, "Play", { vm.player.play(list, 0, false) }, size = 52.dp, iconSize = 28.dp, bg = pal.accent, tint = pal.onAccent, hap = Hap.Play)
    }
}

// ---- Group rows / cards ---------------------------------------------------------------------------------------
@Composable
fun GroupRow(vm: AppViewModel, g: Group, round: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val p = pal
    Row(
        Modifier.fillMaxWidth().tappable({ vm.openGroup(g.kind, g.key) }, { vm.sheet = Sheet.GroupMenu(g) })
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(52.dp).clip(artShape()).background(p.raised), contentAlignment = Alignment.Center) { Ic(icon, 24.dp, p.ink) }
        } else Art(g.art, Modifier.size(52.dp), px = 128, shape = if (round) CircleShape else artShape())
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(g.title, 15, weight = FontWeight.SemiBold)
            val sub = buildString {
                append("${g.songs.size} ${if (g.songs.size == 1) "song" else "songs"}")
                if (g.kind == Kind.Folder) { /* path shown below */ } else if (g.subtitle.isNotBlank() && g.kind != Kind.Genre && g.kind != Kind.Playlist) append(" · ${g.subtitle}")
            }
            Txt(if (g.kind == Kind.Folder) g.subtitle.ifBlank { sub } else sub, 13, color = p.muted)
        }
        IconBtn(Icons.Rounded.MoreVert, "More", { vm.sheet = Sheet.GroupMenu(g) }, size = 40.dp, iconSize = 20.dp, tint = p.muted)
    }
}

@Composable
fun AlbumCard(vm: AppViewModel, g: Group, modifier: Modifier = Modifier) {
    Column(modifier.tappable({ vm.openGroup(g.kind, g.key) }, { vm.sheet = Sheet.GroupMenu(g) }).padding(6.dp)) {
        Art(g.art, Modifier.fillMaxWidth().aspectRatio(1f), px = 400, shape = artShape(true))
        Spacer(Modifier.height(8.dp))
        Txt(g.title, 14, weight = FontWeight.SemiBold)
        Txt(g.subtitle, 12, color = pal.muted)
    }
}

@Composable
fun AlbumGrid(vm: AppViewModel, groups: List<Group>, state: LazyGridState, header: @Composable () -> Unit) {
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = LocalDock.current + 16.dp),
    ) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { header() }
        items(groups, key = { it.key }) { g -> AlbumCard(vm, g) }
    }
}

fun groupIcon(kind: Kind, key: String): androidx.compose.ui.graphics.vector.ImageVector = when {
    key == "#fav" -> Icons.Rounded.Favorite
    key == "#recent" -> Icons.Rounded.History
    key == "#top" -> Icons.Rounded.TrendingUp
    key == "#new" -> Icons.Rounded.NewReleases
    key == "#untagged" -> Icons.Rounded.Sell
    key.startsWith("#mix:") -> Icons.Rounded.AutoAwesome
    kind == Kind.Folder -> Icons.Rounded.Folder
    kind == Kind.Genre -> Icons.Rounded.Piano
    else -> Icons.Rounded.QueueMusic
}

/** First letter used by the fast scroller bubble. */
fun letterOf(s: String): String {
    val c = fold(s.trim()).firstOrNull() ?: return "#"
    return if (c.isLetter()) c.uppercase() else "#"
}
