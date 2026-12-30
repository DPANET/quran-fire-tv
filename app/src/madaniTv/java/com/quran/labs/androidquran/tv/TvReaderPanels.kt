package com.quran.labs.androidquran.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.mobile.feature.translation.inline.InlineTranslationState
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.mobile.feature.audiobar.R as AudioBarR
import com.quran.mobile.feature.qarilist.R as QariListR
import kotlinx.coroutines.flow.Flow

/** A button whose name shows while it has the focus. [tag] is the fixed name that the remote tests look for. */
data class PanelButton(
  val tag: String,
  val label: String,
  val icon: PanelIcon,
  /** For a button that turns something on and off. */
  val isOn: Boolean = false,
  val onClick: () -> Unit
)

sealed interface PanelIcon {
  data class Vector(val image: ImageVector) : PanelIcon
  data class Resource(val id: Int) : PanelIcon
}

sealed interface ReaderPanel {
  data object None : ReaderPanel

  /** The bars above and below the page. */
  data object Controls : ReaderPanel
  data object Reciters : ReaderPanel

  /** [isAtTop] keeps the menu off a verse that's low on the page. It opens on the button [focus], or its first. */
  data class VerseMenu(
    val title: String, val subtitle: String, val isAtTop: Boolean = false, val focus: String? = null
  ) : ReaderPanel

  /**
   * The list of bookmarks, for one of them to be put at [target] or taken from it. The bars or the
   * menu that it was opened [from] stay behind it. [isAtLeft] keeps it off the page of a verse.
   */
  data class Bookmarks(
    val target: ReadingBookmarkTarget,
    val title: String,
    val startsAt: ReadingBookmarkType,
    val from: ReaderPanel,
    val isAtLeft: Boolean = false
  ) : ReaderPanel

  /**
   * Where to memorize from, when it was left at another verse of the same sura. The menu of the verse stays
   * behind it, and [isAtLeft] keeps it off the page of the verse.
   */
  data class MemorizePlaces(val title: String, val places: List<MemorizeStart>, val from: VerseMenu, val isAtLeft: Boolean) :
    ReaderPanel

  /** The list of page views, below the bars that it was opened from. */
  data object PageViews : ReaderPanel

  /** The tafsir of one verse, over the page that the verse isn't on. */
  data class Tafsir(val title: String, val isAtLeft: Boolean) : ReaderPanel
}

/** What shows behind a list, or else the panel itself. */
internal val ReaderPanel.behind: ReaderPanel
  get() = when (this) {
    is ReaderPanel.Bookmarks -> from
    is ReaderPanel.MemorizePlaces -> from
    is ReaderPanel.PageViews -> ReaderPanel.Controls
    else -> this
  }

class PlayerActions(
  val playOrPause: () -> Unit = {},
  val stop: () -> Unit = {},
  val previousVerse: () -> Unit = {},
  val nextVerse: () -> Unit = {},
  val changeRepeat: () -> Unit = {},
  val changeSpeed: () -> Unit = {},
  val showReciters: () -> Unit = {},
  val chooseReciter: (QariItem) -> Unit = {},
  val listen: () -> Unit = {}
)

const val TAG_PLAY = "button_play"
const val TAG_RECITER = "button_reciter"
internal const val TAG_STOP = "button_stop"
internal const val TAG_PREVIOUS = "button_previous_verse"
internal const val TAG_NEXT = "button_next_verse"
internal const val TAG_REPEAT = "button_repeat"
internal const val TAG_SPEED = "button_speed"
internal const val TAG_LISTEN = "button_listen"

private val PLAYER_TAGS = listOf(TAG_STOP, TAG_PREVIOUS, TAG_PLAY, TAG_NEXT, TAG_REPEAT, TAG_SPEED, TAG_LISTEN)

