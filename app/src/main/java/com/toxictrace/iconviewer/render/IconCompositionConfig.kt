package com.toxictrace.iconviewer.render

import org.json.JSONArray
import org.json.JSONObject

class CompositionLayer private constructor(
    val name: String,
    val displayName: String? = null
) {
    val isPackDrawable: Boolean get() = name.startsWith(PACK_DRAWABLE_PREFIX)
    val drawableIndex: Int get() = name.removePrefix(PACK_DRAWABLE_PREFIX).toIntOrNull() ?: -1

    override fun equals(other: Any?): Boolean = other is CompositionLayer && name == other.name
    override fun hashCode(): Int = name.hashCode()
    override fun toString(): String = name

    companion object {
        private const val PACK_DRAWABLE_PREFIX = "PACK_DRAWABLE_"

        val ICON_BACK = CompositionLayer("ICON_BACK")
        val BACKGROUND = CompositionLayer("BACKGROUND")
        val SOURCE_ICON = CompositionLayer("SOURCE_ICON")
        val FOREGROUND = CompositionLayer("FOREGROUND")
        val MAPPED_ICON = CompositionLayer("MAPPED_ICON")
        val ICON_MASK = CompositionLayer("ICON_MASK")
        val ICON_UPON = CompositionLayer("ICON_UPON")
        val SHAPE_CROP = CompositionLayer("SHAPE_CROP")
        val PLATFORM_MASK = CompositionLayer("PLATFORM_MASK")

        val entries = listOf(
            ICON_BACK, BACKGROUND, SOURCE_ICON, FOREGROUND,
            MAPPED_ICON, ICON_MASK, ICON_UPON, SHAPE_CROP, PLATFORM_MASK
        )

        fun packDrawable(index: Int, label: String): CompositionLayer =
            CompositionLayer("$PACK_DRAWABLE_PREFIX$index", label)

        fun valueOf(name: String): CompositionLayer =
            entries.firstOrNull { it.name == name } ?: parsePackDrawable(name)
            ?: throw IllegalArgumentException("Unknown composition layer: $name")

        private fun parsePackDrawable(name: String): CompositionLayer? {
            if (!name.startsWith(PACK_DRAWABLE_PREFIX)) return null
            val index = name.removePrefix(PACK_DRAWABLE_PREFIX).toIntOrNull() ?: return null
            if (index !in 0..255) return null
            return packDrawable(index, "Слой Icon Pack ${index + 1}")
        }
    }
}

data class LayerAdjustment(val enabled: Boolean = true, val scale: Float = 1f, val offsetX: Float = 0f, val offsetY: Float = 0f)

data class IconCompositionConfig(
    val order: List<CompositionLayer> = DEFAULT_ORDER,
    val adjustments: Map<CompositionLayer, LayerAdjustment> = defaultAdjustments()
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
        val root = JSONObject()
            .put("schemaVersion", 4)
            .put("order", JSONArray(order.map { it.name }))
        val values = JSONObject()
        val labels = JSONObject()
        (CompositionLayer.entries + order + adjustments.keys).distinct().forEach { layer ->
            val item = adjustment(layer)
            values.put(layer.name, JSONObject()
                .put("enabled", item.enabled)
                .put("scale", item.scale.toDouble())
                .put("x", item.offsetX.toDouble())
                .put("y", item.offsetY.toDouble()))
            if (layer.isPackDrawable) labels.put(layer.name, layer.displayName ?: layer.name)
        }
        return root.put("adjustments", values).put("layerLabels", labels).toString()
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
            LayerAdjustment(enabled = layer != CompositionLayer.PLATFORM_MASK)
        }

        fun decode(raw: String?): IconCompositionConfig {
            if (raw.isNullOrBlank()) return defaults()
            return runCatching {
                val root = JSONObject(raw)
                val defaults = defaults()
                val labels = root.optJSONObject("layerLabels")
                val sourceOrder = root.optJSONArray("order")
                val order = buildList {
                    if (sourceOrder != null) for (i in 0 until sourceOrder.length()) {
                        val name = runCatching { sourceOrder.getString(i) }.getOrNull() ?: continue
                        val layer = if (name.startsWith("PACK_DRAWABLE_")) {
                            val index = name.removePrefix("PACK_DRAWABLE_").toIntOrNull() ?: continue
                            CompositionLayer.packDrawable(
                                index,
                                labels?.optString(name)?.takeIf { it.isNotBlank() }
                                    ?: "Слой Icon Pack ${index + 1}"
                            )
                        } else {
                            runCatching { CompositionLayer.valueOf(name) }.getOrNull()
                        }
                        if (layer != null && layer !in this) add(layer)
                    }
                    CompositionLayer.entries.forEach { if (it !in this) add(it) }
                }
                val values = root.optJSONObject("adjustments")
                val persistedDynamicLayers = buildList {
                    val keys = values?.keys() ?: return@buildList
                    while (keys.hasNext()) {
                        val name = keys.next()
                        if (!name.startsWith("PACK_DRAWABLE_")) continue
                        val index = name.removePrefix("PACK_DRAWABLE_").toIntOrNull() ?: continue
                        val label = labels?.optString(name)?.takeIf { it.isNotBlank() }
                            ?: "Слой Icon Pack ${index + 1}"
                        add(CompositionLayer.packDrawable(index, label))
                    }
                }
                val adjustments = (CompositionLayer.entries + order + persistedDynamicLayers)
                    .distinct().associateWith { layer ->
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
                val migratedMaskAdjustment = if (root.optInt("schemaVersion", 1) < 4) {
                    LayerAdjustment(
                        enabled = root.optBoolean("platformMaskEnabled", false),
                        scale = migratedAdjustments[CompositionLayer.PLATFORM_MASK]?.scale ?: 1f,
                        offsetX = migratedAdjustments[CompositionLayer.PLATFORM_MASK]?.offsetX ?: 0f,
                        offsetY = migratedAdjustments[CompositionLayer.PLATFORM_MASK]?.offsetY ?: 0f
                    )
                } else {
                    migratedAdjustments[CompositionLayer.PLATFORM_MASK] ?: defaults.adjustment(CompositionLayer.PLATFORM_MASK)
                }
                IconCompositionConfig(
                    migratedOrder,
                    migratedAdjustments + (CompositionLayer.PLATFORM_MASK to migratedMaskAdjustment)
                )
            }.getOrDefault(defaults())
        }
    }
}
