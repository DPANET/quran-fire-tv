package com.quran.labs.androidquran.tv

import android.view.KeyEvent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import org.junit.Test
import org.robolectric.annotation.Config

/** A reciter without Al-Ahzab must say so, and not fail without a word. */
@Config(sdk = [30])
class MissingSurasTest : TvReaderTestBase() {

  @Test
  fun `starting in a missing sura shows a message`() {
    open(page = 419)
    reader.qariManager.setCurrentQari(AHMAD_HUDHAYFI)
    settle()
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    messageNames("Al-Aḥzāb")
  }

  @Test
  fun `coming to a missing sura shows a message`() {
    open(page = 417)
    reader.qariManager.setCurrentQari(AHMAD_HUDHAYFI)
    settle()
    val verse = SuraAyah(33, 1)
    val request = AudioRequest(
      SuraAyah(32, 21), SuraAyah(32, 30), QariItem.fromQari(context, reader.qariManager.currentQari()),
      enforceBounds = false, shouldStream = true, audioPathInfo = AudioPathInfo("", "", null, listOf("mp3"))
    )
    reader.player.statusRepository.updateAyahPlayback(
      AudioStatus.Playback(verse, request, PlaybackStatus.PREPARING)
    )
    settle()
    reader.player.statusRepository.updateAyahPlayback(AudioStatus.Stopped)
    settle()
    messageNames("Al-Aḥzāb")
  }

  private fun messageNames(sura: String) {
    waitFor(300)
    compose.onNodeWithTag("reader_message", useUnmergedTree = true).assertTextContains(sura, substring = true)
  }

  private companion object {
    const val AHMAD_HUDHAYFI = 1022
  }
}
