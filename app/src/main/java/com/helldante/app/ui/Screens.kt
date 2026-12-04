@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helldante.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar

// ======================================================================= HOME
@Composable
fun HomeScreen(vm: AppViewModel, onRequestPermission: () -> Unit) {
    val state = LocalScroll.current.list("home")
    ScrollTopEffect(vm) { state.smoothTop() }
    val p = pal
    val songs = vm.songs
    val user = vm.user
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when { hour < 5 -> "Late night"; hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }

    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(top = 8.dp, bottom = LocalDock.current + 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("HellDante", 24, Modifier.weight(1f), head = true)
                IconBtn(Icons.Rounded.Insights, "Listening stats", { vm.openStats() })
                IconBtn(Icons.Rounded.FavoriteBorder, "Favorites", { vm.openGroup(Kind.Playlist, "#fav") })
                IconBtn(Icons.Rounded.Search, "Search", { vm.selectTab(Dest.Search) })
            }
        }
        if (!vm.hasPermission) {
            item {
                EmptyState(Icons.Rounded.LibraryMusic, "Let HellDante see your music",
                    "Audio access lets the app list the songs on your phone. Nothing leaves your device.",
                    Modifier.padding(top = 40.dp)) { PrimaryButton("Allow access", null, onRequestPermission) }
            }
        } else if (songs.isEmpty()) {
            item {
                if (vm.scanning || !vm.ready) EmptyState(Icons.Rounded.MusicNote, "Looking for music…", "This only takes a moment.", Modifier.padding(top = 40.dp))
                else EmptyState(Icons.Rounded.MusicOff, "No songs found",
                    "Songs shorter than ${vm.settings.minDurationSec}s and hidden folders aren't shown. You can change both in Settings.",
                    Modifier.padding(top = 40.dp)) { PrimaryButton("Scan again", Icons.Rounded.Refresh, { vm.rescan() }) }
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Txt(greeting, 30, head = true)
                    val mins = user.seconds / 60
                    Txt(
                        "${"%,d".format(songs.size)} songs" + if (mins > 0) " · ${fmtLong(mins * 60000)} listened" else "",
                        14, color = p.muted,
                    )
                }
            }
            item { QuickTiles(vm) }
            item {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Shuffle all", Icons.Rounded.Shuffle, { vm.player.shuffleAll(songs) }, Modifier.weight(1f))
                    PrimaryButton("Play all", Icons.Rounded.PlayArrow, {
                        vm.player.play(vm.sortCache["songs"]?.out ?: songs, 0, false)
                    }, Modifier.weight(1f), filled = false)
                }
            }
            if (vm.mixes.isNotEmpty()) {
                item { SectionHeader("Made for you", action = "Refresh", onAction = { vm.refreshMixes(true); vm.toast("Mixes refreshed") }) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(vm.mixes, key = { it.id }) { m -> MixCard(vm, m) }
                    }
                }
            }
            if (vm.user.events.isNotEmpty()) item { ListeningCard(vm) }
            val recent = vm.groupFor(Kind.Playlist, "#recent")?.songs?.take(15).orEmpty()
            if (recent.isNotEmpty()) {
                item { SectionHeader("Jump back in") }
                item { SongCards(vm, recent) }
            }
            val topArtists = remember(vm.lib, user.plays) {
                vm.lib.artists.sortedByDescending { g -> g.songs.sumOf { user.plays[it.key] ?: 0 } }.take(12)
            }
            if (topArtists.size > 2) {
                item { SectionHeader("Artists", action = "See all", onAction = { vm.libTab = "artists"; vm.selectTab(Dest.Library) }) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(topArtists, key = { it.key }) { g ->
                            Column(
                                Modifier.width(96.dp).tappable({ vm.openGroup(g.kind, g.key) }, { vm.sheet = Sheet.GroupMenu(g) }).padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Art(g.art, Modifier.size(84.dp), px = 256, shape = CircleShape)
                                Spacer(Modifier.height(6.dp))
                                Txt(g.title, 13, weight = FontWeight.SemiBold, align = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            val added = remember(songs) { songs.sortedByDescending { it.addedSec }.take(15) }
            item { SectionHeader("Recently added", action = "See all", onAction = { vm.openGroup(Kind.Playlist, "#new") }) }
            item { SongCards(vm, added) }
            val top = vm.groupFor(Kind.Playlist, "#top")?.songs?.take(5).orEmpty()
            if (top.isNotEmpty()) {
                item { SectionHeader("Most played", action = "See all", onAction = { vm.openGroup(Kind.Playlist, "#top") }) }
                itemsIndexed(top, key = { _, s -> "top" + s.key }) { i, s ->
                    SongRow(s, vm.player.currentKey == s.key, vm.player.isPlaying, s.key in user.favSet, vm.settings.compact,
                        { vm.tapSong(top, i) }, { vm.sheet = Sheet.SongMenu(s) },
                        subtitle = "${s.artist} · ${user.plays[s.key] ?: 0} plays")
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                    PrimaryButton("Browse all songs", Icons.Rounded.LibraryMusic, { vm.libTab = "songs"; vm.selectTab(Dest.Library) }, filled = false)
                }
            }
        }
    }
}

@Composable
private fun QuickTiles(vm: AppViewModel) {
    val p = pal
    class T(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val art: Song?, val go: () -> Unit)
    val fav = vm.groupFor(Kind.Playlist, "#fav")
    val rec = vm.groupFor(Kind.Playlist, "#recent")
    val top = vm.groupFor(Kind.Playlist, "#top")
    val newest = remember(vm.songs) { vm.songs.maxByOrNull { it.addedSec } }
    val tiles = ArrayList<T>()
    tiles.add(T("Favorites", Icons.Rounded.Favorite, fav?.songs?.firstOrNull()) { vm.openGroup(Kind.Playlist, "#fav") })
    tiles.add(T("Recently played", Icons.Rounded.History, rec?.songs?.firstOrNull()) { vm.openGroup(Kind.Playlist, "#recent") })
    tiles.add(T("Most played", Icons.Rounded.TrendingUp, top?.songs?.firstOrNull()) { vm.openGroup(Kind.Playlist, "#top") })
    tiles.add(T("Recently added", Icons.Rounded.NewReleases, newest) { vm.openGroup(Kind.Playlist, "#new") })
    vm.mixes.take(4).forEach { m -> tiles.add(T(m.title, Icons.Rounded.AutoAwesome, m.songs.firstOrNull()) { vm.openGroup(Kind.Playlist, "#" + m.id) }) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { t ->
                    Row(
                        Modifier.weight(1f).height(56.dp).clip(cardShape(0.5f)).background(p.raised).tappable(t.go),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(56.dp).background(p.surface), contentAlignment = Alignment.Center) {
                            if (t.art != null) Art(t.art, Modifier.fillMaxSize(), px = 128, shape = androidx.compose.ui.graphics.RectangleShape)
                            else Ic(t.icon, 22.dp, p.ink)
                        }
                        Txt(t.title, 13, Modifier.weight(1f).padding(horizontal = 10.dp), weight = FontWeight.SemiBold, lines = 2)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MixCard(vm: AppViewModel, m: Mix) {
    val dark = LocalIsDark.current
    val c = tileColor(m.tone, dark)
    val ink = inkOn(c)
    Box(
        Modifier.width(168.dp).height(196.dp).clip(cardShape(1f)).background(c)
            .tappable({ vm.openGroup(Kind.Playlist, "#" + m.id) }, { vm.sheet = Sheet.GroupMenu(Group(Kind.Playlist, "#" + m.id, m.title, m.subtitle, m.songs, m.songs.firstOrNull(), m.songs.sumOf { it.durationMs }, 0, 0, true)) }),
    ) {
        Art(m.songs.firstOrNull(), Modifier.align(Alignment.BottomEnd).offset(x = 22.dp, y = 14.dp).size(110.dp).rotate(14f), px = 256, shape = RoundedCornerShape(14.dp))
        Column(Modifier.padding(16.dp)) {
            Txt(m.title.uppercase(), 22, color = ink, weight = FontWeight.Black, lines = 3, spacing = 0.2f)
            Spacer(Modifier.height(4.dp))
            Txt("${m.songs.size} songs", 12, color = ink.copy(alpha = 0.8f), weight = FontWeight.Medium)
        }
        IconBtn(
            Icons.Rounded.PlayArrow, "Play ${m.title}", { vm.player.play(m.songs, 0, false) },
            Modifier.align(Alignment.BottomStart).padding(12.dp), size = 44.dp, tint = pal.onAccent, bg = pal.accent, hap = Hap.Play,
        )
    }
}

@Composable
private fun ListeningCard(vm: AppViewModel) {
    val p = pal
    val ev = vm.user.events
    val split = vm.settings.splitArtists
    val stats by produceState<Stats?>(null, ev.size, vm.songs.size) {
        value = withContext(Dispatchers.Default) { Smart.stats(ev, vm.byKey, 7, split, System.currentTimeMillis()) }
    }
    val st = stats ?: return
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(cardShape()).background(p.surface)
            .then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape()) else Modifier)
            .tappable({ vm.openStats() }).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt("THIS WEEK", 11, color = p.muted, weight = FontWeight.Bold, spacing = 1f)
            Txt(fmtLong(st.last7.sum()), 24, head = true)
            Txt(
                "${st.plays} plays" + if (st.streak > 1) " · ${st.streak}-day streak" else "", 13, color = p.muted,
            )
        }
        WeekBars(st.last7, Modifier.width(96.dp).height(52.dp))
    }
}

@Composable
fun WeekBars(values: LongArray, modifier: Modifier = Modifier) {
    val p = pal
    Canvas(modifier) {
        val n = values.size
        val top = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val slot = size.width / n
        val bw = slot * 0.6f
        for (i in 0 until n) {
            val f = (values[i] / top).coerceAtLeast(0.06f)
            val bh = size.height * f
            drawRoundRect(if (i == n - 1) p.accent else p.muted.copy(alpha = 0.45f), Offset(i * slot + (slot - bw) / 2f, size.height - bh), Size(bw, bh), CornerRadius(bw / 2f))
        }
    }
}

@Composable
private fun SongCards(vm: AppViewModel, list: List<Song>) {
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(list, key = { _, s -> s.key }) { i, s ->
            Column(Modifier.width(140.dp).tappable({ vm.tapSong(list, i) }, { vm.sheet = Sheet.SongMenu(s) }).padding(6.dp)) {
                Art(s, Modifier.size(128.dp), px = 320, shape = artShape(true))
                Spacer(Modifier.height(8.dp))
                Txt(s.title, 14, weight = FontWeight.SemiBold, color = if (vm.player.currentKey == s.key) pal.ink else pal.on)
                Txt(s.artist, 12, color = pal.muted)
            }
        }
    }
}

