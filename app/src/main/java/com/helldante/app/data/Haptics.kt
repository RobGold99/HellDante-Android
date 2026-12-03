package com.helldante.app.data

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

enum class Hap { Tap, Heavy, Gesture, Tick, Play }

class Haptics(ctx: Context, private val st: Settings) {
    private val vib: Vibrator? = try { ctx.getSystemService(Vibrator::class.java) } catch (_: Exception) { null }

    fun fire(h: Hap) {
        if (!st.hapticsOn) return
        val allowed = when (h) {
            Hap.Tap, Hap.Heavy -> st.hapTaps
            Hap.Gesture -> st.hapGestures
            Hap.Tick -> st.hapSeek
            Hap.Play -> st.hapPlayback
        }
        if (!allowed) return
        val v = vib ?: return
        if (!v.hasVibrator()) return
        val s = st.hapticStrength.coerceIn(1, 3)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val e = when {
                    h == Hap.Tick -> VibrationEffect.EFFECT_TICK
                    h == Hap.Heavy -> if (s >= 2) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                    s == 1 -> VibrationEffect.EFFECT_TICK
                    s == 2 -> VibrationEffect.EFFECT_CLICK
                    else -> VibrationEffect.EFFECT_HEAVY_CLICK
                }
                v.vibrate(VibrationEffect.createPredefined(e))
            } else {
                val ms = if (h == Hap.Tick) 6L else if (h == Hap.Heavy) 28L else 10L + s * 6L
                val amp = if (h == Hap.Tick) 40 else 60 + s * 50
                v.vibrate(VibrationEffect.createOneShot(ms, amp.coerceAtMost(255)))
            }
        } catch (_: Exception) {}
    }
}
