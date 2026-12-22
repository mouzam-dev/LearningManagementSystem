package com.mujassir.daura.feature.prayer

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Times and dates in the phone's own form. Seconds are cut off, never rounded, as on iOS. */
class TimeFormat(private val locale: Locale, private val is24: Boolean) {
    private val full = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", locale)
    private val bare = DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", locale)
    private val long = date("EEEEdMMMM")
    private val short = date("EEEdMMM")

    private fun date(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    fun time(at: Instant): String = full.format(at.local())
    /** Without AM or PM. */
    fun bare(at: Instant): String = bare.format(at.local())
    /** Such as "Tuesday, 22 December". */
    fun day(day: LocalDate): String = long.format(day)
    /** Such as "Tue, 22 Dec". */
    fun shortDay(day: LocalDate): String = short.format(day)

    private fun Instant.local(): TemporalAccessor = atZone(ZoneId.systemDefault())
}

@Composable
fun rememberTimeFormat(): TimeFormat {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24 = DateFormat.is24HourFormat(context)
    return remember(locale, is24) { TimeFormat(locale, is24) }
}

/** The time, each second while the screen shows. Read it where it is drawn, so that only that is done again. */
@Composable
fun rememberSeconds(): State<Instant> {
    val now = remember { mutableStateOf(Instant.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now.value = Instant.now()
                delay(1000L - System.currentTimeMillis() % 1000)
            }
        }
    }
    return now
}

/** Something worked out from the time and kept for as long as it holds, so that a tick each second costs nothing. */
@Composable
fun <T : Any> rememberWhile(now: State<Instant>, key: Any?, holds: (T, Instant) -> Boolean, make: (Instant) -> T): State<T> = remember(now, key) {
    var made: T? = null
    var from = Instant.MAX
    var zone: ZoneId? = null
    derivedStateOf {
        val time = now.value
        val here = ZoneId.systemDefault()
        // The clock may also be set back.
        made?.takeIf { time >= from && zone == here && holds(it, time) } ?: make(time).also { made = it; from = time; zone = here }
    }
}

/** Now, and again at every full minute. */
fun minutes(): Flow<Instant> = flow {
    while (true) {
        emit(Instant.now())
        delay(60_000L - System.currentTimeMillis() % 60_000)
    }
}

fun shareText(context: Context, text: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}
