package com.quran.labs.androidquran.tv

import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.data.Constants

/**
 * Where the reader was left, for the lists of suras and juz' to start on.
 *
 * [isListAskedFor] is for the button of the list, which leads to the suras and not to the tab that was open.
 */
data class ReaderPlace(val sura: Choice, val quarter: Choice, val isListAskedFor: Boolean) {

  /** The [others] are as good, as when several suras start on the page and no verse says which. */
  data class Choice(val best: Int, val others: IntRange)
}

/** The place of a [verse], or else of the page that has the verses [onPage], out of all that are [shown]. */
fun QuranInfo.readerPlace(
  verse: SuraAyah?,
  onPage: ClosedRange<SuraAyah>,
  shown: ClosedRange<SuraAyah>,
  isListAskedFor: Boolean
): ReaderPlace {
  if (verse != null) {
    val quarter = quarterOf(verse)
    return ReaderPlace(
      ReaderPlace.Choice(verse.sura, verse.sura..verse.sura), ReaderPlace.Choice(quarter, quarter..quarter), isListAskedFor
    )
  }
  // the first one that starts on the page is what the page is named after
  val sura = (onPage.start.sura..onPage.endInclusive.sura).firstOrNull { SuraAyah(it, 1) in onPage } ?: onPage.start.sura
  val quarter = (quarterOf(onPage.start)..quarterOf(onPage.endInclusive)).firstOrNull { getQuarterByIndex(it) in onPage }
    ?: quarterOf(onPage.start)
  return ReaderPlace(
    // not the one that only ends here, which is the one that was opened when reading on into the next
    ReaderPlace.Choice(sura, sura..shown.endInclusive.sura),
    ReaderPlace.Choice(quarter, quarter..quarterOf(shown.endInclusive)),
    isListAskedFor
  )
}

private const val QUARTERS_IN_JUZ = 8

/** From 0 to 239, as in [QuranInfo.getQuarterByIndex]. */
private fun QuranInfo.quarterOf(verse: SuraAyah): Int =
  (0 until Constants.JUZ2_COUNT * QUARTERS_IN_JUZ).last { getQuarterByIndex(it) <= verse }

/** The row of a sura in the phone's list, which has [rows] in all: maybe bookmarks, and then the suras under their juz'. */
fun QuranInfo.suraRow(sura: Int, rows: Int): Int {
  val page = getPageNumberForSura(sura)
  val juzAbove = (1 until Constants.JUZ2_COUNT).firstOrNull { page < getStartingPageForJuz(it + 1) } ?: Constants.JUZ2_COUNT
  return rows - Constants.SURAS_COUNT - Constants.JUZ2_COUNT + juzAbove + sura - 1
}

/** The row of a quarter in the phone's list of juz', where each has its name above its quarters. */
fun quarterRow(quarter: Int): Int = quarter + quarter / QUARTERS_IN_JUZ + 1
