package com.quran.labs.androidquran.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.view.NightModeColorMatrix
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

internal const val TAG_MEMORIZE = "button_memorize"
internal const val TAG_MEMORIZE_NEXT = "memorize_next"
internal const val TAG_MEMORIZE_PREVIOUS = "memorize_previous"
internal const val TAG_MEMORIZE_AGAIN = "memorize_again"
internal const val TAG_MEMORIZE_TEXT = "memorize_text"
internal const val TAG_MEMORIZE_OPTIONS = "memorize_options"

private const val SHOW_MS = 200
private const val VERSE_MS = 250
private val AyahWidth = 900.dp
private val AyahHeight = 388.dp
private val PageWidth = 840.dp
private val SafeHorizontal = 48.dp

internal class MemorizeColors(
  val background: Color,
  val text: Color,
  val before: Color,
  val accent: Color,
  val focus: Color,
  val focusText: Color,
  val mapBorder: Color,
  val mapLine: Color,
  val list: Color
) {
  val buttons = ButtonColors(text, accent, focus, focusText)

  companion object {
    val Dark = MemorizeColors(
      Color(0xFF0A0E11), Color(0xFFEAF2F5), Color(0xFF68777D), Color(0xFF8FD0DE), Color(0xFFEAF2F5),
      Color(0xFF12181D), Color(0xFF3D4F5A), Color(0xFF2A363E), Color(0xFF1B242C)
    )
    val White = MemorizeColors(
      Color(LightSheet.SHINE), Color(0xFF12181D), Color(0xFF757472), Color(0xFF12577A), Color(0xFF12577A),
      Color(0xFFFFFFFF), Color(0xFFB3AA97), Color(0xFFCFC7B6), Color(0xFFFBF8F2)
    )
  }
}

/** The verse on the screen. The [text] is for when its page can't be used. */
class MemorizeShown(val verse: MemorizeVerse, val text: ListeningVerse?)

/** Select goes to the next value, and the arrows to the next or previous one. */
data class MemorizeOption(val tag: String, val name: String, val value: String, val onChange: (step: Int) -> Unit)

/**
 * One verse, large and in the letters of its own page, with nothing of the next one. The words
 * before it are fainter, and a small map shows where on the page it is.
 */
@Composable
internal fun MemorizeView(
  memorize: TvMemorize,
  shown: MemorizeShown?,
  verseFont: FontFamily,
  title: String,
  range: String?,
  subtitle: String,
  buttons: List<ListeningButton>,
  options: List<MemorizeOption>,
  player: PlayerState,
  message: String?
) {
  if (!memorize.isOpen) return
  val colors = if (memorize.options.isWhite) MemorizeColors.White else MemorizeColors.Dark
  FixedTextSize {
    Box(Modifier.fillMaxSize().background(colors.background).testTag("memorize_view")) {
      Crossfade(shown, Modifier.align(Alignment.TopCenter).padding(top = 27.dp), tween(VERSE_MS), label = "verse") {
        val isCovered = memorize.isCovered && it?.verse?.verse == memorize.verse
        when {
          it == null -> Spacer(Modifier)
          it.verse.picture != null -> Ayah(it.verse.picture, colors, isCovered, title)
          it.text != null -> Verse(
            if (isCovered) it.text.copy(text = it.verse.verse.ayah.toVerseMark()) else it.text,
            verseFont, colors.text, "memorize_text_only"
          )
        }
      }

      Column(Modifier.align(Alignment.BottomStart).padding(start = SafeHorizontal, bottom = 39.dp).width(230.dp)) {
        Label(title, 19, colors.text, FontWeight.Medium, Modifier.testTag("memorize_title"))
        range?.let { Label(it, 16, colors.text, modifier = Modifier.testTag("memorize_range")) }
        Label(subtitle, 16, colors.accent, modifier = Modifier.testTag("memorize_state"))
      }
      shown?.verse?.takeIf { it.lines.isNotEmpty() }?.let {
        PageMap(it, colors, Modifier.align(Alignment.BottomEnd).padding(start = SafeHorizontal, end = SafeHorizontal, bottom = 31.dp))
      }

      val requesters = remember { mutableMapOf<String, FocusRequester>() }
      fun requester(tag: String) = requesters.getOrPut(tag) { FocusRequester() }
      val hasBar = memorize.panel != MemorizePanel.NONE
      AnimatedVisibility(
        hasBar, Modifier.align(Alignment.BottomCenter).padding(bottom = 39.dp),
        fadeIn(tween(SHOW_MS)), fadeOut(tween(SHOW_MS))
      ) {
        val isOpen = memorize.panel == MemorizePanel.BUTTONS
        // left and right are those of the page, in every language
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          Row(
            Modifier.height(71.dp).focusGroup().testTag("memorize_buttons"),
            horizontalArrangement = Arrangement.spacedBy(ButtonGap)
          ) {
            buttons.forEach { LargeIconButton(it, isOpen, Modifier.focusRequester(requester(it.button.tag)), colors.buttons) }
          }
        }
        LaunchedEffect(isOpen, memorize.focusRequests) {
          if (!isOpen) return@LaunchedEffect
          // the list gives up the focus first
          withFrame()
          requester(memorize.firstFocus).requestFocus()
        }
      }

      AnimatedVisibility(
        memorize.panel == MemorizePanel.OPTIONS, Modifier.align(Alignment.BottomCenter).padding(bottom = 118.dp),
        fadeIn(tween(SHOW_MS)), fadeOut(tween(SHOW_MS))
      ) {
        OptionList(options, memorize.panel == MemorizePanel.OPTIONS, colors)
      }

      Message(
        message ?: loadingText(player), if (hasBar) 125.dp else 27.dp, Modifier.align(Alignment.BottomCenter)
      )
    }
  }
}

