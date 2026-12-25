package com.glyphrstudio.mobile.feature.tutorial

import android.content.Context
import android.content.SharedPreferences

class TutorialStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isBannerDismissed(): Boolean = prefs.getBoolean(KEY_BANNER_DISMISSED, false)

    fun setBannerDismissed(dismissed: Boolean) {
        prefs.edit().putBoolean(KEY_BANNER_DISMISSED, dismissed).apply()
    }

    fun completedChapters(): Set<Int> {
        val raw = prefs.getStringSet(KEY_COMPLETED_CHAPTERS, emptySet()).orEmpty()
        return raw.mapNotNull { it.toIntOrNull() }.toSet()
    }

    fun setChapterCompleted(index: Int, done: Boolean) {
        val updated = prefs.getStringSet(KEY_COMPLETED_CHAPTERS, emptySet()).orEmpty().toMutableSet()
        val key = index.toString()
        if (done) {
            updated.add(key)
        } else {
            updated.remove(key)
        }
        prefs.edit().putStringSet(KEY_COMPLETED_CHAPTERS, updated).apply()
    }

    fun resetProgress() {
        prefs.edit()
            .remove(KEY_COMPLETED_CHAPTERS)
            .remove(KEY_BANNER_DISMISSED)
            .remove(KEY_DISMISSED_TIPS)
            .apply()
    }

    fun dismissedTips(): Set<String> =
        prefs.getStringSet(KEY_DISMISSED_TIPS, emptySet()).orEmpty().toSet()

    fun setTipDismissed(key: String, dismissed: Boolean) {
        val updated = prefs.getStringSet(KEY_DISMISSED_TIPS, emptySet()).orEmpty().toMutableSet()
        if (dismissed) {
            updated.add(key)
        } else {
            updated.remove(key)
        }
        prefs.edit().putStringSet(KEY_DISMISSED_TIPS, updated).apply()
    }

    private companion object {
        const val PREFS_NAME = "glyphr_mobile_prefs"
        const val KEY_BANNER_DISMISSED = "tutorial_banner_dismissed"
        const val KEY_COMPLETED_CHAPTERS = "tutorial_completed_chapters"
        const val KEY_DISMISSED_TIPS = "tutorial_dismissed_tips"
    }
}
