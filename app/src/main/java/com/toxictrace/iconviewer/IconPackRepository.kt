package com.toxictrace.iconviewer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Xml
import com.toxictrace.iconviewer.render.IconPackDecoration
import org.xmlpull.v1.XmlPullParser

data class InstalledIconPack(val packageName: String, val label: String)

class IconPackRepository(private val context: Context) {
    private val packageManager = context.packageManager
    private var loadedPackage: String? = null
    private var packResources: Resources? = null
    private val componentIcons = linkedMapOf<String, String>()
    private val packageIcons = linkedMapOf<String, String>()
    private var backs: List<String> = emptyList()
    private var masks: List<String> = emptyList()
    private var overlays: List<String> = emptyList()
    private var scale = 1f

    fun availablePacks(): List<InstalledIconPack> {
        val intents = listOf(
            Intent("org.adw.launcher.THEMES"),
            Intent("com.gau.go.launcherex.theme"),
            Intent("com.novalauncher.THEME"),
            Intent(Intent.ACTION_MAIN).addCategory("com.anddoes.launcher.THEME")
        )
        return intents.flatMap { intent ->
            val results = if (android.os.Build.VERSION.SDK_INT >= 33) {
                packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
            }
            results.mapNotNull { it.activityInfo?.packageName }
        }.distinct().mapNotNull { packageName ->
            runCatching {
                InstalledIconPack(
                    packageName,
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
                )
            }.getOrNull()
        }.sortedBy { it.label.lowercase() }
    }

    fun load(packageName: String): Boolean {
        clear()
        val resources = runCatching {
            context.createPackageContext(packageName, 0).resources
        }.getOrNull() ?: return false
        packResources = resources
        loadedPackage = packageName
        var parsed = false
        readAppFilter(resources, packageName) { parser ->
            parsed = true
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            val rawComponent = parser.getAttributeValue(null, "component")
                            val drawable = parser.getAttributeValue(null, "drawable")
                            val component = rawComponent?.let(::normalizeComponent)
                            if (component != null && !drawable.isNullOrBlank()) {
                                componentIcons[component] = drawable
                                packageIcons.putIfAbsent(component.substringBefore('/'), drawable)
                            }
                        }
                        "iconback" -> backs = imageVariants(parser)
                        "iconmask" -> masks = imageVariants(parser)
                        "iconupon" -> overlays = imageVariants(parser)
                        "scale" -> scale = parser.getAttributeValue(null, "factor")?.toFloatOrNull() ?: 1f
                    }
                }
                parser.next()
            }
        }
        return parsed
    }

    fun themedIcon(packageName: String, className: String): Drawable? {
        val resources = packResources ?: return null
        val name = componentIcons["$packageName/$className"] ?: packageIcons[packageName] ?: return null
        return drawable(name, resources, loadedPackage ?: return null)
    }

    fun decoration(component: String): IconPackDecoration? {
        val resources = packResources ?: return null
        val packageName = loadedPackage ?: return null
        val backDrawables = backs.mapNotNull { drawable(it, resources, packageName) }
        val mask = select(masks, component)?.let { drawable(it, resources, packageName) }
        val upon = select(overlays, component)?.let { drawable(it, resources, packageName) }
        if (backDrawables.isEmpty() && mask == null && upon == null) return null
        return IconPackDecoration(backs = backDrawables, mask = mask, upon = upon, scale = scale)
    }

    private fun select(names: List<String>, component: String): String? {
        if (names.isEmpty()) return null
        val index = ((component.hashCode().toLong() and 0xFFFFFFFFL) % names.size).toInt()
        return names[index]
    }

    @Suppress("DiscouragedApi")
    private fun drawable(name: String, resources: Resources, packageName: String): Drawable? {
        val id = resources.getIdentifier(name, "drawable", packageName)
        if (id == 0) return null
        return runCatching { resources.getDrawable(id, null).mutate() }.getOrNull()
    }

    private fun imageVariants(parser: XmlPullParser): List<String> =
        (0 until parser.attributeCount).mapNotNull { index ->
            val attribute = parser.getAttributeName(index)
            val number = attribute.removePrefix("img").toIntOrNull() ?: return@mapNotNull null
            number to parser.getAttributeValue(index)
        }.sortedBy { it.first }.map { it.second }

    private fun normalizeComponent(raw: String): String? {
        val value = raw.substringAfter("ComponentInfo{", raw).substringBefore("}")
        val component = ComponentName.unflattenFromString(value) ?: return null
        return "${component.packageName}/${component.className}"
    }

    private fun readAppFilter(resources: Resources, packageName: String, block: (XmlPullParser) -> Unit) {
        val xmlId = resources.getIdentifier("appfilter", "xml", packageName)
        if (xmlId != 0) {
            val parser = runCatching { resources.getXml(xmlId) }.getOrNull() ?: return
            try {
                block(parser)
            } finally {
                parser.close()
            }
            return
        }
        val rawId = resources.getIdentifier("appfilter", "raw", packageName)
        val stream = runCatching { resources.assets.open("appfilter.xml") }.getOrNull()
            ?: rawId.takeIf { it != 0 }?.let { runCatching { resources.openRawResource(it) }.getOrNull() }
            ?: return
        stream.use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            block(parser)
        }
    }

    private fun clear() {
        loadedPackage = null
        packResources = null
        componentIcons.clear()
        packageIcons.clear()
        backs = emptyList()
        masks = emptyList()
        overlays = emptyList()
        scale = 1f
    }
}
