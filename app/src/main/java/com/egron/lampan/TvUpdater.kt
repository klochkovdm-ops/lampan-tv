package com.egron.lampan

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private const val UPDATE_URL =
    "https://github.com/klochkovdm-ops/lampan-tv/releases/download/lampan-tv-latest/Lampan-TV.apk"
private const val APK_MIME = "application/vnd.android.package-archive"

/** Android still owns the final install confirmation. Never launch an unverified APK. */
@Suppress("DEPRECATION")
private fun validateUpdate(context: Context, name: String): String? {
    if (!name.matches(Regex("Lampan-TV-[0-9]+[.]apk"))) return "Некорректное имя APK"
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: return "Папка загрузки недоступна"
    val file = File(dir, name)
    if (!file.isFile || file.length() == 0L) return "APK не найден"
    val pm = context.packageManager
    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    val downloaded = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
        ?: return "Не удалось прочитать APK"
    if (downloaded.packageName != context.packageName) return "Неверный пакет приложения"
    val oldSignatures = installed.signatures?.toSet().orEmpty()
    val newSignatures = downloaded.signatures?.toSet().orEmpty()
    if (oldSignatures.isEmpty() || newSignatures != oldSignatures) return "Подпись APK не совпадает"
    if (downloaded.longVersionCode <= installed.longVersionCode) return "Уже установлена актуальная версия"
    return null
}

@Composable
internal fun TvUpdateControl() {
    val context = LocalContext.current
    val owner = context as? LifecycleOwner
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val prefs = remember { context.getSharedPreferences("tv_update", Context.MODE_PRIVATE) }
    val currentVersion = BuildConfig.VERSION_CODE
    var id by remember {
        mutableStateOf(
            if (prefs.getInt("from_version", -1) == currentVersion && prefs.getBoolean("pending", false))
                prefs.getLong("download", -1L)
            else -1L
        )
    }
    var status by remember { mutableStateOf(if (id >= 0) "Загрузка обновления…" else "Обновить приложение") }
    var busy by remember { mutableStateOf(id >= 0) }
    var requestingPermission by remember { mutableStateOf(false) }

    fun finishAttempt(message: String) {
        prefs.edit().putBoolean("pending", false).apply()
        id = -1L
        busy = false
        status = message
    }

    fun startDownload() {
        try {
            val previous = prefs.getLong("download", -1L)
            if (previous >= 0) runCatching { manager.remove(previous) }
            prefs.edit().clear().apply()
            val name = "Lampan-TV-" + System.currentTimeMillis() + ".apk"
            val request = DownloadManager.Request(Uri.parse(UPDATE_URL))
                .setTitle("Lampan TV")
                .setMimeType(APK_MIME)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            val newId = manager.enqueue(request)
            prefs.edit().putLong("download", newId).putString("file", name)
                .putInt("from_version", currentVersion).putBoolean("pending", true).apply()
            busy = true
            status = "Загрузка обновления…"
            id = newId
        } catch (e: Exception) {
            finishAttempt("Не удалось начать загрузку. Повторить")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        requestingPermission = false
        if (context.packageManager.canRequestPackageInstalls()) startDownload()
        else status = "Разрешите установку обновлений"
    }

    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // The running process is normally replaced after a successful self-update.
        // Returning without replacement means a retry is allowed, not an auto-install loop.
        busy = false
        status = "Обновить приложение"
    }

    LaunchedEffect(Unit) {
        if (prefs.getInt("from_version", -1) != currentVersion) {
            val previous = prefs.getLong("download", -1L)
            if (previous >= 0) runCatching { manager.remove(previous) }
            prefs.edit().clear().apply()
        }
    }

    LaunchedEffect(id) {
        val downloadId = id
        if (downloadId < 0) return@LaunchedEffect
        busy = true
        try {
            while (true) {
                val snapshot = withContext(Dispatchers.IO) {
                    manager.query(DownloadManager.Query().setFilterById(downloadId)).use { c ->
                        if (!c.moveToFirst()) Triple(DownloadManager.STATUS_FAILED, 0L, -1L)
                        else Triple(
                            c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                            c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                        )
                    }
                }
                val (state, bytes, total) = snapshot
                if (state == DownloadManager.STATUS_FAILED) {
                    finishAttempt("Ошибка загрузки. Повторить")
                    break
                }
                if (state == DownloadManager.STATUS_SUCCESSFUL) {
                    status = "Проверка обновления…"
                    val name = prefs.getString("file", null).orEmpty()
                    val error = withContext(Dispatchers.IO) { validateUpdate(context, name) }
                    if (error != null) {
                        finishAttempt(error)
                        break
                    }
                    // Do not pop up the installer over another app or while the TV is asleep.
                    while (owner != null && !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delay(300)
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        finishAttempt("Разрешите установку и повторите")
                        break
                    }
                    val uri = manager.getUriForDownloadedFile(downloadId) ?: error("APK unavailable")
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, APK_MIME)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    prefs.edit().putBoolean("pending", false).apply()
                    status = "Подтвердите установку в Android"
                    installer.launch(intent)
                    break
                }
                status = if (total > 0) "Загрузка обновления: ${(bytes * 100 / total).coerceIn(0L, 100L)}%"
                else "Загрузка обновления…"
                delay(500)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            finishAttempt("Не удалось проверить или открыть APK. Повторить")
        }
    }

    OutlinedButton(
        modifier = Modifier.fillMaxWidth().tvFocus(),
        enabled = !busy && !requestingPermission,
        onClick = {
            if (context.packageManager.canRequestPackageInstalls()) startDownload()
            else {
                try {
                    requestingPermission = true
                    status = "Разрешите установку приложений"
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                } catch (e: Exception) {
                    requestingPermission = false
                    status = "Откройте разрешение на установку в настройках Android"
                }
            }
        },
    ) { Text(status) }
}
