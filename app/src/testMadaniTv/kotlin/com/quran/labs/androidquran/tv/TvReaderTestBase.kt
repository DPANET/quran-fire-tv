package com.quran.labs.androidquran.tv

import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.translation.Translation
import com.quran.labs.androidquran.dao.translation.TranslationItem
import com.quran.labs.androidquran.database.TranslationsDBAdapter
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.util.QuranSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.File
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

  /** Installs translations, as if they had been downloaded. Each verse has [words] words of text. */
  protected fun install(vararg names: String, words: Int = 12, language: String = "en") {
    val adapter = reader.tafsirPresenterFactory.part<TranslationVerseLoader>().part<TranslationsDBAdapter>()
    val directory = reader.quranFileUtils.getQuranDatabaseDirectory().apply { mkdirs() }
    // the app keeps these files open, so each test needs its own
    val files = names.associateWith { "${it}_${System.nanoTime()}.db" }
    names.forEach { name ->
      SQLiteDatabase.openOrCreateDatabase(File(directory, files.getValue(name)), null).use { database ->
        database.execSQL("create table verses(sura integer, ayah integer, text text)")
        for (ayah in 1..286) {
          val text = "$name of $ayah. " + "word ".repeat(words)
          database.execSQL("insert into verses values(2, ?, ?)", arrayOf<Any>(ayah, text))
        }
      }
    }
    val items = names.mapIndexed { index, name ->
      val id = index + 1
      TranslationItem(Translation(id, 1, 1, name, "", files.getValue(name), "", "", language, name), 1, id)
    }
    runBlocking { adapter.writeTranslationUpdates(items) }
    waitUntil { runBlocking { adapter.getTranslations().first().size == names.size } }
    waitFor(500)
  }

  private inline fun <reified T> Any.part(): T = javaClass.declaredFields
    .single { it.type == T::class.java }
    .apply { isAccessible = true }
    .get(this) as T

  protected fun waitUntil(condition: () -> Boolean) {
    repeat(100) {
      if (condition()) return
      Thread.sleep(20)
      settle()
    }
    throw AssertionError("Nothing happened")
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
