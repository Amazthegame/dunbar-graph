package com.example.dunbargraph.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WorkScheduler {

    fun scheduleDailyDriftEvaluation(context: Context) {
        val workRequest = PeriodicWorkRequestBuilder<DunbarDriftWorker>(
            24, TimeUnit.HOURS,
            1, TimeUnit.HOURS
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DunbarDriftWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    fun schedulePulseReminders(context: Context) {
        val workRequest = PeriodicWorkRequestBuilder<PulseReminderWorker>(
            6, TimeUnit.HOURS,
            1, TimeUnit.HOURS
        ).build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PulseReminderWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )
    }

    fun cancelPulseReminders(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PulseReminderWorker.WORK_NAME)
    }

    fun triggerImmediateDriftCheck(context: Context) {
        val oneTimeRequest = OneTimeWorkRequestBuilder<DunbarDriftWorker>().build()
        WorkManager.getInstance(context).enqueue(oneTimeRequest)
    }

    fun triggerImmediatePulseReminderCheck(context: Context) {
        val oneTimeRequest = OneTimeWorkRequestBuilder<PulseReminderWorker>().build()
        WorkManager.getInstance(context).enqueue(oneTimeRequest)
    }
}
