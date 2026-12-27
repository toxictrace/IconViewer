package com.toxictrace.iconviewer

import android.content.ClipData
import android.content.ComponentName
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.toxictrace.iconviewer.render.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min


private fun renderAppIcon(
    renderer: IconRenderer,
    source: Drawable,
    repository: IconPackRepository?,
    packageName: String,
    className: String,
    shape: IconShape,
    custom: CustomShapeSpec,
    glass: IconGlass,
    composition: IconCompositionConfig = IconCompositionConfig.defaults()
): Drawable {
    if (repository == null) {
        return renderer.renderComposition(source, null, shape, custom, composition)
    }
    val themed = repository.themedIcon(packageName, className)
    return if (themed != null) {
        renderer.renderComposition(
            themed,
            decoration = null,
            shape = shape,
            customShape = custom,
            config = composition,
            isThemedIcon = true,
            packSelected = true,
            mappedIcon = true
        )
    } else {
        renderer.renderComposition(
            source,
            decoration = repository.decoration("$packageName/$className"),
            shape = shape,
            customShape = custom,
            config = composition,
            packSelected = true
        )
    }
}

data class AppRow(
    val label: String,
    val packageName: String,
    val info: ApplicationInfo,
    val className: String,
    val activity: LauncherActivityInfo,
    val dynamicIcons: DynamicAppIcons
) {
    fun sourceDrawable(): Drawable =
        dynamicIcons.forDay(activity, java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH))
            ?: activity.getIcon(0)
}
data class Preview(val title: String, val note: String, val bitmap: Bitmap)
data class ReportSection(val title: String, val content: String)
data class Inspection(val shapes: List<Preview>, val legacy: List<Preview>, val glass: List<Preview>, val adaptive: List<Preview>, val packPreviews: List<Preview>, val packSourcePreview: Preview?, val packStatus: String?, val report: String)

