package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageFitTest {
  @Test
  fun `the pages of the book get the whole screen`() {
    assertThat(pageFit(isTranslation = false, safeHorizontal = 96, safeVertical = 54)).isEqualTo(PageFit(0, 0))
  }

  @Test
  fun `translations fill the area that every tv shows`() {
    assertThat(pageFit(isTranslation = true, safeHorizontal = 96, safeVertical = 54)).isEqualTo(PageFit(96, 54))
  }

  @Test
  fun `one page moves over for a panel`() {
    assertThat(PageFit(0, 0).besidePanel(panelWidth = 960, margin = 36)).isEqualTo(PageFit(960, 0, right = 36))
  }
}
