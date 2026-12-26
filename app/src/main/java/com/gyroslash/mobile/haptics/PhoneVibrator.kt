package com.gyroslash.mobile.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

private const val MAX_STEPS = 16
private const val MAX_STEP_MS = 1_000L

/** PC'den gelen deseni çalar. Desenler PC'de durur (02-PROTOKOL.md, "Titreşim"). */
class PhoneVibrator(context: Context) {
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    /** Süren titreşimi kesip yenisini başlatır. Geçersiz desen sessizce atılır. */
    fun play(ms: LongArray, strength: IntArray) {
        if (ms.isEmpty() || ms.size != strength.size || ms.size > MAX_STEPS) return
        if (ms.any { it !in 1..MAX_STEP_MS } || strength.any { it !in 0..255 }) return

        // Gücü ayarlanamayan motorlarda 0 kapalı, gerisi açık sayılır; ritim yine duyulur.
        val effect = VibrationEffect.createWaveform(ms, strength, -1)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(
                effect,
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()
            )
        }
    }
}
