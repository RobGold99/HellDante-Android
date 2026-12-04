@file:OptIn(ExperimentalFoundationApi::class)

package com.helldante.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.helldante.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun Root(vm: AppViewModel) {
    val ctx = LocalContext.current
    val p = pal
    val scope = rememberCoroutineScope()
    val scroll = remember { ScrollStates() }
    val expand = remember { Animatable(0f) }
    var dockH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val pc = vm.player
    val hasSong = vm.songOf(pc.currentKey) != null

    var micGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionResult() }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) vm.exportTo(u) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.importFrom(u) }

    val requestPerms = {
        val l = ArrayList<String>().apply { add(audioPerm); if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS) }
        permLauncher.launch(l.toTypedArray())
    }
    val requestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(Unit) { if (!vm.hasPermission) requestPerms() }
    var askedNotif by remember { mutableStateOf(false) }
    LaunchedEffect(pc.isPlaying) {
        if (pc.isPlaying && !askedNotif && !vm.notificationsGranted()) { askedNotif = true; notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.bg)) {
        val H = with(density) { maxHeight.toPx() }
        val hRef by rememberUpdatedState(H)
        val dockDp = with(density) { dockH.toDp() }

        val dragState = rememberDraggableState { d -> scope.launch { expand.snapTo((expand.value - d / hRef).coerceIn(0f, 1f)) } }
        val settle: suspend (Float) -> Unit = { v ->
            val t = when { v < -700f -> 1f; v > 700f -> 0f; expand.value > 0.5f -> 1f; else -> 0f }
            expand.animateTo(t, spring(0.9f, 380f), initialVelocity = -v / hRef)
        }
        val collapse: () -> Unit = { scope.launch { expand.animateTo(0f, spring(0.9f, 420f)) } }
        val expandNow: () -> Unit = { scope.launch { expand.animateTo(1f, spring(0.9f, 420f)) } }

        BackHandler(enabled = expand.value > 0.02f) { collapse() }
        BackHandler(enabled = expand.value <= 0.02f && vm.stack.isNotEmpty()) { vm.pop() }
        BackHandler(enabled = expand.value <= 0.02f && vm.stack.isEmpty() && vm.tab != Dest.Home) { vm.tab = Dest.Home }

        CompositionLocalProvider(LocalScroll provides scroll, LocalDock provides dockDp) {
          Box(Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxSize()) {
            val key: Any = vm.stack.lastOrNull() ?: vm.tab
            AnimatedContent(
                targetState = key,
                transitionSpec = {
                    val push = targetState is Route
                    val pop = initialState is Route && targetState is Dest
                    when {
                        push -> (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(220))) togetherWith fadeOut(tween(140))
                        pop -> (fadeIn(tween(220)) togetherWith (slideOutHorizontally(tween(240)) { it / 6 } + fadeOut(tween(160)))).apply { targetContentZIndex = -1f }
                        else -> fadeIn(tween(160)) togetherWith fadeOut(tween(110))
                    }
                },
                label = "screens",
            ) { k ->
                Box(Modifier.fillMaxSize().background(p.bg)) {
                    when (k) {
                        is Route.Detail -> DetailScreen(vm, k)
                        Route.Stats -> StatsScreen(vm)
                        Dest.Home -> HomeScreen(vm) { requestPerms() }
                        Dest.Library -> LibraryScreen(vm)
                        Dest.Search -> SearchScreen(vm)
                        Dest.Settings -> SettingsScreen(vm,
                            onExport = { exportLauncher.launch("helldante-backup.json") },
                            onImport = { importLauncher.launch(arrayOf("*/*")) },
                            requestMic = requestMic)
                        else -> {}
                    }
                }
            }

            // ---- bottom dock: mini player + navigation
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .graphicsLayer { alpha = 1f - expand.value; translationY = expand.value * 80f }
                    .onSizeChanged { dockH = it.height },
            ) {
                if (hasSong) Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    MiniPlayer(vm, dragState, settle, expandNow)
                }
                NavBar(vm)
            }

            // ---- toast
            val msg = vm.toastMsg
            LaunchedEffect(vm.toastId) { if (vm.toastMsg != null) { delay(1900); vm.clearToast() } }
            AnimatedVisibility(
                msg != null, Modifier.align(Alignment.BottomCenter).padding(bottom = dockDp + 8.dp),
                enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { it / 2 },
                exit = fadeOut(tween(150)),
            ) {
                Box(Modifier.clip(cardShape(0.7f)).background(p.on).padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Txt(msg ?: "", 14, color = p.bg, weight = FontWeight.SemiBold)
                }
            }

            // ---- full-screen player
            if (hasSong) {
                Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1f - expand.value) * H }) {
                    NowPlaying(vm, collapse, dragState, settle, micGranted, requestMic)
                }
            }
            SheetHost(vm)
          }
        }
    }
}

