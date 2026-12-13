package com.egron.lampan

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

private const val RELEASE = "https://github.com/klochkovdm-ops/lampan-tv/releases/download/lampan-tv-latest/"
private const val APK_MIME = "application/vnd.android.package-archive"
private const val MAX_APK = 150L * 1024 * 1024
private data class TvRelease(val code: Long, val name: String, val size: Long, val hash: String)

private fun connectUpdate(address: String): HttpsURLConnection {
    var url = URL(address)
    repeat(6) {
        if (url.protocol != "https" || url.userInfo != null ||
            (url.port != -1 && url.port != 443) ||
            url.host !in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com"))
            throw IOException("Недопустимый адрес обновления")
        val c = url.openConnection() as HttpsURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.useCaches = false
        c.setRequestProperty("Cache-Control", "no-cache")
        c.setRequestProperty("User-Agent", "Lampan-TV-Updater")
        try {
            val status = c.responseCode
            if (status == 200) return c
            if (status !in 300..399) throw IOException("HTTP $status")
            url = URL(url, c.getHeaderField("Location") ?: throw IOException("Нет адреса перенаправления"))
        } catch (e: Exception) {
            c.disconnect()
            throw e
        }
        c.disconnect()
    }
    throw IOException("Слишком много перенаправлений")
}

private fun readRelease(): TvRelease {
    val c = connectUpdate(RELEASE + "update.json?t=" + System.currentTimeMillis())
    try {
        val text = c.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (out.size() + n > 16384) throw IOException("Некорректный файл версии")
                out.write(buffer, 0, n)
            }
            out.toString("UTF-8")
        }
        val json = JSONObject(text)
        val release = TvRelease(json.getLong("versionCode"), json.getString("versionName"), json.getLong("size"), json.getString("sha256"))
        if (json.getString("packageName") != BuildConfig.APPLICATION_ID ||
            release.code !in 1..Int.MAX_VALUE.toLong() || !release.name.matches(Regex("[0-9A-Za-z.-]{1,64}")) ||
            release.size !in 1..MAX_APK || !release.hash.matches(Regex("[0-9a-fA-F]{64}")))
            throw IOException("Некорректные сведения о версии")
        return release
    } finally { c.disconnect() }
}

private fun updateFile(context: Context) = File(File(context.cacheDir, "tv-updates"), "Lampan-TV.apk")

@Suppress("DEPRECATION")
private fun validateUpdate(context: Context, file: File, expectedCode: Long? = null) {
    val pm = context.packageManager
    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    val downloaded = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
        ?: throw IOException("Не удалось прочитать APK")
    if (downloaded.packageName != context.packageName) throw IOException("Неверный пакет APK")
    val oldSignatures = installed.signatures?.toSet().orEmpty()
    if (oldSignatures.isEmpty() || downloaded.signatures?.toSet().orEmpty() != oldSignatures)
        throw IOException("Подпись APK не совпадает")
    if (downloaded.longVersionCode <= installed.longVersionCode ||
        (expectedCode != null && downloaded.longVersionCode != expectedCode))
        throw IOException("Версия APK не совпадает")
}

private suspend fun downloadUpdate(context: Context, release: TvRelease, progress: suspend (Int) -> Unit): File {
    val file = updateFile(context)
    val dir = file.parentFile ?: throw IOException("Нет папки обновлений")
    if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Нет папки обновлений")
    val partial = File(dir, "download.part")
    file.delete()
    partial.delete()
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        val c = connectUpdate(RELEASE + "Lampan-TV-${release.code}.apk")
        try {
            c.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val bytes = ByteArray(65536)
                    var total = 0L
                    var last = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(bytes)
                        if (n < 0) break
                        total += n
                        if (total > release.size) throw IOException("Размер APK не совпадает")
                        digest.update(bytes, 0, n)
                        output.write(bytes, 0, n)
                        val percent = (total * 100 / release.size).toInt()
                        if (percent != last) { last = percent; progress(percent) }
                    }
                    if (total != release.size) throw IOException("Неполная загрузка APK")
                }
            }
        } finally { c.disconnect() }
        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        if (!hash.equals(release.hash, true)) throw IOException("Контрольная сумма APK не совпадает")
        if (!partial.renameTo(file)) throw IOException("Не удалось сохранить APK")
        validateUpdate(context, file, release.code)
        return file
    } catch (e: Exception) {
        file.delete()
        throw e
    } finally { partial.delete() }
}

@Composable
internal fun TvUpdateControl() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = context as? LifecycleOwner
    var status by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var waitingPermission by rememberSaveable { mutableStateOf(false) }

    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        busy = false
        status = "Установка завершена или отменена. Проверить снова можно кнопкой ниже."
    }

    fun openInstaller() {
        try {
            val file = updateFile(context)
            validateUpdate(context, file)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
            status = "Подтвердите установку в Android"
            busy = true
            installer.launch(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (e: Exception) {
            busy = false
            status = "Ошибка установки: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        waitingPermission = false
        if (context.packageManager.canRequestPackageInstalls()) openInstaller()
        else { busy = false; status = "Установка не разрешена" }
    }

    OutlinedButton(
        modifier = Modifier.fillMaxWidth().tvFocus(),
        enabled = !busy && !waitingPermission,
        onClick = {
            busy = true
            status = "Проверяем версию…"
            scope.launch {
                try {
                    val release = withContext(Dispatchers.IO) { readRelease() }
                    if (release.code <= BuildConfig.VERSION_CODE.toLong()) {
                        status = "Установлена актуальная версия: " + BuildConfig.VERSION_NAME
                        busy = false
                        return@launch
                    }
                    status = "Скачиваем " + release.name + "…"
                    withContext(Dispatchers.IO) {
                        downloadUpdate(context, release) { percent ->
                            withContext(Dispatchers.Main) { status = "Загрузка: $percent%" }
                        }
                    }
                    while (owner != null && !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) delay(200)
                    if (context.packageManager.canRequestPackageInstalls()) openInstaller()
                    else {
                        waitingPermission = true
                        status = "Разрешите установку. После возврата откроется установщик."
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    waitingPermission = false
                    busy = false
                    status = "Ошибка обновления: " + (e.message ?: e.javaClass.simpleName)
                }
            }
        },
    ) { Text("Обновить приложение") }
    if (status.isNotBlank()) Text(status)
}
