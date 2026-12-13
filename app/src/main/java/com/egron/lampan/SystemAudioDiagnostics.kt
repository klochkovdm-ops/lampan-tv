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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
        appendLine("AirPlay 1 offset: ${prefs.getInt("raop_offset_ms", 0)} мс")
        val raop = context.getSharedPreferences("tv_latency_report", Context.MODE_PRIVATE)
        val frames = raop.getInt("receiver_frames", -1)
        val lastRequested = raop.getInt("requested_ms", -1)
        if (lastRequested >= 0) {
            appendLine("Последняя попытка AirPlay 1: запрос $lastRequested мс; offset ${raop.getInt("offset_ms", 0)} мс")
            appendLine("Audio-Latency: " + if (frames >= 0) "$frames кадров (${frames * 1000L / 44100L} мс)" else "не получено")
        } else appendLine("Audio-Latency: нет данных, подключите колонку по AirPlay 1")
        appendLine("Это параметры протокола, не измеренная задержка колонки.")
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
        Dialog(
            onDismissRequest = { report = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.94f),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Text("Системная диагностика", style = MaterialTheme.typography.titleLarge)
                    DiagnosticPhotoPages(text, Modifier.weight(1f).fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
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
                        TextButton(onClick = { report = null }, modifier = Modifier.tvFocus()) { Text("Закрыть") }
                    }
                }
            }
        }
    }
}

private data class PhotoLayout(val font: Int, val pages: List<Pair<String, String>>)

/** Measure actual wrapped text. Keep the complete report on one screen when possible;
 * otherwise split into numbered, remote-friendly pages without removing any lines. */
@Composable
private fun DiagnosticPhotoPages(text: String, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val color = MaterialTheme.colorScheme.onSurface
    BoxWithConstraints(modifier) {
        val widthPx = with(density) { ((maxWidth - 16.dp) / 2).roundToPx() }.coerceAtLeast(1)
        val heightPx = with(density) { maxHeight.roundToPx() }.coerceAtLeast(1)
        val pageHeightPx = with(density) { (maxHeight - 56.dp).roundToPx() }.coerceAtLeast(1)
        val layout = remember(text, widthPx, heightPx, pageHeightPx, density, measurer) {
            val lines = text.lines()
            fun style(size: Int) = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = size.sp,
                lineHeight = (size + 2).sp,
            )
            fun section(from: Int, to: Int): String = lines.subList(from, to).joinToString("\n")
            fun fits(from: Int, to: Int, size: Int, limit: Int = heightPx): Boolean {
                if (from == to) return true
                val measured = measurer.measure(
                    text = AnnotatedString(section(from, to)),
                    style = style(size),
                    constraints = Constraints(maxWidth = widthPx),
                )
                return measured.size.height <= limit
            }
            fun endOfColumn(from: Int, size: Int, limit: Int = heightPx): Int {
                var lo = from
                var hi = lines.size
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (fits(from, mid, size, limit)) lo = mid else hi = mid - 1
                }
                return lo
            }
            var single: PhotoLayout? = null
            for (size in 16 downTo 9) {
                val end = endOfColumn(0, size)
                if (end > 0 && fits(end, lines.size, size)) {
                    val middle = (lines.size + 1) / 2
                    val split = if (fits(0, middle, size) && fits(middle, lines.size, size)) middle else end
                    single = PhotoLayout(size, listOf(section(0, split) to section(split, lines.size)))
                    break
                }
            }
            single ?: run {
                val pages = mutableListOf<Pair<String, String>>()
                val size = 10
                var from = 0
                while (from < lines.size) {
                    val middle = endOfColumn(from, size, pageHeightPx).coerceAtLeast(from + 1).coerceAtMost(lines.size)
                    val end = endOfColumn(middle, size, pageHeightPx).let { if (middle < lines.size) it.coerceAtLeast(middle + 1) else it }.coerceAtMost(lines.size)
                    pages += section(from, middle) to section(middle, end)
                    from = end
                }
                PhotoLayout(size, pages)
            }
        }
        var page by remember(text, layout) { mutableStateOf(0) }
        val columns = layout.pages[page]
        val style = TextStyle(
            color = color,
            fontFamily = FontFamily.Monospace,
            fontSize = layout.font.sp,
            lineHeight = (layout.font + 2).sp,
        )
        Column(Modifier.fillMaxWidth().fillMaxHeight()) {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(columns.first, modifier = Modifier.weight(1f), style = style)
                Text(columns.second, modifier = Modifier.weight(1f), style = style)
            }
            if (layout.pages.size > 1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { page-- }, enabled = page > 0, modifier = Modifier.tvFocus()) { Text("‹ Назад") }
                    Text("Страница ${page + 1} / ${layout.pages.size}")
                    TextButton(onClick = { page++ }, enabled = page < layout.pages.lastIndex, modifier = Modifier.tvFocus()) { Text("Далее ›") }
                }
            }
        }
    }
}
