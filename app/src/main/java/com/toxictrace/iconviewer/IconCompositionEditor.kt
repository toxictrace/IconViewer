package com.toxictrace.iconviewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.toxictrace.iconviewer.render.CompositionLayer
import com.toxictrace.iconviewer.render.IconCompositionConfig
import com.toxictrace.iconviewer.render.LayerAdjustment

@Composable
fun IconCompositionEditor(
    appLabel: String,
    config: IconCompositionConfig,
    preview: Bitmap?,
    onChange: (IconCompositionConfig) -> Unit,
    onSaveForApp: () -> Unit,
    onApplyToAll: () -> Unit,
    onClose: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Сборка иконки", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(appLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onClose) { Text("Закрыть") }
            }
            Card(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
                    if (preview != null) Image(preview.asImageBitmap(), "Предпросмотр собранной иконки", Modifier.size(160.dp))
                    else CircularProgressIndicator()
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Порядок операций", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Порядок сверху вниз задаёт реальную последовательность композиции.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                config.order.forEachIndexed { index, layer ->
                    LayerEditorCard(layer, index, config.order.size, config.adjustment(layer), { onChange(config.update(layer, it)) }, { onChange(config.move(layer, it)) })
                }
                Spacer(Modifier.height(4.dp))
            }
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSaveForApp, modifier = Modifier.fillMaxWidth()) { Text("Сохранить для этой иконки") }
                    OutlinedButton(onClick = onApplyToAll, modifier = Modifier.fillMaxWidth()) { Text("Применить ко всем иконкам") }
                }
            }
        }
    }
}

@Composable
private fun LayerEditorCard(layer: CompositionLayer, index: Int, count: Int, value: LayerAdjustment, onValueChange: (LayerAdjustment) -> Unit, onMove: (Int) -> Unit) {
    val title = when (layer) {
        CompositionLayer.ICON_BACK -> "IconBack"
        CompositionLayer.FOREGROUND -> "Foreground"
        CompositionLayer.ICON_MASK -> "IconMask"
        CompositionLayer.SHAPE_CROP -> "Обрезка по форме"
        CompositionLayer.ICON_UPON -> "IconUpon"
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Операция ${index + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { onMove(-1) }, enabled = index > 0) { Text("↑") }
                TextButton(onClick = { onMove(1) }, enabled = index < count - 1) { Text("↓") }
                Switch(checked = value.enabled, onCheckedChange = { onValueChange(value.copy(enabled = it)) })
            }
            if (value.enabled) {
                Text("Масштаб · ${(value.scale * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = value.scale, onValueChange = { onValueChange(value.copy(scale = it)) }, valueRange = 0.1f..2f)
                Text("Смещение X · ${(value.offsetX * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = value.offsetX, onValueChange = { onValueChange(value.copy(offsetX = it)) }, valueRange = -0.5f..0.5f)
                Text("Смещение Y · ${(value.offsetY * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = value.offsetY, onValueChange = { onValueChange(value.copy(offsetY = it)) }, valueRange = -0.5f..0.5f)
            }
        }
    }
}
