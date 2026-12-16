package com.example.dualaudiorouter.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean

class AudioPlayback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val active = AtomicBoolean(false)

    @Volatile
    private var audioTrack: AudioTrack? = null
    private var routingListener: AudioRouting.OnRoutingChangedListener? = null
    private var playbackJob: Job? = null

    var activeBufferSizeBytes: Int = 0
        private set

    fun startLiveStream(
        sampleRateHz: Int,
        preferredDevice: AudioDeviceInfo?,
        useCommunicationUsage: Boolean,
        initialVolume: Float,
        onRoutedDeviceChanged: (AudioDeviceInfo?) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stop()

        val track = createTrack(
            sampleRateHz = sampleRateHz,
            preferredDevice = preferredDevice,
            useCommunicationUsage = useCommunicationUsage,
            volume = initialVolume,
            onRoutedDeviceChanged = onRoutedDeviceChanged,
            onError = onError
        ) ?: return false

        return try {
            track.play()
            audioTrack = track
            active.set(true)
            mainHandler.post { if (audioTrack === track) onRoutedDeviceChanged(track.routedDevice) }
            true
        } catch (t: Throwable) {
            releaseTrack(track)
            onError("AudioTrack.play() failed: ${t.message ?: t::class.java.simpleName}")
            false
        }
    }

    fun writeLiveFrame(samples: ShortArray, count: Int) {
        val track = audioTrack ?: return
        if (!active.get()) return
        try {
            track.write(samples, 0, count, AudioTrack.WRITE_BLOCKING)
        } catch (_: Throwable) {
            // Stream may have been stopped concurrently
        }
    }

    fun playRecordedClip(
        scope: CoroutineScope,
        samples: ShortArray,
        sampleRateHz: Int,
        preferredDevice: AudioDeviceInfo?,
        useCommunicationUsage: Boolean,
        volume: Float,
        onRoutedDeviceChanged: (AudioDeviceInfo?) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        stop()
        if (samples.isEmpty()) {
            onError("No recorded audio clip available.")
            return false
        }

        val track = createTrack(
            sampleRateHz = sampleRateHz,
            preferredDevice = preferredDevice,
            useCommunicationUsage = useCommunicationUsage,
            volume = volume,
            onRoutedDeviceChanged = onRoutedDeviceChanged,
            onError = onError
        ) ?: return false

        try {
            track.play()
        } catch (t: Throwable) {
            releaseTrack(track)
            onError("AudioTrack.play() failed: ${t.message ?: t::class.java.simpleName}")
            return false
        }

        audioTrack = track
        active.set(true)
        mainHandler.post { if (audioTrack === track) onRoutedDeviceChanged(track.routedDevice) }

        playbackJob = scope.launch(Dispatchers.IO) {
            try {
                var offset = 0
                val chunkSize = 1024
                while (isActive && active.get() && offset < samples.size) {
                    val count = (samples.size - offset).coerceAtMost(chunkSize)
                    val written = track.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
                    if (written <= 0) {
                        onError("AudioTrack.write() error code $written")
                        break
                    }
                    offset += written
                }
                // Writes enqueue PCM; wait for the last frame before releasing the track.
                while (isActive && active.get() && track.playbackHeadPosition.toLong() < offset) {
                    delay(10)
                }
            } finally {
                mainHandler.post {
                    if (audioTrack === track && active.get()) {
                        onRoutedDeviceChanged(track.routedDevice)
                        onCompleted()
                    }
                }
            }
        }
        return true
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        try {
            audioTrack?.setVolume(clamped)
        } catch (_: Throwable) {
            // Ignore if track already released
        }
    }

    fun updatePreferredDevice(device: AudioDeviceInfo?): Boolean {
        return audioTrack?.setPreferredDevice(device) ?: false
    }

    fun currentRoutedDevice(): AudioDeviceInfo? = audioTrack?.routedDevice

    fun stop() {
        active.set(false)
        try { audioTrack?.pause(); audioTrack?.flush() } catch (_: Exception) { }
        val job = playbackJob
        playbackJob = null
        if (job != null) {
            runBlocking {
                job.cancelAndJoin()
            }
        }

        val track = audioTrack
        audioTrack = null
        if (track != null) {
            releaseTrack(track)
        }
    }

    private fun createTrack(
        sampleRateHz: Int,
        preferredDevice: AudioDeviceInfo?,
        useCommunicationUsage: Boolean,
        volume: Float,
        onRoutedDeviceChanged: (AudioDeviceInfo?) -> Unit,
        onError: (String) -> Unit
    ): AudioTrack? {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("Unsupported AudioTrack sample rate $sampleRateHz Hz.")
            return null
        }
        val bufferBytes = maxOf(minBuf * 2, 4096)
        activeBufferSizeBytes = bufferBytes

        val attributes = AudioAttributes.Builder()
            .setUsage(
                if (useCommunicationUsage) {
                    AudioAttributes.USAGE_VOICE_COMMUNICATION
                } else {
                    AudioAttributes.USAGE_MEDIA
                }
            )
            .setContentType(
                if (useCommunicationUsage) {
                    AudioAttributes.CONTENT_TYPE_SPEECH
                } else {
                    AudioAttributes.CONTENT_TYPE_MUSIC
                }
            )
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRateHz)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            onError("Failed to initialize AudioTrack: ${t.message ?: t::class.java.simpleName}")
            return null
        }

        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            onError("AudioTrack did not reach STATE_INITIALIZED.")
            return null
        }

        if (preferredDevice != null) {
            val accepted = track.setPreferredDevice(preferredDevice)
            if (!accepted) {
                onError("AudioTrack.setPreferredDevice() rejected the selected output device.")
            }
        }

        track.setVolume(volume.coerceIn(0f, 1f))

        val listener = AudioRouting.OnRoutingChangedListener { router ->
            if (audioTrack === router) onRoutedDeviceChanged(router.routedDevice)
        }
        routingListener = listener
        track.addOnRoutingChangedListener(listener, mainHandler)

        return track
    }

    private fun releaseTrack(track: AudioTrack) {
        val listener = routingListener
        routingListener = null
        try {
            if (listener != null) {
                track.removeOnRoutingChangedListener(listener)
            }
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            track.stop()
        } catch (_: Throwable) {
            // Best effort cleanup
        } finally {
            track.release()
        }
    }
}
