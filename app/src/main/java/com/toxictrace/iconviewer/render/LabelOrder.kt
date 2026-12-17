package com.toxictrace.iconviewer.render

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

object LabelOrder {
    fun collator(locale: Locale = Locale.getDefault()): Collator =
        Collator.getInstance(locale).apply { strength = Collator.SECONDARY }

    fun <T> by(locale: Locale = Locale.getDefault(), label: (T) -> CharSequence): Comparator<T> {
        val collator = collator(locale)
        return Comparator { a, b -> collator.compare(label(a).toString(), label(b).toString()) }
    }

    fun <T> sorted(
        items: List<T>,
        descending: Boolean = false,
        locale: Locale = Locale.getDefault(),
        label: (T) -> CharSequence
    ): List<T> {
        val collator = collator(locale)
        val keyed = items.map { collator.getCollationKey(label(it).toString()) to it }
        val byKey = compareBy<Pair<CollationKey, T>> { it.first }
        return keyed.sortedWith(if (descending) byKey.reversed() else byKey).map { it.second }
    }
}
