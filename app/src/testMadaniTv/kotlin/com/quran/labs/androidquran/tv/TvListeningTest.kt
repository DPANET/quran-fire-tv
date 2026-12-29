package com.quran.labs.androidquran.tv

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.text.Layout
import android.text.TextPaint
import android.view.KeyEvent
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
import com.quran.labs.androidquran.presenter.audio.service.AudioQueue
import com.quran.labs.androidquran.service.AudioService
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.TranslationManagerActivity
import com.quran.labs.androidquran.ui.util.TypefaceManager
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@Config(sdk = [30])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvListeningEnglishTest : TvListeningTest() {
  override val forward = KeyEvent.KEYCODE_DPAD_RIGHT
}

@Config(sdk = [30], qualifiers = "+ar-ldrtl")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TvListeningArabicTest : TvListeningTest() {
  // the buttons are mirrored, and so are the arrows between them
  override val forward = KeyEvent.KEYCODE_DPAD_LEFT
}

/**
 * The listening view and its timer. The phone's service isn't there, so what it's sent is done here,
 * with the service's own queue deciding what comes after each verse.
 */
abstract class TvListeningTest : TvReaderTestBase() {
  abstract val forward: Int
  private var queue: AudioQueue? = null
  private val listening get() = reader.listening
  private val timer get() = reader.player.timer
  private val playback get() = reader.player.statusRepository.audioPlaybackFlow.value as? AudioStatus.Playback

  // region Opening and leaving

