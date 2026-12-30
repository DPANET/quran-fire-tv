package com.quran.labs.androidquran.tv

import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.qaris
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.labs.androidquran.data.TimingRepository
import com.quran.labs.androidquran.database.SuraTimingDatabaseHandler
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import kotlinx.coroutines.runBlocking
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
  private val added = qaris().filter { it.id in 1001..1999 }

  @Test
  fun `the original reciters stay, and thirty-one are added`() {
    assertThat(qaris().map { it.id }).containsAtLeast(0, 1, 2)
    assertThat(added).hasSize(31)
    assertThat(added.all { it.isGapless && !it.hasGaplessAlternative }).isTrue()
  }

  @Test
  fun `no two reciters share a name, an address or a folder`() {
    assertThat(names(isGapless = true)).containsNoDuplicates()
    assertThat(names(isGapless = false)).containsNoDuplicates()
    assertThat(names().filter { "(" in it }).isEmpty()
    assertThat(qaris().map { it.url }).containsNoDuplicates()
    assertThat(qaris().map { it.path }).containsNoDuplicates()
  }

  @Test
  @Config(qualifiers = "ar")
  fun `every reciter has an Arabic name`() {
    names().forEach { assertThat(it).matches(Regex(".*\\p{InArabic}.*").toPattern()) }
    names().forEach { assertThat(it).doesNotContainMatch("[A-Za-z(]") }
    assertThat(names(isGapless = true)).containsNoDuplicates()
    assertThat(names(isGapless = false)).containsNoDuplicates()
  }

  @Test
  fun `no two downloads share a key`() {
    // DownloadStarter joins the reciter's id and the sura: 1 and 12 would be the same as 11 and 2
    val keys = qaris().flatMap { qari -> (1..114).map { "${qari.id}$it" } }
    assertThat(keys).containsNoDuplicates()
  }

  @Test
  fun `the first and last suras have the address the library uses`() {
    added.map { audioUtils().getQariUrl(QariItem.fromQari(context, it), "mp3") }.forEach {
      assertThat(it).matches("https://cdn\\.mp3quran\\.net/audio/[a-z-]+/r\\d/%03d\\.mp3")
      assertThat(it.format(Locale.US, 1)).endsWith("/001.mp3")
      assertThat(it.format(Locale.US, 114)).endsWith("/114.mp3")
    }
  }

  @Test
  fun `a downloaded sura is found, and a missing one is noticed`() {
    val root = folder.newFolder()
    val sura = File(root, "112.mp3").apply { writeText("audio") }
    assertThat(hasSura112(root)).isTrue()
    sura.delete()
    assertThat(hasSura112(root)).isFalse()
  }

  @Test
  fun `the app has the time of every ayah, in order`(): Unit = runBlocking {
    val root = folder.newFolder().path + File.separator
    RecitationTimings.installAll(context, root)
    val info = QuranInfo(MadaniDataSource())
    added.forEach { qari ->
      val path = audioUtils().getQariDatabasePathIfGapless(QariItem.fromQari(context, qari))!!
      val file = File(root + qari.path, File(path).name)
      assertWithMessage(qari.path).that(file.exists()).isTrue()
      ((1..114) - MissingSuras.of(qari.id)).forEach { sura ->
        val times = TimingRepository().timings(file.path, sura).ayahTimings
        val ayahs = (1..info.getNumberOfAyahs(sura)).map { times[it, -1] }
        assertWithMessage("${qari.path} $sura").that(ayahs).isInStrictOrder()
        assertThat(ayahs.first()).isAtLeast(0)
        // the end of the sura, which stops the last ayah from running into the next one
        assertThat(times[999, -1]).isGreaterThan(ayahs.last())
      }
      SuraTimingDatabaseHandler.clearDatabaseHandlerIfExists(file.path)
    }
  }

  @Test
  fun `times that are already there stay, and reciters without any are left alone`() {
    val root = folder.newFolder().path + File.separator
    val there = File(root + added.first().path, "${added.first().db}.db")
    there.parentFile!!.mkdirs()
    there.writeText("already there")
    RecitationTimings.installAll(context, root)
    assertThat(there.readText()).isEqualTo("already there")
    // the original's two download theirs, as before
    qaris().filter { it.id < 1000 }.forEach { assertThat(File(root + it.path).exists()).isFalse() }
    assertThat(File(root).walk().none { it.name.endsWith(".part") }).isTrue()
  }

  @Test
  fun `two reciters lack suras`() {
    assertThat(qaris().filter { MissingSuras.of(it.id).isNotEmpty() }.map { it.path })
      .containsExactly("mp3quran_ahmad_hudhayfi", "mp3quran_ahmad_humaid")
  }

  @Test
  fun `a range ends before a sura that the reciter lacks`() {
    val info = QuranInfo(MadaniDataSource())
    val end = SuraAyah(33, 6)
    assertThat(MissingSuras.endBefore(1022, SuraAyah(32, 21), end, info)).isEqualTo(SuraAyah(32, 30))
    assertThat(MissingSuras.endBefore(1021, SuraAyah(32, 21), end, info)).isEqualTo(end)
    assertThat(MissingSuras.endBefore(1022, SuraAyah(34, 1), SuraAyah(34, 9), info)).isEqualTo(SuraAyah(34, 9))
  }

  @Test
  fun `reciters are sorted by name, wherever their recitation is from`() {
    fun sorted(language: String, vararg names: String) = names
      .mapIndexed { id, name ->
        // the first one has a file for each verse
        val db = if (id == 0) null else "times"
        QariItem(id, name, url = "", path = "", hasGaplessAlternative = false, db = db)
      }
      .sortedByName(Locale(language)).map { it.name }
    assertThat(sorted("en", "Abdullah Basfar", "Yasser Ad-Dussary", "Abdullah Al-Juhany", "Ali Jaber"))
      .containsExactly("Abdullah Al-Juhany", "Abdullah Basfar", "Ali Jaber", "Yasser Ad-Dussary").inOrder()
    assertThat(sorted("ar", "عبد الله بصفر", "ياسر الدوسري", "بندر بليلة", "أحمد الحذيفي"))
      .containsExactly("أحمد الحذيفي", "بندر بليلة", "عبد الله بصفر", "ياسر الدوسري").inOrder()
  }

  private fun hasSura112(root: File) = audioUtils().haveAllFiles(
    "$root/%03d.mp3", root.path, SuraAyah(112, 1), SuraAyah(112, 4), true, listOf("mp3")
  )

  private fun names(isGapless: Boolean) =
    qaris().filter { (it.db != null) == isGapless }.map { context.getString(it.nameResource) }

  private fun names() = qaris().map { context.getString(it.nameResource) }

  private fun audioUtils(): AudioUtils {
    val pages = FakePageProvider(qaris())
    @Suppress("DEPRECATION")
    val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    val screen = QuranScreenInfo(context, display, pages.getPageSizeCalculator(DisplaySize(0, 0)))
    return AudioUtils(QuranInfo(MadaniDataSource()), QuranFileUtils(context, pages, screen), QariUtil(pages))
  }

  @Test
  fun `both groups are in the order of the names, and only those with one file for a sura are gapless`() {
    val reciters = qaris().map { QariItem.fromQari(context, it) }.sortedByName(Locale.ENGLISH)
    val (gapless, gapped) = reciters.grouped()
    assertThat(gapless.isGapped).isFalse()
    assertThat(gapped.isGapped).isTrue()
    assertThat(gapless.reciters).hasSize(33)
    assertThat(gapless.reciters).isEqualTo(reciters.filter { it.isGapless })
    assertThat(gapped.reciters).isEqualTo(reciters.filterNot { it.isGapless })
    assertThat(gapped.reciters).hasSize(21)
    // all but one are also in the first group, with the same name
    assertThat(gapped.reciters.map { it.name } - gapless.reciters.map { it.name }.toSet()).containsExactly("Abdullah Basfar")
    gapped.reciters.forEach { assertThat(it.url).matches("https://(everyayah\\.com/data|mirrors\\.quranicaudio\\.com/everyayah)/[^/]+/") }
  }
}
