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

/** Backs up to Google Drive once a day, and shortly after anything changes, while signed in and switched on. */
class DriveBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val afterChange = inputData.getBoolean(AFTER_CHANGE, false)
        val wanted = if (afterChange) DriveBackup.afterChange(context) else DriveBackup.daily(context)
        if (!DriveBackup.isConnected(context) || !wanted || !DriveBackup.isReady(context)) return Result.success()
        return try {
            val token = DriveBackup.silentToken(context)
            if (token == null) {
                DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Backup skipped: sign in to Google again")
                return Result.success()
            }
            val count = DriveBackup.backUp(context, AppDatabase.get(context), token, manual = false)
            DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Backed up $count items")
            Result.success()
        } catch (e: Exception) {
            DriveBackup.setMessage(context, "${SheetSyncWorker.stamp()} · Backup failed: ${e.message}")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val DAILY = "drive-backup-daily"
        private const val SOON = "drive-backup-soon"
        private const val AFTER_CHANGE = "after_change"

        /**
         * Backs up about two minutes after a change. Each call pushes the time back, so a burst of edits
         * (or a bill with many lines) makes one backup.
         */
        fun backupSoon(context: Context, delaySeconds: Long = 120) {
            if (!DriveBackup.isConnected(context) || !DriveBackup.afterChange(context) || !DriveBackup.isReady(context)) return
            val request = androidx.work.OneTimeWorkRequestBuilder<DriveBackupWorker>()
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setInputData(androidx.work.workDataOf(AFTER_CHANGE to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, androidx.work.ExistingWorkPolicy.REPLACE, request)
        }

        /** Starts or stops the daily backup to match the settings. */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            if (DriveBackup.isConnected(context) && DriveBackup.daily(context)) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
                // Not straight away: the first daily backup comes a day after signing in.
                val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(1, TimeUnit.DAYS)
                    .setConstraints(constraints)
                    .build()
                wm.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                wm.cancelUniqueWork(DAILY)
            }
        }
    }
}