// ======================================================================= LIBRARY
private val tabLabels = mapOf("songs" to "Songs", "albums" to "Albums", "artists" to "Artists",
    "playlists" to "Playlists", "genres" to "Genres", "folders" to "Folders")

@Composable
fun LibraryScreen(vm: AppViewModel) {
    val tabs = vm.settings.tabs()
    val cur = if (vm.libTab in tabs) vm.libTab else tabs.first()
    val scroll = LocalScroll.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("Library", 28, Modifier.weight(1f), head = true)
            if (cur != "playlists") IconBtn(Icons.Rounded.Sort, "Sort", { vm.sheet = Sheet.Sort(cur, cur == "songs") })
            if (cur == "playlists") IconBtn(Icons.Rounded.Add, "New playlist", { vm.sheet = Sheet.NewPlaylist() })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEach { t -> Chip(tabLabels[t] ?: t, t == cur, { if (t == cur) vm.scrollTop++ else vm.libTab = t }) }
        }
        when (cur) {
            "songs" -> {
                val state = scroll.list("lib_songs")
                ScrollTopEffect(vm) { state.smoothTop() }
                val list = sortedSongs(vm, "songs", vm.songs, vm.settings.sortOf("songs"))
                if (list.isEmpty()) EmptyState(Icons.Rounded.MusicOff, "No songs yet", "Go to Home to allow access or rescan.", Modifier.padding(top = 40.dp))
                else {
                    val labelFn: ((Song) -> String)? = when (vm.settings.sortOf("songs").key) {
                        "Title" -> { s: Song -> letterOf(s.title) }
                        "Artist" -> { s: Song -> letterOf(s.artist) }
                        "Album" -> { s: Song -> letterOf(s.album) }
                        "Year" -> { s: Song -> if (s.year > 0) s.year.toString() else "–" }
                        else -> null
                    }
                    SongList(vm, list, state, headerCount = 1, label = labelFn, header = {
                        item { PlayShuffleHeader(vm, list, "${"%,d".format(list.size)} songs", { vm.sheet = Sheet.Sort("songs", true) }) }
                    })
                }
            }
            "albums" -> {
                val gs = rememberGroups(vm, vm.lib.albums, "albums")
                val state = scroll.grid("lib_albums")
                ScrollTopEffect(vm) { state.smoothTop() }
                AlbumGrid(vm, gs, state) { Txt("${gs.size} albums", 13, color = pal.muted, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) }
            }
            "artists" -> GroupList(vm, rememberGroups(vm, vm.lib.artists, "artists"), "lib_artists", round = true)
            "genres" -> GroupList(vm, rememberGroups(vm, vm.lib.genres, "genres"), "lib_genres", icon = Icons.Rounded.Piano)
            "folders" -> GroupList(vm, rememberGroups(vm, vm.lib.folders, "folders"), "lib_folders", icon = Icons.Rounded.Folder)
            "playlists" -> {
                val state = scroll.list("lib_playlists")
                ScrollTopEffect(vm) { state.smoothTop() }
                val sys = vm.virtualPlaylists()
                val mine = vm.userPlaylists()
                LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 16.dp)) {
                    items(sys, key = { it.key }) { g -> GroupRow(vm, g, icon = groupIcon(g.kind, g.key)) }
                    if (vm.mixes.isNotEmpty()) {
                        item { SectionHeader("Made for you") }
                        items(vm.mixes, key = { "m" + it.id }) { m ->
                            vm.groupFor(Kind.Playlist, "#" + m.id)?.let { g -> GroupRow(vm, g, icon = Icons.Rounded.AutoAwesome) }
                        }
                    }
                    val untagged = vm.groupFor(Kind.Playlist, "#untagged")
                    if (untagged != null && untagged.songs.isNotEmpty()) {
                        item { SectionHeader("Housekeeping") }
                        item { GroupRow(vm, untagged, icon = Icons.Rounded.Sell) }
                    }
                    item { SectionHeader("Your playlists", action = "New", onAction = { vm.sheet = Sheet.NewPlaylist() }) }
                    if (mine.isEmpty()) item { Txt("No playlists yet. Long-press any song and choose “Add to playlist”.", 13, color = pal.muted, lines = 3, modifier = Modifier.padding(horizontal = 20.dp)) }
                    items(mine, key = { "u" + it.key }) { g -> GroupRow(vm, g) }
                }
            }
        }
    }
}

