package com.ahmedmunna.basseq

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Foreground service that keeps the process (and the audio effects) alive in the background. */
class EqService : Service() {
    private val receiver = AudioSessionReceiver()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var receiverRegistered = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        EqEngine.start(this)
        createChannel()
        startFg(buildNotification(0, true))

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true

        EqEngine.enableGlobal(this)
        running.value = true

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        scope.launch {
            combine(EqEngine.sessionCount, EqRepository.settings) { c, s -> c to s.enabled }
                .collect { (c, en) -> nm.notify(NOTIF_ID, buildNotification(c, en)) }
        }

        // Global mode loop: find playing sessions of ANY app and keep our effects alive.
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val appCtx = applicationContext
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val playing = try { am.isMusicActive } catch (t: Throwable) { false }
                try {
                    if (playing) EqEngine.onScan(SessionScanner.scan(appCtx))
                    EqEngine.watchdog()
                } catch (t: Throwable) {
                }
                delay(if (playing) 2000L else 5000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        if (receiverRegistered) {
            try { unregisterReceiver(receiver) } catch (t: Throwable) { }
        }
        EqEngine.releaseAll()
        running.value = false
        super.onDestroy()
    }

    private fun startFg(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL, "Equalizer service", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(sessions: Int, enabled: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, EqService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (!enabled) "Equalizer bypassed" else "Active · $sessions app session(s)"
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Bass EQ")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_notif), "Stop", stop
                ).build()
            )
            .build()
    }

    companion object {
        private const val CHANNEL = "eq_service"
        private const val NOTIF_ID = 1001
        private const val ACTION_STOP = "com.ahmedmunna.basseq.STOP"

        val running = MutableStateFlow(false)

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, EqService::class.java))
            } catch (t: Throwable) {
                // Background start can be refused by the OS; the service starts when the app is opened.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EqService::class.java))
        }
    }
}