// ======================================================================= mini player
@Composable
private fun MiniPlayer(vm: AppViewModel, dragState: androidx.compose.foundation.gestures.DraggableState, onSettle: suspend (Float) -> Unit, onExpand: () -> Unit) {
    val pc = vm.player
    val p = pal
    val ctx = LocalContext.current
    val dark = LocalIsDark.current
    val pager = rememberQueuePager(pc)
    val song = vm.songOf(pc.currentKey)
    val tint by produceState(ArtStore.peek(song, 128)?.color ?: 0, song?.id) {
        value = if (song == null) 0 else ArtStore.load(ctx, song, 128).color
    }
    val base = if (tint != 0 && vm.settings.npColor == "album") tintBg(tint, dark) else p.raised
    val bg by animateColorAsState(base, tween(400), label = "miniBg")
    val fg = if (bg.luminance() > 0.5f) Color(0xFF111111) else Color(0xFFF5F5F5)
    val fav = song != null && song.key in vm.user.favSet
    Box(
        Modifier.fillMaxWidth().clip(cardShape(0.9f)).background(bg)
            .then(if (th.outlined) Modifier.border(1.dp, p.line, cardShape(0.9f)) else Modifier)
            .draggable(dragState, Orientation.Vertical, onDragStopped = { v -> onSettle(v) }),
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            HorizontalPager(
                state = pager, modifier = Modifier.weight(1f), userScrollEnabled = vm.settings.swipeMini,
                beyondViewportPageCount = 1, key = { i -> "${pc.queueKeys.getOrNull(i)}#$i" },
            ) { page ->
                val s = pc.queueKeys.getOrNull(page)?.let { vm.byKey[it] }
                Row(Modifier.fillMaxSize().tappable(onExpand).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Art(s, Modifier.size(48.dp), px = 128, shape = artShape())
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(s?.title ?: "", 14, color = fg, weight = FontWeight.SemiBold)
                        Txt(s?.artist ?: "", 12, color = fg.copy(alpha = 0.68f))
                    }
                }
            }
            if (song != null) IconBtn(
                if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorite", { vm.toggleFav(song) },
                size = 40.dp, iconSize = 22.dp, tint = if (fav) fg else fg.copy(alpha = 0.7f),
            )
            IconBtn(
                if (pc.wantsPlay) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play or pause", { pc.toggle() },
                size = 44.dp, tint = p.onAccent, bg = p.accent, hap = Hap.Play, onLong = { pc.stop() },
            )
            Spacer(Modifier.width(10.dp))
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp)) {
            val frac = if (pc.durationMs > 0) (pc.positionMs.toFloat() / pc.durationMs).coerceIn(0f, 1f) else 0f
            drawRect(fg.copy(alpha = 0.2f), size = size)
            drawRect(fg, size = Size(size.width * frac, size.height))
        }
    }
}

// ======================================================================= navigation bar
private data class NavItem(val dest: Dest, val icon: ImageVector, val label: String)

@Composable
private fun NavBar(vm: AppViewModel) {
    val p = pal
    val items = listOf(
        NavItem(Dest.Home, Icons.Rounded.Home, "Home"), NavItem(Dest.Library, Icons.Rounded.LibraryMusic, "Library"),
        NavItem(Dest.Search, Icons.Rounded.Search, "Search"), NavItem(Dest.Settings, Icons.Rounded.Settings, "Settings"),
    )
    val sel = if (vm.stack.isEmpty()) vm.tab else vm.tab
    when (th.nav) {
        NavStyle.Pill -> Box(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(p.raised).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { it0 ->
                    val on = it0.dest == sel
                    val bg by animateColorAsState(if (on) p.accent else Color.Transparent, tween(180), label = "navbg")
                    val w by animateFloatAsState(if (on) 1.9f else 1f, spring(0.8f, 500f), label = "navw")
                    Row(
                        Modifier.weight(w).heightIn(min = 48.dp).clip(CircleShape).background(bg).tappable({ vm.selectTab(it0.dest) }).padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ic(it0.icon, 22.dp, if (on) p.onAccent else p.muted)
                        if (on) { Spacer(Modifier.width(6.dp)); Txt(it0.label, 13, color = p.onAccent, weight = FontWeight.Bold) }
                    }
                }
            }
        }
        NavStyle.Bar -> Row(
            Modifier.fillMaxWidth().background(p.surface).hairline().navigationBarsPadding().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            items.forEach { it0 ->
                val on = it0.dest == sel
                Column(
                    Modifier.weight(1f).clip(cardShape(0.5f)).tappable({ vm.selectTab(it0.dest) }).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Ic(it0.icon, 24.dp, if (on) p.ink else p.muted)
                    Txt(it0.label, 11, color = if (on) p.ink else p.muted, weight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        NavStyle.Dock -> Box(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp).navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().clip(cardShape()).background(p.surface).border(1.dp, p.line, cardShape()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                items.forEach { it0 ->
                    val on = it0.dest == sel
                    Column(Modifier.clip(cardShape(0.5f)).tappable({ vm.selectTab(it0.dest) }).padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Ic(it0.icon, 24.dp, if (on) p.on else p.muted)
                        Spacer(Modifier.height(4.dp))
                        Box(Modifier.size(width = 14.dp, height = 2.dp).background(if (on) p.ink else Color.Transparent))
                    }
                }
            }
        }
    }
}