internal val PanelColor = Color(0xFA171E25)
// lets the verses show faintly through the bars, and still leaves the names on them easy to read
private val BarColor = PanelColor.copy(alpha = 0.8f)
internal val TextColor = Color(0xFFEEF2F4)
internal val SecondaryTextColor = Color(0xFFB9C5CC)
internal val FocusedColor = Color(0xFFEAF2F5)
internal val FocusedTextColor = Color(0xFF12181D)

internal val PanelShape = RoundedCornerShape(13.dp)
internal val ButtonShape = RoundedCornerShape(8.dp)

// the side of the list of reciters that has the groups
private val GroupsColor = Color(0x0DFFFFFF)
private val GroupsShape = RoundedCornerShape(topStart = 13.dp, bottomStart = 13.dp)
private val ShownGroupColor = Color(0xFF33434D)

// what the bars add to the safe area around their buttons, which are what must never be cut off
internal val PanelMargin = 30.dp
internal val PanelPadding = 18.dp

// below the top bar, or above the menu at the bottom
private val ListOffset = 90.dp

// puts the list of bookmarks under the middle of its button, the third of the seven in the top bar
private val BookmarkListEnd = PanelMargin + PanelPadding + 58.dp * 4 + 27.dp - ChoiceListWidth / 2

// the button of the page views is too near to the end for that, so their list ends with the buttons
private val ViewListEnd = PanelMargin + PanelPadding

private const val ENTER_MS = 260
private const val EXIT_MS = 180
private const val FOCUS_MS = 120

private val slideFromTop = slideInVertically(tween(ENTER_MS, easing = LinearOutSlowInEasing)) { -it } +
  fadeIn(tween(ENTER_MS))
private val slideToTop = slideOutVertically(tween(EXIT_MS, easing = FastOutLinearInEasing)) { -it } +
  fadeOut(tween(EXIT_MS))
private val slideFromBottom = slideInVertically(tween(ENTER_MS, easing = LinearOutSlowInEasing)) { it } +
  fadeIn(tween(ENTER_MS))
private val slideToBottom = slideOutVertically(tween(EXIT_MS, easing = FastOutLinearInEasing)) { it } +
  fadeOut(tween(EXIT_MS))

