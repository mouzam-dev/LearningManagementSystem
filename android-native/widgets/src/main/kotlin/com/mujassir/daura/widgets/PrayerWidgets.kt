package com.mujassir.daura.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import com.mujassir.daura.core.data.prayer.PrayerKind
import com.mujassir.daura.core.design.DauraSchemes
import java.time.LocalDate

/** Tells the sync when a widget is added or removed. */
abstract class DauraReceiver(override val glanceAppWidget: DauraWidget<*>) : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: android.content.Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetAccess.of(context).sync().placesChanged()
    }

    override fun onDisabled(context: android.content.Context) {
        super.onDisabled(context)
        WidgetAccess.of(context).sync().placesChanged()
    }
}

class PrayerTimesReceiver : DauraReceiver(PrayerTimesWidget)
class SalahTrackerReceiver : DauraReceiver(SalahTrackerWidget)

// Prayer times

internal enum class PrayerForm {
    Line, Small, /** Small without its first lines. */ Low, /** The five times side by side. */ Strip, Wide, Tall;

    companion object {
        fun of(room: DpSize) = when {
            room.width >= 250.dp -> if (room.height >= 164.dp) Wide else if (room.height >= 104.dp) Strip else Line
            room.height >= 270.dp && room.width >= 130.dp -> Tall
            room.height >= 138.dp -> Small
            room.height >= 96.dp -> Low
            else -> Line
        }
    }
}

object PrayerTimesWidget : DauraWidget<PrayerView>("prayer", R.drawable.widget_moon, Samples.prayer, DpSize(320.dp, 180.dp)) {
    override fun shown(data: WidgetData) = data.prayer
    internal override fun spoken(content: PrayerView) = content.spoken

    @Composable
    override fun Content(content: PrayerView, room: DpSize) = when (PrayerForm.of(room)) {
        PrayerForm.Line -> Line(content, room)
        PrayerForm.Low -> Next(content, withPlace = false, GlanceModifier.fillMaxSize())
        PrayerForm.Small -> Next(content, withPlace = true, GlanceModifier.fillMaxSize())
        PrayerForm.Strip -> Strip(content)
        PrayerForm.Wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Next(content, withPlace = true, GlanceModifier.width(room.width * 0.34f).fillMaxHeight(), spread = room.height < 230.dp)
            Spacer(GlanceModifier.width(10.dp))
            List(content, GlanceModifier.defaultWeight())
        }
        PrayerForm.Tall -> Column(GlanceModifier.fillMaxSize()) {
            Next(content, withPlace = true, GlanceModifier.fillMaxWidth().defaultWeight())
            Spacer(GlanceModifier.height(8.dp))
            List(content, GlanceModifier.fillMaxWidth())
        }
    }

    @Composable
    private fun Next(view: PrayerView, withPlace: Boolean, modifier: GlanceModifier, spread: Boolean = true) = Column(modifier, Alignment.Vertical.CenterVertically) {
        if (withPlace) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.widget_place, 12.dp, GlanceTheme.colors.onSurfaceVariant)
                Spacer(GlanceModifier.width(3.dp))
                Label(view.place, 12.sp, color = GlanceTheme.colors.onSurfaceVariant, weight = FontWeight.Medium)
            }
            Spacer(if (spread) GlanceModifier.defaultWeight() else GlanceModifier.height(10.dp))
            Icon(view.kind.symbol, 26.dp, GlanceTheme.colors.tertiary)
        }
        Label(view.kind.title, 22.sp, color = GlanceTheme.colors.primary, weight = FontWeight.Bold)
        Label(view.time, 16.sp, weight = FontWeight.Medium)
        Countdown(view.at)
    }

    @Composable
    private fun Line(view: PrayerView, room: DpSize) = Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        if (room.width >= 130.dp) {
            Icon(view.kind.symbol, 26.dp, GlanceTheme.colors.tertiary)
            Spacer(GlanceModifier.width(10.dp))
        }
        val short = "${view.kind.title} ${view.time}"
        if (room.height < TINY) Label(short, fittingLine(short, 13, LocalSize.current.width - if (room.width >= 130.dp) 64.dp else 22.dp), GlanceModifier.defaultWeight(), GlanceTheme.colors.primary, FontWeight.Bold)
        else Column(GlanceModifier.defaultWeight()) {
            Label(view.kind.title, 16.sp, color = GlanceTheme.colors.primary, weight = FontWeight.Bold)
            Label(view.time, 13.sp, weight = FontWeight.Medium)
        }
        if (room.width >= 190.dp) Countdown(view.at, atEnd = true)
    }

    @Composable
    private fun Strip(view: PrayerView) = Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(view.kind.symbol, 20.dp, GlanceTheme.colors.tertiary)
            Spacer(GlanceModifier.width(8.dp))
            Label("${view.kind.title} · ${view.time}", 16.sp, GlanceModifier.defaultWeight(), GlanceTheme.colors.primary, FontWeight.Bold)
            Countdown(view.at, atEnd = true)
        }
        Spacer(GlanceModifier.height(8.dp))
        Row(GlanceModifier.fillMaxWidth()) {
            for (line in view.list) Column(ground(line).defaultWeight().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Label(line.kind.title, 11.sp, color = color(line), weight = weight(line))
                // Without AM and PM, which there is no room for and which these five do not need.
                Label(line.time.substringBefore(' '), 12.sp, color = color(line), weight = weight(line))
            }
        }
    }

    @Composable
    private fun List(view: PrayerView, modifier: GlanceModifier) = Column(modifier) {
        if (view.isTomorrow) Label("Tomorrow", 11.sp, GlanceModifier.padding(horizontal = 8.dp), GlanceTheme.colors.onSurfaceVariant, FontWeight.Medium)
        for (line in view.list) Row(ground(line).fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(line.kind.symbol, 15.dp, color(line))
            Spacer(GlanceModifier.width(7.dp))
            Label(line.kind.title, 13.sp, GlanceModifier.defaultWeight(), color(line), weight(line))
            Label(line.time, 13.sp, color = color(line), weight = weight(line))
        }
    }

    @Composable
    private fun ground(line: PrayerView.Line) = if (line.on == PrayerView.When.Next) GlanceModifier.background(softGreen).cornerRadius(12.dp) else GlanceModifier

    @Composable
    private fun color(line: PrayerView.Line) = when (line.on) {
        PrayerView.When.Past -> GlanceTheme.colors.onSurfaceVariant
        PrayerView.When.Next -> GlanceTheme.colors.primary
        PrayerView.When.Later -> GlanceTheme.colors.onSurface
    }

    private fun weight(line: PrayerView.Line) = if (line.on == PrayerView.When.Next) FontWeight.Bold else FontWeight.Normal
}

