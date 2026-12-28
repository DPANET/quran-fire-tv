package com.quran.labs.androidquran.tv

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.viewpager.widget.NonRestoringViewPager
import androidx.viewpager.widget.ViewPager
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.QuranReadingScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.isAt
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.startSuraAyah
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.QuranPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.di.component.activity.PagerActivityComponent
import com.quran.labs.androidquran.feature.reading.bridge.DownloadBridge
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.service.QuranDownloadService
import com.quran.labs.androidquran.service.util.ServiceIntentHelper
import com.quran.labs.androidquran.ui.ReadingHost
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.labs.androidquran.ui.helpers.QuranPage
import com.quran.labs.androidquran.ui.helpers.QuranPageAdapter
import com.quran.labs.androidquran.ui.translation.TranslationPlace
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.di.QuranReadingPageComponent
import com.quran.mobile.di.QuranReadingPageComponentProvider
import com.quran.mobile.feature.pagetheme.PageThemeConstants
import com.quran.page.common.factory.PageViewFactoryProvider
import com.quran.reading.common.ReadingEventPresenter
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@ContributesTo(QuranReadingScope::class)
interface TvReaderComponent {
  fun inject(activity: TvReaderActivity)
}

/**
 * The reader for a TV remote. It shows the same pages as the phone's reader and keeps the same
 * reading history, bookmarks and settings. Only the screen around the pages is different.
 */
