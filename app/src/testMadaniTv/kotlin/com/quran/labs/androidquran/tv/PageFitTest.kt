package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageFitTest {
  @Test
  fun `two pages meet in the middle, as wide as their height allows`() {
    // on every size of TV: 720p, 1080p and 4K
    listOf(1280 to 720, 1920 to 1080, 3840 to 2160).forEach { (width, height) ->
      val fit = fit(width, height, isDualPages = true)
      val pageWidth = (width - 2 * fit.horizontal) / 2
      assertThat(fit.vertical).isEqualTo(0)
      assertThat(pageWidth.toFloat() / height).isWithin(0.005f).of(0.92f / 1.6f)
    }
  }

  @Test
  fun `one large page has text about twice the size, and keeps to the middle`() {
    val two = fit(1920, 1080, isDualPages = true)
    val one = fit(1920, 1080, isDualPages = false)
    val twoTextWidth = (1920 - 2 * two.horizontal) / 2
    assertThat((1920 - 2 * one.horizontal) / twoTextWidth.toFloat()).isGreaterThan(1.9f)
    assertThat(one.horizontal).isAtLeast(SAFE_HORIZONTAL)
  }

  @Test
  fun `translations fill the area that every tv shows`() {
    assertThat(pageFit(1920, 1080, true, isTranslation = true, false, SAFE_HORIZONTAL, SAFE_VERTICAL))
      .isEqualTo(PageFit(SAFE_HORIZONTAL, SAFE_VERTICAL))
  }

  @Test
  fun `a screen that isn't wide is never overfilled`() {
    assertThat(fit(1080, 1920, isDualPages = true).horizontal).isEqualTo(0)
  }

  private fun fit(width: Int, height: Int, isDualPages: Boolean) =
    pageFit(width, height, isDualPages, false, false, SAFE_HORIZONTAL, SAFE_VERTICAL)

  private companion object {
    const val SAFE_HORIZONTAL = 96
    const val SAFE_VERTICAL = 54
  }
}
