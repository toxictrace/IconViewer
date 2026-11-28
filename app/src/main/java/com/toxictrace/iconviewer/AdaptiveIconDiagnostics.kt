package com.toxictrace.iconviewer

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

internal data class AdaptiveLayerResult(
    val previews: List<Preview>,
    val report: String
)

internal fun inspectAdaptiveIcon(
    source: AdaptiveIconDrawable,
    resources: Resources
): AdaptiveLayerResult {
    val background = source.background
    val foreground = source.foreground
    val previews = mutableListOf<Preview>()
    val sections = StringBuilder()

    fun cloneDrawable(drawable: Drawable): Drawable {
        val state = drawable.constantState
        return (state?.newDrawable(resources) ?: drawable).mutate()
    }

    fun renderLayer(drawable: Drawable, label: String): Pair<Bitmap, String> {
        val copy = cloneDrawable(drawable)
        val before = Rect(copy.bounds)
        val width = copy.intrinsicWidth.takeIf { it > 0 } ?: source.intrinsicWidth.coerceAtLeast(192)
        val height = copy.intrinsicHeight.takeIf { it > 0 } ?: source.intrinsicHeight.coerceAtLeast(192)
        val scale = min(1f, 768f / max(width, height))
        val bitmapWidth = (width * scale).toInt().coerceAtLeast(1)
        val bitmapHeight = (height * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        copy.setBounds(0, 0, bitmapWidth, bitmapHeight)
        copy.draw(Canvas(bitmap))
        val after = Rect(copy.bounds)
        val stats = analyzeBitmap(bitmap)
        sections.appendLine("[$label]")
        sections.appendLine("Drawable class: ${drawable.javaClass.name}")
        sections.appendLine("Intrinsic size: ${drawable.intrinsicWidth}x${drawable.intrinsicHeight}")
        sections.appendLine("Bounds before render: ${before.flattenToString()}")
        sections.appendLine("Bounds after render: ${after.flattenToString()}")
        sections.appendLine("Bitmap size: ${bitmap.width}x${bitmap.height}")
        sections.appendLine("Bitmap config: ${bitmap.config}")
        sections.appendLine("Bitmap density: ${bitmap.density}")
        sections.appendLine("Has alpha: ${bitmap.hasAlpha()}")
        sections.append(stats)
        sections.appendLine()
        return bitmap to stats
    }

    val (backgroundBitmap, _) = renderLayer(background, "BACKGROUND")
    val (foregroundBitmap, _) = renderLayer(foreground, "FOREGROUND")
    val parentCopy = cloneDrawable(source)
    val parentBefore = Rect(parentCopy.bounds)
    val parentWidth = source.intrinsicWidth.takeIf { it > 0 } ?: 192
    val parentHeight = source.intrinsicHeight.takeIf { it > 0 } ?: 192
    val parentScale = min(1f, 768f / max(parentWidth, parentHeight))
    val parentBitmap = Bitmap.createBitmap(
        (parentWidth * parentScale).toInt().coerceAtLeast(1),
        (parentHeight * parentScale).toInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    parentCopy.setBounds(0, 0, parentBitmap.width, parentBitmap.height)
    parentCopy.draw(Canvas(parentBitmap))
    val parentAfter = Rect(parentCopy.bounds)
    sections.appendLine("[ADAPTIVE DRAWABLE]")
    sections.appendLine("Drawable class: ${source.javaClass.name}")
    sections.appendLine("Intrinsic size: ${source.intrinsicWidth}x${source.intrinsicHeight}")
    sections.appendLine("Bounds before render: ${parentBefore.flattenToString()}")
    sections.appendLine("Bounds after render: ${parentAfter.flattenToString()}")
    sections.append(analyzeBitmap(parentBitmap))
    sections.appendLine()

    val rawComposite = Bitmap.createBitmap(
        max(backgroundBitmap.width, foregroundBitmap.width),
        max(backgroundBitmap.height, foregroundBitmap.height),
        Bitmap.Config.ARGB_8888
    )
    val compositeCanvas = Canvas(rawComposite)
    compositeCanvas.drawBitmap(backgroundBitmap, 0f, 0f, null)
    compositeCanvas.drawBitmap(foregroundBitmap, 0f, 0f, null)

    val foregroundChecker = checkerboard(foregroundBitmap.width, foregroundBitmap.height)
    Canvas(foregroundChecker).drawBitmap(foregroundBitmap, 0f, 0f, null)

    previews += Preview("Adaptive: Android", "Штатная композиция с adaptive mask", parentBitmap)
    previews += Preview("Background", "Фоновый слой без маски", backgroundBitmap)
    previews += Preview("Foreground", "Передний слой с прозрачностью", foregroundBitmap)
    previews += Preview("Foreground / checker", "Прозрачность на шахматном фоне", foregroundChecker)
    previews += Preview("Layers composite", "Background + foreground без adaptive mask", rawComposite)

    sections.insert(0, "Adaptive layer diagnostics\n")
    sections.appendLine("Composition note: layer previews are rendered independently.")
    sections.appendLine("Layers composite is an unmasked alpha composition.")
    sections.appendLine("Adaptive preview is rendered by AdaptiveIconDrawable.")
    sections.appendLine("Platform adaptive mask and layer insets can change visible output.")
    return AdaptiveLayerResult(previews, sections.toString())
}

private fun checkerboard(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cell = (min(width, height) / 8).coerceAtLeast(4)
    val paint = Paint()
    for (y in 0 until height step cell) {
        for (x in 0 until width step cell) {
            paint.color = if (((x / cell) + (y / cell)) % 2 == 0) 0xFF777777.toInt() else 0xFFBBBBBB.toInt()
            canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), paint)
        }
    }
    return bitmap
}

