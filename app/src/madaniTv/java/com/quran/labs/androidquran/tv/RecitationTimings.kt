package com.quran.labs.androidquran.tv

import android.content.Context
import com.quran.labs.androidquran.common.audio.qaris
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * Puts the ayah times that come with the app where the player looks for them. Reciters whose times aren't in the
 * app are left alone, and the player downloads theirs. A corrected file needs a new name, as one that is already
 * there stays.
 */
object RecitationTimings {
  const val ASSETS = "timings"

  fun installAll(context: Context, audioDirectory: String) =
    qaris().forEach { qari -> qari.db?.let { install(context, audioDirectory + qari.path, it) } }

  @Synchronized
  fun install(context: Context, folder: String, name: String) {
    val file = File(folder, "$name.db")
    if (file.exists() || "$name.db" !in context.assets.list(ASSETS).orEmpty()) return
    // a half-written file must never be taken for a whole one
    val partial = File(folder, "$name.db.part")
    try {
      file.parentFile?.mkdirs()
      context.assets.open("$ASSETS/$name.db").use { from -> partial.outputStream().use { from.copyTo(it) } }
      if (!partial.renameTo(file)) partial.delete()
    } catch (e: IOException) {
      Timber.e(e, "can't write the times of %s", name)
      partial.delete()
    }
  }
}
