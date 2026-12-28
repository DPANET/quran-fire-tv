package com.quran.labs.androidquran.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A button in a panel. [tag] is the fixed name that the remote tests look for. */
data class PanelButton(val tag: String, val label: String, val onClick: () -> Unit)

sealed interface ReaderPanel {
  data object None : ReaderPanel
  data object Controls : ReaderPanel
  data class VerseMenu(val title: String) : ReaderPanel
}

private val PanelColor = Color(0xF2162023)
private val ButtonColor = Color(0xFF2A383D)
private val FocusedColor = Color(0xFFF2F5F5)

/**
 * Draws over the page. A closed panel isn't composed at all, so the remote can't land on it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReaderPanels(
  panel: ReaderPanel,
  title: String,
  subtitle: String,
  message: String?,
  buttons: List<PanelButton>
) {
  Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
    if (panel is ReaderPanel.Controls) {
      Row(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth()
          .background(PanelColor)
          .padding(start = 48.dp, end = 48.dp, top = 27.dp, bottom = 12.dp)
          .testTag("reader_info"),
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(title, color = Color.White, fontSize = 20.sp)
        Text(subtitle, color = Color.White, fontSize = 18.sp)
      }
    }

    if (panel !is ReaderPanel.None) {
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .background(PanelColor)
          .padding(start = 48.dp, end = 48.dp, top = 16.dp, bottom = 27.dp)
          .testTag(if (panel is ReaderPanel.Controls) "reader_controls" else "verse_menu"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        if (panel is ReaderPanel.VerseMenu) {
          Text(panel.title, color = Color.White, fontSize = 20.sp)
        }
        ButtonRow(buttons)
      }
    } else if (message != null) {
      Text(
        text = message,
        color = Color.White,
        fontSize = 18.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .padding(horizontal = 48.dp, vertical = 27.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(PanelColor)
          .padding(horizontal = 20.dp, vertical = 12.dp)
          .testTag("reader_message")
      )
    }
  }
}

@Composable
private fun ButtonRow(buttons: List<PanelButton>) {
  val first = remember { FocusRequester() }
  Row(
    modifier = Modifier.focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    buttons.forEachIndexed { index, button ->
      TvButton(button, if (index == 0) Modifier.focusRequester(first) else Modifier)
    }
  }
  LaunchedEffect(Unit) { first.requestFocus() }
}

@Composable
private fun TvButton(button: PanelButton, modifier: Modifier = Modifier) {
  val interactions = remember { MutableInteractionSource() }
  val isFocused by interactions.collectIsFocusedAsState()
  val shape = RoundedCornerShape(12.dp)
  Text(
    text = button.label,
    color = if (isFocused) Color.Black else Color.White,
    fontSize = 18.sp,
    maxLines = 1,
    modifier = modifier
      // after a click with a mouse, buttons otherwise refuse the remote's focus
      .focusProperties { canFocus = true }
      .clip(shape)
      .background(if (isFocused) FocusedColor else ButtonColor)
      .border(3.dp, if (isFocused) Color(0xFF37A6B8) else Color.Transparent, shape)
      .clickable(
        interactionSource = interactions,
        indication = null,
        role = Role.Button,
        onClick = button.onClick
      )
      .padding(horizontal = 20.dp, vertical = 14.dp)
      .testTag(button.tag)
  )
}