private fun analyzeBitmap(bitmap: Bitmap): String {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var transparent = 0
    var partial = 0
    var opaque = 0
    var left = bitmap.width
    var top = bitmap.height
    var right = -1
    var bottom = -1
    var weightedX = 0.0
    var weightedY = 0.0
    var alphaSum = 0L
    var opaqueLeft = bitmap.width
    var opaqueTop = bitmap.height
    var opaqueRight = -1
    var opaqueBottom = -1
    for (index in pixels.indices) {
        val alpha = Color.alpha(pixels[index])
        val x = index % bitmap.width
        val y = index / bitmap.width
        when (alpha) {
            0 -> transparent++
            255 -> {
                opaque++
                opaqueLeft = min(opaqueLeft, x)
                opaqueTop = min(opaqueTop, y)
                opaqueRight = max(opaqueRight, x)
                opaqueBottom = max(opaqueBottom, y)
            }
            else -> partial++
        }
        if (alpha > 0) {
            left = min(left, x)
            top = min(top, y)
            right = max(right, x)
            bottom = max(bottom, y)
            weightedX += (x + 0.5) * alpha
            weightedY += (y + 0.5) * alpha
            alphaSum += alpha
        }
    }
    val total = pixels.size
    val bbox = if (right >= left && bottom >= top) Rect(left, top, right + 1, bottom + 1) else null
    val opaqueBox = if (opaqueRight >= opaqueLeft && opaqueBottom >= opaqueTop)
        Rect(opaqueLeft, opaqueTop, opaqueRight + 1, opaqueBottom + 1) else null
    val center = if (alphaSum > 0) "${"%.2f".format(weightedX / alphaSum)}, ${"%.2f".format(weightedY / alphaSum)}" else "empty"
    val margins = bbox?.let { "${it.left}, ${it.top}, ${bitmap.width - it.right}, ${bitmap.height - it.bottom}" } ?: "n/a"
    val scale = bbox?.let { "${"%.2f".format(it.width().toFloat() / bitmap.width * 100)}% x ${"%.2f".format(it.height().toFloat() / bitmap.height * 100)}%" } ?: "n/a"
    return buildString {
        appendLine("Pixel count: $total")
        appendLine("Transparent pixels (A=0): $transparent")
        appendLine("Partially transparent pixels (1..254): $partial")
        appendLine("Opaque pixels (A=255): $opaque")
        appendLine("Visible alpha bounds: ${bbox?.flattenToString() ?: "empty"}")
        appendLine("Opaque bounds: ${opaqueBox?.flattenToString() ?: "empty"}")
        appendLine("Visible bbox margins L/T/R/B: $margins")
        appendLine("Visible bbox size / canvas: $scale")
        appendLine("Alpha-weighted geometric center: $center")
        appendLine("Visible bbox area: ${bbox?.let { it.width() * it.height() } ?: 0}")
        appendLine("Opaque pixel area: $opaque")
    }
}
