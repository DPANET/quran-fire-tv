package com.quran.labs.androidquran.tv

import android.app.Activity
import android.app.Application
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import androidx.core.content.getSystemService
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.service.AudioService
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
interface TvPlaybackComponent {
  val audioStatusRepository: AudioStatusRepository
  val recitationTimer: RecitationTimer
}

/**
 * Silences the recitation when nobody can hear it, or when the app was left with Back. The remote's
 * Home button only covers the app, so then it plays on.
 */
class TvPlayback(private val application: Application) : AudioDeviceCallback(), ActivityLifecycleCallbacks {
  private val screens = mutableSetOf<Activity>()

  fun start() {
    application.registerActivityLifecycleCallbacks(this)
    application.getSystemService<AudioManager>()?.registerAudioDeviceCallback(this, null)
  }

  /** The cable was pulled, the TV was turned off or shows another input, or the headphones are gone. */
  override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
    if (removed.none { it.isSink && it.type in OUTPUTS }) return
    when (status()) {
      PlaybackStatus.PLAYING -> send(AudioService.ACTION_PAUSE)
      // it can't be paused yet, and mustn't start on its own later
      PlaybackStatus.PREPARING -> send(AudioService.ACTION_STOP)
      PlaybackStatus.PAUSED, null -> Unit
    }
  }

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
    screens += activity
  }

  override fun onActivityStopped(activity: Activity) {
    if (!activity.isFinishing) return
    screens -= activity
    if (screens.isNotEmpty()) return
    component.recitationTimer.turnOff()
    if (status() != null) send(AudioService.ACTION_STOP)
  }

  // a screen that the system took away to save memory wasn't left by anyone
  override fun onActivityDestroyed(activity: Activity) {
    screens -= activity
  }

  override fun onActivityStarted(activity: Activity) = Unit
  override fun onActivityResumed(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

  private val component get() = (application as QuranApplication).applicationComponent as TvPlaybackComponent

  /** Null when nothing is being recited. */
  private fun status(): PlaybackStatus? =
    (component.audioStatusRepository.audioPlaybackFlow.value as? AudioStatus.Playback)?.playbackStatus

  private fun send(action: String) {
    application.startService(Intent(application, AudioService::class.java).setAction(action))
  }

  private companion object {
    val OUTPUTS = setOf(
      AudioDeviceInfo.TYPE_HDMI,
      AudioDeviceInfo.TYPE_HDMI_ARC,
      AudioDeviceInfo.TYPE_HDMI_EARC,
      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
      AudioDeviceInfo.TYPE_BLE_HEADSET,
      AudioDeviceInfo.TYPE_BLE_SPEAKER,
      AudioDeviceInfo.TYPE_USB_HEADSET,
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
      AudioDeviceInfo.TYPE_WIRED_HEADSET
    )
  }
}
