package com.quran.labs.androidquran.tv

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.startup.Initializer
import com.quran.labs.androidquran.data.Constants
import com.quran.mobile.feature.pagetheme.PageThemeConstants

/**
 * Starts the app with settings and screens that suit a TV. Runs before the application reads its settings, and
 * never replaces a choice that was already made.
 */
class TvDefaults : Initializer<Unit> {
  override fun create(context: Context) {
    apply(PreferenceManager.getDefaultSharedPreferences(context))
    val application = context.applicationContext as Application
    application.registerActivityLifecycleCallbacks(TvScreens())
    TvPlayback(application).start()
  }

  override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()

  companion object {
    const val PREF_LEFT_IS_NEXT = "tvLeftIsNext"
    private const val TRANSLATION_TEXT_SIZE = 20

    fun apply(prefs: SharedPreferences) = prefs.edit {
      fun default(key: String, value: Boolean) {
        if (!prefs.contains(key)) putBoolean(key, value)
      }

      fun default(key: String, value: String) {
        if (!prefs.contains(key)) putString(key, value)
      }

      fun default(key: String, value: Int) {
        if (!prefs.contains(key)) putInt(key, value)
      }
      default(Constants.PREF_DUAL_PAGE_ENABLED, true)
      default(Constants.PREF_PREFER_STREAMING, true)
      default(Constants.PREF_APP_THEME, Constants.THEME_DARK)
      default(Constants.PREF_PAGE_APPEARANCE, PageThemeConstants.PAGE_APPEARANCE_LIGHT)
      if (!prefs.contains(PageLook.PREF_NIGHT_DIM)) {
        putBoolean(PageLook.PREF_NIGHT_DIM, false)
        putInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS, PageLook.DRAWN_TEXT)
        putInt(Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS, 0)
      }
      // the names and numbers around two pages are too small for a TV, and the top bar has them
      default(Constants.PREF_OVERLAY_PAGE_INFO, false)
      if (!prefs.contains(PageView.PREF_WHOLE_PAGE)) {
        putBoolean(PageView.PREF_WHOLE_PAGE, false)
        // one page used to be smaller, without its names
        if (!prefs.getBoolean(Constants.PREF_DUAL_PAGE_ENABLED, true)) putBoolean(Constants.PREF_OVERLAY_PAGE_INFO, true)
      }
      default(Constants.PREF_TRANSLATION_TEXT_SIZE, TRANSLATION_TEXT_SIZE)
      default(PREF_LEFT_IS_NEXT, true)
    }
  }
}
