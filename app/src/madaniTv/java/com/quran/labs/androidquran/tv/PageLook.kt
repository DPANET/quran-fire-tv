package com.quran.labs.androidquran.tv

import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.Constants
import com.quran.mobile.feature.pagetheme.PageThemeConstants

/** The colours of the pages, in the order that the button goes through them. */
enum class PageLook(
  @StringRes val label: Int, @ColorInt val background: Int, @ColorInt private val text: Int, @ColorInt val names: Int
) {
  LIGHT(R.string.tv_page_light, Color.WHITE, Color.BLACK, 0xFF55636C.toInt()),

  /** White on black is tiring to read from a bright screen, so both are toned down. */
  SOFT_DARK(R.string.tv_page_soft_dark, 0xFF101314.toInt(), 0xFFE6E1D8.toInt(), 0xFF9AA4AB.toInt()),

  /** For a room without any other light. */
  NIGHT_DIM(R.string.tv_page_night_dim, Color.BLACK, 0xFFABA79F.toInt(), 0xFF6F767B.toInt());

  val isDark get() = this != LIGHT
  val next get() = entries[(ordinal + 1) % entries.size]

  /** Turns the gray on black that the pages are drawn in at night into the colours of this look. */
  fun applyTo(pages: View) {
    if (!isDark) return pages.setLayerType(View.LAYER_TYPE_NONE, null)
    fun row(channel: Int, of: (Int) -> Int) = FloatArray(5).also {
      it[channel] = (of(text) - of(background)) / DRAWN_TEXT.toFloat()
      it[4] = of(background).toFloat()
    }
    val matrix = row(0, Color::red) + row(1, Color::green) + row(2, Color::blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    pages.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(matrix) })
  }

  fun save(prefs: SharedPreferences) = prefs.edit(commit = true) {
    putString(
      Constants.PREF_PAGE_APPEARANCE,
      if (isDark) PageThemeConstants.PAGE_APPEARANCE_DARK else PageThemeConstants.PAGE_APPEARANCE_LIGHT
    )
    if (isDark) putBoolean(PREF_NIGHT_DIM, this@PageLook == NIGHT_DIM)
  }

  companion object {
    const val PREF_NIGHT_DIM = "tvNightDim"

    /** How bright the pages draw their text at night, which leaves room for a brighter verse. */
    const val DRAWN_TEXT = 180

    fun from(prefs: SharedPreferences, isNight: Boolean) = when {
      !isNight -> LIGHT
      prefs.getBoolean(PREF_NIGHT_DIM, false) -> NIGHT_DIM
      else -> SOFT_DARK
    }
  }
}

/** Covers the bright line at the side of a dark page. Between two pages a faint one stays. */
class DarkPageLine(private val isBetweenPages: Boolean, private val isDark: () -> Boolean) : Drawable() {
  private val paint = Paint()

  override fun draw(canvas: Canvas) {
    if (!isDark()) return
    val x = if (isBetweenPages) bounds.width() / 2f else 0f
    paint.color = Color.BLACK
    canvas.drawRect(x - 2, 0f, x + 2, bounds.height().toFloat(), paint)
    if (!isBetweenPages) return
    paint.color = FAINT
    canvas.drawRect(x - 1, 0f, x + 1, bounds.height().toFloat(), paint)
  }

  override fun setAlpha(alpha: Int) = Unit
  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity() = PixelFormat.TRANSLUCENT

  private companion object {
    const val FAINT = 0xFF222222.toInt()
  }
}
