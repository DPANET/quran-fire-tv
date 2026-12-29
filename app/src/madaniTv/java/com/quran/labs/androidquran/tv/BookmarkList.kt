package com.quran.labs.androidquran.tv

import androidx.annotation.ColorRes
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
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.common.ui.core.R
import com.quran.labs.androidquran.common.ui.core.QuranIcons

/** One of the three reading bookmarks, as [ReaderPanel.Bookmarks] lists it. */
data class BookmarkChoice(
  val slot: ReadingBookmarkType,
  val name: String,
  val place: String,
  val isPlaced: Boolean,
  val isHere: Boolean
)

internal val BookmarkListWidth = 310.dp

/** Lists where each bookmark is, so that nobody moves one away by mistake. */
@Composable
internal fun BookmarkList(
  title: String,
  choices: List<BookmarkChoice>,
  startsAt: ReadingBookmarkType,
  isOpen: Boolean,
  onChoose: (BookmarkChoice) -> Unit
) {
  val start = remember { FocusRequester() }
  Column(
    Modifier
      .width(BookmarkListWidth)
      .background(ListColor, PanelShape)
      .border(1.dp, ListBorder, PanelShape)
      .padding(horizontal = 10.dp, vertical = 11.dp)
      .focusGroup()
      .testTag("bookmark_list")
  ) {
    Label(title, 17, weight = FontWeight.Medium, modifier = Modifier.padding(start = 12.dp, bottom = 7.dp))
    choices.forEach { choice ->
      var isFocused by remember { mutableStateOf(false) }
      FocusButton(
        tag = "bookmark_${choice.slot.name}",
        isOpen = isOpen,
        onClick = { onChoose(choice) },
        shape = ButtonShape,
        modifier = Modifier
          .fillMaxWidth()
          .height(56.dp)
          .then(if (choice.slot == startsAt) Modifier.focusRequester(start) else Modifier)
          .semantics { selected = choice.isHere },
        padding = PaddingValues(horizontal = 12.dp),
        onFocus = { isFocused = it }
      ) { color, _ ->
        Row(
          Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Icon(
            rememberVectorPainter(if (choice.isPlaced) QuranIcons.Bookmark else QuranIcons.BookmarkBorder),
            null, Modifier.size(23.dp), colorResource(choice.slot.color(isOnLight = isFocused))
          )
          Column(Modifier.weight(1f)) {
            Label(choice.name, 17.5, color, FontWeight.Medium, lineHeight = 1.2f)
            Label(choice.place, 14.5, if (isFocused) color else SecondaryTextColor, lineHeight = 1.2f)
          }
          if (choice.isHere) Icon(rememberVectorPainter(QuranIcons.Check), null, Modifier.size(22.dp), color)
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

@ColorRes
private fun ReadingBookmarkType.color(isOnLight: Boolean): Int = when (this) {
  ReadingBookmarkType.TEAL -> if (isOnLight) R.color.reading_bookmark_page_teal else R.color.reading_bookmark_page_teal_night
  ReadingBookmarkType.ORANGE -> if (isOnLight) R.color.reading_bookmark_page_orange else R.color.reading_bookmark_page_orange_night
  ReadingBookmarkType.RED -> if (isOnLight) R.color.reading_bookmark_page_red else R.color.reading_bookmark_page_red_night
}
