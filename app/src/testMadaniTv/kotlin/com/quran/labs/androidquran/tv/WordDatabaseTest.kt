package com.quran.labs.androidquran.tv

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranFileManager
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.mobile.mapper.imlaei.data.ImlaeiUthmaniDatabaseProvider
import com.quran.mobile.mapper.imlaei.data.ImlaeiUthmaniMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Proxy

@Config(application = TestApplication::class, sdk = [34])
@RunWith(RobolectricTestRunner::class)
class WordDatabaseTest {
  @get:Rule val folder = TemporaryFolder()

  /** The reader loads several pages at once, and all of them want this file on the first run. */
  @Test
  fun `pages that load during the first copy wait for it`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<TestApplication>()
    val directory = folder.newFolder()
    val files = Proxy.newProxyInstance(
      javaClass.classLoader, arrayOf(QuranFileManager::class.java)
    ) { _, method, args ->
      when (method.name) {
        "databaseDirectory" -> directory
        "copyFromAssetsRelative" -> copySlowly(context, args[0] as String, File(directory, args[1] as String))
        else -> error("unexpected ${method.name}")
      }
    } as QuranFileManager
    val mapper = ImlaeiUthmaniMapper(ImlaeiUthmaniDatabaseProvider(context, files))

    val pages = (0 until 6).map {
      async(Dispatchers.IO) {
        delay(it * 40L)
        mapper.mapWords(SuraAyah(2, 1), SuraAyah(2, 5))
      }
    }.awaitAll()

    assertThat(pages.first()).isNotEmpty()
    pages.forEach { assertThat(it).isEqualTo(pages.first()) }
  }

  private fun copySlowly(context: TestApplication, asset: String, target: File) {
    val bytes = context.assets.open(asset).use { it.readBytes() }
    target.outputStream().use { output ->
      bytes.toList().chunked(bytes.size / 4 + 1).forEach {
        output.write(it.toByteArray())
        output.flush()
        Thread.sleep(60)
      }
    }
  }
}
