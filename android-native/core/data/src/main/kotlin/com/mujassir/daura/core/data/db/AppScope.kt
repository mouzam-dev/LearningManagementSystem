package com.mujassir.daura.core.data.db

import javax.inject.Qualifier

/** Work that goes on after a screen is left, for as long as the app runs. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope
