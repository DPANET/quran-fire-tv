package com.quran.labs.androidquran.tv

import android.database.sqlite.SQLiteDatabase
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.content.IntentCompat
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.dao.audio.AudioPlaybackInfo
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.presenter.audio.service.AudioQueue
import com.quran.labs.androidquran.service.AudioService
import org.robolectric.Shadows.shadowOf
import java.io.File

/**
 * A reader with someone to recite. The phone's service isn't there, so what it's sent is done here,
 * with the service's own queue deciding what comes after each verse.
 */
abstract class TvRecitationTestBase : TvReaderTestBase() {
  /** The arrow that goes to the next button. */
  abstract val forward: Int
  private var queue: AudioQueue? = null
  protected val playback get() = reader.player.statusRepository.audioPlaybackFlow.value as? AudioStatus.Playback

  // region The service

  protected fun prepareReciter() {
    // recites verse by verse, so there's no file of timings to download first
    reader.qariManager.setCurrentQari(2)
    // nor the positions of the verses on the pages
    installPositions()
    settle()
  }

  protected fun pageFor(verse: SuraAyah) = when (verse.sura) {
    114 -> 603
    else -> 49
  }

  protected fun recite(verse: SuraAyah, repeat: Int = 0, speed: Float = 1f) {
    val request = AudioRequest(
      verse, SuraAyah(verse.sura, 286), QariItem.fromQari(reader, reader.qariManager.currentQari()),
      repeat, 0, false, speed, true, AudioPathInfo("", "", null, listOf("mp3"))
    )
    start(request)
    sentActions()
    waitFor(500)
  }

  protected fun start(request: AudioRequest) {
    queue = AudioQueue(reader.quranInfo, request, AudioPlaybackInfo(request.start))
    setStatus(AudioStatus.Playback(request.start, request, PlaybackStatus.PLAYING))
  }

  protected fun setStatus(status: AudioStatus) {
    reader.player.statusRepository.updateAyahPlayback(status)
    settle()
  }

  /** The reciter gets to the end of the verse. */
  protected fun verseEnds() {
    serve()
    val status = playback!!
    val queue = queue!!
    if (queue.playNextAyah()) {
      setStatus(
        status.copy(currentAyah = queue.getCurrentPlaybackAyah(), rangePlayedTimes = queue.getRangePlayedTimes())
      )
    } else {
      setStatus(AudioStatus.Stopped)
    }
    serve()
  }

  /** Does what the service was asked for. */
  protected fun serve() {
    settle()
    while (true) {
      val intent = shadowOf(context).nextStartedService ?: break
      if (intent.component?.className != AudioService::class.java.name) continue
      val request = IntentCompat.getParcelableExtra(intent, AudioService.EXTRA_PLAY_INFO, AudioRequest::class.java)
      val status = playback
      when (intent.action) {
        AudioService.ACTION_PLAYBACK ->
          if (request != null) start(request) else setStatus(status!!.copy(playbackStatus = PlaybackStatus.PLAYING))
        AudioService.ACTION_PAUSE -> setStatus(status!!.copy(playbackStatus = PlaybackStatus.PAUSED))
        AudioService.ACTION_STOP -> setStatus(AudioStatus.Stopped)
        AudioService.ACTION_UPDATE_SETTINGS -> {
          queue = queue!!.withUpdatedAudioRequest(request!!)
          setStatus(status!!.copy(audioRequest = request))
        }
        AudioService.ACTION_SKIP -> {
          queue!!.playNextAyah(true)
          setStatus(status!!.copy(currentAyah = queue!!.getCurrentPlaybackAyah()))
        }
      }
    }
  }

  protected fun sentActions(): List<String?> = generateSequence { shadowOf(context).nextStartedService }
    .filter { it.component?.className == AudioService::class.java.name }.map { it.action }.toList()
  // endregion

  /** The text of the book, in the file that the app downloads it to. */
  protected fun installVerses(vararg verses: Pair<SuraAyah, String>) {
    open(page = 1)
    val files = reader.quranFileUtils
    val file = File(files.getQuranDatabaseDirectory().apply { mkdirs() }, "quran.ar.uthmani.v2.db")
    controller.close()
    // the app keeps the file of an earlier test open
    DatabaseHandler.clearDatabaseHandlerIfExists(file.name)
    file.delete()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
      database.execSQL("create table arabic_text(sura integer, ayah integer, text text)")
      verses.forEach { (verse, text) ->
        database.execSQL("insert into arabic_text values(?, ?, ?)", arrayOf<Any>(verse.sura, verse.ayah, text))
      }
    }
  }

  protected fun number(value: Int) = com.quran.labs.androidquran.util.QuranUtils.getLocalizedNumber(value)

  protected fun textOf(tag: String): String? = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
    .lastOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

  protected fun tags() = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
    .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

  protected fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  protected fun assertFocused(tag: String) {
    val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.TestTag) }
    assertThat(focused).containsExactly(tag)
  }
}
