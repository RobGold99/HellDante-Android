@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import android.media.audiofx.Visualizer
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.helldante.app.data.*
import com.helldante.app.player.Bridge
import com.helldante.app.player.PlayerController
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.max

fun tintBg(argb: Int, dark: Boolean): Color {
    val hsl = FloatArray(3); ColorUtils.colorToHSL(argb, hsl)
    hsl[1] = hsl[1].coerceIn(0.12f, 0.5f); hsl[2] = if (dark) 0.16f else 0.9f
    return Color(ColorUtils.HSLToColor(hsl))
}

private fun tintAccent(argb: Int, dark: Boolean): Color {
    val hsl = FloatArray(3); ColorUtils.colorToHSL(argb, hsl)
    hsl[1] = hsl[1].coerceIn(0.45f, 0.85f); hsl[2] = if (dark) 0.68f else 0.36f
    return Color(ColorUtils.HSLToColor(hsl))
}

@Composable
fun NowPlaying(
    vm: AppViewModel, collapse: () -> Unit, dragState: DraggableState, onStop: suspend (Float) -> Unit,
    micGranted: Boolean, requestMic: () -> Unit,
) {
    val pc = vm.player
    val st = vm.settings
    val song = vm.songOf(pc.currentKey) ?: return
    val ctx = LocalContext.current
    val dark = LocalIsDark.current
    val p = pal
    val h = LocalHaptics.current

    val tint by produceState(ArtStore.peek(song, 128)?.color ?: 0, song.id) { value = ArtStore.load(ctx, song, 128).color }
    val useAlbum = st.npColor == "album" && tint != 0
    val bg by animateColorAsState(if (useAlbum) tintBg(tint, dark) else p.bg, tween(450), label = "npbg")
    val accent by animateColorAsState(if (useAlbum) tintAccent(tint, dark) else p.accent, tween(450), label = "npac")
    val on = if (bg.luminance() > 0.5f) Color(0xFF111111) else Color(0xFFF5F5F5)
    val muted = on.copy(alpha = 0.62f)
    val onAccent = if (accent.luminance() > 0.5f) Color(0xFF101010) else Color.White
    val track = on.copy(alpha = 0.16f)
    val style = st.npStyle
    val poster = style == "poster"
    val pager = rememberQueuePager(pc)

    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(pc.isPlaying, style) {
        if (style == "vinyl" && pc.isPlaying) {
            var last = withFrameNanos { it }
            while (true) { val n = withFrameNanos { it }; angle = (angle + (n - last) / 1e9f * 36f) % 360f; last = n }
        }
    }
    var flash by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    LaunchedEffect(flash) { if (flash != null) { delay(650); flash = null } }

    BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
    val compact = maxHeight < 680.dp
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).draggable(dragState, Orientation.Vertical, onDragStopped = { v -> onStop(v) })) {
            if (!poster) NpHeader(vm, song, collapse, on, Color.Transparent)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier.fillMaxSize().pointerInput(st.doubleTapSeek, st.seekStep) {
                        val onDouble: ((Offset) -> Unit)? = if (st.doubleTapSeek) ({ o: Offset ->
                            val back = o.x < size.width / 2f
                            pc.seekBy(if (back) -st.seekStep * 1000L else st.seekStep * 1000L)
                            h.fire(Hap.Gesture)
                            flash = back to (if (back) "-${st.seekStep}s" else "+${st.seekStep}s")
                        }) else null
                        detectTapGestures(onDoubleTap = onDouble, onTap = { h.fire(Hap.Play); pc.toggle() })
                    }
                ) {
                    Stage(vm, style, pager, on, accent, angle = { angle }, micGranted, requestMic)
                }
                if (poster) NpHeader(vm, song, collapse, Color.White, Color.Black.copy(alpha = 0.35f), Modifier.align(Alignment.TopCenter))
                flash?.let { (back, txt) ->
                    Row(
                        Modifier.align(if (back) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 28.dp)
                            .clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ic(if (back) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, 20.dp, Color.White)
                        Spacer(Modifier.width(6.dp))
                        Txt(txt, 16, color = Color.White, weight = FontWeight.Bold)
                    }
                }
            }
            if (style != "minimal") TitleBlock(vm, song, on, muted, collapse, compact, st.formatTags)
        }
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 10.dp)) {
            val dur = pc.durationMs.takeIf { it > 0 } ?: song.durationMs
            SeekBar({ pc.positionMs }, dur, accent, if (st.waveSeek) on.copy(alpha = 0.22f) else track, { pc.seekTo(it) }, wave = st.waveSeek, seed = song.key)
            TimeRow(pc, st, dur, muted)
            Spacer(Modifier.height(6.dp))
            Controls(pc, st, on, accent, onAccent, compact)
            Spacer(Modifier.height(8.dp))
            Footer(vm, song, on, muted, accent)
        }
    }
    }
}

