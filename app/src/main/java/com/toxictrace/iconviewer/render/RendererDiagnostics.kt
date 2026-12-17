package com.toxictrace.iconviewer.render

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable

fun IconRenderer.inspectLegacyKind(source: Drawable): String = when (source) {
    is AdaptiveIconDrawable -> "AdaptiveIconDrawable"
    is LayerDrawable -> "LayerDrawable (legacy or composed)"
    is InsetDrawable -> "InsetDrawable (legacy with insets)"
    else -> source.javaClass.simpleName
}

fun IconRenderer.diagnosticConfiguration(): String = buildString {
    appendLine("[RENDERER CONFIGURATION]")
    appendLine("Resolution: ${iconSizePx}px")
    appendLine("Legacy normalization: ${reshapeLegacy.name}")
    appendLine("Glass: ${glass.name}")
    appendLine("Shadow: $shadow")
}
