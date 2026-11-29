package dev.pschmitt.alles.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.pschmitt.alles.net.Shortcut
import kotlin.math.roundToInt

@Composable
internal fun TileControlsDialog(
    shortcut: Shortcut,
    onDismiss: () -> Unit,
    send: (String, Int?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(shortcut.title) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val commands = shortcut.controls.filter { it.min == null }
                if (commands.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        commands.forEach { control ->
                            TextButton(onClick = { send(control.id, null) }) {
                                Text(control.label)
                            }
                        }
                    }
                }
                shortcut.controls.forEach { control ->
                    val min = control.min ?: return@forEach
                    val max = control.max ?: return@forEach
                    key(shortcut.id, shortcut.controlEntity, control.id) {
                        if (control.id == "color") {
                            ColorControl(control.value ?: 0xffffff) { send(control.id, it) }
                        } else {
                            var value by remember {
                                mutableIntStateOf(control.value ?: min + (max - min + 1) / 2)
                            }
                            val unit = if (control.id == "temperature") " K" else "%"
                            Text("${control.label} · $value$unit")
                            Slider(
                                value = value.toFloat(),
                                onValueChange = { value = it.roundToInt() },
                                onValueChangeFinished = { send(control.id, value) },
                                valueRange = min.toFloat()..max.toFloat(),
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun ColorControl(initial: Int, send: (Int) -> Unit) {
    var rgb by remember { mutableIntStateOf(initial) }
    val swatch = Color(rgb or (0xff shl 24))
    Text(
        "Color",
        modifier =
            Modifier.fillMaxWidth().background(swatch, RoundedCornerShape(8.dp)).padding(8.dp),
        color =
            if (swatch.red * 0.299 + swatch.green * 0.587 + swatch.blue * 0.114 > 0.55) Color.Black
            else Color.White,
    )
    listOf("Red", "Green", "Blue").forEachIndexed { index, label ->
        val shift = (2 - index) * 8
        val channel = (rgb shr shift) and 255
        Text("$label · $channel")
        Slider(
            value = channel.toFloat(),
            onValueChange = {
                rgb = (rgb and (255 shl shift).inv()) or (it.roundToInt() shl shift)
            },
            valueRange = 0f..255f,
        )
    }
    OutlinedButton(onClick = { send(rgb) }) { Text("Set color") }
}