private val iconShapes = IconShape.entries
private val legacyModes = ReshapeLegacy.entries
private val glassModes = IconGlass.entries
private val cornerNames = listOf("Верхний левый", "Верхний правый", "Нижний правый", "Нижний левый")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFB7C7FF),
                onPrimary = androidx.compose.ui.graphics.Color(0xFF172B55),
                primaryContainer = androidx.compose.ui.graphics.Color(0xFF293F70),
                onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFDCE2FF),
                secondary = androidx.compose.ui.graphics.Color(0xFFBFC6DC),
                onSecondary = androidx.compose.ui.graphics.Color(0xFF293041),
                secondaryContainer = androidx.compose.ui.graphics.Color(0xFF3F475D),
                onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFDCE2F9),
                background = androidx.compose.ui.graphics.Color(0xFF101116),
                onBackground = androidx.compose.ui.graphics.Color(0xFFE3E2E9),
                surface = androidx.compose.ui.graphics.Color(0xFF17191F),
                onSurface = androidx.compose.ui.graphics.Color(0xFFE3E2E9),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF292C34),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC4C6D0),
                outline = androidx.compose.ui.graphics.Color(0xFF8E909A)
            )) { IconViewer() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconViewer() {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppRow>>(emptyList()) }
    var packs by remember { mutableStateOf<List<IconPack>>(emptyList()) }
    var selectedPack by remember { mutableStateOf<IconPack?>(null) }
    var selected by remember { mutableStateOf<AppRow?>(null) }
    var search by remember { mutableStateOf("") }
    var shape by remember { mutableStateOf(IconShape.SYSTEM) }
    var reshape by remember { mutableStateOf(ReshapeLegacy.ON) }
    var glass by remember { mutableStateOf(IconGlass.OFF) }
    var shadow by remember { mutableStateOf(true) }
    var radii by remember { mutableStateOf(List(4) { 25 }) }
    var cuts by remember { mutableStateOf(List(4) { CornerCut.ROUND.name }) }
    var inspection by remember { mutableStateOf<Inspection?>(null) }
    var inspectionError by remember { mutableStateOf<String?>(null) }
    var allMode by remember { mutableStateOf(true) }
    var allPreviews by remember { mutableStateOf<List<Preview>>(emptyList()) }
    var allLoading by remember { mutableStateOf(false) }
    var allError by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showCompositionEditor by remember { mutableStateOf(false) }
    var editorPreview by remember { mutableStateOf<Bitmap?>(null) }
    var editorLayerPreviews by remember { mutableStateOf<Map<CompositionLayer, Bitmap>>(emptyMap()) }
    val compositionPrefs = remember { context.getSharedPreferences("icon_composition", Context.MODE_PRIVATE) }
    val compositionKey = selected?.let { "${it.packageName}/${it.className}" } ?: ""
    var compositionConfig by remember(compositionKey) {
        mutableStateOf(IconCompositionConfig.decode(compositionPrefs.getString("app:$compositionKey", compositionPrefs.getString("all", null))))
    }
    var compositionRevision by remember { mutableStateOf(0) }
    var showReportDialog by remember { mutableStateOf(false) }
    var selectedReportSections by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val custom = remember(radii, cuts) { CustomShapeSpec(radii, cuts).sanitized() }
    val canNavigateBack = showCompositionEditor || showSettings || showReportDialog || selected != null
    val navigateBack: () -> Unit = {
        when {
            showCompositionEditor -> showCompositionEditor = false
            showSettings -> showSettings = false
            showReportDialog -> showReportDialog = false
            selected != null -> selected = null
        }
    }
    val currentNavigateBack by rememberUpdatedState(navigateBack)
    BackHandler(enabled = canNavigateBack, onBack = navigateBack)


    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { loadApps(context) to com.toxictrace.iconviewer.render.IconPackRepository(context).availablePacks() }
        apps = loaded.first
        packs = loaded.second
    }
    LaunchedEffect(showCompositionEditor, selected?.packageName, selected?.className, selectedPack?.packageName, shape, custom, reshape, glass, shadow, compositionConfig) {
        val app = selected
        if (!showCompositionEditor || app == null) {
            editorPreview = null
            editorLayerPreviews = emptyMap()
        } else {
            val rendered = withContext(Dispatchers.Default) {
                runCatching {
                    val repository = selectedPack?.let { pack -> com.toxictrace.iconviewer.render.IconPackRepository(context).also { it.load(pack.packageName) } }
                    val decoration = repository?.decoration(app.packageName + "/" + app.className)
                    val mappedSource = repository?.themedIcon(app.packageName, app.className)
                    val mappedIcon = mappedSource != null
                    val source = mappedSource ?: app.sourceDrawable()
                    // A mapped appfilter icon is already the complete pack icon.
                    // Match renderAppIcon(): do not add generated-pack decorations to it.
                    val renderDecoration = if (mappedIcon) null else decoration
                    val engine = IconRenderer(context).apply { reshapeLegacy = reshape; this.glass = glass; this.shadow = shadow }
                    val layerPreviews = linkedMapOf<CompositionLayer, Bitmap>()
                    val mappedPackLayers = if (mappedIcon) engine.extractPackDrawableLayerPreviews(source) else emptyMap()
                    mappedPackLayers.forEach { (layer, bitmap) -> layerPreviews[layer] = bitmap }
                    // Extract Android Background and Foreground only for unthemed system icons.
                    val directAdaptive = source as? AdaptiveIconDrawable
                    val adaptiveBackgroundOnly = directAdaptive != null &&
                        directAdaptive.foreground == null && directAdaptive.background != null &&
                        reshape != ReshapeLegacy.OFF && glass == IconGlass.OFF
                    val adaptiveLayers = if (repository == null && glass == IconGlass.OFF && !adaptiveBackgroundOnly) {
                        extractAdaptiveIconLayerBitmaps(source, context.resources, engine.iconSizePx)
                    } else null
                    adaptiveLayers?.background?.let {
                        layerPreviews[CompositionLayer.BACKGROUND] = it
                    }
                    adaptiveLayers?.foreground?.let { layerPreviews[CompositionLayer.FOREGROUND] = it }
                    val adaptiveMask = findAdaptiveIconDrawable(source)
                    if (adaptiveMask != null && (repository == null || mappedIcon)) {
                        val oldBounds = Rect(source.bounds)
                        try {
                            source.setBounds(0, 0, engine.iconSizePx, engine.iconSizePx)
                            val maskBitmap = Bitmap.createBitmap(
                                engine.iconSizePx, engine.iconSizePx, Bitmap.Config.ARGB_8888
                            )
                            Canvas(maskBitmap).drawPath(
                                Path(adaptiveMask.iconMask),
                                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                            )
                            layerPreviews[CompositionLayer.PLATFORM_MASK] = maskBitmap
                        } finally {
                            source.bounds = oldBounds
                        }
                    }
                    if (adaptiveLayers == null && mappedPackLayers.isEmpty()) {
                        val singleLayer = engine.renderSourceLayerPreview(
                            source,
                            renderDecoration,
                            shape,
                            custom,
                            packSelected = repository != null,
                            mappedIcon = mappedIcon,
                            iconBackEnabled = compositionConfig.adjustment(CompositionLayer.ICON_BACK).enabled
                        )
                        val layer = when {
                            mappedIcon -> CompositionLayer.MAPPED_ICON
                            repository != null -> CompositionLayer.FOREGROUND
                            else -> CompositionLayer.SOURCE_ICON
                        }
                        layerPreviews[layer] = singleLayer
                        if (repository == null) {
                            engine.renderLegacyBackgroundPreview(source, shape, custom)?.let {
                                layerPreviews[CompositionLayer.BACKGROUND] = it
                            }
                        }
                    }
                    renderDecoration?.backs?.firstOrNull()?.drawable?.let {
                        layerPreviews[CompositionLayer.ICON_BACK] = drawableBitmap(it)
                    }
                    renderDecoration?.mask?.let { layerPreviews[CompositionLayer.ICON_MASK] = drawableBitmap(it) }
                    renderDecoration?.upon?.let { layerPreviews[CompositionLayer.ICON_UPON] = drawableBitmap(it) }
                    // Use the same entry point as the app list and diagnostics.
                    val output = renderAppIcon(
                        engine,
                        app.sourceDrawable(),
                        repository,
                        app.packageName,
                        app.className,
                        shape,
                        custom,
                        glass,
                        compositionConfig
                    )
                    (IconRenderer.bitmapOf(output) ?: drawableBitmap(output)) to layerPreviews
                }
            }
            editorPreview = rendered.getOrNull()?.first
            editorLayerPreviews = rendered.getOrNull()?.second.orEmpty()
        }
    }
    LaunchedEffect(allMode, apps, selectedPack?.packageName, shape, reshape, glass, shadow, custom, compositionRevision) {
        if (!allMode || apps.isEmpty()) { allPreviews = emptyList(); allLoading = false }
        else {
            allLoading = true
            allError = null
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val pm = context.packageManager
                    val repository = selectedPack?.let { com.toxictrace.iconviewer.render.IconPackRepository(context).also { pack -> pack.load(it.packageName) } }
                    val renderer = IconRenderer(context).apply { reshapeLegacy = reshape; this.glass = glass; this.shadow = shadow }
                    apps.map { app ->
                        val source = app.sourceDrawable()
                        val appComposition = IconCompositionConfig.decode(
                            compositionPrefs.getString(
                                "app:${app.packageName}/${app.className}",
                                compositionPrefs.getString("all", null)
                            )
                        )
                        val output = renderAppIcon(
                            renderer,
                            source,
                            repository,
                            app.packageName,
                            app.className,
                            shape,
                            custom,
                            glass,
                            appComposition
                        )
                        val bitmap = IconRenderer.bitmapOf(output) ?: drawableBitmap(output)
                        Preview(app.label, app.packageName, bitmap)
                    }
                }
            }
            result.onSuccess { allPreviews = it }.onFailure { allError = it.message ?: it.javaClass.simpleName }
            allLoading = false
        }
    }
    LaunchedEffect(selected?.packageName, selectedPack?.packageName, shape, reshape, glass, shadow, custom, compositionConfig, compositionRevision) {
        val app = selected
        if (app == null) {
            inspection = null
            inspectionError = null
        } else {
            inspection = null
            inspectionError = null
            val result = withContext(Dispatchers.Default) {
                runCatching { inspect(context, app, shape, reshape, glass, shadow, custom, selectedPack?.packageName, compositionConfig) }
            }
            result.onSuccess { inspection = it }
                .onFailure { error ->
                    inspectionError = buildString {
                        appendLine("${error.javaClass.name}: ${error.message ?: "No message"}")
                        append(error.stackTraceToString())
                    }
                }
        }
    }

    Scaffold(
        modifier = Modifier.pointerInput(canNavigateBack) {
            val edgeWidth = 28.dp.toPx()
            val triggerDistance = 72.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (canNavigateBack && down.position.x <= edgeWidth) {
                    var horizontal = 0f
                    var vertical = 0f
                    var finished = false
                    while (!finished) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        horizontal += delta.x
                        vertical += delta.y
                        if (horizontal >= triggerDistance && horizontal > abs(vertical) * 1.4f) {
                            change.consume()
                            currentNavigateBack()
                            finished = true
                        } else if (abs(vertical) >= triggerDistance || horizontal <= -triggerDistance) {
                            finished = true
                        }
                    }
                }
            }
        },
        topBar = {
        TopAppBar(
            title = {
                Column {
                    Text("IconViewer", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (selected == null) "${apps.size} приложений" else selected!!.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = {
                if (selected != null) {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Назад")
                    }
                }
            },
            actions = {
                inspection?.let {
                    IconButton(onClick = { selectedReportSections = emptySet(); showReportDialog = true }) {
                        Icon(Icons.Filled.Assessment, contentDescription = "Отчёт")
                    }
                }
                if (selected != null) {
                    IconButton(onClick = { showCompositionEditor = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Редактирование композиции")
                    }
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Filled.Settings, contentDescription = "Настройки")
                }
            }
        )
    }) { padding ->
        if (selected == null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(selected = allMode, onClick = { allMode = true }, label = { Text("Все") })
                    FilterChip(selected = !allMode, onClick = { allMode = false }, label = { Text("Выборочная диагностика") })
                    Spacer(Modifier.weight(1f))
                    Text("${apps.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    placeholder = { Text("Поиск приложений") },
                    leadingIcon = { Text("⌕", style = MaterialTheme.typography.titleLarge) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large
                )
                val visibleApps = apps.filter { search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Приложения", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${visibleApps.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                if (allMode && allLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                allError?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
                val previewMap = allPreviews.associateBy { it.note }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleApps, key = { it.packageName }) { app ->
                        val preview = if (allMode) previewMap[app.packageName] else null
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selected = app },
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (preview != null) {
                                    Image(preview.bitmap.asImageBitmap(), app.label, Modifier.size(68.dp))
                                } else {
                                    Box(
                                        Modifier.size(68.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (allMode && allLoading) CircularProgressIndicator(Modifier.size(25.dp), strokeWidth = 2.dp)
                                        else Text(app.label.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    minLines = 2,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(selected!!.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (inspection == null && inspectionError == null) {
                    Text("Подготовка диагностических изображений…")
                    CircularProgressIndicator()
                } else if (inspectionError != null) {
                    Text("Не удалось сформировать диагностику", style = MaterialTheme.typography.titleMedium)
                    Text(inspectionError!!, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { copyText(context, inspectionError!!) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Копировать Stack Trace")
                    }
                } else {
                    inspection!!.packSourcePreview?.let { PreviewGrid("Иконпак: исходный ресурс", listOf(it)) }
                    if (inspection!!.packPreviews.isNotEmpty()) PreviewGrid("Иконпак: все формы", inspection!!.packPreviews)
                    inspection!!.packStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    PreviewGrid("Все формы иконок", inspection!!.shapes)
                    PreviewGrid("Legacy: сравнение режимов", inspection!!.legacy)
                    PreviewGrid("Стекло: сравнение режимов", inspection!!.glass)
                    if (inspection!!.adaptive.isNotEmpty()) PreviewGrid("AdaptiveIconDrawable: анализ слоёв", inspection!!.adaptive)
                    Text("Технический отчёт", style = MaterialTheme.typography.titleMedium)
                    Card(Modifier.fillMaxWidth()) {
                        Text(inspection!!.report, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { copyText(context, inspection!!.report) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Копировать полный отчёт")
                    }
                }
            }
        }
    }
    if (showReportDialog) {
        val reportSections = inspection?.let { splitDiagnosticReport(it.report) }.orEmpty()
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Состав отчёта") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Выберите разделы для копирования.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    reportSections.forEachIndexed { index, section ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selectedReportSections = if (index in selectedReportSections) {
                                    selectedReportSections - index
                                } else {
                                    selectedReportSections + index
                                }
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = index in selectedReportSections,
                                onCheckedChange = { checked ->
                                    selectedReportSections = if (checked) selectedReportSections + index
                                    else selectedReportSections - index
                                }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(section.title, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${section.content.length} символов",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedReportSections.isNotEmpty(),
                    onClick = {
                        val selectedReport = reportSections.mapIndexedNotNull { index, section ->
                            section.content.takeIf { index in selectedReportSections }
                        }.joinToString("\n")
                        copyText(context, selectedReport)
                        showReportDialog = false
                    }
                ) { Text("Копировать (${selectedReportSections.size})") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { selectedReportSections = reportSections.indices.toSet() }) {
                        Text("Все")
                    }
                    TextButton(onClick = { selectedReportSections = emptySet() }) {
                        Text("Сбросить")
                    }
                    TextButton(onClick = { showReportDialog = false }) {
                        Text("Закрыть")
                    }
                }
            }
        )
    }
    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Настройки отображения", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Параметры применяются ко всему предпросмотру.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChoiceMenu("Иконпак", selectedPack?.let { it.label } ?: "Без иконпака", listOf("Без иконпака") + packs.map { it.label }) { choice ->
                    selectedPack = packs.firstOrNull { it.label == choice }
                }
                ChoiceMenu("Форма", shape.name, iconShapes.map { it.name }) { shape = IconShape.valueOf(it) }
                ChoiceMenu("Legacy", reshape.name, legacyModes.map { it.name }) { reshape = ReshapeLegacy.valueOf(it) }
                ChoiceMenu("Стекло", glass.name, glassModes.map { it.name }) { glass = IconGlass.valueOf(it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Тень", fontWeight = FontWeight.Medium)
                        Text("Добавить тень к результату", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = shadow, onCheckedChange = { shadow = it })
                }
                if (shape == IconShape.CUSTOM) {
                    HorizontalDivider()
                    Text("Пользовательская форма", style = MaterialTheme.typography.titleMedium)
                    radii.forEachIndexed { index, radius ->
                        Text("${cornerNames[index]}: $radius%", style = MaterialTheme.typography.labelLarge)
                        Slider(value = radius.toFloat(), onValueChange = { value ->
                            radii = radii.toMutableList().also { it[index] = value.toInt() }
                        }, valueRange = 0f..100f, steps = 19)
                        ChoiceMenu("Тип угла", cuts[index], CornerCut.entries.map { it.name }) { cut ->
                            cuts = cuts.toMutableList().also { it[index] = cut }
                        }
                    }
                }
                OutlinedButton(onClick = { showSettings = false }, modifier = Modifier.fillMaxWidth()) { Text("Готово") }
            }
        }
    }
    if (showCompositionEditor && selected != null) {
        Dialog(onDismissRequest = { showCompositionEditor = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            IconCompositionEditor(
                appLabel = selected!!.label,
                config = compositionConfig,
                preview = editorPreview,
                layerPreviews = editorLayerPreviews,
                availableLayers = editorLayerPreviews.keys +
                    if (shape != IconShape.SYSTEM) setOf(CompositionLayer.SHAPE_CROP) else emptySet(),
                onChange = { compositionConfig = it },
                onSaveForApp = {
                    compositionPrefs.edit()
                        .putString("app:$compositionKey", compositionConfig.encode())
                        .commit()
                        .also { if (it) compositionRevision++ }
                },
                onApplyToAll = {
                    val editor = compositionPrefs.edit()
                        .putString("all", compositionConfig.encode())
                    compositionPrefs.all.keys
                        .filter { it.startsWith("app:") }
                        .forEach(editor::remove)
                    editor.commit().also { if (it) compositionRevision++ }
                },
                onReset = { compositionConfig = IconCompositionConfig.defaults() },
                onClose = { showCompositionEditor = false }
            )
        }
    }
}

@Composable
private fun ChoiceMenu(label: String, selected: String, options: List<String>, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }) { Text("$label: $selected") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { onSelected(option); expanded = false })
            }
        }
    }
}

