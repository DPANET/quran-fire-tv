package com.quran.labs.androidquran.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.descendants
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.children
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.labs.androidquran.AboutUsActivity
import com.quran.labs.androidquran.HelpActivity
import com.quran.labs.androidquran.QuranPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.translation.Translation
import com.quran.labs.androidquran.dao.translation.TranslationHeader
import com.quran.labs.androidquran.dao.translation.TranslationItem
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.pageselect.PageSelectActivity
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.ui.TranslationManagerActivity
import com.quran.labs.androidquran.ui.adapter.TranslationsAdapter
import com.quran.labs.androidquran.ui.fragment.SuraListFragment
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.mobile.feature.downloadmanager.AudioManagerActivity
import com.quran.mobile.feature.downloadmanager.SheikhAudioDownloadsActivity
import com.quran.mobile.feature.pagetheme.R as PageThemeR
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import com.quran.data.dao.BookmarksDao
import com.quran.data.model.SuraAyah
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.labs.androidquran.ui.BookmarkListActivity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

class TvScreensEnglishTest : TvScreensTest()

@Config(qualifiers = "+ar-ldrtl")
class TvScreensArabicTest : TvScreensTest()

/** Uses the phone's screens on a TV with the arrows of its remote, as people do outside the reader. */
@Config(
  application = TestApplication::class,
  qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad",
  sdk = [30]
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
abstract class TvScreensTest {
  @get:Rule val compose = createEmptyComposeRule()

  protected val context = ApplicationProvider.getApplicationContext<TestApplication>()
  private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
  private val screens = TvScreens()
  private var controller: ActivityController<out Activity>? = null
  private val activity: Activity get() = controller!!.get()

  /** The dialog on top, if there is one, else the screen. */
  private val root: ViewGroup
    get() = (ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window ?: activity.window).decorView as ViewGroup

  @Before
  fun setUp() {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    shadowOf(context.packageManager).setSystemFeature("android.hardware.touchscreen", false)
    // the pages have spinners, which never stop
    compose.mainClock.autoAdvance = false
    prefs.edit().clear().commit()
    TvDefaults.apply(prefs)
    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
    context.registerActivityLifecycleCallbacks(screens)
  }

  @After
  fun tearDown() {
    ShadowDialog.getLatestDialog()?.dismiss()
    controller?.close()
    context.unregisterActivityLifecycleCallbacks(screens)
    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
    QuranSettings.setInstance(null)
  }

  // region Lists of suras, juz' and bookmarks

  @Test
  fun `the remote starts on the list, and select opens the reader`() {
    openLists()
    assertOnRowOf(R.id.recycler_view)
    press(DOWN, times = 3)
    assertOnRowOf(R.id.recycler_view)
    assertFocusShows()
    focused().performClick()
    assertThat(shadowOf(activity).nextStartedActivity.component?.className).endsWith(".PagerActivity")
  }

  @Test
  fun `the list has every sura in the row that's worked out for it`() {
    openLists()
    val list = suraList()
    val info = quranInfo()
    listOf(0, 3).forEach { bookmarks ->
      val rows = list.adapter!!.itemCount + bookmarks
      val found = (1..114).map { info.suraRow(it, rows) - bookmarks }
      assertThat(found).isInStrictOrder()
      found.forEachIndexed { index, row ->
        val holder = list.adapter!!.createViewHolder(list, list.adapter!!.getItemViewType(row))
        list.adapter!!.bindViewHolder(holder, row)
        val number = holder.itemView.findViewById<TextView>(R.id.suraNumber).text.toString()
        assertThat(number).isEqualTo(QuranUtils.getLocalizedNumber(index + 1))
      }
    }
  }

  @Test
  fun `coming from the reader, the list is on the sura that was read`() {
    openLists()
    val info = quranInfo()
    listOf(true, false).forEach { isDual ->
      prefs.edit().putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, isDual).commit()
      ((1..604).shuffled().take(8) + listOf(604, 1)).forEach { page ->
        val before = focusedSura()
        val shown = read(page)
        assertThat(shown).isEqualTo(if (isDual && page % 2 == 0) page - 1 else page)
        val last = info.getPageBounds(if (isDual) shown + 1 else shown)[2]
        // another one that starts here too stays
        val named = info.getSuraNumberFromPage(shown)
        val sura = before?.takeIf { it in named..last } ?: named
        assertWithMessage("page $page").that(focusedSura()).isEqualTo(sura)
        assertFocusShows()
      }
    }
    // the remote goes on from there
    read(300)
    val sura = focusedSura()!!
    repeat(3) { press(DOWN) }
    assertThat(focusedSura() ?: sura + 1).isGreaterThan(sura)
  }

  @Test
  fun `a verse says which of the suras on the page it is, and so does the row that was opened`() {
    openLists()
    read(604) { ReflectionHelpers.setField(it, "selectedVerse", SuraAyah(114, 2)) }
    assertThat(focusedSura()).isEqualTo(114)
    // 112 is the first on this page
    read(604)
    assertThat(focusedSura()).isEqualTo(114)
    read(601)
    assertThat(focusedSura()).isEqualTo(103)
  }

  @Test
  fun `the button of the list leads to the suras, and back to the tab that was open`() {
    openLists()
    val pager = activity.findViewById<ViewPager>(R.id.index_pager)
    val suras = pager.currentItem
    press(if (suras == 0) RIGHT else LEFT)
    val juz = pager.currentItem
    assertThat(juz).isNotEqualTo(suras)
    read(441)
    assertThat(pager.currentItem).isEqualTo(juz)
    read(441) { reader -> ReflectionHelpers.setField(reader, "isListAskedFor", true) }
    assertThat(pager.currentItem).isEqualTo(suras)
    assertThat(focusedSura()).isEqualTo(36)
    assertFocusShows()
  }

  @Test
  fun `reading on into the next sura moves the list on to it`() {
    useOnePage()
    openLists()
    val info = quranInfo()
    // the next one starts on a page of its own, or under the end of this one
    val suras = listOf(29) + (1..113).filter { info.getPageNumberForSura(it) < info.getPageNumberForSura(it + 1) }.shuffled().take(9)
    val wrong = suras.mapNotNull { sura ->
      val first = info.getPageNumberForSura(sura)
      val next = info.getPageNumberForSura(sura + 1)
      read(first) { it.selectedVerse(SuraAyah(sura, 1)) }
      assertThat(focusedSura()).isEqualTo(sura)
      val left = read(next - 1) { it.press(LEFT) }
      if (sura == 29) takePicture("list")
      val wanted = info.getSuraNumberFromPage(next)
      println("WALK from sura $sura on to page $next: left on ${left}, wanted $wanted, was on ${focusedSura()}")
      if (focusedSura() == wanted) null else sura
    }
    assertThat(wrong).isEmpty()
  }

  @Test
  fun `the list is on the sura that the channel buttons went to`() {
    useOnePage()
    openLists()
    read(604) { it.press(KeyEvent.KEYCODE_CHANNEL_UP) }
    assertThat(focusedSura()).isEqualTo(113)
    read(604) { it.press(KeyEvent.KEYCODE_CHANNEL_UP, times = 2) }
    assertThat(focusedSura()).isEqualTo(114)
    read(596) { it.press(KeyEvent.KEYCODE_CHANNEL_DOWN) }
    // the page begins with the end of 92
    assertThat(focusedSura()).isEqualTo(91)
  }

  private fun useOnePage() = prefs.edit().putString(Constants.PREF_PAGE_TYPE, "madani")
    .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, false).commit()

  private fun TvReaderActivity.selectedVerse(verse: SuraAyah) = ReflectionHelpers.setField(this, "selectedVerse", verse)

  private fun TvReaderActivity.press(key: Int, times: Int = 1) = repeat(times) {
    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
  }

  private fun takePicture(name: String) {
    val folder = java.io.File(System.getenv("TV_PICTURES") ?: return)
    val picture = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
    root.draw(android.graphics.Canvas(picture))
    java.io.File(folder, "$name-${context.resources.configuration.locales[0].language}.png").outputStream()
      .use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun `the juz' tab is on the quarter that was read, and stays usable`() {
    openLists()
    val info = quranInfo()
    val pager = activity.findViewById<ViewPager>(R.id.index_pager)
    val towardsJuz = if (pager.currentItem == 0) RIGHT else LEFT
    val suras = pager.currentItem
    listOf(true, false).forEach { isDual ->
      prefs.edit().putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, isDual).commit()
      ((1..604).shuffled().take(6) + listOf(604, 1)).forEach { page ->
        // straight back to it
        val wasOn = if (pager.currentItem == suras) null else focusedQuarter()
        val shown = read(page)
        val bounds = info.getPageBounds(shown)
        val last = info.getPageBounds(if (isDual) shown + 1 else shown)
        val quarters = (0 until 240).map(info::getQuarterByIndex)
        val first = quarters.indexOfLast { it <= SuraAyah(bounds[0], bounds[1]) }
        val named = quarters.indexOfFirst { it >= SuraAyah(bounds[0], bounds[1]) && it <= SuraAyah(bounds[2], bounds[3]) }
        val best = named.takeIf { it != -1 } ?: first
        val expected = wasOn?.takeIf { it in best..quarters.indexOfLast { it <= SuraAyah(last[2], last[3]) } } ?: best
        // and from the suras, the first time after reading
        if (pager.currentItem == suras) press(towardsJuz)
        assertWithMessage("page $page").that(focusedQuarter()).isEqualTo(expected)
        assertFocusShows()
      }
      press(UP)
      press(if (towardsJuz == RIGHT) LEFT else RIGHT)
      assertThat(pager.currentItem).isEqualTo(suras)
      press(DOWN)
    }
    // along the tabs, the focus stays on them
    read(200)
    press(UP)
    while (!focused().isInside(R.id.indicator)) press(UP)
    press(towardsJuz)
    assertThat(focused().isInside(R.id.indicator)).isTrue()
  }

  private fun focusedQuarter(): Int {
    val list = focused().parent as RecyclerView
    assertThat(list.adapter!!.itemCount).isEqualTo(270)
    val row = list.getChildAdapterPosition(focused())
    assertThat(row % 9).isNotEqualTo(0)
    return row / 9 * 8 + row % 9 - 1
  }

  /** Opens the reader over the lists and leaves it, and gives the first page that it showed. */
  private fun read(page: Int, action: (TvReaderActivity) -> Unit = {}): Int {
    controller!!.pause()
    val intent = Intent(context, TvReaderActivity::class.java).putExtra("page", page)
    val reader = Robolectric.buildActivity(TvReaderActivity::class.java, intent).setup()
    shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
    val shown = reader.get().currentPage
    action(reader.get())
    reader.pause()
    controller!!.resume()
    reader.stop().destroy()
    settle(600)
    return shown
  }

  private fun suraList(): RecyclerView = (activity as QuranActivity).supportFragmentManager.fragments
    .first { it is SuraListFragment }.requireView().findViewById(R.id.recycler_view)

  private fun focusedSura(): Int? {
    val number = (focused() as ViewGroup).descendants.firstOrNull { it.id == R.id.suraNumber } as? TextView
    return (1..114).firstOrNull { QuranUtils.getLocalizedNumber(it) == number?.text?.toString() }
  }

  private fun quranInfo() = QuranInfo(MadaniDataSource())

  @Test
  fun `right and left go through the lists, and an empty list leaves the remote on its tab`() {
    openLists()
    val pager = activity.findViewById<ViewPager>(R.id.index_pager)
    val towardsNext = if (pager.currentItem == 0) RIGHT else LEFT
    val start = pager.currentItem
    val step = if (towardsNext == RIGHT) 1 else -1
    repeat(3) {
      press(towardsNext)
      assertThat(pager.currentItem).isEqualTo(start + (it + 1) * step)
      assertFocusShows()
    }
    val tabs = activity.findViewById<ViewGroup>(R.id.indicator).getChildAt(0) as ViewGroup
    assertThat(focused()).isSameInstanceAs(tabs.getChildAt(pager.currentItem))
    press(DOWN)
    assertFocusShows()
  }

  @Test
  fun `up goes to the tab that's open, and moving along the tabs opens them`() {
    openLists()
    val pager = activity.findViewById<ViewPager>(R.id.index_pager)
    val tabs = activity.findViewById<ViewGroup>(R.id.indicator).getChildAt(0) as ViewGroup
    val step = if (pager.currentItem == 0) 1 else -1
    press(if (step == 1) RIGHT else LEFT)
    press(UP)
    val open = pager.currentItem
    assertThat(focused()).isSameInstanceAs(tabs.getChildAt(open))
    press(if (step == 1) RIGHT else LEFT)
    assertThat(pager.currentItem).isEqualTo(open + step)
    assertThat(focused()).isSameInstanceAs(tabs.getChildAt(open + step))
    press(if (step == 1) LEFT else RIGHT)
    assertThat(pager.currentItem).isEqualTo(open)
    press(DOWN)
    assertOnRowOf(R.id.recycler_view)
    assertFocusShows()
  }

  @Test
  fun `up from the list reaches the tabs and then every button at the top`() {
    openLists()
    press(UP)
    assertThat(focused().isInside(R.id.indicator)).isTrue()
    press(UP)
    val seen = mutableSetOf(focused())
    listOf(RIGHT, LEFT).forEach { key ->
      repeat(4) {
        press(key)
        if (focused().isInside(R.id.toolbar)) seen += focused()
      }
      press(UP)
    }
    val toolbar = activity.findViewById<ViewGroup>(R.id.toolbar)
    assertThat(seen).containsAtLeastElementsIn(toolbar.descendants.filter { it.isClickable && it.isShown }.toList())
  }

  @Test
  fun `the menu has nothing that needs a phone`() {
    openLists()
    val menu = activity.findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar).menu
    assertThat(menu.findItem(R.id.other_apps).isVisible).isFalse()
    assertThat(menu.findItem(R.id.notes_share_all).isVisible).isFalse()
    assertThat(menu.findItem(R.id.settings).isVisible).isTrue()
    assertThat(menu.findItem(R.id.jump).isVisible).isTrue()
  }

  @Test
  fun `every part of the jump dialog can be reached`() {
    openLists()
    (activity as QuranActivity).findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
      .menu.performIdentifierAction(R.id.jump, 0)
    settle(500)
    val dialog = root
    val wanted = listOf(R.id.page_number, R.id.sura_spinner, R.id.ayah_spinner, android.R.id.button1)
      .map { dialog.findViewById<View>(it) }
    val seen = mutableSetOf<View>()
    // the first press only takes the cursor to the end of the sura's name
    val forward = if (dialog.layoutDirection == View.LAYOUT_DIRECTION_RTL) LEFT else RIGHT
    listOf(UP, UP, UP, DOWN, forward, forward, forward, DOWN, DOWN).forEach {
      press(it)
      seen += focused()
    }
    assertThat(seen).containsAtLeastElementsIn(wanted)
  }

  @Test
  fun `the bookmarks tab opens the favorites, where each one opens and can be removed`() {
    val dao = openFavorites(SuraAyah(2, 255), SuraAyah(18, 10), SuraAyah(36, 1))
    val favorites = activity.getString(CoreR.string.default_collection)
    assertFocusShows()
    val texts = mutableListOf<String>()
    repeat(6) {
      texts += (focused() as? ViewGroup)?.descendants?.filterIsInstance<TextView>()?.joinToString { it.text }.orEmpty()
      press(DOWN)
      assertFocusShows()
    }
    assertThat(activity.title.toString() + (activity as BookmarkListActivity).supportActionBar?.title).contains(favorites)
    assertThat(texts.distinct()).hasSize(3)

    focused().performClick()
    assertThat(shadowOf(activity).nextStartedActivity.component?.className).endsWith(".PagerActivity")
    focused().performLongClick()
    settle(500)
    assertFocusShows(isSafe = false)
    // the bar with the bin comes instead of the toolbar
    val remove = root.findViewById<View>(R.id.cab_delete)
    repeat(4) { if (!remove.isFocused) press(UP) }
    val forward = if (remove.layoutDirection == View.LAYOUT_DIRECTION_RTL) LEFT else RIGHT
    repeat(4) { if (!remove.isFocused) press(forward) }
    assertThat(focused()).isSameInstanceAs(remove)
    remove.performClick()
    settle(500)
    // it can be undone for as long as the screen is open
    controller!!.pause().stop()
    waitUntil { runBlocking { dao.bookmarks() }.size == 2 }
  }

  private fun openFavorites(vararg verses: SuraAyah): BookmarksDao {
    val intent = BookmarkListActivity.savedAyahsIntent(context)
    val first = Robolectric.buildActivity(BookmarkListActivity::class.java, intent).setup()
    val dao = ReflectionHelpers.getField<BookmarksDao>(first.get().bookmarkListPresenter, "bookmarksDao")
    val id = runBlocking {
      // the database outlives the simulator that a test runs in
      dao.removeBookmarks(dao.bookmarks())
      val id = dao.tags().single { it.isDefault }.id
      verses.forEach { dao.setAyahBookmarkInCollection(it, id, true) }
      id
    }
    first.close()
    open(BookmarkListActivity::class.java, BookmarkListActivity.collectionIntent(context, id, null))
    waitUntil { (focused().parent as? View)?.id == R.id.recycler_view }
    return dao
  }

  // endregion

  // region Settings

  @Test
  fun `every setting can be reached, and those for phones are gone`() {
    open<QuranPreferenceActivity>()
    assertFocusShows()
    val titles = mutableListOf(focusedText())
    repeat(30) {
      press(DOWN)
      assertFocusShows()
      titles += focusedText()
    }
    val fragment = preferences()
    val wanted = fragment.preferenceScreen.all().filter { it !is PreferenceGroup && it.isShown }
    assertThat(titles.distinct()).containsExactlyElementsIn(wanted.map { it.title.toString() }).inOrder()
    listOf(
      Constants.PREF_LOCK_ORIENTATION, Constants.PREF_LANDSCAPE_ORIENTATION,
      Constants.PREF_USE_VOLUME_KEY_NAV, "key_prefs_advanced"
    ).forEach { key -> assertWithMessage(key).that(wanted.map { it.key }).doesNotContain(key) }
  }

  @Test
  fun `left and right change the text size, and it's saved`() {
    open<QuranPreferenceActivity>()
    goTo(R.string.prefs_translation_text_title)
    val larger = if (activity.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) LEFT else RIGHT
    press(larger, times = 3)
    assertThat(prefs.getInt(Constants.PREF_TRANSLATION_TEXT_SIZE, 0)).isEqualTo(23)
    press(if (larger == RIGHT) LEFT else RIGHT)
    assertThat(prefs.getInt(Constants.PREF_TRANSLATION_TEXT_SIZE, 0)).isEqualTo(22)
    assertThat(focusedText()).isEqualTo(activity.getString(R.string.prefs_translation_text_title))
  }

  @Test
  fun `the direction of the pages can be changed`() {
    open<QuranPreferenceActivity>()
    goTo(R.string.tv_left_is_next)
    assertThat(focused().let { it as ViewGroup }.descendants.filterIsInstance<CheckBox>().single().isChecked).isTrue()
    focused().performClick()
    settle(300)
    assertThat(prefs.getBoolean(TvDefaults.PREF_LEFT_IS_NEXT, true)).isFalse()
  }

  @Test
  fun `the remote can be seen in every part of the page colours`() {
    open<QuranPreferenceActivity>()
    goTo(PageThemeR.string.prefs_page_theme_title)
    focused().performClick()
    settle(500)
    activity.window.callback.onWindowFocusChanged(false)
    settle(500)
    assertThat(root).isNotSameInstanceAs(activity.window.decorView)
    val seen = listOf(DOWN, UP, RIGHT, RIGHT, RIGHT, LEFT, LEFT, LEFT, LEFT, LEFT, UP).map {
      press(it)
      assertFocusShows(isSafe = false)
      focusedText()
    }
    assertThat(seen.distinct().size).isAtLeast(4)
  }

  @Test
  fun `the reader that opens over a page gets no frame of its own`() {
    open<QuranActivity>()
    val reader = Robolectric.buildActivity(TvReaderActivity::class.java).setup()
    activity.window.callback.onWindowFocusChanged(false)
    shadowOf(android.os.Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
    assertThat(FocusFrame.of(reader.get().window.decorView as ViewGroup)).isNull()
    reader.close()
  }

  @Test
  fun `a choice in a dialog shows where the remote is`() {
    open<QuranPreferenceActivity>()
    goTo(R.string.prefs_download_amount_title)
    focused().performClick()
    settle(500)
    assertThat(ShadowDialog.getLatestDialog().isShowing).isTrue()
    press(DOWN)
    assertFocusShows(isSafe = false)
  }

  // endregion

  // region Other pages

  @Test
  fun `the reciters' pages can be used, in the app's own colours`() {
    open<AudioManagerActivity>()
    assertThat(activity.resources.configuration.isNightModeActive).isTrue()
    press(DOWN)
    val first = focusedText()
    press(DOWN)
    assertThat(focusedText()).isNotEqualTo(first)
    assertFocusShows()

    controller!!.close()
    open<SheikhAudioDownloadsActivity>("SheikhAudioDownloadsActivity.extra_qari_id" to 0)
    val seen = (1..20).map {
      press(DOWN)
      assertFocusShows()
      focusedText()
    }
    assertThat(seen).containsNoDuplicates()
  }

  @Test
  fun `the list of translations can be used, though it comes late`() {
    open<TranslationManagerActivity>()
    val list = activity.findViewById<RecyclerView>(R.id.translation_recycler)
    val rows = (1..12).map {
      TranslationItem(Translation(it, 5, 1, "Translation $it", "", "t$it.db", "", "", "en", "Someone $it"))
    }
    (list.adapter as TranslationsAdapter).setTranslations(listOf(TranslationHeader("Available")) + rows)
    list.adapter!!.notifyDataSetChanged()
    settle(100)
    assertOnRowOf(R.id.translation_recycler)
    assertThat(focusedText()).isEqualTo("Translation 1")
    press(DOWN, times = 11)
    assertThat(focusedText()).isEqualTo("Translation 12")
    assertFocusShows()
  }

  @Test
  fun `the results of a search get the focus`() {
    open<SearchActivity>("query" to "baqara", action = Intent.ACTION_SEARCH)
    settle(500)
    assertThat(focused().id).isEqualTo(R.id.results_list)
    assertFocusShows()
  }

  @Test
  fun `the search page starts in its text field`() {
    open<SearchActivity>()
    assertThat(focused()).isInstanceOf(android.widget.EditText::class.java)
    assertFocusShows()
  }

  @Test
  fun `help is about the remote, and the arrows scroll it`() {
    open<HelpActivity>()
    assertThat(activity.findViewById<TextView>(R.id.txtHelp).text.length).isGreaterThan(300)
    assertThat(activity.findViewById<View>(R.id.email_us).isShown).isFalse()
    val scroll = activity.findViewById<ScrollView>(R.id.scroll_view)
    assertThat(focused()).isSameInstanceAs(scroll)
    press(DOWN)
    assertThat(scroll.scrollY).isGreaterThan(0)
  }

  @Test
  fun `the credits can be read, and open nothing`() {
    open<AboutUsActivity>()
    press(DOWN, times = 5)
    assertFocusShows()
    val items = preferences().preferenceScreen.all()
    assertThat(items.mapNotNull { it.intent }).isEmpty()
    // what this app is based on, its licence and where its code is come first
    assertThat(items.take(3).map { it.summary }).containsExactly(
      context.getString(R.string.tv_about),
      context.getString(R.string.tv_source_url),
      context.getString(R.string.tv_privacy_url)
    ).inOrder()
  }

  @Test
  fun `right and left show the kinds of pages`() {
    open<PageSelectActivity>()
    val pager = activity.findViewById<ViewPager>(R.id.pager)
    val start = pager.currentItem
    press(RIGHT)
    assertThat(pager.currentItem).isNotEqualTo(start)
    assertFocusShows()
    // the button that would be pressed belongs to the page that's shown
    val onScreen = Rect().also(focused()::getGlobalVisibleRect)
    assertThat(onScreen.width()).isEqualTo(focused().width)
  }

  @Test
  fun `no text is too small for a TV`() {
    listOf(
      QuranActivity::class.java, QuranPreferenceActivity::class.java, AboutUsActivity::class.java, HelpActivity::class.java
    ).forEach { screen ->
      controller?.close()
      open(screen, Intent(context, screen))
      val density = activity.resources.displayMetrics.density
      root.descendants.filterIsInstance<TextView>().filter { it.isShown && it.text.isNotBlank() }.forEach {
        assertWithMessage("$screen: ${it.text}").that(it.textSize / density).isAtLeast(14f)
      }
    }
  }

  // endregion

  // region Helpers

  private inline fun <reified T : Activity> open(vararg extras: Pair<String, Any>, action: String? = null) =
    open(T::class.java, Intent(context, T::class.java).setAction(action).apply {
      extras.forEach { (name, value) -> if (value is Int) putExtra(name, value) else putExtra(name, value.toString()) }
    })

  private fun open(screen: Class<out Activity>, intent: Intent) {
    controller = Robolectric.buildActivity(screen, intent).setup()
    settle(500)
    // the lists are read by other threads
    repeat(10) {
      Thread.sleep(20)
      settle(100)
    }
    if (root.findFocus() == null) root.restoreDefaultFocus()
    settle(100)
  }

  /** The suras are read by another thread. */
  private fun openLists() {
    open<QuranActivity>()
    // the simulator has no old bookmarks, but says that every file exists, so the app says it can't read them
    waitUntil { ShadowDialog.getLatestDialog() != null }
    (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
    // the same message has buttons on the bookmarks tab, and right would go through those first
    val migrator = (activity as QuranActivity).legacyBookmarksMigrator
    @Suppress("UNCHECKED_CAST")
    (ReflectionHelpers.getField<Any>(migrator, "lastFailure") as MutableStateFlow<Any?>).value = null
    waitUntil { (focused().parent as? View)?.id == R.id.recycler_view }
  }

  private fun waitUntil(isReady: () -> Boolean) {
    repeat(100) {
      if (isReady()) return
      Thread.sleep(20)
      settle(50)
    }
    error("waited too long, on ${focused()}")
  }

  private fun press(key: Int, times: Int = 1) = repeat(times) {
    val isHandled = root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    if (!isHandled) moveFocus(key)
    root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    settle(600)
  }

  /** What Android does with an arrow that no view wanted. */
  private fun moveFocus(key: Int) {
    val direction = when (key) {
      UP -> View.FOCUS_UP
      DOWN -> View.FOCUS_DOWN
      LEFT -> View.FOCUS_LEFT
      else -> View.FOCUS_RIGHT
    }
    val from = focused()
    val next = from.focusSearch(direction)?.takeIf { it !== from } ?: return
    val rect = Rect()
    from.getFocusedRect(rect)
    root.offsetDescendantRectToMyCoords(from, rect)
    root.offsetRectIntoDescendantCoords(next, rect)
    next.requestFocus(direction, rect)
  }

  private fun settle(millis: Long) = repeat((millis / 50).toInt()) {
    shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
    compose.mainClock.advanceTimeBy(50)
    root.descendants.filter { it is ViewPager || it is ScrollView }.forEach(View::computeScroll)
    root.viewTreeObserver.dispatchOnPreDraw()
  }

  private fun focused(): View = checkNotNull(root.findFocus()) { "nothing has the focus" }

  private fun focusedText(): String {
    val view = focused()
    if (view.javaClass.simpleName != "AndroidComposeView") {
      return (view as? ViewGroup)?.descendants.orEmpty().plus(view).filterIsInstance<TextView>()
        .first { it.isShown && it.text.isNotBlank() && it.id != R.id.suraNumber }.text.toString()
    }
    val node = compose.onAllNodes(isFocused()).fetchSemanticsNodes().single()
    return node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString() + "#${node.id}"
  }

  /** There's a frame around what has the focus, all of it where no TV cuts it off. */
  private fun assertFocusShows(isSafe: Boolean = true) {
    root.viewTreeObserver.dispatchOnPreDraw()
    val frame = checkNotNull(FocusFrame.of(root)) { "no frame" }.bounds
    assertWithMessage("frame around ${focused()}").that(frame.isEmpty).isFalse()
    if (isSafe) assertWithMessage("safe area around $frame").that(SAFE_AREA.contains(frame)).isTrue()
  }

  private fun assertOnRowOf(list: Int) = assertThat((focused().parent as View).id).isEqualTo(list)

  private fun View.isInside(id: Int) = generateSequence(parent) { it.parent }.any { (it as? View)?.id == id }

  private fun goTo(title: Int) {
    repeat(30) {
      if (focusedText() == activity.getString(title)) return
      press(DOWN)
    }
    error("couldn't reach ${activity.getString(title)}")
  }

  private fun preferences() = (activity as androidx.fragment.app.FragmentActivity).supportFragmentManager
    .fragments.filterIsInstance<PreferenceFragmentCompat>().single()

  private fun PreferenceGroup.all(): List<Preference> =
    children.toList().flatMap { if (it is PreferenceGroup) listOf(it) + it.all() else listOf(it) }

  // endregion

  private companion object {
    const val UP = KeyEvent.KEYCODE_DPAD_UP
    const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
    const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
    const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
    val SAFE_AREA = Rect(96, 54, 1824, 1026)
  }
}