class TvReaderActivity : AppCompatActivity(), ReadingHost, AyahSelectedListener,
  QuranReadingActivityComponentProvider, QuranReadingPageComponentProvider {

  @Inject lateinit var quranInfo: QuranInfo
  @Inject lateinit var quranSettings: QuranSettings
  @Inject lateinit var quranScreenInfo: QuranScreenInfo
  @Inject lateinit var quranDisplayData: QuranDisplayData
  @Inject lateinit var quranFileUtils: QuranFileUtils
  @Inject lateinit var readingEventPresenter: ReadingEventPresenter
  @Inject lateinit var recentPagePresenter: RecentPagePresenter
  @Inject lateinit var readingBookmarkTracker: ReadingBookmarkTracker
  @Inject lateinit var pageViewFactoryProvider: PageViewFactoryProvider
  @Inject lateinit var downloadBridge: DownloadBridge

  override val pagerActivityComponent: PagerActivityComponent by lazy {
    (application as QuranApplication).applicationComponent
      .activityComponentFactory()
      .generate(this)
      .pagerActivityComponentFactory()
      .generate(this)
  }

  private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(this) }
  private lateinit var root: FrameLayout
  private lateinit var viewPager: ViewPager
  private lateinit var pagerAdapter: QuranPageAdapter
  private var isDualPages = false

  private val pages = MutableStateFlow<Int?>(null)
  private var page by mutableIntStateOf(1)
  private var bookmark by mutableStateOf<ReadingBookmark?>(null)
  private var isLeftNext by mutableStateOf(true)
  private var isNight by mutableStateOf(true)
  private var message by mutableStateOf<String?>(null)

  internal var panel by mutableStateOf<ReaderPanel>(ReaderPanel.None)
    private set
  internal val currentPage: Int get() = page

  /**
   * The verse the remote is on. The pages show it as a jump that doesn't expire, because every kind
   * of page both highlights a jump and scrolls to it. They don't scroll to a selection.
   */
  internal var selectedVerse: SuraAyah? = null
    private set

  private var hidePanelJob: Job? = null
  private var screenOffJob: Job? = null
  private var messageJob: Job? = null
  private var expireJumpJob: Job? = null

  /** The sura last jumped to. Two can start on one screen, so the page alone doesn't tell. */
  private var jumpedToSura: Int? = null

  /** Keys whose press was used here, so that their release doesn't click whatever got the focus. */
  private val usedKeys = mutableSetOf<Int>()

  override fun onCreate(savedInstanceState: Bundle?) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    super.onCreate(savedInstanceState)
    (pagerActivityComponent as TvReaderComponent).inject(this)

    isDualPages = QuranUtils.isDualPages(this, quranScreenInfo, false)
    isLeftNext = prefs.getBoolean(TvDefaults.PREF_LEFT_IS_NEXT, true)
    isNight = quranSettings.isNightMode
    recentPagePresenter.restoreSessionId(savedInstanceState?.getString(STATE_SESSION))

    setUpViews()
    onBackPressedDispatcher.addCallback(this) { onBack() }

    if (savedInstanceState == null) {
      openFrom(intent)
      showGuideOnce()
    } else {
      showPage(savedInstanceState.getInt(STATE_PAGE, 1), animate = false)
      savedInstanceState.getIntArray(STATE_VERSE)?.let { (sura, ayah) -> select(SuraAyah(sura, ayah)) }
    }

    lifecycleScope.launch {
      readingBookmarkTracker.bookmarks.collect { all ->
        bookmark = all.all.firstOrNull { it.slot == BOOKMARK_SLOT }
      }
    }
    downloadBridge.subscribeToDownloads { refreshPages() }
    lifecycleScope.launch { downloadVersePositionsIfNeeded() }
  }

  private fun setUpViews() {
    root = FrameLayout(this)
    viewPager = NonRestoringViewPager(this, null).apply {
      id = R.id.quran_pager
      // the remote is handled in dispatchKeyEvent, and the pages have nothing to focus
      descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
      isFocusable = false
      setIsDualPagesInLandscape(isDualPages)
    }
    pagerAdapter = QuranPageAdapter(
      supportFragmentManager,
      isDualPages,
      false,
      quranInfo,
      false,
      pageViewFactoryProvider.providePageViewFactory(quranSettings.pageType)
    )
    viewPager.adapter = pagerAdapter
    viewPager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
      override fun onPageSelected(position: Int) = onPageShown(position)
    })

    val verticalMargin = resources.getDimensionPixelSize(R.dimen.tv_safe_vertical)
    val horizontalMargin = resources.getDimensionPixelSize(R.dimen.tv_safe_horizontal)
    root.addView(viewPager, FrameLayout.LayoutParams(MATCH, MATCH).apply {
      setMargins(horizontalMargin, verticalMargin, horizontalMargin, verticalMargin)
    })
    root.addView(ComposeView(this).apply {
      setContent {
        ReaderPanels(
          panel = panel,
          title = quranDisplayData.getSuraNameFromPage(this@TvReaderActivity, page, true),
          subtitle = quranDisplayData.getPageSubtitle(this@TvReaderActivity, page),
          message = message,
          buttons = if (panel is ReaderPanel.VerseMenu) verseButtons() else controlButtons()
        )
      }
    }, FrameLayout.LayoutParams(MATCH, MATCH))
    setContentView(root)
    updateBackground()

    WindowInsetsControllerCompat(window, root).apply {
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  // region Opening a page

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    openFrom(intent)
  }

  private fun openFrom(intent: Intent) {
    val sura = intent.getIntExtra(EXTRA_SURA, -1)
    val ayah = intent.getIntExtra(EXTRA_AYAH, -1)
    if (sura > 0 && ayah > 0) {
      showPage(quranInfo.getPageFromSuraAyah(sura, ayah), animate = false)
      highlightBriefly(SuraAyah(sura, ayah))
    } else {
      showPage(intent.getIntExtra(EXTRA_PAGE, Constants.PAGES_FIRST), animate = false)
    }
  }

  private fun showPage(page: Int, animate: Boolean) {
    val valid = if (quranInfo.isValidPage(page)) page else Constants.PAGES_FIRST
    val position = quranInfo.getPositionFromPage(valid, isDualPages)
    viewPager.setCurrentItem(position, animate)
    onPageShown(position)
  }

  private fun onPageShown(position: Int) {
    val shown = quranInfo.getPageFromPosition(position, isDualPages)
    if (shown != page) jumpedToSura = null
    page = shown
    pages.value = page
  }

  private fun refreshPages() {
    for (position in viewPager.currentItem - 1..viewPager.currentItem + 1) {
      if (position in 0 until pagerAdapter.count) {
        (pagerAdapter.getFragmentIfExists(position) as? QuranPage)?.updateView()
      }
    }
  }
  // endregion

  // region Remote

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    onUserActivity()
    if (event.action == KeyEvent.ACTION_UP && usedKeys.remove(event.keyCode)) return true
    if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)

    val action = readerActionFor(
      event.keyCode,
      ReaderKeyState(
        isPanelOpen = panel !is ReaderPanel.None,
        hasSelection = selectedVerse != null,
        isLeftNext = isLeftNext
      )
    )
    if (action == null) {
      // holding Select to open a panel must not then click its first button
      return event.keyCode in usedKeys || super.dispatchKeyEvent(event)
    }
    val isHeld = event.repeatCount > 0
    usedKeys += event.keyCode
    if (!isHeld || action in REPEATABLE) perform(action, isHeld)
    return true
  }

  private fun perform(action: ReaderAction, isHeld: Boolean) {
    message = null
    when (action) {
      ReaderAction.NEXT_PAGE -> turnPage(1, isHeld)
      ReaderAction.PREVIOUS_PAGE -> turnPage(-1, isHeld)
      ReaderAction.NEXT_VERSE -> moveVerse(1)
      ReaderAction.PREVIOUS_VERSE -> moveVerse(-1)
      ReaderAction.NEXT_SURA -> moveSura(1)
      ReaderAction.PREVIOUS_SURA -> moveSura(-1)
      ReaderAction.SHOW_CONTROLS -> openPanel(ReaderPanel.Controls)
      ReaderAction.SHOW_VERSE_MENU -> selectedVerse?.let {
        val title = quranDisplayData.getSuraAyahString(this, it.sura, it.ayah)
        openPanel(ReaderPanel.VerseMenu(title))
      }
      ReaderAction.CLOSE_PANEL -> closePanel()
      ReaderAction.IGNORE -> Unit
    }
  }

  private fun onBack() {
    when {
      panel !is ReaderPanel.None -> closePanel()
      selectedVerse != null -> clearSelection()
      else -> finish()
    }
  }

  private val pagesPerScreen: Int get() = if (isDualPages) 2 else 1

  private fun turnPage(direction: Int, isHeld: Boolean) {
    val next = page + direction * pagesPerScreen
    if (!quranInfo.isValidPage(next)) return
    showPage(next, animate = !isHeld)
    if (selectedVerse != null) select(firstVerseShown())
  }

  private fun moveVerse(direction: Int) {
    val current = selectedVerse
    if (current == null) {
      select(if (direction > 0) firstVerseShown() else lastVerseShown())
      return
    }
    // the verse order, across suras, is the phone app's own
    readingEventPresenter.onAyahSelection(AyahSelection.Ayah(current))
    if (direction > 0) {
      readingEventPresenter.selectNextAyah()
    } else {
      readingEventPresenter.selectPreviousAyah()
    }
    select(readingEventPresenter.currentAyahSelection().startSuraAyah() ?: current)
  }

  private fun moveSura(direction: Int) {
    val current = selectedVerse?.sura ?: jumpedToSura ?: firstVerseShown().sura
    val target = current + direction
    if (target !in 1..Constants.SURAS_COUNT) return
    if (selectedVerse != null) {
      select(SuraAyah(target, 1))
    } else {
      showPage(quranInfo.getPageNumberForSura(target), animate = false)
      highlightBriefly(SuraAyah(target, 1))
      jumpedToSura = target
    }
  }

  private fun firstVerseShown(): SuraAyah {
    val bounds = quranInfo.getPageBounds(page)
    return SuraAyah(bounds[0], bounds[1])
  }

  private fun lastVerseShown(): SuraAyah {
    val otherPage = page + pagesPerScreen - 1
    val bounds = quranInfo.getPageBounds(if (quranInfo.isValidPage(otherPage)) otherPage else page)
    return SuraAyah(bounds[2], bounds[3])
  }

  private fun select(verse: SuraAyah) {
    expireJumpJob?.cancel()
    selectedVerse = verse
    val versePage = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    if (quranInfo.getPositionFromPage(versePage, isDualPages) != viewPager.currentItem) {
      showPage(versePage, animate = true)
    }
    readingEventPresenter.onJump(verse)
  }

  private fun clearSelection() {
    selectedVerse = null
    readingEventPresenter.clearJump()
  }

  /** Points out where a sura or a search result starts, without selecting it. */
  private fun highlightBriefly(verse: SuraAyah) {
    selectedVerse = null
    readingEventPresenter.onJump(verse)
    expireJumpJob?.cancel()
    expireJumpJob = lifecycleScope.launch { readingEventPresenter.expireJumps() }
  }
  // endregion

  // region Panels

  private fun openPanel(panel: ReaderPanel) {
    this.panel = panel
    restartHideTimer()
  }

  private fun closePanel() {
    panel = ReaderPanel.None
    hidePanelJob?.cancel()
  }

  private fun restartHideTimer() {
    hidePanelJob?.cancel()
    // the verse menu stays until it's closed, and so does everything while a screen reader is on
    if (panel !is ReaderPanel.Controls || isScreenReaderOn()) return
    hidePanelJob = lifecycleScope.launch {
      delay(HIDE_CONTROLS_MS)
      closePanel()
    }
  }

  private fun isScreenReaderOn(): Boolean =
    getSystemService<AccessibilityManager>()
      ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
      ?.isNotEmpty() == true

  private fun pageTarget() =
    ReadingBookmarkTarget.Page(page, (page + 1).takeIf { isDualPages && quranInfo.isValidPage(it) })

  private fun controlButtons(): List<PanelButton> {
    val isBookmarked = bookmark?.isAt(pageTarget()) == true
    return listOf(
      PanelButton("button_suras", getString(R.string.tv_sura_list)) { finish() },
      PanelButton(
        "button_bookmark",
        getString(if (isBookmarked) R.string.tv_remove_page_bookmark else R.string.tv_add_page_bookmark)
      ) {
        val target = pageTarget()
        lifecycleScope.launch {
          if (isBookmarked) {
            readingBookmarkTracker.clear(BOOKMARK_SLOT)
          } else {
            readingBookmarkTracker.place(BOOKMARK_SLOT, target)
          }
        }
      },
      PanelButton(
        "button_view",
        getString(if (isDualPages) R.string.tv_view_one_page else R.string.tv_view_two_pages)
      ) {
        prefs.edit(commit = true) { putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, !isDualPages) }
        // the size of the page images is fixed for as long as the screen exists
        recreate()
      },
      PanelButton(
        "button_page_color",
        getString(if (isNight) R.string.tv_page_light else R.string.tv_page_dark)
      ) {
        isNight = !isNight
        quranSettings.pageAppearance =
          if (isNight) PageThemeConstants.PAGE_APPEARANCE_DARK else PageThemeConstants.PAGE_APPEARANCE_LIGHT
        updateBackground()
        refreshPages()
      },
      PanelButton(
        "button_direction",
        getString(if (isLeftNext) R.string.tv_left_is_next else R.string.tv_left_is_previous)
      ) {
        isLeftNext = !isLeftNext
        prefs.edit { putBoolean(TvDefaults.PREF_LEFT_IS_NEXT, isLeftNext) }
      },
      PanelButton("button_settings", getString(R.string.menu_settings)) {
        startActivity(Intent(this, QuranPreferenceActivity::class.java))
      }
    )
  }

  private fun verseButtons(): List<PanelButton> = listOf(
    PanelButton("button_bookmark_verse", getString(R.string.tv_add_verse_bookmark)) {
      selectedVerse?.let { verse ->
        lifecycleScope.launch {
          readingBookmarkTracker.place(BOOKMARK_SLOT, ReadingBookmarkTarget.Ayah(verse))
        }
      }
      closePanel()
    },
    PanelButton("button_close", getString(R.string.tv_close)) { closePanel() }
  )

  private fun updateBackground() = root.setBackgroundColor(quranSettings.pageThemeBackgroundColor)

  private fun showMessage(text: String) {
    message = text
    messageJob?.cancel()
    messageJob = lifecycleScope.launch {
      delay(MESSAGE_MS)
      message = null
    }
  }

  private fun showGuideOnce() {
    if (prefs.getBoolean(PREF_GUIDE_SHOWN, false)) return
    prefs.edit { putBoolean(PREF_GUIDE_SHOWN, true) }
    showMessage(getString(R.string.tv_reader_guide))
  }
  // endregion

  /** Without this file the pages show, but there's no telling where on them each verse is. */
  private suspend fun downloadVersePositionsIfNeeded() {
    // line by line pages come with their own verse positions
    if (pageViewFactoryProvider.providePageViewFactory(quranSettings.pageType) != null) return
    val url = withContext(Dispatchers.IO) {
      when {
        quranFileUtils.haveAyaPositionFile() -> null
        isDualPages -> quranFileUtils.getAyaPositionFileUrl(quranScreenInfo.tabletWidthParam)
        else -> quranFileUtils.ayaPositionFileUrl
      }
    } ?: return
    val intent = ServiceIntentHelper.getDownloadIntent(
      this,
      url,
      quranFileUtils.quranAyahDatabaseDirectory.absolutePath,
      getString(R.string.highlighting_database),
      POSITIONS_DOWNLOAD_KEY,
      QuranDownloadService.DOWNLOAD_TYPE_ARABIC_SEARCH_DB
    )
    startService(intent)
    showMessage(getString(R.string.tv_getting_verse_data))
  }

  // region Lifecycle

  private fun onUserActivity() {
    restartHideTimer()
    root.keepScreenOn = true
    screenOffJob?.cancel()
    // after this the TV's own screensaver takes over, so a still page doesn't mark the screen
    screenOffJob = lifecycleScope.launch {
      delay(KEEP_SCREEN_ON_MS)
      root.keepScreenOn = false
    }
  }

  override fun onResume() {
    super.onResume()
    isNight = quranSettings.isNightMode
    updateBackground()
    refreshPages()
    recentPagePresenter.bind(pages.filterNotNull())
    onUserActivity()
    // the settings screen has the same choice of one or two pages
    if (isDualPages != QuranUtils.isDualPages(this, quranScreenInfo, false)) recreate()
  }

  override fun onPause() {
    recentPagePresenter.unbind()
    super.onPause()
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putInt(STATE_PAGE, page)
    selectedVerse?.let { outState.putIntArray(STATE_VERSE, intArrayOf(it.sura, it.ayah)) }
    outState.putString(STATE_SESSION, recentPagePresenter.sessionId)
    super.onSaveInstanceState(outState)
  }

  override fun onDestroy() {
    downloadBridge.unsubscribe()
    super.onDestroy()
  }
  // endregion

  // region What the pages ask of their screen

  override fun toggleActionBar() {
    if (panel is ReaderPanel.None) openPanel(ReaderPanel.Controls) else closePanel()
  }

  override fun takeTranslationPlace(page: Int): TranslationPlace? = null

  override fun provideQuranReadingActivityComponent(): QuranReadingActivityComponent =
    pagerActivityComponent

  override fun provideQuranReadingPageComponent(vararg pages: Int): QuranReadingPageComponent =
    pagerActivityComponent.quranPageComponentFactory().generate(pages)
  // endregion

  companion object {
    // the names that the shared code uses when it opens the reader
    const val EXTRA_PAGE = "page"
    const val EXTRA_SURA = "highlightSura"
    const val EXTRA_AYAH = "highlightAyah"

    internal const val HIDE_CONTROLS_MS = 5_000L
    internal const val KEEP_SCREEN_ON_MS = 10 * 60_000L
    private const val MESSAGE_MS = 8_000L
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

    private const val STATE_PAGE = "page"
    private const val STATE_VERSE = "verse"
    private const val STATE_SESSION = "session"
    private const val PREF_GUIDE_SHOWN = "tvGuideShown"
    private const val POSITIONS_DOWNLOAD_KEY = "TV_VERSE_POSITIONS"
    private val BOOKMARK_SLOT = ReadingBookmarkType.TEAL

    private val REPEATABLE = setOf(
      ReaderAction.NEXT_PAGE, ReaderAction.PREVIOUS_PAGE,
      ReaderAction.NEXT_VERSE, ReaderAction.PREVIOUS_VERSE
    )
  }
}
