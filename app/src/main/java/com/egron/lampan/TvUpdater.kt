package com.egron.lampan

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

@Composable
internal fun TvUpdateControl() {
    val context = LocalContext.current
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val prefs = remember { context.getSharedPreferences("tv_update", Context.MODE_PRIVATE) }
    var id by remember { mutableStateOf(prefs.getLong("download", -1L)) }
    var status by remember { mutableStateOf("Скачать новую версию") }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id < 0) return@LaunchedEffect
        busy = true
        while (true) {
            val state = manager.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (c.moveToFirst()) c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else DownloadManager.STATUS_FAILED
            }
            if (state == DownloadManager.STATUS_SUCCESSFUL) {
                ready = true
                busy = false
                status = "Установить обновление"
                break
            }
            if (state == DownloadManager.STATUS_FAILED) {
                busy = false
                ready = false
                status = "Ошибка загрузки. Повторить"
                break
            }
            status = "Загрузка обновления…"
            delay(1000)
        }
    }
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().tvFocus(),
        enabled = !busy,
        onClick = {
            try {
                if (ready) {
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                        status = "Разрешите установку и нажмите снова"
                    } else {
                        val uri = manager.getUriForDownloadedFile(id) ?: error("APK unavailable")
                        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        })
                    }
                } else {
                    val request = DownloadManager.Request(Uri.parse("https://github.com/klochkovdm-ops/lampan-tv/releases/download/lampan-tv-latest/Lampan-TV.apk"))
                        .setTitle("Lampan TV")
                        .setMimeType("application/vnd.android.package-archive")
                        .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "Lampan-TV-" + System.currentTimeMillis() + ".apk")
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    id = manager.enqueue(request)
                    prefs.edit().putLong("download", id).apply()
                }
            } catch (e: Exception) {
                status = "Ошибка: " + (e.message ?: "не удалось обновить")
            }
        }
    ) { Text(status) }
    if (ready) {
        OutlinedButton(modifier = Modifier.fillMaxWidth().tvFocus(), onClick = {
            manager.remove(id)
            prefs.edit().remove("download").apply()
            id = -1L
            ready = false
            status = "Скачать новую версию"
        }) { Text("Скачать заново") }
    }
}