@Composable
private fun Ayah(picture: AyahPicture, colors: MemorizeColors, isCovered: Boolean, title: String) {
  val measurer = rememberTextMeasurer()
  val digits = remember { NumberFormat.getIntegerInstance(Locale.forLanguageTag("ar-EG")) }
  val images = remember(picture) { picture.ayah.map { it to it.bitmap.asImageBitmap() } }
  val number = remember(picture) { listOfNotNull(picture.number).map { it to it.bitmap.asImageBitmap() } }
  val imagesBefore = remember(picture) { picture.before.map { it to it.bitmap.asImageBitmap() } }
  val isDark = colors === MemorizeColors.Dark
  Canvas(
    Modifier.size(AyahWidth, AyahHeight)
      .testTag(if (isCovered) "memorize_ayah_hidden" else "memorize_ayah")
      .semantics { contentDescription = title }
  ) {
    val scale = min(PageWidth.toPx() / picture.pageWidth, size.height / (picture.bottom - picture.top))
    val x = (size.width - picture.pageWidth * scale) / 2
    val y = (size.height - (picture.bottom - picture.top) * scale) / 2 - picture.top * scale

    fun draw(pieces: List<Pair<AyahPiece, androidx.compose.ui.graphics.ImageBitmap>>, filter: ColorFilter?) =
      pieces.forEach { (piece, image) ->
        drawImage(
          image,
          dstOffset = IntOffset((x + piece.x * scale).roundToInt(), (y + piece.y * scale).roundToInt()),
          dstSize = IntSize((image.width * scale).roundToInt().coerceAtLeast(1), (image.height * scale).roundToInt().coerceAtLeast(1)),
          colorFilter = filter,
          filterQuality = FilterQuality.Medium
        )
      }

    fun draw(number: AyahNumber, color: Color) {
      val center = Offset(x + number.x * scale, y + number.y * scale)
      val width = picture.pageWidth * scale
      drawCircle(color, width * NUMBER_SIZE / 2, center, style = Stroke(0.003f * width))
      val text = measurer.measure(
        digits.format(number.ayah),
        TextStyle(color = color, fontSize = (width * if (number.ayah > 100) 0.03f else 0.037f).toSp())
      )
      drawText(text, topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f))
    }

    draw(imagesBefore, ColorFilter.tint(colors.before))
    picture.numbersBefore.forEach { draw(it, colors.before) }
    draw(
      if (isCovered) number else images,
      when {
        !picture.isColored -> ColorFilter.tint(colors.text)
        isDark -> ColorFilter.colorMatrix(ColorMatrix(NightModeColorMatrix.create(TEXT_BRIGHTNESS, BACKGROUND_BRIGHTNESS)))
        else -> null
      }
    )
    picture.numbers.forEach { draw(it, colors.text) }
    if (isCovered) picture.drawnNumber?.let { draw(it, colors.text) }
  }
}

