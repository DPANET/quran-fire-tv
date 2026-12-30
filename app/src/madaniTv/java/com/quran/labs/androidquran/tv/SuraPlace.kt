package com.quran.labs.androidquran.tv

import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.data.Constants

/**
 * Where the reader was left, for the list of suras to start on.
 *
 * [others] are those that are as good, as when several suras are on the page and no verse says which.
 * [isAskedFor] is for the button of the list, which leads to the suras and not to the tab that was open.
 */
data class SuraPlace(val sura: Int, val others: IntRange, val isAskedFor: Boolean)

/** The row of a sura in the phone's list, which has [rows] in all: maybe bookmarks, and then the suras under their juz'. */
fun QuranInfo.suraRow(sura: Int, rows: Int): Int {
  val page = getPageNumberForSura(sura)
  val juzAbove = (1 until Constants.JUZ2_COUNT).firstOrNull { page < getStartingPageForJuz(it + 1) } ?: Constants.JUZ2_COUNT
  return rows - Constants.SURAS_COUNT - Constants.JUZ2_COUNT + juzAbove + sura - 1
}
