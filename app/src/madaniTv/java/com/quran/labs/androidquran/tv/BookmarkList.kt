package com.quran.labs.androidquran.tv

import androidx.annotation.ColorRes
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.colorResource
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

/** Lists where each bookmark is, so that nobody moves one away by mistake. */
@Composable
internal fun BookmarkList(
  title: String,
  choices: List<BookmarkChoice>,
  startsAt: ReadingBookmarkType,
  isOpen: Boolean,
  onChoose: (BookmarkChoice) -> Unit
) = ChoiceList(
  tag = "bookmark_list",
  title = title,
  choices = choices.map { ListChoice("bookmark_${it.slot.name}", it.name, it.place, it.isHere) },
  startsAt = choices.indexOfFirst { it.slot == startsAt },
  isOpen = isOpen,
  icon = { index, isFocused, _, modifier ->
    val choice = choices[index]
    Icon(
      rememberVectorPainter(if (choice.isPlaced) QuranIcons.Bookmark else QuranIcons.BookmarkBorder),
      null, modifier, colorResource(choice.slot.color(isOnLight = isFocused))
    )
  },
  onChoose = { onChoose(choices[it]) }
)

@ColorRes
private fun ReadingBookmarkType.color(isOnLight: Boolean): Int = when (this) {
  ReadingBookmarkType.TEAL -> if (isOnLight) R.color.reading_bookmark_page_teal else R.color.reading_bookmark_page_teal_night
  ReadingBookmarkType.ORANGE -> if (isOnLight) R.color.reading_bookmark_page_orange else R.color.reading_bookmark_page_orange_night
  ReadingBookmarkType.RED -> if (isOnLight) R.color.reading_bookmark_page_red else R.color.reading_bookmark_page_red_night
}