@Composable
private fun PreviewGrid(title: String, previews: List<Preview>) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    previews.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { item ->
                Card(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(item.bitmap.asImageBitmap(), item.title, Modifier.size(112.dp))
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        Text(item.note, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun loadApps(context: Context): List<AppRow> {
    val pm = context.packageManager
    val launcherApps = context.getSystemService(LauncherApps::class.java)
    val density = context.getSystemService(android.app.ActivityManager::class.java).launcherLargeIconDensity
    val dynamicIcons = DynamicAppIcons(pm, density)
    return launcherApps.getActivityList(null, Process.myUserHandle())
        .asSequence()
        .filter { activity ->
            val info = activity.applicationInfo
            info.packageName != context.packageName &&
                info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
        }
        .map { activity ->
            val info = activity.applicationInfo
            AppRow(
                activity.label?.toString() ?: pm.getApplicationLabel(info).toString(),
                info.packageName,
                info,
                activity.componentName.className,
                activity,
                dynamicIcons
            )
        }
        .sortedBy { it.label.lowercase() }
        .toList()
}

private fun inspect(
    context: Context, app: AppRow, selectedShape: IconShape,
    selectedLegacy: ReshapeLegacy, selectedGlass: IconGlass,
    shadow: Boolean, custom: CustomShapeSpec, packPackage: String?,
    composition: IconCompositionConfig
): Inspection {
    val pm = context.packageManager
    val packRepository = packPackage?.let { packageName ->
        com.toxictrace.iconviewer.render.IconPackRepository(context).also { it.load(packageName) }
    }
    val packComponent = "${app.packageName}/${app.className}"

    fun render(shape: IconShape, legacy: ReshapeLegacy, glass: IconGlass): Bitmap {
        val engine = IconRenderer(context).apply {
            reshapeLegacy = legacy
            this.glass = glass
            this.shadow = shadow
        }
        val output = renderAppIcon(
            engine, app.sourceDrawable(), packRepository, app.packageName, app.className,
            shape, custom, glass, composition
        )
        return IconRenderer.bitmapOf(output) ?: drawableBitmap(output)
    }
    val shapes = iconShapes.map { Preview(it.name, "Форма маски", render(it, selectedLegacy, selectedGlass)) }
    val legacy = legacyModes.map { Preview(it.name, "Форма: ${selectedShape.name}", render(selectedShape, it, IconGlass.OFF)) }
    val glass = glassModes.map { Preview(it.name, "Legacy: ${selectedLegacy.name}", render(selectedShape, selectedLegacy, it)) }
    val packSourceDrawable = packRepository?.themedIcon(app.packageName, app.className)
    val packSourceBitmap = packSourceDrawable?.let(::drawableBitmap)
    val packSourcePreview = packSourceBitmap?.let { bitmap ->
        val bounds = alphaBounds(bitmap)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val visible = pixels.count { Color.alpha(it) > 0 }
        Preview(
            "Исходник appfilter",
            "${packSourceDrawable?.javaClass?.name}; alpha=${bounds?.flattenToString() ?: "empty"}; visible=$visible",
            bitmap
        )
    }
    val packSourceReport = packSourceDrawable?.let { describePackDrawable(it) }
        ?: "No themed appfilter drawable resolved for this application.\n"
    val packBitmapDiagnostics = packSourceDrawable?.let { inspectPackDrawableBitmaps(it) }
        ?: "No themed appfilter drawable resolved for pixel inspection.\n"
    val packSourceDrawnBitmap = packSourceDrawable?.let {
        drawDrawableAtDiagnosticSize(it, IconRenderer(context).iconSizePx, context.resources.displayMetrics.densityDpi)
    }
    val packPreviews = if (packRepository != null) {
        iconShapes.mapNotNull { form ->
            val packDecoration = packRepository.decoration(packComponent)
            val mappedSource = packRepository.themedIcon(app.packageName, app.className)
            val engine = IconRenderer(context).apply {
                reshapeLegacy = selectedLegacy
                this.glass = selectedGlass
                this.shadow = shadow
            }
            val output = renderAppIcon(
                engine, app.sourceDrawable(), packRepository, app.packageName, app.className,
                form, custom, selectedGlass, composition
            )
            output.let {
                Preview(form.name, "Композиция из системных слоёв и ресурсов иконпака",
                    IconRenderer.bitmapOf(it) ?: drawableBitmap(it))
            }
        }
    } else {
        emptyList()
    }
    val packStatus = when {
        packPackage == null -> null
        packRepository == null -> "Не удалось открыть выбранный иконпак."
        packPreviews.isEmpty() -> "Для приложения не найдена иконка и отсутствуют применимые декоративные слои."
        else -> null
    }

    val sourceDrawable = app.sourceDrawable()
    val oldBounds = Rect(sourceDrawable.bounds)
    val source = drawableBitmap(sourceDrawable)
    val pixels = IntArray(source.width * source.height)
    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
    val visible = pixels.count { Color.alpha(it) > 0 }
    val bounds = alphaBounds(source)
    val density = context.resources.displayMetrics
    val adaptive = app.sourceDrawable() as? AdaptiveIconDrawable
    val adaptiveDiagnostics = adaptive?.let { inspectAdaptiveIcon(it, context.resources) }
    val classifier = IconRenderer(context).inspectLegacyKind(app.sourceDrawable())
    val silhouette = SilhouetteMask.of(pixels, source.width, source.height)
    val report = buildString {
        appendLine("IconViewer / Supernova renderer diagnostic report")
        appendLine("Application: ${app.label}")
        appendLine("Package: ${app.packageName}")
        appendLine("Drawable class: ${sourceDrawable.javaClass.name}")
        appendLine("Drawable intrinsic size: ${sourceDrawable.intrinsicWidth}x${sourceDrawable.intrinsicHeight}")
        appendLine("Original drawable bounds: ${oldBounds.flattenToString()}")
        appendLine("Adaptive icon: ${adaptive != null}")
        appendLine("Adaptive background: ${adaptive?.background?.javaClass?.name ?: "n/a"}")
        appendLine("Adaptive foreground: ${adaptive?.foreground?.javaClass?.name ?: "n/a"}")
        appendLine("Renderer classification: $classifier")
        appendLine("Bitmap size: ${source.width}x${source.height}")
        appendLine("Bitmap config: ${source.config}")
        appendLine("Bitmap density: ${source.density}")
        appendLine("Has alpha: ${source.hasAlpha()}")
        appendLine("Visible pixels: $visible / ${source.width * source.height}")
        appendLine("Alpha bounds: ${bounds?.flattenToString() ?: "empty"}")
        appendLine("Transparent pixels: ${source.width * source.height - visible}")
        appendLine("Solid-tile ink silhouette detected: ${silhouette != null}")
        appendLine("Display density: ${density.density} (${density.densityDpi} dpi)")
        appendLine("Selected icon pack: ${packPackage ?: "not selected"}")
        appendLine("Icon pack rendered forms: ${if (packPreviews.isEmpty()) packStatus ?: "not selected" else packPreviews.joinToString { "${it.title} [${it.note}]" }}")
        appendLine()
        appendLine("[ICON PACK SOURCE DRAWABLE TREE]")
        append(packSourceReport)
        appendLine()
        appendLine("[ICON PACK BITMAP PIXEL DIAGNOSTICS]")
        append(packBitmapDiagnostics)
        packSourceDrawnBitmap?.let { bitmap ->
            appendLine()
            append(describeBitmapPixels("ICON PACK SOURCE DRAWN AT RENDER SIZE", bitmap))
        }
        appendLine("Selected shape: ${selectedShape.name}")
        appendLine("Custom radii TL/TR/BR/BL: ${custom.radii.joinToString()}")
        appendLine("Custom cuts TL/TR/BR/BL: ${custom.cuts.joinToString()}")
        appendLine("Legacy mode: ${selectedLegacy.name}")
        appendLine("Glass mode: ${selectedGlass.name}")
        appendLine("Shadow: $shadow")
        appendLine("Renderer output size: ${IconRenderer(context).iconSizePx}px")
        appendLine()
        append(runCatching { appAndDeviceDiagnostics(context, app) }.getOrElse { error ->
            "[APPLICATION / DEVICE DIAGNOSTICS ERROR] ${error.javaClass.name}: ${error.message}\n"
        })
        appendLine()
        append(runCatching { iconResourceXmlDiagnostics(context, app) }.getOrElse { error ->
            "[APPLICATION ICON RESOURCE XML ERROR] ${error.javaClass.name}: ${error.message}\n"
        })
        appendLine()
        append(describeDrawable(sourceDrawable, "SOURCE APPLICATION DRAWABLE"))
        appendLine()
        append(IconRenderer(context).apply {
            reshapeLegacy = selectedLegacy
            this.glass = selectedGlass
            this.shadow = shadow
        }.diagnosticConfiguration())
        appendLine()
        append(previewDiagnostics("SHAPE RENDER OUTPUTS", shapes))
        append(previewDiagnostics("LEGACY MODE RENDER OUTPUTS", legacy))
        append(previewDiagnostics("GLASS MODE RENDER OUTPUTS", glass))
        if (packPreviews.isNotEmpty()) {
            appendLine()
            append(previewDiagnostics("ICON PACK RENDER OUTPUTS FOR ALL SHAPES", packPreviews))
            appendLine()
            appendLine("[ICON PACK RENDERED PIXEL EDGE DIAGNOSTICS]")
            packPreviews.forEach { preview ->
                append(describeBitmapPixels("RENDERED ${preview.title}", preview.bitmap))
            }
        }
        if (packStatus != null) {
            appendLine()
            appendLine("[ICON PACK STATUS] $packStatus")
        }
        if (adaptiveDiagnostics != null) {
            appendLine()
            append(adaptiveDiagnostics.report)
            val systemOutput = shapes.firstOrNull { it.title == IconShape.SYSTEM.name }?.bitmap
            val androidOutput = adaptiveDiagnostics.previews.firstOrNull { it.title == "Adaptive: Android" }?.bitmap
            if (systemOutput != null && androidOutput != null) {
                appendLine()
                appendLine("[ICONVIEW SYSTEM OUTPUT VS ANDROID ADAPTIVE OUTPUT]")
                if (selectedGlass == IconGlass.OFF && !shadow) {
                    append(pixelComparison("IconRenderer SYSTEM vs AdaptiveIconDrawable", systemOutput, androidOutput))
                } else {
                    appendLine("Comparison skipped: Glass or Shadow changes the renderer output.")
                }
            }
        } else {
            appendLine("Adaptive layer diagnostics: not applicable")
        }
    }
    return Inspection(shapes, legacy, glass, adaptiveDiagnostics?.previews ?: emptyList(), packPreviews, packSourcePreview, packStatus, report)
}

private fun drawableBitmap(drawable: Drawable): Bitmap {
    val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
    val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
    val factor = min(1f, 512f / max(w, h))
    val width = (w * factor).toInt().coerceAtLeast(1)
    val height = (h * factor).toInt().coerceAtLeast(1)
    val previousBounds = Rect(drawable.bounds)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(bitmap))
    } finally {
        drawable.setBounds(previousBounds)
    }
    return bitmap
}

private fun alphaBounds(bitmap: Bitmap): Rect? {
    var left = bitmap.width; var top = bitmap.height; var right = -1; var bottom = -1
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (x in row.indices) if (Color.alpha(row[x]) > 0) {
            left = min(left, x); top = min(top, y); right = max(right, x); bottom = max(bottom, y)
        }
    }
    return if (right < left || bottom < top) null else Rect(left, top, right + 1, bottom + 1)
}


