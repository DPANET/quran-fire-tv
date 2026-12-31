package com.quran.labs.androidquran.tv

import android.view.KeyEvent

/** What the reader is showing, as far as the remote is concerned. */
data class ReaderKeyState(
  val isPanelOpen: Boolean = false,
  /** The tafsir has no buttons, so the arrows scroll it and move between verses. */
  val isTafsirOpen: Boolean = false,
  val hasSelection: Boolean = false,
  val isRecitationOn: Boolean = false,
  val isLeftNext: Boolean = true
)

enum class ReaderAction {
  NEXT_PAGE, PREVIOUS_PAGE,
  NEXT_VERSE, PREVIOUS_VERSE,
  NEXT_SURA, PREVIOUS_SURA,
  SHOW_CONTROLS, SHOW_VERSE_MENU, CLOSE_PANEL,
  SCROLL_TAFSIR_DOWN, SCROLL_TAFSIR_UP, SHOW_TAFSIR_LIST,
  PLAY_OR_PAUSE, PLAY, PAUSE, STOP, NEXT_RECITED_VERSE, PREVIOUS_RECITED_VERSE,

  /** To what comes next in memorizing: what was hidden, and then the next verse. */
  CARRY_ON,

  /** The key does nothing here, and must not reach a view that nobody can see. */
  IGNORE
}

/**
 * The reading table: which remote button does what.
 *
 * Returns null for keys that the system or the focused button should get. Back isn't here, since
 * newer versions of Android don't deliver it as a key.
 */
fun readerActionFor(keyCode: Int, state: ReaderKeyState): ReaderAction? = when (keyCode) {
  KeyEvent.KEYCODE_MENU ->
    if (state.isPanelOpen) ReaderAction.CLOSE_PANEL else ReaderAction.SHOW_CONTROLS

  KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP ->
    if (state.isPanelOpen) ReaderAction.IGNORE else ReaderAction.NEXT_SURA

  KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN ->
    if (state.isPanelOpen) ReaderAction.IGNORE else ReaderAction.PREVIOUS_SURA

  KeyEvent.KEYCODE_DPAD_LEFT -> when {
    state.isTafsirOpen -> if (state.isLeftNext) ReaderAction.NEXT_VERSE else ReaderAction.PREVIOUS_VERSE
    state.isPanelOpen -> null
    state.isLeftNext -> ReaderAction.NEXT_PAGE
    else -> ReaderAction.PREVIOUS_PAGE
  }

  KeyEvent.KEYCODE_DPAD_RIGHT -> when {
    state.isTafsirOpen -> if (state.isLeftNext) ReaderAction.PREVIOUS_VERSE else ReaderAction.NEXT_VERSE
    state.isPanelOpen -> null
    state.isLeftNext -> ReaderAction.PREVIOUS_PAGE
    else -> ReaderAction.NEXT_PAGE
  }

  KeyEvent.KEYCODE_DPAD_DOWN -> when {
    state.isTafsirOpen -> ReaderAction.SCROLL_TAFSIR_DOWN
    state.isPanelOpen -> null
    else -> ReaderAction.NEXT_VERSE
  }

  KeyEvent.KEYCODE_DPAD_UP -> when {
    state.isTafsirOpen -> ReaderAction.SCROLL_TAFSIR_UP
    state.isPanelOpen -> null
    else -> ReaderAction.PREVIOUS_VERSE
  }

  KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
    state.isTafsirOpen -> ReaderAction.SHOW_TAFSIR_LIST
    state.isPanelOpen -> null
    state.hasSelection -> ReaderAction.SHOW_VERSE_MENU
    else -> ReaderAction.SHOW_CONTROLS
  }

  KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> ReaderAction.PLAY_OR_PAUSE
  KeyEvent.KEYCODE_MEDIA_PLAY -> ReaderAction.PLAY
  KeyEvent.KEYCODE_MEDIA_PAUSE -> ReaderAction.PAUSE
  KeyEvent.KEYCODE_MEDIA_STOP -> ReaderAction.STOP

  KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT ->
    if (state.isRecitationOn) ReaderAction.NEXT_RECITED_VERSE else ReaderAction.IGNORE

  KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PREVIOUS ->
    if (state.isRecitationOn) ReaderAction.PREVIOUS_RECITED_VERSE else ReaderAction.IGNORE

  else -> null
}

/**
 * The same for the listening view. Its arrows go to the next and previous verse, as they skip in
 * every other player, and Select pauses at once. With [hasButtons] they belong to the buttons.
 * After the timer's [isEnded] there's nothing to pause or to skip.
 */
fun listeningActionFor(keyCode: Int, hasButtons: Boolean, isEnded: Boolean): ReaderAction? = when (keyCode) {
  KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
    if (hasButtons) null else ReaderAction.PLAY_OR_PAUSE

  KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> if (hasButtons) null else ReaderAction.SHOW_CONTROLS
  KeyEvent.KEYCODE_DPAD_RIGHT -> if (hasButtons) null else ReaderAction.NEXT_RECITED_VERSE
  KeyEvent.KEYCODE_DPAD_LEFT -> if (hasButtons) null else ReaderAction.PREVIOUS_RECITED_VERSE

  KeyEvent.KEYCODE_MENU -> when {
    isEnded -> ReaderAction.IGNORE
    hasButtons -> ReaderAction.CLOSE_PANEL
    else -> ReaderAction.SHOW_CONTROLS
  }

  KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP,
  KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> ReaderAction.IGNORE

  else -> readerActionFor(keyCode, ReaderKeyState(isPanelOpen = hasButtons, isRecitationOn = !isEnded))
}

/**
 * The same for the memorize view. Its arrows go through the verses the way that pages turn, until
 * there are buttons to go through, which only come when they're asked for.
 */
fun memorizeActionFor(keyCode: Int, panel: MemorizePanel, isLeftNext: Boolean): ReaderAction? {
  val hasButtons = panel != MemorizePanel.NONE
  return when (keyCode) {
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
      if (hasButtons) null else ReaderAction.CARRY_ON

    KeyEvent.KEYCODE_DPAD_UP -> if (hasButtons) null else ReaderAction.SHOW_CONTROLS
    KeyEvent.KEYCODE_DPAD_DOWN -> when {
      !hasButtons -> ReaderAction.SHOW_CONTROLS
      panel == MemorizePanel.BUTTONS -> ReaderAction.CLOSE_PANEL
      else -> null
    }

    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> when {
      hasButtons -> null
      (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) == isLeftNext -> ReaderAction.NEXT_RECITED_VERSE
      else -> ReaderAction.PREVIOUS_RECITED_VERSE
    }

    KeyEvent.KEYCODE_MENU -> when {
      !hasButtons -> ReaderAction.SHOW_CONTROLS
      panel == MemorizePanel.BUTTONS -> ReaderAction.CLOSE_PANEL
      else -> ReaderAction.IGNORE
    }

    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP,
    KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> ReaderAction.IGNORE

    else -> readerActionFor(keyCode, ReaderKeyState(isPanelOpen = hasButtons, isRecitationOn = true))
  }
}
