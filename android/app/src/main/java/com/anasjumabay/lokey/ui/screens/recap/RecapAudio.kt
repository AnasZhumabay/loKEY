package com.anasjumabay.lokey.ui.screens.recap

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

// Дополнения «Итогов года» (порт iOS RecapExtras): общий бит, синтезированный луп, наклон телефона.

/** Общий отсчёт бита: фигуры, цифры, звук и вибрация считают удары от одной точки. */
object RecapBeat {
    const val BPM = 120.0
    val period: Double get() = 60 / BPM
    @Volatile var originNanos: Long = System.nanoTime()

    private fun t(nowNanos: Long) = (nowNanos - originNanos) / 1e9

    /** 0…1: короткий толчок в момент удара. */
    fun pulse(nowNanos: Long): Float {
        val phase = ((t(nowNanos) % period) + period) % period / period
        return max(0.0, cos(phase * PI * 2)).pow(10).toFloat()
    }
    fun index(nowNanos: Long): Int = floor(t(nowNanos) / period).toInt()
}

/**
 * Бочка, хэт и мягкий аккордовый «пэд» (Am–F–C–G), 8 секунд по кругу. Своя музыка, без чужих треков.
 * USAGE_MEDIA: играет как сторис; выключается кнопкой динамика в шапке итогов.
 */
class RecapAudio {
    private var track: AudioTrack? = null
    @Volatile var isPlaying = false; private set

    fun start() {
        if (isPlaying) return
        val t = track ?: run {
            val pcm = makeLoop()
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build().also { tr ->
                    tr.write(pcm, 0, pcm.size)
                    tr.setLoopPoints(0, pcm.size, -1)
                    tr.setVolume(0.8f)
                }
        }.also { track = it }
        runCatching {
            t.stop(); t.reloadStaticData(); t.setLoopPoints(0, t.bufferSizeInFrames, -1)
            t.play()
            RecapBeat.originNanos = System.nanoTime()
            isPlaying = true
        }
    }

    fun stop() {
        if (!isPlaying) return
        runCatching { track?.pause(); track?.flush() }
        isPlaying = false
    }

    fun release() { stop(); runCatching { track?.release() }; track = null }

    companion object {
        private const val SR = 44_100

        private fun makeLoop(): ShortArray {
            val sr = SR.toDouble()
            val beat = 60.0 / RecapBeat.BPM
            val bars = 4; val beatsPerBar = 4
            val total = (sr * beat * bars * beatsPerBar).toInt()
            val out = DoubleArray(total)
            // аккорды по такту: Am, F, C, G
            val chords = listOf(listOf(220.0, 261.63, 329.63), listOf(174.61, 220.0, 261.63), listOf(196.0, 261.63, 329.63), listOf(196.0, 246.94, 293.66))
            val barLen = (sr * beat * beatsPerBar).toInt()
            chords.forEachIndexed { b, chord ->
                for (n in 0 until barLen) {
                    val i = b * barLen + n
                    val t = n / sr
                    val env = min(1.0, t / 0.4) * min(1.0, ((barLen - n) / sr) / 0.3)
                    var v = 0.0
                    for (f in chord) v += sin(2 * PI * f * t) + 0.3 * sin(2 * PI * f * 2 * t)
                    out[i] += v * 0.025 * env
                }
            }
            // бочка на каждую долю, хэт — между долями
            var seed = 7L
            fun noise(): Double { seed = seed * 6364136223846793005L + 1; return ((seed ushr 11) % 2000) / 1000.0 - 1 }
            val beatLen = (sr * beat).toInt()
            for (k in 0 until bars * beatsPerBar) {
                val start = k * beatLen
                var phase = 0.0
                for (n in 0 until (sr * 0.28).toInt()) {
                    if (start + n >= total) break
                    val t = n / sr
                    val f = 45 + 110 * exp(-t * 28)
                    phase += 2 * PI * f / sr
                    out[start + n] += sin(phase) * exp(-t * 11) * 0.75
                }
                val hat = start + beatLen / 2
                var prev = 0.0
                for (n in 0 until (sr * 0.05).toInt()) {
                    if (hat + n >= total) break
                    val x = noise(); val hp = x - prev; prev = x
                    out[hat + n] += hp * exp(-n / sr * 70) * 0.12
                }
            }
            // мягкое ограничение, чтобы не было щелчков
            return ShortArray(total) { i -> (tanh(out[i] * 1.2) * 0.85 * Short.MAX_VALUE).toInt().toShort() }
        }
    }
}

/** Наклон телефона для параллакса фигур: x, y в -1…1. */
class RecapTilt(context: Context, private val onTilt: (Float, Float) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var sx = 0f; private var sy = 0f
    fun start() { sm.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) } }
    fun stop() = sm.unregisterListener(this)
    override fun onSensorChanged(e: SensorEvent) {
        // gravity: x — наклон вбок, y — вперёд/назад; телефон в руке ~ y=7
        val x = (-e.values[0] / 5.5f).coerceIn(-1f, 1f)
        val y = ((e.values[1] - 7f) / -5.5f).coerceIn(-1f, 1f)
        sx += (x - sx) * 0.15f; sy += (y - sy) * 0.15f
        onTilt(sx, sy)
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
