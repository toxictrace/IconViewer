package com.toxictrace.iconviewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.toxictrace.iconviewer.render.CompositionLayer
import com.toxictrace.iconviewer.render.IconCompositionConfig
import com.toxictrace.iconviewer.render.LayerAdjustment
import kotlin.math.abs

@Composable
fun IconCompositionEditor(
    appLabel: String,
    config: IconCompositionConfig,
    preview: Bitmap?,
    onChange: (IconCompositionConfig) -> Unit,
    onSaveForApp: () -> Unit,
    onApplyToAll: () -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Редактор композиции", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(appLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onClose) { Text("Закрыть") }
            }
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.fillMaxWidth().height(174.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Результат", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Предпросмотр закреплён", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${config.order.size} этапов", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Box(Modifier.size(136.dp), contentAlignment = Alignment.Center) {
                        if (preview != null) Image(preview.asImageBitmap(), "Предпросмотр композиции", Modifier.fillMaxSize())
                        else CircularProgressIndicator()
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Слои", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Долгое нажатие и перетаскивание меняют отрисовку", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    TextButton(onClick = { menuExpanded = true }) { Text("Действия ▾") }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Сбросить композицию") }, onClick = { menuExpanded = false; onReset() })
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                config.order.forEachIndexed { index, layer ->
                    LayerEditorCard(layer, index, config.adjustment(layer), { onChange(config.update(layer, it)) }) { target ->
                        onChange(config.moveTo(layer, target))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Surface(tonalElevation = 4.dp) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onSaveForApp, modifier = Modifier.weight(1f)) { Text("Для этой иконки") }
                    Button(onClick = onApplyToAll, modifier = Modifier.weight(1f)) { Text("Для всех") }
                }
            }
        }
    }
}

@Composable
private fun LayerEditorCard(layer: CompositionLayer, index: Int, value: LayerAdjustment, onValueChange: (LayerAdjustment) -> Unit, onMove: (Int) -> Unit) {
    val title = when (layer) {
        CompositionLayer.ICON_BACK -> "IconBack"
        CompositionLayer.FOREGROUND -> "Foreground"
        CompositionLayer.ICON_MASK -> "IconMask"
        CompositionLayer.SHAPE_CROP -> "Обрезка по форме"
        CompositionLayer.ICON_UPON -> "IconUpon"
    }
    val subtitle = when (layer) {
        CompositionLayer.ICON_BACK -> "Фоновый слой пакета"
        CompositionLayer.FOREGROUND -> "Изображение приложения"
        CompositionLayer.ICON_MASK -> "Маска пакета"
        CompositionLayer.SHAPE_CROP -> "Граница выбранной формы"
        CompositionLayer.ICON_UPON -> "Верхний слой пакета"
    }
    val density = LocalDensity.current
    Card(Modifier.fillMaxWidth().pointerInput(layer, index) {
        var distance = 0f
        detectDragGesturesAfterLongPress(onDragEnd = { distance = 0f }, onDragCancel = { distance = 0f }) { change, amount ->
            change.consume()
            distance += amount.y
            val threshold = with(density) { 44.dp.toPx() }
            if (abs(distance) >= threshold) {
                onMove((index + if (distance > 0f) 1 else -1).coerceIn(0, 4))
                distance = 0f
            }
        }
    }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⠿", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("#${index + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Switch(checked = value.enabled, onCheckedChange = { onValueChange(value.copy(enabled = it)) })
            }
            if (value.enabled) {
                AdjustmentControl("Масштаб", value.scale, 0.1f, 2f, "%", { onValueChange(value.copy(scale = it)) })
                AdjustmentControl("Смещение X", value.offsetX, -0.5f, 0.5f, "%", { onValueChange(value.copy(offsetX = it)) }, 100)
                AdjustmentControl("Смещение Y", value.offsetY, -0.5f, 0.5f, "%", { onValueChange(value.copy(offsetY = it)) }, 100)
            }
        }
    }
}

@Composable
private fun AdjustmentControl(title: String, value: Float, minimum: Float, maximum: Float, suffix: String, onChange: (Float) -> Unit, multiplier: Int = 100) {
    val display = (value * multiplier).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = { onChange((value - 0.01f).coerceIn(minimum, maximum)) }) { Text("−") }
            Text("$display$suffix", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { onChange((value + 0.01f).coerceIn(minimum, maximum)) }) { Text("+") }
        }
        Slider(value = value, onValueChange = onChange, valueRange = minimum..maximum)
    }
}
