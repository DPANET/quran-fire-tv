package com.quran.labs.androidquran.tv

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class MemorizePanel { NONE, BUTTONS, OPTIONS }

/** What the reciter reads before it's the listener's turn. */
enum class MemorizeRange { AYAH, LAST_TWO, FROM_START }

/** What's chosen in the list of options, which stays that way. Without [times] the reciter goes on until stopped. */
data class MemorizeOptions(
  val range: MemorizeRange = MemorizeRange.AYAH,
  val times: Int = 1,
  val isTextHidden: Boolean = false,
  val isWhite: Boolean = false,
  val isSlow: Boolean = false
) {
  val speed: Float get() = if (isSlow) SLOW else 1f

  fun withNextRange() = copy(range = MemorizeRange.entries[(range.ordinal + 1) % MemorizeRange.entries.size])

  fun withNextTimes() = copy(times = TIMES[(TIMES.indexOf(times) + 1) % TIMES.size])

  companion object {
    const val UNTIL_STOPPED = 0
    private const val SLOW = 0.75f
    private val TIMES = listOf(1, 2, 3, 5, 10, UNTIL_STOPPED)
    private const val RANGE = "tvMemorizeRange"
    private const val COUNT = "tvMemorizeTimes"
    private const val HIDDEN = "tvMemorizeHidden"
    private const val WHITE = "tvMemorizeWhite"
    private const val SPEED = "tvMemorizeSlow"

    fun from(prefs: SharedPreferences) = MemorizeOptions(
      MemorizeRange.entries.firstOrNull { it.name == prefs.getString(RANGE, null) } ?: MemorizeRange.AYAH,
      prefs.getInt(COUNT, 1).takeIf { it in TIMES } ?: 1,
      prefs.getBoolean(HIDDEN, false),
      prefs.getBoolean(WHITE, false),
      prefs.getBoolean(SPEED, false)
    )
  }

  fun save(prefs: SharedPreferences) = prefs.edit {
    putString(RANGE, range.name)
    putInt(COUNT, times)
    putBoolean(HIDDEN, isTextHidden)
    putBoolean(WHITE, isWhite)
    putBoolean(SPEED, isSlow)
  }
}

/**
 * Learning a sura one verse at a time: the reciter reads a verse a few times, and then it's the
 * turn of whoever is listening, for as long as they like.
 */