private const val TEXT_BRIGHTNESS = 240
private const val BACKGROUND_BRIGHTNESS = 12

/** The two pages as they lie open, with the lines of the verse. The odd one is on the right. */
@Composable
private fun PageMap(verse: MemorizeVerse, colors: MemorizeColors, modifier: Modifier) {
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(modifier.testTag("memorize_map")) {
      listOf(false, true).forEach { isOdd ->
        Canvas(Modifier.size(56.dp, 83.dp).background(colors.background).border(1.dp, colors.mapBorder, RoundedCornerShape(2.dp))) {
          val margin = 5.dp.toPx()
          val width = size.width - 2 * margin
          val step = (size.height - 2 * margin) / PAGE_LINES
          val lineHeight = 2.dp.toPx()
          for (line in 0 until PAGE_LINES) {
            val y = margin + step * line + (step - lineHeight) / 2
            drawRect(colors.mapLine, Offset(margin, y), Size(width, lineHeight))
            if (isOdd != (verse.page % 2 == 1)) continue
            verse.lines.filter { it.line == line }.forEach {
              val left = it.left.coerceIn(0f, 1f)
              val part = (it.right.coerceIn(0f, 1f) - left) * width
              drawRect(colors.accent, Offset(margin + left * width, y - lineHeight / 4), Size(part, lineHeight * 1.5f))
            }
          }
        }
      }
    }
  }
}

private const val PAGE_LINES = 15

@Composable
private fun OptionList(options: List<MemorizeOption>, isOpen: Boolean, colors: MemorizeColors) {
  val start = remember { FocusRequester() }
  val toRight = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
  Column(
    Modifier
      .width(400.dp)
      .background(colors.list, PanelShape)
      .border(1.dp, colors.mapBorder, PanelShape)
      .padding(horizontal = 10.dp, vertical = 11.dp)
      .focusGroup()
      .testTag("memorize_option_list")
  ) {
    Label(
      stringResource(R.string.tv_memorize_options), 17, colors.text, FontWeight.Medium,
      Modifier.padding(start = 12.dp, bottom = 7.dp)
    )
    options.forEachIndexed { index, option ->
      FocusButton(
        tag = option.tag,
        isOpen = isOpen,
        onClick = { option.onChange(1) },
        shape = ButtonShape,
        modifier = Modifier.fillMaxWidth().height(44.dp).onKeyEvent { event ->
          val step = when (event.key) {
            Key.DirectionRight -> toRight
            Key.DirectionLeft -> -toRight
            else -> return@onKeyEvent false
          }
          if (event.type == KeyEventType.KeyDown) option.onChange(step)
          true
        }.then(if (index == 0) Modifier.focusRequester(start) else Modifier),
        padding = PaddingValues(horizontal = 12.dp),
        restingColor = colors.text,
        focusedColor = colors.focus,
        focusedTextColor = colors.focusText
      ) { color, _ ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Label(option.name, 17.5, color, FontWeight.Medium, Modifier.weight(1f))
          Label(option.value, 17.5, color, modifier = Modifier.testTag("${option.tag}_value"), align = TextAlign.End)
        }
      }
    }
  }
  LaunchedEffect(isOpen) {
    if (isOpen) {
      withFrame()
      start.requestFocus()
    }
  }
}

/** One of the verses that memorizing can start at. */
class MemorizeStart(val tag: String, val name: String, val detail: String, val onClick: () -> Unit)

@Composable
internal fun MemorizePlaceList(title: String, places: List<MemorizeStart>, isOpen: Boolean) = ChoiceList(
  tag = "memorize_places",
  title = title,
  choices = places.map { ListChoice(it.tag, it.name, it.detail, isChosen = false) },
  startsAt = 0,
  isOpen = isOpen,
  icon = { index, _, color, modifier ->
    Icon(rememberVectorPainter(if (index == 0) QuranIcons.PlayArrow else TvIcons.Memorize), null, modifier, color)
  },
  onChoose = { places[it].onClick() }
)
