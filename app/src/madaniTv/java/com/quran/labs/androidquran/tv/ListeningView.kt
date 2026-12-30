package com.quran.labs.androidquran.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.TranslationSegment
import com.quran.mobile.translation.verse.segments
import kotlinx.coroutines.delay

internal const val TAG_TIMER = "listening_timer"
internal const val TAG_TRANSLATION = "listening_translation"
internal const val TAG_PAGES = "listening_pages"

private val Background = Color(0xFF0A0E11)
internal val ListColor = Color(0xFF1B242C)
internal val ListBorder = Color(0xFF33424C)
internal val OnColor = Color(0xFF8FD0DE)

private const val SHOW_MS = 200
private const val VERSE_MS = 300
private const val LOADING_MS = 1_500L

private val ButtonWidth = 80.dp
internal val ButtonGap = 28.dp
private val SafeHorizontal = 48.dp
private val SafeBottom = 39.dp
private val VerseTop = 27.dp
private val VerseHeight = 388.dp
private val VerseWidth = 840.dp
private val TranslationWidth = 750.dp
private val TranslationGap = 13.dp

private const val LARGEST_VERSE = 39
/** The smallest that's still easy to read from a sofa. A verse goes below it only if it has to. */
private const val SMALLEST_VERSE = 26
private const val SMALLEST_LONG_VERSE = 16
private const val SMALLEST_TRANSLATION = 16

/** A verse as its recitation is followed. [translations] are the ones to choose from, in their order. */
data class ListeningVerse(val verse: SuraAyah, val text: String, val translations: List<String>)

/** One of the view's buttons. [value] shows under it while it isn't focused, and [isOn] colours it. */
data class ListeningButton(val button: PanelButton, val isOn: Boolean = false, val value: String? = null)

internal class ButtonColors(
  val text: Color = TextColor, val on: Color = OnColor, val focus: Color = FocusedColor, val focusText: Color = FocusedTextColor
)

data class ListeningTexts(
  val title: String,
  val subtitle: String,
  /** What the view says once the recitation is over. */
  val endTitle: String? = null,
  val endSubtitle: String = ""
)

data class TimerOption(val choice: TimerChoice, val name: String)

/**
 * Only the verse that's being recited, large enough to follow from anywhere in the room. The verse
 * has a place of its own, so it never moves when the buttons come and go.
 */
@Composable
internal fun ListeningView(
  listening: TvListening,
  verse: ListeningVerse?,
  verseFont: FontFamily,
  texts: ListeningTexts,
  buttons: List<ListeningButton>,
  timerOptions: List<TimerOption>,
  player: PlayerState,
  message: String?
) {
  if (!listening.isOpen) return
  FixedTextSize {
    Box(Modifier.fillMaxSize().background(Background).testTag("listening_view")) {
      if (texts.endTitle != null) {
        Column(
          Modifier.align(Alignment.TopCenter).padding(top = VerseTop).height(VerseHeight).testTag("listening_end"),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally
        ) {
          Label(texts.endTitle, 32, weight = FontWeight.Medium)
          Label(texts.endSubtitle, 19, SecondaryTextColor, modifier = Modifier.padding(top = 10.dp))
        }
      } else {
        Crossfade(verse, Modifier.align(Alignment.TopCenter).padding(top = VerseTop), tween(VERSE_MS), label = "verse") {
          if (it != null) Verse(it, verseFont) else Spacer(Modifier)
        }
      }

      val requesters = remember { mutableMapOf<String, FocusRequester>() }
      fun requester(tag: String) = requesters.getOrPut(tag) { FocusRequester() }
      val hasBar = listening.panel != ListeningPanel.NONE
      AnimatedVisibility(
        hasBar, Modifier.align(Alignment.BottomCenter), fadeIn(tween(SHOW_MS)), fadeOut(tween(SHOW_MS))
      ) {
        val isOpen = listening.panel == ListeningPanel.BUTTONS
        ButtonBar(texts, buttons, isOpen, ::requester)
        LaunchedEffect(isOpen, listening.focusRequests) {
          if (!isOpen) return@LaunchedEffect
          // the list gives up the focus first
          withFrame()
          val tag = listening.firstFocus.takeIf { tag -> buttons.any { it.button.tag == tag } }
          requester(tag ?: buttons.first().button.tag).requestFocus()
        }
      }

      AnimatedVisibility(
        listening.panel == ListeningPanel.TIMER,
        // over its own button
        Modifier.align(Alignment.BottomCenter).offset(x = offsetOf(TAG_TIMER, buttons)).padding(bottom = 118.dp),
        fadeIn(tween(SHOW_MS)), fadeOut(tween(SHOW_MS))
      ) {
        TimerList(listening, timerOptions)
      }

      Message(message ?: loadingText(player), if (hasBar) 118.dp else 27.dp, Modifier.align(Alignment.BottomCenter))
    }
  }
}

