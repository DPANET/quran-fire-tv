package com.quran.labs.androidquran.tv

import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ListView
import android.widget.ScrollView
import androidx.compose.ui.platform.AbstractComposeView
import androidx.recyclerview.widget.RecyclerView
import com.quran.labs.androidquran.R

/**
 * Draws a frame over whatever the remote is on. The phone's screens only tint it by a few percent,
 * which can't be seen from across a room.
 */
class FocusFrame private constructor(
  private val root: ViewGroup
) : Drawable(), ViewTreeObserver.OnPreDrawListener {
  private val density = root.resources.displayMetrics.density
  private val color = root.context.getColor(
    if (root.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) {
      R.color.tv_focus_on_dark
    } else {
      R.color.tv_focus_on_light
    }
  )
  private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 3 * density
    color = this@FocusFrame.color
  }
  private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = this@FocusFrame.color
    alpha = 0x14
  }
  private val target = Rect()
  private val visible = Rect()
  private val shape = RectF()

  override fun onPreDraw(): Boolean {
    if (!findTarget()) target.setEmpty()
    if (bounds != target) {
      bounds = target
      root.invalidate()
    }
    return true
  }

  private fun findTarget(): Boolean {
    val focused = root.findFocus() ?: return false
    if (root.isInTouchMode || !focused.isShown || !focused.getGlobalVisibleRect(visible)) return false
    val view: View = when {
      focused is ListView -> focused.selectedView ?: return false
      // the list itself, with nothing in it, or a page of text
      focused is RecyclerView || focused is ScrollView -> return false
      else -> focused
    }
    if (view.parent is AbstractComposeView) {
      // one view holds the whole screen, and knows which part has the focus
      view.getFocusedRect(target)
    } else {
      // counts how far the view's own text has scrolled, which is a long way in Arabic text fields
      view.getDrawingRect(target)
    }
    root.offsetDescendantRectToMyCoords(view, target)
    return target.intersect(visible)
  }

  override fun draw(canvas: Canvas) {
    if (bounds.isEmpty) return
    val inset = line.strokeWidth / 2
    shape.set(bounds)
    shape.inset(inset, inset)
    canvas.drawRoundRect(shape, 6 * density, 6 * density, fill)
    canvas.drawRoundRect(shape, 6 * density, 6 * density, line)
  }

  override fun setAlpha(alpha: Int) = Unit
  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

  companion object {
    fun of(root: ViewGroup): FocusFrame? = root.getTag(R.id.tv_focus_frame) as? FocusFrame

    fun addTo(root: ViewGroup) {
      if (of(root) != null) return
      val frame = FocusFrame(root)
      root.setTag(R.id.tv_focus_frame, frame)
      root.overlay.add(frame)
      root.viewTreeObserver.addOnPreDrawListener(frame)
    }
  }
}
