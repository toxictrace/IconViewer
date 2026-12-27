package com.toxictrace.iconviewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.toxictrace.iconviewer.render.CompositionLayer
import com.toxictrace.iconviewer.render.IconCompositionConfig
import com.toxictrace.iconviewer.render.LayerAdjustment
import kotlin.math.roundToInt

@Composable
fun IconCompositionEditor(
    appLabel: String,
    config: IconCompositionConfig,
    preview: Bitmap?,
    layerPreviews: Map<CompositionLayer, Bitmap> = emptyMap(),
    availableLayers: Set<CompositionLayer> = CompositionLayer.entries.toSet(),
    onChange: (IconCompositionConfig) -> Unit,
    onSaveForApp: () -> Boolean,
    onApplyToAll: () -> Boolean,
    onReset: () -> Unit,
    onClose: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var draggingLayer by remember { mutableStateOf<CompositionLayer?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                }
                Column(Modifier.weight(1f)) {
                    Text("Редактирование", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(appLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Действия")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Сбросить композицию") },
                            leadingIcon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
                            onClick = { menuExpanded = false; draggingLayer = null; dragOffset = 0f; onReset() }
                        )
                    }
                }
            }

            Card(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(124.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Предпросмотр", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${availableLayers.size} слоёв", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                        if (preview != null) {
                            Image(preview.asImageBitmap(), "Предпросмотр композиции", Modifier.fillMaxSize())
                        } else {
                            CircularProgressIndicator()
                        }
                    }
                }
            }

            if (availableLayers.contains(CompositionLayer.BACKGROUND) ||
                availableLayers.contains(CompositionLayer.FOREGROUND)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Android Platform Mask", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Системная маска AdaptiveIconDrawable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = config.platformMaskEnabled,
                        onCheckedChange = { onChange(config.copy(platformMaskEnabled = it)) }
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Слои", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Удерживайте значок и перетащите слой", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            val completeOrder = buildList {
                config.order.forEach { layer ->
                    add(layer)
                    if (layer == CompositionLayer.MAPPED_ICON) {
                        availableLayers.filter { it.isPackDrawable && it !in config.order }
                            .sortedBy { it.drawableIndex }
                            .forEach(::add)
                    }
                }
                availableLayers.filterNot { it in this }.forEach(::add)
            }
            val visibleOrder = completeOrder.filter { it in availableLayers }
            val dragStepPx = with(density) { 112.dp.toPx() }
            val draggedIndex = draggingLayer?.let { visibleOrder.indexOf(it) } ?: -1
            val dropTargetIndex = if (draggedIndex >= 0) {
                (draggedIndex + (dragOffset / dragStepPx).roundToInt()).coerceIn(0, visibleOrder.lastIndex)
            } else -1

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(visibleOrder, key = { _, layer -> layer.name }) { index, layer ->
                    LayerEditorCard(
                        layer = layer,
                        index = index,
                        value = config.adjustment(layer),
                        preview = layerPreviews[layer],
                        isDragging = draggingLayer == layer,
                        isDropTarget = draggingLayer != null && layer != draggingLayer && index == dropTargetIndex,
                        dragOffset = dragOffset,
                        onValueChange = { onChange(config.update(layer, it)) },
                        onDragStart = { draggingLayer = layer; dragOffset = 0f },
                        onDrag = { delta ->
                            if (draggingLayer == layer) dragOffset += delta
                        },
                        onDragEnd = {
                            val currentVisible = completeOrder.filter { it in availableLayers }
                            val currentIndex = currentVisible.indexOf(layer)
                            val targetIndex = (currentIndex + (dragOffset / dragStepPx).roundToInt())
                                .coerceIn(0, currentVisible.lastIndex)
                            if (currentIndex >= 0 && targetIndex != currentIndex) {
                                val reorderedVisible = currentVisible.toMutableList().apply {
                                    add(targetIndex, removeAt(currentIndex))
                                }
                                val iterator = reorderedVisible.iterator()
                                val reordered = completeOrder.map { item ->
                                    if (item in availableLayers) iterator.next() else item
                                }
                                onChange(config.copy(order = reordered))
                            }
                            draggingLayer = null
                            dragOffset = 0f
                        }
                    )
                }
            }

            Surface(tonalElevation = 3.dp) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                actionMessage = if (onSaveForApp()) "Композиция сохранена для иконки"
                                    else "Не удалось сохранить композицию"
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Для иконки")
                        }
                        Button(
                            onClick = {
                                actionMessage = if (onApplyToAll()) "Композиция применена ко всем иконкам"
                                    else "Не удалось сохранить композицию"
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Filled.DoneAll, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Для всех")
                        }
                    }
                    actionMessage?.let {
                        Text(
                            it,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (it.startsWith("Не удалось")) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerEditorCard(
    layer: CompositionLayer,
    index: Int,
    value: LayerAdjustment,
    preview: Bitmap?,
    isDragging: Boolean,
    isDropTarget: Boolean,
    dragOffset: Float,
    onValueChange: (LayerAdjustment) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val title = layer.displayName ?: when (layer) {
        CompositionLayer.ICON_BACK -> "IconBack"
        CompositionLayer.BACKGROUND -> "Background"
        CompositionLayer.SOURCE_ICON -> "Иконка приложения"
        CompositionLayer.FOREGROUND -> "Foreground"
        CompositionLayer.MAPPED_ICON -> "Готовая иконка Icon Pack"
        CompositionLayer.ICON_MASK -> "IconMask"
        CompositionLayer.SHAPE_CROP -> "Обрезка по форме"
        CompositionLayer.ICON_UPON -> "IconUpon"
        else -> layer.name
    }
    val subtitle = when (layer) {
        CompositionLayer.ICON_BACK -> "Фоновый ресурс иконпака"
        CompositionLayer.BACKGROUND -> "Фоновый слой Adaptive Icon"
        CompositionLayer.SOURCE_ICON -> "Однослойная системная иконка"
        CompositionLayer.FOREGROUND -> "Передний слой Adaptive Icon или artwork generated icon"
        CompositionLayer.MAPPED_ICON -> "Готовый ресурс тематической иконки"
        CompositionLayer.ICON_MASK -> "Маска иконпака"
        CompositionLayer.SHAPE_CROP -> "Выбранная форма"
        CompositionLayer.ICON_UPON -> "Верхний слой иконпака"
        else -> "Отдельный компонент исходного Drawable Icon Pack"
    }
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    val latestDragEnd by rememberUpdatedState(onDragEnd)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                translationY = if (isDragging) dragOffset else 0f
                shadowElevation = if (isDragging) 18.dp.toPx() else 1.dp.toPx()
                scaleX = if (isDragging) 1.015f else 1f
                scaleY = if (isDragging) 1.015f else 1f
            }
            .zIndex(if (isDragging) 1f else 0f),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isDragging -> MaterialTheme.colorScheme.secondaryContainer
                isDropTarget -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 8.dp else 1.dp),
        shape = MaterialTheme.shapes.large
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(44.dp).pointerInput(layer) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { latestDragStart() },
                            onDragEnd = { latestDragEnd() },
                            onDragCancel = { latestDragEnd() }
                        ) { change, amount ->
                            change.consume()
                            latestDrag(amount.y)
                        }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.DragHandle,
                        contentDescription = "Перетащить слой",
                        tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
                preview?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = title,
                        modifier = Modifier.size(48.dp)
                    )
                }
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        "${index + 1}",
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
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
private fun AdjustmentControl(
    title: String,
    value: Float,
    minimum: Float,
    maximum: Float,
    suffix: String,
    onChange: (Float) -> Unit,
    multiplier: Int = 100
) {
    val display = (value * multiplier).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = { onChange((value - 0.01f).coerceIn(minimum, maximum)) }) {
                Icon(Icons.Filled.Remove, contentDescription = "Уменьшить")
            }
            Text("${display}${suffix}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { onChange((value + 0.01f).coerceIn(minimum, maximum)) }) {
                Icon(Icons.Filled.Add, contentDescription = "Увеличить")
            }
        }
        Slider(value = value, onValueChange = onChange, valueRange = minimum..maximum)
    }
}
