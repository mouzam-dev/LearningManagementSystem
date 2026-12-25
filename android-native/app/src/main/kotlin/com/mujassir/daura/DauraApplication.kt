package com.mujassir.daura

import android.app.Application
import android.app.UiModeManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.BuildConfig
import com.mujassir.daura.core.data.people.People
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.Settings
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class DauraApplication : Application(), Configuration.Provider {
    @Inject lateinit var workers: HiltWorkerFactory
    @Inject lateinit var settings: AppSettings
    @Inject lateinit var people: People
    @Inject lateinit var starts: Set<@JvmSuppressWildcards AppStart>

    override val workManagerConfiguration get() = Configuration.Builder().setWorkerFactory(workers).build()

    override fun onCreate() {
        super.onCreate()
        showAppearance()
        // Everything is new to somebody who just installed it: only an update has news.
        val own = packageManager.getPackageInfo(packageName, 0)
        if (own.firstInstallTime == own.lastUpdateTime && !settings.has(Settings.newsSeen)) settings[Settings.newsSeen] = BuildConfig.VERSION_NAME
        // The family first: it knows whether this is a connected device, which never has profiles.
        starts.sortedBy { it.order }.forEach { it.onAppStart() }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                people.cameBack()
                starts.forEach { it.onForeground() }
            }
            override fun onStop(owner: LifecycleOwner) {
                people.wentToBackground()
                starts.forEach { it.onBackground() }
            }
        })
    }

    /** Told to the system, so that the start screen follows it too. Before Android 12 the app is always light, see [MainActivity]. */
    private fun showAppearance() {
        if (Build.VERSION.SDK_INT < 31) return
        val mode = when (settings[Settings.appearance]) {
            "light" -> UiModeManager.MODE_NIGHT_NO
            "dark" -> UiModeManager.MODE_NIGHT_YES
            else -> UiModeManager.MODE_NIGHT_AUTO
        }
        getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
    }
}
