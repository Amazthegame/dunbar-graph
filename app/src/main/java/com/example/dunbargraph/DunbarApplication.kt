package com.example.dunbargraph

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.BuildConfig
import com.example.dunbargraph.data.repository.DunbarRepository
import com.example.dunbargraph.worker.DunbarDriftWorker
import com.example.dunbargraph.worker.WorkScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DunbarApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()

        // 1. Initialize SQLCipher native library
        try {
            System.loadLibrary("sqlcipher")
        } catch (_: UnsatisfiedLinkError) {
        } catch (_: Exception) {
        }

        // 2. Create notification channel for drift alerts
        createNotificationChannel()

        // 3. Schedule daily WorkManager evaluation
        try {
            WorkScheduler.scheduleDailyDriftEvaluation(this)
        } catch (_: Exception) {
            // Handled in local JVM test environments where WorkManager is not initialized
        }

        // 4. Seed initial sample data ONLY in debug builds
        if (BuildConfig.DEBUG) {
            applicationScope.launch {
                try {
                    val repository = DunbarRepository(this@DunbarApplication)
                    repository.seedSampleDataIfEmpty()
                } catch (_: Exception) {
                    // Handled if Keystore / Vault is locked
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                DunbarDriftWorker.CHANNEL_ID,
                "Dunbar Drift Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Periodic alerts when close Dunbar ring relationships drift beyond silence thresholds."
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }
}
