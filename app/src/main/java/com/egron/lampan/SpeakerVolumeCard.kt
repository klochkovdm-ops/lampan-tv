package com.egron.lampan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun SpeakerVolumeCard(
    groupPercent: Int,
    levels: Map<String, Int>,
    revision: Int,
    acknowledgement: Long,
    names: Map<String, String>,
    onChange: (String?, Int) -> Long,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Громкость", style = MaterialTheme.typography.titleMedium)
            if (levels.size == 1) {
                val address = levels.keys.first()
                VolumeControl(names[address] ?: address, levels.getValue(address), revision, acknowledgement) {
                    onChange(address, it)
                }
            } else {
                VolumeControl("Все колонки", groupPercent, revision, acknowledgement) { onChange(null, it) }
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.tvFocus()) {
                    Text(if (expanded) "Скрыть отдельные колонки" else "Отдельные колонки")
                }
                if (expanded) {
                    levels.forEach { (address, level) ->
                        androidx.compose.runtime.key(address) {
                            VolumeControl(names[address] ?: address, level, revision, acknowledgement) { onChange(address, it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun VolumeControl(name: String, percent: Int, revision: Int, acknowledgement: Long, onCommit: (Int) -> Long) {
    var draft by remember { mutableStateOf(percent) }
    var pendingRequest by remember { mutableStateOf(0L) }
    LaunchedEffect(percent, revision, acknowledgement) {
        if (acknowledgement >= pendingRequest) draft = percent
    }
    fun commit(value: Int) {
        draft = value.coerceIn(0, 100)
        pendingRequest = onCommit(draft)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.material3.OutlinedButton(
                onClick = { commit(draft - 5) },
                modifier = Modifier.tvFocus().sizeIn(minWidth = 72.dp, minHeight = 56.dp),
                enabled = draft > 0
            ) { Text("−5") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$draft%", style = MaterialTheme.typography.headlineMedium)
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { draft / 100f }, modifier = Modifier.fillMaxWidth()
                )
            }
            androidx.compose.material3.OutlinedButton(
                onClick = { commit(draft + 5) },
                modifier = Modifier.tvFocus().sizeIn(minWidth = 72.dp, minHeight = 56.dp),
                enabled = draft < 100
            ) { Text("+5") }
        }
    }
}