// Salah tracker

internal enum class TrackerForm {
    Line, Small, /** Only the five ticks. */ Ticks, /** Without names, which very large text has no room for: the ticks must still be there to tap. */ Marks, Row, Large;

    companion object {
        /** [size]: the widget's own, whatever the size of the text. */
        fun of(room: DpSize, size: DpSize = room) = when {
            room.height >= (if (room.width >= 250.dp) 312.dp else 340.dp) && room.width >= 150.dp -> Large
            room.width >= 250.dp -> if (room.height >= 134.dp) Row else if (room.height >= 88.dp) Ticks else Line
            size.width >= 250.dp && size.height >= 76.dp -> Marks
            room.height >= 96.dp -> Small
            else -> Line
        }
    }
}

object SalahTrackerWidget : DauraWidget<TrackerView>("tracker", R.drawable.widget_check, Samples.tracker, DpSize(320.dp, 170.dp)) {
    override fun shown(data: WidgetData) = data.tracker
    internal override fun spoken(content: TrackerView) = buildString {
        append("Prayer tracker: ${content.status}")
        if (content.isLastNight) append(", yesterday's prayers, until Fajr")
        if (content.streak > 0) append(", ${content.streakText}")
    }

    @Composable
    override fun Content(content: TrackerView, room: DpSize) = when (TrackerForm.of(room, LocalSize.current)) {
        TrackerForm.Line -> Row(
            GlanceModifier.fillMaxSize(), if (room.width >= 150.dp) Alignment.Horizontal.Start else Alignment.Horizontal.CenterHorizontally, Alignment.CenterVertically,
        ) {
            Ring(content, min(40.dp, LocalSize.current.height - 10.dp), words = false)
            if (room.width >= 150.dp) Spacer(GlanceModifier.width(10.dp))
            if (room.width >= 150.dp) Column {
                Label(content.status, 14.sp, weight = FontWeight.Medium)
                if (room.height >= TINY) Streak(content, room)
            }
        }
        TrackerForm.Small -> Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically, Alignment.CenterHorizontally) {
            val roomy = room.height >= 156.dp
            if (roomy) {
                Label("Prayer tracker", 12.sp, GlanceModifier.fillMaxWidth(), GlanceTheme.colors.onSurfaceVariant, FontWeight.Medium)
                Spacer(GlanceModifier.height(6.dp))
            }
            Ring(content, if (roomy) 78.dp else 50.dp, words = roomy)
            Spacer(GlanceModifier.height(4.dp))
            if (content.isExcused) Label(content.status, 12.sp, color = GlanceTheme.colors.onSurfaceVariant) else Streak(content, room)
        }
        TrackerForm.Ticks -> Ticks(content)
        TrackerForm.Marks -> Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically) {
            if (LocalSize.current.height >= 150.dp) {
                Label(content.status, fittingLine(content.status, 16, LocalSize.current.width - PADDING * 2), weight = FontWeight.Medium)
                Spacer(GlanceModifier.height(8.dp))
            }
            Ticks(content, named = false)
        }
        TrackerForm.Row -> Column(GlanceModifier.fillMaxSize(), Alignment.Vertical.CenterVertically) {
            Header(content, room)
            Spacer(GlanceModifier.height(10.dp))
            Ticks(content)
        }
        TrackerForm.Large -> Column(GlanceModifier.fillMaxSize()) {
            Header(content, room)
            Spacer(GlanceModifier.height(4.dp))
            for (tick in content.ticks) Row(tappable(content, tick, GlanceModifier.fillMaxWidth().defaultWeight()), verticalAlignment = Alignment.CenterVertically) {
                Mark(tick, 38.dp)
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Label(tick.kind.title, 15.sp, weight = FontWeight.Medium)
                    Label(tick.kind.arabic, 12.sp, color = GlanceTheme.colors.onSurfaceVariant)
                }
                if (room.width >= 190.dp) Label(tick.time, 14.sp, color = if (tick.isOpen) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant)
            }
        }
    }

    @Composable
    private fun Header(view: TrackerView, room: DpSize) = Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            Label(view.status, 16.sp, weight = FontWeight.Medium)
            if (view.isLastNight) Label("Yesterday's prayers, until Fajr", 12.sp, color = GlanceTheme.colors.onSurfaceVariant, lines = if (room.width < 250.dp) 2 else 1)
            if (room.width < 250.dp) Streak(view, room)
        }
        if (room.width >= 250.dp) Streak(view, room)
    }

    @Composable
    private fun Streak(view: TrackerView, room: DpSize) {
        if (view.streak > 0) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.widget_streak, 15.dp, GlanceTheme.colors.secondary)
            Spacer(GlanceModifier.width(3.dp))
            // Beside a flame the days are enough where there is no room for more.
            Label(if (room.width >= 190.dp) view.streakText else view.streakText.removeSuffix(" streak"), 12.sp, color = GlanceTheme.colors.secondary, weight = FontWeight.Medium)
        }
    }

    @Composable
    private fun Ticks(view: TrackerView, named: Boolean = true) = Row(GlanceModifier.fillMaxWidth()) {
        for (tick in view.ticks) Column(tappable(view, tick, GlanceModifier.defaultWeight().padding(vertical = if (named) 2.dp else 4.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
            Mark(tick, 40.dp)
            if (named) Spacer(GlanceModifier.height(3.dp))
            if (named) Label(tick.kind.title, 11.sp, color = if (tick.isOpen) GlanceTheme.colors.onSurface else GlanceTheme.colors.onSurfaceVariant, align = TextAlign.Center)
        }
    }

    /** One that cannot be ticked passes the tap on to the widget, which opens the tracker. */
    private fun tappable(view: TrackerView, tick: TrackerView.Tick, modifier: GlanceModifier): GlanceModifier =
        modifier.semantics { contentDescription = "${tick.kind.title}, ${tick.state}" }.let {
            if (view.canTap(tick)) it.clickable(actionRunCallback<TickPrayer>(actionParametersOf(
                TickPrayer.PERSON to view.person, TickPrayer.KIND to tick.kind.key, TickPrayer.DAY to view.day.toString(),
            ))) else it
        }

    /** A check when prayed; the prayer's symbol on a ground when it can be ticked, and pale without one before its time. */
    @Composable
    private fun Mark(tick: TrackerView.Tick, size: Dp) = when {
        tick.isPrayed -> IconTile(R.drawable.widget_check, size, GlanceTheme.colors.onPrimary, GlanceTheme.colors.primary)
        tick.isOpen -> IconTile(tick.kind.symbol, size, GlanceTheme.colors.primary, softGreen)
        else -> IconTile(tick.kind.symbol, size, faded(DauraSchemes.light.primary, DauraSchemes.dark.primary), null)
    }

    @Composable
    private fun Ring(view: TrackerView, size: Dp, words: Boolean) = Box(GlanceModifier.size(size), Alignment.Center) {
        val density = LocalContext.current.resources.displayMetrics.density
        val pixels = (size.value * density).toInt()
        Image(ImageProvider(Drawings.ring(pixels, 1f)), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(softGreen))
        if (view.count > 0) Image(ImageProvider(Drawings.ring(pixels, view.count / 5f)), null, GlanceModifier.fillMaxSize(), colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))
        // As large as the ring allows, and no larger with larger text.
        val scale = LocalContext.current.resources.configuration.fontScale
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(if (words) "${view.count}" else "${view.count}/5", (if (words) 26.sp else 13.sp) / scale, color = GlanceTheme.colors.primary, weight = FontWeight.Bold)
            if (words) Label("of 5", 11.sp / scale, color = GlanceTheme.colors.onSurfaceVariant)
        }
    }
}

/** A tap on a prayer in the tracker. */
class TickPrayer : ActionCallback {
    override suspend fun onAction(context: android.content.Context, glanceId: GlanceId, parameters: ActionParameters) {
        val kind = PrayerKind.of(parameters[KIND]) ?: return
        val day = parameters[DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val access = WidgetAccess.of(context)
        // Refused: what the widget shows is out of date.
        if (!access.data().tick(parameters[PERSON] ?: return, kind, day)) access.data().turn()
        SalahTrackerWidget.updateAll(context)
    }

    internal companion object {
        val PERSON = ActionParameters.Key<String>("person")
        val KIND = ActionParameters.Key<String>("prayer")
        val DAY = ActionParameters.Key<String>("day")
    }
}
