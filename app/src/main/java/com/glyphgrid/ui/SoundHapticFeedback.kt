package com.glyphgrid.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.HapticFeedbackConstants
import android.view.View
import com.glyphgrid.data.PlayerPrefsRepository
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight tactile audio & haptic helper using synthesized PCM chimes (zero audio asset overhead).
 */
class SoundHapticFeedback(private val prefs: PlayerPrefsRepository) {

    private companion object {
        const val SAMPLE_RATE = 22050
    }

    private val tapTrack: AudioTrack? by lazy { buildStaticTrack(synthesizeTap()) }
    private val errorTrack: AudioTrack? by lazy { buildStaticTrack(synthesizeError()) }
    private val successTrack: AudioTrack? by lazy { buildStaticTrack(synthesizeSuccess()) }

    fun tap(view: View?) {
        if (prefs.hapticsEnabled) {
            view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        if (prefs.soundEnabled) {
            playTrack(tapTrack)
        }
    }

    fun error(view: View?) {
        if (prefs.hapticsEnabled) {
            view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        if (prefs.soundEnabled) {
            playTrack(errorTrack)
        }
    }

    fun success(view: View?) {
        if (prefs.hapticsEnabled) {
            view?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
        if (prefs.soundEnabled) {
            playTrack(successTrack)
        }
    }

    fun release() {
        listOf(tapTrack, errorTrack, successTrack).forEach { track ->
            try {
                track?.stop()
                track?.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun playTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.reloadStaticData()
            track.play()
        } catch (_: Throwable) {
        }
    }

    private fun buildStaticTrack(samples: ShortArray): AudioTrack? {
        return try {
            val byteSize = samples.size * 2
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(byteSize)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
                .apply {
                    write(samples, 0, samples.size)
                }
        } catch (_: Throwable) {
            null
        }
    }

    private fun synthesizeTap(): ShortArray {
        val count = (SAMPLE_RATE * 0.028).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 140.0)
            val wave = 0.75 * sin(2.0 * PI * 880.0 * t) + 0.25 * sin(2.0 * PI * 1760.0 * t)
            (wave * env * 0.28 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun synthesizeError(): ShortArray {
        val count = (SAMPLE_RATE * 0.12).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val freq = if (t < 0.055) 310.0 else 210.0
            val localT = if (t < 0.055) t else (t - 0.055)
            val env = exp(-localT * 32.0) * (1.0 - exp(-localT * 400.0))
            val wave = sin(2.0 * PI * freq * t)
            (wave * env * 0.28 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun synthesizeSuccess(): ShortArray {
        val notes = doubleArrayOf(523.25, 659.25, 783.99) // C5, E5, G5
        val noteDur = 0.085
        val totalSamples = (SAMPLE_RATE * 0.26).toInt()
        val out = DoubleArray(totalSamples)
        notes.forEachIndexed { idx, freq ->
            val startSample = (idx * 0.065 * SAMPLE_RATE).toInt()
            val len = (noteDur * SAMPLE_RATE * 1.4).toInt()
            for (j in 0 until len) {
                val pos = startSample + j
                if (pos >= totalSamples) break
                val t = j.toDouble() / SAMPLE_RATE
                val env = exp(-t * 18.0) * (1.0 - exp(-t * 500.0))
                out[pos] += sin(2.0 * PI * freq * t) * env * 0.24
            }
        }
        return ShortArray(totalSamples) { i ->
            (out[i].coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