@Composable
private fun rememberGroups(vm: AppViewModel, base: List<Group>, scope: String): List<Group> {
    val spec = vm.settings.sortOf(scope)
    val dep: Any? = if (spec.key == "Plays") vm.user.plays else null
    return remember(base, spec, dep) { Sorter.groups(base, spec, vm.user.plays) }
}

@Composable
private fun GroupList(vm: AppViewModel, groups: List<Group>, id: String, round: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val state = LocalScroll.current.list(id)
    ScrollTopEffect(vm) { state.smoothTop() }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 16.dp)) {
        item { Txt("${groups.size} items", 13, color = pal.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        items(groups, key = { it.key }, contentType = { "group" }) { g -> GroupRow(vm, g, round, icon) }
    }
}

// ======================================================================= DETAIL
@Composable
fun DetailScreen(vm: AppViewModel, route: Route.Detail) {
    val g = vm.groupFor(route.kind, route.key)
    val state = LocalScroll.current.list("detail_${route.kind}_${route.key}")
    val p = pal
    if (g == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            IconBtn(Icons.Rounded.ArrowBack, "Back", { vm.pop() }, Modifier.padding(8.dp))
            EmptyState(Icons.Rounded.MusicOff, "Nothing here", "This item no longer exists.")
        }
        return
    }
    val spec = vm.settings.sortOf("detail")
    val sorted = sortedSongs(vm, "detail", g.songs, spec)
    val userPlaylist = route.kind == Kind.Playlist && !g.system
    val isArtist = route.kind == Kind.Artist
    val popular = isArtist && spec.key == "Default"
    val list = if (popular) remember(sorted, vm.user.plays) { sorted.sortedByDescending { vm.user.plays[it.key] ?: 0 } } else sorted
    val albumsOfArtist = if (isArtist) remember(vm.lib, g.key) {
        vm.lib.albums.filter { a -> a.songs.any { s -> s.artists(vm.settings.splitArtists).contains(g.key) } }
    } else emptyList()
    val totalPlays = if (isArtist) g.songs.sumOf { vm.user.plays[it.key] ?: 0 } else 0

    SongList(vm, list, state, playlist = if (userPlaylist) g.key else null, numbered = popular, header = {
        item {
            if (isArtist) {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    Art(g.art, Modifier.fillMaxSize(), px = 640, shape = androidx.compose.ui.graphics.RectangleShape)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, p.bg))))
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn(Icons.Rounded.ArrowBack, "Back", { vm.pop() }, tint = Color.White, bg = Color.Black.copy(alpha = 0.35f))
                        Spacer(Modifier.weight(1f))
                        IconBtn(Icons.Rounded.MoreVert, "More", { vm.sheet = Sheet.GroupMenu(g) }, tint = Color.White, bg = Color.Black.copy(alpha = 0.35f))
                    }
                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Txt(g.title, 36, head = true, lines = 2)
                        Txt(
                            "${g.songs.size} songs" + if (totalPlays > 0) " · $totalPlays plays" else "", 13, color = p.muted,
                        )
                    }
                }
                PlayShuffleHeader(vm, list, if (popular) "Popular" else "", { vm.sheet = Sheet.Sort("detail", true) })
            } else {
                Column(Modifier.fillMaxWidth().statusBarsPadding().padding(bottom = 4.dp)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn(Icons.Rounded.ArrowBack, "Back", { vm.pop() })
                        Spacer(Modifier.weight(1f))
                        IconBtn(Icons.Rounded.MoreVert, "More", { vm.sheet = Sheet.GroupMenu(g) })
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (route.kind == Kind.Genre || route.kind == Kind.Folder || g.system || userPlaylist) {
                            val mixTone = vm.mixes.firstOrNull { "#" + it.id == route.key }?.tone
                            val tile = if (mixTone != null) tileColor(mixTone, LocalIsDark.current) else p.raised
                            Box(Modifier.size(120.dp).clip(artShape(true)).background(tile), contentAlignment = Alignment.Center) {
                                if (g.art != null && !g.system) Art(g.art, Modifier.fillMaxSize(), px = 400, shape = artShape(true))
                                else Ic(groupIcon(route.kind, route.key), 44.dp, if (mixTone != null) inkOn(tile) else p.ink)
                            }
                        } else {
                            Art(g.art, Modifier.size(190.dp), px = 640, shape = artShape(true))
                        }
                        Spacer(Modifier.height(14.dp))
                        Txt(g.title, 26, head = true, lines = 2, align = TextAlign.Center)
                        val year = g.songs.maxOfOrNull { it.year } ?: 0
                        val sub = listOfNotNull(
                            g.subtitle.takeIf { it.isNotBlank() && route.kind == Kind.Album },
                            year.takeIf { it > 0 && route.kind == Kind.Album }?.toString(),
                            "${g.songs.size} songs", fmtLong(g.totalMs),
                        ).joinToString(" · ")
                        Txt(sub, 13, color = p.muted, lines = 2, align = TextAlign.Center)
                        if (g.system && g.subtitle.isNotBlank() && route.key.startsWith("#mix:"))
                            Txt(g.subtitle, 13, color = p.muted, lines = 2, align = TextAlign.Center)
                    }
                    PlayShuffleHeader(vm, list, "", { vm.sheet = Sheet.Sort("detail", true) })
                }
            }
        }
        if (albumsOfArtist.size > 1) {
            item {
                Column {
                    SectionHeader("Albums")
                    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) {
                        items(albumsOfArtist, key = { it.key }) { a -> AlbumCard(vm, a, Modifier.width(150.dp)) }
                    }
                    SectionHeader(if (popular) "Popular" else "Songs")
                }
            }
        }
        if (list.isEmpty()) item {
            EmptyState(Icons.Rounded.MusicOff, "No songs yet",
                if (userPlaylist) "Long-press a song anywhere and choose “Add to playlist”." else "Play something and it will show up here.")
        }
    })
}

