package com.egron.lampan

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.reflect.InvocationTargetException

/** Read-only investigation. No audio routing, settings, permissions or system properties are changed. */
internal object SystemAudioDiagnostics {
    private const val ROUTING = "android.permission.MODIFY_AUDIO_ROUTING"
    private fun typeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
        AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Встроенный динамик"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Наушники"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Гарнитура"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Цифровой выход"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "Remote submix"
        else -> "Тип $type"
    }

    private data class Probe(val value: Long? = null, val error: String? = null) {
        fun display(): String = value?.let { "$it мс" } ?: (error ?: "нет данных")
    }

    private fun readDelay(manager: AudioManager, device: AudioDeviceInfo, name: String): Probe {
        return try {
            // Hidden SystemApi may be filtered by Android even if the method exists in AOSP.
            val method = AudioManager::class.java.getMethod(name, AudioDeviceInfo::class.java)
            val result = method.invoke(manager, device) as? Number
            if (result == null) Probe(error = "неизвестный ответ API") else Probe(value = result.toLong())
        } catch (e: InvocationTargetException) {
            val cause = e.targetException
            Probe(error = if (cause is SecurityException) "отказ системного разрешения" else "ошибка API: ${cause.javaClass.simpleName}")
        } catch (_: NoSuchMethodException) {
            Probe(error = "API отсутствует или скрыт Android")
        } catch (_: SecurityException) {
            Probe(error = "доступ запрещён")
        } catch (e: Exception) {
            Probe(error = "ошибка: ${e.javaClass.simpleName}")
        } catch (e: LinkageError) {
            Probe(error = "API несовместим: ${e.javaClass.simpleName}")
        }
    }

    private fun vendorProperties(): List<String> {
        return try {
            val process = ProcessBuilder("/system/bin/getprop").redirectErrorStream(true).start()
            try {
                val pattern = Regex("""\[([a-zA-Z0-9_.-]+)\]: \[(.*)\]""")
                val numeric = Regex("""-?\d+(\.\d+)?|true|false|on|off|yes|no""", RegexOption.IGNORE_CASE)
                val rows = process.inputStream.bufferedReader().useLines { lines ->
                    lines.mapNotNull { line ->
                        val match = pattern.matchEntire(line) ?: return@mapNotNull null
                        val key = match.groupValues[1]
                        val value = match.groupValues[2]
                        if (!key.startsWith("ro.") && !key.startsWith("vendor.") && !key.startsWith("persist.")) return@mapNotNull null
                        if (!key.contains("audio", ignoreCase = true) && !key.contains("hdmi", ignoreCase = true) &&
                            !key.contains("latency", ignoreCase = true) && !key.contains("avsync", ignoreCase = true)) return@mapNotNull null
                        // Only numeric / boolean values; do not export addresses, IDs or arbitrary property strings.
                        if (numeric.matches(value)) "$key = $value" else null
                    }.take(100).toList()
                }
                rows
            } finally { process.destroy() }
        } catch (_: Exception) { emptyList() }
    }

    fun collect(context: Context): String = buildString {
        val manager = requireNotNull(context.getSystemService(AudioManager::class.java))
        appendLine("Lampan TV — системная диагностика A/V")
        appendLine("Версия: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Модель: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Устройство: ${Build.DEVICE}; hardware: ${Build.HARDWARE}")
        appendLine("Android: ${Build.VERSION.RELEASE}; SDK: ${Build.VERSION.SDK_INT}")
        appendLine("Сборка: ${Build.ID}; тип: ${Build.TYPE}; patch: ${Build.VERSION.SECURITY_PATCH}")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine()
        val permission = context.checkSelfPermission(ROUTING) == PackageManager.PERMISSION_GRANTED
        appendLine("MODIFY_AUDIO_ROUTING: ${if (permission) "предоставлено" else "нет"}")
        appendLine("MODIFY_AUDIO_SETTINGS: ${context.checkSelfPermission(android.Manifest.permission.MODIFY_AUDIO_SETTINGS) == PackageManager.PERMISSION_GRANTED}")
        appendLine("RECORD_AUDIO: ${context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED}")
        appendLine("Режим: ${manager.mode}; media active: ${manager.isMusicActive}")
        appendLine("Media volume: ${manager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}; mute: ${manager.isStreamMute(AudioManager.STREAM_MUSIC)}")
        appendLine("Output sample rate: ${manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "не сообщается"}")
        appendLine("Output frames/buffer: ${manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "не сообщается"}")
        appendLine("Low latency feature: ${context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)}")
        appendLine("Pro audio feature: ${context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)}")
        val prefs = context.getSharedPreferences("tv_latency", Context.MODE_PRIVATE)
        appendLine("AirPlay 1 requested render: ${prefs.getInt("raop_render_ms", 250)} мс; lead: ${prefs.getInt("lead_ms", 250)} мс")
        appendLine("Это настройки, а не измеренная задержка колонки.")
        appendLine()
        val devices = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        appendLine("Доступные аудиовыходы: ${devices.size} (не обязательно активные)")
        for (device in devices.sortedBy { it.type }) {
            appendLine()
            appendLine("• ${typeName(device.type)} (type=${device.type}, id=${device.id})")
            appendLine("  Частоты: ${device.sampleRates.joinToString().ifEmpty { "не сообщаются" }}")
            appendLine("  Каналы: ${device.channelCounts.joinToString().ifEmpty { "не сообщаются" }}")
            appendLine("  Форматы (Android ID): ${device.encodings.joinToString().ifEmpty { "не сообщаются" }}")
            val current = readDelay(manager, device, "getAdditionalOutputDeviceDelay")
            val maximum = readDelay(manager, device, "getMaxAdditionalOutputDeviceDelay")
            appendLine("  Дополнительная задержка: ${current.display()}")
            appendLine("  Максимум: ${maximum.display()}")
            if (device.type in listOf(AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC)) {
                appendLine("  Вывод: " + when {
                    maximum.value != null && maximum.value > 0 && permission -> "драйвер сообщает диапазон, запись ещё не проверена"
                    maximum.value != null && maximum.value > 0 -> "драйвер сообщает диапазон, но привилегия отсутствует"
                    maximum.value == 0L -> "API сообщил нулевой диапазон"
                    else -> "поддержка драйвера не установлена из обычного APK"
                })
            }
        }
        appendLine()
        appendLine("Доступные числовые параметры аудио/HDMI прошивки:")
        val properties = vendorProperties()
        if (properties.isEmpty()) appendLine("  Нет доступных значений")
        else properties.forEach { appendLine("  $it") }
        appendLine()
        appendLine("Глобальная задержка изображения: публичного Android API нет.")
        appendLine("Проверка только для чтения. Нет измерения A/V, изменения маршрута или теста записи задержки.")
        appendLine("Скрытый API или отказ доступа не доказывает отсутствие поддержки в прошивке.")
        appendLine("Сетевые адреса, имена колонок и содержимое воспроизведения не включены.")
    }
}

