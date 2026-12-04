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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helldante.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun fmtHour(h: Int): String {
    val ap = if (h < 12) "AM" else "PM"
    val hh = if (h % 12 == 0) 12 else h % 12
    return "$hh $ap"
}

@Composable
fun StatsScreen(vm: AppViewModel) {
    val p = pal
    val state = LocalScroll.current.list("stats")
    var range by remember { mutableIntStateOf(7) }
    val ev = vm.user.events
    val split = vm.settings.splitArtists
    val stats by produceState<Stats?>(null, range, ev.size, vm.songs.size) {
        value = withContext(Dispatchers.Default) { Smart.stats(ev, vm.byKey, range, split, System.currentTimeMillis()) }
    }
    val st = stats

    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = LocalDock.current + 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Rounded.ArrowBack, "Back", { vm.pop() })
                Txt("Your listening", 20, Modifier.weight(1f).padding(start = 4.dp), head = true)
            }
        }
        if (ev.isEmpty() || st == null) {
            item {
                EmptyState(
                    Icons.Rounded.Insights, "No listening history yet",
                    "Play some music and this page fills in: top artists and songs, when you listen, streaks, and what you skip. It all stays on this phone.",
                    Modifier.padding(top = 48.dp),
                )
            }
            return@LazyColumn
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("7 days", range == 7, { range = 7 })
                Chip("30 days", range == 30, { range = 30 })
                Chip("All time", range == 0, { range = 0 })
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Txt("You listened for", 18, color = p.muted, weight = FontWeight.Medium)
                Txt("${"%,d".format(st.listenedMs / 60000)}", 56, color = p.ink, head = true)
                Txt(
                    "minutes " + when (range) { 7 -> "in the last 7 days"; 30 -> "in the last 30 days"; else -> "since you started" },
                    18, color = p.muted, weight = FontWeight.Medium,
                )
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("Plays", "${st.plays}", Modifier.weight(1f))
                StatPill("Songs", "${st.unique}", Modifier.weight(1f))
                StatPill("New finds", "${st.discoveries}", Modifier.weight(1f))
                StatPill("Skipped", "${st.skips}", Modifier.weight(1f))
            }
        }
        if (st.streak > 0) {
            item {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ic(Icons.Rounded.LocalFireDepartment, 22.dp, p.ink)
                    Spacer(Modifier.width(8.dp))
                    Txt("${st.streak}-day listening streak", 15, weight = FontWeight.SemiBold)
                }
            }
        }

        if (st.topArtists.isNotEmpty()) {
            item { SectionHeader("Top artists") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(st.topArtists, key = { _, a -> a.name }) { i, a ->
                        Box(
                            Modifier.width(170.dp).height(214.dp).clip(artShape(true)).background(p.raised)
                                .tappable({ vm.openGroup(Kind.Artist, a.name) }),
                        ) {
                            Art(a.art, Modifier.fillMaxSize(), px = 400, shape = androidx.compose.ui.graphics.RectangleShape)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))))
                            Txt("${i + 1}", 40, Modifier.padding(start = 14.dp, top = 8.dp), color = Color.White, head = true)
                            Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                Txt(a.name, 15, color = Color.White, weight = FontWeight.Bold)
                                Txt("${fmtLong(a.ms)}", 12, color = Color.White.copy(alpha = 0.8f))
                            }
                        }
                    }
                }
            }
        }

        if (st.topSongs.isNotEmpty()) {
            item { SectionHeader("Top songs") }
            val songs = st.topSongs.map { it.song }
            itemsIndexed(st.topSongs, key = { _, s -> "ts" + s.song.key }) { i, s ->
                SongRow(
                    s.song, vm.player.currentKey == s.song.key, vm.player.isPlaying, s.song.key in vm.user.favSet, vm.settings.compact,
                    { vm.tapSong(songs, i) }, { vm.sheet = Sheet.SongMenu(s.song) },
                    subtitle = "${s.song.artist} · ${s.plays} ${if (s.plays == 1) "play" else "plays"}", rank = i + 1, showTag = false,
                )
            }
        }

        if (st.topGenres.isNotEmpty()) {
            item { SectionHeader("Top genres") }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val top = st.topGenres.first().second.coerceAtLeast(1)
                    st.topGenres.forEach { (g, n) ->
                        Column {
                            Row {
                                Txt(g, 14, Modifier.weight(1f), weight = FontWeight.SemiBold)
                                Txt("$n", 13, color = p.muted)
                            }
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(p.raised)) {
                                Box(Modifier.fillMaxWidth(n.toFloat() / top).fillMaxHeight().background(p.accent))
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("When you listen") }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                val peak = st.peakHour
                if (peak >= 0) Txt("Most plays around ${fmtHour(peak)}", 14, color = p.muted)
                Spacer(Modifier.height(10.dp))
                BarChart(st.hours.map { it.toFloat() }, peak, Modifier.fillMaxWidth().height(72.dp))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach { Txt(it, 11, Modifier.weight(1f), color = p.muted) }
                }
                Spacer(Modifier.height(18.dp))
                val wd = st.weekdays
                var best = 0
                for (i in wd.indices) if (wd[i] > wd[best]) best = i
                BarChart(wd.map { it.toFloat() }, if (st.plays > 0) best else -1, Modifier.fillMaxWidth().height(56.dp))
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach { Txt(it, 11, Modifier.weight(1f), color = p.muted) }
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("Stats are worked out on this phone from your own listening log. Nothing is uploaded.", 12, color = p.muted, lines = 3)
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Clear listening history", Icons.Rounded.DeleteSweep, {
                    vm.sheet = Sheet.Confirm("Clear listening history?", "Stats and mixes based on it reset. Favorites, playlists and play counts stay.", "Clear") {
                        vm.user.clearEvents(); vm.refreshMixes(true)
                    }
                }, filled = false)
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    val p = pal
    Column(
        modifier.clip(cardShape(0.7f)).background(p.surface).then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape(0.7f)) else Modifier)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(value, 20, head = true)
        Txt(label, 11, color = p.muted)
    }
}

@Composable
private fun BarChart(values: List<Float>, highlight: Int, modifier: Modifier = Modifier) {
    val p = pal
    Canvas(modifier) {
        val n = values.size
        val top = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
        val slot = size.width / n
        val bw = slot * 0.64f
        for (i in 0 until n) {
            val bh = (size.height * (values[i] / top)).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                if (i == highlight) p.accent else p.muted.copy(alpha = 0.4f),
                Offset(i * slot + (slot - bw) / 2f, size.height - bh), Size(bw, bh), CornerRadius(bw / 3f),
            )
        }
    }
}
