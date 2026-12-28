package com.quran.labs.androidquran.ui

import com.quran.labs.androidquran.di.component.activity.PagerActivityComponent
import com.quran.labs.androidquran.ui.translation.TranslationPlace

/** What a page needs from the screen that shows it, on a phone or on a TV. */
interface ReadingHost {
  val pagerActivityComponent: PagerActivityComponent

  /** Shows or hides the controls around the page. */
  fun toggleActionBar()

  /** The place to restore on this page, if it was made again. */
  fun takeTranslationPlace(page: Int): TranslationPlace?
}
