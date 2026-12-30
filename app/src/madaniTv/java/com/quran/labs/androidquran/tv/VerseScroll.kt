package com.quran.labs.androidquran.tv

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ViewConfigurationCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.ui.translation.TranslationAdapter
import com.quran.labs.androidquran.ui.translation.TranslationViewRow
import kotlin.math.max
import kotlin.math.min

/**
 * Keeps count of how far a page at full width has moved within a verse that's longer than the screen, since
 * the remote has nothing else to scroll with.
 */
class LongVerse {
  private var hiddenAbove = 0

  fun reset() {
    hiddenAbove = 0
  }

  /** How many lines to move by, or 0 if the verse has nothing more to show in this [direction]. */
  fun linesToMove(verseLines: Int, linesOnScreen: Int, direction: Int): Int {
    val hiddenBelow = verseLines - linesOnScreen - hiddenAbove
    // one line stays on the screen, to carry on reading from
    val step = min((linesOnScreen - 1).coerceAtLeast(1), if (direction > 0) hiddenBelow else hiddenAbove)
    if (step <= 0) return 0
    hiddenAbove += direction * step
    return direction * step
  }
}

/** One line of a verse on its page, from top to bottom. */
data class VerseRow(val top: Float, val bottom: Float)

/** What the screen shows of a page that scrolls, with a [margin] above and below that a TV can cut off. */
class PageWindow(private val scrollY: Int, private val height: Int, private val longestScroll: Int, private val margin: Int) {

  fun fits(rows: List<VerseRow>): Boolean = rows.last().bottom - rows.first().top <= height - 2 * margin

  fun startOf(rows: List<VerseRow>): Int = (rows.first().top - margin).toInt().coerceIn(0, longestScroll)

  /**
   * Where to go for more of a verse that doesn't fit, or null if there's no more in this [direction]. The line
   * at the end of what was read stays on the screen, to carry on from.
   */
  fun next(rows: List<VerseRow>, direction: Int): Int? {
    if (fits(rows)) return null
    val top = scrollY + margin
    val bottom = scrollY + height - margin
    val target = if (direction > 0) {
      val end = rows.last().bottom + margin - height
      min(rows.lastOrNull { it.bottom <= bottom }?.let { it.top - margin } ?: end, end)
    } else {
      val start = rows.first().top - margin
      max(rows.firstOrNull { it.top >= top }?.let { it.bottom + margin - height } ?: start, start)
    }.toInt().coerceIn(0, longestScroll)
    return target.takeIf { (it - scrollY) * direction > 1 }
  }
}

/** Scrolls what's under the middle of this view, as a mouse wheel would. */
fun View.scrollMiddleBy(pixels: Float) {
  val now = SystemClock.uptimeMillis()
  val pointer = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
  val coords = MotionEvent.PointerCoords().apply {
    x = width / 2f
    y = height / 2f
    setAxisValue(
      MotionEvent.AXIS_VSCROLL, -pixels / ViewConfigurationCompat.getScaledVerticalScrollFactor(ViewConfiguration.get(context), context)
    )
  }
  val event = MotionEvent.obtain(
    now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(pointer), arrayOf(coords),
    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
  )
  dispatchGenericMotionEvent(event)
  event.recycle()
}

/**
 * Shows more of a translated verse that's longer than the list. Returns false if there's no more of
 * it in this [direction].
 */
fun RecyclerView.scrollWithinVerse(verse: SuraAyah, direction: Int): Boolean {
  val rows = adapter as? TranslationAdapter ?: return false
  val layout = layoutManager as? LinearLayoutManager ?: return false
  val positions = (0 until rows.itemCount).filter {
    val row = rows.rowAt(it)
    row != null && row.ayahInfo.sura == verse.sura && row.ayahInfo.ayah == verse.ayah &&
      row.type != TranslationViewRow.Type.SPACER
  }
  if (positions.isEmpty() || !canScrollVertically(direction)) return false

  val hasMore = if (direction > 0) {
    val end = layout.findViewByPosition(positions.last())
    if (end != null) end.bottom > height else positions.last() > layout.findLastVisibleItemPosition()
  } else {
    val start = layout.findViewByPosition(positions.first())
    if (start != null) start.top < 0 else positions.first() < layout.findFirstVisibleItemPosition()
  }
  if (hasMore && scrollState == RecyclerView.SCROLL_STATE_IDLE) smoothScrollBy(0, direction * height * 3 / 4)
  return hasMore
}
