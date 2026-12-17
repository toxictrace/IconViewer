package com.toxictrace.iconviewer.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import kotlin.math.roundToInt
import java.util.IdentityHashMap

enum class ReshapeLegacy { OFF, AUTO, ON }

/**
 * Icon renderer with one composition pipeline.
 *
 * Source layers are rendered without an Android or pack mask.
 * Background, artwork, pack mask and overlay are composed in that order.
 * The selected silhouette is applied to the completed composition once.
 */
class IconRenderer(context: Context) {
    private val resources = context.resources
    private val glassPainter = GlassPainter()

    var resolutionScale: Float = 1f
    val iconSizePx: Int
        get() = (ICON_SIZE_DP * resources.displayMetrics.density * resolutionScale)
            .roundToInt().coerceAtLeast(1)

    var reshapeLegacy: ReshapeLegacy = ReshapeLegacy.OFF
    var normalizeSize: Boolean = false
    var shadow: Boolean = false
    var glass: IconGlass = IconGlass.OFF

    fun render(
        source: Drawable,
        decoration: IconPackDecoration? = null,
        shape: IconShape = IconShape.SYSTEM,
        customShape: CustomShapeSpec? = null,
        glass: IconGlass = this.glass,
        fillPackArtworkToShape: Boolean = false,
        preservePackIcon: Boolean = false
    ): Drawable {
        val size = iconSizePx
        val output = createBitmap(size, size)
        val canvas = Canvas(output)
        val selectedMask: Path = shape.pathFor(size.toFloat(), customShape)
            ?: (if (containsAdaptiveIcon(source)) adaptiveMask(source, size) else null)
            ?: defaultSystemMask(size)
        val back = decoration?.backs?.firstOrNull()?.drawable
        val scale = decoration?.scale?.takeIf { it > 0f } ?: 1f
        val sourceBounds = captureBounds(source)

        try {
            if (back != null) {
                drawShapedBackground(canvas, back, selectedMask, size)
            }

            val fraction = when {
                preservePackIcon -> 1f
                back != null -> scale.coerceIn(0.3f, 1f)
                containsAdaptiveIcon(source) -> 1f
                fillPackArtworkToShape && selectedMask != null -> 1f
                normalizeSize -> IconNormalizer.scale(source, size)
                else -> LEGACY_INSET
            }
            val drawnSize = (size * fraction).roundToInt().coerceAtLeast(1)
            val inset = (size - drawnSize) / 2
            source.setBounds(inset, inset, inset + drawnSize, inset + drawnSize)

            when {
                glass != IconGlass.OFF && back == null -> {
                    val glassMask = selectedMask ?: legacyGlassMask(size)
                    glassPainter.drawIcon(
                        canvas,
                        source,
                        glassMask,
                        glass,
                        if (containsAdaptiveIcon(source)) AdaptiveIconDrawable.getExtraInsetFraction() else 0f
                    )
                }
                preservePackIcon -> drawWithoutAdaptiveMask(canvas, source)
                containsAdaptiveIcon(source) -> {
                    drawAdaptiveWithShapedBackground(canvas, source, selectedMask, size, drawBackground = back == null)
                }
                back != null -> drawWithoutAdaptiveMask(canvas, source)
                else -> {
                    val save = canvas.save()
                    canvas.clipPath(selectedMask)
                    drawWithoutAdaptiveMask(canvas, source)
                    canvas.restoreToCount(save)
                }
            }

            decoration?.mask?.let { applyPackCutout(canvas, it, size) }
            decoration?.upon?.let { drawAtFullBounds(canvas, it, size) }
        } finally {
            restoreBounds(sourceBounds)
        }

        return finish(output, if (glass == IconGlass.OFF) selectedMask else null)
    }

