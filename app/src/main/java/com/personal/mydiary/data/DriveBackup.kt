package com.personal.mydiary.data

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Backups kept in the app's own hidden folder in your Google Drive ("appDataFolder"). Only this app can
 * see that folder, and the app can't see any of your other Drive files. Signing in with the same Google
 * account on a new phone brings the backups back.
 */
object DriveBackup {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val PREFIX = "MyDiary-backup-"
    /** How many days of backups to keep. Only the day's latest backup is kept, so frequent backups don't push out older days. */
    const val KEEP = 7

    data class DriveFile(val id: String, val name: String, val modified: Long, val size: Long)

    // --- Sign-in ---

    private val request: AuthorizationRequest by lazy {
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
    }

    /** Asks Google for access. The result may need the user to pick an account or agree first ([AuthorizationResult.hasResolution]). */
    suspend fun authorize(context: Context): AuthorizationResult =
        Identity.getAuthorizationClient(context).authorize(request).await()

    /** An access token without showing anything, or null when the user has to sign in again. */
    suspend fun silentToken(context: Context): String? {
        val result = authorize(context)
        return if (result.hasResolution()) null else result.accessToken
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
    }

    // --- Settings ---

    private fun prefs(context: Context) = context.getSharedPreferences("drive_backup", Context.MODE_PRIVATE)

    fun isConnected(context: Context) = prefs(context).getBoolean("connected", false)
    fun daily(context: Context) = prefs(context).getBoolean("daily", true)
    fun afterChange(context: Context) = prefs(context).getBoolean("after_change", true)
    fun setAfterChange(context: Context, on: Boolean) = prefs(context).edit().putBoolean("after_change", on).apply()
    fun email(context: Context): String? = prefs(context).getString("email", null)
    fun lastBackup(context: Context): Long? = prefs(context).getLong("last", 0L).takeIf { it > 0 }
    fun lastMessage(context: Context): String? = prefs(context).getString("message", null)

    /**
     * Automatic backups only start once this phone has backed up by hand or restored. Otherwise a new or empty
     * phone that has just signed in would upload its empty data as the newest backup.
     */
    fun isReady(context: Context) = prefs(context).getBoolean("ready", false)
    private fun setReady(context: Context) = prefs(context).edit().putBoolean("ready", true).apply()

    fun setConnected(context: Context, connected: Boolean, email: String? = null) {
        prefs(context).edit().putBoolean("connected", connected).putString("email", email)
            .apply { if (!connected) putBoolean("ready", false) }.apply()
    }

    fun setDaily(context: Context, on: Boolean) = prefs(context).edit().putBoolean("daily", on).apply()
    fun setMessage(context: Context, message: String) = prefs(context).edit().putString("message", message).apply()

    // --- Backup and restore ---

    /**
     * Saves a new backup to Drive and tidies old ones (see [toDelete]). Returns how many items were saved.
     * [manual] is true when you tapped a button, which also lets automatic backups run on this phone from then on.
     */
    suspend fun backUp(context: Context, db: AppDatabase, token: String, manual: Boolean): Int {
        if (!manual && !isReady(context)) error("Automatic backup is off until you back up or restore on this phone")
        val (text, count) = Backup.toJson(db)
        val name = PREFIX + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".json"
        upload(token, name, text)
        toDelete(list(token)).forEach { delete(token, it.id) }
        prefs(context).edit().putLong("last", System.currentTimeMillis()).apply()
        if (manual) setReady(context)
        return count
    }

    /** Replaces everything in the app with [file]'s contents. */
    suspend fun restore(context: Context, db: AppDatabase, token: String, file: DriveFile): Int =
        Backup.restoreJson(context, db, download(token, file.id)).also { setReady(context) }

    /**
     * Backups to remove. For each of the newest [KEEP] days it keeps the latest backup and the biggest one, so a
     * backup with less in it (say from a phone that was just set up) can never push out a fuller one. Older days go.
     */
    internal fun toDelete(files: List<DriveFile>): List<DriveFile> {
        val byDay = files.sortedByDescending { it.modified }.groupBy { it.name.removePrefix(PREFIX).take(10) }
        val keep = byDay.values.take(KEEP).flatMap { day -> listOf(day.first(), day.maxBy { it.size }) }.toSet()
        return files.filter { it !in keep }
    }

    // --- Drive REST API ---

    private val json = Json { ignoreUnknownKeys = true }

    /** The signed-in account's email, to show which account the backups go to. */
    suspend fun accountEmail(token: String): String? = runCatching {
        val body = call("GET", "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)", token)
        json.parseToJsonElement(body).jsonObject["user"]?.jsonObject?.get("emailAddress")?.jsonPrimitive?.content
    }.getOrNull()

    /** This app's backups in Drive, newest first. */
    suspend fun list(token: String): List<DriveFile> {
        val q = URLEncoder.encode("name contains '$PREFIX' and trashed = false", "UTF-8")
        val body = call(
            "GET",
            "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&orderBy=modifiedTime%20desc" +
                "&pageSize=100&fields=files(id,name,modifiedTime,size)",
            token,
        )
        return parseFiles(body)
    }

    internal fun parseFiles(body: String): List<DriveFile> =
        json.parseToJsonElement(body).jsonObject["files"]?.jsonArray.orEmpty().map { it.jsonObject }.map { f ->
            DriveFile(
                id = f.str("id"),
                name = f.str("name"),
                modified = runCatching { Instant.parse(f.str("modifiedTime")).toEpochMilli() }.getOrDefault(0),
                size = f.str("size").toLongOrNull() ?: 0,
            )
        }.sortedByDescending { it.modified }

    private fun JsonObject.str(key: String) = get(key)?.jsonPrimitive?.content.orEmpty()

    private suspend fun upload(token: String, name: String, text: String) {
        val boundary = "mydiary" + System.nanoTime()
        val metadata = buildJsonObject {
            put("name", name)
            put("mimeType", "application/json")
            putJsonArray("parents") { add("appDataFolder") }
        }
        val body = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/json\r\n\r\n$text\r\n--$boundary--"
        call(
            "POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id", token,
            body.toByteArray(), "multipart/related; boundary=$boundary",
        )
    }

    private suspend fun download(token: String, id: String): String =
        call("GET", "https://www.googleapis.com/drive/v3/files/$id?alt=media", token)

    private suspend fun delete(token: String, id: String) {
        call("DELETE", "https://www.googleapis.com/drive/v3/files/$id", token)
    }

    private suspend fun call(
        method: String, url: String, token: String, body: ByteArray? = null, contentType: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", contentType)
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val detail = conn.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
                val message = runCatching {
                    json.parseToJsonElement(detail).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
                }.getOrNull()
                throw IOException("Google Drive said: ${message ?: "error $code"}")
            }
            conn.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            conn.disconnect()
        }
    }
}
