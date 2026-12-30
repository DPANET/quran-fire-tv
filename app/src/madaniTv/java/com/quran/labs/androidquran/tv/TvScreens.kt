package com.quran.labs.androidquran.tv

import android.app.Activity
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.core.text.HtmlCompat
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.lifecycle.withStarted
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import com.quran.data.core.QuranFileManager
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.HelpActivity
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.common.ui.core.darkSurface
import com.quran.labs.androidquran.common.ui.core.lightSurface
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.ui.fragment.JuzListFragment
import com.quran.labs.androidquran.ui.fragment.SuraListFragment
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.mobile.feature.downloadmanager.AudioManagerActivity
import com.quran.mobile.feature.downloadmanager.SheikhAudioDownloadsActivity
import dev.zacsweers.metro.ContributesTo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@ContributesTo(AppScope::class)
interface TvScreensComponent {
  val quranFileManager: QuranFileManager
  val quranInfo: QuranInfo
}

/**
 * Fits the phone's screens to a TV without changing them: nothing in the part of the screen that a
 * TV can cut off, larger text, a frame around what the remote is on, and nothing that a TV can't do.
 *
 * The reader has its own layout, so this leaves it alone.
 */
class TvScreens : ActivityLifecycleCallbacks {
  /** Until the lists are back on the screen. */
  private var leftAt: ReaderPlace? = null

  override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
    if (activity is TvReaderActivity) return
    // this is before the screen's layout is read
    setUp(activity)
    // it offers to download the times that are missing, and these only come with the app
    if (activity is AudioManagerActivity || activity is SheikhAudioDownloadsActivity) installTimings(activity)
    if (activity is QuranActivity && savedInstanceState == null) openLastPage(activity)
    (activity as? FragmentActivity)?.supportFragmentManager
      ?.registerFragmentLifecycleCallbacks(TvFragments, true)
  }

  override fun onActivityStarted(activity: Activity) {
    val decor = activity.window.decorView as ViewGroup
    if (activity is TvReaderActivity) {
      decor.setTag(R.id.tv_reader, true)
      return
    }
    if (decor.getTag(R.id.tv_focus) != null) return

    val content = activity.findViewById<ViewGroup>(android.R.id.content)
    val horizontal = activity.resources.getDimensionPixelSize(R.dimen.tv_safe_horizontal)
    val vertical = activity.resources.getDimensionPixelSize(R.dimen.tv_safe_vertical)
    content.setPadding(horizontal, vertical, horizontal, vertical)
    // so that the margin looks like part of the page
    activity.window.setBackgroundDrawable(pageColor(activity).toDrawable())

    FocusFrame.addTo(decor)
    val focus = ScreenFocus(activity.window, content)
    decor.setTag(R.id.tv_focus, focus)
    if (activity is HelpActivity) showTvHelp(activity)
    if (activity is QuranActivity) hidePhoneMenuItems(activity)
  }

  override fun onActivityResumed(activity: Activity) {
    if (activity is QuranActivity) {
      leftAt?.let { (activity.window.decorView.getTag(R.id.tv_focus) as? ScreenFocus)?.moveTo(indexLists(activity, it), it.isListAskedFor) }
      leftAt = null
    }
    // the search page stays open, and gets the words to look for as a new intent
    if (activity is SearchActivity && activity.intent.action == Intent.ACTION_SEARCH) {
      (activity.window.decorView.getTag(R.id.tv_focus) as? ScreenFocus)?.moveToResults()
    }
  }

  override fun onActivityPaused(activity: Activity) {
    if (activity is TvReaderActivity) leftAt = activity.place()
  }

  override fun onActivityStopped(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
  override fun onActivityDestroyed(activity: Activity) = Unit

  /** Starting the app goes on where the reading stopped. Back leads to the suras, which is where it starts without one. */
  private fun openLastPage(activity: QuranActivity) {
    val intent = activity.intent
    // only the start of the app has the first, and a change of language opens the same intent again
    if (!intent.hasExtra(QuranActivity.EXTRA_SHOW_TRANSLATION_UPGRADE) || intent.hasExtra(EXTRA_IS_STARTED)) return
    intent.putExtra(EXTRA_IS_STARTED, true)
    activity.lifecycleScope.launch {
      // it doesn't have its parts until it's created
      activity.lifecycle.withStarted {}
      val page = activity.latestPageTracker.latestPage.first()
      if (page != Constants.NO_PAGE) activity.lifecycle.withResumed { activity.jumpTo(page) }
    }
  }

  private fun installTimings(activity: Activity) {
    val component = (activity.application as QuranApplication).applicationComponent as TvScreensComponent
    component.quranFileManager.audioFileDirectory()?.let { RecitationTimings.installAll(activity, it) }
  }

  /**
   * The phone's smallest text is 12sp, and 14sp is the least that can be read from a sofa. The audio
   * pages also need telling about the app's own theme, as they otherwise follow the TV's.
   */
  private fun setUp(activity: Activity) {
    val resources = activity.resources
    val configuration = Configuration(resources.configuration)
    configuration.fontScale = maxOf(configuration.fontScale, TEXT_SCALE)
    val night = when (AppCompatDelegate.getDefaultNightMode()) {
      AppCompatDelegate.MODE_NIGHT_YES -> Configuration.UI_MODE_NIGHT_YES
      AppCompatDelegate.MODE_NIGHT_NO -> Configuration.UI_MODE_NIGHT_NO
      else -> null
    }
    if (night != null && activity !is AppCompatActivity) {
      configuration.uiMode = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
    }
    if (configuration == resources.configuration) return
    @Suppress("DEPRECATION") // its replacement has to be called by the activity itself
    resources.updateConfiguration(configuration, resources.displayMetrics)
  }

  private fun pageColor(activity: Activity): Int {
    val isNight = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
      Configuration.UI_MODE_NIGHT_YES
    return when {
      activity is AppCompatActivity -> activity.getColor(R.color.toolbar)
      isNight -> darkSurface.toArgb()
      else -> lightSurface.toArgb()
    }
  }

  private fun showTvHelp(activity: HelpActivity) {
    activity.findViewById<TextView>(R.id.txtHelp).text =
      HtmlCompat.fromHtml(activity.getString(R.string.tv_help), HtmlCompat.FROM_HTML_MODE_COMPACT)
    // asks for an email, which a TV can't send. Without it the arrows scroll the text.
    activity.findViewById<View>(R.id.email_us).isVisible = false
  }

  /** These open a phone's app store, or share a file. */
  private fun hidePhoneMenuItems(activity: AppCompatActivity) {
    val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
    toolbar.viewTreeObserver.addOnPreDrawListener {
      listOf(R.id.other_apps, R.id.notes_share_all).forEach { id ->
        toolbar.menu.findItem(id)?.takeIf { it.isVisible }?.isVisible = false
      }
      true
    }
  }

  private object TvFragments : FragmentManager.FragmentLifecycleCallbacks() {
    override fun onFragmentViewCreated(
      fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?
    ) {
      if (f is PreferenceFragmentCompat) TvSettings.adapt(f)
    }

    // Fire OS 7 can't tell which windows are open, but knows of these
    override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
      val decor = (f as? DialogFragment)?.dialog?.window?.decorView as? ViewGroup
      if (decor != null) FocusFrame.addTo(decor)
    }
  }

  private companion object {
    const val TEXT_SCALE = 1.17f
    const val EXTRA_IS_STARTED = "tvIsStarted"
  }
}

