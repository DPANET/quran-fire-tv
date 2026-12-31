package com.quran.labs.androidquran.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Letters are drawn here as # on small pages, and what's cut out of them is compared as such. */
class AyahCutTest {
  @Test
  fun `letters go with their own word, also where they reach over the place of another`() {
    val page = page(
      "................",
      "..###....#####..",
      "..#.#...#...#...",
      "..###.###.#.#...",
      "......#.........",
      "................"
    )
    val cut = cut(page, word(InkOwner.AYAH, 1, 0, 0, 6, 6), word(InkOwner.AYAH, 1, 1, 0, 6, 6), word(InkOwner.BEFORE, 1, 5, 0, 16, 6), word(InkOwner.BEFORE, 1, 6, 0, 15, 6))
    assertThat(cut?.ayah.drawn()).containsExactly("###", "#.#", "###").inOrder()
    assertThat(cut?.before.drawn()).containsExactly("...#####", "..#...#.", "###.#.#.", "#.......").inOrder()
    assertThat(cut?.ayah?.left).isEqualTo(2)
    assertThat(cut?.ayah?.top).isEqualTo(1)
  }

  @Test
  fun `a sign with a place of its own stays with its verse, inside the place of a word of the line above`() {
    val page = page(
      "..########..",
      "..#......#..",
      "..#..##..#..",
      "..#......#..",
      "............",
      "..########..",
      "..########..",
      "............"
    )
    val above = arrayOf(word(InkOwner.HIDDEN, 1, 2, 0, 10, 4), word(InkOwner.HIDDEN, 1, 2, 0, 9, 4))
    val cut = cut(page, *above, word(InkOwner.AYAH, 2, 5, 2, 7, 3), word(InkOwner.AYAH, 2, 2, 5, 10, 7), word(InkOwner.AYAH, 2, 2, 5, 9, 7))
    assertThat(cut?.ayah.drawn())
      .containsExactly("...##...", "........", "........", "########", "########").inOrder()
    assertThat(cut?.before).isNull()
  }

  @Test
  fun `a sign as close to one line as to the other isn't guessed`() {
    val rows = arrayOf(
      "..########..",
      "..########..",
      "............",
      ".....##.....",
      "............",
      "..########..",
      "..########.."
    )
    fun words(gap: Int) = arrayOf(
      word(InkOwner.HIDDEN, 1, 2, 0, 10, 4), word(InkOwner.HIDDEN, 1, 2, 0, 9, 4),
      word(InkOwner.AYAH, 2, 2, 3, 10, 7 + gap), word(InkOwner.AYAH, 2, 2, 3, 9, 7 + gap)
    )
    assertThat(cut(page(*rows), *words(0))).isNull()
    // but a clear distance is no guess
    val far = rows.toList().toMutableList().apply { repeat(5) { add(5, "............") } }
    assertThat(cut(page(*far.toTypedArray()), *words(5))?.ayah.drawn()).containsExactly("########", "########").inOrder()
  }

  @Test
  fun `a sign that reaches a little into the place of the number beside it stays whole`() {
    val rows = listOf("......####......", "..###.#..#.####.", "..###.#..#.####.", "......####......", "................", "..#####.........")
    val space = List(6) { "................" }
    val page = page(*(rows + space + "..############.." + space).toTypedArray())
    val cut = cut(
      page, word(InkOwner.BEFORE, 1, 6, 0, 16, 12), word(InkOwner.BEFORE, 1, 11, 0, 16, 12),
      word(InkOwner.AYAH, 1, 0, 0, 4, 12), word(InkOwner.AYAH, 1, 4, 0, 6, 12),
      word(InkOwner.HIDDEN, 2, 0, 12, 16, 19), word(InkOwner.HIDDEN, 2, 0, 12, 15, 19)
    )
    assertThat(cut?.ayah.drawn()).containsExactly("###..", "###..", ".....", ".....", "#####").inOrder()
    assertThat(cut?.before.drawn()).containsExactly("####.....", "#..#.####", "#..#.####", "####.....").inOrder()
  }

  @Test
  fun `a letter that touches the frame of the number before it is taken off it`() {
    val page = page(
      "....................",
      "....###.............",
      "...#...########.....",
      "..#....#......#.....",
      ".#.....#..##..#.....",
      ".#.....#..##..#.....",
      ".#.....#......#.....",
      ".#.....#......#.....",
      ".#.....########.....",
      "....................",
      ".##################.",
      "...................."
    )
    val cut = cut(
      page, word(InkOwner.BEFORE, 1, 6, 0, 16, 9), word(InkOwner.BEFORE, 1, 16, 0, 20, 9),
      word(InkOwner.AYAH, 1, 0, 0, 3, 9), word(InkOwner.AYAH, 1, 3, 0, 6, 9),
      word(InkOwner.HIDDEN, 2, 0, 10, 10, 12), word(InkOwner.HIDDEN, 2, 10, 10, 20, 12)
    )
    // the dot where they meet counts as the frame's, as its sides can differ by one
    assertThat(cut?.ayah.drawn()).containsExactly("...##", "..#..", ".#...", "#....", "#....", "#....", "#....", "#....").inOrder()
    assertThat(cut?.before.drawn()).containsExactly(
      "#........", ".########", ".#......#", ".#..##..#", ".#..##..#", ".#......#", ".#......#", ".########"
    ).inOrder()
  }

