package com.quran.labs.androidquran.tv

import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.preference.PreferenceManager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.ref.WeakReference

@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvMemorizeEnglishTest : TvMemorizeTest() {
  override val forward = KeyEvent.KEYCODE_DPAD_RIGHT
}

@Config(sdk = [30], qualifiers = "+ar-ldrtl")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvMemorizeArabicTest : TvMemorizeTest() {
  override val forward = KeyEvent.KEYCODE_DPAD_LEFT
}

/** Memorizing with the remote: what the reciter reads, whose turn it is, and every button and option. */
abstract class TvMemorizeTest : TvRecitationTestBase() {
  private val memorize get() = reader.memorize
  private val request get() = checkNotNull(playback).audioRequest

  // region Opening and leaving

  @Test
  fun `the last button of the verse menu opens it, and the reciter reads the verse as often as chosen`() {
    open(page = 49)
    prepareReciter()
    press(DOWN)
    val verse = checkNotNull(reader.selectedVerse)
    press(OK)
    waitFor(500)
    repeat(4) { press(forward) }
    assertFocused(TAG_MEMORIZE)
    press(OK)
    serve()
    assertThat(memorize.isOpen).isTrue()
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    assertThat(listOf(request.start, request.end)).containsExactly(verse, verse)
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_listening_times, number(1), number(1)))
    verseEnds()
    waitFor(500)
    assertTurn(verse)
    memorize.change(memorize.options.copy(times = 3))
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    serve()
    for (time in 1..3) {
      assertThat(memorize.isTurn).isFalse()
      assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_listening_times, number(time), number(3)))
      verseEnds()
    }
    waitFor(500)
    assertTurn(verse)
    // the buttons only come when they're asked for
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    assertThat(playback).isNull()
  }

  @Test
  fun `back first hides the buttons, and then returns to the menu of the verse it's at`() {
    memorize(SuraAyah(2, 283))
    press(LEFT)
    serve()
    press(UP)
    back()
    assertThat(memorize.isOpen).isTrue()
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    back()
    serve()
    waitFor(1_000)
    assertThat(memorize.isOpen).isFalse()
    assertThat(playback).isNull()
    assertThat(reader.selectedVerse).isEqualTo(SuraAyah(2, 284))
    waitUntil { reader.panel is ReaderPanel.VerseMenu }
    // the same on their own turn
    memorize.open(SuraAyah(2, 284))
    serve()
    finishListening()
    showButtons()
    back()
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    back()
    assertThat(memorize.isOpen).isFalse()
  }

  @Test
  fun `the verse menu opens on the button that was used last`() {
    open(page = 49)
    prepareReciter()
    press(DOWN)
    press(OK)
    waitFor(500)
    repeat(4) { press(forward) }
    press(OK)
    serve()
    back()
    serve()
    waitUntil { reader.panel is ReaderPanel.VerseMenu }
    waitFor(500)
    assertFocused(TAG_MEMORIZE)
    back()
    press(DOWN)
    press(OK)
    waitFor(500)
    assertFocused(TAG_MEMORIZE)
  }

  @Test
  fun `it stays open when the screen is made again`() {
    memorize(SuraAyah(2, 284))
    controller.recreate()
    settle()
    assertThat(memorize.isOpen).isTrue()
    assertThat(memorize.shown).isEqualTo(SuraAyah(2, 284))
    assertThat(memorize.isTurn).isFalse()
    finishListening()
    controller.recreate()
    settle()
    assertTurn(SuraAyah(2, 284))
  }

  @Test
  fun `it waits while another app is on the screen`() {
    memorize(SuraAyah(2, 284))
    controller.pause().stop()
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    controller.start().resume()
    settle()
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_paused))
    press(OK)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
  }

  @Test
  fun `opening and closing it many times leaves nothing behind`() {
    open(page = 49)
    prepareReciter()
    val seen = mutableListOf<WeakReference<MemorizeShown>>()
    repeat(30) {
      memorize.open(SuraAyah(2, 283 + it % 4))
      serve()
      waitUntil { reader.memorizeShown != null }
      seen += WeakReference(reader.memorizeShown)
      memorize.close()
      serve()
      waitFor(1_000)
      assertThat(reader.memorizeShown).isNull()
      back()
      back()
    }
    waitUntil {
      System.gc()
      seen.count { it.get() != null } <= 1
    }
  }
  // endregion

  // region While the reciter reads

  @Test
  fun `left and right go through the verses as the pages turn, and stop at the ends of the sura`() {
    // without the text it would say that it's getting it
    installVerses(SuraAyah(2, 286) to "last", SuraAyah(3, 1) to "first")
    memorize(SuraAyah(2, 285))
    press(LEFT)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 286))
    press(LEFT)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 286))
    assertThat(textOf("memorize_title")).isNotNull()
    assertMessage(R.string.tv_last_ayah)
    press(RIGHT)
    press(RIGHT)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    memorize.close()
    serve()
    waitFor(1_000)
    memorize.open(SuraAyah(3, 1))
    serve()
    press(RIGHT)
    assertThat(memorize.verse).isEqualTo(SuraAyah(3, 1))
    assertMessage(R.string.tv_first_ayah)
  }

  @Test
  fun `the setting for the arrows turns them around here too`() {
    prefs().edit().putBoolean(TvDefaults.PREF_LEFT_IS_NEXT, false).commit()
    memorize(SuraAyah(2, 284))
    press(RIGHT)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 285))
    press(LEFT)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 284))
    finishListening()
    showButtons()
    BUTTONS.drop(1).forEach {
      press(LEFT)
      assertFocused(it)
    }
  }

  @Test
  fun `select pauses and carries on without any buttons`() {
    memorize(SuraAyah(2, 284))
    press(OK)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_paused))
    press(OK)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
  }

  @Test
  fun `up and down show the buttons, which go away by themselves`() {
    memorize(SuraAyah(2, 284))
    listOf(UP, DOWN, KeyEvent.KEYCODE_MENU).forEach {
      press(it)
      assertFocused(TAG_MEMORIZE_NEXT)
      waitFor(9_000)
      assertThat(memorize.panel).isEqualTo(MemorizePanel.BUTTONS)
      waitFor(1_500)
      assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    }
    press(DOWN)
    press(DOWN)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    // the options stay for as long as they're read
    press(DOWN)
    repeat(3) { press(RIGHT) }
    press(OK)
    waitFor(30_000)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.OPTIONS)
  }

  @Test
  fun `the media keys work, with and without buttons`() {
    memorize(SuraAyah(2, 284))
    press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_MEDIA_REWIND)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 284))
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    serve()
    assertTurn(SuraAyah(2, 284))
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    serve()
    assertThat(memorize.isTurn).isFalse()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    press(KeyEvent.KEYCODE_CHANNEL_UP)
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 284))
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    serve()
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    assertThat(memorize.isOpen).isFalse()
  }

  @Test
  fun `a recitation that doesn't start still gives them their turn`() {
    open(page = 49)
    prepareReciter()
    // a sura that this reciter doesn't have
    reader.qariManager.setCurrentQari(1022)
    val missing = MissingSuras.of(1022).first()
    settle()
    memorize.open(SuraAyah(missing, 2))
    settle()
    assertTurn(SuraAyah(missing, 2))
  }

  @Test
  fun `the timer is off meanwhile, and an ordinary recitation has no end afterwards`() {
    open(page = 49)
    prepareReciter()
    reader.player.timer.choose(TimerChoice.MINUTES_15)
    memorize.open(SuraAyah(2, 284))
    serve()
    assertThat(reader.player.timer.state.value.choice).isEqualTo(TimerChoice.OFF)
    waitFor(20 * 60_000L)
    assertThat(request.enforceBounds).isTrue()
    memorize.close()
    serve()
    waitFor(1_000)
    reader.player.play(SuraAyah(2, 284), false)
    serve()
    assertThat(request.enforceBounds).isFalse()
    assertThat(request.rangeRepeatInfo).isEqualTo(0)
    verseEnds()
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 285))
  }
  // endregion

  // region Their own turn

  @Test
  fun `nothing appears by itself, and the arrows and select work without the buttons`() {
    memorize(SuraAyah(2, 284))
    finishListening()
    waitFor(60_000)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    compose.onNodeWithTag("memorize_buttons").assertDoesNotExist()
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    serve()
    assertThat(memorize.isTurn).isFalse()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    finishListening()
    press(OK)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 285))
    finishListening()
    press(RIGHT)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    finishListening()
    // and the buttons go away again
    showButtons()
    waitFor(9_000)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.BUTTONS)
    waitFor(1_500)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    press(DOWN)
    press(DOWN)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
  }

  @Test
  fun `the buttons are in the same order in every language, and each one works`() {
    memorize(SuraAyah(2, 284))
    finishListening()
    showButtons()
    BUTTONS.forEachIndexed { index, tag ->
      if (index > 0) press(RIGHT)
      assertFocused(tag)
      assertFits()
    }
    press(OK)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 283))
    finishListening()
    // they open on the button that was used last
    showButtons(TAG_MEMORIZE_PREVIOUS)
    repeat(3) { press(LEFT) }
    press(OK)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 283))
    assertThat(memorize.isTurn).isFalse()
    finishListening()
    showButtons(TAG_MEMORIZE_AGAIN)
    press(LEFT)
    press(OK)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    assertThat(memorize.timesPlayed).isEqualTo(1)
  }

  @Test
  fun `the button for the text hides and shows it for the next verses too, and always says which`() {
    installVerses(SuraAyah(2, 284) to "first words", SuraAyah(2, 285) to "second words")
    memorize(SuraAyah(2, 284))
    waitUntil { textOf(TEXT)?.startsWith("first") == true }
    // it stays while the reciter reads
    showButtons()
    repeat(2) { press(RIGHT) }
    assertTextButton(R.string.tv_memorize_text_shown)
    press(OK)
    assertTextButton(R.string.tv_memorize_text_hidden)
    assertThat(textOf(TEXT)).startsWith("first words")
    finishListening()
    assertThat(textOf(TEXT)).isEqualTo(284.toVerseMark())
    // a look is only at this one, and the button doesn't change
    back()
    press(OK)
    assertThat(textOf(TEXT)).startsWith("first words")
    showButtons(TAG_MEMORIZE_TEXT)
    assertTextButton(R.string.tv_memorize_text_hidden)
    back()
    press(OK)
    serve()
    waitUntil { textOf(TEXT)?.startsWith("second") == true }
    finishListening()
    assertThat(textOf(TEXT)).isEqualTo(285.toVerseMark())
    // shown again, and it stays that way
    showButtons(TAG_MEMORIZE_TEXT)
    press(OK)
    assertTextButton(R.string.tv_memorize_text_shown)
    assertThat(textOf(TEXT)).startsWith("second words")
    back()
    press(RIGHT)
    serve()
    waitUntil { textOf(TEXT)?.startsWith("first") == true }
    finishListening()
    assertThat(textOf(TEXT)).startsWith("first words")
    assertThat(memorize.options.isTextHidden).isFalse()
  }

  private fun assertTextButton(value: Int) {
    assertFocused(TAG_MEMORIZE_TEXT)
    assertThat(textOf("listening_button_name")).isEqualTo(reader.getString(R.string.tv_memorize_text, reader.getString(value)))
    assertFits()
    // the shorter value is there while another button is selected
    press(LEFT)
    assertThat(textsOf("listening_button_value")).contains(reader.getString(value))
    assertFits()
    press(RIGHT)
  }

  private fun textsOf(tag: String) = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
    .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

  @Test
  fun `the last button is remembered in the next verse, on opening it again, and when the screen is made again`() {
    memorize(SuraAyah(2, 283))
    finishListening()
    showButtons()
    press(RIGHT)
    press(RIGHT)
    press(OK)
    back()
    press(LEFT)
    serve()
    showButtons(TAG_MEMORIZE_TEXT)
    memorize.close()
    serve()
    waitFor(1_000)
    memorize.open(SuraAyah(2, 285))
    serve()
    showButtons(TAG_MEMORIZE_TEXT)
    controller.recreate()
    settle()
    showButtons(TAG_MEMORIZE_TEXT)
  }

  @Test
  fun `after the last verse of a sura it starts again`() {
    memorize(SuraAyah(114, 6))
    finishListening()
    showButtons()
    assertThat(textOf("listening_button_name")).isEqualTo(reader.getString(R.string.tv_memorize_from_start))
    assertFits()
    press(OK)
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(114, 1))
  }
  // endregion

  // region Options

  @Test
  fun `every option changes, fits, and is remembered`() {
    memorize(SuraAyah(2, 284))
    finishListening()
    showButtons()
    openOptions()
    val values = OPTIONS.map { (tag, count) ->
      assertFocused(tag)
      val values = List(count) {
        val value = textOf("${tag}_value")
        assertFits()
        press(OK)
        assertFocused(tag)
        value
      }
      assertThat(values.distinct()).hasSize(count)
      // back at the first one, and then one further
      assertThat(textOf("${tag}_value")).isEqualTo(values.first())
      press(OK)
      press(DOWN)
      values[1]
    }
    // the list ends there
    assertFocused(OPTIONS.last().first)
    back()
    assertThat(memorize.panel).isEqualTo(MemorizePanel.BUTTONS)
    assertFocused(TAG_MEMORIZE_OPTIONS)

    controller.close()
    memorize(SuraAyah(2, 284))
    assertThat(memorize.options).isEqualTo(
      MemorizeOptions(MemorizeRange.LAST_TWO, times = 2, isWhite = true, isSlow = true)
    )
    finishListening()
    showButtons()
    openOptions()
    assertThat(OPTIONS.map { textOf("${it.first}_value") }).isEqualTo(values)
  }

  @Test
  fun `the reciter can read the last two verses, or all of them from the first`() {
    memorize(SuraAyah(2, 4), MemorizeOptions(MemorizeRange.LAST_TWO, times = 2))
    assertThat(recitedVerses()).containsExactly(3, 4, 3, 4).inOrder()
    assertTurn(SuraAyah(2, 4))
    // from where they began
    memorize.change(MemorizeOptions(MemorizeRange.FROM_START, times = 1))
    press(LEFT)
    serve()
    assertThat(recitedVerses()).containsExactly(4, 5).inOrder()
    assertTurn(SuraAyah(2, 5))
    // the first one has none before it
    memorize.close()
    serve()
    waitFor(1_000)
    memorize.change(MemorizeOptions(MemorizeRange.LAST_TWO, times = 1))
    memorize.open(SuraAyah(2, 1))
    serve()
    assertThat(recitedVerses()).containsExactly(1)
  }

  @Test
  fun `going back to before the first verse makes that the first one`() {
    memorize(SuraAyah(2, 4), MemorizeOptions(MemorizeRange.FROM_START, times = 1))
    finishListening()
    press(RIGHT)
    serve()
    assertThat(recitedVerses()).containsExactly(3)
    press(LEFT)
    serve()
    assertThat(recitedVerses()).containsExactly(3, 4).inOrder()
    // also when the screen is made again
    controller.recreate()
    waitFor(1_000)
    assertThat(memorize.began).isEqualTo(SuraAyah(2, 3))
    prepareReciter()
    press(LEFT)
    waitFor(500)
    serve()
    assertThat(recitedVerses()).containsExactly(3, 4, 5).inOrder()
  }

  @Test
  fun `it goes on where it was left in the sura, or starts at the selected verse`() {
    memorize(SuraAyah(2, 3), MemorizeOptions(MemorizeRange.FROM_START, times = 1))
    finishListening()
    press(LEFT)
    serve()
    finishListening()
    memorize.close()
    serve()
    waitFor(1_000)

    // where they are now needs no question
    openFromMenu(SuraAyah(2, 4))
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 4))
    finishListening()
    memorize.close()
    serve()
    waitFor(1_000)

    openFromMenu(SuraAyah(2, 1))
    assertFocused("memorize_continue")
    assertFits()
    assertThat(memorize.isOpen).isFalse()
    back()
    assertFocused(TAG_MEMORIZE)
    press(OK)
    waitFor(500)
    press(OK)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 4))
    assertThat(recitedVerses()).containsExactly(3, 4).inOrder()
    memorize.close()
    serve()
    waitFor(1_000)

    openFromMenu(SuraAyah(2, 1))
    press(DOWN)
    assertFocused("memorize_here")
    assertFits()
    press(OK)
    serve()
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 1))
    assertThat(recitedVerses()).containsExactly(1)
  }

  @Test
  fun `a sura that they came to the end of has nothing to go on with`() {
    memorize(SuraAyah(114, 5))
    finishListening()
    assertThat(memorize.placeIn(114)).isEqualTo(MemorizePlace(SuraAyah(114, 5), SuraAyah(114, 5)))
    assertThat(memorize.placeIn(113)).isNull()
    press(LEFT)
    serve()
    finishListening()
    assertThat(memorize.placeIn(114)).isNull()
  }

  private fun openFromMenu(verse: SuraAyah) {
    // closing it opens the menu that it's opened from
    if (reader.panel !is ReaderPanel.None) back()
    waitFor(500)
    repeat(20) { if (reader.selectedVerse != verse) press(if (reader.selectedVerse.let { it == null || it < verse }) DOWN else UP) }
    assertThat(reader.selectedVerse).isEqualTo(verse)
    press(OK)
    waitFor(500)
    // the last one of the row
    repeat(12) { if (compose.onAllNodes(isFocused()).fetchSemanticsNodes().none { it.config.getOrNull(SemanticsProperties.TestTag) == TAG_MEMORIZE }) press(forward) }
    assertFocused(TAG_MEMORIZE)
    press(OK)
    waitFor(500)
  }

  @Test
  fun `the reciter goes on until select says stop`() {
    memorize(SuraAyah(2, 284), MemorizeOptions(times = MemorizeOptions.UNTIL_STOPPED))
    repeat(25) { verseEnds() }
    waitFor(500)
    assertThat(memorize.isTurn).isFalse()
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_listening))
    press(OK)
    serve()
    assertTurn(SuraAyah(2, 284))
    assertThat(playback).isNull()
  }

  @Test
  fun `slow counts at once, and the rest when the list is closed`() {
    memorize(SuraAyah(2, 284))
    press(UP)
    openOptions()
    press(OK)
    assertThat(sentActions()).isEmpty()
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_listening_times, number(1), number(1)))
    repeat(3) { press(DOWN) }
    press(OK)
    serve()
    assertThat(request.playbackSpeed).isEqualTo(0.75f)
    assertThat(request.rangeRepeatInfo).isEqualTo(0)
    back()
    serve()
    assertThat(request.start).isEqualTo(SuraAyah(2, 284))
    assertThat(request.playbackSpeed).isEqualTo(0.75f)
    assertThat(request.rangeRepeatInfo).isEqualTo(1)
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_listening_times, number(1), number(2)))
  }
  // endregion

  // region Without the reciter

  @Test
  fun `without the reciter it's always their turn, and select goes to the next verse`() {
    memorize(SuraAyah(2, 285), MemorizeOptions(times = MemorizeOptions.OFF))
    assertTurn(SuraAyah(2, 285))
    assertThat(playback).isNull()
    press(OK)
    serve()
    assertTurn(SuraAyah(2, 286))
    assertThat(playback).isNull()
    press(OK)
    assertThat(memorize.verse).isEqualTo(SuraAyah(2, 286))
    assertMessage(R.string.tv_last_ayah)
    press(RIGHT)
    assertTurn(SuraAyah(2, 285))
    // only when they're asked to, and only this one
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    serve()
    assertThat(memorize.isTurn).isFalse()
    assertThat(recitedVerses()).containsExactly(285)
    assertTurn(SuraAyah(2, 285))
  }

  @Test
  fun `select shows a hidden verse before it goes on to the next one`() {
    memorize(SuraAyah(2, 283), MemorizeOptions(times = MemorizeOptions.OFF, isTextHidden = true))
    listOf(283, 284).forEach {
      assertTurn(SuraAyah(2, it))
      assertThat(memorize.isCovered).isTrue()
      press(OK)
      assertTurn(SuraAyah(2, it))
      assertThat(memorize.isCovered).isFalse()
      press(OK)
    }
    assertThat(memorize.isCovered).isTrue()
  }

  @Test
  fun `the arrows change an option both ways, and the reciter stops when they're turned off`() {
    memorize(SuraAyah(2, 284))
    showButtons()
    openOptions()
    val before = if (forward == RIGHT) LEFT else RIGHT
    press(before)
    assertFocused("memorize_option_times")
    assertThat(memorize.options.isReciterOff).isTrue()
    assertFits()
    press(forward)
    assertThat(memorize.options.times).isEqualTo(1)
    press(before)
    back()
    serve()
    assertTurn(SuraAyah(2, 284))
    assertThat(playback).isNull()
    assertThat(textOf("listening_button_name")).isEqualTo(reader.getString(R.string.tv_memorize_options))
  }
  // endregion

  private fun memorize(verse: SuraAyah, options: MemorizeOptions? = null) {
    open(page = if (verse.sura == 114) 603 else if (verse.ayah < 10) 3 else 49)
    prepareReciter()
    options?.let(memorize::change)
    memorize.open(verse)
    serve()
  }

  private fun finishListening() {
    repeat(50) { if (playback != null) verseEnds() }
    waitFor(500)
    assertThat(memorize.isTurn).isTrue()
  }

  /** What's shown for each verse that's recited until it's their turn. */
  private fun recitedVerses(): List<Int> {
    val verses = mutableListOf<Int>()
    while (playback != null) {
      assertThat(memorize.shown).isEqualTo(playback?.currentAyah)
      verses += playback!!.currentAyah.ayah
      verseEnds()
    }
    waitFor(500)
    return verses
  }

  private fun assertTurn(verse: SuraAyah) {
    assertThat(memorize.isTurn).isTrue()
    assertThat(memorize.shown).isEqualTo(verse)
    assertThat(textOf("memorize_state")).isEqualTo(reader.getString(R.string.tv_memorize_turn))
  }

  private fun showButtons(focus: String = TAG_MEMORIZE_NEXT) {
    assertThat(memorize.panel).isEqualTo(MemorizePanel.NONE)
    press(UP)
    assertFocused(focus)
  }

  private fun openOptions() {
    repeat(3) { press(RIGHT) }
    assertFocused(TAG_MEMORIZE_OPTIONS)
    press(OK)
    waitFor(500)
    assertThat(memorize.panel).isEqualTo(MemorizePanel.OPTIONS)
  }

  /** The pages behind it show it too. */
  private fun assertMessage(text: Int) {
    waitFor(300)
    val messages = compose.onAllNodesWithTag("reader_message", useUnmergedTree = true).fetchSemanticsNodes()
      .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    assertThat(messages).contains(reader.getString(text))
  }

  /** No text is cut off, and none is over another. */
  private fun assertFits() {
    waitFor(500)
    val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
      .fetchSemanticsNodes()
    texts.forEach { node ->
      val layouts = mutableListOf<TextLayoutResult>()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
      layouts.forEach {
        assertWithMessage("${it.layoutInput.text} is cut off").that(it.isLineEllipsized(it.lineCount - 1)).isFalse()
      }
    }
    // the list of options is over the verse
    val isInFront = { node: SemanticsNode ->
      memorize.panel != MemorizePanel.OPTIONS || generateSequence(node) { it.parent }
        .any { it.config.getOrNull(SemanticsProperties.TestTag) == "memorize_option_list" }
    }
    val inFront = texts.filter(isInFront)
    inFront.forEachIndexed { index, node ->
      inFront.drop(index + 1).forEach {
        assertThat(node.boundsInRoot.overlaps(it.boundsInRoot)).isFalse()
      }
    }
  }

  private fun prefs() = PreferenceManager.getDefaultSharedPreferences(context)

  private companion object {
    const val UP = KeyEvent.KEYCODE_DPAD_UP
    const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
    const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
    const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
    const val OK = KeyEvent.KEYCODE_DPAD_CENTER
    const val TEXT = "memorize_text_only"
    val BUTTONS = listOf(TAG_MEMORIZE_NEXT, TAG_MEMORIZE_AGAIN, TAG_MEMORIZE_TEXT, TAG_MEMORIZE_OPTIONS, TAG_MEMORIZE_PREVIOUS)
    val OPTIONS = listOf("times" to 7, "range" to 3, "page" to 2, "speed" to 2).map { "memorize_option_${it.first}" to it.second }
  }
}
