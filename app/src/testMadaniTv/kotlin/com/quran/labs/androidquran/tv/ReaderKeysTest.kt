package com.quran.labs.androidquran.tv

import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReaderKeysTest {
  private val reading = ReaderKeyState()
  private val selecting = ReaderKeyState(hasSelection = true)
  private val panelOpen = ReaderKeyState(isPanelOpen = true, hasSelection = true)

  @Test
  fun `arrows turn pages the way a printed mushaf does`() {
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_LEFT, reading)).isEqualTo(ReaderAction.NEXT_PAGE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_RIGHT, reading)).isEqualTo(ReaderAction.PREVIOUS_PAGE)
  }

  @Test
  fun `the arrows can be swapped`() {
    val swapped = reading.copy(isLeftNext = false)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_LEFT, swapped)).isEqualTo(ReaderAction.PREVIOUS_PAGE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_RIGHT, swapped)).isEqualTo(ReaderAction.NEXT_PAGE)
  }

  @Test
  fun `up and down move between verses`() {
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_DOWN, reading)).isEqualTo(ReaderAction.NEXT_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_UP, selecting)).isEqualTo(ReaderAction.PREVIOUS_VERSE)
  }

  @Test
  fun `select opens the controls, or the menu of the selected verse`() {
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_CENTER, reading)).isEqualTo(ReaderAction.SHOW_CONTROLS)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_CENTER, selecting)).isEqualTo(ReaderAction.SHOW_VERSE_MENU)
  }

  @Test
  fun `menu shows and hides the controls`() {
    assertThat(readerActionFor(KeyEvent.KEYCODE_MENU, selecting)).isEqualTo(ReaderAction.SHOW_CONTROLS)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MENU, panelOpen)).isEqualTo(ReaderAction.CLOSE_PANEL)
  }

  @Test
  fun `channel buttons change sura only while reading`() {
    assertThat(readerActionFor(KeyEvent.KEYCODE_CHANNEL_UP, reading)).isEqualTo(ReaderAction.NEXT_SURA)
    assertThat(readerActionFor(KeyEvent.KEYCODE_CHANNEL_DOWN, reading)).isEqualTo(ReaderAction.PREVIOUS_SURA)
    assertThat(readerActionFor(KeyEvent.KEYCODE_CHANNEL_UP, panelOpen)).isEqualTo(ReaderAction.IGNORE)
  }

  @Test
  fun `an open panel gets the arrows and select`() {
    listOf(
      KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
      KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER
    ).forEach { assertThat(readerActionFor(it, panelOpen)).isNull() }
  }

  @Test
  fun `the system keeps its own buttons`() {
    listOf(
      KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP,
      KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_POWER
    ).forEach { assertThat(readerActionFor(it, reading)).isNull() }
  }

  @Test
  fun `the play buttons work with and without the bars`() {
    listOf(reading, selecting, panelOpen).forEach {
      assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, it)).isEqualTo(ReaderAction.PLAY_OR_PAUSE)
      assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_PLAY, it)).isEqualTo(ReaderAction.PLAY)
      assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_PAUSE, it)).isEqualTo(ReaderAction.PAUSE)
      assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_STOP, it)).isEqualTo(ReaderAction.STOP)
    }
  }

  @Test
  fun `forward and rewind move the recitation, and do nothing without one`() {
    val reciting = reading.copy(isRecitationOn = true)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, reciting))
      .isEqualTo(ReaderAction.NEXT_RECITED_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_REWIND, reciting))
      .isEqualTo(ReaderAction.PREVIOUS_RECITED_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, reading)).isEqualTo(ReaderAction.IGNORE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MEDIA_REWIND, reading)).isEqualTo(ReaderAction.IGNORE)
  }

  @Test
  fun `in the tafsir the arrows scroll and change the verse`() {
    val tafsir = ReaderKeyState(isPanelOpen = true, isTafsirOpen = true, hasSelection = true)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_DOWN, tafsir)).isEqualTo(ReaderAction.SCROLL_TAFSIR_DOWN)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_UP, tafsir)).isEqualTo(ReaderAction.SCROLL_TAFSIR_UP)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_LEFT, tafsir)).isEqualTo(ReaderAction.NEXT_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_RIGHT, tafsir)).isEqualTo(ReaderAction.PREVIOUS_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_CENTER, tafsir)).isEqualTo(ReaderAction.SHOW_TAFSIR_LIST)
    assertThat(readerActionFor(KeyEvent.KEYCODE_MENU, tafsir)).isEqualTo(ReaderAction.CLOSE_PANEL)
    val rightIsNext = tafsir.copy(isLeftNext = false)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_RIGHT, rightIsNext)).isEqualTo(ReaderAction.NEXT_VERSE)
    assertThat(readerActionFor(KeyEvent.KEYCODE_DPAD_LEFT, rightIsNext)).isEqualTo(ReaderAction.PREVIOUS_VERSE)
  }

  @Test
  fun `in the listening view select pauses and the arrows skip`() {
    fun action(key: Int) = listeningActionFor(key, hasButtons = false, isEnded = false)
    assertThat(action(KeyEvent.KEYCODE_DPAD_CENTER)).isEqualTo(ReaderAction.PLAY_OR_PAUSE)
    assertThat(action(KeyEvent.KEYCODE_DPAD_RIGHT)).isEqualTo(ReaderAction.NEXT_RECITED_VERSE)
    assertThat(action(KeyEvent.KEYCODE_DPAD_LEFT)).isEqualTo(ReaderAction.PREVIOUS_RECITED_VERSE)
    assertThat(action(KeyEvent.KEYCODE_DPAD_UP)).isEqualTo(ReaderAction.SHOW_CONTROLS)
    assertThat(action(KeyEvent.KEYCODE_DPAD_DOWN)).isEqualTo(ReaderAction.SHOW_CONTROLS)
    assertThat(action(KeyEvent.KEYCODE_CHANNEL_UP)).isEqualTo(ReaderAction.IGNORE)
    assertThat(action(KeyEvent.KEYCODE_VOLUME_UP)).isNull()
    assertThat(action(KeyEvent.KEYCODE_BACK)).isNull()
  }

  @Test
  fun `the buttons of the listening view get the arrows and select, but not the player keys`() {
    listOf(
      KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
      KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER
    ).forEach { assertThat(listeningActionFor(it, hasButtons = true, isEnded = false)).isNull() }
    assertThat(listeningActionFor(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, hasButtons = true, isEnded = false))
      .isEqualTo(ReaderAction.NEXT_RECITED_VERSE)
    assertThat(listeningActionFor(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, hasButtons = true, isEnded = true))
      .isEqualTo(ReaderAction.IGNORE)
    assertThat(listeningActionFor(KeyEvent.KEYCODE_MENU, hasButtons = true, isEnded = false))
      .isEqualTo(ReaderAction.CLOSE_PANEL)
  }
}