private fun describePackDrawable(drawable: Drawable, depth: Int = 0): String = buildString {
    val indent = "  ".repeat(depth)
    appendLine("${indent}Class: ${drawable.javaClass.name}")
    appendLine("${indent}Intrinsic: ${drawable.intrinsicWidth}x${drawable.intrinsicHeight}")
    appendLine("${indent}Bounds: ${drawable.bounds.flattenToString()}")
    when (drawable) {
        is BitmapDrawable -> {
            appendLine("${indent}Bitmap drawable target density: ${drawable.bitmap.density}")
            appendLine("${indent}Bitmap drawable gravity: ${drawable.gravity}")
            appendLine("${indent}Bitmap drawable filter bitmap: ${drawable.isFilterBitmap}")
            appendLine("${indent}Bitmap drawable anti alias: ${drawable.paint.isAntiAlias}")
            appendLine("${indent}Bitmap:")
            append(describeBitmapPixels("${indent}BITMAP", drawable.bitmap, indent))
        }
        is AdaptiveIconDrawable -> {
            drawable.background?.let {
                appendLine("${indent}Adaptive background:")
                append(describePackDrawable(it, depth + 1))
            }
            drawable.foreground?.let {
                appendLine("${indent}Adaptive foreground:")
                append(describePackDrawable(it, depth + 1))
            }
        }
        is DrawableWrapper -> drawable.drawable?.let {
            appendLine("${indent}Wrapped drawable:")
            append(describePackDrawable(it, depth + 1))
        }
        is LayerDrawable -> {
            appendLine("${indent}Layer count: ${drawable.numberOfLayers}")
            for (index in 0 until drawable.numberOfLayers) {
                appendLine("${indent}Layer $index:")
                append(describePackDrawable(drawable.getDrawable(index), depth + 1))
            }
        }
    }
}

