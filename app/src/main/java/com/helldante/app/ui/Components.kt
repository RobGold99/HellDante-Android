@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helldante.app.data.*
import com.helldante.app.player.PlayerController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

val LocalHaptics = staticCompositionLocalOf<Haptics> { error("no haptics") }
val LocalDock = compositionLocalOf { 0.dp }

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun fmtLong(ms: Long): String {
    val m = ms / 60000
    return if (m >= 60) "${m / 60} hr ${m % 60} min" else "$m min"
}

@Composable
fun Txt(
    text: String, size: Int, modifier: Modifier = Modifier, color: Color = pal.on,
    weight: FontWeight = FontWeight.Normal, lines: Int = 1, align: TextAlign? = null,
    head: Boolean = false, spacing: Float = 0f,
) {
    val t = th
    Text(
        text, modifier, color = color, fontSize = size.sp, fontFamily = t.font,
        fontWeight = if (head) t.head else weight, maxLines = lines, overflow = TextOverflow.Ellipsis,
        textAlign = align, letterSpacing = spacing.sp, lineHeight = (size * 1.22f).sp,
    )
}

@Composable
fun Ic(v: ImageVector, size: Dp = 22.dp, tint: Color = pal.on, modifier: Modifier = Modifier) {
    Icon(imageVector = v, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

@Composable
fun Modifier.bounce(onClick: () -> Unit, onLong: (() -> Unit)? = null, hap: Hap = Hap.Tap, scale: Float = 0.92f): Modifier {
    val h = LocalHaptics.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scale else 1f, spring(0.55f, 600f), label = "bounce")
    return this
        .graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(
            interactionSource = src, indication = null,
            onLongClick = onLong?.let { f -> { h.fire(Hap.Heavy); f() } },
            onClick = { h.fire(hap); onClick() },
        )
}

@Composable
fun Modifier.tappable(onClick: () -> Unit, onLong: (() -> Unit)? = null, hap: Hap = Hap.Tap): Modifier {
    val h = LocalHaptics.current
    return this.combinedClickable(
        onLongClick = onLong?.let { f -> { h.fire(Hap.Heavy); f() } },
        onClick = { h.fire(hap); onClick() },
    )
}

@Composable
fun IconBtn(
    icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    size: Dp = 44.dp, iconSize: Dp = 22.dp, tint: Color = pal.on, bg: Color = Color.Transparent,
    hap: Hap = Hap.Tap, onLong: (() -> Unit)? = null, shape: Shape = CircleShape,
) {
    Box(
        modifier.size(size).clip(shape).background(bg).bounce(onClick, onLong, hap)
            .semantics { contentDescription = desc; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Ic(icon, iconSize, tint) }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val p = pal
    val x by animateFloatAsState(if (on) 1f else 0f, spring(1f, 700f), label = "toggle")
    val r = minOf(th.radius, 15)
    Box(
        Modifier.width(50.dp).height(30.dp).clip(RoundedCornerShape(r.dp))
            .background(lerp(p.raised, p.accent, x))
            .then(if (th.outlined) Modifier.border(1.dp, p.line, RoundedCornerShape(r.dp)) else Modifier)
            .tappable({ onChange(!on) })
            .semantics { role = Role.Switch }
    ) {
        Box(
            Modifier.offset { IntOffset((3.dp.toPx() + 20.dp.toPx() * x).roundToInt(), 0) }
                .align(Alignment.CenterStart).size(24.dp)
                .clip(RoundedCornerShape(maxOf(r - 3, 0).dp))
                .background(lerp(p.muted, p.onAccent, x))
        )
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = pal
    val shape = cardShape(0.6f)
    Row(modifier.fillMaxWidth().clip(shape).background(p.raised).padding(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            val bg by animateColorAsState(if (on) p.accent else Color.Transparent, tween(160), label = "seg")
            Box(
                Modifier.weight(1f).clip(cardShape(0.5f)).background(bg).tappable({ onPick(v) }).padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Txt(label, 13, color = if (on) p.onAccent else p.muted, weight = FontWeight.SemiBold, align = TextAlign.Center) }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null) {
    val p = pal
    val bg by animateColorAsState(if (selected) p.accent else p.raised, tween(160), label = "chip")
    val fg = if (selected) p.onAccent else p.muted
    Row(
        Modifier.clip(cardShape(0.7f)).background(bg).tappable(onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Ic(icon, 16.dp, fg)
        Txt(label, 13, color = fg, weight = FontWeight.SemiBold)
    }
}

@Composable
fun PrimaryButton(label: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true) {
    val p = pal
    Row(
        modifier.clip(cardShape(0.7f)).background(if (filled) p.accent else p.raised)
            .then(if (!filled && th.outlined) Modifier.border(1.dp, p.line, cardShape(0.7f)) else Modifier)
            .bounce(onClick, scale = 0.96f).padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val c = if (filled) p.onAccent else p.on
        if (icon != null) { Ic(icon, 20.dp, c); Spacer(Modifier.width(8.dp)) }
        Txt(label, 14, color = c, weight = FontWeight.Bold)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, 19, Modifier.weight(1f), head = true)
        if (action != null && onAction != null) {
            Box(Modifier.clip(cardShape(0.5f)).tappable(onAction).padding(horizontal = 8.dp, vertical = 6.dp)) {
                Txt(action, 13, color = pal.muted, weight = FontWeight.SemiBold)
            }
        }
    }
}

// ---- Artwork --------------------------------------------------------------------------------------------------
@Composable
fun Art(song: Song?, modifier: Modifier = Modifier, px: Int = 256, shape: Shape = artShape()) {
    val ctx = LocalContext.current
    val res by produceState<ArtStore.Art?>(ArtStore.peek(song, px), song?.id, px) {
        value = if (song == null) null else ArtStore.load(ctx, song, px)
    }
    Box(modifier.clip(shape).background(pal.raised), contentAlignment = Alignment.Center) {
        val b = res?.bitmap
        if (b != null) Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Ic(Icons.Rounded.MusicNote, 24.dp, pal.muted.copy(alpha = 0.6f))
    }
}

@Composable
fun EqBars(color: Color, active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(430, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(610, easing = LinearEasing), RepeatMode.Reverse), label = "c")
    Canvas(modifier.size(18.dp)) {
        val w = size.width / 5f
        val hs = if (active) listOf(a, b, c) else listOf(0.4f, 0.4f, 0.4f)
        hs.forEachIndexed { i, h ->
            val bh = size.height * h
            drawRoundRect(color, Offset(i * 2 * w, size.height - bh), Size(w, bh), CornerRadius(w / 2))
        }
    }
}

// ---- Format / quality tag -------------------------------------------------------------------------------------
/** Small boxed tag such as FLAC or MP3 · 320. Lossless and hi-res get the accent, everything else stays quiet. */
@Composable
fun QualityTag(song: Song, modifier: Modifier = Modifier, long: Boolean = false, color: Color = pal.muted) {
    val q = song.quality
    val strong = q == Quality.HiRes || q == Quality.Lossless
    val c = if (strong) pal.ink else color
    val label = if (long) song.qualityLine() else if (q == Quality.HiRes) "${song.format} HI-RES" else song.format
    Box(
        modifier.clip(RoundedCornerShape(4.dp)).border(1.dp, c.copy(alpha = if (strong) 0.9f else 0.55f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    ) { Txt(label, 10, color = c, weight = FontWeight.Bold, spacing = 0.3f) }
}

// ---- Song row -------------------------------------------------------------------------------------------------
@Composable
fun SongRow(
    song: Song, current: Boolean, playing: Boolean, fav: Boolean, compact: Boolean,
    onClick: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null,
    rank: Int = 0, showTag: Boolean = true,
) {
    val p = pal
    val artSize = if (compact) 42.dp else 52.dp
    val card = th.cards
    val rowShape = cardShape(0.7f)
    Row(
        modifier.fillMaxWidth()
            .padding(horizontal = if (card) 12.dp else 0.dp, vertical = if (card) 3.dp else 0.dp)
            .then(if (card) Modifier.clip(rowShape).background(if (current) p.raised else p.surface) else Modifier)
            .tappable(onClick, onMore)
            .padding(horizontal = if (card) 10.dp else 20.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank > 0) Txt("$rank", 15, Modifier.width(28.dp), color = if (current) p.ink else p.muted, weight = FontWeight.Bold)
        Box(Modifier.size(artSize)) {
            Art(song, Modifier.fillMaxSize(), px = 128)
            if (current) Box(Modifier.fillMaxSize().clip(artShape()).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                EqBars(Color.White, playing)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(song.title, 15, color = if (current) p.ink else p.on, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showTag && (song.quality == Quality.Lossless || song.quality == Quality.HiRes)) {
                    QualityTag(song); Spacer(Modifier.width(6.dp))
                }
                Txt(subtitle ?: "${song.artist} · ${fmtTime(song.durationMs)}", 13, Modifier.weight(1f, fill = false), color = p.muted)
            }
        }
        if (fav) Ic(Icons.Rounded.Favorite, 16.dp, p.ink, Modifier.padding(horizontal = 6.dp))
        IconBtn(Icons.Rounded.MoreVert, "More", onMore, size = 40.dp, iconSize = 20.dp, tint = p.muted)
    }
}

/**
 * Swipe-to-act row. Lighter than SwipeToDismissBox: nothing is composed behind the row until a finger is down,
 * so long lists scroll without the per-row anchored-draggable overhead.
 */
@Composable
fun SwipeRow(
    enabled: Boolean, right: String, left: String, onRight: () -> Unit, onLeft: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled || (right == "none" && left == "none")) { content(); return }
    val p = pal
    val h = LocalHaptics.current
    val scope = rememberCoroutineScope()
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var armed by remember { mutableIntStateOf(0) }   // -1 left, 0 none, 1 right
    var back by remember { mutableStateOf<Job?>(null) }
    val rightOk = right != "none"
    val leftOk = left != "none"
    val state = rememberDraggableState { d ->
        val lo = if (leftOk) -width * 0.45f else 0f
        val hi = if (rightOk) width * 0.45f else 0f
        val next = (offset + d * 0.85f).coerceIn(lo, hi)
        val a = if (next > width * 0.28f) 1 else if (next < -width * 0.28f) -1 else 0
        if (a != armed) { armed = a; if (a != 0) h.fire(Hap.Gesture) }
        offset = next
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }) {
        val dx = offset
        if (dx != 0f) {
            val kind = if (dx > 0f) right else left
            val icon = when (kind) { "next" -> Icons.Rounded.PlaylistPlay; "queue" -> Icons.Rounded.PlaylistAdd; else -> Icons.Rounded.Favorite }
            val label = when (kind) { "next" -> "Play next"; "queue" -> "Add to queue"; else -> "Favorite" }
            val on = armed != 0
            Row(
                Modifier.matchParentSize().background(if (on) p.accent else p.raised).padding(horizontal = 24.dp),
                horizontalArrangement = if (dx > 0f) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(icon, 20.dp, if (on) p.onAccent else p.muted); Spacer(Modifier.width(8.dp))
                Txt(label, 13, color = if (on) p.onAccent else p.muted, weight = FontWeight.Bold)
            }
        }
        Box(
            Modifier.graphicsLayer { translationX = offset }.background(p.bg)
                .draggable(
                    state, Orientation.Horizontal,
                    onDragStarted = { back?.cancel() },
                    onDragStopped = {
                        val fire = armed
                        armed = 0
                        if (fire == 1) onRight() else if (fire == -1) onLeft()
                        back = scope.launch { animate(offset, 0f, animationSpec = spring(0.8f, 500f)) { v, _ -> offset = v } }
                    },
                ),
        ) { content() }
    }
}

// ---- Seek bar -------------------------------------------------------------------------------------------------
/** Deterministic bar heights for a song. This is a visual texture, not the real waveform of the file. */
private fun fakeWave(seed: String, n: Int): FloatArray {
    var x = seed.hashCode().toLong() xor 0x5DEECE66DL
    val out = FloatArray(n)
    var prev = 0.5f
    for (i in 0 until n) {
        x = (x * 6364136223846793005L + 1442695040888963407L)
        val r = ((x ushr 33).toInt() and 0xFFFF) / 65535f
        prev = prev * 0.45f + r * 0.55f + 0.08f
        out[i] = prev.coerceIn(0.14f, 1f)
    }
    return out
}

@Composable
fun SeekBar(
    pos: () -> Long, dur: Long, fg: Color, track: Color, onSeek: (Long) -> Unit, modifier: Modifier = Modifier,
    wave: Boolean = false, seed: String = "",
) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var w by remember { mutableFloatStateOf(1f) }
    val h = LocalHaptics.current
    val thick by animateFloatAsState(if (drag != null) 10f else 6f, tween(120), label = "thick")
    val bars = remember(seed) { fakeWave(seed, 64) }
    Box(
        modifier.fillMaxWidth().height(if (wave) 48.dp else 36.dp).onSizeChanged { w = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(dur) { detectTapGestures { o -> onSeek(((o.x / w).coerceIn(0f, 1f) * dur).toLong()) } }
            .pointerInput(dur) {
                var last = -1
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / w).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { onSeek((it * dur).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, amount ->
                    change.consume()
                    val d = ((drag ?: 0f) + amount / w).coerceIn(0f, 1f)
                    drag = d
                    val tick = (d * 20).toInt()
                    if (tick != last) { last = tick; h.fire(Hap.Tick) }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val frac = drag ?: if (dur > 0) (pos().toFloat() / dur).coerceIn(0f, 1f) else 0f
            val cy = size.height / 2f
            if (wave) {
                val n = bars.size
                val slot = size.width / n
                val bw = slot * 0.56f
                val boost = if (drag != null) 1.12f else 1f
                for (i in 0 until n) {
                    val bh = (size.height * bars[i] * boost).coerceAtMost(size.height)
                    val played = (i + 0.5f) / n <= frac
                    drawRoundRect(if (played) fg else track, Offset(i * slot + (slot - bw) / 2f, cy - bh / 2f), Size(bw, bh), CornerRadius(bw / 2f))
                }
            } else {
                val t = thick.dp.toPx()
                drawRoundRect(track, Offset(0f, cy - t / 2), Size(size.width, t), CornerRadius(t / 2))
                drawRoundRect(fg, Offset(0f, cy - t / 2), Size(size.width * frac, t), CornerRadius(t / 2))
                drawCircle(fg, radius = (t / 2) + 4.dp.toPx(), center = Offset(size.width * frac, cy))
            }
        }
    }
}

// ---- Queue pager sync -----------------------------------------------------------------------------------------
@Composable
fun rememberQueuePager(pc: PlayerController): PagerState {
    val state = rememberPagerState(initialPage = pc.queueIndex.coerceAtLeast(0)) { pc.queueKeys.size.coerceAtLeast(1) }
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.collect { p ->
            if (p != pc.queueIndex && p in pc.queueKeys.indices) pc.skipTo(p)
        }
    }
    LaunchedEffect(pc.queueIndex) {
        val i = pc.queueIndex
        if (i >= 0 && i != state.targetPage && i < state.pageCount) {
            if (abs(i - state.currentPage) > 1) state.scrollToPage(i) else state.animateScrollToPage(i)
        }
    }
    return state
}

// ---- Misc -----------------------------------------------------------------------------------------------------
@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(artShape(true)).background(pal.raised), contentAlignment = Alignment.Center) {
            Ic(icon, 32.dp, pal.muted)
        }
        Spacer(Modifier.height(16.dp))
        Txt(title, 18, head = true, align = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Txt(body, 14, color = pal.muted, lines = 4, align = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); action() }
    }
}

@Composable
fun Modifier.hairline(color: Color = pal.line): Modifier = this.drawBehind {
    drawRect(color, Offset(0f, 0f), Size(size.width, 1.dp.toPx()))
}

// ---- Smooth scroll helpers ------------------------------------------------------------------------------------
/** Scroll to the top without a long animated ride through hundreds of rows: jump close first, then glide the rest. */
suspend fun LazyListState.smoothTop() {
    if (firstVisibleItemIndex > 12) scrollToItem(12)
    animateScrollToItem(0)
}

suspend fun LazyGridState.smoothTop() {
    if (firstVisibleItemIndex > 12) scrollToItem(12)
    animateScrollToItem(0)
}

/**
 * Thin scroll thumb for a long list. Fades in while scrolling; grab it to jump through the list, with a bubble
 * showing the section (first letter or year) you are over. Put it in a Box on top of the list.
 */
@Composable
fun BoxScope.FastScroller(state: LazyListState, label: (Int) -> String, modifier: Modifier = Modifier) {
    val p = pal
    val h = LocalHaptics.current
    var dragging by remember { mutableStateOf(false) }
    var target by remember { mutableIntStateOf(-1) }
    var shown by remember { mutableStateOf(false) }
    val total = state.layoutInfo.totalItemsCount
    val moving = state.isScrollInProgress
    LaunchedEffect(moving, dragging) {
        if (moving || dragging) shown = true else { delay(900); shown = false }
    }
    LaunchedEffect(target) { if (target >= 0) state.scrollToItem(target) }
    if (total < 40) return
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 120 else 260), label = "fsAlpha")
    if (alpha <= 0.01f) return

    var trackH by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val thumbH = with(density) { 56.dp.toPx() }
    val first = state.firstVisibleItemIndex
    val frac = if (total <= 1) 0f else (first.toFloat() / (total - 1)).coerceIn(0f, 1f)

    Box(
        modifier.align(Alignment.CenterEnd).fillMaxHeight().width(36.dp).padding(vertical = 8.dp)
            .onSizeChanged { trackH = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { this.alpha = alpha }
            .pointerInput(total) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true; h.fire(Hap.Gesture) },
                    onDragEnd = { dragging = false; target = -1 },
                    onDragCancel = { dragging = false; target = -1 },
                ) { change, _ ->
                    change.consume()
                    val f = ((change.position.y - thumbH / 2f) / (trackH - thumbH).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val idx = (f * (total - 1)).toInt()
                    if (idx != target) { target = idx; h.fire(Hap.Tick) }
                }
            },
    ) {
        val y = frac * (trackH - thumbH)
        Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y.toInt()) }.padding(end = 6.dp)
                .width(if (dragging) 8.dp else 4.dp).height(56.dp).clip(CircleShape)
                .background(if (dragging) p.accent else p.muted.copy(alpha = 0.7f)),
        )
        if (dragging) {
            val idx = if (target >= 0) target else first
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(-with(density) { 28.dp.toPx() }.toInt(), y.toInt()) }
                    .size(52.dp).clip(RoundedCornerShape(16.dp)).background(p.accent),
                contentAlignment = Alignment.Center,
            ) { val l = label(idx)
                Txt(l, if (l.length > 2) 13 else 20, color = p.onAccent, weight = FontWeight.ExtraBold, align = TextAlign.Center) }
        }
    }
}

// ---- Browse tile (flat color block with tilted artwork, like the explore reference) ---------------------------
@Composable
fun BrowseTile(title: String, count: String, tone: Int, art: Song?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val dark = LocalIsDark.current
    val c = tileColor(tone, dark)
    val ink = inkOn(c)
    Box(
        modifier.fillMaxWidth().height(96.dp).clip(cardShape(0.8f)).background(c).bounce(onClick, scale = 0.97f),
    ) {
        if (art != null) Art(art, Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 12.dp).size(64.dp).rotate(18f), px = 160, shape = RoundedCornerShape(8.dp))
        Column(Modifier.padding(14.dp)) {
            Txt(title, 17, color = ink, head = true)
            Txt(count, 12, color = ink.copy(alpha = 0.78f), weight = FontWeight.Medium)
        }
    }
}
