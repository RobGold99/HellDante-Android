@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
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

// ---- Song row -------------------------------------------------------------------------------------------------
@Composable
fun SongRow(
    song: Song, current: Boolean, playing: Boolean, fav: Boolean, compact: Boolean,
    onClick: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier, subtitle: String? = null,
) {
    val p = pal
    val artSize = if (compact) 42.dp else 52.dp
    Row(
        modifier.fillMaxWidth().tappable(onClick, onMore)
            .padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(artSize)) {
            Art(song, Modifier.fillMaxSize(), px = 128)
            if (current) Box(Modifier.fillMaxSize().clip(artShape()).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                EqBars(p.accent, playing)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Txt(song.title, 15, color = if (current) p.accent else p.on, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Txt(subtitle ?: "${song.artist} · ${fmtTime(song.durationMs)}", 13, color = p.muted)
        }
        if (fav) Ic(Icons.Rounded.Favorite, 16.dp, p.accent, Modifier.padding(horizontal = 6.dp))
        IconBtn(Icons.Rounded.MoreVert, "More", onMore, size = 40.dp, iconSize = 20.dp, tint = p.muted)
    }
}

@Composable
fun SwipeRow(
    enabled: Boolean, right: String, left: String, onRight: () -> Unit, onLeft: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled || (right == "none" && left == "none")) { content(); return }
    val p = pal
    val h = LocalHaptics.current
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> if (right != "none") onRight()
            SwipeToDismissBoxValue.EndToStart -> if (left != "none") onLeft()
            else -> {}
        }
        false
    })
    LaunchedEffect(state.targetValue) { if (state.targetValue != SwipeToDismissBoxValue.Settled) h.fire(Hap.Gesture) }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = right != "none",
        enableDismissFromEndToStart = left != "none",
        backgroundContent = {
            val dir = state.dismissDirection
            val kind = if (dir == SwipeToDismissBoxValue.StartToEnd) right else left
            val icon = when (kind) { "next" -> Icons.Rounded.PlaylistPlay; "queue" -> Icons.Rounded.PlaylistAdd; else -> Icons.Rounded.Favorite }
            val label = when (kind) { "next" -> "Play next"; "queue" -> "Add to queue"; else -> "Favorite" }
            Row(
                Modifier.fillMaxSize().background(p.accent).padding(horizontal = 24.dp),
                horizontalArrangement = if (dir == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dir != SwipeToDismissBoxValue.Settled) {
                    Ic(icon, 20.dp, p.onAccent); Spacer(Modifier.width(8.dp))
                    Txt(label, 13, color = p.onAccent, weight = FontWeight.Bold)
                }
            }
        },
        content = { Box(Modifier.background(p.bg)) { content() } },
    )
}

// ---- Seek bar -------------------------------------------------------------------------------------------------
@Composable
fun SeekBar(pos: () -> Long, dur: Long, fg: Color, track: Color, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    var w by remember { mutableFloatStateOf(1f) }
    val h = LocalHaptics.current
    val thick by animateFloatAsState(if (drag != null) 10f else 6f, tween(120), label = "thick")
    Box(
        modifier.fillMaxWidth().height(36.dp).onSizeChanged { w = it.width.toFloat().coerceAtLeast(1f) }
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
            val t = thick.dp.toPx()
            drawRoundRect(track, Offset(0f, cy - t / 2), Size(size.width, t), CornerRadius(t / 2))
            drawRoundRect(fg, Offset(0f, cy - t / 2), Size(size.width * frac, t), CornerRadius(t / 2))
            drawCircle(fg, radius = (t / 2) + 4.dp.toPx(), center = Offset(size.width * frac, cy))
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
