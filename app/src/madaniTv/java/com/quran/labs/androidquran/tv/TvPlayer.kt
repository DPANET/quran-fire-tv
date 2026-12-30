package com.quran.labs.androidquran.tv

import android.content.Context
import android.content.Intent
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.feature.reading.presenter.AudioPresenter
import com.quran.labs.androidquran.feature.reading.presenter.AudioPresenterScreen
import com.quran.labs.androidquran.service.AudioService
import com.quran.labs.androidquran.service.QuranDownloadService
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.common.download.DownloadConstants
import com.quran.mobile.common.download.DownloadInfo
import com.quran.mobile.common.download.DownloadInfoStreams
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface PlayerState {
  data object Stopped : PlayerState

  /** Getting ready, or downloading what the recitation needs. */
  data class Loading(val percent: Int? = null) : PlayerState
  data class Active(val isPlaying: Boolean, val repeat: Int, val speed: Float) : PlayerState
}

/** Recitation for the TV reader, played by the phone app's own service. */
class TvPlayer @Inject constructor(
  private val presenter: AudioPresenter,
  internal val statusRepository: AudioStatusRepository,
  private val qariManager: CurrentQariManager,
  private val downloads: DownloadInfoStreams,
  private val audioUtils: AudioUtils,
  private val quranInfo: QuranInfo,
  private val settings: QuranSettings,
  private val quranDisplayData: QuranDisplayData,
  internal val timer: RecitationTimer
) : AudioPresenterScreen {
  private lateinit var context: Context
  private var onStarting: () -> Unit = {}
  private var onError: (String) -> Unit = {}
  private val loading = MutableStateFlow<PlayerState.Loading?>(null)
  private var isWaitingForDownload = false

  val state: Flow<PlayerState> = combine(statusRepository.audioPlaybackFlow, loading) { status, loading ->
    when {
      loading != null -> loading
      status !is AudioStatus.Playback -> PlayerState.Stopped
      status.playbackStatus == PlaybackStatus.PREPARING -> PlayerState.Loading()
      else -> PlayerState.Active(
        isPlaying = status.playbackStatus == PlaybackStatus.PLAYING,
        repeat = status.audioRequest.repeatInfo,
        speed = status.audioRequest.playbackSpeed
      )
    }
  }

  val verse: Flow<SuraAyah> = statusRepository.audioPlaybackFlow
    .filterIsInstance<AudioStatus.Playback>()
    .map { it.currentAyah }

  /** How often the verses of [playRange] were started, with this time. */
  val timesPlayed: Flow<Int> = statusRepository.audioPlaybackFlow
    .filterIsInstance<AudioStatus.Playback>()
    .map { it.rangePlayedTimes }

  val currentVerse: SuraAyah? get() = playback?.currentAyah
  val isActive: Boolean get() = playback != null
  val isPlaying: Boolean get() = playback?.playbackStatus == PlaybackStatus.PLAYING

  private val playback get() = statusRepository.audioPlaybackFlow.value as? AudioStatus.Playback

  fun start(
    context: Context,
    scope: CoroutineScope,
    onStarting: () -> Unit,
    onError: (String) -> Unit
  ) {
    this.context = context
    this.onStarting = onStarting
    this.onError = onError
    scope.launch {
      var last: AudioStatus.Playback? = null
      statusRepository.audioPlaybackFlow.collect {
        if (it is AudioStatus.Playback) {
          loading.value = null
        } else {
          // it had come to a sura that the reciter doesn't have
          last?.let { was -> if (isMissing(was.currentAyah, was.audioRequest.qari)) sayMissing(was.currentAyah) }
        }
        last = it as? AudioStatus.Playback
      }
    }
    scope.launch {
      // the service reports nothing if it can't start, and the player mustn't look busy forever
      loading.collectLatest {
        if (it != null && !isWaitingForDownload) {
          delay(START_TIMEOUT_MS)
          loading.value = null
        }
      }
    }
    scope.launch { downloads.downloadInfoStream().collect { onDownload(it, onError) } }
  }

  private fun onDownload(info: DownloadInfo, onError: (String) -> Unit) {
    if (!isWaitingForDownload) return
    if (info !is DownloadInfo.DownloadEvent || info.type != QuranDownloadService.DOWNLOAD_TYPE_AUDIO) return
    when (info) {
      is DownloadInfo.FileDownloadProgress ->
        loading.value = PlayerState.Loading(info.progress.takeIf { it in 0..100 })
      is DownloadInfo.DownloadBatchSuccess -> {
        isWaitingForDownload = false
        // plays, or downloads the next thing that's missing
        presenter.onDownloadSuccess()
      }
      is DownloadInfo.DownloadBatchError -> {
        isWaitingForDownload = false
        loading.value = null
        if (info.errorId != DownloadConstants.ERROR_CANCELLED) onError(context.getString(info.errorResource))
      }
      else -> Unit
    }
  }

  fun bind() = presenter.bind(this)

  fun unbind() = presenter.unbind(this)

  /** Carries on after what the timer ended, the way it was being recited. Returns where it starts. */
  fun playAfter(end: TimerEnd, isDualPages: Boolean): SuraAyah =
    quranInfo.verseAfter(end.verse, MissingSuras.of(qariManager.currentQari().id)).also { playAgain(it, end, isDualPages) }

  fun playAgain(from: SuraAyah, end: TimerEnd, isDualPages: Boolean) {
    timer.startAgain()
    play(from, isDualPages, end.repeat, end.speed)
  }

  /** The sura that [playAfter] starts with when [verse] is the last one of its own. */
  fun suraAfter(verse: SuraAyah): Int = suraAfter(verse.sura, MissingSuras.of(qariManager.currentQari().id))

  fun play(
    from: SuraAyah,
    isDualPages: Boolean,
    repeat: Int = playback?.audioRequest?.repeatInfo ?: 0,
    speed: Float = playback?.audioRequest?.playbackSpeed ?: 1f
  ) {
    val page = quranInfo.getPageFromSuraAyah(from.sura, from.ayah)
    // two pages start with the right one
    val firstPage = if (isDualPages) {
      quranInfo.getPageFromPosition(quranInfo.getPositionFromPage(page, true), true)
    } else {
      page
    }
    val wanted = audioUtils.getLastAyahToPlay(from, firstPage, settings.preferredDownloadAmount, isDualPages) ?: return
    val qari = QariItem.fromQari(context, qariManager.currentQari())
    if (isMissing(from, qari)) {
      stop()
      sayMissing(from)
      return
    }
    timer.hasRange = false
    present(from, MissingSuras.endBefore(qari.id, from, wanted, quranInfo), qari, repeat, 0, false, speed)
  }

  /** Recites some verses of a sura [times] over, or with 0 until it's stopped. Returns false if it can't. */
  fun playRange(from: SuraAyah, to: SuraAyah, times: Int, speed: Float): Boolean {
    timer.turnOff()
    val qari = QariItem.fromQari(context, qariManager.currentQari())
    if (isMissing(from, qari)) {
      stop()
      sayMissing(from)
      return false
    }
    timer.hasRange = true
    present(from, to, qari, 0, times - 1, true, speed)
    return true
  }

  private fun present(
    from: SuraAyah, to: SuraAyah, qari: QariItem, repeat: Int, rangeRepeat: Int, isLimited: Boolean, speed: Float
  ) {
    // they may be gone, for example after the reciter's files were removed
    qari.databaseName?.let { name ->
      audioUtils.getLocalQariUrl(qari)?.let { RecitationTimings.install(context, it, name) }
    }
    presenter.play(
      from,
      to,
      qari,
      verseRepeat = repeat,
      rangeRepeat = rangeRepeat,
      enforceRange = isLimited,
      playbackSpeed = speed,
      shouldStream = settings.shouldStream()
    )
  }

  private fun isMissing(verse: SuraAyah, qari: QariItem) = verse.sura in MissingSuras.of(qari.id)

  private fun sayMissing(verse: SuraAyah) = onError(
    context.getString(R.string.tv_sura_missing, quranDisplayData.getSuraName(context, verse.sura, true))
  )

  fun pause() = send(AudioService.ACTION_PAUSE)

  fun resume() = send(AudioService.ACTION_PLAYBACK)

  fun nextVerse() = send(if (timer.allowNext()) AudioService.ACTION_SKIP else AudioService.ACTION_STOP)

  fun previousVerse() {
    timer.allowPrevious()
    send(AudioService.ACTION_REWIND)
  }

  fun stop() {
    timer.turnOff()
    if (isWaitingForDownload) {
      isWaitingForDownload = false
      context.startService(
        Intent(context, QuranDownloadService::class.java)
          .setAction(QuranDownloadService.ACTION_CANCEL_DOWNLOADS)
      )
    }
    loading.value = null
    if (isActive) send(AudioService.ACTION_STOP)
  }

  fun changeRepeat() = update { it.copy(repeatInfo = REPEATS.after(it.repeatInfo)) }

  fun changeSpeed() = update { it.copy(playbackSpeed = SPEEDS.after(it.playbackSpeed)) }

  fun setSpeed(speed: Float) = update { it.copy(playbackSpeed = speed) }

  private fun <T> List<T>.after(value: T): T = this[(indexOf(value) + 1) % size]

  private fun update(change: (AudioRequest) -> AudioRequest) {
    val request = playback?.audioRequest ?: return
    context.startService(
      audioUtils.getAudioIntent(context, AudioService.ACTION_UPDATE_SETTINGS)
        .putExtra(AudioService.EXTRA_PLAY_INFO, change(request))
    )
  }

  private fun send(action: String) {
    context.startService(audioUtils.getAudioIntent(context, action))
  }

  override fun handlePlayback(request: AudioRequest?) {
    loading.value = PlayerState.Loading()
    onStarting()
    context.startService(
      audioUtils.getAudioIntent(context, AudioService.ACTION_PLAYBACK)
        .putExtra(AudioService.EXTRA_PLAY_INFO, request)
    )
  }

  /** The phone asks first when it isn't on Wi-Fi. A TV has no mobile data to save. */
  override fun handleRequiredDownload(downloadIntent: Intent?) = proceedWithDownload(downloadIntent)

  override fun proceedWithDownload(downloadIntent: Intent?) {
    isWaitingForDownload = true
    loading.value = PlayerState.Loading()
    context.startService(downloadIntent)
  }

  override fun getString(resId: Int): String = context.getString(resId)

  private companion object {
    const val START_TIMEOUT_MS = 20_000L

    // the same choices as the phone's player
    val REPEATS = listOf(0, 1, 2, 3, -1)
    val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f)
  }
}
