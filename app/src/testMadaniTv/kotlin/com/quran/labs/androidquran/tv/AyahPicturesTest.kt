package com.quran.labs.androidquran.tv

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.util.QuranFileUtils
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Finds verses in the files of both kinds of pages, with boxes in place of words. */
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AyahPicturesTest : TvReaderTestBase() {
  // region One picture for each line

  @Test
  fun `a line has the words before the verse, and its letters where the page has them`() {
    openLines()
    val found = load(SuraAyah(2, 284), isLineByLine = true)
    val picture = checkNotNull(found.picture)
    assertThat(found.page).isEqualTo(49)
    assertThat(found.lines.map { it.line }).containsExactly(3, 4).inOrder()
    // on line 3 it has the left half, and on line 4 the right half
    assertThat(picture.ayah.map { it.x to it.x + it.bitmap.width }).containsExactly(100 to 450, 650 to 1000).inOrder()
    assertThat(picture.before.map { it.x to it.x + it.bitmap.width }).containsExactly(650 to 1000)
    assertThat(picture.ayah[1].y - picture.ayah[0].y).isIn(115..125)
    assertThat(picture.numbers.map { it.ayah }).containsExactly(284)
    assertThat(picture.numbersBefore.map { it.ayah }).containsExactly(283)
    assertThat(picture.drawnNumber).isNull()
    assertThat(picture.isColored).isFalse()
  }

  @Test
  fun `a verse at the start of a line has the line above it before it, and the first of a sura has nothing`() {
    openLines()
    val picture = checkNotNull(load(SuraAyah(2, 283), isLineByLine = true).picture)
    assertThat(picture.before.single().y).isLessThan(picture.ayah.first().y)
    assertThat(checkNotNull(load(SuraAyah(3, 1), isLineByLine = true).picture).before).isEmpty()
  }

  @Test
  fun `a verse whose number is alone on its last line has it`() {
    openLines()
    val picture = checkNotNull(load(SuraAyah(3, 1), isLineByLine = true).picture)
    assertThat(picture.ayah).hasSize(1)
    assertThat(picture.numbers.single().y).isGreaterThan(picture.ayah.single().run { y + bitmap.height } + 0f)
    // and what comes after it has that line and the one above
    val next = checkNotNull(load(SuraAyah(3, 2), isLineByLine = true).picture)
    assertThat(next.before).hasSize(1)
    assertThat(next.numbersBefore.map { it.ayah }).containsExactly(1)
  }

  @Test
  fun `without one of its lines there's no picture, but still a place`() {
    openLines()
    File(File(reader.quranFileUtils.quranImagesDirectory(), "49"), "5.png").delete()
    val found = load(SuraAyah(2, 284), isLineByLine = true)
    assertThat(found.picture).isNull()
    assertThat(found.lines).hasSize(2)
    assertThat(load(SuraAyah(2, 1), isLineByLine = true).picture).isNull()
  }
  // endregion

  // region One picture for each page

  @Test
  fun `a page gives the words of a verse and those before it, in the size that is there`() {
    open(page = 49)
    listOf(reader.quranScreenInfo.widthParam, reader.quranScreenInfo.tabletWidthParam).distinct().forEach { width ->
      installPage(width)
      val found = load(SuraAyah(2, 284), isLineByLine = false)
      val picture = checkNotNull(found.picture)
      assertThat(found.lines.map { it.line }).containsExactly(1, 2).inOrder()
      assertThat(picture.ayah.single().run { listOf(x, y, bitmap.width, bitmap.height) }).containsExactly(50, 200, 900, 160).inOrder()
      assertThat(picture.before.single().run { listOf(x, y, bitmap.width) }).containsExactly(550, 200, 400).inOrder()
      // when it's hidden, this is where its number goes
      assertThat(picture.drawnNumber?.run { listOf(ayah, x.toInt(), y.toInt()) }).containsExactly(284, 100, 330).inOrder()
      assertThat(picture.isColored).isFalse()
      File(reader.quranFileUtils.getQuranImagesDirectory(width), PAGE_NAME).delete()
      reader.ayahPictures.clear()
    }
  }

  @Test
  fun `a verse that ends on the next page is text`() {
    open(page = 49)
    installPage(reader.quranScreenInfo.widthParam)
    SQLiteDatabase.openDatabase(positions(reader.quranScreenInfo.widthParam).path, null, SQLiteDatabase.OPEN_READWRITE).use {
      it.execSQL("insert into glyphs values(99, 50, 1, 2, 284, 1, 50, 950, 100, 160)")
    }
    assertThat(load(SuraAyah(2, 284), isLineByLine = false).picture).isNull()
    reader.ayahPictures.clear()
    assertThat(load(SuraAyah(2, 283), isLineByLine = false).picture).isNotNull()
  }

  @Test
  fun `the colours of a page stay`() {
    open(page = 49)
    installPage(reader.quranScreenInfo.widthParam, color = Color.RED)
    val picture = checkNotNull(load(SuraAyah(2, 284), isLineByLine = false).picture)
    assertThat(picture.isColored).isTrue()
    assertThat(picture.ayah.single().bitmap.getPixel(100, 5)).isEqualTo(Color.RED)
  }

  @Test
  fun `numbers that aren't in the picture come from their own list`() {
    open(page = 49)
    installPage(reader.quranScreenInfo.widthParam, hasNumbers = false)
    val picture = checkNotNull(load(SuraAyah(2, 284), isLineByLine = false).picture)
    assertThat(picture.drawnNumber).isNull()
    assertThat(picture.numbers.single().run { listOf(ayah, x.toInt(), y.toInt()) }).containsExactly(284, 100, 330).inOrder()
    assertThat(picture.numbersBefore.map { it.ayah }).containsExactly(283)
  }

  @Test
  fun `places of whole lines, or none, or of another size make it text`() {
    open(page = 49)
    val width = reader.quranScreenInfo.widthParam
    installPage(width, isByWord = false)
    val found = load(SuraAyah(2, 284), isLineByLine = false)
    assertThat(found.picture).isNull()
    assertThat(found.lines).hasSize(2)
    reader.ayahPictures.clear()
    installPage(width, pageWidth = 1900)
    assertThat(load(SuraAyah(2, 284), isLineByLine = false).picture).isNull()
    reader.ayahPictures.clear()
    positions(width).writeText("not a database")
    assertThat(load(SuraAyah(2, 284), isLineByLine = false).run { picture to lines }).isEqualTo(null to emptyList<AyahLine>())
    reader.ayahPictures.clear()
    positions(width).delete()
    assertThat(load(SuraAyah(2, 284), isLineByLine = false).picture).isNull()
  }

  @Test
  fun `it keeps the last ones until the files change`() {
    openLines()
    val verse = SuraAyah(2, 284)
    val first = load(verse, isLineByLine = true)
    load(SuraAyah(2, 283), isLineByLine = true)
    assertThat(load(verse, isLineByLine = true)).isSameInstanceAs(first)
    assertThat(load(verse, isLineByLine = true, version = 1)).isNotSameInstanceAs(first)
  }
  // endregion

  @Test
  fun `the letters and the map are on the screen, away from its edges`() = assertOnScreen()

  @Test
  @Config(qualifiers = "+ar-ldrtl")
  fun `also in Arabic`() = assertOnScreen()

  private fun assertOnScreen() {
    openLines()
    reader.memorize.open(SuraAyah(2, 284))
    waitUntil { reader.memorizeShown?.verse?.picture != null }
    waitFor(3_000)
    val screen = compose.onNodeWithTag("memorize_view").fetchSemanticsNode().boundsInRoot
    listOf("memorize_ayah", "memorize_map", "memorize_title").forEach {
      val bounds = compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot
      assertThat(bounds.left).isAtLeast(screen.width * 0.03f)
      assertThat(bounds.right).isAtMost(screen.width * 0.97f)
      assertThat(bounds.top).isAtLeast(screen.height * 0.05f)
      assertThat(bounds.bottom).isAtMost(screen.height * 0.95f)
    }
  }

  private fun load(verse: SuraAyah, isLineByLine: Boolean, version: Int = 0) =
    runBlocking { reader.ayahPictures.load(verse, isLineByLine, version) }

  private val paint = Paint().apply { isAntiAlias = false }

  /** Pages 49 and 50, with 2:283 from the start of line 2 to the middle of line 3, and so on. */
  private fun openLines() {
    open(page = 49)
    val positions = reader.quranFileUtils.ayahInfoFileDirectory()
    checkNotNull(positions.parentFile).mkdirs()
    // the app makes the file when it's first asked for a place
    load(SuraAyah(2, 284), isLineByLine = true)
    reader.ayahPictures.clear()
    // lines, from where to where in the 1080 of a line, and where its number is
    val verses = listOf(
      Triple(2 to 282, listOf(Triple(1, 100, 1000)), 1 to 70),
      Triple(2 to 283, listOf(Triple(2, 50, 1000), Triple(3, 600, 1000)), 3 to 570),
      Triple(2 to 284, listOf(Triple(3, 100, 500), Triple(4, 600, 1000)), 4 to 570),
      Triple(3 to 1, listOf(Triple(6, 100, 1000), Triple(7, 1020, 1060)), 7 to 1040),
      Triple(3 to 2, listOf(Triple(7, 100, 960)), 7 to 60)
    )
    SQLiteDatabase.openDatabase(positions.path, null, SQLiteDatabase.OPEN_READWRITE).use { rows ->
      rows.delete("ayah_highlights", null, null)
      rows.delete("ayah_markers", null, null)
      verses.forEach { (verse, parts, number) ->
        val id = verse.first * 1000 + verse.second
        parts.forEach { (line, left, right) ->
          rows.execSQL("insert into ayah_highlights values($id, ${47 + verse.first}, ${verse.first}, ${verse.second}, $line, ${left / 1080f}, ${right / 1080f})")
        }
        rows.execSQL("insert into ayah_markers values($id, ${47 + verse.first}, ${verse.first}, ${verse.second}, ${number.first}, 'x', ${number.second / 1080f}, 0.5)")
      }
    }
    for (line in 0 until 15) {
      val words = verses.flatMap { (_, parts, _) -> parts.filter { it.first == line && it.third - it.second > 60 } }
      val picture = Bitmap.createBitmap(1080, 174, Bitmap.Config.ARGB_8888)
      // the letters come close to the number, but not all the way
      words.forEach { (_, left, right) -> Canvas(picture).drawRect(left + 0f + if (left == 600) 50 else 0, 60f, right - if (right == 500) 50f else 0f, 120f, paint) }
      listOf("49", "50").forEach { page ->
        val directory = File(reader.quranFileUtils.quranImagesDirectory(), page).apply { mkdirs() }
        picture.save(File(directory, "${line + 1}.png"))
      }
    }
  }

  /** The same with a picture of the whole page, that has three lines and two verses. */
  private fun installPage(
    width: String, color: Int = Color.BLACK, isByWord: Boolean = true, hasNumbers: Boolean = true, pageWidth: Int = 1000
  ) {
    val words = listOf(
      listOf(1, 283, 50, 950, 100), listOf(1, 283, 50, 940, 100), listOf(2, 283, 700, 950, 200), listOf(2, 283, 550, 690, 200),
      listOf(2, 284, 200, 540, 200), listOf(2, 284, 60, 190, 200), listOf(3, 284, 200, 950, 300), listOf(3, 284, 50, 150, 300)
    )
    val picture = Bitmap.createBitmap(1000, 1600, Bitmap.Config.ARGB_8888)
    paint.color = color
    words.forEach { (_, _, left, right, top) -> Canvas(picture).drawRect(left + 0f, top + 0f, right + 0f, top + 60f, paint) }
    picture.save(File(reader.quranFileUtils.getQuranImagesDirectory(width).apply { mkdirs() }, PAGE_NAME))
    val file = positions(width).apply {
      parentFile?.mkdirs()
      delete()
    }
    SQLiteDatabase.openOrCreateDatabase(file, null).use { rows ->
      rows.execSQL(
        "create table glyphs(glyph_id int, page_number int, line_number int, sura_number int, ayah_number int, " +
          "position int, min_x int, max_x int, min_y int, max_y int)"
      )
      val places = if (isByWord) words else words.distinctBy { it[0] to it[1] }
      places.forEachIndexed { index, (line, ayah, left, right, top) ->
        val scale = pageWidth / 1000f
        rows.execSQL("insert into glyphs values($index, 49, $line, 2, $ayah, $index, ${left * scale}, ${right * scale}, $top, ${top + 60})")
      }
      if (!hasNumbers) {
        rows.execSQL("create table ayah_markers(page_number int, sura_number int, ayah_number int, x int, y int)")
        rows.execSQL("insert into ayah_markers values(49, 2, 283, 545, 230)")
        rows.execSQL("insert into ayah_markers values(49, 2, 284, 100, 330)")
      }
    }
  }

  private fun positions(width: String) =
    reader.quranFileUtils.let { File(it.quranAyahDatabaseDirectory, it.getAyaPositionFileName(width)) }

  private fun Bitmap.save(file: File) = file.outputStream().use { compress(Bitmap.CompressFormat.PNG, 100, it) }

  private companion object {
    val PAGE_NAME: String = QuranFileUtils.getPageFileName(49)
  }
}
