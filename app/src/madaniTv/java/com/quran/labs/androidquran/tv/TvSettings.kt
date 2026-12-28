package com.quran.labs.androidquran.tv

import android.view.KeyEvent
import android.view.View
import android.widget.SeekBar
import androidx.preference.CheckBoxPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.children
import androidx.recyclerview.widget.RecyclerView
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.ui.fragment.AboutFragment
import com.quran.labs.androidquran.ui.fragment.QuranSettingsFragment
import com.quran.labs.androidquran.ui.preference.SeekBarPreference

/** Takes out the settings that mean nothing on a TV, and makes the rest work with a remote. */
object TvSettings {
  private val phoneSettings = listOf(
    Constants.PREF_LOCK_ORIENTATION,
    Constants.PREF_LANDSCAPE_ORIENTATION,
    Constants.PREF_USE_VOLUME_KEY_NAV,
  )

  fun adapt(fragment: PreferenceFragmentCompat) {
    when (fragment) {
      is QuranSettingsFragment -> {
        phoneSettings.forEach { fragment.findPreference<Preference>(it)?.isVisible = false }
        // sends and opens backup files, which needs apps that a TV doesn't have
        fragment.findPreference<Preference>(fragment.getString(R.string.prefs_advanced_path))?.isVisible = false
        addDirection(fragment)
      }
      // a TV may have no browser, and opening a link would then end the app. The names stay.
      is AboutFragment -> removeLinks(fragment.preferenceScreen)
    }
    fragment.listView.addOnChildAttachStateChangeListener(SliderKeys(fragment))
  }

  private fun addDirection(fragment: PreferenceFragmentCompat) {
    val group = fragment.findPreference<PreferenceGroup>(Constants.PREF_READING_CATEGORY) ?: return
    if (fragment.findPreference<Preference>(TvDefaults.PREF_LEFT_IS_NEXT) != null) return
    group.addPreference(CheckBoxPreference(fragment.requireContext()).apply {
      key = TvDefaults.PREF_LEFT_IS_NEXT
      setTitle(R.string.tv_left_is_next)
      setSummary(R.string.tv_left_is_next_summary)
      setDefaultValue(true)
      isIconSpaceReserved = false
      order = 0
    })
  }

  private fun removeLinks(group: PreferenceGroup) {
    group.children.forEach {
      it.intent = null
      if (it is PreferenceGroup) removeLinks(it)
    }
  }

  /** The phone's sliders only save what a finger did, so a remote's change would be lost. */
  private class SliderKeys(
    private val fragment: PreferenceFragmentCompat
  ) : RecyclerView.OnChildAttachStateChangeListener {
    override fun onChildViewAttachedToWindow(view: View) {
      val slider = view.findViewById<SeekBar>(R.id.seekbar) ?: return
      slider.isFocusable = false
      view.isFocusable = true
      view.setOnKeyListener { _, key, event ->
        val step = when (key) {
          KeyEvent.KEYCODE_DPAD_LEFT -> -1
          KeyEvent.KEYCODE_DPAD_RIGHT -> 1
          else -> return@setOnKeyListener false
        } * if (slider.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1 else 1
        if (event.action == KeyEvent.ACTION_DOWN) {
          // smaller than this can't be read
          slider.progress = (slider.progress + step).coerceIn(SMALLEST_TEXT, slider.max)
          preferenceOf(view)?.onStopTrackingTouch(slider)
        }
        true
      }
    }

    override fun onChildViewDetachedFromWindow(view: View) = Unit

    private fun preferenceOf(view: View): SeekBarPreference? {
      val positions = fragment.listView.adapter as? PreferenceGroup.PreferencePositionCallback ?: return null
      val position = fragment.listView.getChildAdapterPosition(view)
      return sliders(fragment.preferenceScreen).firstOrNull { positions.getPreferenceAdapterPosition(it) == position }
    }

    private fun sliders(group: PreferenceGroup): Sequence<SeekBarPreference> = group.children.flatMap {
      if (it is PreferenceGroup) sliders(it) else sequenceOf(it).filterIsInstance<SeekBarPreference>()
    }
  }

  private const val SMALLEST_TEXT = 10
}
