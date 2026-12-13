package com.example.wpalarm

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object Scheduler {
    private const val TIMER_CODE = 999_999
    private const val SNOOZE_BASE = 100_000

    private fun am(c: Context) = c.getSystemService(AlarmManager::class.java)

    private fun fire(c: Context, code: Int, id: Int, label: String?, snz: Boolean) =
        PendingIntent.getBroadcast(
            c, code,
            Intent(c, AlarmReceiver::class.java).putExtra("id", id).putExtra("label", label).putExtra("snz", snz),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun show(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun set(c: Context, at: Long, pi: PendingIntent) =
        am(c).setAlarmClock(AlarmManager.AlarmClockInfo(at, show(c)), pi)

    fun schedule(c: Context, a: Alarm) {
        if (!a.enabled) { cancel(c, a.id); return }
        set(c, a.nextTrigger().toInstant().toEpochMilli(), fire(c, a.id, a.id, null, false))
    }

    fun cancel(c: Context, id: Int) {
        am(c).cancel(fire(c, id, id, null, false))
        am(c).cancel(fire(c, SNOOZE_BASE + id, id, null, true))
    }

    fun snooze(c: Context, id: Int, label: String?, minutes: Int) =
        set(c, System.currentTimeMillis() + minutes * 60_000L, fire(c, SNOOZE_BASE + id, id, label, true))

    fun timer(c: Context, at: Long) = set(c, at, fire(c, TIMER_CODE, -1, "Таймер", true))
    fun cancelTimer(c: Context) = am(c).cancel(fire(c, TIMER_CODE, -1, "Таймер", true))

    fun rescheduleAll(c: Context) = Store.alarms(c).filter { it.enabled }.forEach { schedule(c, it) }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", -1)
        if (!i.getBooleanExtra("snz", false)) {
            val list = Store.alarms(c)
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val a = list[idx]
                if (a.days.isEmpty()) { list[idx] = a.copy(enabled = false); Store.saveAlarms(c, list) }
                else Scheduler.schedule(c, a)   // следующий повтор
            }
        }
        ContextCompat.startForegroundService(c, Intent(c, RingService::class.java).putExtras(i))
    }
}

object Actions {
    fun dismiss(c: Context) {
        c.stopService(Intent(c, RingService::class.java))
        AlarmActivity.current?.finish()
    }

    fun snooze(c: Context, id: Int, label: String?, min: Int) {
        Scheduler.snooze(c, id, label, min)
        dismiss(c)
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == "snooze")
            Actions.snooze(c, i.getIntExtra("id", -1), i.getStringExtra("label"), i.getIntExtra("min", 10))
        else Actions.dismiss(c)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Scheduler.rescheduleAll(c)
}

/**
 * Играет мелодию и показывает уведомление.
 * Телефон разблокирован -> всплывающее окно с кнопками «Повтор» и «Закрыть».
 * Телефон заблокирован -> полноэкранный AlarmActivity (full-screen intent).
 */
class RingService : Service() {
    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val id = i?.getIntExtra("id", -1) ?: -1
        val a = Store.alarms(this).find { it.id == id }
        val label = i?.getStringExtra("label") ?: a?.name?.ifBlank { null } ?: "Будильник"
        val min = a?.snooze ?: 0

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("alarm", "Будильник", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null); enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        ServiceCompat.startForeground(
            this, 1, notification(id, label, min), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
        if (!Store.fullScreen(this)) {
            // Компактный режим: будим экран, меню с кнопками показывается на экране блокировки
            @Suppress("DEPRECATION")
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "wp:ring")
                .acquire(10_000)
        }
        play(a?.sound)
        handler.postDelayed({ stopSelf() }, 10 * 60_000L)   // автоотключение через 10 минут
        return START_NOT_STICKY
    }

    private fun notification(id: Int, label: String, min: Int): Notification {
        fun ext(i: Intent) = i.putExtra("id", id).putExtra("label", label).putExtra("min", min)
        val fl = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val full = PendingIntent.getActivity(this, 1, ext(Intent(this, AlarmActivity::class.java)), fl)
        val dis = PendingIntent.getBroadcast(this, 2, ext(Intent(this, ActionReceiver::class.java).setAction("dismiss")), fl)
        val snz = PendingIntent.getBroadcast(this, 3, ext(Intent(this, ActionReceiver::class.java).setAction("snooze")), fl)
        val fs = Store.fullScreen(this)
        return NotificationCompat.Builder(this, "alarm")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(label)
            .setContentText(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .apply { if (fs) setFullScreenIntent(full, true) }
            .setContentIntent(full)
            .apply { if (min > 0) addAction(0, "Повтор $min мин", snz) }
            .addAction(0, "Закрыть", dis)
            .build()
    }

    private fun play(sound: String?) {
        try {
            val uri = sound?.takeIf { it.isNotEmpty() }?.let(Uri::parse)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                setDataSource(this@RingService, uri)
                isLooping = true
                prepare(); start()
            }
        } catch (e: Exception) { /* нет доступа к файлу — остаётся только вибрация */ }
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release(); player = null
        getSystemService(Vibrator::class.java).cancel()
        super.onDestroy()
    }
}
