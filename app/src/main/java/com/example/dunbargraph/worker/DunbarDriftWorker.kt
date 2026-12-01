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
import com.example.dunbargraph.data.graph.LayerHistoryEntity
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.domain.engine.DunbarEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

class DunbarDriftWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repository = DunbarRepository(context)
        val result = repository.applyDriftPass(Instant.now())

        if (result.driftAlertCount > 0 || result.decayCount > 0) {
            sendNotification(result.driftAlertCount, result.decayCount)
        }

        Result.success()
    }

    private fun sendNotification(driftCount: Int, decayCount: Int) {
        val channelId = CHANNEL_ID
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Relationship Drift Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when close relationships exceed their silence threshold in Dunbar rings."
            }
            notificationManager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (decayCount > 0) {
            "Dunbar Graph: $decayCount Relationship Demoted"
        } else {
            "Dunbar Graph: Drift Alert"
        }

        val message = when {
            decayCount > 0 && driftCount > 0 ->
                "$decayCount contact(s) decayed to an outer ring; $driftCount in active drift alert."
            decayCount > 0 ->
                "$decayCount contact(s) decayed to an outer ring due to extended silence."
            else ->
                "$driftCount relationship(s) have exceeded their silence threshold in Dunbar rings."
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$message Tap to open your graph and view recommendations."))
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
        const val CHANNEL_ID = "dunbar_drift_channel"
        const val NOTIFICATION_ID = 1001
        const val WORK_NAME = "DunbarDailyDriftEvaluation"
    }
}