private fun inspectPackDrawableBitmaps(drawable: Drawable): String = buildString {
    fun visit(node: Drawable, path: String, depth: Int) {
        val indent = "  ".repeat(depth)
        appendLine("${indent}Drawable path: ${path}")
        appendLine("${indent}Drawable class: ${node.javaClass.name}")
        appendLine("${indent}Intrinsic: ${node.intrinsicWidth}x${node.intrinsicHeight}")
        appendLine("${indent}Bounds: ${node.bounds.flattenToString()}")
        when (node) {
            is BitmapDrawable -> {
                appendLine("${indent}Bitmap drawable target density: ${node.bitmap.density}")
                appendLine("${indent}Bitmap drawable gravity: ${node.gravity}")
                appendLine("${indent}Bitmap drawable filter bitmap: ${node.isFilterBitmap}")
                appendLine("${indent}Bitmap drawable anti alias: ${node.paint.isAntiAlias}")
                append(describeBitmapPixels("${path} BITMAP", node.bitmap, indent))
            }
            is AdaptiveIconDrawable -> {
                node.background?.let { visit(it, "${path} / adaptive background", depth + 1) }
                node.foreground?.let { visit(it, "${path} / adaptive foreground", depth + 1) }
            }
            is DrawableWrapper -> node.drawable?.let {
                visit(it, "${path} / wrapped drawable", depth + 1)
            }
            is LayerDrawable -> {
                for (index in 0 until node.numberOfLayers) {
                    visit(node.getDrawable(index), "${path} / layer $index", depth + 1)
                }
            }
        }
    }
    visit(drawable, "root", 0)
}

