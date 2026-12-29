package com.quran.labs.androidquran.tv

import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.audio.Qari
import com.quran.labs.androidquran.service.util.DownloadStarter
import com.quran.mobile.common.download.Downloader
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

/**
 * The suras that a reciter hasn't recorded, which the phone app has no notion of. They mustn't be
 * asked for: MP3Quran answers with another reciter's voice.
 */
object MissingSuras {
  private val byReciter = mapOf(
    1022 to setOf(33, 37, 40, 46),
    1023 to setOf(9, 14, 16, 17, 23, 24, 33)
  )

  fun of(reciter: Int): Set<Int> = byReciter[reciter].orEmpty()

  /** Where to stop when [end] is in or after a missing sura. [start] mustn't be in one itself. */
  fun endBefore(reciter: Int, start: SuraAyah, end: SuraAyah, quranInfo: QuranInfo): SuraAyah {
    val missing = of(reciter).filter { it in start.sura..end.sura }.minOrNull() ?: return end
    return SuraAyah(missing - 1, quranInfo.getNumberOfAyahs(missing - 1))
  }
}

/** Leaves out what can't be downloaded, as the first sura that fails would end the whole download. */
@ContributesBinding(AppScope::class, replaces = [DownloadStarter::class])
class TvDownloader @Inject constructor(private val phone: DownloadStarter) : Downloader by phone {
  override fun downloadCompleteSuras(qari: Qari, suras: List<Int>, downloadDatabase: Boolean) {
    // with nothing left there would be no answer at all, and the failure at least shows a message
    val available = (suras - MissingSuras.of(qari.id)).ifEmpty { suras }
    phone.downloadCompleteSuras(qari, available, downloadDatabase)
  }
}