/**
 * Floats over the page, which never moves or changes size.
 *
 * A closed panel can't take the focus, not even while it's still sliding away, and then isn't
 * composed at all. So the remote can't land on something that nobody can see.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReaderPanels(
  panel: ReaderPanel,
  title: String,
  subtitle: String,
  message: String?,
  controls: List<PanelButton>,
  verseButtons: List<PanelButton>,
  player: PlayerState,
  reciter: String,
  reciters: List<QariItem>,
  reciterId: Int,
  tafsir: InlineTranslationState?,
  tafsirScrolls: Flow<Int>,
  actions: PlayerActions,
  bookmarks: List<BookmarkChoice>,
  onChooseBookmark: (BookmarkChoice) -> Unit,
  pageView: PageView,
  onChooseView: (PageView) -> Unit,
  firstFocus: String
) {
  Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
    val isControls = panel is ReaderPanel.Controls
    // what a list was opened from stays behind it, without its buttons
    val shown = panel.behind
    val hasControls = shown is ReaderPanel.Controls
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(tag: String) = requesters.getOrPut(tag) { FocusRequester() }

    Panel(hasControls, slideFromTop, slideToTop, Modifier.align(Alignment.TopCenter)) {
      FixedTextSize {
        InfoBar(title, subtitle, controls, isControls, isAtTop = true, "reader_info", firstFocus, ::requester)
      }
    }
    Panel(hasControls, slideFromBottom, slideToBottom, Modifier.align(Alignment.BottomCenter)) {
      FixedTextSize { PlayerBar(player, reciter, actions, isControls, firstFocus, ::requester) }
      InitialFocus(isControls) { requester(firstFocus) }
    }

    // kept so that the menu still has its text while it slides away
    var menu by remember { mutableStateOf(ReaderPanel.VerseMenu("", "")) }
    if (shown is ReaderPanel.VerseMenu) menu = shown
    val isMenu = panel is ReaderPanel.VerseMenu
    Panel(
      shown is ReaderPanel.VerseMenu,
      if (menu.isAtTop) slideFromTop else slideFromBottom,
      if (menu.isAtTop) slideToTop else slideToBottom,
      Modifier.align(if (menu.isAtTop) Alignment.TopCenter else Alignment.BottomCenter)
    ) {
      val first = menu.focus.takeIf { tag -> verseButtons.any { it.tag == tag } } ?: verseButtons.first().tag
      FixedTextSize {
        InfoBar(
          menu.title, menu.subtitle, verseButtons, isMenu, menu.isAtTop, "verse_menu", first, ::requester
        )
      }
      InitialFocus(isMenu) { requester(first) }
    }

    var list by remember { mutableStateOf<ReaderPanel.Bookmarks?>(null) }
    if (panel is ReaderPanel.Bookmarks) list = panel
    val isList = panel is ReaderPanel.Bookmarks
    Panel(
      isList, fadeIn(tween(ENTER_MS)), fadeOut(tween(EXIT_MS)),
      when {
        list?.from !is ReaderPanel.VerseMenu ->
          Modifier.align(Alignment.TopEnd).padding(top = ListOffset, end = BookmarkListEnd)
        menu.isAtTop -> Modifier.align(Alignment.TopCenter).padding(top = ListOffset)
        else -> Modifier.align(Alignment.BottomCenter).padding(bottom = ListOffset)
      }
    ) {
      list?.let {
        // the two pages are the same in every language, and not turned around as the rest is
        OverPage(it.isAtLeft.takeIf { _ -> it.from is ReaderPanel.VerseMenu }) {
          BookmarkList(it.title, bookmarks, it.startsAt, isList, onChooseBookmark)
        }
      }
    }

    var places by remember { mutableStateOf<ReaderPanel.MemorizePlaces?>(null) }
    if (panel is ReaderPanel.MemorizePlaces) places = panel
    val isPlaces = panel is ReaderPanel.MemorizePlaces
    Panel(
      isPlaces, fadeIn(tween(ENTER_MS)), fadeOut(tween(EXIT_MS)),
      if (menu.isAtTop) {
        Modifier.align(Alignment.TopCenter).padding(top = ListOffset)
      } else {
        Modifier.align(Alignment.BottomCenter).padding(bottom = ListOffset)
      }
    ) {
      places?.let { OverPage(it.isAtLeft) { MemorizePlaceList(it.title, it.places, isPlaces) } }
    }

    val isViews = panel is ReaderPanel.PageViews
    Panel(
      isViews, fadeIn(tween(ENTER_MS)), fadeOut(tween(EXIT_MS)),
      Modifier.align(Alignment.TopEnd).padding(top = ListOffset, end = ViewListEnd)
    ) {
      FixedTextSize { PageViewList(pageView, isViews, onChooseView) }
    }

    // two of them, so that one slides out as the other slides in when the verse is on the other page
    TafsirSide(panel, isAtLeft = true, tafsir, tafsirScrolls, player, Modifier.align(AbsoluteAlignment.CenterLeft))
    TafsirSide(panel, isAtLeft = false, tafsir, tafsirScrolls, player, Modifier.align(AbsoluteAlignment.CenterRight))

    val isReciters = panel is ReaderPanel.Reciters
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1 else -1
    Panel(
      isReciters,
      slideInHorizontally(tween(ENTER_MS, easing = LinearOutSlowInEasing)) { it * towardsStart } +
        fadeIn(tween(ENTER_MS)),
      slideOutHorizontally(tween(EXIT_MS, easing = FastOutLinearInEasing)) { it * towardsStart } +
        fadeOut(tween(EXIT_MS)),
      Modifier.align(Alignment.CenterStart)
    ) {
      ReciterList(reciters, reciterId, isReciters, actions.chooseReciter)
    }

    Message(message, if (hasControls || (shown is ReaderPanel.VerseMenu && !shown.isAtTop)) 92.dp else 27.dp, Modifier.align(Alignment.BottomCenter))
  }
}

/** In the middle of the page on one side, or without a side where it's put. */
@Composable
private fun OverPage(isAtLeft: Boolean?, content: @Composable () -> Unit) {
  Box(if (isAtLeft != null) Modifier.fillMaxWidth() else Modifier) {
    Box(
      if (isAtLeft != null) {
        Modifier.fillMaxWidth(0.5f)
          .align(if (isAtLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
      } else {
        Modifier
      },
      contentAlignment = Alignment.Center
    ) {
      FixedTextSize(content)
    }
  }
}

@Composable
private fun TafsirSide(
  panel: ReaderPanel,
  isAtLeft: Boolean,
  tafsir: InlineTranslationState?,
  scrolls: Flow<Int>,
  player: PlayerState,
  modifier: Modifier
) {
  val isOpen = panel is ReaderPanel.Tafsir && panel.isAtLeft == isAtLeft
  var title by remember { mutableStateOf("") }
  if (panel is ReaderPanel.Tafsir) title = panel.title
  val outwards = if (isAtLeft) -1 else 1
  Panel(
    isOpen,
    slideInHorizontally(tween(ENTER_MS, easing = LinearOutSlowInEasing)) { it * outwards } +
      fadeIn(tween(ENTER_MS)),
    slideOutHorizontally(tween(EXIT_MS, easing = FastOutLinearInEasing)) { it * outwards } +
      fadeOut(tween(EXIT_MS)),
    modifier
  ) {
    TafsirPanel(title, tafsir, player, isOpen, scrolls)
  }
}

@Composable
private fun Panel(
  isOpen: Boolean,
  enter: EnterTransition,
  exit: ExitTransition,
  modifier: Modifier,
  content: @Composable () -> Unit
) {
  AnimatedVisibility(isOpen, modifier, enter, exit) { content() }
}

/**
 * The bars have a fixed height, so that they cover as little of the page as they can. Their text is
 * sized for it, and would be cut off if it grew with the TV's own setting for larger text.
 */
@Composable
internal fun FixedTextSize(content: @Composable () -> Unit) {
  val density = LocalDensity.current
  CompositionLocalProvider(
    LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1f)), content = content
  )
}