    fun renderPackIcon(
        source: Drawable,
        decoration: IconPackDecoration?,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        glass: IconGlass = IconGlass.OFF
    ): Drawable {
        val size = iconSizePx
        val backs = decoration?.backs.orEmpty()
        if (backs.isEmpty()) return render(source, decoration, shape, customShape, glass)

        val selectedMask = shape.pathFor(size.toFloat(), customShape) ?: defaultSystemMask(size)
        val output = createBitmap(size, size)
        val canvas = Canvas(output)
        val sourceBitmap = drawableBitmap(source, size)
        try {
            val sourcePixels = IntArray(size * size)
            sourceBitmap.getPixels(sourcePixels, 0, size, 0, 0, size, size)
            val plateColor = legacyPlateColor(sourcePixels)
            val back = selectIconBack(backs, plateColor) ?: backs.first().drawable

            // The selected shape clips only the pack background.
            drawShapedBackground(canvas, back, selectedMask, size)

            // Artwork has its own safe zone and is never clipped by the selected shape.
            val packScale = decoration?.scale?.takeIf { it > 0f } ?: 1f
            val artworkFraction = minOf(PACK_CONTENT, packScale.coerceIn(0.05f, 1f))
            val diameter = size * artworkFraction
            val inset = (size - diameter) / 2f
            val artworkCircle = Path().apply {
                addCircle(size / 2f, size / 2f, diameter / 2f, Path.Direction.CW)
            }
            val save = canvas.save()
            canvas.clipPath(artworkCircle)
            canvas.drawBitmap(
                sourceBitmap,
                null,
                RectF(inset, inset, size - inset, size - inset),
                BITMAP_PAINT
            )
            canvas.restoreToCount(save)

            if (glass != IconGlass.OFF) {
                val glassSave = canvas.save()
                canvas.clipPath(artworkCircle)
                glassPainter.drawPane(canvas, glass, plateColor, size, size)
                canvas.restoreToCount(glassSave)
                glassPainter.drawEdge(canvas, artworkCircle, glass, size, size)
            }

            // Preserve the existing IconMask alpha-cutout convention.
            decoration?.mask?.let { applyPackCutout(canvas, it, size) }
            decoration?.upon?.let { drawAtFullBounds(canvas, it, size) }
        } finally {
            sourceBitmap.recycle()
        }
        return finish(output, selectedMask)
    }

    fun renderPicture(
        picture: Bitmap,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        glass: IconGlass = IconGlass.OFF,
        packMask: Drawable? = null
    ): Drawable? {
        val size = iconSizePx
        val source = fitBitmap(picture, size)
        val pixels = IntArray(size * size)
        source.getPixels(pixels, 0, size, 0, 0, size, size)
        val box = PictureFrame.frame(pixels, size) ?: run {
            source.recycle()
            return null
        }

        val mask = shape.pathFor(size.toFloat(), customShape) ?: defaultSystemMask(size)
        val maskPixels = rasterMask(mask, size)
        val cover = PictureFrame.maskCover(pixels, maskPixels, size, box)
        val output = createBitmap(size, size)
        val canvas = Canvas(output)
        canvas.save()
        canvas.clipPath(mask)
        drawBoxWithCover(canvas, source, box, cover, size)
        if (glass != IconGlass.OFF) {
            glassPainter.drawPane(canvas, glass, averageColor(source), size, size)
            glassPainter.drawEdge(canvas, mask, glass, size, size)
        }
        canvas.restore()
        source.recycle()

        packMask?.let { applyPackCutout(Canvas(output), it, size) }
        return finish(output, mask)
    }

    fun renderFolderArt(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?
    ): Drawable {
        val bitmap = drawableBitmap(source, iconSizePx)
        return renderPicture(bitmap, shape, customShape, glass)
            ?: render(source, shape = shape, customShape = customShape, glass = glass)
    }

    fun renderOwnIcon(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?,
        glass: IconGlass
    ): Drawable {
        if (containsAdaptiveIcon(source) || reshapeLegacy == ReshapeLegacy.OFF || glass != IconGlass.OFF) {
            return render(source, shape = shape, customShape = customShape, glass = glass)
        }
        return renderLegacy(source, shape, customShape)
    }

