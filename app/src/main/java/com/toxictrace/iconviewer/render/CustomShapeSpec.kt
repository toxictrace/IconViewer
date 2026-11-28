package com.toxictrace.iconviewer.render

enum class CornerCut {
    ROUND, SQUIRCLE, CUT;
    companion object {
        fun fromName(name: String?): CornerCut =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ROUND
    }
}

data class CustomShapeSpec(
    val radii: List<Int> = List(4) { 25 },
    val cuts: List<String> = List(4) { CornerCut.ROUND.name }
) {
    fun cutAt(index: Int): CornerCut = CornerCut.fromName(cuts.getOrNull(index))
    fun radiusAt(index: Int): Int = (radii.getOrNull(index) ?: 25).coerceIn(0, 100)
    fun sanitized() = CustomShapeSpec(List(4, ::radiusAt), List(4) { cutAt(it).name })
}