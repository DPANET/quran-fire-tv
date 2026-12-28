package com.quran.labs.androidquran.tv

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.R
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.mobile.feature.translation.inline.InlineTranslationBody
import com.quran.mobile.feature.translation.inline.InlineTranslationState
import com.quran.mobile.feature.translation.verse.LocalTranslationTextStyle
import com.quran.mobile.feature.translation.verse.TranslationText
import com.quran.mobile.feature.translation.verse.TranslationTextStyle
import com.quran.mobile.feature.translation.verse.TranslatorName
import kotlinx.coroutines.flow.Flow

private val QuoteColor = Color(0xFF8FD0DE)
private const val SCROLL_MS = 260

/** How much of the screen one press moves by. The rest stays, to carry on reading from. */
private const val SCROLL_PART = 0.7f

/**
 * The tafsir or translation of one verse. It has no buttons: the reader sends it the remote's arrows
 * as [scrolls], 1 for down and -1 for up.
 */
@Composable
internal fun TafsirPanel(
  title: String,
  state: InlineTranslationState?,
  player: PlayerState,
  isOpen: Boolean,
  scrolls: Flow<Int>
) {
  val body = state?.body
  val verses = body as? InlineTranslationBody.Verses
  Column(
    Modifier
      .padding(horizontal = PanelMargin, vertical = 12.dp)
      .width(438.dp)
      .fillMaxHeight()
      // long text needs a steadier background than the names on the bars
      .background(PanelColor, PanelShape)
      .padding(horizontal = PanelPadding, vertical = 15.dp)
      .testTag("tafsir_panel")
  ) {
    Label(title, 19, weight = FontWeight.SemiBold)
    Label(
      verses?.result?.translations?.singleOrNull()?.resolveTranslatorName()
        ?: stringResource(R.string.tv_show_translation),
      14.5, SecondaryTextColor
    )
    Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 10.dp)) {
      when {
        verses != null -> key(verses.range) { TafsirText(verses, isOpen, scrolls) }
        body == InlineTranslationBody.Empty -> Label(stringResource(R.string.tv_tafsir_empty), 18, maxLines = 3)
        else -> Label(stringResource(CoreR.string.loading), 18, SecondaryTextColor)
      }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(SecondaryTextColor.copy(alpha = 0.25f)))
    Row(
      Modifier.fillMaxWidth().padding(top = 7.dp).testTag("tafsir_keys"),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      if (player is PlayerState.Loading) {
        // the bar that has this otherwise isn't open
        Label(
          player.percent?.let { stringResource(R.string.tv_downloading_percent, it) }
            ?: stringResource(CoreR.string.loading),
          14, SecondaryTextColor
        )
      } else {
        Label(stringResource(R.string.tv_tafsir_scroll), 14, SecondaryTextColor)
        Label(stringResource(R.string.tv_tafsir_ayah), 14, SecondaryTextColor)
        Label(stringResource(R.string.tv_tafsir_select), 14, SecondaryTextColor)
        Label(stringResource(R.string.tv_tafsir_back), 14, SecondaryTextColor)
      }
    }
  }
}

@Composable
private fun TafsirText(verses: InlineTranslationBody.Verses, isOpen: Boolean, scrolls: Flow<Int>) {
  val scroll = rememberScrollState()
  if (isOpen) {
    LaunchedEffect(scrolls) {
      scrolls.collect { scroll.animateScrollBy(it * scroll.viewportSize * SCROLL_PART, tween(SCROLL_MS)) }
    }
  }
  val size = verses.translationTextSize.sp
  val style = remember(size) {
    TranslationTextStyle(
      textSize = size,
      ayahTextSize = size,
      textColor = TextColor,
      accentColor = QuoteColor,
      footnoteColor = SecondaryTextColor
    )
  }
  val texts = verses.result.verses.flatMap { it.translations }
  Column(
    Modifier
      .fillMaxSize()
      .scrollMark(scroll)
      .padding(end = 10.dp)
      .verticalScroll(scroll)
      .testTag("tafsir_text"),
    verticalArrangement = Arrangement.spacedBy(14.dp)
  ) {
    if (texts.isEmpty()) Label(stringResource(R.string.tv_tafsir_empty), 18, maxLines = 3)
    CompositionLocalProvider(LocalTranslationTextStyle provides style) {
      texts.forEach {
        if (verses.showTranslatorNames) TranslatorName(it.translation.resolveTranslatorName())
        TranslationText(it)
      }
    }
  }
}

/** Shows how much text there is, and where in it this is. */
private fun Modifier.scrollMark(scroll: ScrollState) = drawWithContent {
  drawContent()
  if (scroll.maxValue in 1 until Int.MAX_VALUE) {
    val all = size.height + scroll.maxValue
    val width = 3.dp.toPx()
    drawRoundRect(
      SecondaryTextColor.copy(alpha = 0.6f),
      topLeft = Offset(
        if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - width,
        size.height * scroll.value / all
      ),
      size = Size(width, size.height * size.height / all),
      cornerRadius = CornerRadius(width / 2)
    )
  }
}
