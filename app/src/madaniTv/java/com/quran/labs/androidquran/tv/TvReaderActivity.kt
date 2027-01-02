package com.quran.labs.androidquran.tv

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import androidx.core.content.getSystemService
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.NonRestoringViewPager
import androidx.viewpager.widget.ViewPager
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.dao.BookmarksDao
import com.quran.data.di.QuranReadingScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.VerseRange
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.isAt
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.startSuraAyah
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.QuranPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.data.QuranDataProvider
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.di.component.activity.PagerActivityComponent
import com.quran.labs.androidquran.feature.reading.bridge.DownloadBridge
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.presenter.translation.InlineTranslationPresenterFactory
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.service.QuranDownloadService
import com.quran.labs.androidquran.service.util.ServiceIntentHelper
import com.quran.labs.androidquran.ui.ReadingHost
import com.quran.labs.androidquran.ui.TranslationManagerActivity
import com.quran.labs.androidquran.ui.fragment.TabletFragment
import com.quran.labs.androidquran.ui.fragment.TranslationFragment
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.labs.androidquran.ui.helpers.QuranDisplayHelper
import com.quran.labs.androidquran.ui.helpers.QuranPage
import com.quran.labs.androidquran.ui.helpers.QuranPageAdapter
import com.quran.labs.androidquran.ui.translation.TranslationPlace
import com.quran.labs.androidquran.ui.translation.TranslationAdapter
import com.quran.labs.androidquran.ui.util.TypefaceManager
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.labs.androidquran.view.HighlightingImageView
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.di.QuranReadingPageComponent
import com.quran.mobile.di.QuranReadingPageComponentProvider
import com.quran.mobile.feature.audiobar.R as AudioBarR
import com.quran.mobile.feature.translation.inline.InlineTranslationState
import com.quran.mobile.linebyline.data.model.PageModel
import com.quran.page.common.factory.PageViewFactoryProvider
import com.quran.reading.common.ReadingEventPresenter
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
  @Inject lateinit var bookmarksDao: BookmarksDao
  @Inject lateinit var pageViewFactoryProvider: PageViewFactoryProvider
  @Inject lateinit var downloadBridge: DownloadBridge
  @Inject lateinit var translationListPresenter: TranslationListPresenter
  @Inject lateinit var tafsirPresenterFactory: InlineTranslationPresenterFactory
  @Inject lateinit var pageModel: PageModel
  @Inject lateinit var qariUtil: QariUtil
  @Inject lateinit var qariManager: CurrentQariManager
  @Inject lateinit var player: TvPlayer
  @Inject lateinit var arabicText: UthmaniAyahTextSource
  @Inject lateinit var translationLoader: TranslationVerseLoader
  @Inject lateinit var ayahPictures: AyahPictures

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
  private var pageView = PageView.TWO_PAGES
  private val isDualPages: Boolean get() = pageView == PageView.TWO_PAGES
  private var isLineByLine = false
  private val isLightSheet: Boolean get() = !look.isDark && quranSettings.isLightPage && !isTranslation

  private var isListAskedFor = false

  private val pages = MutableStateFlow<Int?>(null)
  private var page by mutableIntStateOf(1)
  private var bookmarks by mutableStateOf<ReadingBookmarks?>(null)

  /** What the list of bookmarks is about, which it still shows while it goes away. */
  private var listTarget: ReadingBookmarkTarget? = null
  private var favorites by mutableStateOf<Set<SuraAyah>?>(null)
  private var favoritesId: String? = null
  private var isLeftNext = true
  private var look by mutableStateOf(PageLook.LIGHT)
  private var message by mutableStateOf<String?>(null)
  private var reciter by mutableStateOf("")
  private var reciterId by mutableIntStateOf(-1)
  private var reciters by mutableStateOf<List<QariItem>>(emptyList())
  private var playerState by mutableStateOf<PlayerState>(PlayerState.Stopped)
  private var firstFocus by mutableStateOf(TAG_SURAS)

  /** The button of the bars that was pressed last, which they open on again. */
  private var lastButton: String? = null

  /** The same for the menu of a verse. */
  private var lastVerseButton: String? = null
  private var tafsir by mutableStateOf<InlineTranslationState?>(null)

  /** Whether the verses show with their translation or tafsir, and not as pages. */
  internal var isTranslation by mutableStateOf(false)
    private set
  private var hasTranslations: Boolean? = null

  /** Someone asked for a translation when there was none, and went to download one. */
  private var isWaitingForTranslation = false

  /** The same, for the tafsir of the selected verse. */
  private var isWaitingForTafsir = false

  /** The same, for the translation in the listening view. */
  private var isWaitingForListeningTranslation = false

  internal lateinit var listening: TvListening
    private set
  private var listeningVerse by mutableStateOf<ListeningVerse?>(null)
  private var isListeningTranslated by mutableStateOf(false)

  internal lateinit var memorize: TvMemorize
    private set
  internal var memorizeShown by mutableStateOf<MemorizeShown?>(null)
    private set

  /** Goes up with each finished download, which can be the text of the verses. */
  private val downloads = MutableStateFlow(0)
  private val verseFont by lazy { FontFamily(TypefaceManager.getUthmaniTypeface(this)) }

  private val tafsirVerse = MutableStateFlow<VerseRange?>(null)
  private val tafsirScrolls =
    MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

  internal var panel by mutableStateOf<ReaderPanel>(ReaderPanel.None)
    private set
  internal val currentPage: Int get() = page

  /**
   * The verse the remote is on. The pages show it as a jump that doesn't expire, because every kind
   * of page both highlights a jump and scrolls to it. They don't scroll to a selection.
   */
  internal var selectedVerse: SuraAyah? = null
    private set

  /** The lines of the selected verse on its page. Null until they're known. */
  private var selectedLines: IntRange? = null
  private val longVerse = LongVerse()

  /** The verse that the remote or the reciter is on, with its lines on a page that's one picture. */
  private var verseRows: Pair<SuraAyah, List<VerseRow>>? = null
  private var verseRowsJob: Job? = null
  private var lastScroll = 0L

  private var selectedLinesJob: Job? = null
  private var hidePanelJob: Job? = null
  private var screenOffJob: Job? = null
  private var messageJob: Job? = null
  private var expireJumpJob: Job? = null

  /** The sura last jumped to. Two can start on one screen, so the page alone doesn't tell. */
  private var jumpedToSura: Int? = null

  /** The verse that each of the two pages was left at. */
  private val versesLeft = mutableMapOf<Int, SuraAyah>()

  /** Keys whose press was used here, so that their release doesn't click whatever got the focus. */
  private val usedKeys = mutableSetOf<Int>()

  override fun attachBaseContext(newBase: Context) {
    super.attachBaseContext(newBase)
    pageView = PageView.from(PreferenceManager.getDefaultSharedPreferences(newBase))
    if (pageView == PageView.WHOLE_PAGE) {
      // the shared pages show all of their lines when they're upright, and scroll when they aren't
      applyOverrideConfiguration(Configuration().apply { orientation = Configuration.ORIENTATION_PORTRAIT })
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    super.onCreate(savedInstanceState)
    (pagerActivityComponent as TvReaderComponent).inject(this)

    isLeftNext = prefs.getBoolean(TvDefaults.PREF_LEFT_IS_NEXT, true)
    look = PageLook.from(quranSettings.isNightMode)
    recentPagePresenter.restoreSessionId(savedInstanceState?.getString(STATE_SESSION))
    lastButton = savedInstanceState?.getString(STATE_LAST_BUTTON)
    lastVerseButton = savedInstanceState?.getString(STATE_LAST_VERSE_BUTTON)
    val lastMemorizeButton = savedInstanceState?.getString(STATE_LAST_MEMORIZE_BUTTON)

    isListeningTranslated = prefs.getBoolean(PREF_LISTENING_TRANSLATION, false)
    listening = TvListening(lifecycleScope, player, { isDualPages }, ::isScreenReaderOn, ::onListeningChange)
    memorize = TvMemorize(
      lifecycleScope, player, prefs, quranInfo, ::isScreenReaderOn,
      onEdge = { isFirst -> showMessage(getString(if (isFirst) R.string.tv_first_ayah else R.string.tv_last_ayah)) },
      onOpenChange = ::onMemorizeChange
    )
    memorize.lastButton = lastMemorizeButton

    setUpViews()
    onBackPressedDispatcher.addCallback(this) { onBack() }

    if (savedInstanceState == null) {
      openFrom(intent)
      showGuideOnce()
    } else {
      showTranslation(savedInstanceState.getBoolean(STATE_TRANSLATION))
      isWaitingForTranslation = savedInstanceState.getBoolean(STATE_WAITING_FOR_TRANSLATION)
      isWaitingForTafsir = savedInstanceState.getBoolean(STATE_WAITING_FOR_TAFSIR)
      isWaitingForListeningTranslation = savedInstanceState.getBoolean(STATE_WAITING_FOR_LISTENING)
      showPage(savedInstanceState.getInt(STATE_PAGE, 1), animate = false)
      savedInstanceState.getIntArray(STATE_VERSE)?.let { (sura, ayah) -> select(SuraAyah(sura, ayah)) }
      if (savedInstanceState.getBoolean(STATE_LISTENING)) listening.open()
      savedInstanceState.getIntArray(STATE_MEMORIZE)?.let { (sura, ayah, began) -> memorize.reopen(SuraAyah(sura, ayah), SuraAyah(sura, began)) }
    }

    watchBookmarks()
    downloadBridge.subscribeToDownloads {
      refreshPages()
      reloadTranslations()
      downloads.value++
    }
    watchTranslations()
    startPlayer()
    startListening()
    startMemorizing()
    lifecycleScope.launch { downloadVersePositionsIfNeeded() }
  }

  private fun setUpViews() {
    root = FrameLayout(this)
    viewPager = NonRestoringViewPager(this, null).apply {
      id = R.id.quran_pager
      // the remote is handled in dispatchKeyEvent, and the pages have nothing to focus
      descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
      isFocusable = false
      // it would return to the same position, which is another page after a change of view
      setIsDualPagesInLandscape(true)
    }
    val pageViewFactory = pageViewFactoryProvider.providePageViewFactory(quranSettings.pageType)
    isLineByLine = pageViewFactory != null
    pagerAdapter = QuranPageAdapter(
      supportFragmentManager,
      isDualPages,
      false,
      quranInfo,
      false,
      pageViewFactory
    )
    viewPager.adapter = pagerAdapter
    viewPager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
      override fun onPageSelected(position: Int) = onPageShown(position)
    })

    viewPager.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
      override fun onChildViewAdded(parent: View, child: View) {
        child.foreground = DarkPageLine(isDualPages && child.lists().isEmpty()) { look.isDark }
        if (isDualPages) child.lists().forEach { it.addItemDecoration(PageMark({ look.isDark }) { verse -> isInUse(verse) }) }
      }

      override fun onChildViewRemoved(parent: View, child: View) = Unit
    })
    // pages set their own paper each time that they are updated
    viewPager.viewTreeObserver.addOnPreDrawListener {
      if (isLightSheet) LightSheet.showThrough(viewPager)
      true
    }

    // the pager fills the screen, so that pages slide in from its edge and not out of nowhere
    viewPager.clipToPadding = false
    root.addView(viewPager, FrameLayout.LayoutParams(MATCH, MATCH))
    root.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
      fitPages(right - left, bottom - top)
    }
    lifecycleScope.launch {
      tafsirPresenterFactory.create(tafsirVerse).states().collect { tafsir = it }
    }
    root.addView(ComposeView(this).apply {
      setContent {
        if (pageView == PageView.WHOLE_PAGE && !isTranslation && panel !is ReaderPanel.Tafsir) {
          WholePageNames(
            quranDisplayData.getSuraNameFromPage(this@TvReaderActivity, page, true),
            quranDisplayData.getJuzDisplayStringForPage(this@TvReaderActivity, page) +
              QuranDisplayHelper.displayRub3(this@TvReaderActivity, quranInfo, page),
            QuranUtils.getLocalizedNumber(page),
            look
          )
        }
        ReaderPanels(
          panel = panel,
          title = quranDisplayData.getSuraNameFromPage(this@TvReaderActivity, page, true),
          subtitle = quranDisplayData.getPageSubtitle(this@TvReaderActivity, page),
          message = message,
          controls = controlButtons(),
          verseButtons = verseButtons(),
          player = playerState,
          reciter = reciter,
          reciters = reciters,
          reciterId = reciterId,
          tafsir = tafsir,
          tafsirScrolls = tafsirScrolls,
          actions = playerActions,
          bookmarks = bookmarkChoices(),
          onChooseBookmark = ::chooseBookmark,
          pageView = pageView,
          onChooseView = ::chooseView,
          firstFocus = firstFocus
        )
        ListeningView(
          listening = listening,
          verse = listeningVerse,
          verseFont = verseFont,
          texts = listeningTexts(),
          buttons = listeningButtons(),
          timerOptions = TimerChoice.entries.map { TimerOption(it, timerName(it)) },
          player = playerState,
          message = message
        )
        val verse = memorizeShown?.verse?.verse ?: memorize.shown
        MemorizeView(
          memorize = memorize,
          shown = memorizeShown,
          verseFont = verseFont,
          title = verse?.let { verseTitle(it, hasPrefix = false) }.orEmpty(),
          range = memorize.rangeHeard?.let { getString(nameOf(it)) },
          subtitle = memorizeState(),
          buttons = memorizeButtons(),
          options = memorizeOptions(),
          player = playerState,
          message = message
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

  private fun fitPages(width: Int, height: Int) {
    if (width == 0 || height == 0) return
    val fit = pageFit(
      pageView,
      isTranslation,
      screenWidth = width,
      safeHorizontal = resources.getDimensionPixelSize(R.dimen.tv_safe_horizontal),
      safeVertical = resources.getDimensionPixelSize(R.dimen.tv_safe_vertical)
    ).let {
      // with two pages, the tafsir covers the one that the verse isn't on
      if (isDualPages || panel !is ReaderPanel.Tafsir) return@let it
      it.besidePanel(
        resources.getDimensionPixelSize(R.dimen.tv_tafsir_width),
        resources.getDimensionPixelSize(R.dimen.tv_tafsir_margin)
      )
    }
    if (viewPager.paddingLeft == fit.horizontal && viewPager.paddingRight == fit.right &&
      viewPager.paddingTop == fit.vertical
    ) return
    // posted, since asking for a layout during one is ignored
    viewPager.post {
      viewPager.setPadding(fit.horizontal, fit.vertical, fit.right, fit.vertical)
      // the next page waits just outside the screen
      viewPager.pageMargin = fit.horizontal
    }
  }

  // region Opening a page

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    openFrom(intent)
  }

  private fun openFrom(intent: Intent) {
    showTranslation(intent.getBooleanExtra(EXTRA_JUMP_TO_TRANSLATION, isTranslation))
    val sura = intent.getIntExtra(EXTRA_SURA, -1)
    val ayah = intent.getIntExtra(EXTRA_AYAH, -1)
    if (sura > 0 && ayah > 0) {
      showPage(quranInfo.getPageFromSuraAyah(sura, ayah), animate = false)
      highlightBriefly(SuraAyah(sura, ayah))
    } else if (!intent.hasExtra(EXTRA_PAGE) && player.isActive) {
      // from the TV's own card of what's playing, which can't say where the recitation is
      clearSelection()
      player.currentVerse?.let { showPage(pageOf(it), animate = false) }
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
    if (shown != page) {
      jumpedToSura = null
      versesLeft.clear()
    }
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

  // region Translation and tafsir

  private fun showTranslation(show: Boolean) {
    if (show == isTranslation) return
    isTranslation = show
    val current = page
    if (show) pagerAdapter.setTranslationMode() else pagerAdapter.setQuranMode()
    fitPages(root.width, root.height)
    updateBackground()
    showPage(current, animate = false)
    longVerse.reset()
    if (show) lifecycleScope.launch { downloadVerseTextIfNeeded() }
  }

  private fun toggleTranslation() {
    if (isTranslation || hasTranslations == true) {
      showTranslation(!isTranslation)
    } else {
      isWaitingForTranslation = true
      startActivity(Intent(this, TranslationManagerActivity::class.java))
    }
  }

  private fun watchTranslations() {
    lifecycleScope.launch {
      translationListPresenter.translations().collect {
        hasTranslations = it.isNotEmpty()
        if (it.isEmpty()) {
          showTranslation(false)
          if (panel is ReaderPanel.Tafsir) closePanel()
        } else {
          reloadTranslations()
        }
      }
    }
  }

  private fun reloadTranslations() {
    if (!isTranslation) return
    for (position in viewPager.currentItem - 1..viewPager.currentItem + 1) {
      if (position !in 0 until pagerAdapter.count) continue
      when (val fragment = pagerAdapter.getFragmentIfExists(position)) {
        is TabletFragment -> fragment.refresh()
        is TranslationFragment -> fragment.refresh()
      }
    }
  }

  /** Shows the tafsir of a verse, next to it. */
  private fun openTafsir(verse: SuraAyah) {
    if (hasTranslations != true) {
      isWaitingForTafsir = true
      closePanel()
      showTafsirList()
      return
    }
    tafsirVerse.value = VerseRange(verse.sura, verse.ayah, verse.sura, verse.ayah, 1)
    val versePage = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    // of two pages, the odd one is on the right
    openPanel(ReaderPanel.Tafsir(verseTitle(verse), isAtLeft = !isDualPages || versePage % 2 == 1))
  }

  /** The verse whose tafsir is open, which carries on with the recitation when none is selected. */
  private fun openTafsirVerse(): SuraAyah? =
    if (panel is ReaderPanel.Tafsir) tafsirVerse.value?.let { SuraAyah(it.startSura, it.startAyah) } else null

  private fun showTafsirList() = startActivity(Intent(this, TranslationManagerActivity::class.java))

  private suspend fun downloadVerseTextIfNeeded() {
    if (withContext(Dispatchers.IO) { quranFileUtils.hasArabicSearchDatabase() }) return
    val url = quranFileUtils.arabicSearchDatabaseUrl
    val intent = ServiceIntentHelper.getDownloadIntent(
      this,
      url,
      quranFileUtils.getQuranDatabaseDirectory().absolutePath,
      getString(R.string.search_data),
      VERSE_TEXT_DOWNLOAD_KEY,
      QuranDownloadService.DOWNLOAD_TYPE_ARABIC_SEARCH_DB
    ).putExtra(
      QuranDownloadService.EXTRA_OUTPUT_FILE_NAME,
      QuranDataProvider.QURAN_ARABIC_DATABASE + if (url.endsWith(".zip")) ".zip" else ""
    )
    startService(intent)
    showMessage(getString(R.string.tv_getting_verse_text))
  }
  // endregion

  // region Recitation

  private fun startPlayer() {
    player.start(
      context = this,
      scope = lifecycleScope,
      // what's being recited is highlighted from here on, so the remote's own mark goes
      onStarting = ::clearSelection,
      onError = ::showMessage
    )
    lifecycleScope.launch { player.state.collect { playerState = it } }
    lifecycleScope.launch {
      player.verse.collect { verse ->
        // whoever went to look at another verse stays there until they close it
        if (selectedVerse == null) {
          showVersePage(verse)
          findLines(verse)
          if (panel is ReaderPanel.Tafsir) openTafsir(verse)
        }
      }
    }
    lifecycleScope.launch {
      qariManager.flow().collect {
        reciter = getString(it.nameResource)
        reciterId = it.id
      }
    }
  }

  private val playerActions = PlayerActions(
    playOrPause = remembering(TAG_PLAY, ::playOrPause),
    stop = remembering(TAG_STOP) { player.stop() },
    previousVerse = remembering(TAG_PREVIOUS) { player.previousVerse() },
    nextVerse = remembering(TAG_NEXT) { player.nextVerse() },
    changeRepeat = remembering(TAG_REPEAT) { player.changeRepeat() },
    changeSpeed = remembering(TAG_SPEED) { player.changeSpeed() },
    showReciters = remembering(TAG_RECITER, ::showReciters),
    chooseReciter = ::chooseReciter,
    listen = remembering(TAG_LISTEN) { listening.open() }
  )

  private fun remembering(tag: String, onClick: () -> Unit): () -> Unit = {
    lastButton = tag
    onClick()
  }

  private fun playOrPause() {
    when {
      playerState is PlayerState.Loading -> Unit
      player.isPlaying -> player.pause()
      player.isActive -> player.resume()
      else -> player.play(selectedVerse ?: openTafsirVerse() ?: firstVerseShown(), isDualPages)
    }
  }

  private fun showReciters() {
    openPanel(ReaderPanel.Reciters)
    if (reciters.isNotEmpty()) return
    lifecycleScope.launch {
      reciters = withContext(Dispatchers.IO) {
        // the phone's own list leaves out the gapped ones that can be had without gaps
        qariUtil.getQariList(this@TvReaderActivity).sortedByName(resources.configuration.locales[0])
      }
    }
  }

  private fun chooseReciter(chosen: QariItem) {
    val isChange = chosen.id != reciterId
    qariManager.setCurrentQari(chosen.id)
    openPanel(ReaderPanel.Controls, focus = TAG_RECITER)
    // carries on from the same verse with the new voice
    if (isChange && player.isPlaying) player.currentVerse?.let { player.play(it, isDualPages) }
  }
  // endregion

  // region Listening

  private fun startListening() {
    listening.start()
    lifecycleScope.launch {
      combine(
        snapshotFlow { listening.verse.takeIf { listening.isOpen } }, snapshotFlow { isListeningTranslated }, downloads
      ) { verse, isTranslated, _ -> verse?.let { it to isTranslated } }
        .filterNotNull()
        // the verse and its translation change together, and until then the last ones stay
        .collectLatest { (verse, isTranslated) -> listeningVerse = loadVerse(verse, isTranslated) }
    }
    lifecycleScope.launch {
      // on the pages a line of text is enough, and it waits for someone to be there
      repeatOnLifecycle(Lifecycle.State.RESUMED) {
        player.timer.state.collect { timer ->
          timer.end?.takeUnless { listening.isOpen }?.let {
            player.timer.turnOff()
            showMessage("${endTitle(it)}\n${endSubtitle(it)}")
          }
        }
      }
    }
  }

  private fun onListeningChange(isOpen: Boolean) {
    closePanel()
    message = null
    viewPager.visibility = if (isOpen) View.INVISIBLE else View.VISIBLE
    if (isOpen) {
      // the pages follow the recitation behind it, to be at its verse afterwards
      clearSelection()
      listening.verse?.let(::showVersePage)
      lifecycleScope.launch { downloadVerseTextIfNeeded() }
    }
  }

  private suspend fun loadVerse(verse: SuraAyah, isTranslated: Boolean): ListeningVerse {
    val arabic = arabicText.getUthmaniVerses(verse, verse).firstOrNull()?.text
    // the font draws the numbers as the marks between the verses
    val text = arabic?.let { "$it ${verse.ayah.toVerseMark()}" } ?: verseTitle(verse)
    val translations = if (isTranslated) {
      val installed = listeningTranslations()
      val active = installed.filter { it in quranSettings.activeTranslations }.ifEmpty { installed.take(1) }
      if (active.isEmpty()) emptyList() else {
        translationLoader.load(VerseRange(verse.sura, verse.ayah, verse.sura, verse.ayah, 1), active, includeArabic = false)
          .verses.flatMap { it.translations }.map { it.withoutFootnotes() }
      }
    } else {
      emptyList()
    }
    return ListeningVerse(verse, text, translations)
  }

  /** The Arabic ones are all books of tafsir, which are for reading and not for a view like this. */
  private suspend fun listeningTranslations(): List<String> =
    translationListPresenter.translations().first().filter { it.languageCode != "ar" }.map { it.filename }

  private fun toggleListeningTranslation() {
    if (isListeningTranslated) return showListeningTranslation(false)
    lifecycleScope.launch {
      if (listeningTranslations().isNotEmpty()) {
        showListeningTranslation(true)
      } else {
        isWaitingForListeningTranslation = true
        showTafsirList()
      }
    }
  }

  private fun showListeningTranslation(isTranslated: Boolean) {
    isListeningTranslated = isTranslated
    prefs.edit { putBoolean(PREF_LISTENING_TRANSLATION, isTranslated) }
  }

  private fun listeningTexts(): ListeningTexts {
    val end = listening.timerState.end
    return ListeningTexts(
      title = listening.verse?.let { quranDisplayData.getSuraName(this, it.sura, true) }.orEmpty(),
      subtitle = reciter,
      endTitle = end?.let(::endTitle),
      endSubtitle = end?.let(::endSubtitle).orEmpty()
    )
  }

  private fun endTitle(end: TimerEnd): String =
    if (end.isEndOfSura) getString(R.string.tv_sura_finished, suraName(end.verse.sura)) else getString(R.string.tv_timer_ended)

  private fun endSubtitle(end: TimerEnd): String = if (end.isEndOfSura) reciter else getString(
    R.string.tv_timer_ended_at, suraName(end.verse.sura), QuranUtils.getLocalizedNumber(end.verse.ayah)
  )

  private fun suraName(sura: Int) = quranDisplayData.getSuraName(this, sura, false)

  private fun listeningButtons(): List<ListeningButton> {
    val timer = listening.timerState
    val end = timer.end
    val timerValue = timerName(timer.choice, if (end == null) timer.minutesLeft else timer.choice.minutes)
    val timerButton = ListeningButton(
      PanelButton(
        TAG_TIMER, getString(R.string.tv_timer_value, timerValue), PanelIcon.Vector(TvIcons.Timer),
        onClick = listening::showTimer
      ),
      isOn = timer.choice != TimerChoice.OFF,
      value = timerValue.takeIf { timer.choice != TimerChoice.OFF }
    )
    val pages = ListeningButton(button(TAG_PAGES, R.string.tv_show_pages, QuranIcons.MenuBook, listening::close))
    return when {
      end == null -> {
        val isPlaying = (playerState as? PlayerState.Active)?.isPlaying == true
        listOf(
          ListeningButton(
            button(
              TAG_PLAY, if (isPlaying) AudioBarR.string.audio_pause else AudioBarR.string.audio_play,
              if (isPlaying) QuranIcons.Pause else QuranIcons.PlayArrow, listening::playOrPause
            )
          ),
          timerButton,
          ListeningButton(
            button(
              TAG_TRANSLATION,
              if (isListeningTranslated) R.string.tv_translation_on else R.string.tv_translation_off,
              TvIcons.Globe, ::toggleListeningTranslation
            ),
            isOn = isListeningTranslated
          ),
          pages
        )
      }

      end.isEndOfSura -> listOf(
        ListeningButton(
          PanelButton(
            TAG_PLAY, getString(R.string.tv_play_sura, suraName(player.suraAfter(end.verse))),
            PanelIcon.Vector(QuranIcons.PlayArrow), onClick = listening::playNext
          )
        ),
        ListeningButton(button("listening_again", R.string.tv_play_again, QuranIcons.Repeat, listening::playSuraAgain)),
        pages
      )

      else -> listOf(
        ListeningButton(button(TAG_PLAY, R.string.tv_continue, QuranIcons.PlayArrow, listening::playNext)),
        timerButton,
        pages
      )
    }
  }

  private fun timerName(choice: TimerChoice, minutes: Int? = choice.minutes): String = when {
    choice == TimerChoice.OFF -> getString(R.string.tv_timer_off)
    choice == TimerChoice.END_OF_SURA -> getString(R.string.tv_timer_sura)
    else -> (minutes ?: 0).let {
      resources.getQuantityString(R.plurals.tv_timer_minutes, it, QuranUtils.getLocalizedNumber(it))
    }
  }
  // endregion

  // region Memorizing

  private fun startMemorizing() {
    memorize.start()
    lifecycleScope.launch {
      combine(snapshotFlow { memorize.shown.takeIf { memorize.isOpen } }, downloads) { verse, count -> verse to count }
        .collectLatest { (verse, count) ->
          if (verse == null) {
            memorizeShown = null
            ayahPictures.clear()
            return@collectLatest
          }
          val found = ayahPictures.load(verse, isLineByLine, count)
          memorizeShown = MemorizeShown(found, if (found.picture == null) loadVerse(verse, false) else null)
          if (found.picture == null) {
            downloadVerseTextIfNeeded()
          } else if (!quranInfo.isLastOfSura(verse)) {
            // it's there at once when it's asked for
            ayahPictures.load(SuraAyah(verse.sura, verse.ayah + 1), isLineByLine, count)
          }
        }
    }
  }

  /** At this verse, or first asks whether to go on from the one that they had come to in its sura. */
  private fun openMemorize(verse: SuraAyah) {
    val place = memorize.placeIn(verse.sura)
    val menu = panel
    when {
      place == null || menu !is ReaderPanel.VerseMenu -> memorize.open(verse)
      place.verse == verse -> memorize.open(verse, place.began)
      else -> openPanel(
        ReaderPanel.MemorizePlaces(
          getString(R.string.tv_memorize),
          listOf(
            MemorizeStart(
              "memorize_continue", getString(R.string.tv_memorize_continue, QuranUtils.getLocalizedNumber(place.verse.ayah)),
              getString(R.string.tv_memorize_continue_detail)
            ) { memorize.open(place.verse, place.began) },
            MemorizeStart(
              "memorize_here", getString(R.string.tv_memorize_here, QuranUtils.getLocalizedNumber(verse.ayah)),
              getString(R.string.tv_memorize_here_detail)
            ) { memorize.open(verse) }
          ),
          // back returns to the button that opened the list
          from = menu.copy(focus = TAG_MEMORIZE),
          // of two pages, the odd one is on the right
          isAtLeft = isDualPages && pageOf(verse) % 2 == 1
        )
      )
    }
  }

  private fun onMemorizeChange(isOpen: Boolean) {
    closePanel()
    message = null
    viewPager.visibility = if (isOpen) View.INVISIBLE else View.VISIBLE
    if (isOpen) {
      clearSelection()
      return
    }
    // back to the menu that it was opened from
    val verse = memorize.verse ?: return
    select(verse)
    lifecycleScope.launch {
      selectedLinesJob?.join()
      if (selectedVerse == verse && panel is ReaderPanel.None) openVerseMenu(verse)
    }
  }

  private fun nameOf(range: MemorizeRange): Int = when (range) {
    MemorizeRange.AYAH -> R.string.tv_memorize_range_ayah
    MemorizeRange.LAST_TWO -> R.string.tv_memorize_range_two
    MemorizeRange.FROM_START -> R.string.tv_memorize_range_all
  }

  private fun memorizeState(): String = when {
    memorize.isTurn -> getString(R.string.tv_memorize_turn)
    memorize.isPaused -> getString(R.string.tv_memorize_paused)
    memorize.times == MemorizeOptions.UNTIL_STOPPED -> getString(R.string.tv_memorize_listening)
    else -> getString(
      R.string.tv_memorize_listening_times,
      QuranUtils.getLocalizedNumber(memorize.timesPlayed), QuranUtils.getLocalizedNumber(maxOf(memorize.times, memorize.timesPlayed))
    )
  }

  /** In the order that they have on the screen. The one on the left points to the left. */
  private fun memorizeButtons(): List<ListeningButton> {
    fun large(tag: String, label: String, icon: ImageVector, value: String? = null, onClick: () -> Unit) =
      ListeningButton(
        PanelButton(tag, label, PanelIcon.Vector(icon)) {
          memorize.lastButton = tag
          onClick()
        },
        value = value
      )
    val times = memorize.options.times
    val isTextHidden = memorize.options.isTextHidden
    val text = getString(if (isTextHidden) R.string.tv_memorize_text_hidden else R.string.tv_memorize_text_shown)
    val buttons = listOf(
      if (memorize.isLastOfSura) {
        large(TAG_MEMORIZE_NEXT, getString(R.string.tv_memorize_from_start), QuranIcons.Repeat, onClick = memorize::next)
      } else {
        large(
          TAG_MEMORIZE_NEXT, getString(R.string.tv_memorize_next), if (isLeftNext) TvIcons.SkipLeft else TvIcons.SkipRight,
          onClick = memorize::next
        )
      },
      large(TAG_MEMORIZE_AGAIN, getString(R.string.tv_memorize_again), TvIcons.Again, onClick = memorize::listenAgain),
      large(
        TAG_MEMORIZE_TEXT, getString(R.string.tv_memorize_text, text),
        if (isTextHidden) TvIcons.HideText else TvIcons.ShowText, value = text, onClick = memorize::toggleText
      ),
      large(
        TAG_MEMORIZE_OPTIONS, getString(R.string.tv_memorize_options), TvIcons.Options,
        value = when (times) {
          MemorizeOptions.OFF -> getString(R.string.tv_memorize_reciter_off)
          MemorizeOptions.UNTIL_STOPPED -> "\u221E"
          else -> "\u00D7${QuranUtils.getLocalizedNumber(times)}"
        },
        onClick = memorize::showOptions
      ),
      large(
        TAG_MEMORIZE_PREVIOUS, getString(R.string.tv_memorize_previous), if (isLeftNext) TvIcons.SkipRight else TvIcons.SkipLeft,
        onClick = memorize::previous
      )
    )
    return if (isLeftNext) buttons else buttons.reversed()
  }

  private fun memorizeOptions(): List<MemorizeOption> {
    val options = memorize.options
    fun option(tag: String, name: Int, value: String, changed: (step: Int) -> MemorizeOptions) =
      MemorizeOption("memorize_option_$tag", getString(name), value) { memorize.change(changed(it)) }
    return listOf(
      option(
        "times", R.string.tv_memorize_reciter,
        when (options.times) {
          MemorizeOptions.OFF -> getString(R.string.tv_memorize_reciter_off)
          MemorizeOptions.UNTIL_STOPPED -> getString(R.string.tv_memorize_until_stopped)
          else -> resources.getQuantityString(
            R.plurals.tv_memorize_reciter_times, options.times, QuranUtils.getLocalizedNumber(options.times)
          )
        }
      ) { options.withNextTimes(it) },
      option("range", R.string.tv_memorize_range, getString(nameOf(options.range))) { options.withNextRange(it) },
      option(
        "page", R.string.tv_memorize_page,
        getString(if (options.isWhite) R.string.tv_memorize_page_white else R.string.tv_memorize_page_dark)
      ) { options.copy(isWhite = !options.isWhite) },
      option(
        "speed", R.string.tv_memorize_speed,
        getString(if (options.isSlow) R.string.tv_memorize_speed_slow else R.string.tv_memorize_speed_normal)
      ) { options.copy(isSlow = !options.isSlow) }
    )
  }
  // endregion

  // region Remote

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    onUserActivity()
    if (event.action == KeyEvent.ACTION_UP && usedKeys.remove(event.keyCode)) return true
    if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)

    val action = if (listening.isOpen) {
      listening.actionFor(event.keyCode)
    } else if (memorize.isOpen) {
      memorize.actionFor(event.keyCode, isLeftNext)
    } else readerActionFor(
      event.keyCode,
      ReaderKeyState(
        isPanelOpen = panel !is ReaderPanel.None,
        isTafsirOpen = panel is ReaderPanel.Tafsir,
        hasSelection = selectedVerse != null,
        isRecitationOn = player.isActive,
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
    if (listening.isOpen) return listening.perform(action)
    if (memorize.isOpen) return memorize.perform(action)
    when (action) {
      ReaderAction.NEXT_PAGE -> turnPage(1, isHeld)
      ReaderAction.PREVIOUS_PAGE -> turnPage(-1, isHeld)
      ReaderAction.NEXT_VERSE -> moveVerse(1)
      ReaderAction.PREVIOUS_VERSE -> moveVerse(-1)
      ReaderAction.NEXT_SURA -> moveSura(1)
      ReaderAction.PREVIOUS_SURA -> moveSura(-1)
      ReaderAction.SHOW_CONTROLS -> openPanel(ReaderPanel.Controls)
      ReaderAction.SHOW_VERSE_MENU -> selectedVerse?.takeUnless(::unfold)?.let(::openVerseMenu)
      ReaderAction.SCROLL_TAFSIR_DOWN -> tafsirScrolls.tryEmit(1)
      ReaderAction.SCROLL_TAFSIR_UP -> tafsirScrolls.tryEmit(-1)
      ReaderAction.SHOW_TAFSIR_LIST -> showTafsirList()
      ReaderAction.CLOSE_PANEL -> closePanel()
      ReaderAction.PLAY_OR_PAUSE -> pressPlay()
      ReaderAction.PLAY -> if (!player.isPlaying) pressPlay()
      ReaderAction.PAUSE -> if (player.isPlaying) player.pause()
      ReaderAction.STOP -> player.stop()
      ReaderAction.NEXT_RECITED_VERSE -> player.nextVerse()
      ReaderAction.PREVIOUS_RECITED_VERSE -> player.previousVerse()
      ReaderAction.CARRY_ON, ReaderAction.IGNORE -> Unit
    }
  }

  private fun openVerseMenu(verse: SuraAyah) = openPanel(
    ReaderPanel.VerseMenu(
      verseTitle(verse), quranDisplayData.getPageSubtitle(this, pageOf(verse)), isAtTop = isSelectionLow(), focus = lastVerseButton
    )
  )

  /** Starting takes a moment, so the bars show that something is happening. */
  private fun pressPlay() {
    if (!player.isActive) {
      lastButton = TAG_PLAY
      if (panel is ReaderPanel.None) openPanel(ReaderPanel.Controls)
    }
    playOrPause()
  }

  private fun onBack() {
    when {
      listening.isOpen -> listening.onBack()
      memorize.isOpen -> memorize.onBack()
      panel is ReaderPanel.Reciters -> openPanel(ReaderPanel.Controls, focus = TAG_RECITER)
      panel is ReaderPanel.PageViews -> openPanel(ReaderPanel.Controls, focus = TAG_VIEW)
      panel is ReaderPanel.Bookmarks -> closeBookmarks(panel as ReaderPanel.Bookmarks)
      panel is ReaderPanel.MemorizePlaces -> openPanel(panel.behind)
      panel !is ReaderPanel.None -> closePanel()
      selectedVerse != null -> clearSelection()
      isTranslation -> showTranslation(false)
      else -> finish()
    }
  }

  private val pagesPerScreen: Int get() = if (isDualPages) 2 else 1

  private fun turnPage(direction: Int, isHeld: Boolean) {
    // holding the button is for going far, so it doesn't stop at each of the two
    if (isDualPages && !isHeld && (isTranslation || selectedVerse != null)) {
      moveToPage(direction)
      return
    }
    val next = page + direction * pagesPerScreen
    if (!quranInfo.isValidPage(next)) return
    showPage(next, animate = !isHeld)
    if (selectedVerse != null) select(firstVerseShown())
  }

  /**
   * With a verse selected the arrows go to the other of the two pages before they turn them, or it
   * would be skipped. Translated pages also scroll one by one, so there they always do. Going back
   * to a page returns to the verse that was left there.
   */
  private fun moveToPage(direction: Int) {
    val verse = selectedVerse ?: player.currentVerse?.takeIf { player.isActive }
    val from = verse?.let(::pageOf)?.takeIf { it in page until page + pagesPerScreen } ?: page
    val next = from + direction
    if (!quranInfo.isValidPage(next)) return
    selectedVerse?.let { versesLeft[from] = it }
    select(versesLeft[next].takeIf { next in page until page + pagesPerScreen } ?: firstVerseOf(next))
  }

  private fun moveVerse(direction: Int) {
    val current = openTafsirVerse() ?: selectedVerse
    if (current == null) {
      // more of what's being recited
      val recited = player.currentVerse?.takeIf { !isTranslation && player.isActive && isShown(it) }
      if (recited != null && scrollWithinVerse(recited, direction)) return
      select(if (direction > 0) firstVerseShown() else lastVerseShown())
      return
    }
    val isTafsirOpen = panel is ReaderPanel.Tafsir
    if (!isTafsirOpen && scrollWithinVerse(current, direction)) return
    // the verse order, across suras, is the phone app's own
    readingEventPresenter.onAyahSelection(AyahSelection.Ayah(current))
    if (direction > 0) {
      readingEventPresenter.selectNextAyah()
    } else {
      readingEventPresenter.selectPreviousAyah()
    }
    val next = readingEventPresenter.currentAyahSelection().startSuraAyah() ?: current
    select(next)
    if (isTafsirOpen) openTafsir(next)
  }

  /** Moves through a verse that doesn't fit on the screen, before going on to the next one. */
  private fun scrollWithinVerse(verse: SuraAyah, direction: Int): Boolean {
    if (isTranslation) {
      return listsShown().any { it.scrollWithinVerse(verse, direction) }
    }
    if (pageView != PageView.FULL_WIDTH) return false
    if (!isLineByLine) return scrollWithinPicture(verse, direction)
    val lines = selectedLines ?: return false
    val lineSpacing = (viewPager.width - viewPager.paddingLeft - viewPager.paddingRight) * LINE_SPACING
    val readable = viewPager.height - 2 * resources.getDimensionPixelSize(R.dimen.tv_safe_vertical)
    val move = longVerse.linesToMove(lines.last - lines.first + 1, (readable / lineSpacing).toInt(), direction)
    if (move != 0) viewPager.scrollMiddleBy(move * lineSpacing)
    return move != 0
  }

  private fun scrollWithinPicture(verse: SuraAyah, direction: Int): Boolean {
    val rows = verseRows?.takeIf { it.first == verse }?.second ?: return false
    val picture = shownPicture(verse) ?: return false
    val target = picture.window().next(picture.toScreen(rows), direction) ?: return false
    val now = SystemClock.uptimeMillis()
    // while it's still on its way, there's no telling what comes next
    if (now - lastScroll >= SCROLL_MS) {
      lastScroll = now
      picture.scroll.smoothScrollTo(0, target)
    }
    return true
  }

  /** The pages only go to a verse that they don't show, and leave a long one with just its first line on the screen. */
  private fun showStart(verse: SuraAyah) {
    verseRowsJob?.cancel()
    verseRows = null
    if (isLineByLine || isTranslation || pageView != PageView.FULL_WIDTH) return
    verseRowsJob = lifecycleScope.launch {
      val rows = ayahPictures.rows(verse)
      if (rows.isEmpty()) return@launch
      verseRows = verse to rows
      // a page that was just turned to has no picture yet
      withTimeoutOrNull(PAGE_WAIT_MS) {
        while (shownPicture(verse) == null) delay(SCROLL_CHECK_MS)
      } ?: return@launch
      // after the page has gone to where it thinks that the verse is
      delay(SCROLL_CHECK_MS)
      val picture = shownPicture(verse) ?: return@launch
      val onScreen = picture.toScreen(rows)
      if (picture.window().fits(onScreen)) return@launch
      lastScroll = SystemClock.uptimeMillis()
      picture.scroll.smoothScrollTo(0, picture.window().startOf(onScreen))
    }
  }

  /** A page that scrolls, with the picture in it. */
  private inner class ShownPicture(val scroll: ScrollView, val image: ImageView) {
    fun window() = PageWindow(
      scroll.scrollY, scroll.height, (scroll.getChildAt(0).height - scroll.height).coerceAtLeast(0),
      resources.getDimensionPixelSize(R.dimen.tv_safe_vertical)
    )

    fun toScreen(rows: List<VerseRow>) = rows.map { row ->
      val points = floatArrayOf(0f, row.top, 0f, row.bottom)
      image.imageMatrix.mapPoints(points)
      VerseRow(points[1] + image.top + image.paddingTop, points[3] + image.top + image.paddingTop)
    }
  }

  private fun shownPicture(verse: SuraAyah): ShownPicture? {
    if (!isShown(verse)) return null
    val views = (pagerAdapter.getFragmentIfExists(viewPager.currentItem)?.view as? ViewGroup)?.descendants ?: return null
    val scroll = views.filterIsInstance<ScrollView>().firstOrNull() ?: return null
    val image = views.filterIsInstance<HighlightingImageView>().firstOrNull() ?: return null
    return ShownPicture(scroll, image).takeIf { image.drawable != null && scroll.height > 0 && image.height > 0 && !image.isLayoutRequested }
  }

  private fun isShown(verse: SuraAyah) = quranInfo.getPositionFromPage(pageOf(verse), isDualPages) == viewPager.currentItem

  /** The lists of translated verses on the screen, one for each page. */
  private fun listsShown(): List<RecyclerView> =
    pagerAdapter.getFragmentIfExists(viewPager.currentItem)?.view?.lists().orEmpty()

  private fun View.lists(): List<RecyclerView> =
    (this as? ViewGroup)?.descendants.orEmpty().filterIsInstance<RecyclerView>().toList()

  private fun isInUse(verse: SuraAyah): Boolean = selectedVerse?.let(::pageOf) == pageOf(verse)

  /** A tafsir can be shortened, or only say which verse it's with, until it's asked for. */
  private fun unfold(verse: SuraAyah): Boolean =
    isTranslation && listsShown().count { (it.adapter as? TranslationAdapter)?.unfold(verse) == true } > 0

  private fun verseTitle(verse: SuraAyah, hasPrefix: Boolean = true): String = getString(
    R.string.tv_verse_title,
    quranDisplayData.getSuraName(this, verse.sura, hasPrefix),
    QuranUtils.getLocalizedNumber(verse.sura),
    QuranUtils.getLocalizedNumber(verse.ayah)
  )

  private fun verseNumber(verse: SuraAyah): String = getString(
    R.string.tv_verse_number, QuranUtils.getLocalizedNumber(verse.sura), QuranUtils.getLocalizedNumber(verse.ayah)
  )

  private fun isSelectionLow(): Boolean =
    !isTranslation && selectedLines?.let { it.last >= LOW_LINE && it.first > HIGH_LINE } == true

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

  /** The sura of the verse that's selected or recited, or else of the page. */
  internal fun suraPlace(): SuraPlace {
    val shown = firstVerseShown()..lastVerseShown()
    val verse = listOfNotNull(selectedVerse, player.currentVerse).firstOrNull { it in shown }
    val sura = verse?.sura ?: quranInfo.getSuraNumberFromPage(page)
    val others = if (verse == null) shown.start.sura..shown.endInclusive.sura else sura..sura
    return SuraPlace(sura, others, isListAskedFor)
  }

  private fun firstVerseShown(): SuraAyah = firstVerseOf(page)

  private fun firstVerseOf(page: Int): SuraAyah {
    val bounds = quranInfo.getPageBounds(page)
    return SuraAyah(bounds[0], bounds[1])
  }

  private fun pageOf(verse: SuraAyah): Int = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)

  private fun lastVerseShown(): SuraAyah {
    val otherPage = page + pagesPerScreen - 1
    val bounds = quranInfo.getPageBounds(if (quranInfo.isValidPage(otherPage)) otherPage else page)
    return SuraAyah(bounds[2], bounds[3])
  }

  private fun select(verse: SuraAyah) {
    expireJumpJob?.cancel()
    selectedVerse = verse
    showVersePage(verse)
    readingEventPresenter.onJump(verse)
    findLines(verse)
    updatePageMarks()
  }

  private fun updatePageMarks() {
    if (isTranslation) viewPager.lists().forEach { it.invalidate() }
  }

  private fun showVersePage(verse: SuraAyah) {
    val versePage = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah)
    if (quranInfo.getPositionFromPage(versePage, isDualPages) != viewPager.currentItem) {
      showPage(versePage, animate = true)
    }
  }

  private fun findLines(verse: SuraAyah) {
    selectedLinesJob?.cancel()
    selectedLines = null
    longVerse.reset()
    showStart(verse)
    if (!isLineByLine) return
    selectedLinesJob = lifecycleScope.launch {
      val lines = pageModel.ayahHighlight(quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah))
        .filter { it.sura == verse.sura && it.ayah == verse.ayah }
        .map { it.lineId }
      if (lines.isNotEmpty()) selectedLines = lines.min()..lines.max()
    }
  }

  private fun clearSelection() {
    selectedVerse = null
    readingEventPresenter.clearJump()
    updatePageMarks()
    player.currentVerse?.takeIf { player.isActive && isShown(it) }?.let(::findLines)
  }

  /** Points out where a sura or a search result starts, without selecting it. */
  private fun highlightBriefly(verse: SuraAyah) {
    selectedVerse = null
    updatePageMarks()
    readingEventPresenter.onJump(verse)
    findLines(verse)
    expireJumpJob?.cancel()
    expireJumpJob = lifecycleScope.launch { readingEventPresenter.expireJumps() }
  }
  // endregion

  // region Panels

  private fun openPanel(
    panel: ReaderPanel,
    focus: String = lastButton ?: if (player.isActive) TAG_PLAY else TAG_SURAS
  ) {
    firstFocus = buttonOrPlay(focus, playerState)
    val isTafsirChange = (panel is ReaderPanel.Tafsir) != (this.panel is ReaderPanel.Tafsir)
    this.panel = panel
    if (isTafsirChange) fitPageBesideTafsir()
    restartHideTimer()
  }

  private fun closePanel() {
    val wasTafsir = panel is ReaderPanel.Tafsir
    panel = ReaderPanel.None
    hidePanelJob?.cancel()
    if (wasTafsir) fitPageBesideTafsir()
  }

  /** One page moves over for the tafsir, and back. Its verse is then somewhere else on it. */
  private fun fitPageBesideTafsir() {
    if (isDualPages) return
    fitPages(root.width, root.height)
    longVerse.reset()
    viewPager.post {
      viewPager.post {
        selectedVerse?.let {
          readingEventPresenter.onJump(it)
          showStart(it)
        }
      }
    }
  }

  private fun restartHideTimer() {
    hidePanelJob?.cancel()
    // the verse menu and the tafsir stay until they're closed, and so does everything while a screen reader is on
    if (panel.behind !is ReaderPanel.Controls || isScreenReaderOn()) return
    hidePanelJob = lifecycleScope.launch {
      delay(HIDE_CONTROLS_MS)
      if (playerState is PlayerState.Loading) {
        // a download shows how far it is, and then there's time to use the buttons
        player.state.first { it !is PlayerState.Loading }
        delay(HIDE_CONTROLS_MS)
      }
      closePanel()
    }
  }

  private fun isScreenReaderOn(): Boolean =
    getSystemService<AccessibilityManager>()
      ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
      ?.isNotEmpty() == true

  private fun pageTarget() =
    ReadingBookmarkTarget.Page(page, (page + 1).takeIf { isDualPages && quranInfo.isValidPage(it) })

  internal fun controlButtons(): List<PanelButton> {
    val target = pageTarget()
    return listOf(
      button(TAG_SURAS, R.string.tv_sura_list, TvIcons.List) {
        isListAskedFor = true
        finish()
      },
      button("button_search", R.string.menu_search, QuranIcons.Search) {
        startActivity(Intent(this, SearchActivity::class.java))
      },
      button(
        TAG_BOOKMARK, R.string.tv_add_page_bookmark,
        if (bookmarks?.all.isAt(target)) QuranIcons.Bookmark else QuranIcons.BookmarkBorder
      ) {
        showBookmarks(target, getString(R.string.tv_bookmark_page_number, QuranUtils.getLocalizedNumber(page)))
      },
      if (isTranslation) {
        button("button_translation", R.string.tv_show_pages, QuranIcons.MenuBook, ::toggleTranslation)
      } else {
        PanelButton(
          "button_translation", getString(R.string.tv_show_translation),
          PanelIcon.Resource(R.drawable.ic_translation), onClick = ::toggleTranslation
        )
      },
      button(TAG_VIEW, R.string.tv_page_view, pageView.icon) { openPanel(ReaderPanel.PageViews) },
      PanelButton(
        "button_page_color",
        getString(look.other.label),
        PanelIcon.Resource(R.drawable.ic_page_theme)
      ) {
        look = look.other
        look.save(prefs)
        updateBackground()
        refreshPages()
        reloadTranslations()
      },
      button("button_settings", R.string.menu_settings, QuranIcons.Settings) {
        startActivity(Intent(this, QuranPreferenceActivity::class.java))
      }
    ).map { it.copy(onClick = remembering(it.tag, it.onClick)) }
  }

  private fun chooseView(view: PageView) {
    closePanel()
    if (view == pageView) return
    view.save(prefs)
    // the size of the page images is fixed for as long as the screen exists
    recreate()
  }

  private fun button(tag: String, label: Int, icon: ImageVector, onClick: () -> Unit) =
    PanelButton(tag, getString(label), PanelIcon.Vector(icon), onClick = onClick)

  private fun verseButtons(): List<PanelButton> = listOfNotNull(
    button("button_play_verse", R.string.tv_play_from_verse, QuranIcons.PlayArrow) {
      val verse = selectedVerse
      lastButton = TAG_PLAY
      openPanel(ReaderPanel.Controls)
      if (verse != null) player.play(verse, isDualPages)
    },
    // with translations showing, it's already there under the verse
    if (isTranslation) null else PanelButton(
      "button_tafsir", getString(R.string.tv_verse_tafsir), PanelIcon.Resource(R.drawable.ic_translation)
    ) { selectedVerse?.let(::openTafsir) },
    selectedVerse.let { verse ->
      val target = verse?.let(ReadingBookmarkTarget::Ayah)
      val isBookmarked = target != null && bookmarks?.all.isAt(target)
      button(
        TAG_BOOKMARK_VERSE, R.string.tv_bookmark, if (isBookmarked) QuranIcons.Bookmark else QuranIcons.BookmarkBorder
      ) {
        if (target != null) showBookmarks(target, getString(R.string.tv_bookmark_ayah_number, verseNumber(verse)))
      }.copy(isOn = isBookmarked)
    },
    selectedVerse.let { verse ->
      val isFavorite = verse != null && favorites?.contains(verse) == true
      button("button_favorite", R.string.tv_favorite, if (isFavorite) TvIcons.Star else TvIcons.StarBorder) {
        verse?.let(::toggleFavorite)
      }.copy(isOn = isFavorite)
    },
    button(TAG_MEMORIZE, R.string.tv_memorize, TvIcons.Memorize) { selectedVerse?.let(::openMemorize) }
  ).map { button ->
    button.copy(onClick = {
      lastVerseButton = button.tag
      button.onClick()
    })
  }

  // region Bookmarks and favorites

  private fun List<ReadingBookmark>?.isAt(target: ReadingBookmarkTarget) = orEmpty().any { it.isAt(target) }

  private fun showBookmarks(target: ReadingBookmarkTarget, title: String) {
    val all = bookmarks ?: return
    val from = panel
    openPanel(
      ReaderPanel.Bookmarks(
        target, title,
        startsAt = all.suggested(target, readingBookmarkTracker.session.value).slot,
        // back returns to the button that opened the list
        from = if (from is ReaderPanel.VerseMenu) from.copy(focus = TAG_BOOKMARK_VERSE) else ReaderPanel.Controls,
        // of two pages, the odd one is on the right
        isAtLeft = isDualPages && target is ReadingBookmarkTarget.Ayah && pageOf(target.suraAyah) % 2 == 1
      )
    )
  }

  private fun closeBookmarks(list: ReaderPanel.Bookmarks) =
    if (list.from is ReaderPanel.Controls) openPanel(list.from, focus = TAG_BOOKMARK) else openPanel(list.from)

  private fun bookmarkChoices(): List<BookmarkChoice> {
    (panel as? ReaderPanel.Bookmarks)?.let { listTarget = it.target }
    return bookmarks?.all.orEmpty().map { bookmark ->
      val place = bookmark.place()
      BookmarkChoice(
        bookmark.slot,
        ReadingBookmarkSlots.displayName(this, bookmark),
        place ?: getString(R.string.tv_bookmark_empty),
        isPlaced = place != null,
        isHere = listTarget?.let(bookmark::isAt) == true
      )
    }
  }

  private fun ReadingBookmark.place(): String? = when (this) {
    is PageReadingBookmark -> getString(
      R.string.tv_place_page,
      quranDisplayData.getSuraNameFromPage(this@TvReaderActivity, page, false), QuranUtils.getLocalizedNumber(page)
    )

    is AyahReadingBookmark ->
      getString(R.string.tv_place_ayah, suraName(sura), QuranUtils.getLocalizedNumber(ayah))

    is EmptyReadingBookmark -> null
  }

  private fun chooseBookmark(choice: BookmarkChoice) {
    val list = panel as? ReaderPanel.Bookmarks ?: return
    closeBookmarks(list)
    lifecycleScope.launch {
      if (choice.isHere) readingBookmarkTracker.clear(choice.slot) else readingBookmarkTracker.place(choice.slot, list.target)
      showMessage(
        when {
          choice.isHere -> getString(R.string.tv_bookmark_removed, choice.name)
          choice.isPlaced -> getString(R.string.tv_bookmark_moved, choice.name, choice.place)
          else -> getString(R.string.tv_bookmark_placed, choice.name)
        }
      )
    }
  }

  private fun watchBookmarks() {
    lifecycleScope.launch { readingBookmarkTracker.bookmarks.collect { bookmarks = it } }
    lifecycleScope.launch {
      bookmarksDao.collectionsWithBookmarksFlow().collect { collections ->
        val default = collections.firstOrNull { it.readingCollection.isDefault }
        favoritesId = default?.readingCollection?.id
        favorites = default?.bookmarks.orEmpty().mapTo(mutableSetOf()) { SuraAyah(it.sura, it.ayah) }
      }
    }
  }

  private fun toggleFavorite(verse: SuraAyah) {
    val id = favoritesId ?: return
    val isAdded = favorites?.contains(verse) != true
    lifecycleScope.launch {
      if (bookmarksDao.setAyahBookmarkInCollection(verse, id, isAdded)) {
        showMessage(getString(if (isAdded) R.string.tv_favorite_added else R.string.tv_favorite_removed))
      }
    }
  }
  // endregion

  private fun updateBackground() {
    look.applyTo(viewPager)
    if (!isLightSheet) LightSheet.hide(viewPager) else if (isLineByLine) LightSheet.blend(viewPager)
    // the line at their side belongs to the look, and stays as it was until they are drawn again
    viewPager.children.forEach { it.invalidate() }
    root.background = when {
      look.isDark -> ColorDrawable(look.background)
      isLightSheet -> LightSheet(isDualPages)
      else -> ColorDrawable(quranSettings.pageThemeBackgroundColor)
    }
  }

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
    if (isLineByLine) return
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
    listening.restartHideTimer()
    memorize.restartHideTimer()
    root.keepScreenOn = true
    screenOffJob?.cancel()
    // after this the TV's own screensaver takes over, so a still page doesn't mark the screen
    screenOffJob = lifecycleScope.launch {
      delay(KEEP_SCREEN_ON_MS)
      player.state.first { it !is PlayerState.Active || !it.isPlaying }
      root.keepScreenOn = false
    }
  }

  override fun onResume() {
    super.onResume()
    look = PageLook.from(quranSettings.isNightMode)
    updateBackground()
    refreshPages()
    recentPagePresenter.bind(pages.filterNotNull())
    player.bind()
    if (isWaitingForTranslation) {
      isWaitingForTranslation = false
      if (hasTranslations == true) showTranslation(true)
    }
    if (isWaitingForTafsir) {
      isWaitingForTafsir = false
      if (hasTranslations == true) selectedVerse?.let(::openTafsir)
    }
    if (isWaitingForListeningTranslation) {
      isWaitingForListeningTranslation = false
      lifecycleScope.launch { if (listeningTranslations().isNotEmpty()) showListeningTranslation(true) }
    }
    onUserActivity()
  }

  override fun onPause() {
    recentPagePresenter.unbind()
    player.unbind()
    // the list of suras opens the reader the way it was left
    quranSettings.setWasShowingTranslation(isTranslation)
    super.onPause()
  }

  override fun onStop() {
    // nobody can take their turn from another app
    if (!isChangingConfigurations) memorize.pause()
    super.onStop()
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putInt(STATE_PAGE, page)
    outState.putBoolean(STATE_TRANSLATION, isTranslation)
    outState.putBoolean(STATE_WAITING_FOR_TRANSLATION, isWaitingForTranslation)
    outState.putBoolean(STATE_WAITING_FOR_TAFSIR, isWaitingForTafsir)
    outState.putBoolean(STATE_WAITING_FOR_LISTENING, isWaitingForListeningTranslation)
    outState.putBoolean(STATE_LISTENING, listening.isOpen)
    memorize.verse?.takeIf { memorize.isOpen }?.let {
      outState.putIntArray(STATE_MEMORIZE, intArrayOf(it.sura, it.ayah, (memorize.began ?: it).ayah))
    }
    selectedVerse?.let { outState.putIntArray(STATE_VERSE, intArrayOf(it.sura, it.ayah)) }
    outState.putString(STATE_LAST_BUTTON, lastButton)
    outState.putString(STATE_LAST_VERSE_BUTTON, lastVerseButton)
    outState.putString(STATE_LAST_MEMORIZE_BUTTON, memorize.lastButton)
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
    const val EXTRA_JUMP_TO_TRANSLATION = "jumpToTranslation"

    internal const val HIDE_CONTROLS_MS = 10_000L
    internal const val KEEP_SCREEN_ON_MS = 10 * 60_000L
    private const val MESSAGE_MS = 8_000L
    private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

    private const val STATE_PAGE = "page"
    private const val STATE_VERSE = "verse"
    private const val STATE_SESSION = "session"
    private const val STATE_LAST_BUTTON = "lastButton"
    private const val STATE_TRANSLATION = "translation"
    private const val STATE_WAITING_FOR_TRANSLATION = "waitingForTranslation"
    private const val STATE_WAITING_FOR_TAFSIR = "waitingForTafsir"
    private const val STATE_WAITING_FOR_LISTENING = "waitingForListeningTranslation"
    private const val STATE_LISTENING = "listening"
    private const val SCROLL_MS = 300L
    private const val SCROLL_CHECK_MS = 50L
    private const val PAGE_WAIT_MS = 5_000L
    private const val STATE_MEMORIZE = "memorize"
    private const val STATE_LAST_VERSE_BUTTON = "lastVerseButton"
    private const val STATE_LAST_MEMORIZE_BUTTON = "lastMemorizeButton"
    private const val PREF_LISTENING_TRANSLATION = "tvListeningTranslation"
    private const val PREF_GUIDE_SHOWN = "tvGuideShown"
    private const val POSITIONS_DOWNLOAD_KEY = "TV_VERSE_POSITIONS"
    private const val VERSE_TEXT_DOWNLOAD_KEY = "TV_VERSE_TEXT"
    private const val TAG_SURAS = "button_suras"
    private const val TAG_BOOKMARK = "button_bookmark"
    private const val TAG_BOOKMARK_VERSE = "button_bookmark_verse"

    /** The distance between two of the 15 lines of a page at full width, if that's 1. */
    private const val LINE_SPACING = 0.97f * (1.76f - 174f / 1080) / 14

    // the lines that a menu at the top or the bottom covers
    private const val HIGH_LINE = 1
    private const val LOW_LINE = 13

    private val REPEATABLE = setOf(
      ReaderAction.NEXT_PAGE, ReaderAction.PREVIOUS_PAGE,
      ReaderAction.NEXT_VERSE, ReaderAction.PREVIOUS_VERSE,
      ReaderAction.SCROLL_TAFSIR_DOWN, ReaderAction.SCROLL_TAFSIR_UP
    )
  }
}