    fun renderSystemVariant(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?
    ): Drawable = renderOwnIcon(source, shape, customShape, IconGlass.OFF)

    fun renderPackArt(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?
    ): Drawable = render(
        source = source,
        shape = shape,
        customShape = customShape,
        glass = IconGlass.OFF,
        fillPackArtworkToShape = true,
        preservePackIcon = true
    )

    private fun renderLegacy(
        source: Drawable,
        shape: IconShape,
        customShape: CustomShapeSpec?
    ): Drawable {
        val size = iconSizePx
        val raw = drawableBitmap(source, size)
        val pixels = IntArray(size * size)
        raw.getPixels(pixels, 0, size, 0, 0, size, size)

        val mask = shape.pathFor(size.toFloat(), customShape)
        val tile = PictureFrame.tile(pixels, size)
        val disc = PictureFrame.discOutline(pixels, size)
        val isBacking = tile != null || disc != null
        val output = createBitmap(size, size)
        val canvas = Canvas(output)

        val platePath = mask ?: legacyPlatePath(size)
        if (reshapeLegacy == ReshapeLegacy.ON && !isBacking) {
            canvas.drawPath(
                platePath,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = legacyPlateColor(pixels) }
            )
        }

        val contentTransform = if (isBacking && mask != null) {
            null
        } else {
            IconNormalizer.contentTransform(
                IntArray(pixels.size) { Color.alpha(pixels[it]) },
                size,
                size,
                size,
                if (mask == null) LEGACY_CONTENT else SHAPED_LEGACY_CONTENT
            )
        }

