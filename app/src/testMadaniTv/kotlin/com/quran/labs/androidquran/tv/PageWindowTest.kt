package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A verse that's longer than the screen: 1080 high, with 54 above and below that a TV can cut off. */
class PageWindowTest {
  @Test
  fun `a verse that fits stays where it is`() {
    val rows = rows(from = 0, count = 7)
    assertThat(window(0).fits(rows)).isTrue()
    assertThat(window(0).next(rows, 1)).isNull()
    assertThat(window(500).next(rows, -1)).isNull()
  }

  @Test
  fun `every line of a long one is read on the way down, and the last one read stays`() {
    for (from in 0..5) {
      val rows = rows(from, count = 15 - from)
      var scroll = window(0).startOf(rows)
      val read = mutableSetOf<VerseRow>()
      var presses = 0
      while (true) {
        val seen = rows.filter { it.top >= scroll && it.bottom <= scroll + HEIGHT }
        if (read.isNotEmpty()) assertThat(read.intersect(seen.toSet())).isNotEmpty()
        read += seen
        scroll = window(scroll).next(rows, 1) ?: break
        presses++
      }
      assertThat(read).containsExactlyElementsIn(rows)
      assertThat(presses).isAtMost(2)
      // and the same way back to its start
      while (true) scroll = window(scroll).next(rows, -1) ?: break
      assertThat(scroll).isEqualTo(window(0).startOf(rows))
    }
  }

  @Test
  fun `the ends of the page stop it`() {
    val rows = rows(from = 0, count = 15)
    assertThat(window(0).startOf(rows)).isEqualTo(0)
    assertThat(window(LONGEST).next(rows, 1)).isNull()
    assertThat(window(0).next(rows, -1)).isNull()
  }

  private fun rows(from: Int, count: Int) = (from until from + count).map { VerseRow(30f + it * 130, 30f + it * 130 + 120) }

  private fun window(scroll: Int) = PageWindow(scroll, HEIGHT, LONGEST, margin = 54)

  private companion object {
    const val HEIGHT = 1080
    const val LONGEST = 30 + 15 * 130 + 40 - HEIGHT
  }
}
