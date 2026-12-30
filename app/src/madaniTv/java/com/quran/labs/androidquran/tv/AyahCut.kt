package com.quran.labs.androidquran.tv

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Whose letters they are, while one verse is shown out of its page. */
internal enum class InkOwner { AYAH, BEFORE, HIDDEN }

/** A part of a line of the page, usually a word, and whose it is. */
internal class InkPlace(
  val owner: InkOwner, val line: Int, val left: Float, val top: Float, val right: Float, val bottom: Float
)

/** Part of a picture, at [left] and [top] of it. */
internal class InkLayer(val left: Int, val top: Int, val width: Int, val height: Int, val pixels: IntArray)

internal class AyahCut(val ayah: InkLayer?, val before: InkLayer?)

/**
 * Takes a verse out of a picture of its page.
 *
 * The letters of one verse reach over the number of the one before it, and those of a line over the
 * next line, so a straight cut would slice them. Whatever is drawn in one piece, such as joined
 * letters or a vowel sign, instead goes as a whole to the word whose place it's in.
 *
 * Returns null when it can't tell whose a piece is, since a verse mustn't be shown with a sign too
 * many or too few.
 */
internal fun cutAyah(pixels: IntArray, width: Int, height: Int, places: List<InkPlace>): AyahCut? {
  // each owner's part of each line
  val strips = places.groupBy { it.owner to it.line }.values.toList()
  // with only the place of a whole line, the signs between two lines could be of either
  val isOneLine = places.distinctBy { it.line }.size == 1
  if (places.isEmpty() || !isOneLine && places.size < strips.size * 2) return null
  val lineHeight = places.maxOf { it.bottom - it.top }
  val runs = findRuns(pixels, width, height)

  val tops = strips.map { strip -> strip.minOf { it.top } }
  val bottoms = strips.map { strip -> strip.maxOf { it.bottom } }
  val area = IntArray(runs.count)
  val inside = Array(strips.size) { FloatArray(runs.count) }
  val top = IntArray(runs.count) { height }
  val bottom = IntArray(runs.count)
  val left = IntArray(runs.count) { width }
  val right = IntArray(runs.count)
  for (run in 0 until runs.count) {
    val root = runs.rootOf(run)
    area[root] += runs.end[run] - runs.start[run]
    top[root] = min(top[root], runs.row[run])
    bottom[root] = max(bottom[root], runs.row[run] + 1)
    left[root] = min(left[root], runs.start[run])
    right[root] = max(right[root], runs.end[run])
    val y = runs.row[run]
    for (index in strips.indices) {
      if (y >= tops[index] - 1 && y <= bottoms[index]) inside[index][root] += runs.lengthIn(run, strips[index])
    }
  }

  // the strip that a piece is in, with hardly any of it in those of others
  fun mostlyIn(piece: Int): Int? {
    val most = strips.indices.maxBy { inside[it][piece] }
    val others = strips.indices.filter { strips[it].first().owner != strips[most].first().owner }
    return most.takeIf { inside[most][piece] > 0 && others.all { inside[it][piece] < inside[most][piece] * HARDLY } }
  }

  // which strip each piece goes to: one of them, none, or a different one for each of its rows
  val strip = IntArray(runs.count) { NOWHERE }
  val unclear = mutableMapOf<Int, List<Int>>()
  for (piece in 0 until runs.count) {
    if (runs.rootOf(piece) != piece) continue
    // a frame, or a page that isn't see-through
    if (bottom[piece] - top[piece] > 3 * lineHeight) return null
    val x = (left[piece] + right[piece]) / 2f
    val y = (top[piece] + bottom[piece]) / 2f
    val candidates = strips.indices.filter { inside[it][piece] >= area[piece] * ALL }
    // a sign can have a place of its own, inside that of a word of the other line
    val sizes = candidates.associateWith { strips[it].smallestAt(x, y) }
    val smallest = sizes.values.minOrNull() ?: 0f
    val closest = candidates.filter { sizes.getValue(it) < smallest * 3 }.ifEmpty { candidates }
    when {
      closest.map { strips[it].first().owner }.distinct().size == 1 -> strip[piece] = closest.first()
      closest.size > 1 -> unclear[piece] = closest
      isOneLine -> strip[piece] = strips.indices.maxBy { inside[it][piece] }
      // a sign that reaches a little out of its place, such as towards the number beside it
      max(right[piece] - left[piece], bottom[piece] - top[piece]) < lineHeight * SIGN && mostlyIn(piece) != null ->
        strip[piece] = checkNotNull(mostlyIn(piece))
      // the letters of two words that touch
      strips.indices.any { inside[it][piece] > 0 } -> strip[piece] = SPLIT
      else -> strips.indices.minBy { strips[it].distanceTo(x, y) }
        .takeIf { strips[it].distanceTo(x, y) < lineHeight * CLOSE }?.let { strip[piece] = it }
    }
  }

  // what's in the places of two words belongs to the one whose letters are clearly closer
  unclear.forEach { (piece, candidates) ->
    val reach = (lineHeight * REACH).toInt()
    val gaps = candidates.associateWithTo(mutableMapOf()) { Float.MAX_VALUE }
    runs.forEachNear(top[piece] - reach, bottom[piece] + reach) { run ->
      val near = strip[runs.rootOf(run)]
      val dx = max(max(left[piece] - runs.end[run], runs.start[run] - right[piece]), 0)
      val dy = max(max(top[piece] - runs.row[run], runs.row[run] - bottom[piece]), 0)
      gaps[near]?.let { gaps[near] = min(it, hypot(dx.toFloat(), dy.toFloat())) }
    }
    val nearest = gaps.keys.minBy { gaps.getValue(it) }
    val owner = strips[nearest].first().owner
    if (gaps.any { strips[it.key].first().owner != owner && it.value < gaps.getValue(nearest) * CLEARLY + 2 }) return null
    strip[piece] = nearest
  }

  fun ownerOf(run: Int): InkOwner {
    val chosen = strip[runs.rootOf(run)]
    val index = when {
      chosen == NOWHERE -> return InkOwner.HIDDEN
      chosen != SPLIT -> chosen
      else -> {
        val x = (runs.start[run] + runs.end[run]) / 2f
        val y = runs.row[run] + 0.5f
        strips.indices.minBy { strips[it].distanceTo(x, y) - runs.lengthIn(run, strips[it]) }
      }
    }
    return strips[index].first().owner
  }

  val owners = Array(runs.count) { ownerOf(it) }
  fun layerOf(owner: InkOwner): InkLayer? {
    val own = (0 until runs.count).filter { owners[it] == owner }
    if (own.isEmpty()) return null
    val x = own.minOf { runs.start[it] }
    val y = runs.row[own.first()]
    val layerWidth = own.maxOf { runs.end[it] } - x
    val layerHeight = runs.row[own.last()] + 1 - y
    val copy = IntArray(layerWidth * layerHeight)
    own.forEach { run ->
      val row = runs.row[run]
      pixels.copyInto(
        copy, (row - y) * layerWidth + runs.start[run] - x, row * width + runs.start[run], row * width + runs.end[run]
      )
    }
    return InkLayer(x, y, layerWidth, layerHeight, copy)
  }

  // every line that the verse is on has to have something of it
  val hasAll = strips.withIndex().filter { it.value.first().owner == InkOwner.AYAH }.all { (index, _) ->
    (0 until runs.count).any { strip[runs.rootOf(it)].let { of -> of == index || of == SPLIT } }
  }
  if (!hasAll) return null
  // where they touch, a sign of one can look like a part of the other
  val shared = IntArray(runs.count)
  for (run in 0 until runs.count) {
    val root = runs.rootOf(run)
    if (strip[root] != SPLIT) continue
    val inOwn = strips.indices.filter { strips[it].first().owner == owners[run] }.maxOf { runs.lengthIn(run, strips[it]) }
    val inOther = strips.indices.filter { strips[it].first().owner != owners[run] }.maxOfOrNull { runs.lengthIn(run, strips[it]) } ?: 0f
    if (inOther > 0) shared[root] += min(inOwn, inOther).toInt()
  }
  if (shared.any { it > lineHeight * lineHeight * SHARED }) return null
  // letters can touch a small sign of the next line, and take it with them
  if (places.any { !runs.isOwn(it) { run -> owners[run] == it.owner } }) return null
  return AyahCut(layerOf(InkOwner.AYAH), layerOf(InkOwner.BEFORE))
}

