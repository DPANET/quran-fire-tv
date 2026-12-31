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

/** What the reciter reads before it's the listener's turn. [FROM_START] is from the verse that they began at. */
enum class MemorizeRange { AYAH, LAST_TWO, FROM_START }

/** What's chosen in the list of options, which stays that way. [times] is how often the reciter reads, if at all. */
data class MemorizeOptions(
  val range: MemorizeRange = MemorizeRange.AYAH,
  val times: Int = 1,
  val isTextHidden: Boolean = false,
  val isWhite: Boolean = false,
  val isSlow: Boolean = false
) {
  val speed: Float get() = if (isSlow) SLOW else 1f

  /** It's their turn at once, and the reciter only reads when they're asked to. */
  val isReciterOff: Boolean get() = times == OFF

  /** What the reciter reads when they do. */
  val heard: MemorizeOptions get() = if (isReciterOff) copy(range = MemorizeRange.AYAH, times = 1) else this

  fun withNextRange(step: Int = 1) = copy(range = MemorizeRange.entries.next(range, step))

  fun withNextTimes(step: Int = 1) = copy(times = TIMES.next(times, step))

  private fun <T> List<T>.next(current: T, step: Int) = this[(indexOf(current) + step).mod(size)]

  companion object {
    const val UNTIL_STOPPED = 0
    const val OFF = -1
    private const val SLOW = 0.75f
    private val TIMES = listOf(OFF, 1, 2, 3, 5, 10, UNTIL_STOPPED)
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

/** The verse that somebody has come to in a sura, and the one that they [began] at. */
data class MemorizePlace(val verse: SuraAyah, val began: SuraAyah) {
  fun save(prefs: SharedPreferences) = prefs.edit { putString(keyOf(verse.sura), "${began.ayah}:${verse.ayah}") }

  companion object {
    private const val PLACE = "tvMemorizePlace"

    private fun keyOf(sura: Int) = "$PLACE$sura"

    fun of(sura: Int, prefs: SharedPreferences): MemorizePlace? {
      val (began, ayah) = prefs.getString(keyOf(sura), null)?.split(":")?.mapNotNull { it.toIntOrNull() }
        ?.takeIf { it.size == 2 && it[0] in 1..it[1] } ?: return null
      return MemorizePlace(SuraAyah(sura, ayah), SuraAyah(sura, began))
    }

    fun forget(sura: Int, prefs: SharedPreferences) = prefs.edit { remove(keyOf(sura)) }
  }
}

/**
 * Learning a sura one verse at a time: the reciter reads a verse a few times, and then it's the
 * turn of whoever is listening, for as long as they like. Without the reciter it's always their turn.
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

  /** The first verse of what's being learnt. Going back to before it moves it. */
  var began: SuraAyah? = null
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

  /** What was chosen when the reciter was asked the last time, which stays the same while the list of options is open. */
  private var asked by mutableStateOf(options)
  private val isAskedForMore: Boolean get() = asked.range != options.range || asked.times != options.times

  /** The verse is recited from memory, so only its number shows. */
  val isCovered: Boolean get() = isTurn && options.isTextHidden && !isRevealed

  /** How often they hear it, and which verses if these are more than the one to memorize. */
  val times: Int get() = asked.heard.times
  val rangeHeard: MemorizeRange?
    get() = asked.heard.range.takeIf { !isTurn && verse?.let { verse -> firstOf(verse, it) != verse } == true }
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
        if (isOpen && !isTurn && recited >= firstOf(last, asked.heard.range) && recited <= last) shown = recited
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

  /** Where they were in this sura, until they've come to its end. */
  fun placeIn(sura: Int): MemorizePlace? = MemorizePlace.of(sura, prefs)

  fun open(verse: SuraAyah, began: SuraAyah = verse) {
    if (isOpen) return
    isOpen = true
    this.began = began
    onOpenChange(true)
    listenTo(verse)
  }

  /** The screen was made anew, and what was heard goes on if it still does. */
  fun reopen(verse: SuraAyah, began: SuraAyah) {
    isOpen = true
    this.began = began
    this.verse = verse
    asked = options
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
      panel == MemorizePanel.OPTIONS -> {
        // begins again with what was chosen, or when they carry on
        if (isAskedForMore && !isTurn && (!isPaused || options.isReciterOff)) beginAgain()
        showButtons(TAG_MEMORIZE_OPTIONS)
      }
      panel == MemorizePanel.BUTTONS -> hideButtons()
      else -> close()
    }
  }

  fun actionFor(keyCode: Int, isLeftNext: Boolean): ReaderAction? = memorizeActionFor(keyCode, panel, isLeftNext)

  fun perform(action: ReaderAction) {
    when (action) {
      ReaderAction.CARRY_ON -> if (isTurn) carryOn() else pauseOrResume()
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

  fun next() = if (isLastOfSura) verse?.let { startOver(it.sura) } ?: Unit else move(1)

  private fun startOver(sura: Int) {
    began = SuraAyah(sura, 1)
    listenTo(SuraAyah(sura, 1))
  }

  fun previous() = move(-1)

  fun listenAgain() {
    verse?.let { listenTo(it, isAskedTo = true) }
  }

  /** What was hidden shows first, so that they can check it. */
  private fun carryOn() {
    if (isCovered) isRevealed = true else move(1)
  }

  /** With what was chosen since the reciter began. */
  private fun beginAgain() {
    if (options.isReciterOff) startTurn() else listenAgain()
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
    // the rest counts when the list is closed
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

  private fun listenTo(verse: SuraAyah, isAskedTo: Boolean = false) {
    startJob?.cancel()
    hideButtons()
    if (began.let { it == null || it.sura != verse.sura || it > verse }) began = verse
    asked = options
    val heard = options.heard
    val first = firstOf(verse, heard.range)
    this.verse = verse
    shown = first
    isTurn = false
    isPaused = false
    isRevealed = false
    timesPlayed = 1
    hasStarted = false
    if (options.isReciterOff && !isAskedTo) return startTurn()
    if (!player.playRange(first, verse, heard.times, heard.speed)) return startTurn()
    startJob = scope.launch {
      delay(START_MS)
      if (!hasStarted) startTurn()
    }
  }

  private fun firstOf(verse: SuraAyah, range: MemorizeRange): SuraAyah = when (range) {
    MemorizeRange.AYAH -> verse
    MemorizeRange.LAST_TWO -> SuraAyah(verse.sura, (verse.ayah - 1).coerceAtLeast(1))
    MemorizeRange.FROM_START -> began ?: verse
  }

  private fun startTurn() {
    if (!isOpen || isTurn) return
    startJob?.cancel()
    isTurn = true
    isPaused = false
    isRevealed = false
    shown = verse
    keepPlace()
    if (player.isActive) player.stop()
    // the buttons are for when they're asked for, but a screen reader needs something to be on
    if (isScreenReaderOn() && panel == MemorizePanel.NONE) showButtons() else restartHideTimer()
  }

  /** Only what they've had a turn at counts, and not a verse that was opened by mistake. */
  private fun keepPlace() {
    val verse = verse ?: return
    if (quranInfo.isLastOfSura(verse)) {
      MemorizePlace.forget(verse.sura, prefs)
    } else {
      MemorizePlace(verse, began ?: verse).save(prefs)
    }
  }

  private fun pauseOrResume() {
    when {
      // there would be no other way to end it
      options.times == MemorizeOptions.UNTIL_STOPPED && !isPaused -> startTurn()
      player.isPlaying -> player.pause()
      isAskedForMore -> beginAgain()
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
