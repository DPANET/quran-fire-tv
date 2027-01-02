package com.quran.labs.androidquran.tv

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.view.descendants
import com.quran.labs.androidquran.view.QuranPageLayout
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The paper behind light pages: one sheet over the whole screen, in the cream of the memorize screen, with a soft
 * satin shade. It is nowhere white, which glares on a TV. Two pages have the shade where they meet, as in a book.
 */
class LightSheet(private val isTwoPages: Boolean) : Drawable() {
  // dithered, as such a soft shade shows stripes otherwise
  private val shade = Paint(Paint.DITHER_FLAG)
  private val shines = List(if (isTwoPages) 2 else 1) { Paint(Paint.DITHER_FLAG) }

  override fun onBoundsChange(bounds: Rect) {
    if (bounds.isEmpty) return
    val width = bounds.width().toFloat()
    shade.shader = across(width) { x -> shaded(light(x)) }
    shines.forEachIndexed { index, paint ->
      val middle = if (!isTwoPages) 0.5f else if (index == 0) 0.5f - SHINE_FROM_SPINE else 0.5f + SHINE_FROM_SPINE
      // leaning a little, as light from a window does, and towards the spine on both pages
      val lean = if (!isTwoPages) LEAN else if (index == 0) -LEAN_OF_TWO else LEAN_OF_TWO
      val shineWidth = if (isTwoPages) SHINE_WIDTH / 2 else SHINE_WIDTH
      paint.shader = across(width) { x -> ColorUtils.setAlphaComponent(SHINE, (255 * bell(x - middle, shineWidth)).roundToInt()) }
        .apply {
          setLocalMatrix(Matrix().apply {
            setSkew(-lean * width / bounds.height(), 0f)
            postTranslate(lean * width / 2, 0f)
          })
        }
    }
  }

  /** How much of the light is left at [x], from 0 at the left of the screen to 1. */
  private fun light(x: Float): Float {
    if (!isTwoPages) return 1 - SPINE_SHADE * bell(x, 0.25f) - EDGE_SHADE * bell(1 - x, 0.22f)
    val fromSpine = abs(x - 0.5f)
    return 1 - SPINE_SHADE * bell(fromSpine, 0.085f) - EDGE_SHADE * bell(0.5f - fromSpine, 0.10f)
  }

  override fun draw(canvas: Canvas) {
    canvas.drawRect(bounds, shade)
    if (!isTwoPages) return canvas.drawRect(bounds, shines[0])
    val middle = bounds.exactCenterX()
    canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), middle, bounds.bottom.toFloat(), shines[0])
    canvas.drawRect(middle, bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), shines[1])
  }

  override fun setAlpha(alpha: Int) = Unit
  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity() = PixelFormat.OPAQUE

  companion object {
    private const val PAPER = 0xFFEFE9DD.toInt()
    /** The brightest that the sheet gets, which is the memorize screen's background. */
    const val SHINE = 0xFFF4EFE6.toInt()
    private const val SPINE_SHADE = 0.17f
    private const val EDGE_SHADE = 0.09f
    private const val SHINE_WIDTH = 0.30f
    private const val SHINE_FROM_SPINE = 0.27f
    private const val LEAN = 0.10f
    private const val LEAN_OF_TWO = 0.04f
    private const val STEPS = 64
    private const val GAMMA = 2.2f

    private fun bell(distance: Float, width: Float) = exp(-(distance / width).pow(2))

    private fun across(width: Float, color: (Float) -> Int) =
      LinearGradient(0f, 0f, width, 0f, IntArray(STEPS + 1) { color(it / STEPS.toFloat()) }, null, Shader.TileMode.CLAMP)

    /** The same paper with less light on it, so its colour never turns gray or yellow. */
    private fun shaded(light: Float): Int {
      val factor = light.pow(1 / GAMMA)
      return Color.rgb(
        (Color.red(PAPER) * factor).roundToInt(), (Color.green(PAPER) * factor).roundToInt(), (Color.blue(PAPER) * factor).roundToInt()
      )
    }

    /** Takes away the paper that the pages bring along, with the edges of a book beside it. */
    fun showThrough(pages: ViewGroup) = pages.descendants.filterIsInstance<QuranPageLayout>().forEach { page ->
      if (page.background != null) page.background = null
      // the edges are drawn by the page itself, outside of what it holds
      val content = page.getChildAt(0) ?: return@forEach
      val inside = Rect(content.left, 0, content.right, page.height)
      if (!inside.isEmpty && page.clipBounds != inside) page.clipBounds = inside
    }

    /** Gives the pages back their edges. Their paper comes back when they are drawn in another look. */
    fun hide(pages: ViewGroup) = pages.descendants.filterIsInstance<QuranPageLayout>().forEach { page ->
      if (page.clipBounds != null) page.clipBounds = null
    }

    /** Pages that are put together from lines have paper that can't be taken away. It is made white, and then multiplied. */
    fun blend(pages: View) = pages.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply {
      colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
        setScale(255f / Color.red(LINES_PAPER), 255f / Color.green(LINES_PAPER), 255f / Color.blue(LINES_PAPER), 1f)
      })
      xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    })

    /** The darkest part of their paper. */
    private const val LINES_PAPER = 0xFFF0EADF.toInt()
  }
}
