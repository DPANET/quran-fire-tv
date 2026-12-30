package com.quran.labs.androidquran.tv

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.content.IntentCompat
import androidx.preference.PreferenceManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.service.AudioService
import com.quran.labs.androidquran.service.QuranDownloadService
import com.quran.labs.androidquran.ui.TranslationManagerActivity
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.util.QuranUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.quran.mobile.common.ui.core.R as CoreR
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

@Config(sdk = [30])
class TvPanelsEnglishTest : TvReaderPanelsTest() {
  override val forward = KeyEvent.KEYCODE_DPAD_RIGHT
  override val backward = KeyEvent.KEYCODE_DPAD_LEFT
}

@Config(sdk = [30], qualifiers = "+ar-ldrtl")
class TvPanelsArabicTest : TvReaderPanelsTest() {
  override val forward = KeyEvent.KEYCODE_DPAD_LEFT
  override val backward = KeyEvent.KEYCODE_DPAD_RIGHT
}

/** What the bars look like and how the remote moves over them. Real fonts, so sizes are real too. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class TvReaderPanelsTest : TvReaderTestBase() {
  protected abstract val forward: Int
  protected abstract val backward: Int

  private val pager: View get() = reader.findViewById(R.id.quran_pager)

  // region Moving over the bars

  @Test
  fun `the arrows reach every button of the top bar and come back`() {
    openControls()
    TOP_BAR.forEachIndexed { index, tag ->
      if (index > 0) press(forward)
      assertFocused(tag)
    }
    // the end is the end
    press(forward)
    assertFocused(TOP_BAR.last())
    TOP_BAR.reversed().drop(1).forEach {
      press(backward)
      assertFocused(it)
    }
  }

  @Test
  fun `the top bar names only the button that has the focus, and nothing moves for it`() {
    openControls()
    waitFor(500)
    val places = TOP_BAR.map { bounds(it) }
    TOP_BAR.forEachIndexed { index, tag ->
      if (index > 0) press(forward)
      waitFor(500)
      val name = compose.onAllNodesWithTag("button_name", useUnmergedTree = true).fetchSemanticsNodes().single()
      assertThat(name.words).isEqualTo(
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
      )
      assertThat(name.boundsInRoot.center.x).isWithin(2f).of(bounds(tag).center.x)
      assertThat(name.boundsInRoot.top).isAtLeast(bounds(tag).bottom)
      // the bar goes on for 5dp below the space for its buttons
      assertThat(name.boundsInRoot.bottom)
        .isAtMost(bounds("reader_info").bottom + 5 * reader.resources.displayMetrics.density)
      assertThat(TOP_BAR.map { bounds(it) }).isEqualTo(places)
      assertFits()
    }
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    waitFor(500)
    compose.onNodeWithTag("button_name", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun `no text in the bars is cut off when the TV has larger text`() {
    listOf(1f, 1.15f, 1.3f, 2f).forEach { scale ->
      RuntimeEnvironment.setFontScale(scale)
      openControls()
      TOP_BAR.forEachIndexed { index, _ ->
        if (index > 0) press(forward)
        waitFor(500)
        assertNoTextIsCutAt(scale)
      }
      recite(PlaybackStatus.PLAYING)
      press(KeyEvent.KEYCODE_DPAD_DOWN)
      waitFor(500)
      assertNoTextIsCutAt(scale)
      setStatus(AudioStatus.Stopped)
      controller.close()

      open(page = 51)
      press(KeyEvent.KEYCODE_DPAD_DOWN)
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      waitFor(500)
      assertThat(reader.panel).isInstanceOf(ReaderPanel.VerseMenu::class.java)
      assertNoTextIsCutAt(scale)
      controller.close()
    }
  }

  private fun assertNoTextIsCutAt(scale: Float) {
    assertThat(textNodes()).isNotEmpty()
    textNodes().forEach { node ->
      val results = mutableListOf<TextLayoutResult>()
      node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
      assertWithMessage("${node.words} is cut off at $scale").that(results.single().didOverflowHeight).isFalse()
    }
  }

  @Test
  fun `down goes to play, and up goes back to the same button`() {
    openControls()
    press(forward)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    assertFocused(TAG_PLAY)
    press(KeyEvent.KEYCODE_DPAD_UP)
    assertFocused("button_bookmark")
  }

  @Test
  fun `the arrows reach every button of the player`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertFocused(TAG_PLAY)
    // players run left to right in Arabic too
    PLAYER.drop(PLAYER.indexOf(TAG_PLAY) + 1).forEach {
      press(KeyEvent.KEYCODE_DPAD_RIGHT)
      if (it != TAG_RECITER) assertFocused(it)
    }
    while (!isFocused("button_stop")) press(KeyEvent.KEYCODE_DPAD_LEFT)
    val towardsReciter = backward
    repeat(PLAYER.size) { press(towardsReciter) }
    assertFocused(TAG_RECITER)
  }

  @Test
  fun `something always has the focus while the bars are open`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    assertFocused("button_stop")

    // stopping takes the stop button away
    setStatus(AudioStatus.Stopped)
    waitFor(500)
    compose.onNodeWithTag("button_stop").assertDoesNotExist()
    assertFocused(TAG_PLAY)
  }

  @Test
  fun `a recitation that ends doesn't pull the focus out of the top bar`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    press(KeyEvent.KEYCODE_DPAD_UP)
    assertFocused("button_suras")
    setStatus(AudioStatus.Stopped)
    waitFor(500)
    assertFocused("button_suras")
  }

  @Test
  fun `the bars stay for ten seconds after the last button`() {
    openControls()
    waitFor(9_000)
    press(forward)
    waitFor(9_000)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    waitFor(1_500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
  }

  @Test
  fun `the bars open on the button that was pressed last`() {
    openControls()
    val bookmark = TOP_BAR.indexOf("button_bookmark")
    repeat(bookmark) { press(forward) }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    back()
    // only passing over a button doesn't count
    press(forward)
    back()
    reopenControls()
    assertFocused("button_bookmark")

    // and when they hid by themselves
    waitFor(TvReaderActivity.HIDE_CONTROLS_MS + 500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    reopenControls()
    assertFocused("button_bookmark")

    // the screen is made again to show one page or two
    controller.recreate()
    settle()
    reopenControls()
    assertFocused("button_bookmark")

    // a sura from the list starts afresh
    controller.close()
    openControls()
  }

  @Test
  fun `a recitation starts on play, and then the last button counts`() {
    openControls()
    press(forward)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    back()
    back()
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    assertFocused(TAG_PLAY)
    // gives up on the download, which would go on showing here
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    recite(PlaybackStatus.PLAYING)
    back()
    reopenControls()
    assertFocused(TAG_PLAY)

    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    assertFocused("button_next_verse")
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    back()
    reopenControls()
    assertFocused("button_next_verse")

    // that button isn't there without a recitation
    back()
    setStatus(AudioStatus.Stopped)
    waitFor(500)
    reopenControls()
    assertFocused(TAG_PLAY)
  }

  private fun reopenControls() {
    press(KeyEvent.KEYCODE_MENU)
    waitFor(500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
  }
  // endregion

  // region Fitting the screen

  @Test
  fun `everything fits where every tv shows it`() {
    openControls()
    assertFits()
    recite(PlaybackStatus.PAUSED, repeat = -1, speed = 0.75f)
    assertFits()
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    PLAYER.forEach {
      if (it != TAG_PLAY) press(KeyEvent.KEYCODE_DPAD_RIGHT)
      assertFits()
    }
  }

  @Test
  fun `the verse menu and the reciters fit`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertFocused("button_play_verse")
    assertFits()
    back()
    back()
    openReciters()
    assertFits()
  }

  @Test
  fun `the name of every sura fits`() {
    openControls()
    // the first sura on a page names it
    (1..114).map { reader.quranInfo.getPageNumberForSura(it) }.distinct().filter { it % 2 == 1 }.forEach {
      controller.newIntent(Intent().putExtra("page", it))
      settle()
      if (reader.panel != ReaderPanel.Controls) press(KeyEvent.KEYCODE_MENU)
      waitFor(400)
      assertTextFits()
    }
  }

  @Test
  fun `the page never moves or changes size`() {
    open(page = 51)
    val before = pageBounds()
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(pageBounds()).isEqualTo(before)
    waitFor(500)
    assertThat(pageBounds()).isEqualTo(before)
    back()
    waitFor(500)
    assertThat(pageBounds()).isEqualTo(before)
  }

  @Test
  fun `two pages fill the screen, and the ones beside them are off it`() {
    open(page = 51)
    waitFor(500)
    val bounds = pageBounds().filter { it.right > 0 && it.left < pager.width }
    assertThat(bounds).containsExactly(android.graphics.Rect(0, 0, 1920, 1080))
  }

  @Test
  fun `the bars and the tafsir line up with each other and the pages`() {
    openControls()
    waitFor(500)
    val top = bounds("reader_info")
    val width = pager.width.toFloat()
    assertThat(top.left).isWithin(1f).of(width - top.right)
    val player = bounds("reader_controls")
    assertThat(player.left).isWithin(1f).of(top.left)
    assertThat(player.right).isWithin(1f).of(top.right)
    controller.close()

    openTafsir(page = 49)
    val left = bounds("tafsir_panel")
    assertThat(left.left).isWithin(1f).of(top.left)
    assertThat(left.right).isLessThan(width / 2)
    controller.close()

    openTafsir(page = 47, key = KeyEvent.KEYCODE_DPAD_UP)
    val right = bounds("tafsir_panel")
    assertThat(right.right).isWithin(1f).of(top.right)
    assertThat(right.left).isGreaterThan(width / 2)
    assertThat(right.size).isEqualTo(left.size)
  }
  // endregion

  // region Animation

  @Test
  fun `the bars slide in and out`() {
    open(page = 51)
    waitFor(500)
    compose.mainClock.autoAdvance = false
    keyDownAndUp(KeyEvent.KEYCODE_DPAD_CENTER)
    advance(112)
    val topOnTheWay = top("reader_info")
    val bottomOnTheWay = top("reader_controls")
    advance(400)
    val topAtRest = top("reader_info")
    val bottomAtRest = top("reader_controls")
    assertThat(topOnTheWay).isLessThan(topAtRest)
    assertThat(bottomOnTheWay).isGreaterThan(bottomAtRest)

    reader.onBackPressedDispatcher.onBackPressed()
    advance(112)
    assertThat(top("reader_info")).isLessThan(topAtRest)
    advance(300)
    compose.onNodeWithTag("reader_info").assertDoesNotExist()
    compose.onNodeWithTag("reader_controls").assertDoesNotExist()
  }

  @Test
  fun `the arrows turn pages while the bars are still sliding away`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    compose.mainClock.autoAdvance = false
    reader.onBackPressedDispatcher.onBackPressed()
    advance(48)
    compose.onNodeWithTag("reader_controls").assertExists()
    keyDownAndUp(KeyEvent.KEYCODE_DPAD_LEFT)
    assertThat(reader.currentPage).isEqualTo(53)
  }

  @Test
  fun `bars that are called back while sliding away get the focus again`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    compose.mainClock.autoAdvance = false
    reader.onBackPressedDispatcher.onBackPressed()
    advance(80)
    keyDownAndUp(KeyEvent.KEYCODE_DPAD_CENTER)
    advance(500)
    assertFocused("button_suras")
    compose.mainClock.autoAdvance = true
    press(forward)
    assertFocused("button_search")
  }

  @Test
  fun `turning a page slides it`() {
    open(page = 51)
    val rest = pager.scrollX
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
    val steps = (1..60).map {
      shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
      // drawing a frame does this on a TV
      pager.computeScroll()
      pager.scrollX
    }
    val turned = pager.width - pager.paddingLeft
    val moved = steps.map { kotlin.math.abs(it - rest) }
    // a slow computer skips some of the steps, but a page that jumps has none
    assertThat(moved.filter { it in 1 until turned }).isNotEmpty()
    assertThat(moved).isInOrder()
    assertThat(moved.last()).isEqualTo(turned)
  }
  // endregion

  // region Recitation

  @Test
  fun `play recites from the selected verse`() {
    open(page = 51)
    // recites verse by verse, so there's no file of timings to download first
    reader.qariManager.setCurrentQari(2)
    // nor the places of the verses on the pages
    installPositions()
    settle()
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    val verse = reader.selectedVerse
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    waitUntil { nextServiceAction { it.action == AudioService.ACTION_PLAYBACK } != null }
    val request = IntentCompat.getParcelableExtra(
      lastService!!, AudioService.EXTRA_PLAY_INFO, AudioRequest::class.java
    )
    assertThat(request?.start).isEqualTo(verse)
    assertThat(request?.shouldStream).isTrue()
    // the recitation has its own mark
    assertThat(reader.selectedVerse).isNull()
  }

  @Test
  fun `what a recitation needs is downloaded without a question`() {
    open(page = 51)
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    waitUntil { nextServiceAction { it.component?.className == QuranDownloadService::class.java.name } != null }
    compose.onNodeWithTag("button_stop").assertExists()
    assertFocused(TAG_PLAY)
    // stopping gives up on it
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    waitFor(500)
    compose.onNodeWithTag("button_stop").assertDoesNotExist()
  }

  @Test
  fun `the play button pauses and carries on`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    assertThat(nextServiceAction { true }?.action).isEqualTo(AudioService.ACTION_PAUSE)
    recite(PlaybackStatus.PAUSED)
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    assertThat(nextServiceAction { true }?.action).isEqualTo(AudioService.ACTION_PLAYBACK)
    // it was already going, so nothing covers the page
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
  }

  @Test
  fun `forward and rewind move by a verse`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
    assertThat(nextServiceAction { true }?.action).isEqualTo(AudioService.ACTION_SKIP)
    press(KeyEvent.KEYCODE_MEDIA_REWIND)
    assertThat(nextServiceAction { true }?.action).isEqualTo(AudioService.ACTION_REWIND)
    assertThat(reader.currentPage).isEqualTo(51)
  }

  @Test
  fun `the page follows the recitation, but not away from a selected verse`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING, verse = SuraAyah(3, 40))
    assertThat(reader.currentPage).isEqualTo(55)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    recite(PlaybackStatus.PLAYING, verse = SuraAyah(3, 100))
    assertThat(reader.currentPage).isEqualTo(55)
  }

  @Test
  fun `repeat and speed go through the same choices as the phone`() {
    open(page = 51)
    recite(PlaybackStatus.PLAYING, repeat = 3, speed = 1.5f)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(sentSettings()?.repeatInfo).isEqualTo(-1)
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(sentSettings()?.playbackSpeed).isEqualTo(0.5f)
  }

  @Test
  fun `another reciter can be chosen, and back leaves the list`() {
    open(page = 51)
    openReciters()
    val before = reader.qariManager.currentQari().id
    assertFocused("reciter_$before")
    back()
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    assertFocused(TAG_RECITER)

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitForReciters()
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertThat(reader.qariManager.currentQari().id).isNotEqualTo(before)
    assertFocused(TAG_RECITER)
  }

  @Test
  fun `the reciters are in two groups, and the chosen one is remembered`() {
    open(page = 51)
    openReciters()
    // Minshawi, whose files for each ayah have a number of their own
    val id = reader.qariManager.currentQari().id
    assertThat(id).isEqualTo(0)
    val gapped = 2100
    assertThat(selectedReciters()).containsExactly("reciter_$id")
    assertFits()
    // one press from any name, and the names change with it
    press(backward)
    assertFocused("reciters_gapless")
    press(KeyEvent.KEYCODE_DPAD_UP)
    assertFocused("reciters_gapless")
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    waitFor(500)
    assertFocused("reciters_gapped")
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    assertFocused("reciters_gapped")
    assertThat(isShown("reciter_$id")).isFalse()
    assertThat(reader.qariManager.currentQari().id).isEqualTo(id)
    assertFits()
    press(forward)
    assertThat(focusedTag()).startsWith("gapped_")
    pressUntil(KeyEvent.KEYCODE_DPAD_DOWN) { focusedTag() == "gapped_$gapped" }
    // and back to the same name
    press(backward)
    press(forward)
    assertFocused("gapped_$gapped")
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertThat(reader.qariManager.currentQari().id).isEqualTo(gapped)
    assertFocused(TAG_RECITER)

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitForReciters()
    assertFocused("gapped_$gapped")
    assertThat(selectedReciters()).containsExactly("gapped_$gapped")
    assertFits()
    press(backward)
    press(KeyEvent.KEYCODE_DPAD_UP)
    waitFor(500)
    press(forward)
    pressUntil(KeyEvent.KEYCODE_DPAD_DOWN) { focusedTag() == "reciter_$id" }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertThat(reader.qariManager.currentQari().id).isEqualTo(id)
  }

  private fun selectedReciters() = compose.onAllNodes(isSelected()).fetchSemanticsNodes().mapNotNull { it.tag }
    .filter { it.startsWith("reciter_") || it.startsWith("gapped_") }

  private fun focusedTag() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().firstNotNullOfOrNull { it.tag }

  private fun isShown(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

  private fun pressUntil(key: Int, isThere: () -> Boolean) {
    repeat(80) {
      if (isThere()) return
      press(key)
      waitFor(300)
    }
    throw AssertionError("never there, but at ${focusedTag()}")
  }
  // endregion

  @Test
  fun `translation opens the list of downloads when there is none yet`() {
    openControls()
    repeat(TOP_BAR.indexOf("button_translation")) { press(forward) }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(shadowOf(reader).nextStartedActivity.component?.className)
      .isEqualTo(TranslationManagerActivity::class.java.name)
    assertThat(reader.isTranslation).isFalse()
  }

  // region Page views

  @Test
  fun `the page view is chosen from a list, and stays on the same page`() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().putString(Constants.PREF_PAGE_TYPE, "madani").commit()
    openControls()
    listOf(PageView.WHOLE_PAGE, PageView.FULL_WIDTH, PageView.TWO_PAGES).fold(PageView.TWO_PAGES) { was, next ->
      openViews()
      // it opens on the one that's showing
      assertFocused("view_${was.name}")
      assertThat(VIEWS.filter { isSelected(it) }).containsExactly("view_${was.name}")
      assertThat(VIEWS.map { bounds(it).top }).isInStrictOrder()
      assertFits()
      val steps = next.ordinal - was.ordinal
      repeat(kotlin.math.abs(steps)) { press(if (steps > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP) }
      assertFocused("view_${next.name}")
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      waitFor(500)
      assertThat(PageView.from(prefs)).isEqualTo(next)
      assertThat(prefs.getBoolean(Constants.PREF_OVERLAY_PAGE_INFO, true)).isEqualTo(next == PageView.FULL_WIDTH)
      assertThat(reader.panel).isEqualTo(ReaderPanel.None)
      assertThat(reader.currentPage).isEqualTo(51)
      val width = if (next == PageView.FULL_WIDTH) pager.width * 4 / 5 else pager.width
      assertThat(pageBounds().map { it.width() }.distinct()).containsExactly(width)
      compose.onAllNodesWithTag("page_sura").assertCountEquals(if (next == PageView.WHOLE_PAGE) 1 else 0)
      next
    }
  }

  @Test
  fun `back and waiting close the page views without a change`() {
    openControls()
    openViews()
    repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    assertFocused(VIEWS.last())
    listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT).forEach(::press)
    assertFocused(VIEWS.last())
    back()
    waitFor(500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    compose.onNodeWithTag("view_list").assertDoesNotExist()
    assertFocused(TAG_VIEW)
    openViews()
    waitFor(TvReaderActivity.HIDE_CONTROLS_MS + 500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(PageView.from(PreferenceManager.getDefaultSharedPreferences(context))).isEqualTo(PageView.TWO_PAGES)
  }

  @Test
  fun `a whole page has its names beside it, for every sura`() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().putString(Constants.PREF_PAGE_TYPE, "madani").commit()
    PageView.WHOLE_PAGE.save(prefs)
    open(page = 1)
    val names = (1..114).associateWith { reader.quranDisplayData.getSuraName(reader, it, false) }
    val longest = names.entries.sortedByDescending { it.value.length }.take(3).map { it.key }
    longest.forEach { sura ->
      val page = reader.quranInfo.getPageNumberForSura(sura)
      showPage(page)
      waitFor(300)
      assertThat(texts()).contains(reader.quranDisplayData.getSuraNameFromPage(reader, page, true))
      assertThat(texts()).contains(number(page))
      assertTextFits()
      // the letters of the page are in the 310 dp in the middle
      val density = reader.resources.displayMetrics.density
      listOf("page_sura", "page_juz", "page_number").map(::bounds).forEach {
        assertThat(it.right <= 320 * density || it.left >= 640 * density).isTrue()
        assertThat(it.left >= 48 * density && it.right <= 912 * density).isTrue()
      }
    }
  }

  private fun openViews() {
    if (reader.panel != ReaderPanel.Controls) reopenControls()
    val before = listOf("button_suras", "button_search", "button_bookmark", "button_translation")
    while (!isFocused(TAG_VIEW)) press(if (before.any(::isFocused)) forward else backward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.PageViews)
  }
  // endregion

  // region Bookmarks and favorites

  @Test
  fun `the three bookmarks are kept apart, move with a message and can be removed again`() {
    openControls()
    forgetBookmarks()
    openBookmarks()
    assertThat(SLOTS.map { bounds(it).top }).isInStrictOrder()
    assertFocused("bookmark_TEAL")
    assertFits()
    choose("bookmark_TEAL")
    assertThat(places()).containsExactly(PageAt(51), null, null).inOrder()
    assertFocused("button_bookmark")
    assertThat(texts()).contains(reader.getString(R.string.tv_bookmark_placed, colour(CoreR.string.reading_bookmark_teal)))
    assertFits()

    // nothing happens to it by putting another one elsewhere
    showPage(293)
    openBookmarks()
    choose("bookmark_RED")
    assertThat(places()).containsExactly(PageAt(51), PageAt(293), null).inOrder()

    showPage(77)
    openBookmarks()
    choose("bookmark_TEAL")
    assertThat(places()).containsExactly(PageAt(77), PageAt(293), null).inOrder()
    val was = reader.getString(R.string.tv_place_page, reader.quranDisplayData.getSuraName(reader, 3, false), number(51))
    assertThat(texts())
      .contains(reader.getString(R.string.tv_bookmark_moved, colour(CoreR.string.reading_bookmark_teal), was))
    assertFits()

    openBookmarks()
    assertThat(SLOTS.filter { isSelected(it) }).containsExactly("bookmark_TEAL")
    choose("bookmark_TEAL")
    assertThat(places()).containsExactly(null, PageAt(293), null).inOrder()
  }

  @Test
  fun `back and waiting close the bookmarks without a change`() {
    openControls()
    forgetBookmarks()
    openBookmarks()
    repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    assertFocused(SLOTS.last())
    repeat(3) { press(KeyEvent.KEYCODE_DPAD_UP) }
    listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT).forEach(::press)
    assertFocused(SLOTS.first())
    back()
    waitFor(500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.Controls)
    compose.onNodeWithTag("bookmark_list").assertDoesNotExist()
    assertFocused("button_bookmark")

    openBookmarks()
    waitFor(TvReaderActivity.HIDE_CONTROLS_MS + 500)
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(places()).containsExactly(null, null, null)
  }

  @Test
  fun `a bookmark on the second of two pages counts as here`() {
    openControls()
    forgetBookmarks()
    runBlocking { reader.readingBookmarkTracker.place(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(52)) }
    waitFor(200)
    openBookmarks()
    assertThat(SLOTS.filter { isSelected(it) }).containsExactly("bookmark_ORANGE")
  }

  @Test
  fun `an ayah gets a bookmark, with the list over the other page`() {
    open(page = 49)
    forgetBookmarks()
    // the first is on the right page, and the last on the left one
    listOf(KeyEvent.KEYCODE_DPAD_DOWN to true, KeyEvent.KEYCODE_DPAD_UP to false).forEach { (key, isOnRight) ->
      press(key)
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      // the second time it opens on the button that was used last
      if (isOnRight) repeat(2) { press(forward) }
      assertFocused("button_bookmark_verse")
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      waitFor(500)
      assertFits()
      if (isOnRight) {
        assertThat(bounds("bookmark_list").right).isLessThan(pager.width / 2f)
      } else {
        assertThat(bounds("bookmark_list").left).isGreaterThan(pager.width / 2f)
      }
      assertThat(bounds("bookmark_list").overlaps(bounds("verse_menu"))).isFalse()
      back()
      waitFor(500)
      assertThat(reader.panel).isInstanceOf(ReaderPanel.VerseMenu::class.java)
      assertFocused("button_bookmark_verse")
      if (isOnRight) {
        back()
        back()
      }
    }

    val verse = checkNotNull(reader.selectedVerse)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    choose("bookmark_ORANGE")
    assertThat(places()).containsExactly(null, null, verse).inOrder()
    assertFocused("button_bookmark_verse")
    waitUntil { isSelected("button_bookmark_verse") }
    assertFits()
  }

  @Test
  fun `favorites have no limit, and select again removes one`() {
    open(page = 49)
    forgetBookmarks()
    val verses = List(4) { index ->
      press(KeyEvent.KEYCODE_DPAD_DOWN)
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      waitFor(500)
      // the menu opens on the button that was used last
      if (index == 0) repeat(3) { press(forward) }
      assertFocused("button_favorite")
      assertThat(isSelected("button_favorite")).isFalse()
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      waitUntil { isSelected("button_favorite") }
      waitFor(500)
      assertThat(texts()).contains(reader.getString(R.string.tv_favorite_added))
      assertFocused("button_favorite")
      assertFits()
      back()
      checkNotNull(reader.selectedVerse)
    }
    assertThat(verses.distinct()).hasSize(4)
    assertThat(favorites()).containsExactlyElementsIn(verses)

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { !isSelected("button_favorite") }
    assertThat(favorites()).containsExactlyElementsIn(verses.dropLast(1))
    // these are two different things
    assertThat(places()).containsExactly(null, null, null)
  }

  @Test
  fun `the longest places fit in the list of bookmarks`() {
    openControls()
    val names = (1..114).associateWith { reader.quranDisplayData.getSuraName(reader, it, false) }
    val longest = names.entries.sortedByDescending { it.value.length }.take(3).map { it.key }
    runBlocking {
      ReadingBookmarkType.entries.zip(longest).forEach { (slot, sura) ->
        reader.readingBookmarkTracker.place(slot, ReadingBookmarkTarget.Page(reader.quranInfo.getPageNumberForSura(sura)))
      }
    }
    waitFor(200)
    openBookmarks()
    assertFits()
    choose("bookmark_RED")
    assertFits()
  }

  /** The database outlives the simulator that a test runs in. */
  private fun forgetBookmarks() {
    runBlocking {
      reader.readingBookmarkTracker.delete(ReadingBookmarkType.entries.toSet())
      reader.readingBookmarkTracker.reset()
      reader.bookmarksDao.removeBookmarks(reader.bookmarksDao.bookmarks())
    }
    waitFor(200)
  }

  private data class PageAt(val page: Int)

  private fun openBookmarks() {
    if (reader.panel != ReaderPanel.Controls) reopenControls()
    while (!isFocused("button_bookmark")) press(if (isFocused("button_suras") || isFocused("button_search")) forward else backward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertThat(reader.panel).isInstanceOf(ReaderPanel.Bookmarks::class.java)
  }

  private fun choose(tag: String) {
    repeat(2) { press(KeyEvent.KEYCODE_DPAD_UP) }
    repeat(SLOTS.indexOf(tag)) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    assertFocused(tag)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
  }

  private fun showPage(page: Int) {
    controller.newIntent(Intent().putExtra("page", page))
    settle()
  }

  /** In the order of the list. */
  private fun places() = runBlocking { reader.readingBookmarkTracker.current() }.all.map {
    when (it) {
      is PageReadingBookmark -> PageAt(it.page)
      is AyahReadingBookmark -> it.asSuraAyah()
      is EmptyReadingBookmark -> null
    }
  }

  private fun favorites() = runBlocking { reader.bookmarksDao.collectionsWithBookmarksFlow().first() }
    .single { it.readingCollection.isDefault }.bookmarks.map { SuraAyah(it.sura, it.ayah) }

  private fun colour(name: Int) = reader.getString(name)
  private fun number(value: Int) = QuranUtils.getLocalizedNumber(value)
  private fun isSelected(tag: String) =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
  // endregion

  // region The bar and the tafsir of one verse

  @Test
  fun `the verse menu is as wide and as high as the top bar`() {
    openControls()
    val top = bounds("reader_info")
    back()
    waitFor(500)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    val menu = bounds("verse_menu")
    assertThat(menu.left).isEqualTo(top.left)
    assertThat(menu.size).isEqualTo(top.size)
    assertThat(shownName()).isEqualTo(reader.getString(R.string.tv_play_from_verse))
    listOf(
      "button_tafsir" to R.string.tv_verse_tafsir, "button_bookmark_verse" to R.string.tv_bookmark,
      "button_favorite" to R.string.tv_favorite, "button_memorize" to R.string.tv_memorize
    ).forEach { (tag, name) ->
      press(forward)
      waitFor(500)
      assertFocused(tag)
      // only that one says its name
      assertThat(shownName()).isEqualTo(reader.getString(name))
    }
  }

  @Test
  fun `the longest names fit in the verse menu and over the tafsir`() {
    openTafsir(page = 49)
    for (sura in listOf(3, 37, 63, 70, 83)) {
      controller.newIntent(Intent().putExtra("page", reader.quranInfo.getPageNumberForSura(sura)))
      settle()
      back()
      press(KeyEvent.KEYCODE_DPAD_UP)
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      assertFits()
      assertFocused("button_tafsir")
      press(KeyEvent.KEYCODE_DPAD_CENTER)
      assertThat(reader.panel).isInstanceOf(ReaderPanel.Tafsir::class.java)
      assertFits()
    }
  }

  @Test
  fun `tafsir opens over the page that the verse isn't on`() {
    openTafsir(page = 49)
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 283))
    assertFits()
    assertThat(bounds("tafsir_panel").right).isLessThan(pager.width / 2f)
    assertThat(texts()).contains("Tafsir of 283.")

    controller.close()
    openTafsir(page = 47, key = KeyEvent.KEYCODE_DPAD_UP)
    assertThat(reader.quranInfo.getPageFromSuraAyah(2, reader.selectedVerse!!.ayah)).isEqualTo(48)
    assertThat(bounds("tafsir_panel").left).isGreaterThan(pager.width / 2f)
  }

  @Test
  fun `left and right change the verse, and back returns to it on the page`() {
    openTafsir(page = 49)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    waitUntil { "Tafsir of 285." in texts() }
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    waitUntil { "Tafsir of 284." in texts() }
    assertThat(reader.currentPage).isEqualTo(49)
    back()
    waitFor(500)
    compose.onNodeWithTag("tafsir_panel").assertDoesNotExist()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 284))
  }

  @Test
  fun `up and down scroll a long tafsir to its end, and each verse starts at the top`() {
    openTafsir(page = 49, words = 900)
    val range = { compose.onNodeWithTag("tafsir_text").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange] }
    val end = range().maxValue()
    assertThat(end).isGreaterThan(0f)
    val stops = mutableListOf(0f)
    repeat(60) {
      press(KeyEvent.KEYCODE_DPAD_DOWN)
      waitFor(400)
      stops += range().value()
    }
    assertThat(stops.last()).isEqualTo(end)
    // nothing is skipped
    val height = bounds("tafsir_text").height
    stops.zipWithNext().forEach { (one, next) -> assertThat(next - one).isLessThan(height) }
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 283))
    press(KeyEvent.KEYCODE_DPAD_UP)
    waitFor(400)
    assertThat(range().value()).isLessThan(end)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    waitUntil { "Tafsir of 284." in texts() }
    assertThat(range().value()).isEqualTo(0f)
  }

  @Test
  fun `the tafsir follows the recitation until another verse is chosen`() {
    openTafsir(page = 49)
    reader.qariManager.setCurrentQari(2)
    settle()
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    waitUntil { nextServiceAction { it.action == AudioService.ACTION_PLAYBACK } != null }
    val request = IntentCompat.getParcelableExtra(
      lastService!!, AudioService.EXTRA_PLAY_INFO, AudioRequest::class.java
    )
    assertThat(request?.start).isEqualTo(SuraAyah(2, 283))
    recite(PlaybackStatus.PLAYING, verse = SuraAyah(2, 285))
    waitUntil { "Tafsir of 285." in texts() }
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    waitUntil { "Tafsir of 284." in texts() }
    recite(PlaybackStatus.PLAYING, verse = SuraAyah(2, 286))
    assertThat(texts()).contains("Tafsir of 284.")
  }

  @Test
  fun `several tafsirs show with their names`() {
    openTafsir(page = 49, names = arrayOf("Tafsir", "Meaning"))
    assertThat(texts()).contains("Tafsir of 283.")
    assertThat(texts()).contains("Meaning of 283.")
    assertThat(texts().lines()).containsAtLeast("Tafsir", "Meaning")
  }

  @Test
  fun `one page moves over so that the tafsir doesn't cover it`() {
    PreferenceManager.getDefaultSharedPreferences(context).edit()
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, false)
      .putString(Constants.PREF_PAGE_TYPE, "madani").commit()
    openTafsir(page = 49)
    waitFor(500)
    assertFits()
    val panel = bounds("tafsir_panel")
    assertThat(pageBounds().single { it.left in 1 until pager.width }.left.toFloat()).isAtLeast(panel.right)
    back()
    waitFor(500)
    assertThat(pager.paddingLeft).isEqualTo(pager.paddingRight)
  }

  @Test
  fun `tafsir opens the list of downloads when there is none yet`() {
    open(page = 49)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(shadowOf(reader).nextStartedActivity.component?.className)
      .isEqualTo(TranslationManagerActivity::class.java.name)
    // coming back with one shows it
    controller.pause()
    install("Tafsir")
    controller.resume()
    waitUntil { "Tafsir of 283." in texts() }
    // and Select goes back to the list
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(shadowOf(reader).nextStartedActivity.component?.className)
      .isEqualTo(TranslationManagerActivity::class.java.name)
  }
  // endregion

  // region Helpers

  private fun openTafsir(
    page: Int,
    key: Int = KeyEvent.KEYCODE_DPAD_DOWN,
    words: Int = 12,
    names: Array<String> = arrayOf("Tafsir")
  ) {
    open(page)
    install(*names, words = words)
    press(key)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    press(forward)
    assertFocused("button_tafsir")
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { "Tafsir of " in texts() }
    waitFor(500)
  }

  private fun shownName() = compose.onAllNodesWithTag("button_name", useUnmergedTree = true).fetchSemanticsNodes().single()
    .config[SemanticsProperties.Text].joinToString("") { it.text }

  private fun texts() = textNodes().joinToString("\n") { it.words.orEmpty() }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private var lastService: Intent? = null

  private fun openControls() {
    open(page = 51)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertFocused("button_suras")
  }

  private fun openReciters() {
    if (reader.panel != ReaderPanel.Controls) press(KeyEvent.KEYCODE_MENU)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(backward)
    assertFocused(TAG_RECITER)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitForReciters()
  }

  private fun waitForReciters() {
    waitUntil { compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().any { it.tag?.startsWith("reciter_") == true || it.tag?.startsWith("gapped_") == true ||
        it.tag?.startsWith("bookmark_") == true } }
    waitFor(500)
  }

  private fun recite(
    status: PlaybackStatus,
    verse: SuraAyah = SuraAyah(3, 12),
    repeat: Int = 0,
    speed: Float = 1f
  ) {
    val request = AudioRequest(
      SuraAyah(3, 10), SuraAyah(3, 200), QariItem.fromQari(reader, reader.qariManager.currentQari()),
      repeat, 0, false, speed, true, AudioPathInfo("", "", null, listOf("mp3"))
    )
    setStatus(AudioStatus.Playback(verse, request, status))
    waitFor(500)
  }

  private fun setStatus(status: AudioStatus) {
    reader.player.statusRepository.updateAyahPlayback(status)
    settle()
  }

  private fun nextServiceAction(matches: (Intent) -> Boolean): Intent? {
    val application = shadowOf(context)
    generateSequence { application.nextStartedService }.forEach { if (matches(it)) lastService = it }
    return lastService.takeIf { it != null && matches(it) }
  }

  private fun sentSettings(): AudioRequest? =
    nextServiceAction { it.action == AudioService.ACTION_UPDATE_SETTINGS }?.let {
      IntentCompat.getParcelableExtra(it, AudioService.EXTRA_PLAY_INFO, AudioRequest::class.java)
    }

  private fun advance(millis: Long) {
    repeat((millis / 16).toInt()) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
    }
  }

  private fun keyDownAndUp(key: Int) {
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
  }

  private fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y

  private fun assertFocused(tag: String) {
    val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.tag }
    assertThat(focused).containsExactly(tag)
  }

  private fun isFocused(tag: String) =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true

  private fun pageBounds() = pager.let { pager ->
    (0 until (pager as android.view.ViewGroup).childCount).map {
      val page = pager.getChildAt(it)
      android.graphics.Rect(page.left, page.top, page.right, page.bottom).apply { offset(-pager.scrollX, 0) }
    }
  }

  private fun assertFits() {
    waitFor(400)
    val density = reader.resources.displayMetrics.density
    // the page behind can be clicked with a mouse, but isn't one of the buttons
    val buttons = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
      .filter { it.tag?.startsWith("button_") == true || it.tag?.startsWith("reciter_") == true || it.tag?.startsWith("gapped_") == true ||
        it.tag?.startsWith("bookmark_") == true || it.tag?.startsWith("view_") == true }
    if (reader.panel !is ReaderPanel.Tafsir) assertThat(buttons).isNotEmpty()
    val texts = textNodes()
    // a row that has left a list can still be known, without a place
    (buttons + texts).filterNot { it.boundsInRoot.isEmpty }.forEach {
      val bounds = it.boundsInRoot
      assertWithMessage("${it.tag} ${it.words} at $bounds").that(
        bounds.left >= 48 * density && bounds.right <= (960 - 48) * density &&
          bounds.top >= 27 * density && bounds.bottom <= (540 - 27) * density
      ).isTrue()
    }
    buttons.forEachIndexed { index, one ->
      buttons.drop(index + 1).forEach { other ->
        assertWithMessage("${one.tag} and ${other.tag} overlap")
          .that(one.boundsInRoot.overlaps(other.boundsInRoot)).isFalse()
      }
    }
    assertTextFits()
  }

  private fun assertTextFits() {
    textNodes().forEach { node ->
      val results = mutableListOf<TextLayoutResult>()
      node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
      val result = results.single()
      assertWithMessage("${node.words} is cut off").that(result.isLineEllipsized(result.lineCount - 1)).isFalse()
      assertThat(result.layoutInput.style.fontSize.value).isAtLeast(14f)
    }
  }

  private fun textNodes() = compose.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true
  ).fetchSemanticsNodes().filter { !it.words.isNullOrEmpty() }

  private val SemanticsNode.tag get() = config.getOrNull(SemanticsProperties.TestTag)
  private val SemanticsNode.words get() = config.getOrNull(SemanticsProperties.Text)?.joinToString()

  private companion object {
    val SLOTS = listOf("bookmark_TEAL", "bookmark_RED", "bookmark_ORANGE")
    val VIEWS = PageView.entries.map { "view_${it.name}" }
    val TOP_BAR = listOf(
      "button_suras", "button_search", "button_bookmark", "button_translation",
      "button_view", "button_page_color", "button_settings"
    )
    val PLAYER = listOf(
      "button_stop", "button_previous_verse", TAG_PLAY, "button_next_verse", "button_repeat", "button_speed",
      TAG_LISTEN
    )
  }
  // endregion
}