/** What the player is busy with, once it takes long enough to wonder about. */
@Composable
internal fun loadingText(player: PlayerState): String? {
  var isSlow by remember { mutableStateOf(false) }
  LaunchedEffect(player is PlayerState.Loading) {
    isSlow = false
    if (player !is PlayerState.Loading) return@LaunchedEffect
    // every verse can take a moment, which nobody has to know about
    delay(LOADING_MS)
    isSlow = true
  }
  return (player as? PlayerState.Loading)?.takeIf { isSlow || it.percent != null }?.let {
    it.percent?.let { percent -> stringResource(R.string.tv_downloading_percent, percent) }
      ?: stringResource(CoreR.string.loading)
  }
}

/** How far the middle of a button is from the middle of the row. */
private fun offsetOf(tag: String, buttons: List<ListeningButton>): Dp {
  val index = buttons.indexOfFirst { it.button.tag == tag }.coerceAtLeast(0)
  return (ButtonWidth + ButtonGap) * (index - (buttons.size - 1) / 2f)
}

@Composable
internal fun Verse(verse: ListeningVerse, font: FontFamily, color: Color = TextColor, tag: String = "listening_verse") {
  Box(Modifier.size(VerseWidth, VerseHeight), Alignment.Center) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fit = remember(verse, font, density) {
      with(density) {
        verse.fit(
          measurer, font, VerseWidth.roundToPx(), TranslationWidth.roundToPx(), VerseHeight.roundToPx(), TranslationGap.roundToPx()
        )
      }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(verse.text, Modifier.width(VerseWidth).testTag(tag), style = verseStyle(fit.size, font).copy(color = color))
      if (fit.translation != null) {
        Text(
          fit.translation,
          Modifier.padding(top = TranslationGap).width(TranslationWidth).testTag("listening_translation_text"),
          style = translationStyle(fit.size)
        )
      }
    }
  }
}

private class VerseFit(val size: Int, val translation: String?)

/** The largest size that fits. A long verse is shown without its translation before it gets too small. */
private fun ListeningVerse.fit(
  measurer: TextMeasurer, font: FontFamily, width: Int, translationWidth: Int, height: Int, gap: Int
): VerseFit {
  fun fits(size: Int, translation: String?): Boolean {
    val verseHeight = measurer.measure(text, verseStyle(size, font), constraints = Constraints(maxWidth = width)).size.height
    if (translation == null || verseHeight > height) return verseHeight <= height
    val style = translationStyle(size)
    val rest = measurer.measure(translation, style, constraints = Constraints(maxWidth = translationWidth)).size.height
    return verseHeight + gap + rest <= height
  }

  fun largest(smallest: Int, translation: String?): Int? {
    if (!fits(smallest, translation)) return null
    var low = smallest
    var high = LARGEST_VERSE
    while (low < high) {
      val middle = (low + high + 1) / 2
      if (fits(middle, translation)) low = middle else high = middle - 1
    }
    return low
  }
  translations.forEach { translation -> largest(SMALLEST_VERSE, translation)?.let { return VerseFit(it, translation) } }
  return VerseFit(largest(SMALLEST_LONG_VERSE, null) ?: SMALLEST_LONG_VERSE, null)
}

private fun verseStyle(size: Int, font: FontFamily) = TextStyle(
  color = TextColor,
  fontSize = size.sp,
  fontFamily = font,
  lineHeight = (size * 1.75f).sp,
  textAlign = TextAlign.Center,
  textDirection = TextDirection.Rtl
)

private fun translationStyle(verseSize: Int): TextStyle {
  val size = (verseSize / 2).coerceAtLeast(SMALLEST_TRANSLATION)
  return TextStyle(
    color = SecondaryTextColor,
    fontSize = size.sp,
    lineHeight = (size * 1.42f).sp,
    textAlign = TextAlign.Center,
    textDirection = TextDirection.Content
  )
}

