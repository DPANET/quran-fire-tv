package com.quran.labs.androidquran.tv

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.startup.Initializer
import com.quran.labs.androidquran.data.Constants
import com.quran.mobile.feature.pagetheme.PageThemeConstants

/**
 * Starts the app with settings that suit a TV. Runs before the application reads its settings, and
 * never replaces a choice that was already made.
 */
class TvDefaults : Initializer<Unit> {
  override fun create(context: Context) {
    apply(PreferenceManager.getDefaultSharedPreferences(context))
  }

  override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()

  companion object {
    const val PREF_LEFT_IS_NEXT = "tvLeftIsNext"

    fun apply(prefs: SharedPreferences) = prefs.edit {
      fun default(key: String, value: Boolean) {
        if (!prefs.contains(key)) putBoolean(key, value)
      }

      fun default(key: String, value: String) {
        if (!prefs.contains(key)) putString(key, value)
      }
      default(Constants.PREF_DUAL_PAGE_ENABLED, true)
      default(Constants.PREF_PREFER_STREAMING, true)
      default(Constants.PREF_APP_THEME, Constants.THEME_DARK)
      default(Constants.PREF_PAGE_APPEARANCE, PageThemeConstants.PAGE_APPEARANCE_DARK)
      default(PREF_LEFT_IS_NEXT, true)
    }
  }
}
