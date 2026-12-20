package com.lilyxm7.vitara

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sintetizador ligero de tonos MIDI para dar feedback auditivo al conducir
 * usando el canal multimedia (MODE_STREAM) para sonar siempre claro en cabina.
 */
object MidiFeedback {
    private val executor = Executors.newSingleThreadExecutor()
    private const val SAMPLE_RATE = 22050

    fun playMicStart() {
        // Arpegio ascendente cálido (A4 -> C#5 -> E5)
        playSequence(
            intArrayOf(69, 73, 76),
            intArrayOf(50, 50, 75),
            volume = 0.55f
        )
    }

    fun playMicOk() {
        // Confirmación rápida (E5 -> A5)
        playSequence(
            intArrayOf(76, 81),
            intArrayOf(55, 95),
            volume = 0.52f
        )
    }

    fun playMicCancel() {
        // Descenso suave (G4 -> D4)
        playSequence(
            intArrayOf(67, 62),
            intArrayOf(60, 90),
            volume = 0.48f
        )
    }

    fun playExplosion(volume: Float = 0.68f) {
        executor.execute {
            runCatching {
                val durMs = 390
                val count = (SAMPLE_RATE * durMs) / 1000
                val pcm = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val p = i.toFloat() / count.toFloat()
                    val env = (1f - p).pow(1.45f)
                    val freq = 175.0 - 140.0 * p.toDouble()
                    phase += 2.0 * PI * freq / SAMPLE_RATE
                    val sub = sin(phase) * 0.62
                    val noise = (Random.nextFloat() * 2f - 1f).toDouble() * 0.58 * (1.0 - p * 0.4)
                    val sample = ((sub + noise) * env * volume * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[i] = sample.toShort()
                }
                writePcm(pcm, durMs.toLong() + 60L)
            }
        }
    }

    fun playUiChaos() {
        playSequence(
            intArrayOf(84, 80, 76, 71, 65, 60),
            intArrayOf(34, 34, 34, 34, 42, 75),
            volume = 0.58f
        )
    }

    fun playPingPongLaunch() {
        playSequence(
            intArrayOf(72, 76, 79, 84, 88),
            intArrayOf(28, 28, 28, 34, 65),
            volume = 0.62f
        )
    }

    fun playBounceBoing() {
        executor.execute {
            runCatching {
                val durMs = 170
                val count = (SAMPLE_RATE * durMs) / 1000
                val pcm = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val p = i.toFloat() / count.toFloat()
                    val env = (1f - p * 0.7f)
                    val freq = 220.0 + sin(p * PI * 1.35) * 290.0
                    phase += 2.0 * PI * freq / SAMPLE_RATE
                    val sample = (sin(phase) * env * 0.55f * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[i] = sample.toShort()
                }
                writePcm(pcm, durMs.toLong() + 50L)
            }
        }
    }

    fun playVortexSpin() {
        executor.execute {
            runCatching {
                val durMs = 280
                val count = (SAMPLE_RATE * durMs) / 1000
                val pcm = ShortArray(count)
                var phase = 0.0
                for (i in 0 until count) {
                    val p = i.toFloat() / count.toFloat()
                    val env = if (p < 0.1f) p / 0.1f else (1f - p).coerceAtLeast(0.05f)
                    val freq = 340.0 + sin(p * PI) * 760.0
                    phase += 2.0 * PI * freq / SAMPLE_RATE
                    val wave = sin(phase) * 0.7 + sin(phase * 1.5) * 0.3
                    val sample = (wave * env * 0.56f * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    pcm[i] = sample.toShort()
                }
                writePcm(pcm, durMs.toLong() + 50L)
            }
        }
    }

    fun playGlitchZap() {
        playSequence(
            intArrayOf(88, 75, 91, 70),
            intArrayOf(24, 24, 24, 48),
            volume = 0.55f
        )
    }

    private fun writePcm(pcm: ShortArray, sleepMs: Long) {
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        track.play()
        track.write(pcm, 0, pcm.size)
        Thread.sleep(sleepMs)
        track.stop()
        track.release()
    }

    private fun midiToHz(note: Int): Double =
        440.0 * 2.0.pow((note - 69) / 12.0)

    private fun playSequence(notes: IntArray, durationsMs: IntArray, volume: Float) {
        executor.execute {
            runCatching {
                val totalSamples = durationsMs.sumOf { (SAMPLE_RATE * it) / 1000 }
                if (totalSamples <= 0) return@runCatching
                val pcm = ShortArray(totalSamples)
                var offset = 0
                for (n in notes.indices) {
                    val count = (SAMPLE_RATE * durationsMs[n]) / 1000
                    val freq = midiToHz(notes[n])
                    val attack = (count * 0.14f).toInt().coerceAtLeast(1)
                    val release = (count * 0.30f).toInt().coerceAtLeast(1)
                    for (i in 0 until count) {
                        val env = when {
                            i < attack -> i.toFloat() / attack
                            i > count - release -> ((count - i).toFloat() / release).coerceAtLeast(0f)
                            else -> 1f
                        }
                        val t = i.toDouble() / SAMPLE_RATE
                        val wave = sin(2.0 * PI * freq * t) * 0.78 + sin(2.0 * PI * freq * 2.0 * t) * 0.22
                        val sample = (wave * env * volume * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        pcm[offset + i] = sample.toShort()
                    }
                    offset += count
                }
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track.play()
                track.write(pcm, 0, pcm.size)
                val playMs = durationsMs.sum().toLong() + 70L
                Thread.sleep(playMs)
                track.stop()
                track.release()
            }
        }
    }
}