        canvas.save()
        if (mask != null) canvas.clipPath(mask)
        if (isBacking && mask != null) {
            val bounds = tile ?: disc!!
            val maskPixels = rasterMask(mask, size)
            val cover = PictureFrame.maskCover(pixels, maskPixels, size, bounds)
            drawBoxWithCover(canvas, raw, bounds, cover, size)
        } else {
            val transform = contentTransform!!
            canvas.translate(
                size / 2f - transform.centerX * transform.scale,
                size / 2f - transform.centerY * transform.scale
            )
            canvas.scale(transform.scale, transform.scale)
            canvas.drawBitmap(raw, 0f, 0f, BITMAP_PAINT)
        }
        canvas.restore()
        raw.recycle()
        return finish(output, mask)
    }

    private fun drawableBitmap(source: Drawable, size: Int): Bitmap {
        val bitmap = createBitmap(size, size)
        val bounds = captureBounds(source)
        try {
            source.setBounds(0, 0, size, size)
            drawWithoutAdaptiveMask(Canvas(bitmap), source)
        } finally {
            restoreBounds(bounds)
        }
        return bitmap
    }

    private fun drawWithoutAdaptiveMask(canvas: Canvas, drawable: Drawable) {
        when (drawable) {
            is AdaptiveIconDrawable -> drawAdaptiveLayers(canvas, drawable)
            is DrawableWrapper -> {
                val child = drawable.drawable
                if (child == null) drawable.draw(canvas) else drawWithoutAdaptiveMask(canvas, child)
            }
            is LayerDrawable -> {
                for (index in 0 until drawable.numberOfLayers) {
                    drawWithoutAdaptiveMask(canvas, drawable.getDrawable(index))
                }
            }
            else -> drawable.draw(canvas)
        }
    }

    private fun drawAdaptiveLayers(canvas: Canvas, icon: AdaptiveIconDrawable) {
        val frame = Rect(icon.bounds).takeIf { !it.isEmpty }
            ?: Rect(0, 0, iconSizePx, iconSizePx)
        val bleed = (maxOf(frame.width(), frame.height()) *
            AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
        val layerBounds = Rect(
            frame.left - bleed,
            frame.top - bleed,
            frame.right + bleed,
            frame.bottom + bleed
        )
        val background = icon.background
        val foreground = icon.foreground
        val oldBackground = background?.let { Rect(it.bounds) }
        val oldForeground = foreground?.let { Rect(it.bounds) }
        try {
            background?.let {
                it.bounds = layerBounds
                drawWithoutAdaptiveMask(canvas, it)
            }
            foreground?.let {
                it.bounds = layerBounds
                drawWithoutAdaptiveMask(canvas, it)
            }
        } finally {
            if (background != null && oldBackground != null) background.bounds = oldBackground
            if (foreground != null && oldForeground != null) foreground.bounds = oldForeground
        }
    }

    private fun containsAdaptiveIcon(drawable: Drawable): Boolean = when (drawable) {
        is AdaptiveIconDrawable -> true
        is DrawableWrapper -> drawable.drawable?.let(::containsAdaptiveIcon) == true
        is LayerDrawable -> (0 until drawable.numberOfLayers).any {
            containsAdaptiveIcon(drawable.getDrawable(it))
        }
        else -> false
    }

    private fun adaptiveMask(source: Drawable, size: Int): Path? {
        val adaptive = findAdaptive(source) ?: return null
        val old = Rect(adaptive.bounds)
        return try {
            adaptive.setBounds(0, 0, size, size)
            Path(adaptive.iconMask)
        } finally {
            adaptive.bounds = old
        }
    }

    private fun findAdaptive(drawable: Drawable): AdaptiveIconDrawable? = when (drawable) {
        is AdaptiveIconDrawable -> drawable
        is DrawableWrapper -> drawable.drawable?.let(::findAdaptive)
        is LayerDrawable -> (0 until drawable.numberOfLayers)
            .firstNotNullOfOrNull { findAdaptive(drawable.getDrawable(it)) }
        else -> null
    }

    private fun captureBounds(root: Drawable): IdentityHashMap<Drawable, Rect> {
        val bounds = IdentityHashMap<Drawable, Rect>()
        fun visit(drawable: Drawable) {
            if (bounds.containsKey(drawable)) return
            bounds[drawable] = Rect(drawable.bounds)
            when (drawable) {
                is AdaptiveIconDrawable -> {
                    drawable.background?.let(::visit)
                    drawable.foreground?.let(::visit)
                }
                is DrawableWrapper -> drawable.drawable?.let(::visit)
                is LayerDrawable -> {
                    for (index in 0 until drawable.numberOfLayers) visit(drawable.getDrawable(index))
                }
            }
        }
        visit(root)
        return bounds
    }

    private fun restoreBounds(bounds: IdentityHashMap<Drawable, Rect>) {
        bounds.forEach { (drawable, rect) -> drawable.bounds = Rect(rect) }
    }

    private fun drawAtFullBounds(canvas: Canvas, drawable: Drawable, size: Int) {
        val old = Rect(drawable.bounds)
        try {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
        } finally {
            drawable.bounds = old
        }
    }

    private fun drawShapedBackground(
        canvas: Canvas,
        background: Drawable,
        shape: Path,
        size: Int
    ) {
        val save = canvas.save()
        canvas.clipPath(shape)
        drawAtFullBounds(canvas, background, size)
        canvas.restoreToCount(save)
    }

    private fun selectIconBack(backs: List<IconPackBack>, targetColor: Int): Drawable? =
        backs.minByOrNull { back ->
            back.color?.let { iconBackColorDistance(it, targetColor) } ?: Long.MAX_VALUE
        }?.drawable

    private fun iconBackColorDistance(first: Int, second: Int): Long {
        val redMean = (Color.red(first) + Color.red(second)) / 2
        val red = Color.red(first) - Color.red(second)
        val green = Color.green(first) - Color.green(second)
        val blue = Color.blue(first) - Color.blue(second)
        return (((512 + redMean) * red * red) shr 8).toLong() +
            4L * green * green +
            (((767 - redMean) * blue * blue) shr 8).toLong()
    }

    private fun drawAdaptiveWithShapedBackground(
        canvas: Canvas,
        source: Drawable,
        shape: Path,
        size: Int,
        drawBackground: Boolean
    ) {
        when (source) {
            is AdaptiveIconDrawable -> {
                val bounds = Rect(source.bounds).takeIf { !it.isEmpty } ?: Rect(0, 0, size, size)
                val bleed = (maxOf(bounds.width(), bounds.height()) *
                    AdaptiveIconDrawable.getExtraInsetFraction()).roundToInt()
                val layerBounds = Rect(
                    bounds.left - bleed,
                    bounds.top - bleed,
                    bounds.right + bleed,
                    bounds.bottom + bleed
                )
                val background = source.background
                val foreground = source.foreground
                val oldBackground = background?.let { Rect(it.bounds) }
                val oldForeground = foreground?.let { Rect(it.bounds) }
                try {
                    if (drawBackground) background?.let {
                        val save = canvas.save()
                        canvas.clipPath(shape)
                        it.bounds = layerBounds
                        drawWithoutAdaptiveMask(canvas, it)
                        canvas.restoreToCount(save)
                    }
                    foreground?.let {
                        it.bounds = layerBounds
                        drawWithoutAdaptiveMask(canvas, it)
                    }
                } finally {
                    if (background != null && oldBackground != null) background.bounds = oldBackground
                    if (foreground != null && oldForeground != null) foreground.bounds = oldForeground
                }
            }
            is DrawableWrapper -> {
                val child = source.drawable
                if (child == null) drawWithoutAdaptiveMask(canvas, source)
                else drawAdaptiveWithShapedBackground(canvas, child, shape, size, drawBackground)
            }
            is LayerDrawable -> {
                for (index in 0 until source.numberOfLayers) {
                    drawAdaptiveWithShapedBackground(
                        canvas, source.getDrawable(index), shape, size, drawBackground
                    )
                }
            }
            else -> drawWithoutAdaptiveMask(canvas, source)
        }
    }

    private fun applyPackCutout(canvas: Canvas, mask: Drawable, size: Int) {
        val bitmap = drawableBitmap(mask, size)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()
    }

    private fun drawBoxWithCover(
        canvas: Canvas,
        bitmap: Bitmap,
        box: IntArray,
        cover: Float,
        size: Int
    ) {
        val left = box[BakedBacking.LEFT]
        val top = box[BakedBacking.TOP]
        val right = box[BakedBacking.RIGHT]
        val bottom = box[BakedBacking.BOTTOM]
        val scale = size * cover / maxOf(right - left + 1, bottom - top + 1)
        val centerX = (left + right + 1) / 2f
        val centerY = (top + bottom + 1) / 2f
        canvas.save()
        canvas.translate(size / 2f - centerX * scale, size / 2f - centerY * scale)
        canvas.scale(scale, scale)
        canvas.drawBitmap(bitmap, 0f, 0f, BITMAP_PAINT)
        canvas.restore()
    }

    private fun fitBitmap(source: Bitmap, size: Int): Bitmap {
        val output = createBitmap(size, size)
        val scale = minOf(size.toFloat() / source.width, size.toFloat() / source.height)
        val width = source.width * scale
        val height = source.height * scale
        val left = (size - width) / 2f
        val top = (size - height) / 2f
        Canvas(output).drawBitmap(
            source,
            null,
            RectF(left, top, left + width, top + height),
            BITMAP_PAINT
        )
        return output
    }

    private fun rasterMask(path: Path, size: Int): IntArray {
        val bitmap = createBitmap(size, size)
        Canvas(bitmap).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.recycle()
        return pixels
    }

    private fun inscribedCircleFraction(path: Path, size: Int): Float {
        val pixels = rasterMask(path, size)
        val center = size / 2f
        var low = 0f
        var high = 1f
        repeat(18) {
            val fraction = (low + high) / 2f
            val radius = size * fraction / 2f
            val radiusSquared = radius * radius
            var fits = true
            val top = (center - radius).toInt().coerceAtLeast(0)
            val bottom = (center + radius).toInt().coerceAtMost(size - 1)
            for (y in top..bottom) {
                val left = (center - radius).toInt().coerceAtLeast(0)
                val right = (center + radius).toInt().coerceAtMost(size - 1)
                for (x in left..right) {
                    val dx = x + 0.5f - center
                    val dy = y + 0.5f - center
                    if (dx * dx + dy * dy <= radiusSquared &&
                        Color.alpha(pixels[y * size + x]) < 128
                    ) {
                        fits = false
                        break
                    }
                }
                if (!fits) break
            }
            if (fits) low = fraction else high = fraction
        }
        return low.coerceIn(0.1f, 1f)
    }

    private fun defaultSystemMask(size: Int): Path {
        val icon = AdaptiveIconDrawable(ColorDrawable(Color.BLACK), null)
        icon.setBounds(0, 0, size, size)
        return Path(icon.iconMask)
    }

    private fun legacyGlassMask(size: Int): Path = legacyPlatePath(size)

    private fun legacyPlatePath(size: Int): Path {
        val radius = size * LEGACY_PLATE_RADIUS
        return Path().apply {
            addRoundRect(
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                radius,
                radius,
                Path.Direction.CW
            )
        }
    }

    private fun legacyPlateColor(pixels: IntArray): Int =
        IconNormalizer.systemLegacyPlateColor(pixels)

    private fun averageColor(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0L
        for (pixel in pixels) {
            val alpha = Color.alpha(pixel)
            if (alpha < 32) continue
            red += Color.red(pixel) * alpha
            green += Color.green(pixel) * alpha
            blue += Color.blue(pixel) * alpha
            count += alpha
        }
        if (count == 0L) return Color.WHITE
        return Color.rgb(
            (red / count).toInt(),
            (green / count).toInt(),
            (blue / count).toInt()
        )
    }

    private fun finish(bitmap: Bitmap, shadowMask: Path?): Drawable =
        if (shadow) withShadow(bitmap, shadowMask) else bitmap.toDrawable(resources)

    private fun withShadow(bitmap: Bitmap, mask: Path?): Drawable {
        val size = iconSizePx
        val density = resources.displayMetrics.density * resolutionScale
        val margin = ((SHADOW_BLUR_DP + SHADOW_OFFSET_Y_DP) * density).roundToInt()
        val silhouette = mask?.let {
            createBitmap(size, size).also { shapeBitmap ->
                Canvas(shapeBitmap).drawPath(
                    it,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
                )
            }
        } ?: bitmap
        val offsets = IntArray(2)
        val alpha = silhouette.extractAlpha(
            Paint().apply {
                maskFilter = android.graphics.BlurMaskFilter(
                    SHADOW_BLUR_DP * density,
                    android.graphics.BlurMaskFilter.Blur.NORMAL
                )
            },
            offsets
        )
        if (silhouette !== bitmap) silhouette.recycle()
        val output = createBitmap(size + margin * 2, size + margin * 2)
        val canvas = Canvas(output)
        canvas.drawBitmap(
            alpha,
            (margin + offsets[0]).toFloat(),
            margin + offsets[1] + SHADOW_OFFSET_Y_DP * density,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SHADOW_COLOR }
        )
        alpha.recycle()
        canvas.drawBitmap(bitmap, margin.toFloat(), margin.toFloat(), null)
        return ShadowedIconDrawable(output, margin)
    }

    companion object {
        fun bitmapOf(icon: Drawable): Bitmap? =
            (icon as? BitmapDrawable)?.bitmap ?: (icon as? ShadowedIconDrawable)?.bitmap

        private const val ICON_SIZE_DP = 48f
        private const val LEGACY_INSET = 0.92f
        private const val LEGACY_CONTENT = 0.72f
        private const val SHAPED_LEGACY_CONTENT = 0.88f
        private const val LEGACY_PLATE_RADIUS = 0.25f
        private const val PACK_CONTENT = 0.72f
        private const val SHADOW_BLUR_DP = 2f
        private const val SHADOW_OFFSET_Y_DP = 1f
        private const val SHADOW_COLOR = 0x4D000000
        private val BITMAP_PAINT = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
}