@Composable
private fun ButtonBar(
  texts: ListeningTexts,
  buttons: List<ListeningButton>,
  isOpen: Boolean,
  requester: (String) -> FocusRequester
) {
  Box(
    Modifier
      .fillMaxWidth()
      .padding(start = SafeHorizontal, end = SafeHorizontal, bottom = SafeBottom)
      .height(71.dp)
      .testTag("listening_buttons")
  ) {
    if (texts.endTitle == null) {
      Column(Modifier.width(215.dp).padding(top = 4.dp)) {
        Label(texts.title, 19, weight = FontWeight.Medium, modifier = Modifier.testTag("listening_title"))
        Label(texts.subtitle, 15, SecondaryTextColor)
      }
    }
    Row(
      Modifier.align(Alignment.TopCenter).focusGroup(),
      horizontalArrangement = Arrangement.spacedBy(ButtonGap)
    ) {
      buttons.forEach { LargeIconButton(it, isOpen, Modifier.focusRequester(requester(it.button.tag))) }
    }
  }
}

@Composable
internal fun LargeIconButton(item: ListeningButton, isOpen: Boolean, modifier: Modifier, colors: ButtonColors = ButtonColors()) {
  val button = item.button
  var isFocused by remember { mutableStateOf(false) }
  Column(Modifier.width(ButtonWidth), horizontalAlignment = Alignment.CenterHorizontally) {
    FocusButton(
      tag = button.tag,
      isOpen = isOpen,
      onClick = button.onClick,
      shape = CircleShape,
      modifier = modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = button.label },
      padding = PaddingValues(0.dp),
      onFocus = { isFocused = it },
      restingColor = if (item.isOn) colors.on else colors.text,
      focusedColor = colors.focus,
      focusedTextColor = colors.focusText
    ) { color, scale ->
      Icon(button.icon.painter(), null, Modifier.size(30.dp).scale(scale), color)
    }
    val name = if (isFocused) button.label else item.value
    if (name != null) {
      Label(
        name, if (isFocused) 17 else 16,
        color = if (isFocused) colors.text else colors.on,
        modifier = Modifier
          .padding(top = 2.dp)
          .wrapContentSize(Alignment.TopCenter, unbounded = true)
          .testTag(if (isFocused) "listening_button_name" else "listening_button_value")
          .semantics { hideFromAccessibility() }
      )
    }
  }
}

@Composable
private fun TimerList(listening: TvListening, options: List<TimerOption>) {
  val isOpen = listening.panel == ListeningPanel.TIMER
  val current = listening.timerState.choice
  val start = remember { FocusRequester() }
  val startsAt = current.takeIf { it != TimerChoice.OFF } ?: listening.lastTimerChoice
  Column(
    Modifier
      .width(240.dp)
      .background(ListColor, PanelShape)
      .border(1.dp, ListBorder, PanelShape)
      .padding(horizontal = 10.dp, vertical = 11.dp)
      .focusGroup()
      .testTag("timer_list")
  ) {
    Label(
      stringResource(R.string.tv_timer), 17, weight = FontWeight.Medium,
      modifier = Modifier.padding(start = 12.dp, bottom = 7.dp)
    )
    options.forEach { option ->
      FocusButton(
        tag = "timer_${option.choice.name}",
        isOpen = isOpen,
        onClick = { listening.chooseTimer(option.choice) },
        shape = ButtonShape,
        modifier = Modifier
          .fillMaxWidth()
          .height(42.dp)
          .then(if (option.choice == startsAt) Modifier.focusRequester(start) else Modifier)
          .semantics { selected = option.choice == current },
        padding = PaddingValues(horizontal = 12.dp)
      ) { color, _ ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Label(option.name, 17.5, color, modifier = Modifier.weight(1f))
          if (option.choice == current) {
            Icon(rememberVectorPainter(QuranIcons.Check), null, Modifier.size(22.dp), color)
          }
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

/** Footnotes can't be opened here. */
internal fun AyahTranslation.withoutFootnotes(): String =
  segments().filterIsInstance<TranslationSegment.Text>().joinToString("") { text.substring(it.range) }

/**
 * The number of a verse, which the font of the book draws as one mark. Numbers are otherwise laid out
 * from left to right, which turns the digits around for this font: 285 would be the marks 58 and 2.
 */
internal fun Int.toVerseMark(): String =
  toString().map { '\u0660' + (it - '0') }.joinToString("", prefix = "\u202E", postfix = "\u202C")
