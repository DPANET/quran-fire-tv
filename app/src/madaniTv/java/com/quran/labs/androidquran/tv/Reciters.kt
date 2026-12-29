package com.quran.labs.androidquran.tv

import com.quran.labs.androidquran.common.audio.model.QariItem
import java.text.Collator
import java.util.Locale

/** By name alone, in the order of the language's own alphabet. */
fun List<QariItem>.sortedByName(locale: Locale): List<QariItem> {
  val collator = Collator.getInstance(locale)
  return sortedWith { a, b -> collator.compare(a.name, b.name) }
}
