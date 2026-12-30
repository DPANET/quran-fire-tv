package com.quran.labs.androidquran.tv

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.view.descendants
import androidx.preference.PreferenceManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.labs.androidquran.view.HighlightingImageView
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** One page at full width, with bars in place of its 15 lines. 2:284 has eleven of them, which is more than fits. */
@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongVersePageTest : TvRecitationTestBase() {
  override val forward = KeyEvent.KEYCODE_DPAD_RIGHT

  @Test
  fun `a selected verse starts at the top, and down and up go through it`() {
    openPage()
    press(DOWN)
    scrolled()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 283))
    assertShows(1)
    press(DOWN)
    scrolled()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 284))
    assertStartsAt(LONG.first)
    val read = linesShown().toMutableSet()
    var presses = 0
    while (LONG.last !in read) {
      val last = linesShown().max()
      press(DOWN)
      scrolled()
      assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 284))
      // the line that the reading had come to is still there
      assertThat(linesShown()).contains(last)
      read += linesShown()
      presses++
    }
    assertThat(read).containsAtLeastElementsIn(LONG)
    assertThat(presses).isAtMost(2)
    press(DOWN)
    scrolled()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 285))
    assertShows(14)

    // and up again
    press(UP)
    scrolled()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 284))
    assertStartsAt(LONG.first)
    press(UP)
    scrolled()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 283))
  }

  @Test
  fun `a recited verse starts at the top, and down goes through it before it selects one`() {
    openPage()
    prepareReciter()
    installPage()
    recite(SuraAyah(2, 283))
    scrolled()
    setStatus(playback!!.copy(currentAyah = SuraAyah(2, 284)))
    scrolled()
    assertStartsAt(LONG.first)
    press(DOWN)
    scrolled()
    assertThat(reader.selectedVerse).isNull()
    assertShows(LONG.last)
    press(UP)
    scrolled()
    assertThat(reader.selectedVerse).isNull()
    assertStartsAt(LONG.first)
    // the next one that is recited is on the screen too
    setStatus(playback!!.copy(currentAyah = SuraAyah(2, 286)))
    scrolled()
    assertShows(15)
    setStatus(AudioStatus.Stopped)
  }

  @Test
  fun `the page has four fifths of the screen, in the middle`() {
    openPage()
    val page = scrollView().parent as ViewGroup
    val place = IntArray(2).also(page::getLocationInWindow)
    assertThat(place[0]).isEqualTo(192)
    // with the edges of the book, as on the phone
    assertThat(page.width).isEqualTo(1920 - 2 * 192)
  }

  @Test
  fun `the button switches to dark and back, and there the selected verse is brighter`() {
    openPage()
    val line = AyahBounds(1, 1, RectF(50f, topOf(1) - 20f, 950f, topOf(1) + 80f))
    image().setAyahData(AyahCoordinates(49, mapOf("2:283" to listOf(line)), null))
    image().highlightAyah(2, 283, -1, HighlightTypes.SELECTION)
    val seen = PageLook.entries.map { look ->
      assertThat(PageLook.from(reader.quranSettings.isNightMode)).isEqualTo(look)
      val screen = takePicture(look.name)
      val (top, bottom) = placeOf(1)
      val (otherTop, otherBottom) = placeOf(6)
      val colors = listOf(
        screen.getPixel(960, (top + bottom) / 2), screen.getPixel(960, (otherTop + otherBottom) / 2), screen.getPixel(960, otherBottom + 15)
      )
      reader.controlButtons().single { it.tag == "button_page_color" }.onClick()
      settle()
      colors
    }
    assertThat(PageLook.from(reader.quranSettings.isNightMode)).isEqualTo(PageLook.LIGHT)
    for ((look, colors) in PageLook.entries.zip(seen).drop(1)) {
      val (selected, text, background) = colors
      assertWithMessage(look.name).that(Color.luminance(selected)).isGreaterThan(Color.luminance(text))
      assertWithMessage(look.name).that(background).isEqualTo(look.background)
    }
  }

  /** Also keeps it as a file, to look at, if there's a folder for it. */
  private fun takePicture(name: String): Bitmap {
    val root = reader.window.decorView
    val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    root.draw(Canvas(picture))
    System.getenv("TV_PICTURES")?.let { folder ->
      File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    return picture
  }

  private fun openPage() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().putString(Constants.PREF_PAGE_TYPE, "madani").commit()
    PageView.FULL_WIDTH.save(prefs)
    open(page = 49)
    installPage()
    // the pages were asked for before their pictures were there
    controller.close()
    open(page = 49)
    waitUntil { image().drawable != null }
    waitFor(1_000)
  }

  private fun scrolled() {
    // where the lines are comes from a file
    repeat(10) {
      Thread.sleep(20)
      waitFor(100)
      // it moves a little with each picture of the screen
      scrollView().computeScroll()
    }
  }

  /** The file with the places can take longer on a slow computer. What's asserted afterwards is as strict. */
  private fun scrolledUntil(isThere: () -> Boolean) {
    var tries = 0
    while (!isThere() && tries++ < 25) scrolled()
  }

  private fun assertShows(line: Int) {
    scrolledUntil { line in linesShown() }
    assertThat(linesShown()).contains(line)
  }

  private fun assertStartsAt(line: Int) {
    scrolledUntil { placeOf(line).first in 40..60 }
    val top = placeOf(line).first
    assertWithMessage("the top of line $line").that(top).isIn(40..60)
  }

  private fun linesShown(): List<Int> = (1..15).filter { placeOf(it).let { (top, bottom) -> top >= 0 && bottom <= 1080 } }

  /** Where a line is on the screen. */
  private fun placeOf(line: Int): Pair<Int, Int> {
    val image = image()
    val points = floatArrayOf(0f, topOf(line).toFloat(), 0f, topOf(line) + 60f).also(image.imageMatrix::mapPoints)
    val place = IntArray(2).also(image::getLocationInWindow)
    return (place[1] + image.paddingTop + points[1]).toInt() to (place[1] + image.paddingTop + points[3]).toInt()
  }

  private fun image(): HighlightingImageView = scrollView().descendants.filterIsInstance<HighlightingImageView>().first()

  private fun scrollView(): ScrollView {
    val scrolls = (reader.window.decorView as ViewGroup).descendants.filterIsInstance<ScrollView>()
    // the pages beside this one are there too
    return scrolls.first { view -> IntArray(2).also(view::getLocationInWindow)[0].let { it in 0 until 1920 } }
  }

  private fun topOf(line: Int) = 60 + (line - 1) * 100

  private fun installPage() {
    val files = reader.quranFileUtils
    val name = QuranFileUtils.getPageFileName(49)
    val picture = Bitmap.createBitmap(1000, 1620, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply { color = Color.BLACK }
    (1..15).forEach { Canvas(picture).drawRect(50f, topOf(it) + 0f, 950f, topOf(it) + 60f, paint) }
    listOf(reader.quranScreenInfo.widthParam, reader.quranScreenInfo.tabletWidthParam).distinct().forEach { width ->
      File(files.getQuranImagesDirectory(width).apply { mkdirs() }, name).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
      val file = File(files.quranAyahDatabaseDirectory.apply { mkdirs() }, files.getAyaPositionFileName(width))
      file.delete()
      SQLiteDatabase.openOrCreateDatabase(file, null).use { rows ->
        rows.execSQL(
          "create table glyphs(glyph_id int, page_number int, line_number int, sura_number int, ayah_number int, " +
            "position int, min_x int, max_x int, min_y int, max_y int)"
        )
        (1..15).forEach { line ->
          val ayah = when {
            line < LONG.first -> 283
            line in LONG -> 284
            else -> 271 + line
          }
          rows.execSQL("insert into glyphs values($line, 49, $line, 2, $ayah, 1, 50, 950, ${topOf(line)}, ${topOf(line) + 60})")
        }
      }
    }
  }

  private companion object {
    const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
    const val UP = KeyEvent.KEYCODE_DPAD_UP
    val LONG = 3..13
  }
}
