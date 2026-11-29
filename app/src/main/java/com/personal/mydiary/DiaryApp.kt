package com.personal.mydiary

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.personal.mydiary.data.AppDatabase
import com.personal.mydiary.data.ensureCashAccount
import com.personal.mydiary.work.DailyWorker
import com.personal.mydiary.work.Notifications
import com.personal.mydiary.work.SheetSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DiaryApp : Application() {
    val db: AppDatabase by lazy { AppDatabase.get(this) }

    /** Outlives screens so a save is never cancelled by navigating away. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun launch(block: suspend AppDatabase.() -> Unit) {
        scope.launch {
            db.block()
            SheetSyncWorker.syncSoon(this@DiaryApp)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannel(this)
        scope.launch { ensureCashAccount(db) }
        DailyWorker.schedule(this)
        SheetSyncWorker.schedule(this)
        com.personal.mydiary.work.DriveBackupWorker.schedule(this)
        // Any change to any table, however it was made, schedules a Drive backup a couple of minutes later.
        db.invalidationTracker.addObserver(object : androidx.room.InvalidationTracker.Observer(
            arrayOf(
                "tasks", "appointments", "entries", "occasions", "places", "moods", "accounts", "money_txns",
                "card_statements", "loans", "water", "shopping_bills", "shopping_items",
            ),
        ) {
            override fun onInvalidated(tables: Set<String>) {
                com.personal.mydiary.work.DriveBackupWorker.backupSoon(this@DiaryApp)
            }
        })
        SheetSyncWorker.syncSoon(this, delaySeconds = 5)
    }
}

@Composable
fun diaryApp(): DiaryApp = LocalContext.current.applicationContext as DiaryApp
