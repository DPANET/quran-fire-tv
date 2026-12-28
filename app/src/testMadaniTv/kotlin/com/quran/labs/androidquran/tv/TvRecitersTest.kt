package com.quran.labs.androidquran.tv

import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.qaris
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/** The list of reciters: a mistake here would only show once someone plays or downloads one. */
@Config(application = TestApplication::class, sdk = [34])
@RunWith(RobolectricTestRunner::class)
class TvRecitersTest {
  @get:Rule val folder = TemporaryFolder()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val added = qaris().filter { it.id > 1000 }

  @Test
  fun `the original reciters stay, and twelve are added`() {
    assertThat(qaris().map { it.id }).containsAtLeast(0, 1, 2)
    assertThat(added).hasSize(12)
    assertThat(added.none { it.isGapless || it.hasGaplessAlternative }).isTrue()
  }

  @Test
  fun `no two reciters share a name, an address or a folder`() {
    assertThat(names()).containsNoDuplicates()
    assertThat(qaris().map { it.url }).containsNoDuplicates()
    assertThat(qaris().map { it.path }).containsNoDuplicates()
  }

  @Test
  @Config(qualifiers = "ar")
  fun `every reciter has an Arabic name`() {
    names().forEach { assertThat(it).matches(Regex(".*\\p{InArabic}.*").toPattern()) }
    names().forEach { assertThat(it).doesNotContainMatch("[A-Za-z]") }
    assertThat(names()).containsNoDuplicates()
  }

  @Test
  fun `no two downloads share a key`() {
    // DownloadStarter joins the reciter's id and the sura: 1 and 12 would be the same as 11 and 2
    val keys = qaris().flatMap { qari -> (1..114).map { "${qari.id}$it" } }
    assertThat(keys).containsNoDuplicates()
  }

  @Test
  fun `the first and last ayahs have the address the library uses`() {
    val formats = added.map { audioUtils().getQariUrl(QariItem.fromQari(context, it), "mp3") }
    formats.forEach {
      assertThat(it).matches("https://(mirrors\\.quranicaudio\\.com/everyayah|everyayah\\.com/data)/[^/]+/%03d%03d\\.mp3")
      assertThat(it.format(Locale.US, 1, 1)).endsWith("/001001.mp3")
      assertThat(it.format(Locale.US, 2, 286)).endsWith("/002286.mp3")
      assertThat(it.format(Locale.US, 114, 6)).endsWith("/114006.mp3")
    }
  }

  @Test
  fun `a downloaded sura is found, and a missing ayah is noticed`() {
    val root = folder.newFolder()
    val last = File(root, "112/4.mp3")
    (1..4).map { File(root, "112/$it.mp3") }.forEach {
      it.parentFile!!.mkdirs()
      it.writeText("audio")
    }
    assertThat(hasSura112(root)).isTrue()
    last.delete()
    assertThat(hasSura112(root)).isFalse()
  }

  private fun hasSura112(root: File) = audioUtils().haveAllFiles(
    "$root/%d/%d.mp3", root.path, SuraAyah(112, 1), SuraAyah(112, 4), false, listOf("mp3")
  )

  private fun names() = qaris().map { context.getString(it.nameResource) }

  private fun audioUtils(): AudioUtils {
    val pages = FakePageProvider(qaris())
    @Suppress("DEPRECATION")
    val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    val screen = QuranScreenInfo(context, display, pages.getPageSizeCalculator(DisplaySize(0, 0)))
    return AudioUtils(QuranInfo(MadaniDataSource()), QuranFileUtils(context, pages, screen), QariUtil(pages))
  }
}
