package com.quran.labs.androidquran.tv

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.util.QuranSettings
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Fire OS 7 is Android 9. */
@Config(sdk = [28])
class TvReaderFireOs7Test : TvReaderActivityTest()

/** Fire OS 8 is Android 11. */
@Config(sdk = [30])
class TvReaderFireOs8Test : TvReaderActivityTest()

/** Block 1 of the Fire TV test script, as far as it can run without a TV. */
@Config(application = TestApplication::class, qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
@RunWith(RobolectricTestRunner::class)
abstract class TvReaderActivityTest {
  @get:Rule val compose = createEmptyComposeRule()

  private val context = ApplicationProvider.getApplicationContext<TestApplication>()
  private lateinit var controller: ActivityController<TvReaderActivity>
  private val reader get() = controller.get()

  @Before
  fun setUp() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().clear().commit()
    TvDefaults.apply(prefs)
  }

  @After
  fun tearDown() {
    if (::controller.isInitialized) controller.close()
    QuranSettings.setInstance(null)
  }

  @Test
  fun `opens full screen with nothing over the page`() {
    open(page = 50)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    compose.onNodeWithTag("reader_controls").assertDoesNotExist()
  }

  @Test
  fun `left and right turn two pages at a time`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.currentPage).isEqualTo(53)
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    assertThat(reader.currentPage).isEqualTo(51)
  }

  @Test
  fun `one large page turns one at a time`() {
    PreferenceManager.getDefaultSharedPreferences(context).edit()
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, false).commit()
    open(page = 50)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.currentPage).isEqualTo(51)
  }

  @Test
  fun `the first and last pages are the ends`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    assertThat(reader.currentPage).isEqualTo(1)
    press(KeyEvent.KEYCODE_CHANNEL_DOWN)
    assertThat(reader.currentPage).isEqualTo(1)

    controller.close()
    open(page = 603)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.currentPage).isEqualTo(603)
  }

  @Test
  fun `down selects the first verse, then the next ones`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(1, 1))
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(1, 2))
  }

  @Test
  fun `up selects the last verse of both pages`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_UP)
    // page 2, on the left, ends with 2:5
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 5))
  }

  @Test
  fun `verses carry on across suras and pages`() {
    open(page = 1)
    repeat(8) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 1))
    assertThat(reader.currentPage).isEqualTo(1)
    repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 6))
    assertThat(reader.currentPage).isEqualTo(3)
    press(KeyEvent.KEYCODE_DPAD_UP)
    assertThat(reader.currentPage).isEqualTo(1)
  }

  @Test
  fun `turning the page moves the selection to its first verse`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 6))
  }

  @Test
  fun `channel buttons go to the next and previous sura`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_CHANNEL_UP)
    // suras 1 and 2 start on the same screen
    assertThat(reader.currentPage).isEqualTo(1)
    press(KeyEvent.KEYCODE_CHANNEL_UP)
    // sura 3 starts on page 50, which shares the screen with 49
    assertThat(reader.currentPage).isEqualTo(49)
    press(KeyEvent.KEYCODE_CHANNEL_DOWN)
    assertThat(reader.currentPage).isEqualTo(1)
  }

  @Test
  fun `select shows the controls with the first button focused, and back hides them`() {
    open(page = 50)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    compose.onNodeWithTag("reader_controls").assertExists()
    compose.onNodeWithTag("button_suras").assertIsFocused()
    val page = reader.currentPage

    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    compose.onNodeWithTag("button_bookmark").assertIsFocused()
    assertThat(reader.currentPage).isEqualTo(page)

    back()
    compose.onNodeWithTag("reader_controls").assertDoesNotExist()
    assertThat(reader.isFinishing).isFalse()
  }

  @Test
  fun `menu shows and hides the controls`() {
    open(page = 50)
    press(KeyEvent.KEYCODE_MENU)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    press(KeyEvent.KEYCODE_MENU)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
  }

  @Test
  fun `the controls hide by themselves, and then the arrows turn pages again`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(TvReaderActivity.HIDE_CONTROLS_MS + 500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.currentPage).isEqualTo(53)
  }

  @Test
  fun `pressing buttons keeps the controls up`() {
    open(page = 50)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    repeat(3) {
      waitFor(3_000)
      press(KeyEvent.KEYCODE_DPAD_RIGHT)
    }
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
  }

  @Test
  fun `select on a verse opens its menu, and back closes one thing at a time`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    compose.onNodeWithTag("verse_menu").assertExists()
    waitFor(TvReaderActivity.HIDE_CONTROLS_MS * 2)
    compose.onNodeWithTag("verse_menu").assertExists()

    back()
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(1, 1))
    back()
    assertThat(reader.selectedVerse).isNull()
    assertThat(reader.isFinishing).isFalse()
    back()
    assertThat(reader.isFinishing).isTrue()
  }

  @Test
  fun `holding select opens the controls without clicking a button`() {
    open(page = 50)
    val down = KeyEvent.KEYCODE_DPAD_CENTER
    reader.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, down, 0))
    settle()
    repeat(5) { reader.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, down, it + 1)) }
    reader.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, down, 0))
    settle()
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    assertThat(reader.isFinishing).isFalse()
  }

  @Test
  fun `the page and selection survive the screen being made again`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    val verse = reader.selectedVerse
    assertThat(verse).isNotNull()
    controller.recreate()
    settle()
    assertThat(reader.currentPage).isEqualTo(53)
    assertThat(reader.selectedVerse).isEqualTo(verse)
  }

  @Test
  fun `the selected verse is what the pages highlight, and it stays`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    waitFor(20_000)
    assertThat(reader.readingEventPresenter.ayahJumpFlow.value?.suraAyah).isEqualTo(SuraAyah(1, 1))
    back()
    assertThat(reader.readingEventPresenter.ayahJumpFlow.value).isNull()
  }

  @Test
  fun `the start of a sura is only highlighted for a moment`() {
    open(page = 1)
    press(KeyEvent.KEYCODE_CHANNEL_UP)
    assertThat(reader.readingEventPresenter.ayahJumpFlow.value?.suraAyah).isEqualTo(SuraAyah(2, 1))
    assertThat(reader.selectedVerse).isNull()
    waitFor(20_000)
    assertThat(reader.readingEventPresenter.ayahJumpFlow.value).isNull()
  }

  @Test
  fun `shared code that opens the phone reader gets this one`() {
    val phoneName = ComponentName(context, "com.quran.labs.androidquran.ui.PagerActivity")
    val info = context.packageManager.getActivityInfo(phoneName, 0)
    assertThat(info.targetActivity).isEqualTo(TvReaderActivity::class.java.name)
  }

  @Test
  fun `defaults suit a tv but keep earlier choices`() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    assertThat(prefs.getBoolean(Constants.PREF_DUAL_PAGE_ENABLED, false)).isTrue()
    assertThat(prefs.getBoolean(Constants.PREF_PREFER_STREAMING, false)).isTrue()
    prefs.edit().putBoolean(Constants.PREF_PREFER_STREAMING, false).commit()
    TvDefaults.apply(prefs)
    assertThat(prefs.getBoolean(Constants.PREF_PREFER_STREAMING, true)).isFalse()
  }

  private fun open(page: Int) {
    val intent = Intent(context, TvReaderActivity::class.java).putExtra("page", page)
    controller = Robolectric.buildActivity(TvReaderActivity::class.java, intent).setup()
    settle()
  }

  private fun press(key: Int) {
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    settle()
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    settle()
  }

  private fun back() {
    reader.onBackPressedDispatcher.onBackPressed()
    settle()
  }

  private fun waitFor(millis: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
    settle()
  }

  private fun settle() {
    shadowOf(Looper.getMainLooper()).idle()
    compose.waitForIdle()
  }
}
