package com.example.pic_grade.ui.onboarding

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class OnboardingManager(context: Context) {
    companion object {
        private const val PREFERENCES_NAME = "onboarding_preferences"
        private const val KEY_HAS_SEEN_ONBOARDING = "has_seen_onboarding"

        @Volatile
        private var INSTANCE: OnboardingManager? = null

        fun getInstance(context: Context): OnboardingManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: OnboardingManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val sharedPreferences: SharedPreferences = context.getSharedPreferences(
        PREFERENCES_NAME, Context.MODE_PRIVATE
    )

    fun hasSeenOnboarding(): Boolean {
        return sharedPreferences.getBoolean(KEY_HAS_SEEN_ONBOARDING, false)
    }

    fun setOnboardingSeen() {
        sharedPreferences.edit {
            putBoolean(KEY_HAS_SEEN_ONBOARDING, true)
            apply()
        }
    }

    fun resetOnboardingState() {
        sharedPreferences.edit {
            putBoolean(KEY_HAS_SEEN_ONBOARDING, false)
            apply()
        }
    }
}
