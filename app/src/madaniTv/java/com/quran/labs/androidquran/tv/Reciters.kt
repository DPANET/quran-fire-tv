package com.quran.labs.androidquran.tv

import com.quran.labs.androidquran.common.audio.model.QariItem
import java.text.Collator
import java.util.Locale

/** By name alone, in the order of the language's own alphabet. */
fun List<QariItem>.sortedByName(locale: Locale): List<QariItem> {
  val collator = Collator.getInstance(locale)
  return sortedWith { a, b -> collator.compare(a.name, b.name) }
}

/** Every reciter once more in the second group, where the recitation waits after each ayah. */
class ReciterGroup(val hasPauses: Boolean, val reciters: List<QariItem>)

/** Those with a file for each ayah can only be in the group that has pauses. */
fun List<QariItem>.grouped(): List<ReciterGroup> =
  listOf(ReciterGroup(false, filter { it.isGapless }), ReciterGroup(true, this))
