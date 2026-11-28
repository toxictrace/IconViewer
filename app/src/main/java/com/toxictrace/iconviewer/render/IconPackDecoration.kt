package com.toxictrace.iconviewer.render

import android.graphics.drawable.Drawable

data class IconPackDecoration(
    val backs: List<Drawable> = emptyList(),
    val mask: Drawable? = null,
    val upon: Drawable? = null,
    val scale: Float = 1f
)