package com.toxictrace.iconviewer.render

import org.json.JSONArray
import org.json.JSONObject

enum class CompositionLayer { ICON_BACK, BACKGROUND, SOURCE_ICON, FOREGROUND, MAPPED_ICON, ICON_MASK, ICON_UPON, SHAPE_CROP }

data class LayerAdjustment(val enabled: Boolean = true, val scale: Float = 1f, val offsetX: Float = 0f, val offsetY: Float = 0f)

data class IconCompositionConfig(
    val order: List<CompositionLayer> = DEFAULT_ORDER,
    val adjustments: Map<CompositionLayer, LayerAdjustment> = defaultAdjustments(),
    val platformMaskEnabled: Boolean = false
) {
    fun adjustment(layer: CompositionLayer): LayerAdjustment = adjustments[layer] ?: LayerAdjustment()
    fun update(layer: CompositionLayer, value: LayerAdjustment) = copy(adjustments = adjustments + (layer to value))
    fun move(layer: CompositionLayer, direction: Int): IconCompositionConfig = moveTo(layer, order.indexOf(layer) + direction)

    fun moveTo(layer: CompositionLayer, targetIndex: Int): IconCompositionConfig {
        val index = order.indexOf(layer)
        if (index < 0 || targetIndex !in order.indices || targetIndex == index) return this
        val next = order.toMutableList()
        next.add(targetIndex, next.removeAt(index))
        return copy(order = next)
    }
    fun encode(): String {
        val root = JSONObject().put("schemaVersion", 2).put("order", JSONArray(order.map { it.name })).put("platformMaskEnabled", platformMaskEnabled)
        val values = JSONObject()
        CompositionLayer.entries.forEach { layer ->
            val item = adjustment(layer)
            values.put(layer.name, JSONObject().put("enabled", item.enabled).put("scale", item.scale.toDouble()).put("x", item.offsetX.toDouble()).put("y", item.offsetY.toDouble()))
        }
        return root.put("adjustments", values).toString()
    }
    companion object {
        private val DEFAULT_ORDER = listOf(
            CompositionLayer.ICON_BACK,
            CompositionLayer.BACKGROUND,
            CompositionLayer.SOURCE_ICON,
            CompositionLayer.FOREGROUND,
            CompositionLayer.MAPPED_ICON,
            CompositionLayer.ICON_MASK,
            CompositionLayer.ICON_UPON,
            CompositionLayer.SHAPE_CROP
        )

        fun defaults() = IconCompositionConfig()
        private fun defaultAdjustments() = CompositionLayer.entries.associateWith { layer ->
            LayerAdjustment(enabled = true)
        }
        fun decode(raw: String?): IconCompositionConfig {
            if (raw.isNullOrBlank()) return defaults()
            return runCatching {
                val root = JSONObject(raw)
                val defaults = defaults()
                val sourceOrder = root.optJSONArray("order")
                val order = buildList {
                    if (sourceOrder != null) for (i in 0 until sourceOrder.length()) {
                        runCatching { CompositionLayer.valueOf(sourceOrder.getString(i)) }.getOrNull()?.let { if (it !in this) add(it) }
                    }
                    CompositionLayer.entries.forEach { if (it !in this) add(it) }
                }
                val values = root.optJSONObject("adjustments")
                val adjustments = CompositionLayer.entries.associateWith { layer ->
                    val fallback = defaults.adjustment(layer)
                    val item = values?.optJSONObject(layer.name) ?: return@associateWith fallback
                    LayerAdjustment(
                        item.optBoolean("enabled", fallback.enabled),
                        item.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 2f),
                        item.optDouble("x", 0.0).toFloat().coerceIn(-0.5f, 0.5f),
                        item.optDouble("y", 0.0).toFloat().coerceIn(-0.5f, 0.5f)
                    )
                }
                val previousDefaultOrder = listOf(
                    CompositionLayer.BACKGROUND,
                    CompositionLayer.ICON_BACK,
                    CompositionLayer.FOREGROUND,
                    CompositionLayer.ICON_MASK,
                    CompositionLayer.ICON_UPON,
                    CompositionLayer.SHAPE_CROP
                )
                val legacyDefaultOrder = previousDefaultOrder +
                    listOf(CompositionLayer.SOURCE_ICON, CompositionLayer.MAPPED_ICON)
                val migratedOrder = if (order == legacyDefaultOrder) DEFAULT_ORDER else order
                val previousDefaultAdjustments = defaults.adjustments +
                    (CompositionLayer.BACKGROUND to LayerAdjustment(enabled = false))
                val migratedAdjustments = if (
                    order == legacyDefaultOrder && adjustments == previousDefaultAdjustments
                ) defaults.adjustments else adjustments
                val platformMaskEnabled = if (root.optInt("schemaVersion", 1) < 2) {
                    false
                } else {
                    root.optBoolean("platformMaskEnabled", defaults.platformMaskEnabled)
                }
                IconCompositionConfig(migratedOrder, migratedAdjustments, platformMaskEnabled)
            }.getOrDefault(defaults())
        }
    }
}