private const val NOWHERE = -1
private const val SPLIT = -2

/** Leaves room for places that are given in whole pixels. */
private const val ALL = 0.97f

/** The size of a sign as a part of a line's height, and how much of one can be in the place of another verse. */
private const val SIGN = 0.6f
private const val HARDLY = 0.3f

/** How far a sign can be from its letters, as a part of a line's height, and how much farther others have to be. */
private const val REACH = 0.4f
private const val CLEARLY = 1.5f

/** How much of two words that touch can be in the places of both, as a part of a square of a line's height. */
private const val SHARED = 0.0006f

/** How far outside of the words a piece can still belong to them, as a part of a line's height. */
private const val CLOSE = 0.2f

private fun List<InkPlace>.distanceTo(x: Float, y: Float): Float =
  minOf { max(max(it.left - x, x - it.right), 0f) + max(max(it.top - y, y - it.bottom), 0f) }

/** The size of the smallest one that [x] and [y] are in. A sign can have its own, inside that of a word. */
private fun List<InkPlace>.smallestAt(x: Float, y: Float): Float =
  filter { x > it.left && x < it.right && y > it.top && y < it.bottom }
    .minOfOrNull { (it.right - it.left) * (it.bottom - it.top) } ?: Float.MAX_VALUE

/** The parts of the rows of a picture that have ink, joined into [parent] with the ones they touch. */
private class Runs(val row: IntArray, val start: IntArray, val end: IntArray, val parent: IntArray, val count: Int) {
  fun rootOf(run: Int): Int {
    var root = run
    while (parent[root] != root) root = parent[root]
    var next = run
    while (parent[next] != root) next = parent[next].also { parent[next] = root }
    return root
  }

