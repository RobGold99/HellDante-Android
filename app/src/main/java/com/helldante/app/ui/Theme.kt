package com.helldante.app.ui

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.helldante.app.data.Settings

@Immutable
data class Palette(
    val bg: Color, val surface: Color, val raised: Color, val on: Color,
    val muted: Color, val accent: Color, val onAccent: Color, val line: Color,
)

enum class NavStyle { Pill, Bar, Dock }
enum class ArtShape { Rounded, Circle, Square }

/** A theme is more than a palette: it also sets corner radius, typeface, nav style, artwork shape and card treatment. */
@Immutable
class ThemeSpec(
    val id: String, val name: String, val note: String,
    val dark: Palette, val light: Palette,
    val radius: Int, val font: FontFamily, val head: FontWeight,
    val nav: NavStyle, val art: ArtShape, val outlined: Boolean,
)

private fun c(h: Long) = Color(0xFF000000 or h)
private fun p(bg: Long, s: Long, r: Long, on: Long, mu: Long, ac: Long, oa: Long, ln: Long) =
    Palette(c(bg), c(s), c(r), c(on), c(mu), c(ac), c(oa), c(ln))

val Themes: List<ThemeSpec> = listOf(
    ThemeSpec("lime", "Lime", "Black and lime, soft corners, floating pill",
        p(0x0B0B0C, 0x151517, 0x1F1F22, 0xF2F2F0, 0x8E8E93, 0xC6E64C, 0x0B0B0C, 0x2A2A2E),
        p(0xF6F6F2, 0xFFFFFF, 0xEBEBE4, 0x141414, 0x6B6B70, 0xB5D93A, 0x111111, 0xDADAD2),
        22, FontFamily.Default, FontWeight.Bold, NavStyle.Pill, ArtShape.Rounded, false),
    ThemeSpec("mono", "Mono", "Pure monochrome, flat bar, tight corners",
        p(0x000000, 0x0E0E0F, 0x1A1A1B, 0xFFFFFF, 0x8A8A8E, 0xFFFFFF, 0x000000, 0x262628),
        p(0xF4F4F4, 0xFFFFFF, 0xEAEAEA, 0x000000, 0x707070, 0x000000, 0xFFFFFF, 0xDDDDDD),
        12, FontFamily.SansSerif, FontWeight.SemiBold, NavStyle.Bar, ArtShape.Rounded, false),
    ThemeSpec("paper", "Paper", "Warm ink on paper, serif, square art, outlined",
        p(0x141210, 0x1D1A17, 0x28241F, 0xEFE7DA, 0x9A9084, 0xD9774A, 0x1A1008, 0x3A342C),
        p(0xF4EEE3, 0xFBF7EF, 0xE9E1D2, 0x2A2118, 0x7A6E60, 0xB4532A, 0xFFF6EA, 0xD8CDB9),
        6, FontFamily.Serif, FontWeight.Medium, NavStyle.Dock, ArtShape.Square, true),
    ThemeSpec("ember", "Ember", "HellDante red on near-black",
        p(0x0A0504, 0x160D0B, 0x221412, 0xF4EAE6, 0x9B8680, 0xFF4A2B, 0x140503, 0x33201C),
        p(0xFBF3F0, 0xFFFFFF, 0xF2E3DE, 0x1B0E0B, 0x7C645E, 0xD6361B, 0xFFFFFF, 0xEAD3CC),
        18, FontFamily.Default, FontWeight.ExtraBold, NavStyle.Pill, ArtShape.Rounded, false),
    ThemeSpec("ocean", "Ocean", "Deep blue, round artwork",
        p(0x06101C, 0x0D1A2B, 0x15263C, 0xE6EEF8, 0x7F93AB, 0x4DA3FF, 0x04121F, 0x1E3350),
        p(0xEEF4FB, 0xFFFFFF, 0xDEE9F6, 0x0B1A2B, 0x5E7590, 0x1F6FD6, 0xFFFFFF, 0xCBDAEB),
        20, FontFamily.Default, FontWeight.SemiBold, NavStyle.Pill, ArtShape.Circle, false),
    ThemeSpec("forest", "Forest", "Moss green, calm and quiet",
        p(0x08100B, 0x0F1A12, 0x17261B, 0xE4EFE5, 0x7E9484, 0x6FD08C, 0x06150B, 0x22362A),
        p(0xEFF4EE, 0xFFFFFF, 0xDFE9DD, 0x122016, 0x5B7261, 0x2E8B50, 0xFFFFFF, 0xCEDCCF),
        16, FontFamily.Default, FontWeight.Bold, NavStyle.Bar, ArtShape.Rounded, false),
    ThemeSpec("lilac", "Lilac", "Soft violet, generous corners",
        p(0x0C0A10, 0x15121B, 0x201B29, 0xF1EDF7, 0x8F889C, 0xC9A0F5, 0x1A0C2B, 0x2E2839),
        p(0xF5F1FA, 0xFFFFFF, 0xE8E0F2, 0x1A1424, 0x6E6580, 0x7A45C8, 0xFFFFFF, 0xDCD2EA),
        28, FontFamily.Default, FontWeight.Bold, NavStyle.Pill, ArtShape.Rounded, false),
    ThemeSpec("terminal", "Terminal", "Monospace, sharp edges, green on black",
        p(0x000000, 0x0A0F0A, 0x111A11, 0xC8F7C8, 0x5E8A5E, 0x33FF66, 0x001A06, 0x1B2B1B),
        p(0xF2F7F2, 0xFFFFFF, 0xE2ECE2, 0x0A1F0A, 0x4F6F4F, 0x0F8A2F, 0xFFFFFF, 0xCADBCA),
        0, FontFamily.Monospace, FontWeight.Bold, NavStyle.Bar, ArtShape.Square, true),
    ThemeSpec("dynamic", "Material You", "Follows your wallpaper (Android 12+)",
        p(0x0B0B0C, 0x151517, 0x1F1F22, 0xF2F2F0, 0x8E8E93, 0xC6E64C, 0x0B0B0C, 0x2A2A2E),
        p(0xF6F6F2, 0xFFFFFF, 0xEBEBE4, 0x141414, 0x6B6B70, 0xB5D93A, 0x111111, 0xDADAD2),
        20, FontFamily.Default, FontWeight.SemiBold, NavStyle.Pill, ArtShape.Rounded, false),
)

