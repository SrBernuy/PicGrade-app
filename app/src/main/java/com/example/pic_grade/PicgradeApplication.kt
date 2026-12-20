package com.example.pic_grade

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.work.Configuration as WorkConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import com.example.pic_grade.data.getLanguageFlow

class PicgradeApplication : Application() {
    private val TAG = "PicgradeApplication"

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val activities = CopyOnWriteArrayList<Activity>()

    private val activityLifecycleCallbacks = object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            Log.d(TAG, "Activity created: ${activity::class.java.simpleName}")
            activities.add(activity)
        }

        override fun onActivityStarted(activity: Activity) {}

        override fun onActivityResumed(activity: Activity) {}

        override fun onActivityPaused(activity: Activity) {}

        override fun onActivityStopped(activity: Activity) {}

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

        override fun onActivityDestroyed(activity: Activity) {
            Log.d(TAG, "Activity destroyed: ${activity::class.java.simpleName}")
            activities.remove(activity)
        }
    }

    companion object {
        var currentLanguage: String = "es"

        private lateinit var instance: PicgradeApplication

        fun getInstance(): PicgradeApplication {
            return instance
        }
    }

    override fun onCreate() {
        super.onCreate()

        Log.d(TAG, "PicgradeApplication onCreate")

        instance = this

        registerActivityLifecycleCallbacks(activityLifecycleCallbacks)

        setupLocale()

        val config = WorkConfiguration.Builder()
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

        androidx.work.WorkManager.initialize(this, config)
    }

    override fun attachBaseContext(base: Context) {
        val language = runBlocking {
            try {
                val lang = base.getLanguageFlow().first()
                Log.d(TAG, "Language loaded from DataStore: $lang")
                lang
            } catch (e: Exception) {
                Log.e(TAG, "Error loading language, defaulting to Spanish: ${e.message}")
                "es"
            }
        }

        currentLanguage = language

        val locale = Locale(language)
        Locale.setDefault(locale)

        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)

        val context = base.createConfigurationContext(config)
        super.attachBaseContext(context)
    }

    private fun setupLocale() {
        try {
            val language = currentLanguage
            Log.d(TAG, "Configurando locale a: $language")

            val locale = Locale(language)
            Locale.setDefault(locale)

            val config = Configuration(resources.configuration)
            config.setLocale(locale)

            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)

            val context = createConfigurationContext(config)
            applicationContext.resources.updateConfiguration(config, applicationContext.resources.displayMetrics)

            Log.d(TAG, "Locale configurado exitosamente: $language")
        } catch (e: Exception) {
            Log.e(TAG, "Error setting locale: ${e.message}")
            e.printStackTrace()
        }
    }

    fun updateAppLanguage(language: String) {
        if (currentLanguage == language) {
            Log.d(TAG, "Language is already set to: $language")
            return
        }

        try {
            Log.d(TAG, "Updating language from '$currentLanguage' to '$language'")
            currentLanguage = language

            val locale = Locale(language)
            Locale.setDefault(locale)

            val config = Configuration(resources.configuration)
            config.setLocale(locale)

            @Suppress("DEPRECATION")
            resources.updateConfiguration(config, resources.displayMetrics)

            val context = createConfigurationContext(config)
            applicationContext.resources.updateConfiguration(
                config,
                applicationContext.resources.displayMetrics
            )

            recreateActivitiesSafely()

            Log.d(TAG, "Language updated successfully to: $language")
        } catch (e: Exception) {
            Log.e(TAG, "Error updating language: ${e.message}")
            e.printStackTrace()
        }
    }

    private fun recreateActivitiesSafely() {
        try {
            val activitiesToRecreate = activities.toList()
            Log.d(TAG, "Recreando ${activitiesToRecreate.size} actividades...")

            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    for (activity in activitiesToRecreate) {
                        try {
                            if (!activity.isFinishing && !activity.isDestroyed) {
                                Log.d(TAG, "Recreating activity: ${activity::class.java.simpleName}")
                                activity.recreate()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error recreating activity ${activity::class.java.simpleName}: ${e.message}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "General error recreating activities: ${e.message}")
                }
            }, 100)
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing activity recreation: ${e.message}")
        }
    }
}
