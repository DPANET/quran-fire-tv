package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LongVerseTest {
  private val verse = LongVerse()

  @Test
  fun `a verse that fits needs no scrolling`() {
    assertThat(verse.linesToMove(verseLines = 6, linesOnScreen = 7, direction = 1)).isEqualTo(0)
    assertThat(verse.linesToMove(verseLines = 6, linesOnScreen = 7, direction = -1)).isEqualTo(0)
  }

  @Test
  fun `the longest verse is all shown, going down and back up`() {
    // 2:282 has a page of 15 lines to itself
    assertThat(verse.linesToMove(15, 7, 1)).isEqualTo(6)
    assertThat(verse.linesToMove(15, 7, 1)).isEqualTo(2)
    assertThat(verse.linesToMove(15, 7, 1)).isEqualTo(0)
    assertThat(verse.linesToMove(15, 7, -1)).isEqualTo(-6)
    assertThat(verse.linesToMove(15, 7, -1)).isEqualTo(-2)
    assertThat(verse.linesToMove(15, 7, -1)).isEqualTo(0)
  }

  @Test
  fun `the next verse starts from its top`() {
    verse.linesToMove(15, 7, 1)
    verse.reset()
    assertThat(verse.linesToMove(15, 7, -1)).isEqualTo(0)
    assertThat(verse.linesToMove(15, 7, 1)).isEqualTo(6)
  }
}
