package com.toxictrace.iconviewer.render

import android.graphics.drawable.Drawable

data class IconPackDecoration(
    val back: Drawable? = null,
    val mask: Drawable? = null,
    val upon: Drawable? = null,
    val scale: Float = 1f
)