@Composable
internal fun SystemAudioDiagnosticsControl() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val text = report
        if (uri != null && text != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        val out = context.contentResolver.openOutputStream(uri, "w") ?: error("Нет доступа к файлу")
                        out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                Toast.makeText(context, if (saved) "Отчёт сохранён" else "Не удалось сохранить отчёт", Toast.LENGTH_SHORT).show()
            }
        }
    }
    OutlinedButton(
        onClick = {
            busy = true
            scope.launch {
                try {
                    report = withContext(Dispatchers.IO) {
                        try { SystemAudioDiagnostics.collect(context) }
                        catch (e: Exception) { "Не удалось завершить диагностику: ${e.javaClass.simpleName}" }
                    }
                } finally { busy = false }
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().tvFocus(),
    ) { Text(if (busy) "Проверка аудиосистемы…" else "Системная диагностика HDMI / AirPlay") }
    report?.let { text ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text("Системная диагностика") },
            text = {
                SelectionContainer {
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text, fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { report = null }, modifier = Modifier.tvFocus()) { Text("Закрыть") }
            },
            dismissButton = {
                androidx.compose.foundation.layout.Row {
                    TextButton(onClick = {
                        val copied = runCatching {
                            requireNotNull(context.getSystemService(ClipboardManager::class.java))
                                .setPrimaryClip(ClipData.newPlainText("Lampan TV A/V", text))
                        }.isSuccess
                        Toast.makeText(context, if (copied) "Отчёт скопирован" else "Буфер обмена недоступен", Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.tvFocus()) { Text("Копировать") }
                    TextButton(onClick = {
                        try { save.launch("Lampan-TV-audio-diagnostics.txt") }
                        catch (_: Exception) { Toast.makeText(context, "Выбор файла недоступен. Используйте копирование.", Toast.LENGTH_LONG).show() }
                    }, modifier = Modifier.tvFocus()) { Text("Сохранить TXT") }
                }
            },
        )
    }
}
