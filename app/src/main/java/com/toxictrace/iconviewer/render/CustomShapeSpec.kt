package com.toxictrace.iconviewer.render
import org.json.JSONArray
import org.json.JSONObject
enum class CornerCut {
    ROUND, SQUIRCLE, CUT;
    companion object {
        fun fromName(name: String?): CornerCut = entries.firstOrNull { it.name.equals(name, true) } ?: ROUND
    }
}
data class CustomShapeSpec(val radii: List<Int> = List(4) { 25 }, val cuts: List<String> = List(4) { CornerCut.ROUND.name }) {
    fun cutAt(index: Int) = CornerCut.fromName(cuts.getOrNull(index))
    fun radiusAt(index: Int) = (radii.getOrNull(index) ?: 25).coerceIn(0, 100)
    fun sanitized() = CustomShapeSpec(List(4, ::radiusAt), List(4) { cutAt(it).name })
    fun encode(): String {
        val safe = sanitized()
        return JSONObject().put("radii", JSONArray(safe.radii)).put("cuts", JSONArray(safe.cuts)).toString()
    }
    companion object {
        fun decode(raw: String): CustomShapeSpec = runCatching {
            val json = JSONObject(raw)
            val rs = json.optJSONArray("radii")
            val cs = json.optJSONArray("cuts")
            CustomShapeSpec(List(4) { rs?.optInt(it, 25) ?: 25 }, List(4) { cs?.optString(it, "ROUND") ?: "ROUND" }).sanitized()
        }.getOrDefault(CustomShapeSpec())
    }
}