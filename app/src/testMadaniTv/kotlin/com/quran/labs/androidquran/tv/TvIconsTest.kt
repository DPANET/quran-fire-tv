package com.quran.labs.androidquran.tv

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.abs
import org.junit.Test

class TvIconsTest {
  /**
   * Android 11 doesn't go back to the start of a part when it's closed, which moves the next part if
   * that one's place is relative.
   */
  @Test
  fun `the parts of an icon are in the same place on every version of Android`() {
    val icons = TvIcons::class.java.methods.filter { it.returnType == ImageVector::class.java }
      .associate { it.name to it.invoke(TvIcons) as ImageVector }
    assertWithMessage("icons").that(icons.size).isAtLeast(7)
    icons.forEach { (name, icon) ->
      icon.root.filterIsInstance<VectorPath>().forEach { assertWithMessage(name).that(it.pathData.movesAfterClosing()).isFalse() }
    }
  }

  private fun List<PathNode>.movesAfterClosing(): Boolean {
    var x = 0f
    var y = 0f
    var startX = 0f
    var startY = 0f
    var isAway = false
    forEach {
      when (it) {
        is PathNode.MoveTo -> { x = it.x; y = it.y; startX = x; startY = y }
        is PathNode.RelativeMoveTo -> {
          if (isAway) return true
          x += it.dx; y += it.dy; startX = x; startY = y
        }
        is PathNode.LineTo -> { x = it.x; y = it.y }
        is PathNode.RelativeLineTo -> { x += it.dx; y += it.dy }
        is PathNode.HorizontalTo -> x = it.x
        is PathNode.RelativeHorizontalTo -> x += it.dx
        is PathNode.VerticalTo -> y = it.y
        is PathNode.RelativeVerticalTo -> y += it.dy
        is PathNode.CurveTo -> { x = it.x3; y = it.y3 }
        is PathNode.RelativeCurveTo -> { x += it.dx3; y += it.dy3 }
        is PathNode.ReflectiveCurveTo -> { x = it.x2; y = it.y2 }
        is PathNode.RelativeReflectiveCurveTo -> { x += it.dx2; y += it.dy2 }
        is PathNode.ArcTo -> { x = it.arcStartX; y = it.arcStartY }
        is PathNode.RelativeArcTo -> { x += it.arcStartDx; y += it.arcStartDy }
        else -> Unit
      }
      isAway = it is PathNode.Close && (abs(x - startX) > 0.05f || abs(y - startY) > 0.05f)
      if (it is PathNode.Close) { x = startX; y = startY }
    }
    return false
  }
}
