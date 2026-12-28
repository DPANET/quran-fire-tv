package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageFitTest {
  @Test
  fun `two pages fill the whole screen`() {
    // on every size of TV: 720p, 1080p and 4K
    listOf(1280, 1920, 3840).forEach { assertThat(fit(it, isDualPages = true)).isEqualTo(PageFit(0, 0)) }
  }

  @Test
  fun `one large page is about twice as wide as the text of two, and keeps to the middle`() {
    val one = fit(1920, isDualPages = false)
    // QuranPageCalculator makes the text of a page this wide
    val textWidth = 1080 * 0.92f / 1.6f
    assertThat((1920 - 2 * one.horizontal) / textWidth).isGreaterThan(1.9f)
    assertThat(one.right).isEqualTo(one.horizontal)
    assertThat(one.horizontal).isAtLeast(SAFE_HORIZONTAL)
  }

  @Test
  fun `translations fill the area that every tv shows`() {
    assertThat(pageFit(1920, isDualPages = true, isTranslation = true, SAFE_HORIZONTAL, SAFE_VERTICAL))
      .isEqualTo(PageFit(SAFE_HORIZONTAL, SAFE_VERTICAL))
  }

  private fun fit(width: Int, isDualPages: Boolean) =
    pageFit(width, isDualPages, isTranslation = false, SAFE_HORIZONTAL, SAFE_VERTICAL)

  private companion object {
    const val SAFE_HORIZONTAL = 96
    const val SAFE_VERTICAL = 54
  }
}