internal suspend fun withFrame() = withFrameNanos { }

/** Runs again if a panel is reopened while it's still sliding away. */
@Composable
private fun InitialFocus(isOpen: Boolean, requester: () -> FocusRequester) {
  LaunchedEffect(isOpen) {
    if (isOpen) {
      // a panel that's closing gives up the focus first, which would otherwise take it from this one
      withFrame()
      requester().requestFocus()
    }
  }
}

@Composable
private fun InfoBar(
  title: String,
  subtitle: String,
  buttons: List<PanelButton>,
  isOpen: Boolean,
  isAtTop: Boolean,
  tag: String,
  firstFocus: String,
  requester: (String) -> FocusRequester
) {
  Row(
    modifier = Modifier
      .padding(horizontal = PanelMargin, vertical = 12.dp)
      .fillMaxWidth()
      .height(74.dp)
      .background(BarColor, PanelShape)
      // the side towards the edge of the screen is the one that a TV can cut off
      .padding(horizontal = PanelPadding)
      // at the bottom, the name of a button is the last thing in it, and has to stay inside of the safe area
      .padding(top = if (isAtTop) 15.dp else 3.dp, bottom = if (isAtTop) 5.dp else 17.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(Modifier.weight(1f)) {
      Label(title, 19, weight = FontWeight.SemiBold)
      Label(subtitle, 14.5, SecondaryTextColor)
    }
    ButtonRow(buttons, isOpen, firstFocus, requester)
  }
}

@Composable
private fun ButtonRow(
  buttons: List<PanelButton>,
  isOpen: Boolean,
  firstFocus: String,
  requester: (String) -> FocusRequester
) {
  // coming back from the other bar returns to the button that was left, and until one was left a row
  // sends any focus, even one meant for another of its buttons, to its first
  val first = buttons.firstOrNull { it.tag == firstFocus } ?: buttons.first()
  Row(
    modifier = Modifier.focusRestorer(requester(first.tag)).focusGroup(),
    horizontalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    buttons.forEach { button ->
      IconButton(button, isOpen, Modifier.focusRequester(requester(button.tag)))
    }
  }
}

/** Its name shows under it only while it has the focus, over the space of its neighbours. */
@Composable
private fun IconButton(button: PanelButton, isOpen: Boolean, modifier: Modifier) {
  var isFocused by remember { mutableStateOf(false) }
  Column(Modifier.size(54.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    FocusButton(
      tag = button.tag,
      isOpen = isOpen,
      onClick = button.onClick,
      shape = CircleShape,
      modifier = modifier.fillMaxWidth().height(36.dp).semantics {
        contentDescription = button.label
        selected = button.isOn
      },
      padding = PaddingValues(0.dp),
      onFocus = { isFocused = it },
      restingColor = if (button.isOn) OnColor else TextColor
    ) { color, scale ->
      Icon(button.icon.painter(), null, Modifier.size(25.dp).scale(scale), color)
    }
    AnimatedVisibility(
      isFocused,
      // Arabic letters can reach a little further down than the line that they're on
      Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true),
      enter = fadeIn(tween(FOCUS_MS)),
      exit = fadeOut(tween(FOCUS_MS))
    ) {
      // the button already says its name to screen readers
      Label(
        button.label, 14,
        modifier = Modifier.testTag("button_name").semantics { hideFromAccessibility() },
        lineHeight = 1.25f
      )
    }
  }
}

@Composable
private fun PlayerBar(
  player: PlayerState,
  reciter: String,
  actions: PlayerActions,
  isOpen: Boolean,
  firstFocus: String,
  requester: (String) -> FocusRequester
) {
  fun isHere(tag: String) = tag == TAG_RECITER || tag in playerTags(player)
  var focusedName by remember { mutableStateOf<String?>(null) }
  var lastFocusedTag by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(player::class) {
    // the button that had the focus can go away, as when the recitation is stopped
    if (isOpen && lastFocusedTag != null && lastFocusedTag !in playerTags(player)) {
      requester(TAG_PLAY).requestFocus()
    }
  }
  Row(
    modifier = Modifier
      .padding(start = PanelMargin, end = PanelMargin, bottom = 12.dp)
      .fillMaxWidth()
      .height(67.dp)
      .background(BarColor, PanelShape)
      .padding(start = PanelPadding, end = PanelPadding, top = 8.dp, bottom = 15.dp)
      .focusRestorer(requester(if (isHere(firstFocus)) firstFocus else TAG_PLAY))
      .focusGroup()
      .testTag("reader_controls"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    FocusButton(
      tag = TAG_RECITER,
      isOpen = isOpen,
      onClick = actions.showReciters,
      shape = CircleShape,
      modifier = Modifier.height(44.dp).widthIn(max = 330.dp).focusRequester(requester(TAG_RECITER)),
      padding = PaddingValues(horizontal = 12.dp)
    ) { color, scale ->
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Label(reciter, 18, color, FontWeight.SemiBold, Modifier.weight(1f, fill = false))
        Icon(rememberVectorPainter(QuranIcons.ExpandMore), null, Modifier.size(20.dp).scale(scale), color)
      }
    }

    // the buttons have no names on them, so this names the one that's focused
    val status = if (player is PlayerState.Loading) {
      player.percent?.let { stringResource(R.string.tv_downloading_percent, it) }
        ?: stringResource(CoreR.string.loading)
    } else {
      focusedName.orEmpty()
    }
    Label(
      status, 14.5, SecondaryTextColor,
      modifier = Modifier.weight(1f).testTag("player_status"),
      align = TextAlign.End
    )

    // players run left to right in every language, as the phone's does
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayerButtons(player, actions, isOpen, requester) { tag, name, isFocused ->
          if (isFocused) {
            focusedName = name
            lastFocusedTag = tag
          } else if (lastFocusedTag == tag) {
            focusedName = null
            lastFocusedTag = null
          }
        }
      }
    }
  }
}

