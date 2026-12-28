package com.quran.labs.androidquran.tv

import android.view.KeyEvent

/** What the reader is showing, as far as the remote is concerned. */
data class ReaderKeyState(
  val isPanelOpen: Boolean = false,
  val hasSelection: Boolean = false,
  val isLeftNext: Boolean = true
)

enum class ReaderAction {
  NEXT_PAGE, PREVIOUS_PAGE,
  NEXT_VERSE, PREVIOUS_VERSE,
  NEXT_SURA, PREVIOUS_SURA,
  SHOW_CONTROLS, SHOW_VERSE_MENU, CLOSE_PANEL,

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
    state.isPanelOpen -> null
    state.isLeftNext -> ReaderAction.NEXT_PAGE
    else -> ReaderAction.PREVIOUS_PAGE
  }

  KeyEvent.KEYCODE_DPAD_RIGHT -> when {
    state.isPanelOpen -> null
    state.isLeftNext -> ReaderAction.PREVIOUS_PAGE
    else -> ReaderAction.NEXT_PAGE
  }

  KeyEvent.KEYCODE_DPAD_DOWN -> if (state.isPanelOpen) null else ReaderAction.NEXT_VERSE
  KeyEvent.KEYCODE_DPAD_UP -> if (state.isPanelOpen) null else ReaderAction.PREVIOUS_VERSE

  KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
    state.isPanelOpen -> null
    state.hasSelection -> ReaderAction.SHOW_VERSE_MENU
    else -> ReaderAction.SHOW_CONTROLS
  }

  else -> null
}
