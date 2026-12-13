package com.egron.lampan

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** A locally generated, repeatable flash + click. Film the screen with both audio
 * outputs enabled to estimate the audible offset; this is not an automatic measurement. */
@Composable
internal fun AvSyncTestControl() {
    var running by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var track: AudioTrack? = null
        try {
            val sampleRate = 44100
            val samples = ShortArray(sampleRate * 80 / 1000) { index ->
                val envelope = minOf(1.0, index / 100.0, (sampleRate * 80 / 1000 - 1 - index) / 100.0)
                (sin(2.0 * PI * 1400.0 * index / sampleRate) * 8000 * envelope).toInt().toShort()
            }
            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                    .build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track = audioTrack
            check(audioTrack.state == AudioTrack.STATE_INITIALIZED)
            check(audioTrack.write(samples, 0, samples.size) == samples.size)
            delay(500)
            repeat(8) {
                if (audioTrack.playState != AudioTrack.PLAYSTATE_STOPPED) audioTrack.stop()
                check(audioTrack.reloadStaticData() == AudioTrack.SUCCESS)
                flash = true
                audioTrack.play()
                delay(120)
                flash = false
                delay(3880)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        } finally {
            flash = false
            running = false
            track?.let { runCatching { it.stop() }; it.release() }
        }
    }
    Text("Включите звук ТВ и AirPlay. Снимите на телефон несколько вспышек и два слышимых сигнала. Интервал 4 секунды; тест не меняет системные настройки.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().height(72.dp).background(if (flash) Color.White else Color(0xFF101923)), contentAlignment = Alignment.Center) {
        Text(if (flash) "СИГНАЛ" else if (running) "Тест выполняется" else "Тест синхронизации", color = if (flash) Color.Black else Color.White)
    }
    OutlinedButton(onClick = { error = false; running = !running }, modifier = Modifier.fillMaxWidth().tvFocus()) {
        Text(if (running) "Остановить тест" else "Запустить тест")
    }
    if (error) Text("Не удалось воспроизвести тестовый сигнал.", color = MaterialTheme.colorScheme.error)
}
