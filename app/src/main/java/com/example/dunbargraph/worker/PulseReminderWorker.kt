package com.example.dunbargraph.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.dunbargraph.data.graph.GraphDatabase
import com.example.dunbargraph.data.reminders.PulseReminderManager
import com.example.dunbargraph.domain.reminders.PulseReminderPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class PulseReminderWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val reminderManager = PulseReminderManager(context)
        if (!reminderManager.isRemindersEnabled()) {
            return@withContext Result.success()
        }

        val graphDb = GraphDatabase.getInstance(context)
        val allNodes = graphDb.graphNodeDao().getAllNodesSync()
        val allPulses = graphDb.pulseCheckDao().getAllPulseChecksSync()
        val latestPulseByNode = allPulses.groupBy { it.nodeId }
            .mapValues { (_, checks) -> checks.maxByOrNull { it.timestampEpochMs }?.timestampEpochMs }

        val now = Instant.now()
        val nowMs = now.toEpochMilli()
        val dueCount = allNodes.count { node ->
            val lastPulseMs = latestPulseByNode[node.nodeId]
            PulseReminderPolicy.isDue(
                currentRing = node.currentRing,
                lastPulseEpochMs = lastPulseMs,
                classifiedAtEpochMs = node.classifiedAtEpochMs,
                nowEpochMs = nowMs
            )
        }

        val lastNotifiedEpochDay = reminderManager.getLastNotifiedEpochDay()
        val localTime = LocalTime.now()

        if (PulseReminderPolicy.shouldNotify(nowMs, lastNotifiedEpochDay, dueCount, localTime)) {
            sendNotification(dueCount)
            reminderManager.setLastNotifiedEpochDay(LocalDate.now().toEpochDay())
        }

        Result.success()
    }

    private fun sendNotification(dueCount: Int) {
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(MainActivity.EXTRA_OPEN_QUICK_PULSE, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            2001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = PulseReminderPolicy.buildNotificationText(dueCount)

        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Dunbar Graph")
            .setContentText(message)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Dunbar Graph")
            .setContentText(message)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Handled if POST_NOTIFICATIONS is not granted
        }
    }

    companion object {
        const val CHANNEL_ID = "pulse_reminders"
        const val NOTIFICATION_ID = 2002
        const val WORK_NAME = "DunbarDailyPulseReminder"

        fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Pulse Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Periodic reminders for relationship check-ins."
                }
                notificationManager?.createNotificationChannel(channel)
            }
        }
    }
}
