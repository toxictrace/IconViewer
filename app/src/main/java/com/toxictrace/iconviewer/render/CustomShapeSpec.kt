package com.toxictrace.iconviewer.render

import org.json.JSONArray
import org.json.JSONObject

// Per-corner curve style for the CUSTOM icon shape.
enum class CornerCut {
    ROUND,
    SQUIRCLE,
    CUT;

    companion object {
        fun fromName(name: String?): CornerCut =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ROUND
    }
}

// The CUSTOM icon shape's configuration, persisted as JSON in the
// iconShapeCustom pref. Corner order is [TL, TR, BR, BL]; radii are percents
// of the icon's half-size. Cuts are stored as strings so a single bad value
// degrades to ROUND instead of failing the whole document.
data class CustomShapeSpec(
    val radii: List<Int> = List(CORNERS) { DEFAULT_RADIUS },
    val cuts: List<String> = List(CORNERS) { CornerCut.ROUND.name }
) {
    fun cutAt(index: Int): CornerCut = CornerCut.fromName(cuts.getOrNull(index))

    fun radiusAt(index: Int): Int =
        (radii.getOrNull(index) ?: DEFAULT_RADIUS).coerceIn(0, 100)

    fun encode(): String {
        val safe = sanitized()
        return JSONObject().put("radii", JSONArray(safe.radii))
            .put("cuts", JSONArray(safe.cuts)).toString()
    }

    // Missing corners are filled with defaults and every value is clamped, so
    // downstream consumers can index 0..3 blindly.
    fun sanitized(): CustomShapeSpec = CustomShapeSpec(
        radii = List(CORNERS, ::radiusAt),
        cuts = List(CORNERS) { cutAt(it).name }
    )

    companion object {
        const val CORNERS = 4
        const val DEFAULT_RADIUS = 25

        // Tolerant decode: malformed input returns the default shape.
        fun decode(raw: String): CustomShapeSpec = runCatching {
            val json = JSONObject(raw)
            val radii = json.optJSONArray("radii")
            val cuts = json.optJSONArray("cuts")
            CustomShapeSpec(
                radii = List(CORNERS) { radii?.optInt(it, DEFAULT_RADIUS) ?: DEFAULT_RADIUS },
                cuts = List(CORNERS) { cuts?.optString(it, CornerCut.ROUND.name) ?: CornerCut.ROUND.name }
            ).sanitized()
        }.getOrDefault(CustomShapeSpec())
    }
}