@Composable
private fun NpHeader(vm: AppViewModel, song: Song, collapse: () -> Unit, ink: Color, bg: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Rounded.KeyboardArrowDown, "Collapse", collapse, tint = ink, bg = bg)
        Txt("Now playing", 13, Modifier.weight(1f), color = ink.copy(alpha = 0.7f), weight = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center)
        IconBtn(Icons.Rounded.MoreVert, "More", { vm.sheet = Sheet.SongMenu(song) }, tint = ink, bg = bg)
    }
}

@Composable
private fun TitleBlock(vm: AppViewModel, song: Song, on: Color, muted: Color, collapse: () -> Unit, compact: Boolean, tags: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (compact) 8.dp else 14.dp)) {
        Txt(song.title, if (compact) 22 else 26, color = on, head = true, lines = 2)
        Spacer(Modifier.height(4.dp))
        Txt(song.artist, 17, Modifier.clip(cardShape(0.4f)).tappable({
            song.artists(vm.settings.splitArtists).firstOrNull()?.let { vm.openGroup(Kind.Artist, it); collapse() }
        }), color = muted, weight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Txt(song.album, 13, Modifier.weight(1f, fill = false), color = muted.copy(alpha = 0.8f))
            if (tags && song.quality != Quality.Unknown) {
                Spacer(Modifier.width(8.dp))
                QualityTag(song, Modifier.tappable({ vm.sheet = Sheet.Info(song) }), long = true, color = muted)
            }
        }
    }
}

@Composable
private fun TimeRow(pc: PlayerController, st: Settings, dur: Long, muted: Color) {
    val sec by remember { derivedStateOf { pc.positionMs / 1000 } }
    Row(Modifier.fillMaxWidth()) {
        Txt(fmtTime(sec * 1000), 12, color = muted)
        Spacer(Modifier.weight(1f))
        Txt(
            if (st.timeRemaining) "-" + fmtTime(max(0L, dur - sec * 1000)) else fmtTime(dur), 12,
            Modifier.clip(cardShape(0.3f)).tappable({ st.timeRemaining = !st.timeRemaining }).padding(horizontal = 4.dp), color = muted,
        )
    }
}

