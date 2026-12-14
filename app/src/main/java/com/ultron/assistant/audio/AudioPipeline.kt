package com.ultron.assistant.audio

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.sqrt

class AudioRingBuffer(capacitySamples: Int = 32_000) {
    private val buffer = ShortArray(capacitySamples)
    private var writeIdx = 0

    @Synchronized
    fun write(samples: ShortArray, count: Int) {
        val n = count.coerceIn(0, samples.size)
        for (i in 0 until n) {
            buffer[writeIdx] = samples[i]
            writeIdx = (writeIdx + 1) % buffer.size
        }
    }

    fun rms(samples: ShortArray, count: Int): Float {
        if (count <= 0) return 0f
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i].toDouble() / Short.MAX_VALUE
            sum += v * v
        }
        return sqrt(sum / count).toFloat().coerceIn(0f, 1f)
    }
}

object WakeTelemetryBus {
    val ringBuffer = AudioRingBuffer(32_000)
    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude = _liveAmplitude.asStateFlow()
    private val _wakeEvents = MutableSharedFlow<Long>(extraBufferCapacity = 4)
    val wakeEvents = _wakeEvents.asSharedFlow()

    @Volatile
    var isPaused = false

    fun updateAmplitude(a: Float) {
        _liveAmplitude.value = a
    }

    fun triggerWake() {
        _wakeEvents.tryEmit(System.currentTimeMillis())
    }
}

class WakeWordForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var running = false

    override fun onCreate() {
        super.onCreate()
        val ch = "ultron_wake"
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(ch, "Ultron Wake", NotificationManager.IMPORTANCE_LOW)
            )
        startForeground(
            101,
            NotificationCompat.Builder(this, ch)
                .setContentTitle("Ultron Voice Wake Armed")
                .setContentText("A16e low-RAM ring buffer active")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build()
        )
        startLoop()
    }

    @SuppressLint("MissingPermission")
    private fun startLoop() {
        running = true
        scope.launch {
            val minBuf = AudioRecord.getMinBufferSize(
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                16_000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
            val chunk = ShortArray(1024)
            var frames = 0
            var lastWake = 0L
            try {
                rec.startRecording()
                while (running && isActive) {
                    if (WakeTelemetryBus.isPaused) {
                        delay(80)
                        continue
                    }
                    val read = rec.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        WakeTelemetryBus.ringBuffer.write(chunk, read)
                        val r = WakeTelemetryBus.ringBuffer.rms(chunk, read)
                        WakeTelemetryBus.updateAmplitude(r)
                        if (r > 0.14f) {
                            frames++
                            val now = System.currentTimeMillis()
                            if (frames >= 5 && now - lastWake > 3500L) {
                                frames = 0
                                lastWake = now
                                WakeTelemetryBus.triggerWake()
                            }
                        } else {
                            frames = (frames - 1).coerceAtLeast(0)
                        }
                    }
                }
            } finally {
                runCatching {
                    rec.stop()
                    rec.release()
                }
            }
        }
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
