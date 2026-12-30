package com.quran.labs.androidquran.tv

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The few icons that the phone app doesn't have. The rest come from it. */
object TvIcons {
  val List by lazy {
    icon("List", "M3 13h2v-2H3v2zm0 4h2v-2H3v2zm0-8h2V7H3v2zm4 4h14v-2H7v2zm0 4h14v-2H7v2zM7 7v2h14V7H7z")
  }

  /** The lines of a page that goes on below the screen. */
  val FullWidth by lazy {
    icon("FullWidth", "M2 4h20v17h-2V6H4v15H2zM6 9h12v2.5H6zM6 14h12v2.5H6z")
  }
  val WholePage by lazy {
    icon("WholePage", "M5 2h14v20H5zM7 4v16h10V4zM8.5 6h7v1.6h-7zM8.5 9.4h7v1.6h-7zM8.5 12.8h7v1.6h-7zM8.5 16.2h7v1.6h-7z", isEvenOdd = true)
  }

  val Star by lazy {
    icon(
      "Star",
      "M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"
    )
  }
  val StarBorder by lazy {
    icon(
      "StarBorder",
      "M22 9.24l-7.19-.62L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21 12 17.27 18.18 21l-1.63-7.03L22 9.24z" +
        "M12 15.4l-3.76 2.27 1-4.28-3.32-2.88 4.38-.38L12 6.1l1.71 4.04 4.38.38-3.32 2.88 1 4.28L12 15.4z",
      isEvenOdd = true
    )
  }
  val Headphones by lazy {
    icon(
      "Headphones",
      "M12 1a9 9 0 0 0-9 9v7c0 1.66 1.34 3 3 3h3v-8H5v-2a7 7 0 0 1 14 0v2h-4v8h3c1.66 0 3-1.34 3-3v-7a9 9 0 0 0-9-9z"
    )
  }
  val Timer by lazy {
    icon(
      "Timer",
      "M9 1h6v2H9zM19.03 7.39l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42A8.96 8.96 0 0 0 12 4a9 9 0 1 0 7.03 3.39z" +
        "M13 14h-2V8h2v6zm-1 6a7 7 0 1 1 0-14 7 7 0 0 1 0 14z",
      isEvenOdd = true
    )
  }
  val Globe by lazy {
    icon(
      "Globe",
      "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zm6.93 6h-2." +
        "95a15.65 15.65 0 0 0-1.38-3.56A8.03 8.03 0 0 1 18.92 8zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96h-3." +
        "82c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38a16.5 16.5 0 0" +
        " 0 0 4H4.26zm.82 2h2.95c.32 1.25.78 2.45 1.38 3.56A7.99 7.99 0 0 1 5.08 16zm2.95-8H5.08a7.99 7." +
        "99 0 0 1 4.33-3.56A15.65 15.65 0 0 0 8.03 8zM12 19.96A14.1 14.1 0 0 1 10.09 16h3.82A14.1 14.1 0" +
        " 0 1 12 19.96zM14.34 14H9.66a14.7 14.7 0 0 1 0-4h4.68a14.7 14.7 0 0 1 0 4zm.25 5.56c.6-1.11 1.0" +
        "6-2.31 1.38-3.56h2.95a8.03 8.03 0 0 1-4.33 3.56zM16.36 14a16.5 16.5 0 0 0 0-4h3.38a8.1 8.1 0 0 " +
        "1 0 4h-3.38z"
    )
  }

  val Memorize by lazy {
    icon(
      "Memorize",
      "M5 13.18v4L12 21l7-3.82v-4L12 17l-7-3.82zM12 3L1 9l11 6 9-4.91V17h2V9L12 3z"
    )
  }
  val SkipLeft by lazy {
    icon(
      "SkipLeft",
      "M6 6h2v12H6zM9.5 12l8.5 6V6z"
    )
  }
  val SkipRight by lazy {
    icon(
      "SkipRight",
      "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z"
    )
  }
  val Options by lazy {
    icon(
      "Options",
      "M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm" +
        "-6-4h2V7h4V5h-4V3h-2v6z"
    )
  }
  val Again by lazy {
    icon(
      "Again",
      "M12 5V1L7 6l5 5V7c3.31 0 6 2.69 6 6s-2.69 6-6 6-6-2.69-6-6H4c0 4.42 3.58 8 8 8s8-3.58 8-8-3.58-8" +
        "-8-8z"
    )
  }
  val ShowText by lazy {
    icon(
      "ShowText",
      "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12" +
        " 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.3" +
        "4 3-3-1.34-3-3-3z"
    )
  }
  val HideText by lazy {
    icon(
      "HideText",
      "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39" +
        "-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.0" +
        "8 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3." +
        "27 3 2 4.27z"
    )
  }

  // after closing a part, its next one has to start with an M: some TVs count an m from the wrong place
  private fun icon(name: String, path: String, isEvenOdd: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
      .addPath(
        addPathNodes(path),
        pathFillType = if (isEvenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
        fill = SolidColor(Color.Black)
      )
      .build()
}
