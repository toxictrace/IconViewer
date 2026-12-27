package com.toxictrace.iconviewer

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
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
import android.os.Build
import android.view.Gravity
import org.xmlpull.v1.XmlPullParser
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

internal data class AdaptiveLayerResult(val previews: List<Preview>, val report: String)
private data class DrawableCopy(val drawable: Drawable, val independent: Boolean)

private fun drawableCopy(drawable: Drawable, resources: Resources): DrawableCopy {
    val state = drawable.constantState
    return if (state != null) DrawableCopy(state.newDrawable(resources).mutate(), true)
    else DrawableCopy(drawable, false)
}

internal fun describeDrawable(drawable: Drawable, label: String): String {
    val padding = Rect()
    val hasPadding = drawable.getPadding(padding)
    val hotspot = Rect()
    drawable.getHotspotBounds(hotspot)
    val transparentRegion = drawable.transparentRegion
    val transparentBounds = Rect()
    transparentRegion?.getBounds(transparentBounds)
    val bitmapDrawable = drawable as? BitmapDrawable
    val colorDrawable = drawable as? ColorDrawable
    return buildString {
        appendLine("[$label]")
        appendLine("Class: ${drawable.javaClass.name}")
        appendLine("Bounds: ${drawable.bounds.flattenToString()}")
        appendLine("Intrinsic size: ${drawable.intrinsicWidth}x${drawable.intrinsicHeight}")
        appendLine("Minimum size: ${drawable.minimumWidth}x${drawable.minimumHeight}")
        appendLine("Padding available: $hasPadding")
        appendLine("Padding L/T/R/B: ${padding.left}, ${padding.top}, ${padding.right}, ${padding.bottom}")
        appendLine("Alpha: ${drawable.alpha}")
        appendLine("Opacity: ${drawable.opacity}")
        appendLine("Level: ${drawable.level}")
        appendLine("Visible: ${drawable.isVisible}")
        appendLine("Layout direction: ${drawable.layoutDirection}")
        appendLine("State: ${drawable.state.joinToString(prefix = "[", postfix = "]")}")
        appendLine("Changing configurations: ${drawable.changingConfigurations}")
        appendLine("ConstantState available: ${drawable.constantState != null}")
        appendLine("ConstantState class: ${drawable.constantState?.javaClass?.name ?: "none"}")
        appendLine("Can apply theme: ${drawable.canApplyTheme()}")
        appendLine("ColorFilter: ${drawable.colorFilter?.javaClass?.name ?: "none"}")
        appendLine("Hotspot bounds: ${hotspot.flattenToString()}")
        appendLine("Transparent region: ${if (transparentRegion == null) "not supplied" else transparentBounds.flattenToString()}")
        if (bitmapDrawable != null) {
            val bitmap = bitmapDrawable.bitmap
            appendLine("BitmapDrawable target density getter: unavailable in public API")
            appendLine("BitmapDrawable gravity: ${gravityName(bitmapDrawable.gravity)}")
            appendLine("BitmapDrawable anti-alias: ${bitmapDrawable.paint.isAntiAlias}")
            appendLine("BitmapDrawable filter bitmap: ${bitmapDrawable.paint.isFilterBitmap}")
            appendLine("BitmapDrawable tile X: ${bitmapDrawable.tileModeX}")
            appendLine("BitmapDrawable tile Y: ${bitmapDrawable.tileModeY}")
            appendLine("Bitmap size: ${bitmap.width}x${bitmap.height}")
            appendLine("Bitmap config: ${bitmap.config}")
            appendLine("Bitmap density: ${bitmap.density}")
            appendLine("Bitmap has alpha: ${bitmap.hasAlpha()}")
            appendLine("Bitmap premultiplied: ${bitmap.isPremultiplied}")
            appendLine("Bitmap mipmap: ${bitmap.hasMipMap()}")
            appendLine("Bitmap allocation bytes: ${bitmap.allocationByteCount}")
            append(analyzeBitmap(bitmap))
        }
        if (colorDrawable != null) {
            appendLine("ColorDrawable ARGB: #${colorDrawable.color.toUInt().toString(16).uppercase(Locale.US).padStart(8, '0')}")
        }
    }
}

