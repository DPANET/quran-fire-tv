package com.quran.labs.androidquran.tv

/** Where the pages go on the screen, in pixels: this much space on each side and above and below. */
data class PageFit(val horizontal: Int, val vertical: Int, val right: Int = horizontal) {

  /** Makes room on the left for a panel that would otherwise cover most of the page. */
  fun besidePanel(panelWidth: Int, margin: Int) = PageFit(panelWidth, vertical, right = margin)
}

/**
 * Fits the pages to a wide screen.
 *
 * Two pages fill the screen, each with its text in the middle of its half, as on a tablet. One large
 * page has text about twice that size, and scrolls. Translations have no fixed shape, so they get
 * all of the area that every TV shows.
 */
fun pageFit(
  width: Int,
  isDualPages: Boolean,
  isTranslation: Boolean,
  safeHorizontal: Int,
  safeVertical: Int
): PageFit {
  if (isTranslation) return PageFit(safeHorizontal, safeVertical)
  if (isDualPages) return PageFit(horizontal = 0, vertical = 0)
  return PageFit(horizontal = width / 6, vertical = 0)
}
