package com.quran.labs.androidquran.tv

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.data.Constants

/** How much of the book is on the screen at once. */
enum class PageView(@StringRes val label: Int, @StringRes val detail: Int) {
  /** One page at the width that suits a TV, as the phone app shows it on its side. It scrolls. */
  FULL_WIDTH(R.string.tv_view_full_width, R.string.tv_view_full_width_detail),
  TWO_PAGES(R.string.tv_view_two_pages, R.string.tv_view_two_pages_detail),

  /** One page with all of its lines, as the phone app shows it upright. */
  WHOLE_PAGE(R.string.tv_view_whole_page, R.string.tv_view_whole_page_detail);

  val icon: ImageVector
    get() = when (this) {
      FULL_WIDTH -> TvIcons.FullWidth
      TWO_PAGES -> QuranIcons.MenuBook
      WHOLE_PAGE -> TvIcons.WholePage
    }

  fun save(prefs: SharedPreferences) = prefs.edit(commit = true) {
    // the phone's code reads this one too, for the size of the pages that it downloads
    putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, this@PageView == TWO_PAGES)
    putBoolean(PREF_WHOLE_PAGE, this@PageView == WHOLE_PAGE)
    // only here are the names on the page itself large enough for a TV
    putBoolean(Constants.PREF_OVERLAY_PAGE_INFO, this@PageView == FULL_WIDTH)
  }

  companion object {
    const val PREF_WHOLE_PAGE = "tvWholePage"

    fun from(prefs: SharedPreferences): PageView = when {
      prefs.getBoolean(Constants.PREF_DUAL_PAGE_ENABLED, true) -> TWO_PAGES
      prefs.getBoolean(PREF_WHOLE_PAGE, false) -> WHOLE_PAGE
      else -> FULL_WIDTH
    }
  }
}

internal const val TAG_VIEW = "button_view"

@Composable
internal fun PageViewList(current: PageView, isOpen: Boolean, onChoose: (PageView) -> Unit) = ChoiceList(
  tag = "view_list",
  title = stringResource(R.string.tv_page_view),
  choices = PageView.entries.map {
    ListChoice("view_${it.name}", stringResource(it.label), stringResource(it.detail), isChosen = it == current)
  },
  startsAt = current.ordinal,
  isOpen = isOpen,
  icon = { index, _, color, modifier -> Icon(rememberVectorPainter(PageView.entries[index].icon), null, modifier, color) },
  onChoose = { onChoose(PageView.entries[it]) }
)

/** What the phone has above and below a whole page, in the corners, as the page takes all of the height. */
@Composable
internal fun WholePageNames(sura: String, juz: String, page: String, isNight: Boolean) = FixedTextSize {
  Box(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 27.dp)) {
    val color = if (isNight) Color(0xFF9AA4AB) else Color(0xFF55636C)
    // on the same sides in every language, as on the phone
    listOf(
      Triple(sura, "page_sura", AbsoluteAlignment.TopLeft),
      Triple(juz, "page_juz", AbsoluteAlignment.TopRight),
      Triple(page, "page_number", AbsoluteAlignment.BottomRight)
    ).forEach { (text, tag, corner) ->
      Label(text, 16, color, modifier = Modifier.align(corner).widthIn(max = CornerWidth).testTag(tag))
    }
  }
}

// between the edge that a TV can cut off and the page, whose text is 310 of the 960 wide
private val CornerWidth = 265.dp