private fun gravityName(gravity: Int): String = when (gravity) {
    Gravity.FILL -> "FILL"
    Gravity.CENTER -> "CENTER"
    else -> gravity.toString()
}

internal fun appAndDeviceDiagnostics(context: Context, app: AppRow): String {
    val pm = context.packageManager
    val info = app.info
    val packageInfo = pm.getPackageInfo(app.packageName, 0)
    @Suppress("DEPRECATION")
    val versionCode = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode else packageInfo.versionCode.toLong()
    val metrics = context.resources.displayMetrics
    val config = context.resources.configuration
    fun resourceName(id: Int): String = if (id == 0) "0" else runCatching {
        pm.getResourcesForApplication(app.packageName).getResourceName(id)
    }.getOrElse { "unresolved ($id): ${it.javaClass.simpleName}" }
    return buildString {
        appendLine("[APPLICATION]")
        appendLine("Label: ${app.label}")
        appendLine("Package: ${app.packageName}")
        appendLine("Version name: ${packageInfo.versionName}")
        appendLine("Version code: $versionCode")
        appendLine("Target SDK: ${info.targetSdkVersion}")
        appendLine("Min SDK: ${info.minSdkVersion}")
        appendLine("Application category: ${info.category}")
        appendLine("Application flags: 0x${info.flags.toString(16)}")
        appendLine("Application icon resource: ${resourceName(info.icon)}")
        appendLine("Application round icon resource: not exposed by ApplicationInfo public API")
        appendLine("Source APK path: ${info.sourceDir}")
        appendLine("Public source APK path: ${info.publicSourceDir}")
        appendLine()
        appendLine("[ANDROID DEVICE]")
        appendLine("Manufacturer: ${Build.MANUFACTURER}")
        appendLine("Brand: ${Build.BRAND}")
        appendLine("Model: ${Build.MODEL}")
        appendLine("Device: ${Build.DEVICE}")
        appendLine("Product: ${Build.PRODUCT}")
        appendLine("Hardware: ${Build.HARDWARE}")
        appendLine("Build ID: ${Build.ID}")
        appendLine("Fingerprint: ${Build.FINGERPRINT}")
        appendLine("Android release: ${Build.VERSION.RELEASE}")
        appendLine("SDK: ${Build.VERSION.SDK_INT}")
        appendLine("Preview SDK: ${Build.VERSION.PREVIEW_SDK_INT}")
        appendLine("Codename: ${Build.VERSION.CODENAME}")
        appendLine("Display density: ${metrics.density}")
        appendLine("Density DPI: ${metrics.densityDpi}")
        appendLine("Scaled density: ${metrics.scaledDensity}")
        appendLine("XDPI/YDPI: ${metrics.xdpi}/${metrics.ydpi}")
        appendLine("Screen pixels: ${metrics.widthPixels}x${metrics.heightPixels}")
        appendLine("Font scale: ${config.fontScale}")
        appendLine("UI mode: 0x${config.uiMode.toString(16)}")
        appendLine("Night mode: ${when (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> "YES"
            Configuration.UI_MODE_NIGHT_NO -> "NO"
            else -> "UNDEFINED"
        }}")
        appendLine("Locale list: ${config.locales.toLanguageTags()}")
        appendLine("Resource configuration: $config")
    }
}