// ======================================================================= SEARCH
@Composable
fun SearchScreen(vm: AppViewModel) {
    val p = pal
    val state = LocalScroll.current.list("search")
    ScrollTopEffect(vm) { state.smoothTop() }
    val q = vm.query
    val songs = vm.songs
    val results by produceState(emptyList<Song>() to emptyList<Group>(), q, songs, vm.lib) {
        if (q.isBlank()) { value = emptyList<Song>() to emptyList(); return@produceState }
        delay(120)
        value = withContext(Dispatchers.Default) {
            val f = fold(q.trim())
            val parts = f.split(" ").filter { it.isNotEmpty() }
            val s = songs.filter { x -> parts.all { it in x.search } }.take(150)
            val g = (vm.lib.artists + vm.lib.albums).filter { x -> parts.all { it in fold(x.title + " " + x.subtitle) } }.take(12)
            s to g
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 16.dp)) {
        item {
            Column(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Txt("Search", 28, head = true)
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(cardShape(0.7f)).background(p.raised)
                        .then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape(0.7f)) else Modifier)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ic(Icons.Rounded.Search, 20.dp, p.muted)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        BasicTextField(
                            q, { vm.query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            textStyle = TextStyle(color = p.on, fontSize = 16.sp, fontFamily = th.font),
                            cursorBrush = SolidColor(p.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        )
                        if (q.isEmpty()) Txt("Songs, artists, albums, genres", 16, color = p.muted)
                    }
                    if (q.isNotEmpty()) IconBtn(Icons.Rounded.Close, "Clear", { vm.query = "" }, size = 28.dp, iconSize = 18.dp, tint = p.muted)
                }
            }
        }
        if (q.isBlank()) {
            item { SectionHeader("Browse all") }
            class Tl(val title: String, val count: String, val art: Song?, val go: () -> Unit)
            val tiles = ArrayList<Tl>()
            tiles.add(Tl("Albums", "${vm.lib.albums.size}", vm.lib.albums.firstOrNull()?.art) { vm.libTab = "albums"; vm.selectTab(Dest.Library) })
            tiles.add(Tl("Artists", "${vm.lib.artists.size}", vm.lib.artists.firstOrNull()?.art) { vm.libTab = "artists"; vm.selectTab(Dest.Library) })
            tiles.add(Tl("Genres", "${vm.lib.genres.size}", vm.lib.genres.firstOrNull()?.art) { vm.libTab = "genres"; vm.selectTab(Dest.Library) })
            tiles.add(Tl("Folders", "${vm.lib.folders.size}", vm.lib.folders.firstOrNull()?.art) { vm.libTab = "folders"; vm.selectTab(Dest.Library) })
            vm.lib.genres.sortedByDescending { it.songs.size }.take(10).forEach { g ->
                tiles.add(Tl(g.title, "${g.songs.size} songs", g.art) { vm.openGroup(Kind.Genre, g.key) })
            }
            val rows = tiles.chunked(2)
            items(rows.size, key = { "tile$it" }) { i ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows[i].forEachIndexed { j, t -> BrowseTile(t.title, t.count, i * 2 + j, t.art, t.go, Modifier.weight(1f)) }
                    if (rows[i].size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            val (ss, gs) = results
            if (gs.isNotEmpty()) {
                item { SectionHeader("Artists & albums") }
                items(gs, key = { it.kind.name + it.key }) { g -> GroupRow(vm, g, round = g.kind == Kind.Artist) }
            }
            if (ss.isNotEmpty()) {
                item { SectionHeader("Songs") }
                itemsIndexed(ss, key = { _, s -> "s" + s.key }) { i, s ->
                    SongRow(s, vm.player.currentKey == s.key, vm.player.isPlaying, s.key in vm.user.favSet, vm.settings.compact,
                        { vm.tapSong(ss, i) }, { vm.sheet = Sheet.SongMenu(s) })
                }
            }
            if (ss.isEmpty() && gs.isEmpty()) item { EmptyState(Icons.Rounded.SearchOff, "No matches", "Try fewer words or a different spelling.") }
        }
    }
}
