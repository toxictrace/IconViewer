package com.toxictrace.iconviewer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

data class AppRow(val label: String, val packageName: String, val info: ApplicationInfo)
data class Preview(val title: String, val note: String, val bitmap: Bitmap)
data class Inspection(val previews: List<Preview>, val report: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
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
                )
            ) {
                IconViewer()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconViewer() {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppRow>>(emptyList()) }
    var selected by remember { mutableStateOf<AppRow?>(null) }
    var search by remember { mutableStateOf("") }
    var inset by remember { mutableFloatStateOf(2f) }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadApps(context) }
    }
    val inspection = remember(selected?.packageName, inset) {
        selected?.let { runCatching { inspect(context, it, inset.toInt()) }.getOrNull() }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("IconViewer") },
            navigationIcon = { if (selected != null) TextButton(onClick = { selected = null }) { Text("Назад") } },
            actions = {
                inspection?.let {
                    TextButton(onClick = { copyText(context, it.report) }) { Text("Копировать") }
                }
            }
        )
    }) { padding ->
        if (selected == null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    label = { Text("Поиск приложения") }, singleLine = true
                )
                Text("Приложений: " + apps.size, Modifier.padding(horizontal = 16.dp))
                LazyColumn {
                    items(apps.filter {
                        search.isBlank() || it.label.contains(search, true) || it.packageName.contains(search, true)
                    }, key = { it.packageName }) { app ->
                        Column(Modifier.fillMaxWidth().clickable { selected = app }.padding(16.dp)) {
                            Text(app.label, fontWeight = FontWeight.SemiBold)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(selected!!.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(selected!!.packageName, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Text("Обрезка: " + inset.toInt() + " px с каждой стороны")
                Slider(value = inset, onValueChange = { inset = it }, valueRange = 0f..12f, steps = 11)
                if (inspection == null) {
                    Text("Не удалось получить иконку.")
                } else {
                    Text("Варианты обработки", style = MaterialTheme.typography.titleMedium)
                    inspection.previews.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { item ->
                                Card(Modifier.weight(1f)) {
                                    Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Image(item.bitmap.asImageBitmap(), item.title, Modifier.size(124.dp))
                                        Text(item.title, fontWeight = FontWeight.SemiBold)
                                        Text(item.note, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Техническая информация", style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { copyText(context, inspection.report) }) { Text("Копировать") }
                    }
                    Card(Modifier.fillMaxWidth()) {
                        Text(inspection.report, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private fun loadApps(context: Context): List<AppRow> {
    val pm = context.packageManager
    val installed = if (android.os.Build.VERSION.SDK_INT >= 33) {
        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getInstalledApplications(0)
    }
    return installed.asSequence()
        .filter { it.packageName != context.packageName }
        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
        .map { AppRow(pm.getApplicationLabel(it).toString(), it.packageName, it) }
        .sortedBy { it.label.lowercase() }
        .toList()
}

private fun inspect(context: Context, app: AppRow, requestedInset: Int): Inspection {
    val drawable = context.packageManager.getApplicationIcon(app.info)
    val oldBounds = Rect(drawable.bounds)
    val source = drawableBitmap(drawable)
    val inset = requestedInset.coerceAtMost((min(source.width, source.height) - 1).coerceAtLeast(0) / 2)
    val cropped = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    Canvas(cropped).drawBitmap(source, Rect(inset, inset, source.width - inset, source.height - inset),
        Rect(0, 0, cropped.width, cropped.height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    val side = max(source.width, source.height)
    val fit = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    Canvas(fit).drawBitmap(source, (side - source.width) / 2f, (side - source.height) / 2f, null)
    val squareSide = min(source.width, source.height)
    val fill = Bitmap.createBitmap(source, (source.width - squareSide) / 2, (source.height - squareSide) / 2, squareSide, squareSide)
    val circle = mask(fill, true)
    val rounded = mask(fill, false)
    val alphaBounds = alphaBounds(source)
    val visible = countVisible(source)
    val metrics = context.resources.displayMetrics
    val report = buildString {
        appendLine("IconViewer diagnostic report")
        appendLine("Application: " + app.label)
        appendLine("Package: " + app.packageName)
        appendLine("Drawable class: " + drawable.javaClass.name)
        appendLine("Intrinsic size: " + drawable.intrinsicWidth + "x" + drawable.intrinsicHeight)
        appendLine("Original bounds: " + oldBounds.flattenToString())
        appendLine("Bitmap size: " + source.width + "x" + source.height)
        appendLine("Bitmap config: " + source.config)
        appendLine("Bitmap density: " + source.density)
        appendLine("Has alpha: " + source.hasAlpha())
        appendLine("Visible pixels: " + visible + " / " + source.width * source.height)
        appendLine("Alpha bounds: " + (alphaBounds?.flattenToString() ?: "empty"))
        appendLine("Display density: " + metrics.density + " (" + metrics.densityDpi + " dpi)")
        appendLine("Crop inset: " + inset + " px per edge")
    }
    return Inspection(listOf(
        Preview("Исходная", "Исходный Drawable", source),
        Preview("Обрезка", "Отступ " + inset + " px", cropped),
        Preview("Вписывание", "Пропорции сохранены", fit),
        Preview("Заполнение", "Центральная обрезка", fill),
        Preview("Круг", "Круглая маска", circle),
        Preview("Скруглённый квадрат", "Скругление 22%", rounded)
    ), report)
}

private fun drawableBitmap(drawable: Drawable): Bitmap {
    val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 192
    val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 192
    val factor = min(1f, 512f / max(w, h))
    val width = (w * factor).toInt().coerceAtLeast(1)
    val height = (h * factor).toInt().coerceAtLeast(1)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(it))
    }
}

private fun mask(source: Bitmap, circle: Boolean): Bitmap {
    val output = source.copy(Bitmap.Config.ARGB_8888, true)
    val path = Path()
    if (circle) path.addCircle(source.width / 2f, source.height / 2f,
        min(source.width, source.height) / 2f, Path.Direction.CW)
    else {
        val radius = min(source.width, source.height) * 0.22f
        path.addRoundRect(RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()),
            radius, radius, Path.Direction.CW)
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    Canvas(output).drawPath(path, paint)
    return output
}

private fun alphaBounds(bitmap: Bitmap): Rect? {
    var left = bitmap.width
    var top = bitmap.height
    var right = -1
    var bottom = -1
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (x in row.indices) if (Color.alpha(row[x]) > 0) {
            left = min(left, x); top = min(top, y); right = max(right, x); bottom = max(bottom, y)
        }
    }
    return if (right < left || bottom < top) null else Rect(left, top, right + 1, bottom + 1)
}

private fun countVisible(bitmap: Bitmap): Int {
    var count = 0
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        count += row.count { Color.alpha(it) > 0 }
    }
    return count
}

private fun copyText(context: Context, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("IconViewer diagnostics", value))
}
