package com.example.dualaudiorouter.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.example.dualaudiorouter.MainActivity
import com.example.dualaudiorouter.audio.AudioProfilePolicy
import com.example.dualaudiorouter.audio.AudioRuntime
import com.example.dualaudiorouter.model.AudioTestMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** User-started, non-restarting microphone/playback session. Never routes other apps. */
class AudioRoutingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val runtime by lazy { AudioRuntime.get(this) }
    private val engine get() = runtime.engine
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private var focus: AudioFocusRequest? = null
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Audio routing tests", NotificationManager.IMPORTANCE_LOW)
        )
        scope.launch {
            engine.state.collect { state ->
                if (lastStartId != 0 && !state.isProbing && state.testMode == AudioTestMode.OFF) {
                    abandonFocus()
                    engine.restoreAudioConfiguration()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelfResult(lastStartId)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val action = intent?.action
        if (action == STOP || action !in setOf(APPLY, RECORD, MONITOR, PLAY, FINISH_RECORD)) {
            engine.stopAllAudio()
            abandonFocus()
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        try {
            val captures = action == APPLY || action == RECORD || action == MONITOR
            if (captures && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                error("Microphone permission is required. Open the app to grant it.")
            }
            val notification = notification()
            if (Build.VERSION.SDK_INT >= 29) {
                val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    (if (captures && Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
                startForeground(NOTIFICATION_ID, notification, types)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            if (action != FINISH_RECORD) engine.stopAllAudio()
            abandonFocus()
            val state = engine.state.value
            val communication = AudioProfilePolicy.resolve(state.requestedInput, state.requestedOutput, state.bluetoothProfileMode).useCommunicationUsage
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(if (communication) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(if (communication) AudioAttributes.CONTENT_TYPE_SPEECH else AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener({ change ->
                    if (change < 0) {
                        engine.reportSessionFailure("Audio focus lost ($change). Test stopped; restart it explicitly.")
                        abandonFocus()
                        stopSelf()
                    }
                }, Handler(Looper.getMainLooper()))
                .build()
            focus = request
            if (audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                error("Audio focus was denied. Test was not started.")
            }
            when (action) {
                APPLY -> engine.applyAndVerifyRoute(true)
                RECORD -> engine.startRecordTest(true)
                MONITOR -> engine.startLiveMonitor(true)
                PLAY -> engine.playRecordedClip()
                FINISH_RECORD -> engine.stopRecordingAndPlay()
            }
        } catch (e: Exception) {
            engine.reportSessionFailure("Session could not start: ${e.message}")
            abandonFocus()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val stop = PendingIntent.getService(this, 1, Intent(this, AudioRoutingService::class.java).setAction(STOP), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Dual Audio Router test active")
            .setContentText("Audio test inside this app. Tap Stop to end microphone and playback.")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    private fun abandonFocus() {
        focus?.let { audioManager.abandonAudioFocusRequest(it) }
        focus = null
    }

    override fun onDestroy() {
        scope.cancel()
        engine.stopAllAudio()
        abandonFocus()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val APPLY = "route.APPLY"
        const val RECORD = "route.RECORD"
        const val MONITOR = "route.MONITOR"
        const val PLAY = "route.PLAY"
        const val FINISH_RECORD = "route.FINISH_RECORD"
        const val STOP = "route.STOP"
        private const val CHANNEL = "routing_session"
        private const val NOTIFICATION_ID = 1001

        /** Call only from an explicit action in the visible Activity. */
        fun send(context: Context, action: String) {
            val runtime = AudioRuntime.get(context)
            if (action == STOP) {
                runtime.engine.stopAllAudio()
                context.stopService(Intent(context, AudioRoutingService::class.java))
                return
            }
            try {
                context.startForegroundService(Intent(context, AudioRoutingService::class.java).setAction(action))
            } catch (e: Exception) {
                runtime.engine.reportSessionFailure("Open the app to start audio: ${e.message}")
            }
        }
    }
}
