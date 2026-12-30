package com.quran.labs.androidquran.service

import android.content.SharedPreferences
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.presenter.audio.service.AudioQueue

/**
 * Makes a gapless recitation wait after each ayah, as one with a file for each ayah does. Only the TV
 * version has a setting for it.
 */
class AyahPause(private val prefs: SharedPreferences) {
  /** The recitation is waiting, although it still counts as playing. */
  var isOn = false
    private set

  /** The end of the ayah that it waited after, so that it goes on from there. */
  private var doneAt = NONE

  fun start(end: Long) {
    isOn = true
    doneAt = end
  }

  fun stop() {
    isOn = false
  }

  /** The recitation is somewhere else now, where it may come to the same end again. */
  fun reset() {
    isOn = false
    doneAt = NONE
  }

  /**
   * How much there is to play from [position] until the next pause, which is 0 when it's now, or null if
   * there's none. [end] is where the next ayah starts to be heard. The breath is before it.
   */
  fun timeLeft(position: Long, end: Long): Long? =
    if (end <= position || end == doneAt || !prefs.getBoolean(PREF, false)) null else (end - BREATH_MS - position).coerceAtLeast(0)

  companion object {
    const val PREF = "tvAyahPause"
    const val LENGTH_MS = 1_500L
    private const val BREATH_MS = 140L
    private const val NONE = -1L

    /** Whether anything of the same sura follows [ayah], which can also be itself once more. */
    fun isFollowed(queue: AudioQueue, ayah: SuraAyah, isLastOfSura: Boolean): Boolean {
      val next = if (isLastOfSura) SuraAyah(ayah.sura + 1, 1) else SuraAyah(ayah.sura, ayah.ayah + 1)
      return queue.playAt(next.sura, next.ayah) && queue.getCurrentSura() == ayah.sura
    }
  }
}
