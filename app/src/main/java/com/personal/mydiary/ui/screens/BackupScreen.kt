package com.personal.mydiary.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.personal.mydiary.data.Backup
import com.personal.mydiary.data.DriveBackup
import com.personal.mydiary.work.DriveBackupWorker
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import com.google.android.gms.auth.api.identity.Identity
import com.personal.mydiary.diaryApp
import com.personal.mydiary.ui.DiaryScaffold
import com.personal.mydiary.ui.InfoCard
import com.personal.mydiary.util.dayFormat
import com.personal.mydiary.util.millisToDateTime
import com.personal.mydiary.util.timeFormat
import kotlinx.coroutines.launch

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val app = diaryApp()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var lastBackup by remember { mutableStateOf(Backup.lastBackupMillis(context)) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }

    // Google Drive
    var driveConnected by remember { mutableStateOf(DriveBackup.isConnected(context)) }
    var driveEmail by remember { mutableStateOf(DriveBackup.email(context)) }
    var driveLast by remember { mutableStateOf(DriveBackup.lastBackup(context)) }
    var driveDaily by remember { mutableStateOf(DriveBackup.daily(context)) }
    var driveAfterChange by remember { mutableStateOf(DriveBackup.afterChange(context)) }
    var driveFiles by remember { mutableStateOf<List<DriveBackup.DriveFile>?>(null) }
    var pendingDriveRestore by remember { mutableStateOf<DriveBackup.DriveFile?>(null) }
    // What to do once Google has given access, kept while the sign-in screen is showing.
    var afterSignIn by remember { mutableStateOf<(suspend (String) -> String)?>(null) }

    fun run(action: suspend () -> String) {
        busy = true
        status = null
        scope.launch {
            status = runCatching { action() }.getOrElse { "⚠️ ${it.message ?: "Something went wrong"}" }
            busy = false
        }
    }

    suspend fun connected(token: String) {
        val email = DriveBackup.accountEmail(token)
        DriveBackup.setConnected(context, true, email)
        driveConnected = true
        driveEmail = email
        DriveBackupWorker.schedule(context)
    }

    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val action = afterSignIn
        afterSignIn = null
        if (action == null) return@rememberLauncherForActivityResult
        run {
            val token = runCatching { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data).accessToken }
                .getOrNull() ?: error("Google sign-in was cancelled")
            connected(token)
            action(token)
        }
    }

    /** Gets Google's permission (showing the sign-in screen when needed), then runs [action] with an access token. */
    fun withDrive(action: suspend (String) -> String) = run {
        val auth = DriveBackup.authorize(context)
        val pending = auth.pendingIntent
        if (auth.hasResolution() && pending != null) {
            afterSignIn = action
            signIn.launch(IntentSenderRequest.Builder(pending.intentSender).build())
            "Waiting for Google sign-in…"
        } else {
            val token = auth.accessToken ?: error("Google didn't give access")
            connected(token)
            action(token)
        }
    }

    fun driveBackUp() = withDrive { token ->
        val n = DriveBackup.backUp(context, app.db, token, manual = true)
        driveLast = DriveBackup.lastBackup(context)
        "✅ Backed up $n items to Google Drive."
    }

    fun driveListForRestore() = withDrive { token ->
        val files = DriveBackup.list(token)
        if (files.isEmpty()) "No backups in Google Drive for this account yet." else { driveFiles = files; "" }
    }

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) run {
            val n = Backup.export(context, app.db, uri)
            lastBackup = Backup.lastBackupMillis(context)
            "✅ Backed up $n items."
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRestore = uri
    }

    DiaryScaffold(title = "Backup & restore", onBack = onBack) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoCard {
                Text("Google Drive backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Keeps your backups in a private app folder in your Google Drive. Only this app can see it. " +
                        "On a new phone, sign in with the same Google account and restore.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                if (!driveConnected) {
                    Button(onClick = { driveBackUp() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign in with Google and back up")
                    }
                    OutlinedButton(onClick = { driveListForRestore() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Sign in and restore")
                    }
                } else {
                    driveEmail?.let { Text("Signed in as $it", style = MaterialTheme.typography.bodyMedium) }
                    Text(
                        "Last Drive backup: " + (driveLast?.millisToDateTime()?.let { "${it.toLocalDate().format(dayFormat)}, ${it.format(timeFormat)}" } ?: "never"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (!DriveBackup.isReady(context)) {
                        Text(
                            "Automatic backups start after you back up or restore on this phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    DriveBackup.lastMessage(context)?.let {
                        Text("Automatic backup: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.size(8.dp))
                    Button(onClick = { driveBackUp() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Back up to Drive now")
                    }
                    OutlinedButton(onClick = { driveListForRestore() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restore from Drive…")
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            driveAfterChange = !driveAfterChange; DriveBackup.setAfterChange(context, driveAfterChange)
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Back up after every change")
                            Text("About 2 minutes after you add or edit something", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = driveAfterChange, onCheckedChange = { driveAfterChange = it; DriveBackup.setAfterChange(context, it) })
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            driveDaily = !driveDaily; DriveBackup.setDaily(context, driveDaily); DriveBackupWorker.schedule(context)
                        }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Back up every day")
                            Text("Keeps one backup a day for ${DriveBackup.KEEP} days", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = driveDaily, onCheckedChange = {
                            driveDaily = it; DriveBackup.setDaily(context, it); DriveBackupWorker.schedule(context)
                        })
                    }
                    TextButton(onClick = {
                        DriveBackup.setConnected(context, false)
                        driveConnected = false
                        driveEmail = null
                        DriveBackupWorker.schedule(context)
                    }) { Text("Stop using Google Drive") }
                }
            }

            InfoCard {
                Text("Back up your diary", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Saves everything (tasks, diary, places, moods, special days) into one file. " +
                        "In the next screen pick where to save it: choose \"Drive\" from the menu to keep it " +
                        "in your Google Drive, or a folder such as Downloads to keep it on the phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "Last backup: " + (lastBackup?.millisToDateTime()?.let { "${it.toLocalDate().format(dayFormat)}, ${it.format(timeFormat)}" } ?: "never"),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = { createFile.launch(Backup.suggestedFileName()) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.CloudUpload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Back up now")
                }
            }

            InfoCard {
                Text("Restore from a backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Pick a My Diary backup file from your phone or Google Drive. " +
                        "This replaces everything currently in the app.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                OutlinedButton(
                    onClick = { openFile.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.CloudDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore…")
                }
            }

            if (busy) CircularProgressIndicator()
            status?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleSmall) }

            InfoCard {
                Text("Automatic Google backup", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Android also backs up this app's data to your Google account automatically when " +
                        "\"Backup by Google One\" is on in your phone settings, and restores it when you set up a new phone.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    driveFiles?.let { files ->
        AlertDialog(
            onDismissRequest = { driveFiles = null },
            title = { Text("Restore which backup?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    files.forEachIndexed { i, f ->
                        if (i > 0) HorizontalDivider()
                        val at = f.modified.millisToDateTime()
                        Column(Modifier.fillMaxWidth().clickable { driveFiles = null; pendingDriveRestore = f }.padding(vertical = 10.dp)) {
                            Text("${at.toLocalDate().format(dayFormat)}, ${at.format(timeFormat)}" + if (i == 0) " (latest)" else "")
                            Text("${f.size / 1024} KB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { driveFiles = null }) { Text("Cancel") } },
        )
    }

    pendingDriveRestore?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDriveRestore = null },
            title = { Text("Replace all data?") },
            text = { Text("Everything currently in My Diary will be replaced by this Google Drive backup.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDriveRestore = null
                    withDrive { token -> "✅ Restored ${DriveBackup.restore(context, app.db, token, file)} items from Google Drive." }
                }) { Text("Restore", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDriveRestore = null }) { Text("Cancel") } },
        )
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Replace all data?") },
            text = { Text("Everything currently in My Diary will be replaced by the contents of this backup.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    run { "✅ Restored ${Backup.restore(context, app.db, uri)} items." }
                }) { Text("Restore", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }
}
