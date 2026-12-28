package com.quran.labs.androidquran.tv

import kotlin.math.ceil

/** Where the pages go on the screen, in pixels: this much space on each side and above and below. */
data class PageFit(val horizontal: Int, val vertical: Int, val right: Int = horizontal) {

  /** Makes room on the left for a panel that would otherwise cover most of the page. */
  fun besidePanel(panelWidth: Int, margin: Int) = PageFit(panelWidth, vertical, right = margin)
}

/**
 * Fits the pages to a wide screen.
 *
 * Two pages meet in the middle at the full height of the screen, as in an open book. One large page
 * has text about twice that size, and scrolls. Translations have no fixed shape, so they get all of
 * the area that every TV shows.
 */
fun pageFit(
  width: Int,
  height: Int,
  isDualPages: Boolean,
  isTranslation: Boolean,
  hasSidelines: Boolean,
  safeHorizontal: Int,
  safeVertical: Int
): PageFit {
  if (isTranslation) return PageFit(safeHorizontal, safeVertical)
  val pagesWidth = if (isDualPages) {
    // the same sums as QuranPageCalculator, which centers a narrower page in the width it's given
    val pageWidth = height * TEXT_HEIGHT / HEIGHT_TO_WIDTH / if (hasSidelines) WITHOUT_SIDELINES else 1f
    2 * ceil(pageWidth).toInt()
  } else {
    width * 2 / 3
  }
  return PageFit(horizontal = (width - pagesWidth).coerceAtLeast(0) / 2, vertical = 0)
}

private const val TEXT_HEIGHT = 0.92f
private const val HEIGHT_TO_WIDTH = 1.6f
private const val WITHOUT_SIDELINES = 0.9f
