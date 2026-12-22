package com.mujassir.daura.core.data

/**
 * Work a feature does as the app starts, comes to the front or leaves it. Add one with `@Binds @IntoSet`. Everything
 * here runs on the main thread before the first frame, so start slow work in a coroutine.
 */
interface AppStart {
    /** Lower goes first. The family is 0. */
    val order: Int get() = 10
    fun onAppStart() {}
    fun onForeground() {}
    fun onBackground() {}
}
