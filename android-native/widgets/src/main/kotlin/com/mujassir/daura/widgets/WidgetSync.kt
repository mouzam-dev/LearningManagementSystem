package com.mujassir.daura.widgets

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.lessons.LearningOverview
import com.mujassir.daura.core.data.place.PlaceStore
import com.mujassir.daura.core.data.settings.AppSettings
import com.mujassir.daura.core.data.settings.setting
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The six widgets. */
enum class WidgetKind(val widget: DauraWidget<*>, val receiver: KClass<out GlanceAppWidgetReceiver>, val turns: Turns) {
    Prayer(PrayerTimesWidget, PrayerTimesReceiver::class, Turns.Prayers),
    Tracker(SalahTrackerWidget, SalahTrackerReceiver::class, Turns.Prayers),
    Quran(QuranWidget, QuranReceiver::class, Turns.Never),
    Learning(LearningWidget, LearningReceiver::class, Turns.Days),
    Verse(VerseWidget, VerseReceiver::class, Turns.Days),
    Qibla(QiblaWidget, QiblaReceiver::class, Turns.Never),
}

/**
 * Draws the widgets again when what they show changes, and only then. While the app runs, its stores tell. With the app
 * closed one alarm is planned, for the next moment at which a widget that is on the home screen changes by itself.
 */
@Singleton
class WidgetSync @Inject constructor(
    @ApplicationContext private val context: Context, private val data: WidgetData, private val settings: AppSettings, private val places: PlaceStore,
    @AppScope private val scope: CoroutineScope,
) : AppStart {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    /** The kinds that are on a home screen. */
    private val placed = MutableStateFlow<Set<WidgetKind>>(emptySet())

    override fun onAppStart() {
        scope.launch { data.rememberPerson() }
        scope.launch {
            look()
            placed.collectLatest { kinds -> if (kinds.isEmpty()) plan() else follow(kinds) }
        }
    }

    override fun onForeground() {
        data.opened()
        scope.launch {
            look()
            if (placed.value.isNotEmpty()) { data.turn(); plan() }
            // Long after the first frame.
            delay(10_000)
            showPreviews()
        }
    }

    private fun look() {
        val manager = context.getSystemService(AppWidgetManager::class.java) ?: return
        placed.value = WidgetKind.entries.filter { manager.getAppWidgetIds(ComponentName(context, it.receiver.java)).isNotEmpty() }.toSet()
    }

    private suspend fun follow(kinds: Set<WidgetKind>) = coroutineScope {
        launch { places.place.filterNotNull().collect { plan() } }
        for (kind in kinds) launch {
            kind.widget.shown(data).conflate().catch { Log.w("Daura", "The $kind widget cannot follow the app", it) }.collect {
                draw(kind, it)
                delay(SETTLE)
            }
        }
    }

    /** [again]: also when it says the same as before. */
    private suspend fun draw(kind: WidgetKind, shown: Shown<*>, again: Boolean = false) {
        // Kept, because a new process does not know what is on the home screen.
        val drawn = setting("widget.drawn.${kind.name}", 0)
        val mark = shown.toString().hashCode()
        if (!again && settings[drawn] == mark) return
        try {
            kind.widget.updateAll(context)
            settings[drawn] = mark
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("Daura", "The $kind widget could not be drawn", error)
        }
    }

    /** A widget was added or taken away. Glance draws a new one itself. */
    fun placesChanged() { scope.launch { look(); plan() } }

    /** The planned moment has come, or the phone's time, zone or language changed ([again]), or it was started. */
    suspend fun turn(again: Boolean) {
        look()
        places.current()
        data.turn()
        for (kind in placed.value) draw(kind, kind.widget.shown(data).first(), again)
        plan()
    }

    /**
     * No permission is asked for this. The phone may let the alarm wait up to ten minutes, unless the person has allowed exact
     * alarms for the prayer reminders. The first alarm stays planned then too: Android drops the exact one without a word when
     * that right is taken back. Neither wakes a sleeping phone; both go off as soon as somebody looks at it.
     */
    @SuppressLint("MissingPermission") // The right can go between the question and the call.
    private suspend fun plan() {
        val kinds = placed.value
        val at = if (kinds.isEmpty()) null else Turns.next(kinds.map { it.turns }, Instant.now(), places.current(), ZoneId.systemDefault())?.toEpochMilli()
        if (at == null) {
            alarms.cancel(alarm(EXACT))
            alarms.cancel(alarm(WINDOW))
            return
        }
        alarms.setWindow(AlarmManager.RTC, at, WINDOW_LENGTH, alarm(WINDOW))
        try {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, alarm(EXACT))
        } catch (_: SecurityException) {}
    }

    private fun alarm(which: Int) = PendingIntent.getBroadcast(
        context, which, Intent(context, WidgetTurnReceiver::class.java).setAction(WidgetTurnReceiver.TURN), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** What the widget picker shows, drawn by the widgets themselves. Once for each version and language, as Android limits how often. Before Android 15 the picker shows the pictures named in the widgets' own files. */
    private suspend fun showPreviews() {
        if (Build.VERSION.SDK_INT < 35) return
        val version = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        val wanted = "$version ${context.resources.configuration.locales.toLanguageTags()}"
        if (settings[PREVIEWS] == wanted) return
        try {
            val manager = GlanceAppWidgetManager(context)
            val all = WidgetKind.entries.map { manager.setWidgetPreviews(it.receiver) }
            if (all.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) settings[PREVIEWS] = wanted
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w("Daura", "The widget previews could not be made", error)
        }
    }

    internal companion object {
        const val WINDOW = 0
        const val EXACT = 1
        /** The shortest Android allows. */
        const val WINDOW_LENGTH = 10 * 60_000L
        /** Changes that follow each other closely are drawn as one. */
        private const val SETTLE = 300L
        private val PREVIEWS = setting("widget.previews", "")
    }
}

/** The alarm, and everything outside the app that changes what the widgets show. */
@AndroidEntryPoint
class WidgetTurnReceiver : BroadcastReceiver() {
    @Inject lateinit var sync: WidgetSync
    @Inject @AppScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch { try { sync.turn(again = intent.action != TURN) } finally { pending.finish() } }
    }

    companion object { const val TURN = "com.mujassir.daura.WIDGET_TURN" }
}

/** For Glance's classes, which Hilt does not make. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetAccess {
    fun data(): WidgetData
    fun sync(): WidgetSync

    companion object { fun of(context: Context): WidgetAccess = EntryPointAccessors.fromApplication(context.applicationContext, WidgetAccess::class.java) }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface WidgetModule {
    @Binds @IntoSet fun sync(it: WidgetSync): AppStart
    /** Empty until the practice features add theirs. */
    @Multibinds fun overviews(): Set<LearningOverview>
}
