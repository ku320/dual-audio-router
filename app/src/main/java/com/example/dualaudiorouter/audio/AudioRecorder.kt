package com.example.dualaudiorouter.audio

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioRouting
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.sqrt

data class AudioLevelMetrics(
    val normalizedAmplitude: Float,
    val peakDb: Float
)

object AudioMetrics {
    fun computeLevel(samples: ShortArray, count: Int): AudioLevelMetrics {
        if (count <= 0 || samples.isEmpty()) {
            return AudioLevelMetrics(normalizedAmplitude = 0f, peakDb = -60f)
        }
        val safeCount = count.coerceAtMost(samples.size)
        var sumSquares = 0.0
        for (i in 0 until safeCount) {
            val s = samples[i].toDouble()
            sumSquares += s * s
        }
        val rms = sqrt(sumSquares / safeCount)
        val normalized = (rms / 12000.0).toFloat().coerceIn(0f, 1f)
        val db = if (rms <= 1.0) {
            -60f
        } else {
            (20.0 * log10(rms / 32768.0)).toFloat().coerceIn(-60f, 0f)
        }
        return AudioLevelMetrics(normalizedAmplitude = normalized, peakDb = db)
    }
}

class AudioRecorder {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)

    @Volatile
    private var audioRecord: AudioRecord? = null
    private var routingListener: AudioRouting.OnRoutingChangedListener? = null
    private var captureJob: Job? = null

    private var recordedSamples = ShortArray(0)
    private var recordedCount = 0

    var activeSampleRateHz: Int = 48000
        private set
    var activeBufferSizeBytes: Int = 0
        private set

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        preferredDevice: AudioDeviceInfo?,
        audioSource: Int = MediaRecorder.AudioSource.MIC,
        recordToBuffer: Boolean,
        onRoutedDeviceChanged: (AudioDeviceInfo?) -> Unit,
        onLevelUpdate: (AudioLevelMetrics) -> Unit,
        onAudioFrame: ((ShortArray, Int) -> Unit)? = null,
        onError: (String) -> Unit
    ): Boolean {
        stop()

        val config = selectSupportedInputConfig()
        if (config == null) {
            onError("No supported AudioRecord configuration found on this device.")
            return false
        }

        val (sampleRate, bufferBytes) = config
        activeSampleRateHz = sampleRate
        activeBufferSizeBytes = bufferBytes

        val record = try {
            AudioRecord.Builder()
                .setAudioSource(audioSource)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .build()
        } catch (t: Throwable) {
            onError("Failed to initialize AudioRecord: ${t.message ?: t::class.java.simpleName}")
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            onError("AudioRecord did not reach STATE_INITIALIZED.")
            return false
        }

        if (preferredDevice != null) {
            val accepted = record.setPreferredDevice(preferredDevice)
            if (!accepted) {
                onError("AudioRecord.setPreferredDevice() rejected the selected input device.")
            }
        }

        val listener = AudioRouting.OnRoutingChangedListener { router ->
            if (audioRecord === router) onRoutedDeviceChanged(router.routedDevice)
        }
        record.addOnRoutingChangedListener(listener, mainHandler)

        if (recordToBuffer) {
            val maxSamples = sampleRate * MAX_RECORD_SECONDS
            recordedSamples = ShortArray(maxSamples)
            recordedCount = 0
        }

        try {
            record.startRecording()
        } catch (t: Throwable) {
            record.removeOnRoutingChangedListener(listener)
            record.release()
            onError("AudioRecord.startRecording() failed: ${t.message ?: t::class.java.simpleName}")
            return false
        }

        audioRecord = record
        routingListener = listener
        running.set(true)

        // Query initial routed device after startRecording()
        mainHandler.post {
            if (audioRecord === record) onRoutedDeviceChanged(record.routedDevice)
        }

        captureJob = scope.launch(Dispatchers.IO) {
            val readBuffer = ShortArray((bufferBytes / 2).coerceAtLeast(512))
            while (isActive && running.get()) {
                val read = record.read(readBuffer, 0, readBuffer.size)
                if (read > 0) {
                    val metrics = AudioMetrics.computeLevel(readBuffer, read)
                    onLevelUpdate(metrics)

                    if (recordToBuffer) {
                        appendRecorded(readBuffer, read)
                    }
                    if (onAudioFrame != null) {
                        val copy = readBuffer.copyOf(read)
                        onAudioFrame(copy, read)
                    }
                } else if (read < 0) {
                    onError("AudioRecord.read() error code $read")
                    break
                }
            }
        }

        return true
    }

    fun updatePreferredDevice(device: AudioDeviceInfo?): Boolean {
        val record = audioRecord ?: return false
        val ok = record.setPreferredDevice(device)
        mainHandler.post {
            // Re-read routed device cleanly if listener hasn't fired yet
        }
        return ok
    }

    fun currentRoutedDevice(): AudioDeviceInfo? = audioRecord?.routedDevice

    fun getRecordedClip(): Pair<ShortArray, Int> {
        return recordedSamples.copyOf(recordedCount) to activeSampleRateHz
    }

    fun getRecordedDurationMs(): Long {
        if (activeSampleRateHz <= 0) return 0L
        return (recordedCount * 1000L) / activeSampleRateHz
    }

    fun hasRecordedClip(): Boolean = recordedCount > 0

    fun stop() {
        running.set(false)
        try { audioRecord?.stop() } catch (_: Exception) { }
        val job = captureJob
        captureJob = null
        if (job != null) {
            runBlocking {
                job.cancelAndJoin()
            }
        }

        val record = audioRecord
        audioRecord = null
        val listener = routingListener
        routingListener = null

        if (record != null) {
            try {
                if (listener != null) {
                    record.removeOnRoutingChangedListener(listener)
                }
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: Throwable) {
                // Best effort stop during cleanup
            } finally {
                record.release()
            }
        }
    }

    private fun appendRecorded(samples: ShortArray, count: Int) {
        val remaining = recordedSamples.size - recordedCount
        if (remaining <= 0) return
        val toCopy = count.coerceAtMost(remaining)
        System.arraycopy(samples, 0, recordedSamples, recordedCount, toCopy)
        recordedCount += toCopy
    }

    private fun selectSupportedInputConfig(): Pair<Int, Int>? {
        for (rate in CANDIDATE_SAMPLE_RATES) {
            val minSize = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minSize > 0) {
                return rate to maxOf(minSize * 2, 4096)
            }
        }
        return null
    }

    companion object {
        private val CANDIDATE_SAMPLE_RATES = intArrayOf(48000, 44100, 16000)
        private const val MAX_RECORD_SECONDS = 30
    }
}
