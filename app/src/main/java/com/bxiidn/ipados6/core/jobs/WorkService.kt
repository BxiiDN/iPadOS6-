package com.bxiidn.ipados6.core.jobs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.bxiidn.ipados6.App
import com.bxiidn.ipados6.MainActivity
import com.bxiidn.ipados6.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps long downloads and installs, and every engine run (the iPadOS session, the image build, the prelink), alive
 * while the app is in the background, with what runs in a notification: a foreground service keeps Android from
 * killing the app's process (and with it xnuhost) for its memory.
 */
class WorkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, build("Menyiapkan…", 0, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        scope.launch {
            val graph = (application as App).graph
            val nm = getSystemService(NotificationManager::class.java)
            var idle = 0
            while (true) {
                val active = graph.jobs.jobs.value.filter { it.state.active }
                val engine = graph.engine.running.value
                if (engine != null && active.isEmpty()) {
                    idle = 0
                    nm.notify(NOTIFICATION_ID, build(ENGINE_TEXT[engine] ?: "Engine: $engine", 0, true))
                } else if (active.isEmpty() && !graph.jobs.anyRunning()) {
                    if (++idle >= 3) break
                } else {
                    idle = 0
                    val j = active.first()
                    val text = if (active.size > 1) "${j.title} (+${active.size - 1})" else j.title
                    nm.notify(NOTIFICATION_ID, build(text, (j.fraction * 1000).toInt(), j.total <= 0))
                }
                delay(1000)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun build(text: String, permille: Int, indeterminate: Boolean): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_work)
            .setContentTitle("iPadOS6")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(1000, permille, indeterminate)
            .setContentIntent(pi)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "work"
        private val ENGINE_TEXT = mapOf(
            "session" to "iPadOS berjalan",
            "image-build" to "Membuat image set iPadOS",
            "image-fetch" to "Memeriksa komponen firmware",
            "prelink" to "Menyiapkan kernel.kc",
            "aea" to "Mendekripsi image AEA",
        )
        private const val NOTIFICATION_ID = 6001

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Unduhan dan instalasi", NotificationManager.IMPORTANCE_LOW))
        }

        fun ensureRunning(context: Context) {
            runCatching { context.startForegroundService(Intent(context, WorkService::class.java)) }
        }
    }
}
