package com.quran.labs.androidquran.service

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.SparseArray
import android.util.SparseLongArray
import androidx.media3.exoplayer.ExoPlayer
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.dao.audio.SuraTimings
import com.quran.labs.androidquran.presenter.audio.service.AudioQueue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit

/** Recites sura 112, whose verses start every 4 seconds, in the real service with a player that has no sound. */
@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class AyahPauseTest {
  private val prefs = PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
  private lateinit var controller: ServiceController<AudioService>
  private lateinit var player: FakePlayer
  private val service get() = controller.get()
  private val looper get() = field<Looper>("serviceLooper")
  private val statuses = mutableSetOf<PlaybackStatus>()

  @Before
  fun setUp() {
    prefs.edit().clear().putBoolean(AyahPause.PREF, true).commit()
  }

  @After
  fun tearDown() {
    if (::controller.isInitialized) controller.destroy()
  }

  @Test
  fun `it waits just before each verse, and nobody hears of it`() {
    recite()
    runFor(25_000)
    assertThat(player.pauses.map { it.at }).containsExactly(near(8_000), near(12_000), near(16_000)).inOrder()
    player.pauses.forEach { assertThat(it.length).isIn(1_490L..1_520L) }
    assertThat(statuses).containsExactly(PlaybackStatus.PLAYING)
  }

  @Test
  fun `it never waits without the setting, which counts at once`() {
    prefs.edit().clear().commit()
    recite()
    runFor(9_000)
    assertThat(player.pauses).isEmpty()
    prefs.edit().putBoolean(AyahPause.PREF, true).commit()
    // the next look at the setting is at the next verse
    runFor(9_000)
    assertThat(player.pauses.map { it.at }).containsExactly(near(16_000))
  }

  @Test
  fun `a faster recitation waits at the same places`() {
    recite(speed = 2f)
    runFor(13_000)
    assertThat(player.pauses.map { it.at }).containsExactly(near(8_000), near(12_000), near(16_000)).inOrder()
  }

  @Test
  fun `nothing follows the last verse of a range, so it stops there without waiting`() {
    recite(end = SuraAyah(112, 2))
    runFor(14_000)
    assertThat(player.pauses.map { it.at }).containsExactly(near(8_000))
    assertThat(status()).isEqualTo(AudioStatus.Stopped)
  }

  @Test
  fun `it also waits before the same verse again`() {
    recite(start = SuraAyah(112, 2), end = SuraAyah(112, 2), rangeRepeat = 2, from = 8_000)
    runFor(18_000)
    // three times, and then it's over
    assertThat(player.pauses.map { it.at }).containsExactly(near(12_000), near(12_000))
    assertThat(status()).isEqualTo(AudioStatus.Stopped)
  }

  @Test
  fun `pause while it waits is a real one, and play goes on without another`() {
    recite()
    runUntilWaiting()
    invoke("processPauseRequest")
    runFor(5_000)
    assertThat(player.isPlaying).isFalse()
    assertThat((status() as AudioStatus.Playback).playbackStatus).isEqualTo(PlaybackStatus.PAUSED)
    invoke("processPlayRequest")
    runFor(3_000)
    assertThat(player.isPlaying).isTrue()
    assertThat(player.position()).isGreaterThan(10_000)
    assertThat(player.pauses).hasSize(1)
  }

  @Test
  fun `next and previous don't wait for it to end`() {
    recite()
    runUntilWaiting()
    invoke("processSkipRequest")
    assertThat(player.isPlaying).isTrue()
    assertThat(player.position()).isEqualTo(8_000)
    runFor(1_600)
    assertThat(player.position()).isIn(9_500L..9_700L)
    runUntilWaiting()
    assertThat(player.position()).isIn(11_850L..12_000L)
    invoke("processRewindRequest")
    assertThat(player.isPlaying).isTrue()
    assertThat(player.position()).isEqualTo(8_000)
    // and it's there again at the end of that verse
    runFor(1_000)
    runUntilWaiting()
    assertThat(player.position()).isIn(11_850L..12_000L)
  }

  @Test
  fun `stop while it waits is the end`() {
    recite()
    runUntilWaiting()
    service.onStartCommand(Intent(AudioService.ACTION_STOP), 0, 1)
    runFor(3_000)
    assertThat(player.isPlaying).isFalse()
    assertThat(status()).isEqualTo(AudioStatus.Stopped)
  }

  private fun recite(
    start: SuraAyah = SuraAyah(112, 1), end: SuraAyah = SuraAyah(112, 4), rangeRepeat: Int = 0, speed: Float = 1f, from: Long = 0
  ) {
    controller = Robolectric.buildService(AudioService::class.java).create()
    player = FakePlayer(speed, from)
    val qari = QariItem(1, "reciter", "https://example.com/", path = "path", hasGaplessAlternative = false, db = "times")
    val request = AudioRequest(
      start, end, qari, 0, rangeRepeat, true, speed, false, AudioPathInfo("/none/%03d.mp3", "/none", "/none/times.db", listOf("mp3"))
    )
    val timings = SparseLongArray().apply { listOf(0L, 4_000, 8_000, 12_000, 16_000).forEachIndexed { ayah, time -> put(ayah, time) } }
    timings.put(999, 20_000)
    set("player", player.asExoPlayer(service))
    set("audioRequest", request)
    set("audioQueue", AudioQueue(service.quranInfo, request))
    set("gaplessSura", 112)
    set("gaplessSuraData", SuraTimings(timings, SparseArray()))
    set("isSetupAsForeground", true)
    invoke("configAndStartExoPlayer")
  }

  private fun runFor(millis: Long) = repeat((millis / 50).toInt()) {
    shadowOf(looper).idleFor(50, TimeUnit.MILLISECONDS)
    (status() as? AudioStatus.Playback)?.let { statuses += it.playbackStatus }
  }

  private fun runUntilWaiting() {
    repeat(400) { if (player.isPlaying) runFor(50) }
    assertThat(player.isPlaying).isFalse()
  }

  private fun status() = service.audioStatusRepository.audioPlaybackFlow.value

  /** Where it waits: a little before [end]. */
  private fun near(end: Long): Long = (end - 140).let { target -> player.pauses.map { it.at }.find { it in target..target + 60 } ?: target }

  private fun invoke(name: String) {
    val method = AudioService::class.java.declaredMethods.single { it.name == name && it.parameterCount == 0 }.apply { isAccessible = true }
    Handler(looper).post { method.invoke(service) }
    shadowOf(looper).idle()
  }

  private fun set(name: String, value: Any) =
    AudioService::class.java.getDeclaredField(name).apply { isAccessible = true }.set(service, value)

  @Suppress("UNCHECKED_CAST")
  private fun <T> field(name: String): T =
    AudioService::class.java.getDeclaredField(name).apply { isAccessible = true }.get(service) as T

  private class Pause(val at: Long, val length: Long)

  /** Its position moves with the clock, as that of a real one does. */
  private class FakePlayer(private val speed: Float, private var from: Long) {
    var isPlaying = false
      private set
    private var since = 0L
    private var pausedAt: Long? = null
    val pauses = mutableListOf<Pause>()

    fun position() = if (isPlaying) from + ((SystemClock.uptimeMillis() - since) * speed).toLong() else from

    private fun play(service: AudioService) {
      if (isPlaying) return
      pausedAt?.let { pauses += Pause(from, SystemClock.uptimeMillis() - it) }
      pausedAt = null
      since = SystemClock.uptimeMillis()
      isPlaying = true
      service.onIsPlayingChanged(true)
    }

    private fun pause(service: AudioService) {
      if (!isPlaying) return
      from = position()
      isPlaying = false
      pausedAt = SystemClock.uptimeMillis()
      service.onIsPlayingChanged(false)
    }

    private fun seekTo(service: AudioService, position: Long) {
      from = position
      since = SystemClock.uptimeMillis()
      AudioService::class.java.getDeclaredMethod("onSeekCompleted").apply { isAccessible = true }.invoke(service)
    }

    fun asExoPlayer(service: AudioService): ExoPlayer =
      Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ExoPlayer::class.java)) { _, method, arguments ->
        when (method.name) {
          "play" -> play(service)
          "pause" -> pause(service)
          "stop", "release" -> isPlaying = false
          "seekTo" -> seekTo(service, arguments.last() as Long)
          "isPlaying" -> isPlaying
          "getCurrentPosition" -> position()
          "getDuration" -> 20_000L
          else -> null
        }
      } as ExoPlayer
  }
}