/** The button to start on: [tag], unless it's one of the player's that isn't there now. */
internal fun buttonOrPlay(tag: String, player: PlayerState): String =
  if (tag in PLAYER_TAGS && tag !in playerTags(player)) TAG_PLAY else tag

private fun playerTags(player: PlayerState): List<String> = when (player) {
  is PlayerState.Stopped -> listOf(TAG_PLAY)
  is PlayerState.Loading -> listOf(TAG_STOP, TAG_PLAY)
  is PlayerState.Active -> PLAYER_TAGS
}

@Composable
private fun RowScope.PlayerButtons(
  player: PlayerState,
  actions: PlayerActions,
  isOpen: Boolean,
  requester: (String) -> FocusRequester,
  onFocus: (String, String, Boolean) -> Unit
) {
  @Composable
  fun button(
    tag: String,
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    value: String? = null,
    iconSize: Dp = 26.dp
  ) = PlayerButton(tag, icon, name, onClick, isOpen, onFocus, value, iconSize, Modifier.focusRequester(requester(tag)))

  if (player !is PlayerState.Stopped) {
    button(TAG_STOP, QuranIcons.Stop, stringResource(AudioBarR.string.audio_stop), actions.stop)
  }
  if (player is PlayerState.Active) {
    button(
      TAG_PREVIOUS, QuranIcons.FastRewind,
      stringResource(AudioBarR.string.audio_previous_ayah), actions.previousVerse
    )
  }
  // always here, so the focus stays on it when the others come and go
  val isPlaying = player is PlayerState.Active && player.isPlaying
  button(
    TAG_PLAY,
    if (isPlaying) QuranIcons.Pause else QuranIcons.PlayArrow,
    stringResource(if (isPlaying) AudioBarR.string.audio_pause else AudioBarR.string.audio_play),
    actions.playOrPause,
    iconSize = 31.dp
  )
  if (player is PlayerState.Active) {
    button(
      TAG_NEXT, QuranIcons.FastForward,
      stringResource(AudioBarR.string.audio_next_ayah), actions.nextVerse
    )
    button(
      TAG_REPEAT, QuranIcons.Repeat, stringResource(AudioBarR.string.audio_repeat), actions.changeRepeat,
      value = when (player.repeat) {
        0 -> null
        -1 -> stringResource(CoreR.string.infinity)
        else -> player.repeat.toString()
      }
    )
    button(
      TAG_SPEED, QuranIcons.Speed, stringResource(AudioBarR.string.audio_playback_speed), actions.changeSpeed,
      value = player.speed.takeIf { it != 1f }?.toString()
    )
    button(TAG_LISTEN, TvIcons.Headphones, stringResource(R.string.tv_listen), actions.listen)
  }
}