@Composable
private fun Controls(pc: PlayerController, st: Settings, on: Color, accent: Color, onAccent: Color, compact: Boolean) {
    val round = th.radius >= 20
    val playShape = if (th.squircle) RoundedCornerShape(24.dp) else if (round) CircleShape else RoundedCornerShape((th.radius + 6).dp)
    val ringMod = if (th.ring) Modifier.border(1.dp, on.copy(alpha = 0.22f), CircleShape) else Modifier
    val big = if (compact) 64.dp else 72.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Rounded.Shuffle, "Shuffle", { pc.toggleShuffle() }, tint = if (pc.shuffle) accent else on.copy(alpha = 0.6f))
        IconBtn(Icons.Rounded.SkipPrevious, "Previous", { pc.prev() }, ringMod, size = 56.dp, iconSize = 30.dp, tint = on, hap = Hap.Play,
            onLong = { pc.seekBy(-st.seekStep * 1000L) })
        Box(
            Modifier.size(big).clip(playShape).background(accent).bounce({ pc.toggle() }, { pc.stop() }, Hap.Play, 0.9f)
                .semantics { contentDescription = "Play or pause" },
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(pc.wantsPlay, animationSpec = tween(120), label = "pp") { playing ->
                Ic(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 36.dp, onAccent)
            }
        }
        IconBtn(Icons.Rounded.SkipNext, "Next", { pc.next() }, ringMod, size = 56.dp, iconSize = 30.dp, tint = on, hap = Hap.Play,
            onLong = { pc.seekBy(st.seekStep * 1000L) })
        IconBtn(
            if (pc.repeat == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            "Repeat", { pc.cycleRepeat() },
            tint = if (pc.repeat != androidx.media3.common.Player.REPEAT_MODE_OFF) accent else on.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun Footer(vm: AppViewModel, song: Song, on: Color, muted: Color, accent: Color) {
    val fav = song.key in vm.user.favSet
    val pc = vm.player
    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconBtn(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorite", { vm.toggleFav(song) }, tint = if (fav) accent else muted)
        IconBtn(Icons.Rounded.PlaylistAdd, "Add to playlist", { vm.sheet = Sheet.AddTo(listOf(song)) }, tint = muted)
        Box(
            Modifier.height(44.dp).clip(CircleShape).tappable({
                val next = speeds[(speeds.indexOf(pc.speed).let { if (it < 0) 1 else it } + 1) % speeds.size]
                pc.setSpeed(next); vm.settings.speed = (next * 100).toInt()
            }, { pc.setSpeed(1f); vm.settings.speed = 100 }).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Txt("${"%.2f".format(pc.speed).trimEnd('0').trimEnd('.')}×", 14, color = if (pc.speed != 1f) accent else muted, weight = FontWeight.Bold) }
        IconBtn(Icons.Rounded.QueueMusic, "Queue", { vm.sheet = Sheet.Queue }, tint = muted)
    }
}

// ---- Stage styles ---------------------------------------------------------------------------------------------
@Composable
private fun Stage(
    vm: AppViewModel, style: String, pager: androidx.compose.foundation.pager.PagerState,
    on: Color, accent: Color, angle: () -> Float, micGranted: Boolean, requestMic: () -> Unit,
) {
    val pc = vm.player
    @Composable
    fun Pages(modifier: Modifier, content: @Composable (Song?, Boolean) -> Unit) {
        HorizontalPager(
            state = pager, modifier = modifier, userScrollEnabled = vm.settings.swipeArt,
            pageSpacing = 8.dp, beyondViewportPageCount = 1,
            key = { i -> "${pc.queueKeys.getOrNull(i)}#$i" },
        ) { page -> content(pc.queueKeys.getOrNull(page)?.let { vm.byKey[it] }, page == pager.currentPage) }
    }
    when (style) {
        "vinyl" -> Pages(Modifier.fillMaxSize()) { s, active -> VinylPage(s, active, angle) }
        "minimal" -> Pages(Modifier.fillMaxSize()) { s, _ ->
            if (s != null) Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.Bottom) {
                Art(s, Modifier.size(72.dp), px = 256, shape = artShape(true))
                Spacer(Modifier.height(20.dp))
                Txt(s.title, 40, color = on, head = true, lines = 4)
                Spacer(Modifier.height(8.dp))
                Txt(s.artist, 18, color = on.copy(alpha = 0.65f), weight = FontWeight.Medium)
                Txt(s.album, 14, color = on.copy(alpha = 0.5f))
            }
        }
        "poster" -> Pages(Modifier.fillMaxSize()) { s, _ ->
            Art(s, Modifier.fillMaxSize(), px = 900, shape = RoundedCornerShape(bottomStart = (th.radius + 10).dp, bottomEnd = (th.radius + 10).dp))
        }
        "spectrum" -> Column(Modifier.fillMaxSize()) {
            Pages(Modifier.weight(1f).fillMaxWidth()) { s, active -> CoverPage(s, active && pc.wantsPlay, 0.62f) }
            Box(Modifier.fillMaxWidth().height(110.dp).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                if (micGranted) SpectrumBars(pc.isPlaying, accent, Modifier.fillMaxSize())
                else Box(Modifier.clip(CircleShape).background(on.copy(alpha = 0.12f)).tappable(requestMic).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Txt("Allow audio access to enable the visualizer", 13, color = on, weight = FontWeight.SemiBold)
                }
            }
        }
        else -> Pages(Modifier.fillMaxSize()) { s, active -> CoverPage(s, active && pc.wantsPlay, 1f) }
    }
}

@Composable
private fun CoverPage(s: Song?, playing: Boolean, fraction: Float) {
    val sc by animateFloatAsState(if (playing) 1f else 0.93f, tween(300), label = "cover")
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight) * fraction
            Art(s, Modifier.size(side).graphicsLayer { scaleX = sc; scaleY = sc }, px = 900, shape = artShape(true))
        }
    }
}