private fun drawDrawableAtDiagnosticSize(
    drawable: Drawable,
    size: Int,
    densityDpi: Int
): Bitmap {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        density = densityDpi
    }
    val previousBounds = Rect(drawable.bounds)
    try {
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
    } finally {
        drawable.bounds = previousBounds
    }
    return bitmap
}

private fun describeBitmapPixels(
    label: String,
    bitmap: Bitmap,
    indent: String = ""
): String = buildString {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val alphaCounts = IntArray(6)
    val transparentRgb = HashMap<Int, Int>()
    val lowAlphaRgb = HashMap<Int, Int>()
    val edgeRgb = HashMap<Int, Int>()
    val edgeSamples = ArrayList<String>()
    val transparentSamples = ArrayList<String>()
    val lowAlphaSamples = ArrayList<String>()
    var edgePixels = 0
    var darkEdgePixels = 0
    var nonBlackTransparent = 0
    var nonBlackLowAlpha = 0
    var nearOpaqueMatches = 0
    var nearOpaqueRgbDeltaTotal = 0L
    var nearOpaqueRgbDeltaMax = 0
    val nearOpaqueRgb = HashMap<Int, Int>()
    val nearOpaqueSamples = ArrayList<String>()

    fun bucket(alpha: Int): Int = when {
        alpha == 0 -> 0
        alpha <= 16 -> 1
        alpha <= 64 -> 2
        alpha <= 127 -> 3
        alpha < 255 -> 4
        else -> 5
    }
    fun rgb(color: Int): Int = color and 0x00ffffff
    fun colorName(color: Int): String = "#%06x".format(rgb(color))
    fun add(map: HashMap<Int, Int>, color: Int) {
        val key = rgb(color)
        map[key] = (map[key] ?: 0) + 1
    }
    fun topColors(map: HashMap<Int, Int>): String =
        map.entries.sortedByDescending { it.value }.take(8)
            .joinToString { "${colorName(it.key)}=${it.value}" }.ifEmpty { "none" }

    pixels.forEachIndexed { index, color ->
        val alpha = Color.alpha(color)
        alphaCounts[bucket(alpha)]++
        if (alpha == 0) {
            if (rgb(color) != 0) {
                nonBlackTransparent++
                add(transparentRgb, color)
                if (transparentSamples.size < 12) {
                    transparentSamples += "(${index % width},${index / width})=${colorName(color)}"
                }
            }
        } else if (alpha <= 64) {
            if (rgb(color) != 0) {
                nonBlackLowAlpha++
                add(lowAlphaRgb, color)
                if (lowAlphaSamples.size < 12) {
                    lowAlphaSamples += "(${index % width},${index / width}) A=${alpha} ${colorName(color)}"
                }
            }
        }

        val x = index % width
        val y = index / width
        if (alpha <= 64) {
            var nearestColor = 0
            var nearestDistanceSquared = Int.MAX_VALUE
            for (radius in 1..3) {
                for (dy in -radius..radius) {
                    for (dx in -radius..radius) {
                        if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != radius) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx !in 0 until width || ny !in 0 until height) continue
                        val candidate = pixels[ny * width + nx]
                        if (Color.alpha(candidate) != 255) continue
                        val distanceSquared = dx * dx + dy * dy
                        if (distanceSquared < nearestDistanceSquared) {
                            nearestDistanceSquared = distanceSquared
                            nearestColor = candidate
                        }
                    }
                }
                if (nearestDistanceSquared != Int.MAX_VALUE) break
            }
            if (nearestDistanceSquared != Int.MAX_VALUE) {
                nearOpaqueMatches++
                val delta = kotlin.math.abs(Color.red(color) - Color.red(nearestColor)) +
                    kotlin.math.abs(Color.green(color) - Color.green(nearestColor)) +
                    kotlin.math.abs(Color.blue(color) - Color.blue(nearestColor))
                nearOpaqueRgbDeltaTotal += delta
                nearOpaqueRgbDeltaMax = maxOf(nearOpaqueRgbDeltaMax, delta)
                add(nearOpaqueRgb, nearestColor)
                if (nearOpaqueSamples.size < 16) {
                    nearOpaqueSamples += "($x,$y) A=$alpha RGB=${colorName(color)} nearest=${colorName(nearestColor)} delta=$delta"
                }
            }
        }
        var transition = false
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = x + dx
                val ny = y + dy
                if (nx !in 0 until width || ny !in 0 until height) continue
                val neighborAlpha = Color.alpha(pixels[ny * width + nx])
                if (kotlin.math.abs(alpha - neighborAlpha) >= 32) transition = true
            }
        }
        if (transition && alpha in 1..254) {
            edgePixels++
            add(edgeRgb, color)
            val isDark = Color.red(color) <= 24 && Color.green(color) <= 24 && Color.blue(color) <= 24
            if (isDark) darkEdgePixels++
            if (edgeSamples.size < 16) {
                edgeSamples += "(${x},${y}) A=${alpha} ${colorName(color)}"
            }
        }
    }

    appendLine("${indent}Bitmap label: ${label}")
    appendLine("${indent}Size: ${width}x${height}")
    appendLine("${indent}Config: ${bitmap.config}")
    appendLine("${indent}Density: ${bitmap.density}")
    appendLine("${indent}Has alpha: ${bitmap.hasAlpha()}")
    appendLine("${indent}Premultiplied: ${runCatching { bitmap.isPremultiplied }.getOrNull() ?: "unavailable"}")
    appendLine("${indent}Alpha counts A=0 / 1..16 / 17..64 / 65..127 / 128..254 / 255: ${alphaCounts.joinToString()}")
    appendLine("${indent}Transparent pixels with non-black RGB: ${nonBlackTransparent}")
    appendLine("${indent}Transparent RGB top colors: ${topColors(transparentRgb)}")
    appendLine("${indent}Transparent RGB samples: ${transparentSamples.ifEmpty { listOf("none") }.joinToString("; ")}")
    appendLine("${indent}A=1..64 pixels with non-black RGB: ${nonBlackLowAlpha}")
    appendLine("${indent}Low-alpha RGB top colors: ${topColors(lowAlphaRgb)}")
    appendLine("${indent}Low-alpha RGB samples: ${lowAlphaSamples.ifEmpty { listOf("none") }.joinToString("; ")}")
    appendLine("${indent}A=0..64 pixels with opaque neighbor within 3px: ${nearOpaqueMatches}")
    appendLine("${indent}RGB delta vs nearest opaque neighbor, total/max: ${nearOpaqueRgbDeltaTotal}/${nearOpaqueRgbDeltaMax}")
    appendLine("${indent}Nearest opaque neighbor RGB top colors: ${topColors(nearOpaqueRgb)}")
    appendLine("${indent}Nearest opaque neighbor samples: ${nearOpaqueSamples.ifEmpty { listOf("none") }.joinToString("; ")}")
    appendLine("${indent}Antialiased transition pixels: ${edgePixels}")
    appendLine("${indent}Near-black transition pixels (RGB channels <=24): ${darkEdgePixels}")
    appendLine("${indent}Transition RGB top colors: ${topColors(edgeRgb)}")
    appendLine("${indent}Transition pixel samples: ${edgeSamples.ifEmpty { listOf("none") }.joinToString("; ")}")
}

