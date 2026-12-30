package com.quran.labs.androidquran.tv

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.service.AudioService
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the timer's list offers, in its order. [minutes] is null for the ones that don't count time. */
enum class TimerChoice(val minutes: Int?) {
  OFF(null),
  MINUTES_15(15),
  MINUTES_30(30),
  MINUTES_45(45),
  MINUTES_60(60),
  END_OF_SURA(null)
}

/** Where the timer stopped the recitation, and how it was being recited. */
data class TimerEnd(val verse: SuraAyah, val isEndOfSura: Boolean, val repeat: Int, val speed: Float)

/** With an [end], [choice] is what applies when the recitation carries on. */
data class TimerState(
  val choice: TimerChoice = TimerChoice.OFF,
  val leftMs: Long = 0,
  val end: TimerEnd? = null
) {
  /** Rounded up, so the last minute shows as 1, and so does the time until the last verse is over. */
  val minutesLeft: Int get() = ((leftMs + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(1)
}

internal const val MINUTE_MS = 60_000L

/**
 * Stops the recitation after a while or at the end of a sura, and never in the middle of a verse.
 *
 * It belongs to the app and not to a screen, since the recitation goes on after the Home button and
 * behind the screensaver. The phone's service does the stopping: it's told which verse is the last.
 */
@SingleIn(AppScope::class)
class RecitationTimer @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val statusRepository: AudioStatusRepository,
  private val quranInfo: QuranInfo
) {
  private val scope = MainScope()
  private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(context) }
  private val internalState = MutableStateFlow(TimerState())
  val state: StateFlow<TimerState> = internalState.asStateFlow()

  /** The choice that the list opens on when the timer is off. */
  val lastChoice: TimerChoice
    get() = TimerChoice.entries.firstOrNull { it.name == prefs.getString(PREF_LAST_CHOICE, null) }
      ?: TimerChoice.MINUTES_30

  private val playback get() = statusRepository.audioPlaybackFlow.value as? AudioStatus.Playback
  private var last: AudioStatus.Playback? = null

  /** Someone memorizes a few verses, which the recitation has to stay within. The timer is off then. */
  var hasRange = false

  /** The time is up, and the verse that's being recited is the last one. */
  private var isLastVerse = false

  /** The repeats of a verse, which end when the time is up and return if the timer is turned off then. */
  private var repeat = 0
  private var countedUntil = 0L
  private var countdown: Job? = null
  private var forgetJob: Job? = null

  init {
    scope.launch { statusRepository.audioPlaybackFlow.collect(::onStatus) }
  }

  fun choose(choice: TimerChoice) {
    if (choice != TimerChoice.OFF) prefs.edit { putString(PREF_LAST_CHOICE, choice.name) }
    isLastVerse = false
    countdown?.cancel()
    internalState.update { it.copy(choice = choice, leftMs = choice.durationMs) }
    if (internalState.value.end == null) playback?.let(::applyTo)
  }

  /** The recitation carries on after the timer ended it, with the same timer. */
  fun startAgain() {
    isLastVerse = false
    internalState.update { it.copy(leftMs = it.choice.durationMs, end = null) }
    forgetLater()
  }

  /** Someone stopped the recitation, or is done with what the timer said at its end. */
  fun turnOff() {
    isLastVerse = false
    countdown?.cancel()
    forgetJob?.cancel()
    internalState.value = TimerState()
  }

  /**
   * Prepares for going on to the next verse. Returns false when there is none before the timer ends
   * the recitation, and then it's over.
   */
  fun allowNext(): Boolean {
    val status = playback ?: return true
    val verse = status.currentAyah
    if (internalState.value.choice == TimerChoice.END_OF_SURA && quranInfo.isLastOfSura(verse)) return false
    if (isLastVerse) quranInfo.verseAfter(verse).let { limit(status.audioRequest, it, it) }
    return true
  }

  fun allowPrevious() {
    val status = playback ?: return
    // the service may start the same verse again, and that has to stay within the limits too
    if (isLastVerse) limit(status.audioRequest, quranInfo.verseBefore(status.currentAyah), status.currentAyah)
  }

  private fun onStatus(status: AudioStatus) {
    if (status is AudioStatus.Playback) {
      if (internalState.value.end != null) startAgain()
      forgetJob?.cancel()
      last = status
      applyTo(status)
    } else {
      countdown?.cancel()
      val stopped = last ?: return
      last = null
      val choice = internalState.value.choice
      val isEndOfSura = choice == TimerChoice.END_OF_SURA && quranInfo.isLastOfSura(stopped.currentAyah)
      if (isLastVerse || isEndOfSura) {
        isLastVerse = false
        val request = stopped.audioRequest
        val end = TimerEnd(
          stopped.currentAyah, isEndOfSura,
          repeat = if (isEndOfSura) request.repeatInfo else repeat,
          speed = request.playbackSpeed
        )
        internalState.update { it.copy(leftMs = choice.durationMs, end = end) }
      } else {
        forgetLater()
      }
    }
  }

  private fun applyTo(status: AudioStatus.Playback) {
    val request = status.audioRequest
    val verse = status.currentAyah
    when {
      isLastVerse -> if (!request.enforceBounds) endAfter(status)

      internalState.value.choice == TimerChoice.END_OF_SURA -> {
        val start = SuraAyah(verse.sura, 1)
        val end = SuraAyah(verse.sura, quranInfo.getNumberOfAyahs(verse.sura))
        if (!request.enforceBounds || request.start != start || request.end != end) {
          send(request.copy(start = start, end = end, repeatInfo = repeatOf(request), enforceBounds = true))
        } else {
          repeat = 0
        }
      }

      // nothing else on the TV limits a recitation
      request.enforceBounds && !hasRange -> send(request.copy(repeatInfo = repeatOf(request), enforceBounds = false))

      else -> repeat = 0
    }
    count(isOn = status.playbackStatus == PlaybackStatus.PLAYING && !isLastVerse)
  }

  /** The verse that was going to be the last one gets its repeats back. */
  private fun repeatOf(request: AudioRequest) =
    if (request.enforceBounds && request.repeatInfo == 0) repeat else request.repeatInfo

  /** Only time that something is being recited counts. */
  private fun count(isOn: Boolean) {
    if (countdown?.isActive == true) {
      spend()
      countdown?.cancel()
    }
    if (!isOn || internalState.value.choice.minutes == null) return
    countedUntil = SystemClock.elapsedRealtime()
    countdown = scope.launch {
      while (internalState.value.leftMs > 0) {
        val left = internalState.value.leftMs
        // wakes up only when the minutes that are shown change
        delay((left - 1) % MINUTE_MS + 1)
        spend()
      }
      isLastVerse = true
      playback?.let(::endAfter)
    }
  }

  private fun spend() {
    val now = SystemClock.elapsedRealtime()
    val spent = now - countedUntil
    countedUntil = now
    internalState.update { it.copy(leftMs = (it.leftMs - spent).coerceAtLeast(0)) }
  }

  private fun endAfter(status: AudioStatus.Playback) {
    repeat = status.audioRequest.repeatInfo
    limit(status.audioRequest, status.currentAyah, status.currentAyah)
  }

  private fun limit(request: AudioRequest, start: SuraAyah, end: SuraAyah) =
    send(request.copy(start = start, end = end, repeatInfo = 0, rangeRepeatInfo = 0, enforceBounds = true))

  private fun send(request: AudioRequest) {
    context.startService(
      Intent(context, AudioService::class.java)
        .setAction(AudioService.ACTION_UPDATE_SETTINGS)
        .putExtra(AudioService.EXTRA_PLAY_INFO, request)
    )
  }

  /** Something else ended the recitation. The timer waits for it to be started again, but not for a day. */
  private fun forgetLater() {
    forgetJob?.cancel()
    if (internalState.value.choice == TimerChoice.OFF) return
    forgetJob = scope.launch {
      delay(FORGET_MS)
      turnOff()
    }
  }

  private val TimerChoice.durationMs: Long get() = (minutes ?: 0) * MINUTE_MS

  internal companion object {
    const val FORGET_MS = 10 * MINUTE_MS
    private const val PREF_LAST_CHOICE = "tvTimerLast"
  }
}

private const val LAST_SURA = 114

internal fun QuranInfo.isLastOfSura(verse: SuraAyah) = verse.ayah >= getNumberOfAyahs(verse.sura)

/** After the last sura comes the first one. Leaves out the [missing] ones. */
internal fun suraAfter(sura: Int, missing: Set<Int> = emptySet()): Int =
  generateSequence(sura % LAST_SURA + 1) { it % LAST_SURA + 1 }.first { it !in missing }

internal fun QuranInfo.verseAfter(verse: SuraAyah, missing: Set<Int> = emptySet()): SuraAyah =
  if (isLastOfSura(verse)) SuraAyah(suraAfter(verse.sura, missing), 1) else SuraAyah(verse.sura, verse.ayah + 1)

private fun QuranInfo.verseBefore(verse: SuraAyah): SuraAyah = when {
  verse.ayah > 1 -> SuraAyah(verse.sura, verse.ayah - 1)
  verse.sura > 1 -> SuraAyah(verse.sura - 1, getNumberOfAyahs(verse.sura - 1))
  else -> verse
}
