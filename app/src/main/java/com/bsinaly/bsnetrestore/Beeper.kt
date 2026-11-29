package com.bsinaly.bsnetrestore

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/** Bips synthétisés : la hauteur du son suit la qualité du signal (plus aigu = meilleur). */
object Beeper {
    private const val RATE = 22050

    fun tone(freq: Int, ms: Int, alarm: Boolean = false, volume: Float = 0.85f) {
        Thread {
            try {
                val n = RATE * ms / 1000
                val buf = ShortArray(n)
                val fade = (RATE * 0.008).toInt().coerceAtLeast(1)
                for (i in 0 until n) {
                    var a = volume
                    if (i < fade) a *= i / fade.toFloat()
                    if (i > n - fade) a *= (n - i) / fade.toFloat()
                    buf[i] = (sin(2.0 * PI * freq * i / RATE) * a * Short.MAX_VALUE).toInt().toShort()
                }
                val attrs = AudioAttributes.Builder()
                    .setUsage(if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                val fmt = AudioFormat.Builder().setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                val track = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt)
                    .setBufferSizeInBytes(n * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                track.write(buf, 0, n)
                track.play()
                Thread.sleep(ms + 60L)
                track.stop(); track.release()
            } catch (_: Exception) {}
        }.start()
    }

    /** Bip du chasseur de signal. */
    fun hunt(pct: Int) = tone(380 + pct * 13, 70)

    /** Petite mélodie montante : le réseau est revenu. */
    fun victory() {
        Thread {
            for (f in intArrayOf(660, 880, 1100, 1320)) { tone(f, 140, alarm = true, volume = 1f); Thread.sleep(170) }
            Thread.sleep(250)
            for (f in intArrayOf(880, 1320)) { tone(f, 200, alarm = true, volume = 1f); Thread.sleep(230) }
        }.start()
    }
}