val AccentChoices: List<Int> = listOf(
    0xFFC6E64C.toInt(), 0xFFFF4A2B.toInt(), 0xFFFFB020.toInt(), 0xFF4DA3FF.toInt(),
    0xFF6FD08C.toInt(), 0xFFC9A0F5.toInt(), 0xFFFF6FA5.toInt(), 0xFFFFFFFF.toInt(),
)

val LocalPal = staticCompositionLocalOf<Palette> { Themes[0].dark }
val LocalSpec = staticCompositionLocalOf<ThemeSpec> { Themes[0] }
val LocalIsDark = staticCompositionLocalOf { true }

val pal: Palette @Composable @ReadOnlyComposable get() = LocalPal.current
val th: ThemeSpec @Composable @ReadOnlyComposable get() = LocalSpec.current

@Composable @ReadOnlyComposable
fun cardShape(scale: Float = 1f): Shape = RoundedCornerShape((th.radius * scale).dp)

@Composable @ReadOnlyComposable
fun artShape(big: Boolean = false): Shape = when (th.art) {
    ArtShape.Circle -> if (big) RoundedCornerShape((th.radius * 1.1f).dp) else CircleShape
    ArtShape.Square -> RoundedCornerShape(2.dp)
    ArtShape.Rounded -> RoundedCornerShape((th.radius * (if (big) 0.9f else 0.5f)).dp)
}

@Composable
private fun resolve(spec: ThemeSpec, dark: Boolean, amoled: Boolean, accent: Int): Palette {
    val ctx = LocalContext.current
    var pl = if (dark) spec.dark else spec.light
    if (spec.id == "dynamic" && Build.VERSION.SDK_INT >= 31) {
        val cs = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        pl = Palette(cs.surface, cs.surfaceContainer, cs.surfaceContainerHigh, cs.onSurface, cs.onSurfaceVariant, cs.primary, cs.onPrimary, cs.outlineVariant)
    }
    if (dark && amoled) pl = pl.copy(bg = Color.Black)
    if (accent != 0) {
        val a = Color(accent)
        pl = pl.copy(accent = a, onAccent = if (a.luminance() > 0.5f) Color(0xFF0B0B0C) else Color.White)
    }
    return pl
}

@Composable
fun HellDanteTheme(settings: Settings, content: @Composable () -> Unit) {
    val sysDark = isSystemInDarkTheme()
    val dark = when (settings.mode) { 1 -> false; 2 -> true; else -> sysDark }
    val spec = Themes.firstOrNull { it.id == settings.theme } ?: Themes[0]
    val target = resolve(spec, dark, settings.amoled, settings.accent)
    val spc = tween<Color>(260)
    val p = Palette(
        animateColorAsState(target.bg, spc, label = "bg").value,
        animateColorAsState(target.surface, spc, label = "s").value,
        animateColorAsState(target.raised, spc, label = "r").value,
        animateColorAsState(target.on, spc, label = "on").value,
        animateColorAsState(target.muted, spc, label = "m").value,
        animateColorAsState(target.accent, spc, label = "ac").value,
        animateColorAsState(target.onAccent, spc, label = "oa").value,
        animateColorAsState(target.line, spc, label = "ln").value,
    )
    val scheme = if (dark) darkColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, surface = p.bg, onSurface = p.on)
    else lightColorScheme(primary = p.accent, onPrimary = p.onAccent, background = p.bg, surface = p.bg, onSurface = p.on)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val w = (view.context as? Activity)?.window ?: return@SideEffect
            val light = p.bg.luminance() > 0.5f
            val ic = WindowCompat.getInsetsController(w, view)
            ic.isAppearanceLightStatusBars = light
            ic.isAppearanceLightNavigationBars = light
        }
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPal provides p, LocalSpec provides spec, LocalIsDark provides dark,
            LocalContentColor provides p.on,
            LocalTextStyle provides TextStyle(fontFamily = spec.font, color = p.on),
        ) { content() }
    }
}
