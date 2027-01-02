package com.quran.labs.androidquran.tv

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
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
import kotlin.math.abs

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

  @Test
  fun `a light page is on one sheet of cream that is nowhere white, without the edges of a book`() {
    openPage()
    val screen = takePicture("sheet")
    val paper = (0 until 1920).filter { it !in 190..1730 || it in 190..240 || it in 1690..1730 }
    val between = placeOf(6).second + 15
    val colors = paper.map { screen.getPixel(it, between) }
    // never brighter than the memorize screen, and never gray
    colors.forEach {
      assertThat(Color.red(it)).isIn(215..0xF5)
      assertThat(Color.red(it) - Color.blue(it)).isIn(11..20)
    }
    // no line and no side bar where the page begins or ends
    paper.zipWithNext().filter { (a, b) -> b == a + 1 }.forEach { (a, b) ->
      assertWithMessage("$a").that(abs(Color.red(screen.getPixel(a, between)) - Color.red(screen.getPixel(b, between)))).isAtMost(3)
    }
    assertThat(Color.red(screen.getPixel(960, between))).isIn(0xF3..0xF5)
  }

  @Test
  fun `two light pages have a soft shade where they meet, and no line`() {
    openPage(PageView.TWO_PAGES)
    val screen = takePicture("two")
    val row = (0 until 1920).map { Color.red(screen.getPixel(it, 1075)) }
    assertThat(row.min()).isAtLeast(215)
    row.zipWithNext().forEachIndexed { x, (a, b) -> assertWithMessage("$x").that(abs(a - b)).isAtMost(3) }
    // brighter on both pages than between them
    assertThat(row[960]).isLessThan(row[480] - 15)
    assertThat(row[960]).isLessThan(row[1440] - 15)
  }

  @Test
  fun `the paper of pages that are made of lines turns into the sheet`() {
    openPage()
    val around = FrameLayout(reader).apply { background = LightSheet(isTwoPages = false) }
    val lines = View(reader).apply {
      background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFFF0EADF.toInt(), 0xFFFFFEFA.toInt(), 0xFFF0EADF.toInt()))
    }
    LightSheet.blend(lines)
    around.addView(lines)
    fun picture(isWithLines: Boolean): Bitmap {
      lines.visibility = if (isWithLines) View.VISIBLE else View.INVISIBLE
      around.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY))
      around.layout(0, 0, 640, 360)
      return Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).also { around.draw(Canvas(it)) }
    }
    val with = picture(true)
    val without = picture(false)
    for (x in 0 until 640) {
      listOf(Color::red, Color::green, Color::blue).forEach { channel ->
        assertWithMessage("$x").that(abs(channel(with.getPixel(x, 180)) - channel(without.getPixel(x, 180)))).isAtMost(1)
      }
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

  private fun openPage(view: PageView = PageView.FULL_WIDTH) {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().putString(Constants.PREF_PAGE_TYPE, "madani").commit()
    view.save(prefs)
    open(page = 49)
    installPage()
    // the pages were asked for before their pictures were there
    controller.close()
    open(page = 49)
    waitUntil { images().let { it.isNotEmpty() && it.first().drawable != null } }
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

  private fun images() =
    (reader.window.decorView as ViewGroup).descendants.filterIsInstance<HighlightingImageView>().toList()

  private fun image(): HighlightingImageView = scrollView().descendants.filterIsInstance<HighlightingImageView>().first()

  private fun scrollView(): ScrollView {
    val scrolls = (reader.window.decorView as ViewGroup).descendants.filterIsInstance<ScrollView>()
    // the pages beside this one are there too
    return scrolls.first { view -> IntArray(2).also(view::getLocationInWindow)[0].let { it in 0 until 1920 } }
  }

  private fun topOf(line: Int) = 60 + (line - 1) * 100

  private fun installPage() {
    val files = reader.quranFileUtils
    val picture = Bitmap.createBitmap(1000, 1620, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply { color = Color.BLACK }
    (1..15).forEach { Canvas(picture).drawRect(50f, topOf(it) + 0f, 950f, topOf(it) + 60f, paint) }
    listOf(reader.quranScreenInfo.widthParam, reader.quranScreenInfo.tabletWidthParam).distinct().forEach { width ->
      listOf(49, 50).forEach { page ->
        File(files.getQuranImagesDirectory(width).apply { mkdirs() }, QuranFileUtils.getPageFileName(page)).outputStream()
          .use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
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
