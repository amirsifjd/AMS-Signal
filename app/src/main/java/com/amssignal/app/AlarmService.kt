package com.amssignal.app

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.*
import androidx.core.app.NotificationCompat

class AlarmService : Service() {
    companion object {
        const val ACTION_START = "com.amssignal.app.START_ALARM"
        const val ACTION_STOP = "com.amssignal.app.STOP_ALARM"
        const val EXTRA_EVENT_KEY = "event_key"
        private const val CHANNEL_ID = "ams_alarm"
        private const val NOTIFICATION_ID = 7001
    }

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var screenReceiver: BroadcastReceiver? = null
    private val timeout = Runnable { stopAlarm() }
    private val segmentLoop = object : Runnable {
        override fun run() {
            val p = player ?: return
            val prefs = getSharedPreferences("ams_settings", MODE_PRIVATE)
            val endMs = prefs.getLong("sound_end_ms", 0L)
            val startMs = prefs.getLong("sound_start_ms", 0L)
            if (endMs > startMs && p.isPlaying && p.currentPosition >= endMs) {
                p.seekTo(startMs.toInt())
            }
            if (p.isPlaying) handler.postDelayed(this, 80)
        }
    }

    override fun onCreate() { super.onCreate(); createChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopAlarm()
            ACTION_START -> {
                startForeground(NOTIFICATION_ID, buildNotification())
                startAlarm()
            }
        }
        return START_NOT_STICKY
    }

    private fun startAlarm() {
        if (player?.isPlaying == true) return
        val prefs = getSharedPreferences("ams_settings", MODE_PRIVATE)
        val customUri = prefs.getString("custom_sound_uri", null)?.let { Uri.parse(it) }
        if (customUri != null) {
            try {
                val startMs = prefs.getLong("sound_start_ms", 0L).toInt().coerceAtLeast(0)
                val endMs = prefs.getLong("sound_end_ms", 0L).toInt()
                player = MediaPlayer().apply {
                    setAudioAttributes(AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                    setDataSource(this@AlarmService, customUri)
                    setOnPreparedListener { mp ->
                        val safeStart = startMs.coerceAtMost((mp.duration - 500).coerceAtLeast(0))
                        mp.seekTo(safeStart)
                        mp.isLooping = endMs <= safeStart || endMs > mp.duration
                        mp.start()
                        if (!mp.isLooping) handler.post(segmentLoop)
                    }
                    setOnErrorListener { failedPlayer, _, _ ->
                        try { failedPlayer.release() } catch (_: Exception) {}
                        player = null
                        playDefaultAlarm()
                        true
                    }
                    prepareAsync()
                }
            } catch (_: Exception) { playDefaultAlarm() }
        } else playDefaultAlarm()

        val seconds = prefs.getInt("duration_seconds", 30)
        if (seconds > 0) handler.postDelayed(timeout, seconds * 1000L)
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) stopAlarm()
            }
        }
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    private fun playDefaultAlarm() {
        try {
            val uri = android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI
                ?: android.provider.Settings.System.DEFAULT_NOTIFICATION_URI
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {
            try {
                val fallback = android.provider.Settings.System.DEFAULT_NOTIFICATION_URI
                player = MediaPlayer().apply { setDataSource(this@AlarmService, fallback); isLooping = true; prepare(); start() }
            } catch (_: Exception) { }
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, AlarmService::class.java).setAction(ACTION_STOP)
        val pending = PendingIntent.getService(this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("AMS Signal")
            .setContentText("اعلان کانال دریافت شد")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "پاسخ دادم", pending)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "هشدار AMS Signal", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun stopAlarm() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(segmentLoop)
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
        screenReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        screenReceiver = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(timeout)
        handler.removeCallbacks(segmentLoop)
        try { player?.release() } catch (_: Exception) { }
        player = null
        screenReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