class TvMemorize(
  private val scope: CoroutineScope,
  private val player: TvPlayer,
  private val prefs: SharedPreferences,
  private val quranInfo: QuranInfo,
  private val isScreenReaderOn: () -> Boolean,
  private val onEdge: (isFirst: Boolean) -> Unit,
  private val onOpenChange: (Boolean) -> Unit
) {
  var isOpen by mutableStateOf(false)
    private set
  var panel by mutableStateOf(MemorizePanel.NONE)
    private set
  var firstFocus by mutableStateOf(TAG_MEMORIZE_NEXT)
    private set

  /** The button that was used last, which the buttons open on. */
  var lastButton: String? = null

  /** Changes when the focus has to move although the same buttons stay. */
  var focusRequests by mutableIntStateOf(0)
    private set

  /** The verse to memorize. */
  var verse by mutableStateOf<SuraAyah?>(null)
    private set

  /** The verse on the screen, which can be an earlier one while the reciter reads several. */
  var shown by mutableStateOf<SuraAyah?>(null)
    private set
  var isTurn by mutableStateOf(false)
    private set
  var isPaused by mutableStateOf(false)
    private set
  var timesPlayed by mutableIntStateOf(1)
    private set
  var options by mutableStateOf(MemorizeOptions.from(prefs))
    private set
  private var isRevealed by mutableStateOf(false)

  /** The verse is recited from memory, so only its number shows. */
  val isCovered: Boolean get() = isTurn && options.isTextHidden && !isRevealed
  val isLastOfSura: Boolean get() = verse?.let(quranInfo::isLastOfSura) == true

  /** Whether the reciter has begun since the last time that they were asked to. */
  private var hasStarted = false
  private var isPlaying = false
  private var hideJob: Job? = null
  private var startJob: Job? = null

  fun start() {
    scope.launch {
      player.verse.collect { recited ->
        val last = verse ?: return@collect
        if (isOpen && !isTurn && recited >= firstOf(last) && recited <= last) shown = recited
      }
    }
    scope.launch { player.timesPlayed.collect { if (isOpen) timesPlayed = it } }
    scope.launch {
      player.state.collectLatest { state ->
        if (!isOpen) return@collectLatest
        val isPlayingNow = state is PlayerState.Active && state.isPlaying
        if (state is PlayerState.Active) isPaused = !state.isPlaying
        if (isPlayingNow != isPlaying) {
          isPlaying = isPlayingNow
          restartHideTimer()
        }
        if (state !is PlayerState.Stopped) {
          hasStarted = true
        } else if (hasStarted && !isTurn) {
          // it also stops for a moment on its way to something else
          delay(SETTLE_MS)
          startTurn()
        }
      }
    }
  }

  fun open(verse: SuraAyah) {
    if (isOpen) return
    isOpen = true
    onOpenChange(true)
    listenTo(verse)
  }

  /** The screen was made anew, and what was heard goes on if it still does. */
  fun reopen(verse: SuraAyah) {
    isOpen = true
    this.verse = verse
    shown = verse
    onOpenChange(true)
    if (player.isActive) hasStarted = true else startTurn()
  }

  fun close() {
    if (!isOpen) return
    hideJob?.cancel()
    startJob?.cancel()
    isOpen = false
    isTurn = false
    panel = MemorizePanel.NONE
    player.stop()
    onOpenChange(false)
    shown = null
  }

  fun onBack() {
    when {
      panel == MemorizePanel.OPTIONS -> showButtons(TAG_MEMORIZE_OPTIONS)
      panel == MemorizePanel.BUTTONS -> hideButtons()
      else -> close()
    }
  }

  fun actionFor(keyCode: Int, isLeftNext: Boolean): ReaderAction? = memorizeActionFor(keyCode, panel, isLeftNext)

  fun perform(action: ReaderAction) {
    when (action) {
      ReaderAction.PLAY_OR_PAUSE -> if (isTurn) listenAgain() else pauseOrResume()
      ReaderAction.PLAY -> if (isTurn) listenAgain() else if (isPaused) pauseOrResume()
      ReaderAction.PAUSE -> if (!isTurn && !isPaused) pauseOrResume()
      ReaderAction.STOP -> if (isTurn) close() else startTurn()
      ReaderAction.NEXT_RECITED_VERSE -> move(1)
      ReaderAction.PREVIOUS_RECITED_VERSE -> move(-1)
      ReaderAction.SHOW_CONTROLS -> showButtons()
      ReaderAction.CLOSE_PANEL -> hideButtons()
      else -> Unit
    }
  }

  fun next() = if (isLastOfSura) verse?.let { listenTo(SuraAyah(it.sura, 1)) } ?: Unit else move(1)

  fun previous() = move(-1)

  fun listenAgain() {
    verse?.let(::listenTo)
  }

  /** Showing it is only for this verse, and hiding it for the next ones too. */
  fun toggleText() {
    if (isCovered) {
      isRevealed = true
    } else {
      isRevealed = false
      change(options.copy(isTextHidden = true))
    }
  }

  fun showOptions() {
    panel = MemorizePanel.OPTIONS
    restartHideTimer()
  }

  fun change(changed: MemorizeOptions) {
    if (changed.isTextHidden != options.isTextHidden) isRevealed = false
    val isSpeedChange = changed.isSlow != options.isSlow
    options = changed
    changed.save(prefs)
    // the rest counts from the next time that the reciter begins
    if (isSpeedChange && player.isActive) player.setSpeed(changed.speed)
  }

  /** The app isn't on the screen any more. */
  fun pause() {
    if (isOpen && player.isPlaying) player.pause()
  }

  /** Any press gives more time to use the buttons. */
  fun restartHideTimer() {
    hideJob?.cancel()
    if (!isOpen || panel != MemorizePanel.BUTTONS || !isPlaying && !isTurn || isScreenReaderOn()) return
    hideJob = scope.launch {
      delay(TvReaderActivity.HIDE_CONTROLS_MS)
      hideButtons()
    }
  }

  private fun move(direction: Int) {
    val from = verse ?: return
    val ayah = from.ayah + direction
    when {
      ayah < 1 -> onEdge(true)
      ayah > quranInfo.getNumberOfAyahs(from.sura) -> onEdge(false)
      else -> listenTo(SuraAyah(from.sura, ayah))
    }
  }

  private fun listenTo(verse: SuraAyah) {
    startJob?.cancel()
    hideButtons()
    val first = firstOf(verse)
    this.verse = verse
    shown = first
    isTurn = false
    isPaused = false
    isRevealed = false
    timesPlayed = 1
    hasStarted = false
    if (!player.playRange(first, verse, options.times, options.speed)) return startTurn()
    startJob = scope.launch {
      delay(START_MS)
      if (!hasStarted) startTurn()
    }
  }

  private fun firstOf(verse: SuraAyah): SuraAyah = when (options.range) {
    MemorizeRange.AYAH -> verse
    MemorizeRange.LAST_TWO -> SuraAyah(verse.sura, (verse.ayah - 1).coerceAtLeast(1))
    MemorizeRange.FROM_START -> SuraAyah(verse.sura, 1)
  }

  private fun startTurn() {
    if (!isOpen || isTurn) return
    startJob?.cancel()
    isTurn = true
    isPaused = false
    isRevealed = false
    shown = verse
    if (player.isActive) player.stop()
    // the buttons are for when they're asked for, but a screen reader needs something to be on
    if (isScreenReaderOn() && panel == MemorizePanel.NONE) showButtons() else restartHideTimer()
  }

  private fun pauseOrResume() {
    when {
      // there would be no other way to end it
      options.times == MemorizeOptions.UNTIL_STOPPED && !isPaused -> startTurn()
      player.isPlaying -> player.pause()
      player.isActive -> player.resume()
    }
  }

  private fun showButtons(focus: String = lastButton ?: if (isCovered) TAG_MEMORIZE_TEXT else TAG_MEMORIZE_NEXT) {
    firstFocus = focus
    panel = MemorizePanel.BUTTONS
    focusRequests++
    restartHideTimer()
  }

  private fun hideButtons() {
    hideJob?.cancel()
    panel = MemorizePanel.NONE
  }

  private companion object {
    const val SETTLE_MS = 300L
    const val START_MS = 2_000L
  }
}
