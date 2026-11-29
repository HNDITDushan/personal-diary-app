package com.personal.mydiary.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personal.mydiary.data.AppDatabase
import com.personal.mydiary.data.DriveBackup
import java.util.concurrent.TimeUnit

/** Backs up to Google Drive once a day while signed in with "Back up every day" on. */
class DriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!DriveBackup.isConnected(context) || !DriveBackup.daily(context)) return Result.success()
        return try {
            val token = DriveBackup.silentToken(context)
            if (token == null) {
                DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Daily backup skipped: sign in to Google again")
                return Result.success()
            }
            val count = DriveBackup.backUp(context, AppDatabase.get(context), token)
            DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Backed up $count items")
            Result.success()
        } catch (e: Exception) {
            DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Backup failed: ${e.message}")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val DAILY = "drive-backup-daily"

        /** Starts or stops the daily backup to match the settings. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (DriveBackup.isConnected(context) && DriveBackup.daily(context)) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS).setConstraints(constraints).build()
                wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                wm.cancelUniqueWork(DAILY)
            }
        }
    }
}
