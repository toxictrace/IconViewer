package com.toxictrace.iconviewer.render
internal inline fun <T> runLogged(label: String, block: () -> T): Result<T> = runCatching(block)