  @Test
  fun `the player bar has the headphones only while something is recited, and it isn't interrupted`() {
    open(page = 49)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    compose.onNodeWithTag(TAG_LISTEN).assertDoesNotExist()
    back()
    recite(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    assertFocused(TAG_PLAY)
    repeat(4) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
    assertFocused(TAG_LISTEN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(listening.isOpen).isTrue()
    assertThat(reader.panel).isEqualTo(ReaderPanel.None)
    assertThat(sentActions()).isEmpty()
    assertThat(listening.verse).isEqualTo(SuraAyah(2, 285))
  }

  @Test
  fun `it follows the reciter, and back returns to the page of the same verse`() {
    listen(SuraAyah(2, 285))
    verseEnds()
    verseEnds()
    assertThat(listening.verse).isEqualTo(SuraAyah(3, 1))
    back()
    assertThat(listening.isOpen).isFalse()
    assertThat(reader.currentPage).isEqualTo(if (reader.quranInfo.getPageFromSuraAyah(3, 1) % 2 == 0) 49 else 50)
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
  }

  @Test
  fun `it stays open when the screen is made again`() {
    listen(SuraAyah(2, 285))
    controller.recreate()
    settle()
    assertThat(listening.isOpen).isTrue()
    assertThat(listening.verse).isEqualTo(SuraAyah(2, 285))
  }

  @Test
  fun `the stop key ends the recitation and leaves`() {
    listen(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    serve()
    waitFor(500)
    assertThat(playback).isNull()
    assertThat(listening.isOpen).isFalse()
  }
  // endregion

  // region Remote

  @Test
  fun `select pauses at once and shows the buttons, and again plays`() {
    listen(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    assertFocused(TAG_PLAY)
    waitFor(60_000)
    // nothing hides them while it's paused
    assertThat(listening.panel).isEqualTo(ListeningPanel.BUTTONS)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
    waitFor(9_000)
    assertThat(listening.panel).isEqualTo(ListeningPanel.BUTTONS)
    waitFor(1_500)
    assertThat(listening.panel).isEqualTo(ListeningPanel.NONE)
  }

  @Test
  fun `holding select pauses only once`() {
    listen(SuraAyah(2, 285))
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
    settle()
    repeat(5) {
      reader.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, it + 1))
      settle()
    }
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
    assertThat(sentActions()).containsExactly(AudioService.ACTION_PAUSE)
  }

  @Test
  fun `up and down show the buttons without pausing, always on pause, and back hides them first`() {
    listen(SuraAyah(2, 285))
    listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN).forEach {
      press(it)
      assertFocused(TAG_PLAY)
      press(forward)
      press(forward)
      assertFocused(TAG_TRANSLATION)
      back()
      assertThat(listening.panel).isEqualTo(ListeningPanel.NONE)
      assertThat(listening.isOpen).isTrue()
      waitFor(500)
    }
    assertThat(sentActions()).isEmpty()
  }

  @Test
  fun `right goes on and left goes back in both languages, and so do the player keys`() {
    listen(SuraAyah(2, 283))
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    press(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_MEDIA_REWIND)
    assertThat(sentActions()).containsExactly(
      AudioService.ACTION_SKIP, AudioService.ACTION_SKIP, AudioService.ACTION_REWIND, AudioService.ACTION_REWIND
    ).inOrder()
    assertThat(listening.panel).isEqualTo(ListeningPanel.NONE)
  }

  @Test
  fun `the play key works at any time and shows the buttons`() {
    listen(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    assertFocused(TAG_PLAY)
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    assertThat(sentActions()).isEmpty()
    openTimer()
    press(KeyEvent.KEYCODE_MEDIA_PAUSE)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
  }

  @Test
  fun `only the focused button has its name, and the pages button leaves`() {
    listen(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_DPAD_UP)
    listOf(TAG_PLAY, TAG_TIMER, TAG_TRANSLATION, TAG_PAGES).forEachIndexed { index, tag ->
      if (index > 0) press(forward)
      waitFor(200)
      assertFocused(tag)
      assertThat(compose.onAllNodesWithTag("listening_button_name").fetchSemanticsNodes()).hasSize(1)
    }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(listening.isOpen).isFalse()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
  }

  @Test
  fun `the verse stays where it is when the buttons come`() {
    installVerses(SuraAyah(2, 285) to MIDDLE)
    listen(SuraAyah(2, 285))
    waitUntil { textOf("listening_verse") != null }
    waitFor(500)
    val before = bounds("listening_verse")
    press(KeyEvent.KEYCODE_DPAD_UP)
    waitFor(500)
    assertThat(bounds("listening_verse")).isEqualTo(before)
    assertThat(bounds("listening_buttons").top).isAtLeast(before.bottom)
  }
  // endregion

  // region Timer

  @Test
  fun `the timer list has its six choices, starts on 30 minutes and remembers the last one`() {
    listen(SuraAyah(2, 285))
    openTimer()
    assertThat(TimerChoice.entries.map { bounds("timer_${it.name}").top }).isInStrictOrder()
    assertFocused("timer_MINUTES_30")
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertFocused(TAG_TIMER)
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.MINUTES_15)
    assertThat(sentActions()).isEmpty()

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(300)
    assertFocused("timer_MINUTES_15")
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.OFF)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(300)
    assertFocused("timer_MINUTES_15")
  }