  @Test
  fun `the first word of a verse is its own, also when the number before it has it in its place`() {
    val page = page(
      "....................",
      ".#####.....#######..",
      ".#...#.....#.....#..",
      ".#...#.....#######..",
      "....................",
      ".#################..",
      "...................."
    )
    val cut = cut(
      page, word(InkOwner.AYAH, 1, 0, 0, 4, 4), word(InkOwner.AYAH, 1, 4, 0, 8, 4), word(InkOwner.BEFORE, 1, 1, 0, 19, 4),
      word(InkOwner.BEFORE, 1, 19, 0, 20, 4), word(InkOwner.HIDDEN, 2, 0, 5, 10, 6), word(InkOwner.HIDDEN, 2, 10, 5, 20, 6)
    )
    assertThat(cut?.ayah.drawn()).containsExactly("#####", "#...#", "#...#").inOrder()
    assertThat(cut?.before.drawn()).containsExactly("#######", "#.....#", "#######").inOrder()
  }

  @Test
  fun `only places of whole lines aren't enough for a page`() {
    val page = page("####", "....", "####")
    assertThat(cut(page, word(InkOwner.HIDDEN, 1, 0, 0, 4, 1), word(InkOwner.AYAH, 2, 0, 2, 4, 3))).isNull()
  }

  @Test
  fun `a frame, a page without letters, or one that isn't see-through can't be used`() {
    val words = arrayOf(
      word(InkOwner.HIDDEN, 1, 1, 1, 7, 2), word(InkOwner.HIDDEN, 1, 1, 1, 6, 2),
      word(InkOwner.AYAH, 2, 1, 3, 7, 4), word(InkOwner.AYAH, 2, 1, 3, 6, 4)
    )
    assertThat(cut(page("########", "#.####.#", "#......#", "#.####.#", "########"), *words)).isNull()
    assertThat(cut(page("........", "........", "........", "........", "........"), *words)).isNull()
    assertThat(cut(page("########", "########", "########", "########", "########"), *words)).isNull()
  }

  @Test
  fun `one line can be cut with only the places of its verses`() {
    val page = page(
      "...........##...",
      ".###....####.##.",
      ".#.#..###..#.##."
    )
    val cut = cut(page, word(InkOwner.BEFORE, 0, 7, 0, 16, 3), word(InkOwner.AYAH, 0, 0, 0, 7, 3))
    assertThat(cut?.ayah.drawn()).containsExactly("###", "#.#").inOrder()
    assertThat(cut?.before.drawn()).containsExactly(".....##..", "..####.##", "###..#.##").inOrder()
  }

  private class Page(val pixels: IntArray, val width: Int, val height: Int)

  private fun page(vararg rows: String) =
    Page(rows.joinToString("").map { if (it == '#') INK else 0 }.toIntArray(), rows[0].length, rows.size)

  private fun word(owner: InkOwner, line: Int, left: Int, top: Int, right: Int, bottom: Int) =
    InkPlace(owner, line, left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

  private fun cut(page: Page, vararg words: InkPlace) = cutAyah(page.pixels, page.width, page.height, words.toList())

  private fun InkLayer?.drawn(): List<String> = this?.run {
    pixels.toList().chunked(width) { row -> row.joinToString("") { if (it == INK) "#" else "." } }
  }.orEmpty()

  private companion object {
    const val INK = 0xFF000000.toInt()
  }

  @Test
  fun `the number comes without the letters beside it, also when one touches its frame`() {
    listOf(false, true).forEach { isTouching ->
      val width = 180
      val pixels = IntArray(width * 70)
      fun draw(xs: IntRange, ys: IntRange) = ys.forEach { y -> xs.forEach { x -> pixels[y * width + x] = -1 } }
      for (y in 2..58) for (x in 60..116) if (y == 2 || y == 58 || x == 60 || x == 116) draw(x..x, y..y)
      draw(87..89, 25..35)
      draw((if (isTouching) 117 else 125)..165, 15..20)
      val number = checkNotNull(numberOf(InkLayer(5, 7, width, 70, pixels), 65f, 9f, 122f, 66f))
      assertThat(number.width).isAtMost(58)
      assertThat(listOf(number.left, number.top, number.height)).containsExactly(65, 9, 57).inOrder()
      assertThat(number.pixels[28 * number.width + 28]).isEqualTo(-1)
    }
  }

  @Test
  fun `letters without a frame aren't a number`() {
    val pixels = IntArray(60 * 24) { if (it / 60 in 9..11) -1 else 0 }
    assertThat(numberOf(InkLayer(0, 0, 60, 24, pixels), 20f, 2f, 40f, 21f)).isNull()
  }
}