/** One of the phone's lists, which only know the place that they were scrolled to, and the row to show in it. */
private class IndexList(
  private val activity: QuranActivity,
  index: Int,
  private val fragment: Class<out Fragment>,
  private val choice: ReaderPlace.Choice,
  private val rowOf: (value: Int, rows: Int) -> Int
) {
  // the tabs are the other way around in Arabic
  val tab = if (QuranUtils.isRtl()) activity.findViewById<ViewPager>(R.id.index_pager).adapter!!.count - 1 - index else index

  /** Without its rows, which can come late, there's nothing to go by. */
  val view: RecyclerView?
    get() = activity.supportFragmentManager.fragments.firstOrNull(fragment::isInstance)
      ?.view?.findViewById<RecyclerView>(R.id.recycler_view)?.takeIf { it.adapter!!.itemCount > 0 }

  // the one that was opened from here, if it's still as good as the others on its page
  private val value = view?.let { list -> choice.others.firstOrNull { rowOf(it, list.adapter!!.itemCount) == focusedRow(list) } }
    ?: choice.best
  var scrolledTo = RecyclerView.NO_POSITION

  fun row(list: RecyclerView): Int = rowOf(value, list.adapter!!.itemCount)

  fun focusedRow(list: RecyclerView): Int? = list.focusedChild?.let(list::getChildAdapterPosition)
}

private fun indexLists(activity: QuranActivity, place: ReaderPlace): List<IndexList> {
  val info = ((activity.application as QuranApplication).applicationComponent as TvScreensComponent).quranInfo
  return listOf(
    IndexList(activity, 0, SuraListFragment::class.java, place.sura, info::suraRow),
    IndexList(activity, 1, JuzListFragment::class.java, place.quarter) { quarter, _ -> quarterRow(quarter) }
  )
}

