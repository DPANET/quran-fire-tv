package com.quran.labs.androidquran.tv

import com.quran.labs.androidquran.common.audio.model.QariItem
import java.text.Collator
import java.util.Locale

/** By name alone, in the order of the language's own alphabet. */
fun List<QariItem>.sortedByName(locale: Locale): List<QariItem> {
  val collator = Collator.getInstance(locale)
  return sortedWith { a, b -> collator.compare(a.name, b.name) }
}

/** Those of the gapped group have a file for each ayah, and can be in the other one too with a file for each sura. */
class ReciterGroup(val isGapped: Boolean, val reciters: List<QariItem>)

fun List<QariItem>.grouped(): List<ReciterGroup> =
  partition { it.isGapless }.let { (gapless, gapped) -> listOf(ReciterGroup(false, gapless), ReciterGroup(true, gapped)) }