private fun splitDiagnosticReport(report: String): List<ReportSection> {
    val sections = mutableListOf<ReportSection>()
    val maxPartLength = 2400
    var title = "Основные сведения"
    var body = StringBuilder()

    fun addSection() {
        val lines = body.toString().trim().lines()
        if (lines.isEmpty()) {
            body = StringBuilder()
            return
        }

        val parts = mutableListOf<String>()
        var part = StringBuilder()
        lines.forEach { line ->
            val addedLength = line.length + if (part.isEmpty()) 0 else 1
            if (part.isNotEmpty() && part.length + addedLength > maxPartLength) {
                parts += part.toString().trim()
                part = StringBuilder()
            }
            if (part.isNotEmpty()) part.appendLine()
            part.append(line)
        }
        if (part.isNotEmpty()) parts += part.toString().trim()

        parts.forEachIndexed { index, content ->
            val partTitle = if (parts.size == 1) title else "$title · часть ${index + 1}/${parts.size}"
            sections += ReportSection(partTitle, content)
        }
        body = StringBuilder()
    }

    report.lineSequence().forEach { line ->
        if (line.matches(Regex("""^\[[A-Z0-9 /_()\-]+\]$"""))) {
            addSection()
            title = line.removePrefix("[").removeSuffix("]")
        }
        body.appendLine(line)
    }
    addSection()
    return sections
}

private fun copyText(context: Context, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("IconViewer diagnostics", value))
}