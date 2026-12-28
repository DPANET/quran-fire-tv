package com.quran.labs.androidquran.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.core.view.descendants
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.ui.translation.TranslationAdapter
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

class TvTranslationPagesEnglishTest : TvTranslationPagesTest()

@Config(qualifiers = "+ar-ldrtl")
class TvTranslationPagesArabicTest : TvTranslationPagesTest()

/** Two translated pages: 2:84 to 2:88 on the right, and 2:89 to 2:93 on the left. */
abstract class TvTranslationPagesTest : TvReaderTestBase() {

  @Test
  fun `left goes to the left page before it turns them`() {
    openTranslation()
    press(DOWN)
    assertAt(84, page = 13)
    press(LEFT)
    assertAt(89, page = 13)
    press(LEFT)
    assertAt(94, page = 15)
    press(LEFT)
    assertAt(102, page = 15)
  }

  @Test
  fun `right goes back the same way`() {
    openTranslation()
    press(LEFT)
    press(LEFT)
    assertAt(94, page = 15)
    press(RIGHT)
    assertAt(89, page = 13)
    press(RIGHT)
    assertAt(84, page = 13)
    press(RIGHT)
    assertAt(77, page = 11)
  }

  @Test
  fun `the first press starts from the right page`() {
    openTranslation()
    press(LEFT)
    assertAt(89, page = 13)
  }

  @Test
  fun `going back to a page returns to the verse that was left there`() {
    openTranslation()
    repeat(3) { press(DOWN) }
    assertAt(86, page = 13)
    press(LEFT)
    press(DOWN)
    assertAt(90, page = 13)
    press(RIGHT)
    assertAt(86, page = 13)
    press(LEFT)
    assertAt(90, page = 13)
    // but not once the pages were turned
    press(LEFT)
    press(RIGHT)
    assertAt(89, page = 13)
  }

  @Test
  fun `up and down still go from one page to the other`() {
    openTranslation()
    press(LEFT)
    press(UP)
    assertAt(88, page = 13)
    press(DOWN)
    assertAt(89, page = 13)
  }

  @Test
  fun `holding turns both pages at a time`() {
    openTranslation()
    press(DOWN)
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, LEFT))
    (1..3).forEach { reader.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, LEFT, it)) }
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, LEFT))
    settle()
    assertThat(reader.currentPage).isEqualTo(19)
  }

  @Test
  fun `the other direction can be chosen in the settings`() {
    PreferenceManager.getDefaultSharedPreferences(context).edit()
      .putBoolean(TvDefaults.PREF_LEFT_IS_NEXT, false).commit()
    openTranslation()
    press(RIGHT)
    assertAt(89, page = 13)
    press(LEFT)
    assertAt(84, page = 13)
  }

  @Test
  fun `the ends of the book are the ends`() {
    openTranslation(page = 1)
    press(RIGHT)
    assertThat(reader.currentPage).isEqualTo(1)
    assertThat(reader.selectedVerse).isNull()
    controller.close()
    openTranslation(page = 603)
    press(LEFT)
    val last = reader.selectedVerse
    press(LEFT)
    assertThat(reader.currentPage).isEqualTo(603)
    assertThat(reader.selectedVerse).isEqualTo(last)
  }

  @Test
  fun `one page turns with one press`() {
    PreferenceManager.getDefaultSharedPreferences(context).edit()
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, false).commit()
    openTranslation()
    press(LEFT)
    assertThat(reader.currentPage).isEqualTo(14)
    press(LEFT)
    assertThat(reader.currentPage).isEqualTo(15)
  }

  @Test
  fun `quran pages turn with one press, after translations too`() {
    openTranslation()
    press(LEFT)
    back()
    back()
    assertThat(reader.isTranslation).isFalse()
    press(LEFT)
    assertThat(reader.currentPage).isEqualTo(15)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `only the page that the remote is on is marked`() {
    openTranslation()
    assertThat(markedPages()).isEmpty()
    press(DOWN)
    assertThat(markedPages()).containsExactly(13)
    press(LEFT)
    assertThat(markedPages()).containsExactly(14)
    press(LEFT)
    assertThat(markedPages()).containsExactly(15)
    back()
    assertThat(markedPages()).isEmpty()
  }

  @Test
  fun `select opens a tafsir that is with another verse, then the menu`() {
    openTranslation(links = mapOf(84 to 86))
    press(DOWN)
    val link = reader.getString(R.string.see_tafseer_of_verse, 86)
    assertThat(texts()).contains(link)

    press(SELECT)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertAt(84, page = 13)
    assertThat(texts()).doesNotContain(link)
    assertThat(texts().count { it.startsWith("Sample of 86.") }).isAtLeast(1)

    press(SELECT)
    assertThat(reader.panel).isInstanceOf(ReaderPanel.VerseMenu::class.java)
  }

  @Test
  fun `select shows all of a long tafsir, then the menu`() {
    openTranslation(words = 300)
    press(DOWN)
    assertThat(texts().single { it.startsWith("Sample of 84.") }).doesNotContain("end")
    press(SELECT)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(texts().single { it.startsWith("Sample of 84.") }).contains("end")
    press(SELECT)
    assertThat(reader.panel).isInstanceOf(ReaderPanel.VerseMenu::class.java)
  }

  @Test
  fun `a long tafsir with another verse opens at once`() {
    openTranslation(words = 300, links = mapOf(89 to 90))
    press(LEFT)
    press(SELECT)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(texts().count { it.startsWith("Sample of 90.") && it.endsWith("end") }).isAtLeast(1)
    press(SELECT)
    assertThat(reader.panel).isInstanceOf(ReaderPanel.VerseMenu::class.java)
  }

  private fun openTranslation(page: Int = 13, words: Int = 12, links: Map<Int, Int> = emptyMap()) {
    open(page)
    install("Sample", words = words, links = links)
    press(SELECT)
    compose.onNode(hasTestTag("button_translation"))
      .fetchSemanticsNode().config[SemanticsActions.OnClick].action?.invoke()
    back()
    assertThat(reader.isTranslation).isTrue()
    // the sample only has verses of the second sura
    if (page in 3..49) waitUntil { lists().any { it.adapter!!.itemCount > 0 } }
    waitFor(500)
  }

  private fun assertAt(ayah: Int, page: Int) {
    waitFor(500)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, ayah))
    assertThat(reader.currentPage).isEqualTo(page)
  }

  private fun lists() = (reader.window.decorView as ViewGroup).descendants.filterIsInstance<RecyclerView>()

  private fun texts() = lists().flatMap { it.descendants }.filterIsInstance<TextView>().map { it.text.toString() }.toList()

  /** The pages with a line along the top. */
  private fun markedPages(): List<Int> {
    waitUntil { lists().count { it.adapter!!.itemCount > 0 } >= 2 }
    waitFor(500)
    val mark = reader.getColor(R.color.tv_focus_on_light)
    return lists().filter { list ->
      val image = Bitmap.createBitmap(list.width, list.height, Bitmap.Config.ARGB_8888)
      list.draw(Canvas(image))
      image.getPixel(list.width / 2, 2) == mark
    }.map { list ->
      val verse = (list.adapter as TranslationAdapter).rowAt(0)!!.ayahInfo
      reader.quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    }.toList()
  }

  private companion object {
    const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
    const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
    const val UP = KeyEvent.KEYCODE_DPAD_UP
    const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
    const val SELECT = KeyEvent.KEYCODE_DPAD_CENTER
  }
}
