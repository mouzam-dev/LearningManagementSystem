package com.mujassir.daura

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mujassir.daura.core.design.ArabicFont
import com.mujassir.daura.core.design.DauraTheme
import com.mujassir.daura.core.design.LocalArabicFont
import com.mujassir.daura.core.design.LocalSupportLanguage
import com.mujassir.daura.shell.DauraShell
import com.mujassir.daura.shell.ShellViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val model: ShellViewModel by viewModels()

    /** Always light before Android 12, where an app cannot tell the system its own appearance. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (Build.VERSION.SDK_INT < 31) applyOverrideConfiguration(Configuration().apply { uiMode = Configuration.UI_MODE_NIGHT_NO })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The start screen stays until the children are read, which takes a moment: they decide what may show.
        installSplashScreen().setKeepOnScreenCondition { !model.ready.value || !model.isDecided }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Reopened from Recents, the intent is an old one: its link was opened before.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) open(intent)
        setContent {
            val fontKey by model.font.collectAsStateWithLifecycle(model.fontNow)
            val support by model.support.language.collectAsStateWithLifecycle(model.support.now)
            DauraTheme {
                CompositionLocalProvider(LocalArabicFont provides remember(fontKey) { ArabicFont.of(fontKey) }, LocalSupportLanguage provides support) { DauraShell(model) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) { intent.data?.toString()?.let(model::open) }
}
