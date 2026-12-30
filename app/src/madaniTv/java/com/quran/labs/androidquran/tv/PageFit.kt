package com.quran.labs.androidquran.tv

/** Where the pages go on the screen, in pixels: this much space on each side and above and below. */
data class PageFit(val horizontal: Int, val vertical: Int, val right: Int = horizontal) {

  /** Makes room on the left for a panel that would otherwise cover most of the page. */
  fun besidePanel(panelWidth: Int, margin: Int) = PageFit(panelWidth, vertical, right = margin)
}

/**
 * Fits the pages to a wide screen.
 *
 * The pages of the book get all of it: two have their text in the middle of their halves, as on a
 * tablet, and a whole one keeps it in the middle. One at full width leaves a tenth of the screen on
 * each side: its letters are the largest, and nearly every verse still fits on the screen.
 * Translations have no fixed shape, so they get all of the area that every TV shows.
 */
fun pageFit(
  view: PageView,
  isTranslation: Boolean,
  screenWidth: Int,
  safeHorizontal: Int,
  safeVertical: Int
): PageFit {
  return when {
    isTranslation -> PageFit(safeHorizontal, safeVertical)
    view == PageView.FULL_WIDTH -> PageFit(horizontal = screenWidth / 10, vertical = 0)
    else -> PageFit(horizontal = 0, vertical = 0)
  }
}
