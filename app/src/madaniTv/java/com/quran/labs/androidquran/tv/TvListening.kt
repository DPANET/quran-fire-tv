package com.quran.labs.androidquran.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quran.data.model.SuraAyah
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class ListeningPanel { NONE, BUTTONS, TIMER }

/** What the listening view shows, and what the remote does in it. */
class TvListening(
  private val scope: CoroutineScope,
  private val player: TvPlayer,
  private val isDualPages: () -> Boolean,
  private val isScreenReaderOn: () -> Boolean,
  private val onOpenChange: (Boolean) -> Unit
) {
  var isOpen by mutableStateOf(false)
    private set
  var panel by mutableStateOf(ListeningPanel.NONE)
    private set
  var firstFocus by mutableStateOf(TAG_PLAY)
    private set

  /** Changes when the focus has to move although the same buttons stay. */
  var focusRequests by mutableIntStateOf(0)
    private set
  var verse by mutableStateOf<SuraAyah?>(null)
    private set
  var timerState by mutableStateOf(player.timer.state.value)
    private set
  val lastTimerChoice: TimerChoice get() = player.timer.lastChoice

  private var isPlaying = false
  private var hideJob: Job? = null

  fun start() {
    scope.launch {
      player.timer.state.collect {
        val isEnd = it.end != null && timerState.end == null
        timerState = it
        if (isOpen && isEnd) showButtons()
      }
    }
    scope.launch { player.verse.collect { verse = it } }
    scope.launch {
      var wasOn = true
      player.state.collectLatest { state ->
        val isPlayingNow = state is PlayerState.Active && state.isPlaying
        if (isPlayingNow != isPlaying) {
          isPlaying = isPlayingNow
          restartHideTimer()
        }
        if (state !is PlayerState.Stopped) {
          wasOn = true
        } else if (wasOn) {
          // the timer says a moment later whether it was the one that stopped it
          delay(SETTLE_MS)
          wasOn = false
          if (timerState.end == null) close()
        }
      }
    }
  }

  fun open() {
    if (isOpen) return
    verse = player.currentVerse ?: verse
    isOpen = true
    panel = if (timerState.end != null) ListeningPanel.BUTTONS else ListeningPanel.NONE
    firstFocus = TAG_PLAY
    onOpenChange(true)
  }

  fun close() {
    if (!isOpen) return
    hideJob?.cancel()
    if (timerState.end != null) player.timer.turnOff()
    isOpen = false
    panel = ListeningPanel.NONE
    onOpenChange(false)
  }

  fun onBack() {
    when {
      panel == ListeningPanel.TIMER -> showButtons(TAG_TIMER)
      panel == ListeningPanel.BUTTONS && timerState.end == null -> hideButtons()
      else -> close()
    }
  }

  fun actionFor(keyCode: Int): ReaderAction? =
    listeningActionFor(keyCode, hasButtons = panel != ListeningPanel.NONE, isEnded = timerState.end != null)

  fun perform(action: ReaderAction) {
    when (action) {
      ReaderAction.PLAY_OR_PAUSE -> pressPlay()
      ReaderAction.PLAY -> if (!player.isPlaying) pressPlay()
      ReaderAction.PAUSE -> if (player.isPlaying) pressPlay()
      ReaderAction.STOP -> if (player.isActive) player.stop() else close()
      ReaderAction.NEXT_RECITED_VERSE -> player.nextVerse()
      ReaderAction.PREVIOUS_RECITED_VERSE -> player.previousVerse()
      ReaderAction.SHOW_CONTROLS -> showButtons()
      ReaderAction.CLOSE_PANEL -> hideButtons()
      else -> Unit
    }
  }

  fun playOrPause() {
    when {
      timerState.end != null -> playNext()
      player.isPlaying -> player.pause()
      player.isActive -> player.resume()
    }
  }

  /** From the next verse, which is in the next sura when this one is finished. */
  fun playNext() {
    val end = timerState.end ?: return
    hideButtons()
    verse = player.playAfter(end, isDualPages())
  }

  fun playSuraAgain() {
    val end = timerState.end ?: return
    hideButtons()
    val first = SuraAyah(end.verse.sura, 1)
    verse = first
    player.playAgain(first, end, isDualPages())
  }

  fun showTimer() {
    panel = ListeningPanel.TIMER
    restartHideTimer()
  }

  fun chooseTimer(choice: TimerChoice) {
    player.timer.choose(choice)
    showButtons(TAG_TIMER)
  }

  /** Any press gives more time to use the buttons. */
  fun restartHideTimer() {
    hideJob?.cancel()
    // without a recitation there's nothing to watch, and a screen reader needs its time
    if (!isOpen || panel == ListeningPanel.NONE || !isPlaying || isScreenReaderOn()) return
    hideJob = scope.launch {
      delay(TvReaderActivity.HIDE_CONTROLS_MS)
      hideButtons()
    }
  }

  private fun pressPlay() {
    val isEnded = timerState.end != null
    playOrPause()
    if (!isEnded && panel != ListeningPanel.TIMER) showButtons()
  }

  private fun showButtons(focus: String = TAG_PLAY) {
    firstFocus = focus
    panel = ListeningPanel.BUTTONS
    focusRequests++
    restartHideTimer()
  }

  private fun hideButtons() {
    hideJob?.cancel()
    panel = ListeningPanel.NONE
  }

  private companion object {
    const val SETTLE_MS = 300L
  }
}
