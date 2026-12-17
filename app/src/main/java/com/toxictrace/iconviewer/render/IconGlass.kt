package com.toxictrace.iconviewer.render
enum class IconGlass(val tintAlpha: Float, val haze: Float, val sheen: Float, val glow: Float, val edge: Float, val grain: Boolean) {
    OFF(0f, 0f, 0f, 0f, 0f, false), FROSTED(0.55f, 0.18f, 0.30f, 0.10f, 0.70f, true),
    CLEAR(0.09f, 0f, 0.30f, 0.12f, 0.95f, false), SMOKED(0.50f, 0f, 0.14f, 0.06f, 0.38f, false);
    companion object {
        const val SMOKE_COLOR = 0xFF0C0E16.toInt()
        fun fromName(name: String) = entries.firstOrNull { it.name.equals(name, true) } ?: OFF
    }
}