  @Test
  fun `back and waiting close the timer list without a change`() {
    listen(SuraAyah(2, 285))
    openTimer()
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    back()
    assertFocused(TAG_TIMER)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(300)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    waitFor(10_500)
    assertThat(listening.panel).isEqualTo(ListeningPanel.NONE)
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.OFF)
  }

  @Test
  fun `the timer shows the minutes left, and only counts while something is recited`() {
    listen(SuraAyah(2, 5))
    timer.choose(TimerChoice.MINUTES_15)
    waitFor(4 * MINUTE_MS + 30_000)
    assertThat(timer.state.value.minutesLeft).isEqualTo(11)
    verseEnds()
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    serve()
    waitFor(30 * MINUTE_MS)
    assertThat(timer.state.value.minutesLeft).isEqualTo(11)
    assertThat(textOf("listening_button_value")).contains(number(11))
    press(forward)
    waitFor(200)
    assertThat(textOf("listening_button_name")).contains(number(11))
    press(KeyEvent.KEYCODE_MEDIA_PLAY)
    serve()
    waitFor(10 * MINUTE_MS)
    assertThat(timer.state.value.minutesLeft).isEqualTo(1)
  }

  @Test
  fun `when the time is up the verse is finished first, and continue goes on with the same timer`() {
    listen(SuraAyah(2, 285), repeat = 2, speed = 1.25f)
    timer.choose(TimerChoice.MINUTES_15)
    waitFor(15 * MINUTE_MS + 100)
    serve()
    // still in the middle of it
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
    waitFor(30_000)
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 285))
    assertThat(timer.state.value.end).isNull()

    verseEnds()
    waitFor(500)
    assertThat(playback).isNull()
    assertThat(listening.isOpen).isTrue()
    compose.onNodeWithTag("listening_end").assertExists()
    assertThat(tags()).containsAtLeast(TAG_PLAY, TAG_TIMER, TAG_PAGES)
    assertThat(tags()).doesNotContain(TAG_TRANSLATION)
    assertFocused(TAG_PLAY)

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { serve(); playback != null }
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 286))
    assertThat(playback?.audioRequest?.repeatInfo).isEqualTo(2)
    assertThat(playback?.audioRequest?.playbackSpeed).isEqualTo(1.25f)
    assertThat(playback?.audioRequest?.enforceBounds).isFalse()
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.MINUTES_15)
    assertThat(timer.state.value.minutesLeft).isEqualTo(15)
    assertThat(timer.state.value.end).isNull()
  }

  @Test
  fun `the ended screen can change the timer, and back returns to the pages without one`() {
    listen(SuraAyah(2, 285))
    timer.choose(TimerChoice.MINUTES_15)
    waitFor(15 * MINUTE_MS + 100)
    serve()
    verseEnds()
    waitFor(500)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(300)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.MINUTES_30)
    compose.onNodeWithTag("listening_end").assertExists()
    back()
    assertThat(listening.isOpen).isFalse()
    assertThat(timer.state.value).isEqualTo(TimerState())
  }

  @Test
  fun `turning the timer off while the last verse is recited lets it go on`() {
    listen(SuraAyah(2, 200), repeat = 1)
    timer.choose(TimerChoice.MINUTES_15)
    waitFor(15 * MINUTE_MS + 100)
    serve()
    assertThat(playback?.audioRequest?.enforceBounds).isTrue()
    timer.choose(TimerChoice.OFF)
    serve()
    assertThat(playback?.audioRequest?.enforceBounds).isFalse()
    assertThat(playback?.audioRequest?.repeatInfo).isEqualTo(1)
    verseEnds()
    verseEnds()
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 201))
  }

  @Test
  fun `going on by hand after the time is up makes the next verse the last one`() {
    listen(SuraAyah(2, 200))
    timer.choose(TimerChoice.MINUTES_15)
    waitFor(15 * MINUTE_MS + 100)
    serve()
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    serve()
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 201))
    verseEnds()
    waitFor(500)
    assertThat(timer.state.value.end?.verse).isEqualTo(SuraAyah(2, 201))
  }

  @Test
  fun `the end of the sura stops it, and offers the next one or the same again`() {
    listen(SuraAyah(2, 285))
    timer.choose(TimerChoice.END_OF_SURA)
    serve()
    verseEnds()
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(2, 286))
    verseEnds()
    waitFor(500)
    assertThat(playback).isNull()
    assertFocused(TAG_PLAY)
    assertThat(tags()).containsAtLeast(TAG_PLAY, "listening_again", TAG_PAGES)
    assertThat(sentActions()).isEmpty()

    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { serve(); playback != null }
    serve()
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(3, 1))
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.END_OF_SURA)
    assertThat(playback?.audioRequest?.end).isEqualTo(SuraAyah(3, 200))
    assertThat(playback?.audioRequest?.enforceBounds).isTrue()

    // on to the end of this one, which can be played again
    recite(SuraAyah(3, 200))
    serve()
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    serve()
    waitFor(500)
    assertThat(timer.state.value.end?.verse).isEqualTo(SuraAyah(3, 200))
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { serve(); playback != null }
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(3, 1))
  }

  @Test
  fun `the first sura comes after the last one`() {
    listen(SuraAyah(114, 6))
    timer.choose(TimerChoice.END_OF_SURA)
    serve()
    verseEnds()
    waitFor(500)
    val first = reader.quranDisplayData.getSuraName(reader, 1, false)
    assertThat(textOf("listening_button_name")).contains(first)
    press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    waitUntil { serve(); playback != null }
    assertThat(playback?.currentAyah).isEqualTo(SuraAyah(1, 1))
  }

  @Test
  fun `the next sura is one that the reciter has`() {
    assertThat(suraAfter(32, setOf(33, 37))).isEqualTo(34)
    assertThat(suraAfter(114)).isEqualTo(1)
    open(page = 1)
    assertThat(reader.quranInfo.verseAfter(SuraAyah(32, 30), setOf(33))).isEqualTo(SuraAyah(34, 1))
  }

  @Test
  fun `the timer keeps going after the Home button and on the pages`() {
    listen(SuraAyah(2, 285))
    timer.choose(TimerChoice.MINUTES_15)
    back()
    controller.pause().stop()
    waitFor(15 * MINUTE_MS + 100)
    serve()
    assertThat(playback?.playbackStatus).isEqualTo(PlaybackStatus.PLAYING)
    verseEnds()
    assertThat(playback).isNull()
    assertThat(timer.state.value.end?.verse).isEqualTo(SuraAyah(2, 285))
    controller.start().resume()
    waitFor(500)
    // the pages only say so
    assertThat(listening.isOpen).isFalse()
    assertThat(textOf("reader_message")).contains(number(285))
    assertThat(timer.state.value).isEqualTo(TimerState())
  }

  @Test
  fun `stopping turns the timer off`() {
    listen(SuraAyah(2, 285))
    timer.choose(TimerChoice.MINUTES_30)
    press(KeyEvent.KEYCODE_MEDIA_STOP)
    serve()
    waitFor(500)
    assertThat(timer.state.value).isEqualTo(TimerState())
  }

  @Test
  fun `another reciter keeps the timer`() {
    listen(SuraAyah(2, 200))
    timer.choose(TimerChoice.END_OF_SURA)
    serve()
    setStatus(AudioStatus.Stopped)
    recite(SuraAyah(2, 200))
    serve()
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.END_OF_SURA)
    assertThat(playback?.audioRequest?.end).isEqualTo(SuraAyah(2, 286))
    assertThat(listening.isOpen).isTrue()
  }
  // endregion

  // region Text

  @Test
  fun `every mark and space of a verse is shown as it is in the text of the book`() {
    installVerses(*SAMPLES.toTypedArray())
    listen(SuraAyah(2, 285))
    SAMPLES.forEach { (verse, text) ->
      recite(verse)
      val expected = "$text ${verse.ayah.toVerseMark()}"
      waitUntil { textOf("listening_verse") == expected }
    }
  }

  @Test
  fun `the number of every verse is a single mark`() {
    val paint = TextPaint().apply {
      typeface = TypefaceManager.getUthmaniTypeface(context)
      textSize = 100f
    }
    fun width(text: String) = Layout.getDesiredWidth(text, paint)
    val one = width(1.toVerseMark())
    assertThat(one).isGreaterThan(50f)
    assertThat((1..286).filter { width("بِ ${it.toVerseMark()}") > width("بِ ") + one + 1 }).isEmpty()
    assertThat(285.toVerseMark()).contains("٢٨٥")
  }

  @Test
  fun `translation is off at first, asks for one when there is none, and is remembered`() {
    installVerses(SuraAyah(2, 285) to MIDDLE)
    listen(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(forward)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { shadowOf(reader).peekNextStartedActivity() != null }
    assertThat(shadowOf(reader).nextStartedActivity.component?.className)
      .isEqualTo(TranslationManagerActivity::class.java.name)
    controller.pause()
    install("Clear")
    controller.resume()
    waitUntil { textOf("listening_translation_text")?.startsWith("Clear of 285") == true }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(500)
    waitUntil { textOf("listening_translation_text") == null }
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { textOf("listening_translation_text") != null }
    controller.recreate()
    waitUntil { textOf("listening_translation_text") != null }
  }

  @Test
  fun `tafsir and translations that are too long are left out`() {
    installVerses(SuraAyah(2, 285) to MIDDLE)
    open(page = 49)
    install("Long", words = 900)
    recite(SuraAyah(2, 285))
    listening.open()
    settle()
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(forward)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitUntil { textOf("listening_verse")?.startsWith(MIDDLE) == true }
    waitFor(1_000)
    assertThat(textOf("listening_translation_text")).isNull()
    assertThat(generateSequence { shadowOf(reader).nextStartedActivity }.mapNotNull { it.component?.className }.toList())
      .doesNotContain(TranslationManagerActivity::class.java.name)
  }
  // endregion

  @Test
  fun `the card of what's playing opens the pages where the recitation is`() {
    val target = Intent(context, PagerActivity::class.java)
    fun opening() = PendingIntent.getActivity(context, 0, target, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
    assertThat(opening()).isNull()
    // the service gives it to the card as soon as it starts
    val service = Robolectric.buildService(AudioService::class.java).create()
    assertThat(opening()).isNotNull()
    service.destroy()

    open(page = 1)
    recite(SuraAyah(2, 285))
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    controller.newIntent(target)
    settle()
    assertThat(reader.currentPage).isEqualTo(49)
    assertThat(reader.selectedVerse).isNull()
    assertThat(listening.isOpen).isFalse()
  }

  @Test
  fun `leaving the app with back turns the timer off`() {
    listen(SuraAyah(2, 285))
    timer.choose(TimerChoice.MINUTES_30)
    val callbacks = TvPlayback(context)
    val last = Robolectric.buildActivity(Activity::class.java).setup()
    callbacks.onActivityCreated(last.get(), null)
    last.get().finish()
    callbacks.onActivityStopped(last.get())
    assertThat(timer.state.value.choice).isEqualTo(TimerChoice.OFF)
    assertThat(sentActions()).containsExactly(AudioService.ACTION_STOP)
  }

  // region The service

  private fun listen(verse: SuraAyah, repeat: Int = 0, speed: Float = 1f) {
    open(page = pageFor(verse))
    // recites verse by verse, so there's no file of timings to download first
    reader.qariManager.setCurrentQari(2)
    // nor the positions of the verses on the pages
    val positions = reader.quranFileUtils.let { File(it.quranAyahDatabaseDirectory, it.ayaPositionFileUrl.substringAfterLast("/").replace(".zip", ".db")) }
    positions.parentFile?.mkdirs()
    positions.createNewFile()
    settle()
    recite(verse, repeat, speed)
    listening.open()
    settle()
  }

  private fun pageFor(verse: SuraAyah) = when (verse.sura) {
    114 -> 603
    else -> 49
  }

  private fun recite(verse: SuraAyah, repeat: Int = 0, speed: Float = 1f) {
    val request = AudioRequest(
      verse, SuraAyah(verse.sura, 286), QariItem.fromQari(reader, reader.qariManager.currentQari()),
      repeat, 0, false, speed, true, AudioPathInfo("", "", null, listOf("mp3"))
    )
    start(request)
    sentActions()
    waitFor(500)
  }

  private fun start(request: AudioRequest) {
    queue = AudioQueue(reader.quranInfo, request, AudioPlaybackInfo(request.start))
    setStatus(AudioStatus.Playback(request.start, request, PlaybackStatus.PLAYING))
  }

  private fun setStatus(status: AudioStatus) {
    reader.player.statusRepository.updateAyahPlayback(status)
    settle()
  }

  /** The reciter gets to the end of the verse. */
  private fun verseEnds() {
    serve()
    val status = playback!!
    val queue = queue!!
    if (queue.playNextAyah()) {
      setStatus(status.copy(currentAyah = queue.getCurrentPlaybackAyah()))
    } else {
      setStatus(AudioStatus.Stopped)
    }
    serve()
  }

  /** Does what the service was asked for. */
  private fun serve() {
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

  private fun sentActions(): List<String?> = generateSequence { shadowOf(context).nextStartedService }
    .filter { it.component?.className == AudioService::class.java.name }.map { it.action }.toList()
  // endregion

  private fun openTimer() {
    press(KeyEvent.KEYCODE_DPAD_UP)
    press(forward)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    waitFor(300)
    assertThat(listening.panel).isEqualTo(ListeningPanel.TIMER)
  }

  /** The text of the book, in the file that the app downloads it to. */
  private fun installVerses(vararg verses: Pair<SuraAyah, String>) {
    open(page = 1)
    val files = reader.quranFileUtils
    val file = File(files.getQuranDatabaseDirectory().apply { mkdirs() }, "quran.ar.uthmani.v2.db")
    controller.close()
    file.delete()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
      database.execSQL("create table arabic_text(sura integer, ayah integer, text text)")
      verses.forEach { (verse, text) ->
        database.execSQL("insert into arabic_text values(?, ?, ?)", arrayOf<Any>(verse.sura, verse.ayah, text))
      }
    }
  }

  private fun number(value: Int) = com.quran.labs.androidquran.util.QuranUtils.getLocalizedNumber(value)

  private fun textOf(tag: String): String? = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
    .lastOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

  private fun tags() = compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes()
    .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun assertFocused(tag: String) {
    val focused = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.TestTag) }
    assertThat(focused).containsExactly(tag)
  }

  private companion object {
    // verses with every kind of mark, from the longest one to one of the shortest
    val SAMPLES = listOf(
      SuraAyah(2, 285) to
        "ءَامَنَ ٱلرَّسُولُ بِمَآ أُنزِلَ إِلَيۡهِ مِن رَّبِّهِۦ وَٱلۡمُؤۡمِنُونَۚ كُلٌّ ءَامَنَ " +
        "بِٱللَّهِ وَمَلَٰٓئِكَتِهِۦ وَكُتُبِهِۦ وَرُسُلِهِۦ لَا نُفَرِّقُ بَيۡنَ أَحَدٖ مِّن " +
        "رُّسُلِهِۦۚ وَقَالُواْ سَمِعۡنَا وَأَطَعۡنَاۖ غُفۡرَانَكَ رَبَّنَا وَإِلَيۡكَ ٱلۡمَصِيرُ",
      SuraAyah(2, 286) to
        "لَا يُكَلِّفُ ٱللَّهُ نَفۡسًا إِلَّا وُسۡعَهَاۚ لَهَا مَا كَسَبَتۡ وَعَلَيۡهَا مَا " +
        "ٱكۡتَسَبَتۡۗ رَبَّنَا لَا تُؤَاخِذۡنَآ إِن نَّسِينَآ أَوۡ أَخۡطَأۡنَاۚ رَبَّنَا وَلَا " +
        "تَحۡمِلۡ عَلَيۡنَآ إِصۡرٗا كَمَا حَمَلۡتَهُۥ عَلَى ٱلَّذِينَ مِن قَبۡلِنَاۚ رَبَّنَا وَلَا " +
        "تُحَمِّلۡنَا مَا لَا طَاقَةَ لَنَا بِهِۦۖ وَٱعۡفُ عَنَّا وَٱغۡفِرۡ لَنَا وَٱرۡحَمۡنَآۚ أَنتَ " +
        "مَوۡلَىٰنَا فَٱنصُرۡنَا عَلَى ٱلۡقَوۡمِ ٱلۡكَٰفِرِينَ",
      SuraAyah(2, 282) to
        "يَٰٓأَيُّهَا ٱلَّذِينَ ءَامَنُوٓاْ إِذَا تَدَايَنتُم بِدَيۡنٍ إِلَىٰٓ أَجَلٖ مُّسَمّٗى " +
        "فَٱكۡتُبُوهُۚ وَلۡيَكۡتُب بَّيۡنَكُمۡ كَاتِبُۢ بِٱلۡعَدۡلِۚ وَلَا يَأۡبَ كَاتِبٌ أَن يَكۡتُبَ " +
        "كَمَا عَلَّمَهُ ٱللَّهُۚ فَلۡيَكۡتُبۡ وَلۡيُمۡلِلِ ٱلَّذِي عَلَيۡهِ ٱلۡحَقُّ وَلۡيَتَّقِ " +
        "ٱللَّهَ رَبَّهُۥ وَلَا يَبۡخَسۡ مِنۡهُ شَيۡـٔٗاۚ فَإِن كَانَ ٱلَّذِي عَلَيۡهِ ٱلۡحَقُّ " +
        "سَفِيهًا أَوۡ ضَعِيفًا أَوۡ لَا يَسۡتَطِيعُ أَن يُمِلَّ هُوَ فَلۡيُمۡلِلۡ وَلِيُّهُۥ " +
        "بِٱلۡعَدۡلِۚ وَٱسۡتَشۡهِدُواْ شَهِيدَيۡنِ مِن رِّجَالِكُمۡۖ فَإِن لَّمۡ يَكُونَا رَجُلَيۡنِ " +
        "فَرَجُلٞ وَٱمۡرَأَتَانِ مِمَّن تَرۡضَوۡنَ مِنَ ٱلشُّهَدَآءِ أَن تَضِلَّ إِحۡدَىٰهُمَا " +
        "فَتُذَكِّرَ إِحۡدَىٰهُمَا ٱلۡأُخۡرَىٰۚ وَلَا يَأۡبَ ٱلشُّهَدَآءُ إِذَا مَا دُعُواْۚ وَلَا " +
        "تَسۡـَٔمُوٓاْ أَن تَكۡتُبُوهُ صَغِيرًا أَوۡ كَبِيرًا إِلَىٰٓ أَجَلِهِۦۚ ذَٰلِكُمۡ أَقۡسَطُ " +
        "عِندَ ٱللَّهِ وَأَقۡوَمُ لِلشَّهَٰدَةِ وَأَدۡنَىٰٓ أَلَّا تَرۡتَابُوٓاْ إِلَّآ أَن " +
        "تَكُونَ تِجَٰرَةً حَاضِرَةٗ تُدِيرُونَهَا بَيۡنَكُمۡ فَلَيۡسَ عَلَيۡكُمۡ جُنَاحٌ أَلَّا " +
        "تَكۡتُبُوهَاۗ وَأَشۡهِدُوٓاْ إِذَا تَبَايَعۡتُمۡۚ وَلَا يُضَآرَّ كَاتِبٞ وَلَا شَهِيدٞۚ " +
        "وَإِن تَفۡعَلُواْ فَإِنَّهُۥ فُسُوقُۢ بِكُمۡۗ وَٱتَّقُواْ ٱللَّهَۖ وَيُعَلِّمُكُمُ ٱللَّهُۗ " +
        "وَٱللَّهُ بِكُلِّ شَيۡءٍ عَلِيمٞ‏",
      SuraAyah(36, 12) to
        "إِنَّا نَحۡنُ نُحۡيِ ٱلۡمَوۡتَىٰ وَنَكۡتُبُ مَا قَدَّمُواْ وَءَاثَٰرَهُمۡۚ وَكُلَّ شَيۡءٍ " +
        "أَحۡصَيۡنَٰهُ فِيٓ إِمَامٖ مُّبِينٖ‏",
      SuraAyah(108, 1) to
        "إِنَّآ أَعۡطَيۡنَٰكَ ٱلۡكَوۡثَرَ"
    )
    val MIDDLE = SAMPLES.first().second
  }
}
