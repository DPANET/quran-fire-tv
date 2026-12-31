package com.quran.labs.androidquran.tv

import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.mobile.linebyline.data.dao.AyahHighlight
import com.quran.mobile.linebyline.data.dao.AyahMarkerInfo
import com.quran.mobile.linebyline.data.model.PageModel
import dev.zacsweers.metro.Inject
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Letters of the page at [x] and [y] of it. */
class AyahPiece(val bitmap: Bitmap, val x: Int, val y: Int)

/** The number of a verse, for the pages whose pictures leave it out. */
class AyahNumber(val ayah: Int, val x: Float, val y: Float)

/** Where a verse is on one of the lines of a page, as parts of the line's width. */
data class AyahLine(val line: Int, val left: Float, val right: Float)

/** Where a verse is on its page, and its letters as they are there. */
class AyahPicture(
  val pageWidth: Int,
  val ayah: List<AyahPiece>,
  /** The words before it, on the line that it starts on. */
  val before: List<AyahPiece>,
  val numbers: List<AyahNumber>,
  val numbersBefore: List<AyahNumber>,
  /** Its number as it is among its letters, for when these are hidden. */
  val number: AyahPiece?,
  /** The same for when it can't be told from the letters. */
  val drawnNumber: AyahNumber?,
  /** The page has colours of its own, as those of the tajweed. */
  val isColored: Boolean
) {
  val top = (ayah.map { it.y.toFloat() } + before.map { it.y.toFloat() } + all { it.y - pageWidth * NUMBER_SIZE / 2 }).min()
  val bottom = (
    ayah.map { it.y + it.bitmap.height.toFloat() } + before.map { it.y + it.bitmap.height.toFloat() } +
      all { it.y + pageWidth * NUMBER_SIZE / 2 }
    ).max()

  private fun all(edge: (AyahNumber) -> Float) = (numbers + numbersBefore).map(edge)
}

/** A verse for the memorize view. Without a [picture] it's shown as text. */
class MemorizeVerse(val verse: SuraAyah, val picture: AyahPicture?, val page: Int, val lines: List<AyahLine>)

/** The size of the circle around the number, as a part of the page's width. */
internal const val NUMBER_SIZE = 0.05f