@Composable
private fun PlayerButton(
  tag: String,
  icon: ImageVector,
  name: String,
  onClick: () -> Unit,
  isOpen: Boolean,
  onFocus: (String, String, Boolean) -> Unit,
  value: String?,
  iconSize: Dp,
  modifier: Modifier
) {
  FocusButton(
    tag = tag,
    isOpen = isOpen,
    onClick = onClick,
    shape = CircleShape,
    modifier = modifier
      .height(44.dp)
      .widthIn(min = 44.dp)
      .semantics {
        contentDescription = name
        value?.let { stateDescription = it }
      },
    padding = PaddingValues(horizontal = if (value == null) 0.dp else 10.dp),
    onFocus = { onFocus(tag, name, it) },
    contentKey = name
  ) { color, scale ->
    Row(
      modifier = Modifier.animateContentSize(tween(FOCUS_MS)),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      Icon(rememberVectorPainter(icon), null, Modifier.size(iconSize).scale(scale), color)
      if (value != null) Label(value, 14, color, FontWeight.SemiBold)
    }
  }
}

/** Gapless and gapped are beside the names, so that they're one press away from any of them. */
@Composable
private fun ReciterList(
  reciters: List<QariItem>,
  selectedId: Int,
  isOpen: Boolean,
  onChoose: (QariItem) -> Unit
) {
  val groups = remember(reciters) { reciters.grouped() }
  val isSelectedGapped = reciters.firstOrNull { it.id == selectedId }?.isGapless == false
  var isGapped by remember { mutableStateOf(isSelectedGapped) }
  val shownGroup = remember { FocusRequester() }
  val names = remember { FocusRequester() }
  Row(
    modifier = Modifier
      .padding(start = PanelMargin, top = 12.dp, bottom = 12.dp)
      .width(530.dp)
      .fillMaxHeight()
      .background(PanelColor, PanelShape)
      .testTag("reciter_list")
  ) {
    Column(
      modifier = Modifier
        .width(160.dp)
        .fillMaxHeight()
        .background(GroupsColor, GroupsShape)
        .padding(start = 10.dp, end = 10.dp, top = 52.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      groups.forEach { group ->
        val isShown = group.isGapped == isGapped
        FocusButton(
          tag = if (group.isGapped) "reciters_gapped" else "reciters_gapless",
          isOpen = isOpen && reciters.isNotEmpty(),
          onClick = { names.requestFocus() },
          shape = ButtonShape,
          modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .background(if (isShown) ShownGroupColor else Color.Transparent, ButtonShape)
            .then(if (isShown) Modifier.focusRequester(shownGroup) else Modifier)
            .focusProperties {
              start = FocusRequester.Cancel
              end = names
              // the nearest one below or above would be a name
              if (group.isGapped) down = FocusRequester.Cancel else up = FocusRequester.Cancel
            }
            .semantics { this.selected = isShown },
          padding = PaddingValues(horizontal = 12.dp),
          onFocus = { isFocused -> if (isFocused) isGapped = group.isGapped },
          restingColor = if (isShown) TextColor else SecondaryTextColor
        ) { color, _ ->
          Label(
            stringResource(if (group.isGapped) QariListR.string.qarilist_gapped else QariListR.string.qarilist_gapless),
            17, color, FontWeight.Medium, Modifier.fillMaxWidth()
          )
        }
      }
    }
    Column(Modifier.weight(1f).padding(start = 10.dp, end = 10.dp, top = 17.dp, bottom = 15.dp)) {
      Label(
        stringResource(QariListR.string.qarilist_select_qari), 19, weight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
      )
      // each group starts from its own place in the list
      if (reciters.isNotEmpty()) key(isGapped) {
        ReciterNames(groups.first { it.isGapped == isGapped }, selectedId, isOpen, names, shownGroup, onChoose)
      }
    }
  }
  LaunchedEffect(isOpen, reciters.isNotEmpty()) {
    if (isOpen && reciters.isNotEmpty()) {
      isGapped = isSelectedGapped
      withFrame()
      names.requestFocus()
    }
  }
}

@Composable
private fun ReciterNames(
  group: ReciterGroup,
  selectedId: Int,
  isOpen: Boolean,
  names: FocusRequester,
  shownGroup: FocusRequester,
  onChoose: (QariItem) -> Unit
) {
  // where the focus comes back to from the groups
  var current by remember {
    mutableIntStateOf(group.reciters.indexOfFirst { it.id == selectedId }.coerceAtLeast(0))
  }
  val listState = rememberLazyListState((current - 2).coerceAtLeast(0))
  LazyColumn(state = listState, modifier = Modifier.focusGroup()) {
    itemsIndexed(group.reciters, key = { _, reciter -> reciter.id }) { index, reciter ->
      val isSelected = reciter.id == selectedId
      FocusButton(
        tag = (if (group.isGapped) "gapped_" else "reciter_") + reciter.id,
        isOpen = isOpen,
        onClick = { onChoose(reciter) },
        shape = ButtonShape,
        modifier = Modifier
          .fillMaxWidth()
          .height(46.dp)
          .then(if (index == current) Modifier.focusRequester(names) else Modifier)
          .focusProperties {
            start = shownGroup
            if (index == 0) up = FocusRequester.Cancel
            if (index == group.reciters.lastIndex) down = FocusRequester.Cancel
          }
          .semantics { this.selected = isSelected },
        padding = PaddingValues(horizontal = 12.dp),
        onFocus = { isFocused -> if (isFocused) current = index }
      ) { color, _ ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Label(reciter.name, 17, color, modifier = Modifier.weight(1f))
          if (isSelected) Icon(rememberVectorPainter(QuranIcons.Check), null, Modifier.size(22.dp), color)
        }
      }
    }
  }
}

