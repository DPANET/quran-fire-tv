package com.quran.labs.androidquran.tv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.TextView
import android.widget.Toast
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.util.ToastCompat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.Locale

/** Android can hold on to a message's context: with the reader's, its page pictures stay in memory. */
@Config(application = TestApplication::class, sdk = [29, 34])
@RunWith(RobolectricTestRunner::class)
class TvMessagesTest {
  private val screen = Robolectric.buildActivity(Activity::class.java).setup().get()

  @Test
  fun `a message does not hold on to the screen that shows it`() {
    val toast = ToastCompat.makeText(screen, "message", Toast.LENGTH_SHORT)

    assertThat(holdsAScreen(ReflectionHelpers.getField(toast, "mContext"))).isFalse()
    @Suppress("DEPRECATION")
    toast.view?.let { view ->
      assertThat(holdsAScreen(view.context)).isFalse()
      assertThat(view.findViewById<TextView>(R.id.message).text.toString()).isEqualTo("message")
    }
  }

  @Test
  @Config(sdk = [29])
  fun `a message is in the language of its screen`() {
    val arabic = screen.resources.configuration.apply { setLocale(Locale("ar")) }
    val arabicScreen = screen.createConfigurationContext(arabic)

    val toast = ToastCompat.makeText(arabicScreen, R.string.quran_juz2, Toast.LENGTH_SHORT)

    @Suppress("DEPRECATION")
    val shown = toast.view!!.findViewById<TextView>(R.id.message).text.toString()
    assertThat(shown).isEqualTo(arabicScreen.getString(R.string.quran_juz2))
    assertThat(shown).isNotEqualTo(screen.applicationContext.getString(R.string.quran_juz2))
  }

  private fun holdsAScreen(context: Context): Boolean =
    generateSequence(context) { (it as? ContextWrapper)?.baseContext }.any { it is Activity }
}
