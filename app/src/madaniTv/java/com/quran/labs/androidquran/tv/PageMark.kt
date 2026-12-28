package com.quran.labs.androidquran.tv

import android.graphics.Canvas
import android.graphics.Paint
import androidx.recyclerview.widget.RecyclerView
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.ui.translation.TranslationAdapter
import com.quran.labs.androidquran.ui.translation.TranslationViewRow

/**
 * Marks the one of two translated pages that the remote is on: a line along its top, which stays while
 * it scrolls, and on light pages a stronger colour on the names of its suras.
 */
class PageMark(
  private val isNight: () -> Boolean,
  private val isInUse: (SuraAyah) -> Boolean
) : RecyclerView.ItemDecoration() {
  private val paint = Paint()

  override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
    val rows = parent.adapter as? TranslationAdapter ?: return
    val verse = rows.rowAt(0)?.ayahInfo ?: return
    if (!isInUse(SuraAyah(verse.sura, verse.ayah))) return

    val isNight = isNight()
    paint.color = parent.context.getColor(if (isNight) R.color.tv_focus_on_dark else R.color.tv_focus_on_light)
    // on dark pages this would hide the name, and the line is clear enough
    paint.alpha = if (isNight) 0 else NAME_ALPHA
    for (index in 0 until parent.childCount) {
      val child = parent.getChildAt(index)
      val row = rows.rowAt(parent.getChildAdapterPosition(child))
      if (row?.type == TranslationViewRow.Type.SURA_HEADER) {
        canvas.drawRect(
          child.left.toFloat(), child.top.toFloat(), child.right.toFloat(), child.bottom.toFloat(), paint
        )
      }
    }
    paint.alpha = 0xFF
    canvas.drawRect(0f, 0f, parent.width.toFloat(), LINE_DP * parent.resources.displayMetrics.density, paint)
  }

  private companion object {
    const val LINE_DP = 4
    const val NAME_ALPHA = 0x33
  }
}