/** Finds the letters of a verse in the files of the pages that are being read. */
class AyahPictures @Inject constructor(
  private val quranInfo: QuranInfo,
  private val quranFileUtils: QuranFileUtils,
  private val quranScreenInfo: QuranScreenInfo,
  private val pageModel: PageModel
) {
  private val last = LinkedHashMap<SuraAyah, MemorizeVerse>()
  private var lastVersion = 0

  fun clear() = last.clear()

  /** Keeps the last few, until the files have another [version]. */
  suspend fun load(verse: SuraAyah, isLineByLine: Boolean, version: Int): MemorizeVerse {
    if (version != lastVersion) clear()
    lastVersion = version
    return last.remove(verse).let { it ?: find(verse, isLineByLine) }.also {
      last[verse] = it
      if (last.size > KEPT) last.remove(last.keys.first())
    }
  }

  private suspend fun find(verse: SuraAyah, isLineByLine: Boolean): MemorizeVerse = withContext(Dispatchers.Default) {
    val page = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    try {
      if (isLineByLine) fromLines(verse, page) else fromPage(verse, page)
    } catch (e: Exception) {
      // files can be missing, or not what they're supposed to be, and there's always the text
      Timber.w(e, "no picture for %d:%d", verse.sura, verse.ayah)
      null
    } catch (e: OutOfMemoryError) {
      Timber.w(e, "no room for %d:%d", verse.sura, verse.ayah)
      null
    } ?: MemorizeVerse(verse, null, page, emptyList())
  }

  // region Pages of 15 pictures, one for each line

  private suspend fun fromLines(verse: SuraAyah, page: Int): MemorizeVerse? {
    val places = pageModel.ayahHighlight(page)
    val numbers = pageModel.ayahMarkers(page)
    val own = places.filter { it.sura == verse.sura && it.ayah == verse.ayah }
    if (own.isEmpty()) return null
    val lines = own.groupBy { it.lineId }.toSortedMap()
      .map { (line, parts) -> AyahLine(line, parts.minOf { it.left }, parts.maxOf { it.right }) }
    return MemorizeVerse(verse, linesPicture(verse, page, places, numbers, lines), page, lines)
  }

  private fun linesPicture(
    verse: SuraAyah, page: Int, places: List<AyahHighlight>, numbers: List<AyahMarkerInfo>, lines: List<AyahLine>
  ): AyahPicture? {
    // without it there's no telling which verse this was
    val number = numbers.singleOrNull { it.sura == verse.sura && it.ayah == verse.ayah } ?: return null
    val first = lines.first().line
    val isBefore = { sura: Int, ayah: Int -> sura == verse.sura && ayah < verse.ayah }
    val hasWordsBefore = places.any { it.lineId == first && isBefore(it.sura, it.ayah) && it.right - it.left > ONLY_NUMBER }
    val lineBefore = (first - 1).takeIf { above ->
      !hasWordsBefore && places.any { it.lineId == above && isBefore(it.sura, it.ayah) }
    }

    val ayah = mutableListOf<AyahPiece>()
    val before = mutableListOf<AyahPiece>()
    var width = 0
    var height = 0
    for (line in listOfNotNull(lineBefore) + lines.map { it.line }) {
      val here = places.filter { it.lineId == line }
      val isOwn = lines.any { it.line == line && (it.right - it.left > ONLY_NUMBER || number.lineId != line) }
      val hasBefore = line <= first && here.any { isBefore(it.sura, it.ayah) && it.right - it.left > ONLY_NUMBER }
      if (!isOwn && !hasBefore) continue
      val picture = BitmapFactory.decodeFile(
        File(File(quranFileUtils.quranImagesDirectory(), page.toString()), "${line + 1}.png").absolutePath,
        BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ALPHA_8 }
      ) ?: return null
      if (width != 0 && picture.width != width) return null
      width = picture.width
      height = picture.height
      val zones = here.zones(numbers.filter { it.lineId == line }, width, height) { place ->
        when {
          place.sura == verse.sura && place.ayah == verse.ayah -> InkOwner.AYAH.takeIf { isOwn } ?: InkOwner.HIDDEN
          line <= first && isBefore(place.sura, place.ayah) -> InkOwner.BEFORE
          else -> InkOwner.HIDDEN
        }
      }
      val cut = cutAyah(picture.pixels(0, height), width, height, zones) ?: return null
      val y = line.topOf(width, height)
      cut.ayah?.let { ayah += it.toPiece(y) }
      cut.before?.let { before += it.toPiece(y) }
    }
    if (ayah.isEmpty()) return null
    fun AyahMarkerInfo.toNumber() =
      AyahNumber(this.ayah, centerX * width, lineId.topOf(width, height) + centerY * height)
    return AyahPicture(
      width, ayah, before,
      numbers = listOf(number.toNumber()),
      numbersBefore = numbers
        .filter { (it.lineId == lineBefore || it.lineId == first) && isBefore(it.sura, it.ayah) }
        .map { it.toNumber() },
      number = null,
      drawnNumber = null,
      isColored = false
    )
  }

  private fun Int.topOf(width: Int, height: Int): Int = (this * (width * PAGE_HEIGHT - height) / 14).toInt()

  /** The parts of a line, that each end in the middle of the number between them, where no letter reaches. */
  private fun List<AyahHighlight>.zones(
    numbers: List<AyahMarkerInfo>, width: Int, height: Int, ownerOf: (AyahHighlight) -> InkOwner
  ): List<InkPlace> {
    val parts = sortedByDescending { it.right }
    var right = 1f
    return parts.mapIndexed { index, part ->
      val next = parts.getOrNull(index + 1)
      val left = if (next == null) 0f else {
        numbers.firstOrNull { it.sura == part.sura && it.ayah == part.ayah }?.centerX ?: ((part.left + next.right) / 2)
      }
      InkPlace(ownerOf(part), part.lineId, left * width, 0f, right * width, height.toFloat()).also { right = left }
    }
  }
  // endregion

  // region Pages of one picture

  /** The lines of a verse, in the pixels of its page. Empty until their places are there. */
  suspend fun rows(verse: SuraAyah): List<VerseRow> = withContext(Dispatchers.IO) {
    val page = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    try {
      val positions = positionsFile(pageWidth(page)) ?: return@withContext emptyList()
      readPage(positions, page).words.filter { it.sura == verse.sura && it.ayah == verse.ayah }
        .groupBy { it.line }.toSortedMap().map { (_, words) -> VerseRow(words.minOf { it.top }, words.maxOf { it.bottom }) }
    } catch (e: SQLException) {
      // the file can be half there
      Timber.w(e, "no places for %d:%d", verse.sura, verse.ayah)
      emptyList()
    }
  }

  /** The size of the pages depends on whether there's one or two on the screen. */
  private fun pageWidth(page: Int): String? = setOf(quranScreenInfo.widthParam, quranScreenInfo.tabletWidthParam)
    .firstOrNull { File(quranFileUtils.getQuranImagesDirectory(it), QuranFileUtils.getPageFileName(page)).exists() }

  private fun positionsFile(width: String?): File? =
    (listOfNotNull(width) + quranScreenInfo.widthParam + quranScreenInfo.tabletWidthParam)
      .map { File(quranFileUtils.quranAyahDatabaseDirectory, quranFileUtils.getAyaPositionFileName(it)) }
      .firstOrNull { it.exists() }

  private class Word(val line: Int, val sura: Int, val ayah: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

  private class PageData(val words: List<Word>, val numbers: List<Word>)

  private fun fromPage(verse: SuraAyah, page: Int): MemorizeVerse? {
    val width = pageWidth(page)
    val positions = positionsFile(width) ?: return null
    val data = readPage(positions, page)
    val own = data.words.filter { it.sura == verse.sura && it.ayah == verse.ayah }
    if (own.isEmpty()) return null
    val pageLeft = data.words.minOf { it.left }
    val textWidth = data.words.maxOf { it.right } - pageLeft
    val lines = own.groupBy { it.line }.toSortedMap().map { (line, words) ->
      AyahLine(line - 1, (words.minOf { it.left } - pageLeft) / textWidth, (words.maxOf { it.right } - pageLeft) / textWidth)
    }
    val picture = width?.let { quranFileUtils.getImageFromSD(it, QuranFileUtils.getPageFileName(page)).bitmap }
    // the places are those of one size of the pages
    val fits = picture != null && data.words.maxOf { it.right } <= picture.width && textWidth > picture.width * 0.7f
    // in some books the last verse of a page can end on the next one
    val isWhole = readPage(positions, page + 1).words.none { it.sura == verse.sura && it.ayah == verse.ayah }
    return MemorizeVerse(verse, if (fits && isWhole) pagePicture(verse, picture, data, own) else null, page, lines)
  }

  private fun pagePicture(verse: SuraAyah, picture: Bitmap, data: PageData, own: List<Word>): AyahPicture? {
    val first = own.minOf { it.line }
    val last = own.maxOf { it.line }
    fun Word.isBefore() = sura == verse.sura && ayah in 1 until verse.ayah
    val onlyNumber = picture.width * ONLY_NUMBER
    val hasWordsBefore = data.words.filter { it.line == first && it.isBefore() }
      .let { words -> words.isNotEmpty() && words.maxOf { it.right } - words.minOf { it.left } > onlyNumber }
    val lineBefore = (first - 1).takeIf { above -> !hasWordsBefore && data.words.any { it.line == above && it.isBefore() } }

    val shown = data.words.filter { it.line in (lineBefore ?: first)..last }
    val margin = shown.maxOf { it.bottom - it.top } / 2
    val top = max(0, (shown.minOf { it.top } - margin).toInt())
    val bottom = min(picture.height, (shown.maxOf { it.bottom } + margin).toInt())
    val places = data.words.filter { it.bottom > top && it.top < bottom }.map {
      val owner = when {
        it.sura == verse.sura && it.ayah == verse.ayah -> InkOwner.AYAH
        (it.line == first || it.line == lineBefore) && it.isBefore() -> InkOwner.BEFORE
        else -> InkOwner.HIDDEN
      }
      InkPlace(owner, it.line, it.left, it.top - top, it.right, it.bottom - top)
    }
    // the last one is the number, since every verse ends with it
    val end = own.last()
    val pixels = picture.pixels(top, bottom - top)
    val cut = cutAyah(pixels, picture.width, bottom - top, places) ?: return null
    val ayah = cut.ayah ?: return null
    fun Word.toNumber() = AyahNumber(this.ayah, (left + right) / 2, (this.top + this.bottom) / 2)
    val numbers = data.numbers.filter { it.sura == verse.sura && it.ayah == verse.ayah }.map { it.toNumber() }
    val number = if (numbers.isEmpty()) numberOf(ayah, end.left, end.top - top, end.right, end.bottom - top) else null
    return AyahPicture(
      picture.width, listOf(ayah.toPiece(top)), listOfNotNull(cut.before?.toPiece(top)),
      numbers = numbers,
      numbersBefore = data.numbers
        .filter { number -> number.isBefore() && shown.any { it.line <= first && it.ayah == number.ayah && number.top in it.top..it.bottom } }
        .map { it.toNumber() },
      number = number?.toPiece(top),
      drawnNumber = end.toNumber().takeIf { numbers.isEmpty() && number == null },
      isColored = pixels.isColored()
    )
  }

  private fun readPage(file: File, page: Int): PageData =
    SQLiteDatabase.openDatabase(
      file.absolutePath, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
    ).use { database ->
      val words = database.rawQuery(
        "SELECT line_number, sura_number, ayah_number, min_x, min_y, max_x, max_y FROM glyphs " +
          "WHERE page_number = $page ORDER BY sura_number, ayah_number, line_number, position", null
      ).use { rows ->
        generateSequence { rows.takeIf { it.moveToNext() } }.map {
          Word(it.getInt(0), it.getInt(1), it.getInt(2), it.getFloat(3), it.getFloat(4), it.getFloat(5), it.getFloat(6))
        }.toList()
      }
      val hasNumbers = database.rawQuery("SELECT 1 FROM sqlite_master WHERE name = 'ayah_markers'", null).use { it.moveToFirst() }
      val numbers = if (!hasNumbers) emptyList() else database.rawQuery(
        "SELECT sura_number, ayah_number, x, y FROM ayah_markers WHERE page_number = $page", null
      ).use { rows ->
        generateSequence { rows.takeIf { it.moveToNext() } }.map {
          Word(0, it.getInt(0), it.getInt(1), it.getFloat(2), it.getFloat(3), it.getFloat(2), it.getFloat(3))
        }.toList()
      }
      PageData(words, numbers)
    }
  // endregion

  private fun Bitmap.pixels(top: Int, height: Int) =
    IntArray(width * height).also { getPixels(it, 0, width, 0, top, width, height) }

  private fun InkLayer.toPiece(y: Int) =
    AyahPiece(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888), left, top + y)

  private fun IntArray.isColored(): Boolean = any {
    val red = it shr 16 and 0xFF
    val green = it shr 8 and 0xFF
    val blue = it and 0xFF
    it ushr 24 > 200 && max(red, max(green, blue)) - min(red, min(green, blue)) > 60
  }

  private companion object {
    /** The height of 15 lines on a page that's 1 wide, a little closer together than on the phone. */
    const val PAGE_HEIGHT = 0.97f * (1.76f - 174f / 1080) + 174f / 1080

    /** A number is narrower than this part of the page. */
    const val ONLY_NUMBER = 0.075f

    const val KEPT = 3
  }
}