/** Starts the remote on a screen's list, and brings it back when it's on something off the screen. */
private class ScreenFocus(
  window: Window,
  private val content: ViewGroup
) : ViewTreeObserver.OnPreDrawListener {
  private val decor = window.decorView as ViewGroup
  private val visible = Rect()
  private val pager: ViewPager? = decor.findViewById(R.id.index_pager)
  private val tabs = decor.findViewById<ViewGroup>(R.id.indicator)?.getChildAt(0) as? ViewGroup
  private var isUsed = false
  private var isWaitingForResults = false
  private var isChecking = false
  private var lists = emptyList<IndexList>()

  // from the reader, and not used since
  private var isBack = false

  init {
    decor.descendants.filterIsInstance<Toolbar>().forEach {
      // some TVs say that they have a touch screen, which would keep the remote off the toolbar
      it.touchscreenBlocksFocus = false
    }
    // with an empty page, the pager itself would take the focus, and there'd be nothing to see it on
    pager?.isFocusable = false
    if (pager != null && tabs != null) {
      decor.viewTreeObserver.addOnGlobalFocusChangeListener { old, new -> openTab(pager, tabs, old, new) }
    }
    decor.viewTreeObserver.addOnPreDrawListener(this)
    window.callback = object : Window.Callback by window.callback {
      private val original = window.callback
      override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        isUsed = true
        if (event.action == KeyEvent.ACTION_DOWN) {
          isBack = false
          lists = lists.filter { it.tab != pager?.currentItem }
        }
        return original.dispatchKeyEvent(event)
      }

      override fun onWindowFocusChanged(hasFocus: Boolean) {
        original.onWindowFocusChanged(hasFocus)
        // a menu or a dialog has opened over the page
        if (!hasFocus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          decor.post {
            WindowInspector.getGlobalWindowViews().filterIsInstance<ViewGroup>()
              // a window doesn't say which screen it belongs to
              .filter { it.getTag(R.id.tv_reader) == null }
              .forEach(FocusFrame::addTo)
          }
        }
      }
    }
  }

  /** For when the focus is in the text that was searched for, and the results are on their way. */
  fun moveToResults() {
    isWaitingForResults = true
    decor.invalidate()
  }

  /** Until the remote is used on each of them, as the rows can come late, or once more. */
  fun moveTo(lists: List<IndexList>, isFirstAskedFor: Boolean) {
    this.lists = lists
    isBack = true
    if (isFirstAskedFor) pager?.currentItem = lists.first().tab
    decor.invalidate()
  }

  /** Whether this list has the focus, or is about to. */
  private fun showPlace(place: IndexList): Boolean {
    val list = place.view ?: return false
    // on the way along the tabs, it's the tab that has the focus
    val isOpen = pager?.currentItem == place.tab && (isBack || pager.hasFocus())
    val row = place.row(list)
    if (place.focusedRow(list) == row) return isOpen
    if (row != place.scrolledTo) {
      place.scrolledTo = row
      (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(row, list.height / 3)
    } else if (isOpen) {
      list.findViewHolderForAdapterPosition(row)?.itemView?.requestFocus()
    }
    return isOpen
  }

  override fun onPreDraw(): Boolean {
    if (lists.count(::showPlace) > 0) return true
    val focused = decor.findFocus()
    // a list can be filled late, or again, which leaves the focus on the toolbar
    if (isWaitingForResults || (!isUsed && focused !is EditText)) focusList(focused)
    // a list keeps the focus itself while it's empty, and doesn't hand it to its rows when they come
    if (focused is RecyclerView) focused.focusFirstRow()
    if (focused != null && focused.isLost() && !isChecking) {
      isChecking = true
      // it can just be on its way in, or waiting for its rows
      decor.postDelayed({
        isChecking = false
        if (decor.findFocus() === focused && focused.isLost()) returnToScreen()
      }, SETTLE_MS)
    }
    return true
  }

  /** Off the screen, or on a list itself because none of its rows took the focus. */
  private fun View.isLost() = !getGlobalVisibleRect(visible) || this is RecyclerView

  private fun focusList(focused: View?) {
    val list = content.descendants.firstOrNull {
      (it is RecyclerView || it is ListView || it is ScrollView) && it.isShown && it.getGlobalVisibleRect(visible)
    } as? ViewGroup ?: return
    if (list.hasFocus() && list !== focused) return
    when (list) {
      is ListView -> if (list.childCount > 0 && list.requestFocus()) isWaitingForResults = false
      is ScrollView -> list.requestFocus()
      is RecyclerView -> list.focusFirstRow()
    }
  }

  private fun RecyclerView.focusFirstRow() =
    children.any { it.hasFocusable() && it.requestFocus() }

  /** Moving along the tabs opens them. Coming from elsewhere starts on the one that's open. */
  private fun openTab(pager: ViewPager, tabs: ViewGroup, old: View?, new: View?) {
    val index = if (new == null) -1 else tabs.indexOfChild(new)
    if (index == -1 || index == pager.currentItem) return
    if (old != null && tabs.indexOfChild(old) != -1) {
      pager.currentItem = index
    } else {
      tabs.getChildAt(pager.currentItem)?.requestFocus()
    }
  }

  /** As after moving to a tab that has nothing in it: the tab itself is what's left to be on. */
  private fun returnToScreen() {
    val tab = if (tabs != null && pager != null) tabs.getChildAt(pager.currentItem) else null
    if (tab?.requestFocus() != true) decor.requestFocus()
  }

  private companion object {
    const val SETTLE_MS = 400L
  }
}
