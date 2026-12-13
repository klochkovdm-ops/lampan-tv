package com.egron.lampan

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

// Standard stereo PCM WAV, played once via Android's regular media playback pipeline.
private fun createSyncWav(context: Context): File {
    val rate = 48000
    val frames = rate * 32
    val dataBytes = frames * 4
    val period = rate * 4
    val pulseStart = rate / 2
    val pulseLength = rate * 100 / 1000
    val file = File.createTempFile("av-sync-", ".wav", context.cacheDir)
    try {
        file.outputStream().buffered().use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(dataBytes + 36)
            header.put("WAVEfmt ".toByteArray(Charsets.US_ASCII)).putInt(16)
            header.putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
            header.put("data".toByteArray(Charsets.US_ASCII)).putInt(dataBytes)
            out.write(header.array())
            val block = ByteBuffer.allocate(period * 4).order(ByteOrder.LITTLE_ENDIAN)
            repeat(period) { index ->
                val pos = index - pulseStart
                val value = if (pos in 0 until pulseLength) {
                    val envelope = minOf(1.0, pos / 240.0, (pulseLength - 1 - pos) / 240.0)
                    (sin(2.0 * PI * 1400.0 * pos / rate) * 8000 * envelope).toInt().toShort()
                } else 0.toShort()
                block.putShort(value).putShort(value)
            }
            repeat(8) { out.write(block.array()) }
        }
        return file
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

/** Approximate visible flash derived from the same media playback clock as the test PCM. */
@Composable
internal fun AvSyncTestControl() {
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var file: File? = null
        var player: MediaPlayer? = null
        try {
            file = withContext(Dispatchers.IO) { createSyncWav(context) }
            val media = MediaPlayer()
            player = media
            var complete = false
            var playbackError: String? = null
            media.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                .build())
            media.setOnCompletionListener { complete = true }
            media.setOnErrorListener { _, what, extra ->
                playbackError = "MediaPlayer: $what / $extra"
                true
            }
            media.setDataSource(file.absolutePath)
            media.prepare()
            media.start()
            while (!complete && playbackError == null) {
                val position = media.currentPosition
                flash = position % 4000 in 500..620
                delay(15)
            }
            error = playbackError
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.javaClass.simpleName + ": " + (e.message ?: "нет подробностей")
        } finally {
            flash = false
            player?.release()
            file?.delete()
            running = false
        }
    }
    Text("Включите звук ТВ и AirPlay. Снимите на телефон несколько вспышек и звуковых сигналов. Интервал 4 секунды. Это приблизительный тест, не автоматическое измерение.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().height(72.dp).background(if (flash) Color.White else Color(0xFF101923)), contentAlignment = Alignment.Center) {
        Text(if (flash) "СИГНАЛ" else if (running) "Тест выполняется" else "Тест синхронизации", color = if (flash) Color.Black else Color.White)
    }
    OutlinedButton(onClick = { error = null; running = !running }, modifier = Modifier.fillMaxWidth().tvFocus()) {
        Text(if (running) "Остановить тест" else "Запустить тест")
    }
    error?.let { Text("Ошибка теста: $it", color = MaterialTheme.colorScheme.error) }
}
