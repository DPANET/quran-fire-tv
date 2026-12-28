package com.quran.labs.androidquran.tv

import android.app.Activity
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Looper
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.service.AudioService
import com.quran.labs.androidquran.util.QuranSettings
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import org.robolectric.util.ReflectionHelpers

/** When the recitation has to go quiet: Amazon's tests check for both. */
@Config(application = TestApplication::class, sdk = [28, 30, 34])
@RunWith(RobolectricTestRunner::class)
class TvPlaybackTest {
  private val context = ApplicationProvider.getApplicationContext<TestApplication>()
  private val audio = shadowOf(context.getSystemService<AudioManager>()!!)
  private val status = (context.applicationComponent as TvPlaybackComponent).audioStatusRepository
  private val playback = TvPlayback(context)
  private val hdmi = device(AudioDeviceInfo.TYPE_HDMI)

  @Before
  fun setUp() {
    playback.start()
    plug(hdmi)
    sentActions()
  }

  @After
  fun tearDown() {
    context.unregisterActivityLifecycleCallbacks(playback)
    QuranSettings.setInstance(null)
  }

  @Test
  fun `losing the TV pauses, and getting it back doesn't start again`() {
    recite(PlaybackStatus.PLAYING)
    unplug(hdmi)
    assertThat(sentActions()).containsExactly(AudioService.ACTION_PAUSE)
    recite(PlaybackStatus.PAUSED)
    plug(hdmi)
    assertThat(sentActions()).isEmpty()
  }

  @Test
  fun `losing the TV while a recitation gets ready stops it`() {
    recite(PlaybackStatus.PREPARING)
    unplug(hdmi)
    assertThat(sentActions()).containsExactly(AudioService.ACTION_STOP)
  }

  @Test
  fun `losing the TV starts nothing when nothing is recited`() {
    unplug(hdmi)
    assertThat(sentActions()).isEmpty()
  }

  @Test
  fun `losing headphones pauses, and losing an HDMI input doesn't`() {
    val headphones = device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    val input = device(AudioDeviceInfo.TYPE_HDMI, isOutput = false)
    plug(headphones)
    plug(input)
    recite(PlaybackStatus.PLAYING)
    unplug(input)
    assertThat(sentActions()).isEmpty()
    unplug(headphones)
    assertThat(sentActions()).containsExactly(AudioService.ACTION_PAUSE)
  }

  @Test
  fun `leaving the last screen with Back stops, and leaving another doesn't`() {
    recite(PlaybackStatus.PLAYING)
    val lists = Robolectric.buildActivity(Activity::class.java).setup()
    val reader = Robolectric.buildActivity(Activity::class.java).setup()
    lists.pause().stop()
    reader.get().finish()
    lists.restart().start().resume()
    reader.pause().stop().destroy()
    assertThat(sentActions()).isEmpty()

    lists.get().finish()
    lists.pause().stop()
    assertThat(sentActions()).containsExactly(AudioService.ACTION_STOP)
  }

  @Test
  fun `the Home button lets it play on, even if the screens are removed later`() {
    recite(PlaybackStatus.PLAYING)
    Robolectric.buildActivity(Activity::class.java).setup().pause().stop().destroy()
    assertThat(sentActions()).isEmpty()
  }

  /** The builder doesn't say which way the sound goes, and a TV has HDMI inputs too. */
  private fun device(type: Int, isOutput: Boolean = true) = AudioDeviceInfoBuilder.newBuilder().setType(type).build().also {
    val port = ReflectionHelpers.getField<Any>(it, "mPort")
    ReflectionHelpers.setField(port, "mRole", if (isOutput) ROLE_SINK else ROLE_SOURCE)
  }

  private fun plug(device: AudioDeviceInfo) {
    audio.addOutputDevice(device, true)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun unplug(device: AudioDeviceInfo) {
    audio.removeOutputDevice(device, true)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun recite(playbackStatus: PlaybackStatus) {
    val verse = SuraAyah(1, 1)
    val qari = QariItem(id = 1, name = "Reciter", url = "https://example.com/", path = "reciter", hasGaplessAlternative = false, db = null)
    val request = AudioRequest(
      verse, verse, qari, enforceBounds = false, shouldStream = true, audioPathInfo = AudioPathInfo("", "", null, emptyList())
    )
    status.updateAyahPlayback(AudioStatus.Playback(verse, request, playbackStatus))
  }

  private fun sentActions(): List<String?> =
    generateSequence { shadowOf(context).nextStartedService }.map { it.action }.toList()

  private companion object {
    // hidden in AudioPort
    const val ROLE_SOURCE = 1
    const val ROLE_SINK = 2
  }
}