  /** Rows are in order, so the ones before [from] are skipped by halves. */
  inline fun forEachNear(from: Int, until: Int, action: (Int) -> Unit) {
    var low = 0
    var high = count
    while (low < high) {
      val middle = (low + high) / 2
      if (row[middle] < from) low = middle + 1 else high = middle
    }
    while (low < count && row[low] < until) action(low++)
  }

  /** Whether most of what's in [place] went there. Letters can touch a small sign of the next line. */
  inline fun isOwn(place: InkPlace, isOwnRun: (Int) -> Boolean): Boolean {
    var own = 0f
    var all = 0f
    val only = listOf(place)
    forEachNear(place.top.toInt(), place.bottom.toInt() + 1) { run ->
      val length = lengthIn(run, only)
      all += length
      if (length > 0 && isOwnRun(run)) own += length
    }
    return own >= all / 2
  }

  /** How much of it is in [places]. Those of one line are words beside each other. */
  fun lengthIn(run: Int, places: List<InkPlace>): Float {
    val y = row[run] + 0.5f
    var length = 0f
    places.forEach {
      if (y >= it.top && y <= it.bottom) length += max(0f, min(end[run].toFloat(), it.right) - max(start[run].toFloat(), it.left))
    }
    return min(length, (end[run] - start[run]).toFloat())
  }
}

private fun findRuns(pixels: IntArray, width: Int, height: Int): Runs {
  var row = IntArray(1024)
  var start = IntArray(1024)
  var end = IntArray(1024)
  var parent = IntArray(1024)
  var count = 0
  var aboveFrom = 0
  for (y in 0 until height) {
    val from = count
    var above = aboveFrom
    var x = 0
    while (x < width) {
      if (pixels[y * width + x] ushr 24 == 0) {
        x++
        continue
      }
      val first = x
      while (x < width && pixels[y * width + x] ushr 24 != 0) x++
      if (count == row.size) {
        row = row.copyOf(count * 2)
        start = start.copyOf(count * 2)
        end = end.copyOf(count * 2)
        parent = parent.copyOf(count * 2)
      }
      row[count] = y
      start[count] = first
      end[count] = x
      parent[count] = count
      // touching also means corner to corner
      while (above < from && end[above] < first) above++
      var touching = above
      while (touching < from && start[touching] <= x) {
        var a = touching
        while (parent[a] != a) a = parent[a]
        var b = count
        while (parent[b] != b) b = parent[b]
        parent[max(a, b)] = min(a, b)
        touching++
      }
      count++
    }
    aboveFrom = from
  }
  return Runs(row, start, end, parent, count)
}
