package com.quran.labs.androidquran.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons

internal data class ListChoice(val tag: String, val name: String, val detail: String, val isChosen: Boolean)

internal val ChoiceListWidth = 310.dp

/** A short list that opens from a button, on the row [startsAt]. A tick marks what's chosen already. */
@Composable
internal fun ChoiceList(
  tag: String,
  title: String,
  choices: List<ListChoice>,
  startsAt: Int,
  isOpen: Boolean,
  icon: @Composable (index: Int, isFocused: Boolean, color: Color, modifier: Modifier) -> Unit,
  onChoose: (Int) -> Unit
) {
  val start = remember { FocusRequester() }
  Column(
    Modifier
      .width(ChoiceListWidth)
      .background(ListColor, PanelShape)
      .border(1.dp, ListBorder, PanelShape)
      .padding(horizontal = 10.dp, vertical = 11.dp)
      .focusGroup()
      .testTag(tag)
  ) {
    Label(title, 17, weight = FontWeight.Medium, modifier = Modifier.padding(start = 12.dp, bottom = 7.dp))
    choices.forEachIndexed { index, choice ->
      var isFocused by remember { mutableStateOf(false) }
      FocusButton(
        tag = choice.tag,
        isOpen = isOpen,
        onClick = { onChoose(index) },
        shape = ButtonShape,
        modifier = Modifier
          .fillMaxWidth()
          .height(56.dp)
          .then(if (index == startsAt) Modifier.focusRequester(start) else Modifier)
          .semantics { selected = choice.isChosen },
        padding = PaddingValues(horizontal = 12.dp),
        onFocus = { isFocused = it }
      ) { color, _ ->
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          icon(index, isFocused, color, Modifier.size(23.dp))
          Column(Modifier.weight(1f)) {
            Label(choice.name, 17.5, color, FontWeight.Medium, lineHeight = 1.2f)
            Label(choice.detail, 14.5, if (isFocused) color else SecondaryTextColor, lineHeight = 1.2f)
          }
          if (choice.isChosen) Icon(rememberVectorPainter(QuranIcons.Check), null, Modifier.size(22.dp), color)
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