internal fun iconResourceXmlDiagnostics(context: Context, app: AppRow): String {
    val resources = context.packageManager.getResourcesForApplication(app.packageName)
    val visited = mutableSetOf<Int>()
    val output = StringBuilder()

    fun inspectResource(resourceId: Int, depth: Int, label: String) {
        val indent = "  ".repeat(depth)
        if (resourceId == 0) {
            output.appendLine("$indent[$label] Resource ID is zero")
            return
        }
        if (!visited.add(resourceId)) {
            output.appendLine("$indent[$label] Already inspected: $resourceId")
            return
        }
        val resourceName = runCatching { resources.getResourceName(resourceId) }.getOrElse { "unknown:$resourceId" }
        val resourceType = runCatching { resources.getResourceTypeName(resourceId) }.getOrDefault("unknown")
        output.appendLine("$indent[$label]")
        output.appendLine("$indent Resource: $resourceName")
        output.appendLine("$indent Resource ID: 0x${resourceId.toString(16)}")
        output.appendLine("$indent Resource type: $resourceType")

        val parser = runCatching { resources.getXml(resourceId) }.getOrNull()
        if (parser == null) {
            output.appendLine("$indent XML: unavailable; resource may be a bitmap or non-XML drawable")
            return
        }
        val referencedDrawables = mutableListOf<Pair<Int, String>>()
        try {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    output.appendLine("$indent Tag: <${parser.name}> depth=${parser.depth}")
                    for (index in 0 until parser.attributeCount) {
                        val namespace = parser.getAttributeNamespace(index).takeIf { it.isNotBlank() } ?: "no-namespace"
                        val name = parser.getAttributeName(index)
                        val rawValue = parser.getAttributeValue(index) ?: "null"
                        val shownValue = if (rawValue.length > 4096) rawValue.take(4096) + "...[truncated; length=${rawValue.length}]" else rawValue
                        val referencedId = parser.getAttributeResourceValue(index, 0)
                        val referencedName = if (referencedId != 0) {
                            runCatching { resources.getResourceName(referencedId) }.getOrElse { "unknown:$referencedId" }
                        } else "none"
                        output.appendLine("$indent   $namespace:$name='$shownValue' resource=$referencedName")
                        if (referencedId != 0 && name in setOf("drawable", "src", "background", "foreground", "monochrome")) {
                            val type = runCatching { resources.getResourceTypeName(referencedId) }.getOrDefault("")
                            if (type == "drawable" || type == "mipmap" || type == "xml") {
                                referencedDrawables += referencedId to name
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (error: Exception) {
            output.appendLine("$indent XML parse error: ${error.javaClass.name}: ${error.message}")
        } finally {
            runCatching { parser.close() }
        }
        if (depth < 4) {
            referencedDrawables.distinctBy { it.first }.forEach { (childId, childLabel) ->
                inspectResource(childId, depth + 1, "Referenced $childLabel")
            }
        } else if (referencedDrawables.isNotEmpty()) {
            output.appendLine("$indent Nested XML inspection stopped at depth limit")
        }
    }

    output.appendLine("[APPLICATION ICON RESOURCE XML]")
    output.appendLine("Package: ${app.packageName}")
    output.appendLine("Declared icon resource ID: ${app.info.icon}")
    inspectResource(app.info.icon, 0, "Application icon")
    return output.toString()
}

internal fun previewDiagnostics(title: String, previews: List<Preview>): String = buildString {
    appendLine("[$title]")
    previews.forEachIndexed { index, preview ->
        appendLine("[${index + 1}] ${preview.title}")
        appendLine("Description: ${preview.note}")
        appendLine("Bitmap size: ${preview.bitmap.width}x${preview.bitmap.height}")
        appendLine("Bitmap config: ${preview.bitmap.config}")
        appendLine("Bitmap density: ${preview.bitmap.density}")
        appendLine("Bitmap has alpha: ${preview.bitmap.hasAlpha()}")
        append(analyzeBitmap(preview.bitmap))
        appendLine()
    }
}

internal fun inspectAdaptiveIcon(source: AdaptiveIconDrawable, resources: Resources): AdaptiveLayerResult {
    val previews = mutableListOf<Preview>()
    val report = StringBuilder()
    val sourceBackground = source.background
    val sourceForeground = source.foreground
    val sourceMonochrome = if (Build.VERSION.SDK_INT >= 33) source.monochrome else null

    report.appendLine("[ADAPTIVE ICON METADATA]")
    report.appendLine("Drawable class: ${source.javaClass.name}")
    report.appendLine("Intrinsic size: ${source.intrinsicWidth}x${source.intrinsicHeight}")
    report.appendLine("Bounds before diagnostics: ${source.bounds.flattenToString()}")
    val platformInsetFraction = AdaptiveIconDrawable.getExtraInsetFraction()
    report.appendLine("Extra inset fraction: $platformInsetFraction")
    report.appendLine("Layer bleed per side: ${format(platformInsetFraction * 100)}% of parent bounds")
    report.appendLine("Monochrome layer available: ${sourceMonochrome != null}")
    report.appendLine()

    if (sourceBackground == null || sourceForeground == null) {
        report.appendLine("[ADAPTIVE LAYERS]")
        report.appendLine("Background layer available: ${sourceBackground != null}")
        report.appendLine("Foreground layer available: ${sourceForeground != null}")
        report.appendLine("Layer diagnostics skipped because an adaptive layer is missing.")
        return AdaptiveLayerResult(emptyList(), report.toString())
    }

    report.append(describeDrawable(sourceBackground, "SOURCE BACKGROUND DRAWABLE"))
    report.append(describeDrawable(sourceForeground, "SOURCE FOREGROUND DRAWABLE"))
    if (sourceMonochrome != null) report.append(describeDrawable(sourceMonochrome, "SOURCE MONOCHROME DRAWABLE"))
    else report.appendLine("[SOURCE MONOCHROME DRAWABLE]\nUnavailable or API level below 33")

    val parentCopy = drawableCopy(source, resources)
    val working = (parentCopy.drawable as? AdaptiveIconDrawable)
        ?.takeIf { it.background != null && it.foreground != null } ?: source
    val workingBackground = working.background ?: sourceBackground
    val workingForeground = working.foreground ?: sourceForeground
    val parentBoundsBefore = Rect(working.bounds)
    val originalBackgroundBounds = Rect(workingBackground.bounds)
    val originalForegroundBounds = Rect(workingForeground.bounds)
    val width = source.intrinsicWidth.takeIf { it > 0 } ?: 192
    val height = source.intrinsicHeight.takeIf { it > 0 } ?: 192
    val scale = min(1f, 768f / max(width, height))
    val canvasWidth = (width * scale).toInt().coerceAtLeast(1)
    val canvasHeight = (height * scale).toInt().coerceAtLeast(1)
    val viewport = Rect(0, 0, canvasWidth, canvasHeight)
    report.appendLine("Expected child bleed at viewport size: ${(canvasWidth * platformInsetFraction).toInt()}px horizontal, ${(canvasHeight * platformInsetFraction).toInt()}px vertical")
    val parentBitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
    val actualBackgroundBounds: Rect
    val actualForegroundBounds: Rect
    val maskPath: Path
    val hotspotBounds = Rect()
    try {
        working.setBounds(viewport)
        working.draw(Canvas(parentBitmap))
        actualBackgroundBounds = Rect(workingBackground.bounds)
        actualForegroundBounds = Rect(workingForeground.bounds)
        maskPath = Path(working.iconMask)
        working.getHotspotBounds(hotspotBounds)
    } finally {
        working.setBounds(parentBoundsBefore)
        workingBackground.setBounds(originalBackgroundBounds)
        workingForeground.setBounds(originalForegroundBounds)
    }

    report.appendLine("[ADAPTIVE DRAW OPERATION]")
    report.appendLine("Independent clone created: ${parentCopy.independent}")
    report.appendLine("Parent bounds before: ${parentBoundsBefore.flattenToString()}")
    report.appendLine("Parent bounds used: ${viewport.flattenToString()}")
    report.appendLine("Parent bounds restored: ${working.bounds.flattenToString()}")
    report.appendLine("Background bounds assigned by platform: ${actualBackgroundBounds.flattenToString()}")
    report.appendLine("Foreground bounds assigned by platform: ${actualForegroundBounds.flattenToString()}")
    report.appendLine("Hotspot bounds: ${hotspotBounds.flattenToString()}")
    report.appendLine()

    val backgroundViewport = renderAtBounds(sourceBackground, resources, actualBackgroundBounds, viewport)
    val foregroundViewport = renderAtBounds(sourceForeground, resources, actualForegroundBounds, viewport)
    val backgroundFull = renderFullBounds(sourceBackground, resources, actualBackgroundBounds)
    val foregroundFull = renderFullBounds(sourceForeground, resources, actualForegroundBounds)

    val rawComposite = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
    Canvas(rawComposite).apply {
        drawBitmap(backgroundViewport, 0f, 0f, null)
        drawBitmap(foregroundViewport, 0f, 0f, null)
    }
    val maskCoverage = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
    Canvas(maskCoverage).drawPath(maskPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    val maskedComposite = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
    Canvas(maskedComposite).apply {
        drawBitmap(rawComposite, 0f, 0f, null)
        drawBitmap(maskCoverage, 0f, 0f, Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        })
    }
    maskCoverage.recycle()
    val foregroundChecker = checkerboard(canvasWidth, canvasHeight).also {
        Canvas(it).drawBitmap(foregroundViewport, 0f, 0f, null)
    }
    val backgroundChecker = checkerboard(canvasWidth, canvasHeight).also {
        Canvas(it).drawBitmap(backgroundViewport, 0f, 0f, null)
    }

    val maskBitmap = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
    Canvas(maskBitmap).apply {
        drawColor(Color.WHITE)
        drawPath(maskPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
    }
    val maskBounds = RectF()
    maskPath.computeBounds(maskBounds, true)
    report.appendLine("[PLATFORM ADAPTIVE MASK]")
    report.appendLine("Mask path bounds: $maskBounds")
    report.appendLine("Mask path convex: ${maskPath.isConvex}")
    report.appendLine("Mask path fill type: ${maskPath.fillType}")
    val approximation = runCatching { maskPath.approximate(0.5f) }.getOrNull()
    if (approximation != null) {
        report.appendLine("Path approximation points: ${approximation.size / 3}")
        report.appendLine("Path points X,Y (max 64): ${approximation.asList().chunked(3).take(64).joinToString("; ") { "${format(it[1])},${format(it[2])}" }}")
    } else report.appendLine("Path approximation: unavailable")
    report.append(analyzeBitmap(maskBitmap))
    report.appendLine()

    val monochrome = sourceMonochrome?.let {
        renderAtBounds(it, resources, expandedBounds(viewport, AdaptiveIconDrawable.getExtraInsetFraction()), viewport)
    }
    val monochromeChecker = monochrome?.let {
        checkerboard(canvasWidth, canvasHeight).also { checker -> Canvas(checker).drawBitmap(it, 0f, 0f, null) }
    }

    previews += Preview("Adaptive: Android", "Штатная композиция с adaptive mask", parentBitmap)
    previews += Preview("Adaptive: manual masked layers", "Background + foreground с фактической platform mask", maskedComposite)
    previews += Preview("Platform mask", "Фактический mask path AdaptiveIconDrawable", maskBitmap)
    previews += Preview("Background viewport", "Фоновый слой в координатах родительской иконки", backgroundViewport)
    previews += Preview("Foreground viewport", "Передний слой в координатах родительской иконки", foregroundViewport)
    previews += Preview("Background checker", "Фоновый слой на шахматной подложке без маски", backgroundChecker)
    previews += Preview("Foreground checker", "Передний слой на шахматной подложке без маски", foregroundChecker)
    previews += Preview("Background full bleed", "Полный слой с платформенными bleed bounds", backgroundFull)
    previews += Preview("Foreground full bleed", "Полный слой с платформенными bleed bounds", foregroundFull)
    previews += Preview("Layers composite", "Background + foreground без adaptive mask", rawComposite)
    if (monochrome != null) previews += Preview("Monochrome", "Монохромный слой без системной тонировки", monochrome)
    if (monochromeChecker != null) previews += Preview("Monochrome checker", "Монохромный слой на шахматной подложке", monochromeChecker)

    report.appendLine("[PIXEL-LEVEL ADAPTIVE LAYER VERIFICATION]")
    report.append(pixelComparison("Background viewport vs foreground viewport", backgroundViewport, foregroundViewport))
    report.append(pixelComparison("Background full bleed vs foreground full bleed", backgroundFull, foregroundFull))
    report.append(pixelComparison("Android AdaptiveIconDrawable vs manual masked layers", parentBitmap, maskedComposite))
    report.appendLine("Foreground alpha is measured on the uncomposited Foreground viewport bitmap.")
    report.appendLine("Checkerboard previews are visual aids and are excluded from layer alpha conclusions.")
    report.appendLine()

    report.appendLine("[ADAPTIVE LAYER COORDINATES]")
    report.appendLine("Background viewport bounds: ${actualBackgroundBounds.flattenToString()}")
    report.appendLine("Foreground viewport bounds: ${actualForegroundBounds.flattenToString()}")
    report.appendLine("Background full bleed bitmap: ${backgroundFull.width}x${backgroundFull.height}")
    report.appendLine("Foreground full bleed bitmap: ${foregroundFull.width}x${foregroundFull.height}")
    report.appendLine("Viewport images preserve platform child bounds and crop at parent viewport.")
    report.appendLine("Full bleed images expose the complete child bounds.")
    report.appendLine("Manual layer composite does not apply the adaptive mask.")
    report.appendLine("Android preview is drawn by AdaptiveIconDrawable with its platform mask.")
    report.appendLine("AdaptiveIconDrawable API omits source XML inset attributes; referenced resource XML is inspected separately when available.")
    report.appendLine("Actual child bounds assigned during draw are recorded above.")
    report.appendLine()
    report.append(previewDiagnostics("ADAPTIVE PREVIEW PIXEL ANALYSIS", previews))
    return AdaptiveLayerResult(previews, report.toString())
}

internal data class AdaptiveIconLayerBitmaps(val background: Bitmap?, val foreground: Bitmap?)

internal fun findAdaptiveIconDrawable(source: Drawable): AdaptiveIconDrawable? =
    when (source) {
        is AdaptiveIconDrawable -> source
        is DrawableWrapper -> source.drawable?.let(::findAdaptiveIconDrawable)
        is LayerDrawable -> (0 until source.numberOfLayers)
            .firstNotNullOfOrNull { findAdaptiveIconDrawable(source.getDrawable(it)) }
        else -> null
    }

internal fun extractAdaptiveIconLayerBitmaps(
    source: Drawable,
    resources: Resources,
    targetSize: Int
): AdaptiveIconLayerBitmaps? {
    val sourceAdaptive = findAdaptiveIconDrawable(source) ?: return null
    val sourceBackground = sourceAdaptive.background
    val sourceForeground = sourceAdaptive.foreground
    if (sourceBackground == null && sourceForeground == null) return null

    val parentCopy = drawableCopy(source, resources)
    val workingRoot = parentCopy.drawable
    val working = findAdaptiveIconDrawable(workingRoot) ?: sourceAdaptive
    val rootBounds = Rect(workingRoot.bounds)
    val adaptiveBounds = Rect(working.bounds)
    val background = working.background
    val foreground = working.foreground
    val backgroundBounds = background?.let { Rect(it.bounds) }
    val foregroundBounds = foreground?.let { Rect(it.bounds) }
    val viewport = Rect(0, 0, targetSize, targetSize)
    val parentBitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
    var actualBackgroundBounds: Rect? = null
    var actualForegroundBounds: Rect? = null
    try {
        workingRoot.setBounds(viewport)
        workingRoot.draw(Canvas(parentBitmap))
        actualBackgroundBounds = background?.let { Rect(it.bounds) }
        actualForegroundBounds = foreground?.let { Rect(it.bounds) }
    } finally {
        workingRoot.setBounds(rootBounds)
        working.setBounds(adaptiveBounds)
        if (background != null && backgroundBounds != null) background.setBounds(backgroundBounds)
        if (foreground != null && foregroundBounds != null) foreground.setBounds(foregroundBounds)
        parentBitmap.recycle()
    }
    return AdaptiveIconLayerBitmaps(
        sourceBackground?.let { renderAtBounds(it, resources, actualBackgroundBounds ?: Rect(it.bounds), viewport) },
        sourceForeground?.let { renderAtBounds(it, resources, actualForegroundBounds ?: Rect(it.bounds), viewport) }
    )
}

private fun renderAtBounds(source: Drawable, resources: Resources, bounds: Rect, viewport: Rect): Bitmap {
    val copy = drawableCopy(source, resources)
    val drawable = copy.drawable
    val previousBounds = Rect(drawable.bounds)
    val bitmap = Bitmap.createBitmap(viewport.width(), viewport.height(), Bitmap.Config.ARGB_8888)
    try {
        drawable.setBounds(bounds)
        drawable.draw(Canvas(bitmap))
    } finally {
        drawable.setBounds(previousBounds)
    }
    return bitmap
}

private fun renderFullBounds(source: Drawable, resources: Resources, bounds: Rect): Bitmap {
    val copy = drawableCopy(source, resources)
    val drawable = copy.drawable
    val previousBounds = Rect(drawable.bounds)
    val bitmap = Bitmap.createBitmap(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    try {
        drawable.setBounds(bounds)
        val canvas = Canvas(bitmap)
        canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
        drawable.draw(canvas)
    } finally {
        drawable.setBounds(previousBounds)
    }
    return bitmap
}

private fun expandedBounds(bounds: Rect, inset: Float): Rect {
    val dx = (bounds.width() * inset).toInt()
    val dy = (bounds.height() * inset).toInt()
    return Rect(bounds.left - dx, bounds.top - dy, bounds.right + dx, bounds.bottom + dy)
}

private fun checkerboard(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cell = (min(width, height) / 8).coerceAtLeast(4)
    val paint = Paint()
    for (y in 0 until height step cell) for (x in 0 until width step cell) {
        paint.color = if (((x / cell) + (y / cell)) % 2 == 0) 0xFF777777.toInt() else 0xFFBBBBBB.toInt()
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), paint)
    }
    return bitmap
}

internal fun analyzeBitmap(bitmap: Bitmap): String {
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    var transparent = 0
    var partial = 0
    var opaque = 0
    var left = bitmap.width
    var top = bitmap.height
    var right = -1
    var bottom = -1
    var left40 = bitmap.width
    var top40 = bitmap.height
    var right40 = -1
    var bottom40 = -1
    var left128 = bitmap.width
    var top128 = bitmap.height
    var right128 = -1
    var bottom128 = -1
    var weightedX = 0.0
    var weightedY = 0.0
    var alphaSum = 0L
    var redSum = 0L
    var greenSum = 0L
    var blueSum = 0L
    var redMin = 255
    var greenMin = 255
    var blueMin = 255
    var redMax = 0
    var greenMax = 0
    var blueMax = 0
    val colors = HashMap<Int, Int>()
    for (index in pixels.indices) {
        val pixel = pixels[index]
        val alpha = Color.alpha(pixel)
        val red = Color.red(pixel)
        val green = Color.green(pixel)
        val blue = Color.blue(pixel)
        val x = index % bitmap.width
        val y = index / bitmap.width
        if (alpha == 0) transparent++ else if (alpha == 255) opaque++ else partial++
        if (alpha > 0) {
            left = min(left, x); top = min(top, y); right = max(right, x); bottom = max(bottom, y)
            weightedX += (x + 0.5) * alpha
            weightedY += (y + 0.5) * alpha
            alphaSum += alpha
            redSum += red.toLong() * alpha
            greenSum += green.toLong() * alpha
            blueSum += blue.toLong() * alpha
            redMin = min(redMin, red); greenMin = min(greenMin, green); blueMin = min(blueMin, blue)
            redMax = max(redMax, red); greenMax = max(greenMax, green); blueMax = max(blueMax, blue)
            val key = ((red shr 3) shl 10) or ((green shr 3) shl 5) or (blue shr 3)
            colors[key] = (colors[key] ?: 0) + 1
        }
        if (alpha > 40) { left40 = min(left40, x); top40 = min(top40, y); right40 = max(right40, x); bottom40 = max(bottom40, y) }
        if (alpha >= 128) { left128 = min(left128, x); top128 = min(top128, y); right128 = max(right128, x); bottom128 = max(bottom128, y) }
    }
    fun box(l: Int, t: Int, r: Int, b: Int): Rect? = if (r >= l && b >= t) Rect(l, t, r + 1, b + 1) else null
    val visible = box(left, top, right, bottom)
    val alpha40 = box(left40, top40, right40, bottom40)
    val alpha128 = box(left128, top128, right128, bottom128)
    val center = if (alphaSum > 0) "${format(weightedX / alphaSum)}, ${format(weightedY / alphaSum)}" else "empty"
    val margins = visible?.let { "${it.left}, ${it.top}, ${bitmap.width - it.right}, ${bitmap.height - it.bottom}" } ?: "n/a"
    val size = visible?.let { "${format(it.width().toDouble() / bitmap.width * 100)}% x ${format(it.height().toDouble() / bitmap.height * 100)}%" } ?: "n/a"
    val mean = if (alphaSum > 0) "${format(redSum.toDouble() / alphaSum)}, ${format(greenSum.toDouble() / alphaSum)}, ${format(blueSum.toDouble() / alphaSum)}" else "n/a"
    val topColors = colors.entries.sortedByDescending { it.value }.take(8).joinToString("; ") { (key, count) ->
        val r = ((key shr 10) and 31) * 255 / 31
        val g = ((key shr 5) and 31) * 255 / 31
        val b = (key and 31) * 255 / 31
        "#${r.toString(16).padStart(2, '0')}${g.toString(16).padStart(2, '0')}${b.toString(16).padStart(2, '0')}=${format(count.toDouble() / max(1, pixels.size) * 100)}%"
    }
    return buildString {
        appendLine("Pixel count: ${pixels.size}")
        appendLine("Transparent pixels (A=0): $transparent")
        appendLine("Partially transparent pixels (A=1..254): $partial")
        appendLine("Opaque pixels (A=255): $opaque")
        appendLine("Visible bounds A>0: ${visible?.flattenToString() ?: "empty"}")
        appendLine("Bounds A>40: ${alpha40?.flattenToString() ?: "empty"}")
        appendLine("Bounds A>=128: ${alpha128?.flattenToString() ?: "empty"}")
        appendLine("Visible margins L/T/R/B: $margins")
        appendLine("Visible bbox size / canvas: $size")
        appendLine("Alpha-weighted center X/Y: $center")
        appendLine("Alpha-weighted mean RGB: $mean")
        appendLine("RGB min: $redMin, $greenMin, $blueMin")
        appendLine("RGB max: $redMax, $greenMax, $blueMax")
        appendLine("Quantized unique colors (5 bits/channel): ${colors.size}")
        appendLine("Most frequent quantized colors: $topColors")
    }
}

internal fun pixelComparison(label: String, first: Bitmap, second: Bitmap): String {
    if (first.width != second.width || first.height != second.height) {
        return "[$label] Dimensions differ: ${first.width}x${first.height} vs ${second.width}x${second.height}\n"
    }
    val count = first.width * first.height
    val firstPixels = IntArray(count)
    val secondPixels = IntArray(count)
    first.getPixels(firstPixels, 0, first.width, 0, 0, first.width, first.height)
    second.getPixels(secondPixels, 0, second.width, 0, 0, second.width, second.height)
    var equal = 0
    var alphaDifferent = 0
    var firstOnlyVisible = 0
    var secondOnlyVisible = 0
    for (index in 0 until count) {
        val a = firstPixels[index]
        val b = secondPixels[index]
        if (a == b) equal++
        if (Color.alpha(a) != Color.alpha(b)) alphaDifferent++
        if (Color.alpha(a) > 0 && Color.alpha(b) == 0) firstOnlyVisible++
        if (Color.alpha(a) == 0 && Color.alpha(b) > 0) secondOnlyVisible++
    }
    fun hash(pixels: IntArray): String {
        val buffer = ByteBuffer.allocate(pixels.size * Int.SIZE_BYTES)
        pixels.forEach { buffer.putInt(it) }
        return MessageDigest.getInstance("SHA-256").digest(buffer.array()).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }
    return buildString {
        appendLine("[$label]")
        appendLine("Dimensions: ${first.width}x${first.height}")
        appendLine("Pixel-identical: ${equal == count}")
        appendLine("Equal pixels: $equal / $count")
        appendLine("Different pixels: ${count - equal}")
        appendLine("Alpha-different pixels: $alphaDifferent")
        appendLine("Visible only in first: $firstOnlyVisible")
        appendLine("Visible only in second: $secondOnlyVisible")
        appendLine("First SHA-256: ${hash(firstPixels)}")
        appendLine("Second SHA-256: ${hash(secondPixels)}")
    }
}

private fun format(value: Double): String = String.format(Locale.US, "%.3f", value)
private fun format(value: Float): String = String.format(Locale.US, "%.3f", value)