@Composable
internal fun Message(message: String?, bottom: Dp, modifier: Modifier) {
  var shown by remember { mutableStateOf("") }
  if (message != null) shown = message
  AnimatedVisibility(message != null, modifier, fadeIn(tween(ENTER_MS)), fadeOut(tween(EXIT_MS))) {
    Label(
      shown, 18,
      maxLines = 3,
      align = TextAlign.Center,
      modifier = Modifier
        .padding(horizontal = 48.dp)
        .padding(bottom = bottom)
        .background(PanelColor, PanelShape)
        .padding(horizontal = 20.dp, vertical = 12.dp)
        .testTag("reader_message")
    )
  }
}

/** The focused button is the only bright thing on the panels, which shows from across a room. */
@Composable
internal fun FocusButton(
  tag: String,
  isOpen: Boolean,
  onClick: () -> Unit,
  shape: Shape,
  modifier: Modifier,
  padding: PaddingValues,
  onFocus: (Boolean) -> Unit = {},
  contentKey: Any? = null,
  restingColor: Color = TextColor,
  focusedColor: Color = FocusedColor,
  focusedTextColor: Color = FocusedTextColor,
  content: @Composable (Color, Float) -> Unit
) {
  val interactions = remember { MutableInteractionSource() }
  val isFocused by interactions.collectIsFocusedAsState()
  val background by animateColorAsState(
    if (isFocused) focusedColor else focusedColor.copy(alpha = 0f), tween(FOCUS_MS), label = "background"
  )
  val color by animateColorAsState(
    if (isFocused) focusedTextColor else restingColor, tween(FOCUS_MS), label = "color"
  )
  val scale by animateFloatAsState(if (isFocused) 1.1f else 1f, tween(FOCUS_MS), label = "scale")
  val currentOnFocus by rememberUpdatedState(onFocus)
  LaunchedEffect(isFocused, contentKey) { currentOnFocus(isFocused) }
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .testTag(tag)
      // after a click with a mouse, buttons otherwise refuse the remote's focus
      .focusProperties { canFocus = isOpen }
      .background(background, shape)
      .clickable(
        interactionSource = interactions,
        indication = null,
        enabled = isOpen,
        role = Role.Button,
        onClick = onClick
      )
      .padding(padding)
  ) {
    content(color, scale)
  }
}

@Composable
internal fun Label(
  text: String,
  size: Number,
  color: Color = TextColor,
  weight: FontWeight = FontWeight.Normal,
  modifier: Modifier = Modifier,
  maxLines: Int = 1,
  align: TextAlign = TextAlign.Unspecified,
  lineHeight: Float = 1.3f
) {
  Text(
    text,
    modifier,
    color = color,
    fontSize = size.toFloat().sp,
    fontWeight = weight,
    lineHeight = (size.toFloat() * lineHeight).sp,
    textAlign = align,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis
  )
}

@Composable
internal fun PanelIcon.painter(): Painter = when (this) {
  is PanelIcon.Vector -> rememberVectorPainter(image)
  is PanelIcon.Resource -> painterResource(id)
}
