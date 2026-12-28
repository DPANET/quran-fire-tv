package com.quran.labs.androidquran.tv

import android.content.Intent
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.util.QuranSettings
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Opens the reader on a TV screen, and presses the buttons of its remote. */
@Config(application = TestApplication::class, qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch-dpad")
@RunWith(RobolectricTestRunner::class)
abstract class TvReaderTestBase {
  @get:Rule val compose = createEmptyComposeRule()

  protected val context = ApplicationProvider.getApplicationContext<TestApplication>()
  protected lateinit var controller: ActivityController<TvReaderActivity>
  protected val reader: TvReaderActivity get() = controller.get()

  @Before
  fun setUp() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    prefs.edit().clear().commit()
    TvDefaults.apply(prefs)
  }

  @After
  fun tearDown() {
    if (::controller.isInitialized) controller.close()
    QuranSettings.setInstance(null)
  }

  protected fun open(page: Int) {
    val intent = Intent(context, TvReaderActivity::class.java).putExtra("page", page)
    controller = Robolectric.buildActivity(TvReaderActivity::class.java, intent).setup()
    settle()
  }

  protected fun press(key: Int) {
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
    settle()
    reader.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    settle()
  }

  protected fun back() {
    reader.onBackPressedDispatcher.onBackPressed()
    settle()
  }

  protected fun waitFor(millis: Long) {
    shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
    settle()
  }

  protected fun settle() {
    shadowOf(Looper.getMainLooper()).idle()
    compose.waitForIdle()
  }
}
