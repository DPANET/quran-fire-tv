package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageFitTest {
  @Test
  fun `two pages and a whole one get the whole screen`() {
    assertThat(fit(PageView.TWO_PAGES)).isEqualTo(PageFit(0, 0))
    assertThat(fit(PageView.WHOLE_PAGE)).isEqualTo(PageFit(0, 0))
  }

  @Test
  fun `one page at full width has a tenth of the screen on each side`() {
    assertThat(fit(PageView.FULL_WIDTH)).isEqualTo(PageFit(192, 0))
  }

  @Test
  fun `translations fill the area that every tv shows`() {
    PageView.entries.forEach { assertThat(fit(it, isTranslation = true)).isEqualTo(PageFit(96, 54)) }
  }

  @Test
  fun `one page moves over for a panel`() {
    assertThat(PageFit(0, 0).besidePanel(panelWidth = 960, margin = 36)).isEqualTo(PageFit(960, 0, right = 36))
  }

  private fun fit(view: PageView, isTranslation: Boolean = false) =
    pageFit(view, isTranslation, screenWidth = 1920, safeHorizontal = 96, safeVertical = 54)
}
