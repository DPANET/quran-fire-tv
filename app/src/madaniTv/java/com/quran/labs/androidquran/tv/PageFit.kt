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
 * tablet, a whole one keeps it in the middle, and one at full width reaches both edges and scrolls.
 * Translations have no fixed shape, so they get all of the area that every TV shows.
 */
fun pageFit(
  isTranslation: Boolean,
  safeHorizontal: Int,
  safeVertical: Int
): PageFit {
  return if (isTranslation) PageFit(safeHorizontal, safeVertical) else PageFit(horizontal = 0, vertical = 0)
}