@Composable
private fun VinylPage(s: Song?, active: Boolean, angle: () -> Float) {
    Box(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            Box(
                Modifier.size(side).graphicsLayer { rotationZ = if (active) angle() else 0f }
                    .clip(CircleShape).background(Color(0xFF0D0D0D)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2f
                    for (f in listOf(0.96f, 0.88f, 0.8f, 0.72f, 0.64f, 0.56f)) {
                        drawCircle(Color.White.copy(alpha = 0.06f), r * f, style = Stroke(1.dp.toPx()))
                    }
                }
                Art(s, Modifier.size(side * 0.42f), px = 400, shape = CircleShape)
                Box(Modifier.size(side * 0.035f).clip(CircleShape).background(Color(0xFF0D0D0D)))
            }
        }
    }
}

@Composable
private fun SpectrumBars(active: Boolean, color: Color, modifier: Modifier) {
    var bars by remember { mutableStateOf(FloatArray(32)) }
    DisposableEffect(active) {
        var viz: Visualizer? = null
        if (active && Bridge.audioSessionId != 0) {
            try {
                val v = Visualizer(Bridge.audioSessionId)
                v.setCaptureSize(1024)
                v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(vz: Visualizer?, wf: ByteArray?, rate: Int) {}
                    override fun onFftDataCapture(vz: Visualizer?, fft: ByteArray?, rate: Int) {
                        if (fft == null) return
                        val n = fft.size / 2
                        val out = FloatArray(32)
                        for (b in 0 until 32) {
                            // log-spaced buckets over the lower ~2/3 of the spectrum
                            val from = (Math.pow(n * 0.66, b / 32.0)).toInt().coerceIn(1, n - 1)
                            val to = (Math.pow(n * 0.66, (b + 1) / 32.0)).toInt().coerceIn(from + 1, n)
                            var m = 0f
                            for (i in from until to) m = max(m, hypot(fft[2 * i].toFloat(), fft[2 * i + 1].toFloat()))
                            out[b] = (m / 90f).coerceIn(0f, 1f)
                        }
                        val old = bars
                        bars = FloatArray(32) { max(out[it], old[it] * 0.82f) }
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                v.setEnabled(true)
                viz = v
            } catch (e: Exception) { viz = null }
        }
        onDispose { try { viz?.setEnabled(false); viz?.release() } catch (_: Exception) {} }
    }
    Canvas(modifier) {
        val gap = 4.dp.toPx()
        val w = (size.width - gap * 31) / 32f
        for (i in 0 until 32) {
            val hgt = (size.height * bars[i]).coerceAtLeast(4.dp.toPx())
            drawRoundRect(color, Offset(i * (w + gap), size.height - hgt), Size(w, hgt), CornerRadius(w / 2))
        }
    }
}
